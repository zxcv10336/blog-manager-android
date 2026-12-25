package io.github.zxcv10336.blogadmin;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 统一的后台调度。
 *
 * <p>以前全项目一百多处都是 {@code new Thread(...).start()}：每个请求现开一条线程，
 * 列表一刷新同时冒出二三十条，线程创建/销毁本身就要几毫秒，还会跟图片下载抢 CPU；
 * 更麻烦的是线程里抛出的异常没人接，直接变成「点了没反应」。
 *
 * <p>这里给一个共享池：核心 3 条、最多 12 条、队列 512，满了就让调用方线程自己跑
 * （宁可慢一点，也不丢任务）。任务里抛出的异常统一记进运行日志，不会静默消失。
 *
 * <p>长驻循环（轮询、录音、通话、下载分片）不要用这里，那些必须各自持有一条线程。
 */
public final class Work {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final ExecutorService IO;

    static {
        final AtomicInteger seq = new AtomicInteger(1);
        ThreadFactory fac = r -> {
            Thread t = new Thread(r, "work-" + seq.getAndIncrement());
            t.setDaemon(true);
            // 比 UI 线程低一档：滚动时不跟渲染抢时间片
            t.setPriority(Thread.NORM_PRIORITY - 1);
            return t;
        };
        IO = new ThreadPoolExecutor(3, 12, 20L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(512), fac,
                // 队列满了不抛异常、也不丢任务：让提交任务的那条线程自己跑完
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    private Work() {
    }

    /** 丢一个短任务进共享池。异常会被记进运行日志，不会静默失败。 */
    public static void io(Runnable r) {
        if (r == null) return;
        try {
            IO.execute(() -> {
                try {
                    r.run();
                } catch (Throwable t) {
                    Soft.w("work", t);
                }
            });
        } catch (Throwable t) {
            Soft.w("work.submit", t);
        }
    }

    /** 带 tag 的版本：日志里能看出是哪个动作出的错。 */
    public static void io(Runnable r, String tag) {
        if (r == null) return;
        final String t0 = tag == null ? "work" : tag;
        try {
            IO.execute(() -> {
                try {
                    r.run();
                } catch (Throwable t) {
                    Soft.w(t0, t);
                }
            });
        } catch (Throwable t) {
            Soft.w(t0 + ".submit", t);
        }
    }

    /** 需要拿结果/取消时用这个（例如页面销毁时 cancel）。 */
    public static Future<?> submit(Runnable r) {
        if (r == null) return null;
        try {
            return IO.submit(() -> {
                try {
                    r.run();
                } catch (Throwable t) {
                    Soft.w("work", t);
                }
            });
        } catch (Throwable t) {
            Soft.w("work.submit", t);
            return null;
        }
    }

    /** 回主线程。界面已经销毁时由调用方自己判断，这里只负责切线程。 */
    public static void ui(Runnable r) {
        if (r == null) return;
        MAIN.post(r);
    }

    public static void uiDelayed(Runnable r, long delayMs) {
        if (r == null) return;
        MAIN.postDelayed(r, Math.max(0L, delayMs));
    }

    /** 池里现在有多少任务在排队/执行，调试和「网络诊断」里能看一眼。 */
    public static String stat() {
        if (!(IO instanceof ThreadPoolExecutor)) return "自定义池";
        ThreadPoolExecutor p = (ThreadPoolExecutor) IO;
        return "执行 " + p.getActiveCount() + " · 排队 " + p.getQueue().size()
                + " · 线程 " + p.getPoolSize();
    }
}
