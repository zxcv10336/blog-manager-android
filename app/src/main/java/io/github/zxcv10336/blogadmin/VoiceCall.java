package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/**
 * 一对一语音通话：振铃、接听、挂断这些信令走博客后端，
 * 声音也走后端中转（见 RelayAudio），不再依赖 WebRTC 打洞。
 *
 * 之所以把直连整套拿掉：手机多在运营商大内网，STUN 打不通，
 * 国内公共 TURN 又不可用，候选交换得再整齐也握不上手。
 */
public final class VoiceCall {

    public interface Listener {
        void onStatus(String text);

        void onConnected(long at);

        void onEnded(String reason);
    }

    private static final String TAG = "VoiceCall";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static VoiceCall current;

    private final Context ctx;
    private Listener listener;
    private RelayAudio relay;
    private RtAudio rt;

    private String callId = "";
    private boolean caller;
    private String peerUid = "";
    private String peerName = "";
    private String peerAvatar = "";

    private volatile boolean running;
    private volatile boolean connected;
    private volatile boolean wentLive;
    private volatile boolean muted;
    private volatile boolean speaker;
    private long connectedAt;
    private long startedAt;
    private Thread pollThread;
    private int pollFails;

    private VoiceCall(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public static synchronized VoiceCall get(Context ctx) {
        if (current == null) current = new VoiceCall(ctx);
        return current;
    }

    public static synchronized boolean busy() {
        return current != null && current.running;
    }

    public static synchronized VoiceCall active() {
        return current;
    }

    public String peerName() {
        return peerName;
    }

    public String peerAvatar() {
        return peerAvatar;
    }

    public String peerUid() {
        return peerUid;
    }

    public boolean isCaller() {
        return caller;
    }

    public boolean connected() {
        return connected;
    }

    /** 真正开麦的那一刻；没接通返回 0。 */
    public long connectedSince() {
        return connectedAt;
    }

    /** 这通电话到底通过没有：cleanup 之后 connected 会清掉，记录判断要用这个。 */
    /** 这通电话是否真的通过（跨实例、跨 cleanup 都算）：写通话记录用，避免明明通了记成未接通。 */
    private static final java.util.Map<String, Long> LIVE =
            new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean everLive(String callId) {
        return callId != null && LIVE.containsKey(callId);
    }

    public static long liveAt(String callId) {
        Long v = callId == null ? null : LIVE.get(callId);
        return v == null ? 0L : v;
    }

    public boolean wasConnected() {
        return wentLive;
    }

    public String callId() {
        return callId;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    /** 上行/下行已经走通的语音块数，页面上拿来做体检。 */
    public int[] audioCounts() {
        RelayAudio r = relay;
        if (r != null) return new int[]{r.upCount(), r.downCount()};
        RtAudio t = rt;
        return t == null ? new int[]{0, 0} : new int[]{t.upCount(), t.downCount()};
    }

    public boolean muted() {
        return muted;
    }

    public boolean speaker() {
        return speaker;
    }

    public void toggleMute() {
        muted = !muted;
        if (relay != null) relay.setMuted(muted);
        if (rt != null) rt.setMuted(muted);
    }

    public void toggleSpeaker() {
        speaker = !speaker;
        if (relay != null) relay.setSpeaker(speaker);
        if (rt != null) rt.setSpeaker(speaker);
    }

    /** 拨出去：先登记通话，再等对方接。 */
    public void dial(Context ui, final String uid, final String name, final String avatar, Listener l) {
        this.listener = l;
        this.caller = true;
        this.peerUid = uid;
        this.peerName = name;
        this.peerAvatar = avatar;
        this.connected = false;
        this.wentLive = false;
        this.connectedAt = 0;
        this.speaker = false;
        this.muted = false;
        running = true;
        startedAt = System.currentTimeMillis();
        status("正在呼叫…");

        new Thread(() -> {
            try {
                callId = Comments.callStart(uid);
                if (callId == null || callId.isEmpty()) throw new Exception("没拿到通话编号");
            } catch (Exception e) {
                running = false;
                end("呼叫失败：" + shortMsg(e));
                cleanup();
                return;
            }
            startPoll();
        }, "call-dial").start();
    }

    /** 接起来：把后端那条通话置为 active，声音通道同时开。 */
    public void accept(Context ui, Comments.CallInfo in, Listener l) {
        this.listener = l;
        this.caller = false;
        this.callId = in.id;
        this.peerUid = in.from;
        this.peerName = in.fromName;
        this.peerAvatar = in.fromAvatar;
        this.connected = false;
        this.wentLive = false;
        this.connectedAt = 0;
        this.speaker = false;
        this.muted = false;
        running = true;
        startedAt = System.currentTimeMillis();
        status("正在接通…");

        new Thread(() -> {
            try {
                Comments.callAnswer(callId, "");
            } catch (Exception e) {
                running = false;
                end("接听失败：" + shortMsg(e));
                cleanup();
                return;
            }
            goLive(System.currentTimeMillis());
            startPoll();
        }, "call-accept").start();
    }

    private void startPoll() {
        if (pollThread != null) return;
        pollThread = new Thread(() -> {
            while (running) {
                try {
                    // 还没接通时勤问一点（0.4 秒），接通后只关心对方挂没挂，就放慢到 1.5 秒
                    Thread.sleep(connected ? 1500 : 400);
                } catch (InterruptedException e) {
                    return;
                }
                if (!running) return;
                Comments.CallInfo s;
                try {
                    s = Comments.callState(callId);
                    pollFails = 0;
                } catch (Exception e) {
                    if (++pollFails == 5) status("通话状态读不到，检查网络");
                    continue;
                }
                if (s == null) continue;
                if (s.ended()) {
                    running = false;
                    end("对方已挂断");
                    cleanup();
                    return;
                }
                if ("active".equals(s.state) && !connected) {
                    goLive(s.answeredAt);
                }
                if (!connected && System.currentTimeMillis() - startedAt > 75000) {
                    running = false;
                    Comments.callEnd(callId);
                    end("ringing".equals(s.state) ? "无人接听" : "没接通，再拨一次");
                    cleanup();
                    return;
                }
            }
        }, "call-poll");
        pollThread.start();
    }

    /** 双方都到 active 才开麦：先从没人听的一侧出声没意义。 */
    private void goLive(long at) {
        connected = true;
        wentLive = true;
        LIVE.put(callId, at > 0 ? at : System.currentTimeMillis());
        connectedAt = at > 0 ? at : System.currentTimeMillis();
        startAudio();
        Log.d(TAG, "live at " + connectedAt);
        MAIN.post(() -> {
            if (listener != null) {
                listener.onConnected(connectedAt);
                listener.onStatus("已接通");
            }
        });
    }

    /**
     * 先上 Realtime 直推（延迟只有几十毫秒）；连不上或中途断了再退回后端中转，
     * 宁可慢一点，也不能整通没声音。
     */
    private void startAudio() {
        if (rt != null || relay != null) return;
        if (RtAudio.usable()) {
            rt = new RtAudio(ctx, callId, Comments.rtUrl(), "call-", new RtAudio.Cb() {
                @Override public void onState(String text) {
                    // 只说一次「已接通」，别盖掉界面上的计时
                    if (text != null && text.startsWith("语音通道")) status(text);
                }

                @Override public void onDead(String why) {
                    if (!running) return;
                    RtAudio old = rt;
                    rt = null;
                    if (old != null) old.stop();
                    status((why == null ? "语音通道断了" : why) + "，改走后端中转");
                    startRelay();
                }
            });
            rt.setMuted(muted);
            rt.setSpeaker(speaker);
            rt.start();
        } else {
            startRelay();
        }
    }

    private void startRelay() {
        if (relay != null) return;
        relay = new RelayAudio(ctx, callId, peerUid, text -> MAIN.post(() -> {
            if (listener != null) listener.onStatus(text);
        }));
        relay.setMuted(muted);
        relay.setSpeaker(speaker);
        relay.start();
    }

    public void hangup() {
        if (!running) {
            cleanup();
            return;
        }
        running = false;
        Comments.callEnd(callId);
        end("已挂断");
        cleanup();
    }

    public void decline(Comments.CallInfo in) {
        Comments.callDecline(in.id);
        end("已拒绝");
    }

    private void cleanup() {
        if (relay != null) {
            relay.stop();
            relay = null;
        }
        if (rt != null) {
            rt.stop();
            rt = null;
        }
        connected = false;
        pollThread = null;
    }

    public void release() {
        if (running) hangup();
        else cleanup();
        synchronized (VoiceCall.class) {
            if (current == this) current = null;
        }
    }

    private void status(String s) {
        MAIN.post(() -> {
            if (listener != null) listener.onStatus(s);
        });
    }

    private void end(String reason) {
        MAIN.post(() -> {
            if (listener != null) listener.onEnded(reason);
        });
    }

    private static String shortMsg(Throwable e) {
        String m = e == null ? "" : String.valueOf(e.getMessage());
        if (m.length() > 60) m = m.substring(0, 60) + "…";
        return m.isEmpty() ? "网络异常" : m;
    }
}
