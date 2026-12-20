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
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    public static void put(String key, String value) {
        if (key == null || key.isEmpty() || value == null) return;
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
        });
    }

    public static void remove(String key) {
        if (key == null || key.isEmpty()) return;
        final String k = key;
        IO.execute(() -> file(k).delete());
    }
}
