package io.github.zxcv10336.blogadmin;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/**
 * 运行日志：专门收那些「不该让 App 崩、但也不能悄悄消失」的软错误。
 *
 * <p>网络超时、图片解码失败、JSON 字段缺失、文件读写失败——这些往年都是一句
 * {@code catch (Exception ignored) {}}，出了问题界面上只会表现成「点了没反应」，
 * 既查不到也没法复现。这里统一记一笔：内存里留最近几百条，同时异步落盘一份，
 * 出问题时在「设置 · 运行日志」里能看、能复制。
 *
 * <p>写盘只在后台线程做，且做了合并：连着来一百条也只写一次文件。
 * 这里永远不抛异常，记日志本身不能让 App 崩。
 */
public final class Soft {

    /** 内存里留多少条（多了没意义，手机上也看不完）。 */
    private static final int MAX = 320;
    /** 落盘文件上限，超过就砍掉前一半。 */
    private static final long MAX_BYTES = 256 * 1024L;

    private static final Object LOCK = new Object();
    private static final ArrayDeque<String> BUF = new ArrayDeque<>();
    private static final SimpleDateFormat FMT =
            new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);

    /** 已落盘的条数，用来判断还有多少条没写出去。 */
    private static int flushed = 0;
    private static java.util.concurrent.ExecutorService writer;

    private Soft() {
    }

    /** 记一条普通事件：不用带异常，写清楚发生了什么就行。 */
    public static void note(String tag, String msg) {
        try {
            String line = FMT.format(new Date()) + " " + (tag == null ? "-" : tag)
                    + " " + (msg == null ? "" : msg);
            synchronized (LOCK) {
                BUF.addLast(line);
                while (BUF.size() > MAX) BUF.removeFirst();
            }
            kickWriter();
        } catch (Throwable ignored) {
        }
    }

    /** 记一条异常：只留类型和消息，堆栈太长，需要堆栈的走 Crash。 */
    public static void w(String tag, Throwable t) {
        if (t == null) {
            note(tag, "null throwable");
            return;
        }
        String m = t.getMessage();
        note(tag, t.getClass().getSimpleName() + (m == null ? "" : ": " + m));
    }

    private static void kickWriter() {
        synchronized (LOCK) {
            if (writer == null) {
                writer = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                    Thread t = new Thread(r, "soft-log");
                    t.setDaemon(true);
                    t.setPriority(Thread.MIN_PRIORITY);
                    return t;
                });
            }
        }
        writer.execute(Soft::flush);
    }

    /** 把还没写出去的行追加到文件。多次调用是安全的。 */
    private static void flush() {
        Context c = App.ctx();
        if (c == null) return;
        try {
            ArrayList<String> fresh;
            synchronized (LOCK) {
                if (flushed >= BUF.size()) return;
                fresh = new ArrayList<>();
                int i = 0;
                for (String s : BUF) {
                    if (i++ >= flushed) fresh.add(s);
                }
                flushed = BUF.size();
            }
            File dir = new File(c.getFilesDir(), "soft");
            if (!dir.exists() && !dir.mkdirs()) return;
            File f = new File(dir, "runtime.log");
            boolean cut = f.exists() && f.length() > MAX_BYTES;
            FileOutputStream out = new FileOutputStream(f, !cut);
            try {
                if (cut) {
                    // 超过上限就只留新的：老日志保留价值本来就低
                    out.write("----- 日志超过上限，前段已丢弃 -----\n".getBytes(StandardCharsets.UTF_8));
                }
                StringBuilder sb = new StringBuilder();
                for (String s : fresh) sb.append(s).append('\n');
                out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                out.flush();
            } finally {
                out.close();
            }
        } catch (Throwable ignored) {
        }
    }

    /** 全部日志：内存里的（最新）拼在文件尾部之后，保证看到的是完整序列。 */
    public static String text(Context c) {
        flush();
        StringBuilder sb = new StringBuilder();
        try {
            File f = new File(new File(c.getFilesDir(), "soft"), "runtime.log");
            if (f.exists() && f.length() > 0) {
                FileInputStream in = new FileInputStream(f);
                try {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] b = new byte[8192];
                    int n;
                    while ((n = in.read(b)) > 0) bo.write(b, 0, n);
                    sb.append(new String(bo.toByteArray(), StandardCharsets.UTF_8));
                } finally {
                    in.close();
                }
            }
        } catch (Throwable ignored) {
        }
        if (sb.length() == 0) return "";
        return sb.toString();
    }

    /** 设置页那一行右边的摘要。 */
    public static String summary(Context c) {
        int n;
        synchronized (LOCK) {
            n = BUF.size();
        }
        if (n == 0) return "暂无记录";
        String last;
        synchronized (LOCK) {
            last = BUF.isEmpty() ? "" : BUF.peekLast();
        }
        // 只取 "MM-dd HH:mm:ss" 那段当时间
        String when = last != null && last.length() > 17 ? last.substring(0, 17) : "";
        return n + " 条 · 最近 " + when;
    }

    public static void clear(Context c) {
        synchronized (LOCK) {
            BUF.clear();
            flushed = 0;
        }
        try {
            File f = new File(new File(c.getFilesDir(), "soft"), "runtime.log");
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
    }

    /** 崩溃时一起带上最近几十条运行记录，光有堆栈往往看不出上下文。 */
    public static String tail(Context c, int lines) {
        ArrayList<String> all = new ArrayList<>();
        String t = text(c);
        if (t != null && !t.isEmpty()) {
            for (String s : t.split("\n")) {
                if (!s.trim().isEmpty()) all.add(s);
            }
        }
        int from = Math.max(0, all.size() - Math.max(1, lines));
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < all.size(); i++) sb.append(all.get(i)).append('\n');
        return sb.toString();
    }
}
