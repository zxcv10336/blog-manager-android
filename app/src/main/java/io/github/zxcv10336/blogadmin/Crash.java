package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.Locale;

/**
 * 崩溃兜底：把未捕获异常的现场写进 files/crash/last.txt。
 *
 * 只记录，不拦截——原来的默认处理照常走，系统该杀还是杀。
 * 记下来的东西在「我的 · 软件设置 · 崩溃日志」里能看、能复制、能清空。
 */
public final class Crash {

    /** 最多留几份历史，防止反复崩把存储写满。 */
    private static final int KEEP = 3;

    private Crash() {}

    public static void install() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                write(App.ctx(), t, e);
            } catch (Throwable ignored) {
            }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "crash");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File lastFile(Context c) {
        return new File(dir(c), "last.txt");
    }

    private static void write(Context c, Thread t, Throwable e) {
        if (c == null) return;
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
        Date now = new Date();

        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        pw.println("time: " + fmt.format(now));
        pw.println("version: " + BuildConfig.VERSION_NAME + "（" + BuildConfig.VERSION_CODE + "）");
        pw.println("device: " + Build.MANUFACTURER + " " + Build.MODEL + " / Android " + Build.VERSION.RELEASE
                + "（" + Build.VERSION.SDK_INT + "）");
        pw.println("thread: " + (t == null ? "?" : t.getName()));
        e.printStackTrace(pw);
        pw.flush();
        String text = sw.toString();

        try {
            writeFile(lastFile(c), text);
            String name = "crash-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.CHINA).format(now) + ".txt";
            writeFile(new File(dir(c), name), text);
            prune(c);
        } catch (Throwable ignored) {
        }
    }

    private static void writeFile(File f, String text) throws IOException {
        try (FileOutputStream os = new FileOutputStream(f)) {
            os.write(text.getBytes(StandardCharsets.UTF_8));
            os.flush();
        }
    }

    private static void prune(Context c) {
        File[] files = dir(c).listFiles((d, n) -> n.startsWith("crash-") && n.endsWith(".txt"));
        if (files == null || files.length <= KEEP) return;
        Arrays.sort(files, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < files.length - KEEP; i++) {
            // 删不掉就留着，下次再说
            files[i].delete();
        }
    }

    /** 整份现场。没有记录时返回空串。 */
    public static String text(Context c) {
        if (c == null) return "";
        File f = lastFile(c);
        if (!f.exists()) return "";
        try (InputStream in = new java.io.FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    /** 一行摘要，给设置项右边显示：`12-24 20:41 空指针`。 */
    public static String summary(Context c) {
        String all = text(c);
        if (all.isEmpty()) return "暂无记录";
        String time = "";
        String exc = "";
        for (String line : all.split("\n")) {
            if (line.startsWith("time: ")) {
                String s = line.substring(6).trim();
                if (s.length() >= 16) time = s.substring(5, 16);   // MM-dd HH:mm
            }
            if (exc.isEmpty() && !line.startsWith(" ") && line.contains("Exception")) {
                String s = line.trim();
                int colon = s.indexOf(':');
                String head = colon > 0 ? s.substring(0, colon) : s;
                int dot = head.lastIndexOf('.');
                exc = dot >= 0 ? head.substring(dot + 1) : head;
            }
            if (exc.isEmpty() && !line.startsWith(" ") && line.contains("Error")) {
                String s = line.trim();
                int colon = s.indexOf(':');
                String head = colon > 0 ? s.substring(0, colon) : s;
                int dot = head.lastIndexOf('.');
                exc = dot >= 0 ? head.substring(dot + 1) : head;
            }
        }
        if (time.isEmpty() && exc.isEmpty()) return "有记录";
        return (time + " " + exc).trim();
    }

    public static int count(Context c) {
        File[] files = dir(c).listFiles((d, n) -> n.endsWith(".txt"));
        return files == null ? 0 : files.length;
    }

    public static void clear(Context c) {
        File[] files = dir(c).listFiles();
        if (files == null) return;
        for (File f : files) f.delete();
    }
}
