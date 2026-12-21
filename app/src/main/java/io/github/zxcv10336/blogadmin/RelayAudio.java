package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * 语音中转：8k 单声道 PCM → G.711 μ-law（电话音质，一秒 8KB）→ 每 320ms 一块交给后端，
 * 对方取走后直接还原成 PCM 播放。
 *
 * 不用 AAC：上一版整条链路无声，编码器/解码器任一头出问题都听不出来；
 * μ-law 只是移位加查表，算错了当场能对上，没有黑盒。
 */
public final class RelayAudio {

    public interface Cb {
        void onState(String text);
    }

    private static final String TAG = "RelayAudio";
    private static final int RATE = 8000;        // 下行（播放）用电话带宽
    /** 采集固定 16k：不少机型在 VOICE_COMMUNICATION 下按 8k 开麦会直接给静音，采完再降一半到 8k。 */
    private static final int RATE_IN = 16000;
    private static final int FRAME_IN = 320;     // 20ms 的 16k 采样数
    private static final int BATCH = 640;        // 40ms 一次上传：320ms 一包听感就是「对方慢半句」
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context ctx;
    private final String callId;
    private final String peerUid;
    private final Cb cb;

    private volatile boolean running;
    private volatile boolean muted;
    private volatile boolean speaker;
    private volatile int upChunks;
    private volatile int upFails;
    private volatile int downChunks;

    private volatile AudioRecord rec;
    private AudioTrack track;
    private AudioManager am;

    private Thread capThread;
    private Thread sendThread;
    private Thread playThread;
    private final LinkedBlockingQueue<byte[]> uplink = new LinkedBlockingQueue<>();
    private int seq = 1;
    private long lastSeq = 0;

    public RelayAudio(Context ctx, String callId, String peerUid, Cb cb) {
        this.ctx = ctx.getApplicationContext();
        this.callId = callId;
        this.peerUid = peerUid;
        this.cb = cb;
    }

    public int upCount() {
        return upChunks;
    }

    public int downCount() {
        return downChunks;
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

    private static void join(Thread t, long ms) {
        if (t == null) return;
        try {
            t.join(ms);
        } catch (InterruptedException ignored) {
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
        startPlay();
        startCapture();
        startSend();
        // 六秒后自检：没声音就把「上行几块 / 下行几块」摆出来，不用猜
        MAIN.postDelayed(() -> {
            if (!running) return;
            if (downChunks == 0) {
                state("已接通，但没收到对方声音（上行 " + upChunks + " 块 / 失败 " + upFails + "）");
            } else if (upChunks == 0) {
                state("已接通，麦克风没采到声音（下行 " + downChunks + " 块）");
            }
        }, 6000);
    }

    public void stop() {
        running = false;
        for (Thread t : new Thread[]{capThread, sendThread, playThread}) {
            if (t != null) t.interrupt();
        }
        // 麦克风必须由采集线程自己关：从别的线程 release 一个正在 read 的
        // AudioRecord 会抛异常，录音器实际上没关，状态栏就一直显示在用麦克风
        join(capThread, 500);
        join(playThread, 500);
        join(sendThread, 300);
        // read() 是阻塞调用，interrupt 打断不了它：还没退就先把录音停掉，让它从 read 里出来
        Thread cap = capThread;
        if (cap != null && cap.isAlive()) {
            AudioRecord r = rec;
            if (r != null) {
                try { r.stop(); } catch (Throwable ignored) { }
            }
            join(cap, 600);
        }
        // 还赖着就直接放掉：宁可抛一次异常，也不能让状态栏一直挂着麦克风
        if (cap != null && cap.isAlive()) {
            AudioRecord r = rec;
            if (r != null) {
                try { r.release(); } catch (Throwable ignored) { }
                rec = null;
            }
            join(cap, 300);
        }
        capThread = null;
        playThread = null;
        sendThread = null;
        uplink.clear();
        try {
            if (am != null) {
                am.setSpeakerphoneOn(false);
                am.setMode(AudioManager.MODE_NORMAL);
                am.abandonAudioFocus(null);
            }
        } catch (Throwable ignored) {
        }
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

    private AudioRecord openRec(int source, int buf) {
        if (App.ctx().checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        try {
            AudioRecord r = new AudioRecord(source, RATE_IN, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, buf);
            if (r.getState() == AudioRecord.STATE_INITIALIZED) return r;
            try {
                r.release();
            } catch (Throwable ignored) {
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    // ——— 采集与上行 ———

    private void startCapture() {
        capThread = new Thread(() -> {
            int bad = 0;
            try {
                int min = AudioRecord.getMinBufferSize(RATE_IN, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                final int buf = Math.max(min, FRAME_IN * 2 * 8);
                rec = openRec(MediaRecorder.AudioSource.VOICE_COMMUNICATION, buf);
                if (rec == null) rec = openRec(MediaRecorder.AudioSource.MIC, buf);
                if (rec == null) {
                    state("麦克风打不开，这通电话发不出声");
                    return;
                }
                rec.startRecording();
                short[] pcm = new short[FRAME_IN];
                ByteArrayOutputStream acc = new ByteArrayOutputStream(BATCH * 2);
                long silent = 0;
                boolean switched = false;
                while (running) {
                    int n = rec.read(pcm, 0, FRAME_IN);
                    if (n <= 0) {
                        if (++bad == 60) state("麦克风读不到声音，检查是不是被别的应用占着");
                        Thread.sleep(5);
                        continue;
                    }
                    bad = 0;
                    long energy = 0;
                    // 两两平均降采样：16k → 8k，同时起到一点抗混叠的作用
                    final int half = n / 2;
                    for (int i = 0; i < half; i++) {
                        int v = (pcm[i * 2] + pcm[i * 2 + 1]) / 2;
                        energy += Math.abs(v);
                        acc.write(ulaw((short) v));
                    }
                    n = half > 0 ? half : n;
                    // 六秒一点电平都没有，多半是 VOICE_COMMUNICATION 在某些机型上把麦克风压死了，
                    // 换一次普通 MIC 通道再试，只换一次，不来回折腾
                    if (energy / Math.max(n, 1) < 8) {
                        silent++;
                        if (silent == 300 && !switched) {
                            switched = true;
                            try {
                                rec.stop();
                                rec.release();
                            } catch (Throwable ignored) {
                            }
                            rec = openRec(MediaRecorder.AudioSource.MIC, buf);
                            if (rec != null) {
                                rec.startRecording();
                                state("麦克风没采到声音，已切换采集通道");
                            }
                        }
                    } else {
                        silent = 0;
                    }
                    if (acc.size() >= BATCH) {
                        byte[] block = acc.toByteArray();
                        acc.reset();
                        if (!muted) uplink.offer(block);
                    }
                }
            } catch (Throwable e) {
                Log.d(TAG, "capture dead " + e);
                if (running) state("麦克风断了：" + e.getClass().getSimpleName());
            } finally {
                if (rec != null) {
                    try {
                        rec.stop();
                    } catch (Throwable ignored) {
                    }
                    try {
                        rec.release();
                    } catch (Throwable ignored) {
                    }
                    rec = null;
                }
            }
        }, "relay-cap");
        capThread.start();
    }

    private void startSend() {
        sendThread = new Thread(() -> {
            while (running) {
                byte[] block;
                try {
                    block = uplink.take();
                } catch (InterruptedException e) {
                    return;
                }
                if (!running) return;
                if (block == null || block.length == 0) continue;
                boolean ok = Comments.callAudioOk(callId, seq++,
                        Base64.encodeToString(block, Base64.NO_WRAP));
                if (ok) {
                    upChunks++;
                    upFails = 0;
                } else {
                    upFails++;
                    if (upFails == 10) state("上行声音发不出去，检查网络后重拨");
                }
            }
        }, "relay-send");
        sendThread.start();
    }

    // ——— 下行与播放 ———

    private void startPlay() {
        playThread = new Thread(() -> {
            try {
                int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                track = new AudioTrack(AudioManager.STREAM_VOICE_CALL, RATE,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(min * 2, RATE / 4), AudioTrack.MODE_STREAM); // 约 250ms 缓冲：够吃抖动，又不会让人声拖后
                track.play();

                while (running) {
                    List<String[]> items;
                    try {
                        items = Comments.callAudioFetch(callId, peerUid, lastSeq);
                    } catch (Throwable e) {
                        items = null;
                    }
                    if (!running) return;
                    if (items == null || items.isEmpty()) {
                        // 轮询必须喘气：原来空结果也立刻再问，一秒几十次请求，CPU 和网络一起堵，声音自然断续
                        try {
                            Thread.sleep(100);
                        } catch (InterruptedException ie) {
                            return;
                        }
                        continue;
                    }
                    for (String[] it : items) {
                        long s = 0;
                        try {
                            s = Long.parseLong(it[0]);
                        } catch (Exception ignored) {
                        }
                        if (s > lastSeq) lastSeq = s;
                        byte[] raw;
                        try {
                            raw = Base64.decode(it[1], Base64.NO_WRAP);
                        } catch (Exception e) {
                            continue;
                        }
                        if (raw.length == 0) continue;
                        short[] pcm = new short[raw.length];
                        for (int i = 0; i < raw.length; i++) pcm[i] = unulaw(raw[i]);
                        if (track != null && running) {
                            track.write(pcm, 0, pcm.length);
                            downChunks++;
                        }
                    }
                    try {
                        Thread.sleep(10);
                    } catch (InterruptedException ie) {
                        return;
                    }
                }
            } catch (Throwable e) {
                Log.d(TAG, "play dead " + e);
                if (running) state("声音放不出来：" + e.getClass().getSimpleName());
            } finally {
                if (track != null) {
                    try {
                        track.stop();
                    } catch (Throwable ignored) {
                    }
                    try {
                        track.release();
                    } catch (Throwable ignored) {
                    }
                    track = null;
                }
            }
        }, "relay-play");
        playThread.start();
    }

    private void state(String s) {
        MAIN.post(() -> {
            if (cb != null) cb.onState(s);
        });
    }
}
