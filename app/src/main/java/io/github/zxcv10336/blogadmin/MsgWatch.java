package io.github.zxcv10336.blogadmin;

import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 前台消息看守：App 开着的时候每 20 秒把「通知 + 私信会话」取一遍，
 * 有新消息就把底栏角标和消息页一起更新，不用退出重进、也不用下拉刷新。
 * 只在有界面的时候跑，退到后台就停，不吃流量。
 */
public final class MsgWatch {

    public interface OnData {
        void onData(List<Comments.Notice> notices, int noticeUnread,
                    List<Comments.DmConv> convs, int convUnread);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<OnData> LISTENERS = new CopyOnWriteArrayList<>();
    private static final long PERIOD = 20_000L;

    private static volatile boolean running = false;
    private static volatile boolean busy = false;

    /** 最近一次拿到的数据：新加的监听先吃这一口，界面不用等下一轮。 */
    private static List<Comments.Notice> lastNotices;
    private static int lastNoticeUnread;
    private static List<Comments.DmConv> lastConvs;
    private static int lastConvUnread;

    private MsgWatch() {}

    public static void add(OnData l) {
        if (l == null) return;
        LISTENERS.addIfAbsent(l);
        if (lastNotices != null || lastConvs != null) {
            l.onData(lastNotices, lastNoticeUnread, lastConvs, lastConvUnread);
        }
    }

    public static void remove(OnData l) {
        LISTENERS.remove(l);
    }

    public static void start() {
        if (running) return;
        running = true;
        MAIN.postDelayed(TICK, 1200);
    }

    public static void stop() {
        running = false;
        MAIN.removeCallbacks(TICK);
    }

    /** 刚发完消息、刚点掉一条通知时，马上再取一次。 */
    public static void kick() {
        if (!running) return;
        MAIN.removeCallbacks(TICK);
        MAIN.postDelayed(TICK, 400);
    }

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            if (!running) return;
            poll();
            MAIN.postDelayed(this, PERIOD);
        }
    };

    private static void poll() {
        if (busy || !Account.loggedIn() || !Comments.configured()) return;
        busy = true;
        new Thread(() -> {
            List<Comments.Notice> notices = null;
            int nu = 0;
            List<Comments.DmConv> convs = null;
            int cu = 0;
            try {
                notices = Comments.noticesSync();
                nu = Comments.lastNoticeUnread;
            } catch (Exception ignored) {
            }
            try {
                convs = Comments.threadsSync();
                cu = Comments.lastThreadsUnread;
            } catch (Exception ignored) {
            }
            busy = false;
            if (notices == null && convs == null) return;
            final List<Comments.Notice> fn = notices;
            final List<Comments.DmConv> fc = convs;
            final int fnu = nu, fcu = cu;
            MAIN.post(() -> {
                if (fn != null) { lastNotices = fn; lastNoticeUnread = fnu; }
                if (fc != null) { lastConvs = fc; lastConvUnread = fcu; }
                for (OnData l : LISTENERS) l.onData(fn, fnu, fc, fcu);
            });
        }, "msg-watch").start();
    }
}
