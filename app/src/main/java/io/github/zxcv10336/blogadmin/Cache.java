package io.github.zxcv10336.blogadmin;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 落盘的界面缓存：私信、通知、会话列表这些「上次长什么样」先存一份在本地，
 * 下次进来直接铺出来，网络回来再替换。写盘全部在后台线程，读是同步的小文件读。
 */
public final class Cache {

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ui-cache");
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    private static volatile File dir;

    // 内存层：同一份内容反复进页面（返回、切标签）时不再读盘、不再解析
    private static final int MEM_ENTRIES = 48;
    private static final long MEM_CHARS = 1_500_000L;
    /** 正文缓存上限 24MB，超了按最久没读过的淘汰，别让缓存自己长成几百兆。 */
    private static final long DISK_LIMIT = 24L * 1024 * 1024;
    private static final java.util.concurrent.atomic.AtomicInteger WRITES =
            new java.util.concurrent.atomic.AtomicInteger();
    private static final java.util.LinkedHashMap<String, String> MEM =
            new java.util.LinkedHashMap<>(64, 0.75f, true);
    private static long memChars;

    private Cache() {}

    private static File dir() {
        File d = dir;
        if (d != null) return d;
        synchronized (Cache.class) {
            if (dir == null) {
                dir = new File(App.ctx().getCacheDir(), "km");
                if (!dir.exists()) dir.mkdirs();
            }
            return dir;
        }
    }

    private static File file(String key) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < key.length() && sb.length() < 90; i++) {
            char c = key.charAt(i);
            sb.append((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') ? c : '_');
        }
        return new File(dir(), sb + ".json");
    }

    /** 同步读，调用方自己保证不在主线程处理大内容（几十 KB 的读很快，主线程也能接受）。 */
    public static String get(String key) {
        if (key == null || key.isEmpty()) return "";
        synchronized (MEM) {
            String hit = MEM.get(key);
            if (hit != null) return hit;
        }
        File f = file(key);
        if (!f.exists()) return "";
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(f.length(), 2L * 1024 * 1024)];
            int off = 0;
            while (off < buf.length) {
                int n = in.read(buf, off, buf.length - off);
                if (n <= 0) break;
                off += n;
            }
            String body = new String(buf, 0, off, StandardCharsets.UTF_8);
            memPut(key, body);
            return body;
        } catch (Exception e) {
            return "";
        }
    }

    private static void memPut(String key, String value) {
        if (value.length() > MEM_CHARS) return;
        synchronized (MEM) {
            String old = MEM.put(key, value);
            if (old != null) memChars -= old.length();
            memChars += value.length();
            java.util.Iterator<String> it = MEM.keySet().iterator();
            while ((MEM.size() > MEM_ENTRIES || memChars > MEM_CHARS) && it.hasNext()) {
                String k = it.next();
                String v = MEM.get(k);
                if (v != null) memChars -= v.length();
                it.remove();
            }
        }
    }

    public static void put(String key, String value) {
        if (key == null || key.isEmpty() || value == null) return;
        memPut(key, value);
        final String k = key;
        final String v = value;
        IO.execute(() -> {
            File f = file(k);
            File tmp = new File(f.getParentFile(), f.getName() + ".tmp");
            try (OutputStreamWriter w = new OutputStreamWriter(
                    new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
                w.write(v);
                w.flush();
            } catch (Exception e) {
                return;
            }
            // 先写临时文件再改名，避免读的时候拿到半截 JSON
            if (!tmp.renameTo(f)) {
                f.delete();
                tmp.renameTo(f);
            }
            // 每 40 次写入顺手整理一次容量，别每次写完都扫一遍目录
            if (WRITES.incrementAndGet() % 40 == 0) trimDisk();
        });
    }

    public static void remove(String key) {
        if (key == null || key.isEmpty()) return;
        final String k = key;
        synchronized (MEM) {
            String old = MEM.remove(k);
            if (old != null) memChars -= old.length();
        }
        IO.execute(() -> file(k).delete());
    }

    /** 缓存占用字节数（正文、私信、头像列表这些落盘文件）。 */
    public static long size() {
        return dirSize(dir()) + io.github.zxcv10336.blogadmin.ui.Pics.diskSize();
    }

    /** 递归算目录占用：OkHttp 的图片缓存是两级散列目录，不能只数一层文件。 */
    private static long dirSize(File d) {
        if (d == null) return 0;
        File[] fs = d.listFiles();
        if (fs == null) return 0;
        long sum = 0;
        for (File f : fs) sum += f.isDirectory() ? dirSize(f) : f.length();
        return sum;
    }

    /** 超过上限就从最久没写过的开始删，删到上限的八成，别在边界上反复触发。 */
    private static void trimDisk() {
        try {
            File[] fs = dir().listFiles();
            if (fs == null) return;
            long total = 0;
            for (File f : fs) if (f.isFile()) total += f.length();
            if (total <= DISK_LIMIT) return;
            java.util.Arrays.sort(fs, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            long target = (long) (DISK_LIMIT * 0.8);
            for (File f : fs) {
                if (total <= target) break;
                if (!f.isFile()) continue;
                long len = f.length();
                if (f.delete()) total -= len;
            }
        } catch (Throwable ignored) {
        }
    }

    /** 清空全部落盘缓存：只删缓存目录，不动登录态、足迹和下载。 */
    public static void clearAll() {
        synchronized (MEM) {
            MEM.clear();
            memChars = 0;
        }
        try {
            io.github.zxcv10336.blogadmin.ui.Pics.evictDisk();
        } catch (Throwable ignored) {
        }
        File[] fs = dir().listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isFile()) f.delete();
        }
    }

    public static String sizeText(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(java.util.Locale.CHINA, "%.1f KB", bytes / 1024.0);
        return String.format(java.util.Locale.CHINA, "%.1f MB", bytes / 1048576.0);
    }
}
