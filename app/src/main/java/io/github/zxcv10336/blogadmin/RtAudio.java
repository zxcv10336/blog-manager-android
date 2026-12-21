package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayDeque;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * 通话声音走 Supabase Realtime 的 WebSocket 广播：一端推一帧，另一端几十毫秒内就收到。
 *
 * 之前是「每 320ms 一块，POST 上传 + 长轮询取回」，光排队和轮询就把延迟推到一两秒，
 * 网络一抖就积压、然后成串地补播，听起来就是断断续续。WebSocket 没有这些往返，
 * 剩下的延迟只有采集 40ms、抖动缓冲 80ms、播放缓冲 160ms。
 *
 * 采集 16k 再降采样到 8k μ-law（部分机型 8k 直采是静音），编码规则和原来的中转一致。
 */
public final class RtAudio {

    public interface Cb {
        void onState(String text);

        /** 通道彻底用不了了，让上层回退到后端中转。 */
        void onDead(String why);
    }

    private static final String TAG = "RtAudio";
    private static final int RATE_OUT = 8000;
    private static final int RATE_IN = 16000;
    private static final int FRAME_IN = 320;      // 20ms @16k
    private static final int PKT = 320;           // 40ms @8k：一帧一个 WebSocket 消息
    private static final short[] SILENCE = new short[PKT];
    private static final int JITTER_START = 3;    // 先攒 120ms 再出声：网络稍微抖一下不至于一直断
    private static final int JITTER_MAX = 10;     // 超过 400ms 就丢旧的追上

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static OkHttpClient CLIENT;

    private final Context ctx;
    private final String url;
    private final String topic;
    private final Cb cb;

    private volatile boolean running;
    private volatile boolean muted;
    private volatile boolean speaker;
    private volatile int upPkts;
    private volatile int downPkts;

    private WebSocket ws;
    private volatile boolean joined;
    private int tries;
    private AudioRecord rec;
    private AudioTrack track;
    private AudioManager am;

    private Thread capThread;
    private Thread playThread;
    private final ArrayDeque<short[]> jitter = new ArrayDeque<>();
    private final Object lock = new Object();

    public RtAudio(Context ctx, String callId, String url, String topicPrefix, Cb cb) {
        this.ctx = ctx.getApplicationContext();
        this.url = url;
        this.topic = "realtime:" + topicPrefix + callId;
        this.cb = cb;
    }

    public static boolean usable() {
        return !Comments.rtUrl().isEmpty() && !BuildConfig.SUPABASE_ANON.isEmpty();
    }

    public int upCount() {
        return upPkts;
    }

    public int downCount() {
        return downPkts;
    }

    public void setMuted(boolean m) {
        muted = m;
    }

    public void setSpeaker(boolean on) {
        speaker = on;
        try {
            if (am != null) am.setSpeakerphoneOn(on);
        } catch (Throwable ignored) {
        }
    }

    public void start() {
        if (running) return;
        running = true;
        try {
            am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
            am.setSpeakerphoneOn(speaker);
            am.setMicrophoneMute(false);
            am.requestAudioFocus(null, AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        } catch (Throwable ignored) {
        }
        connect();
        startCapture();
        startPlay();
        MAIN.postDelayed(heartbeat, 20_000);
    }

    public void stop() {
        running = false;
        joined = false;
        MAIN.removeCallbacks(heartbeat);
        try {
            if (ws != null) ws.close(1000, "bye");
        } catch (Throwable ignored) {
        }
        ws = null;
        Thread cap = capThread;
        if (cap != null) cap.interrupt();
        join(cap, 400);
        if (cap != null && cap.isAlive()) {
            AudioRecord r = rec;
            if (r != null) {
                try { r.stop(); } catch (Throwable ignored) { }
            }
            join(cap, 500);
        }
        if (cap != null && cap.isAlive()) {
            AudioRecord r = rec;
            if (r != null) {
                try { r.release(); } catch (Throwable ignored) { }
                rec = null;
            }
        }
        capThread = null;
        synchronized (lock) {
            jitter.clear();
            lock.notifyAll();
        }
        join(playThread, 400);
        if (track != null) {
            try { track.stop(); } catch (Throwable ignored) { }
            try { track.release(); } catch (Throwable ignored) { }
            track = null;
        }
        playThread = null;
        try {
            if (am != null) {
                am.setSpeakerphoneOn(false);
                am.setMode(AudioManager.MODE_NORMAL);
                am.abandonAudioFocus(null);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void join(Thread t, long ms) {
        if (t == null) return;
        try {
            t.join(ms);
        } catch (InterruptedException ignored) {
        }
    }

    // ——— WebSocket ———

    private void connect() {
        if (!running) return;
        try {
            if (CLIENT == null) {
                CLIENT = new OkHttpClient.Builder()
                        .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS)
                        .pingInterval(20, java.util.concurrent.TimeUnit.SECONDS)
                        .build();
            }
            Request req = new Request.Builder().url(url).build();
            ws = CLIENT.newWebSocket(req, new WebSocketListener() {
                @Override public void onOpen(WebSocket webSocket, Response response) {
                    tries = 0;
                    joined = false;
                    try {
                        JSONObject config = new JSONObject()
                                .put("broadcast", new JSONObject().put("ack", false).put("self", false))
                                .put("presence", new JSONObject().put("key", ""))
                                .put("postgres_changes", new org.json.JSONArray());
                        JSONObject join = new JSONObject()
                                .put("topic", topic)
                                .put("event", "phx_join")
                                .put("payload", new JSONObject()
                                        .put("config", config)
                                        .put("access_token", BuildConfig.SUPABASE_ANON))
                                .put("ref", "1")
                                .put("join_ref", "1");
                        webSocket.send(join.toString());
                    } catch (Exception e) {
                        Log.d(TAG, "join build " + e);
                    }
                }

                @Override public void onMessage(WebSocket webSocket, String text) {
                    if (text == null || text.isEmpty()) return;
                    try {
                        JSONObject m = new JSONObject(text);
                        String ev = m.optString("event", "");
                        if ("phx_reply".equals(ev)) {
                            JSONObject p = m.optJSONObject("payload");
                            if (p != null && "ok".equals(p.optString("status", ""))) {
                                if (!joined) {
                                    joined = true;
                                    state("已接通");
                                }
                            } else if (p != null) {
                                // 加入被拒绝（策略或密钥不对），别再干等
                                dead("语音通道被拒绝：" + p.optString("status", ""));
                            }
                            return;
                        }
                        if ("broadcast".equals(ev)) {
                            JSONObject p = m.optJSONObject("payload");
                            JSONObject inner = p == null ? null : p.optJSONObject("payload");
                            if (inner == null) return;
                            String d = inner.optString("d", "");
                            if (d.isEmpty()) return;
                            byte[] raw = Base64.decode(d, Base64.NO_WRAP);
                            if (raw.length == 0) return;
                            short[] pcm = new short[raw.length];
                            for (int i = 0; i < raw.length; i++) pcm[i] = unulaw(raw[i]);
                            push(pcm);
                        }
                    } catch (Exception ignored) {
                    }
                }

                @Override public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                    if (!running) return;
                    joined = false;
                    if (++tries <= 5) {
                        state("语音通道重连中（" + tries + "）");
                        MAIN.postDelayed(RtAudio.this::connect, 800);
                    } else {
                        dead("语音通道连不上");
                    }
                }

                @Override public void onClosed(WebSocket webSocket, int code, String reason) {
                    if (!running) return;
                    joined = false;
                }
            });
        } catch (Throwable e) {
            dead("语音通道打不开");
        }
    }

    private final Runnable heartbeat = new Runnable() {
        @Override public void run() {
            if (!running) return;
            try {
                if (ws != null) {
                    ws.send("{\"topic\":\"phoenix\",\"event\":\"heartbeat\",\"payload\":{},\"ref\":null}");
                }
            } catch (Throwable ignored) {
            }
            MAIN.postDelayed(this, 25_000);
        }
    };

    // ——— 采集与上行 ———

    private void startCapture() {
        capThread = new Thread(() -> {
            try {
                int min = AudioRecord.getMinBufferSize(RATE_IN, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                int buf = Math.max(min, FRAME_IN * 2 * 8);
                rec = openRec(MediaRecorder.AudioSource.VOICE_COMMUNICATION, buf);
                if (rec == null) rec = openRec(MediaRecorder.AudioSource.MIC, buf);
                if (rec == null) {
                    state("麦克风打不开，这通电话发不出声");
                    return;
                }
                rec.startRecording();
                short[] pcm = new short[FRAME_IN];
                ByteArrayOutputStream acc = new ByteArrayOutputStream(PKT * 2);
                int bad = 0;
                long silent = 0;
                boolean switched = false;
                while (running) {
                    int n = rec.read(pcm, 0, FRAME_IN);
                    if (n <= 0) {
                        if (++bad == 60) state("麦克风读不到声音，检查是不是被别的应用占着");
                        Thread.sleep(10);
                        continue;
                    }
                    bad = 0;
                    final int half = n / 2;
                    long energy = 0;
                    for (int i = 0; i < half; i++) {
                        int v = (pcm[i * 2] + pcm[i * 2 + 1]) / 2;
                        energy += Math.abs(v);
                        acc.write(ulaw((short) v));
                    }
                    // 六秒一点声音都没有，多半是 VOICE_COMMUNICATION 在这个机型上把麦压死了
                    if (energy / Math.max(half, 1) < 8) {
                        if (++silent == 300 && !switched) {
                            switched = true;
                            try { rec.stop(); rec.release(); } catch (Throwable ignored) { }
                            rec = openRec(MediaRecorder.AudioSource.MIC, buf);
                            if (rec != null) {
                                rec.startRecording();
                                state("麦克风没采到声音，已切换采集通道");
                            }
                        }
                    } else {
                        silent = 0;
                    }
                    if (acc.size() >= PKT) {
                        byte[] block = acc.toByteArray();
                        acc.reset();
                        send(block);
                    }
                }
            } catch (Throwable e) {
                Log.d(TAG, "cap dead " + e);
                if (running) state("麦克风断了：" + e.getClass().getSimpleName());
            } finally {
                if (rec != null) {
                    try { rec.stop(); } catch (Throwable ignored) { }
                    try { rec.release(); } catch (Throwable ignored) { }
                    rec = null;
                }
            }
        }, "rt-cap");
        capThread.start();
    }

    private AudioRecord openRec(int source, int buf) {
        if (App.ctx().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        try {
            AudioRecord r = new AudioRecord(source, RATE_IN, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, buf);
            if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
            try { r.release(); } catch (Throwable ignored) { }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void send(byte[] block) {
        if (muted) return;
        WebSocket w = ws;
        if (w == null || !joined) return;
        try {
            JSONObject payload = new JSONObject().put("d", Base64.encodeToString(block, Base64.NO_WRAP));
            JSONObject msg = new JSONObject()
                    .put("topic", topic)
                    .put("event", "broadcast")
                    .put("payload", new JSONObject()
                            .put("type", "broadcast")
                            .put("event", "audio")
                            .put("payload", payload))
                    .put("join_ref", "1");
            if (w.send(msg.toString())) upPkts++;
        } catch (Throwable ignored) {
        }
    }

    // ——— 下行与播放 ———

    private void push(short[] pcm) {
        synchronized (lock) {
            if (jitter.size() >= JITTER_MAX) {
                // 落后太多：丢掉最旧的，避免越听越滞后
                while (jitter.size() > JITTER_START + 1) jitter.pollFirst();
            }
            jitter.addLast(pcm);
            lock.notifyAll();
        }
    }

    private void startPlay() {
        playThread = new Thread(() -> {
            try {
                int min = AudioTrack.getMinBufferSize(RATE_OUT, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack(AudioManager.STREAM_VOICE_CALL, RATE_OUT,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(min * 2, PKT * 2 * 4), AudioTrack.MODE_STREAM); // 约 160ms
                track.play();
                while (running) {
                    short[] pkt;
                    synchronized (lock) {
                        int guard = 0;
                        while (running && jitter.size() < JITTER_START) {
                            if (++guard > 60) break; // 一秒没声音也别一直攥着锁
                            try {
                                lock.wait(25);
                            } catch (InterruptedException e) {
                                return;
                            }
                        }
                        pkt = jitter.pollFirst();
                    }
                    if (pkt == null) {
                        // 对方没说话或包丢了：也要按 40ms 的节奏喂静音，
                        // 否则播放器一直欠载，听感就是一句一顿、越聊越拖
                        if (track != null && running) track.write(SILENCE, 0, SILENCE.length);
                        continue;
                    }
                    if (track != null && running) {
                        track.write(pkt, 0, pkt.length);
                        downPkts++;
                    }
                }
            } catch (Throwable e) {
                Log.d(TAG, "play dead " + e);
                if (running) state("声音放不出来：" + e.getClass().getSimpleName());
            } finally {
                synchronized (lock) {
                    lock.notifyAll();
                }
            }
        }, "rt-play");
        playThread.start();
    }

    // ——— G.711 μ-law ———

    private static byte ulaw(short pcm) {
        final int BIAS = 0x84, CLIP = 32635;
        int p = pcm;
        int sign = (p >> 8) & 0x80;
        if (sign != 0) p = -p;
        if (p > CLIP) p = CLIP;
        p += BIAS;
        int exp = 7;
        for (int mask = 0x4000; exp > 0 && (p & mask) == 0; exp--) mask >>= 1;
        int mant = (p >> (exp + 3)) & 0x0F;
        return (byte) ~(sign | (exp << 4) | mant);
    }

    private static short unulaw(byte b) {
        int u = (~b) & 0xFF;
        int sign = u & 0x80;
        int exp = (u >> 4) & 0x07;
        int mant = u & 0x0F;
        int s = (((mant << 3) + 0x84) << exp) - 0x84;
        return (short) (sign != 0 ? -s : s);
    }

    private void state(String s) {
        MAIN.post(() -> {
            if (cb != null) cb.onState(s);
        });
    }

    private void dead(String why) {
        if (!running) return;
        MAIN.post(() -> {
            if (cb != null) cb.onDead(why);
        });
    }
}
