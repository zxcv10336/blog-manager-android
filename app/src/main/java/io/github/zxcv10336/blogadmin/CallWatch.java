package io.github.zxcv10336.blogadmin;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

/**
 * 来电看守：App 在前台时每 2 秒问一次有没有人打过来。
 * 语音通话必须马上响，靠 10 分钟一次的后台闹钟来不及，所以只在 foreground 轮询。
 */
public final class CallWatch {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean running;
    private static String ringingId = "";

    private CallWatch() {
    }

    public static void start(Activity act) {
        if (running) return;
        if (!Account.loggedIn()) return;
        running = true;
        tick(act);
    }

    public static void stop() {
        running = false;
        MAIN.removeCallbacksAndMessages(null);
    }

    /** 通话页自己占了屏幕，别再叠第二层来电。 */
    public static void clearRinging() {
        ringingId = "";
    }

    private static void tick(final Activity act) {
        if (!running) return;
        if (act == null || act.isFinishing()) {
            running = false;
            return;
        }
        if (VoiceCall.busy()) {
            MAIN.postDelayed(() -> tick(act), 2000);
            return;
        }
        new Thread(() -> {
            Comments.CallInfo in = null;
            try {
                in = Comments.callIncoming();
            } catch (Exception ignored) {
            }
            final Comments.CallInfo call = in;
            MAIN.post(() -> {
                if (!running) return;
                if (call != null && !call.id.equals(ringingId)) {
                    ringingId = call.id;
                    if (act instanceof CallActivity) {
                        // 已经在通话页，交给页面自己处理
                    } else {
                        CallActivity.incoming(act, call);
                    }
                }
                MAIN.postDelayed(() -> tick(act), 2000);
            });
        }, "call-watch").start();
    }
}
