package io.github.zxcv10336.blogadmin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.webkit.MimeTypeMap;

import androidx.core.app.NotificationCompat;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 文章里的附件、音频、视频、安装包落盘。
 *
 * 以前用系统 DownloadManager，靠 setDestinationUri(file://...) 指定落盘位置。
 * Android 10 起 DownloadManager 不再接受应用指定的 file:// 目标，enqueue 直接抛异常，
 * 而这里又 catch 住了什么都不做——于是「点重下」看起来毫无反应，下载管理里永远停在
 * 「下载中或已取消」。现在改成自己拉：HttpURLConnection + Range 续传，
 * 进度、速度、失败原因都能显示，也不受系统下载器被禁用的影响。
 */
public final class DownloadKit {

    public static final int STATE_WAIT = 0;
    public static final int STATE_RUN = 1;
    public static final int STATE_DONE = 2;
    public static final int STATE_FAIL = 3;
    public static final int STATE_PAUSE = 4;

    /** 会被当成「附件」直接下载的扩展名。 */
    private static final String[] EXTS = {
            "pdf", "zip", "rar", "7z", "tar", "gz",
            "apk", "exe", "dmg",
            "doc", "docx", "ppt", "pptx", "xls", "xlsx", "csv", "txt", "md",
            "epub", "mobi", "azw3", "kepub",
            "mp3", "m4a", "wav", "flac", "aac", "ogg",
            "mp4", "mkv", "mov", "webm", "avi"
    };

    public static class Item {
        public String name = "";
        public String url = "";
        public String path = "";
        public long time = 0;

        public int state = STATE_DONE;
        public long done = 0;
        public long total = 0;
        public long speed = 0;
        public String error = "";

        public File file() {
            return path == null || path.isEmpty() ? null : new File(path);
        }

        public long size() {
            File f = file();
            return f != null && f.exists() ? f.length() : 0;
        }

        public int percent() {
            if (state == STATE_DONE) return 100;
            if (total <= 0) return 0;
            long p = done * 100 / total;
            return (int) Math.max(1, Math.min(99, p));
        }
    }

    /** 下载状态变化时回调，一律在主线程。 */
    public interface Listener {
        void onDownloadChanged();
    }

    private static final Object LOCK = new Object();
    private static final Map<String, Item> TASKS = new LinkedHashMap<>();
    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private static final String CHANNEL = "dl";

    private DownloadKit() {
    }

    // ---------------------------------------------------------------- 监听

    public static void watch(Listener l) {
        if (l != null && !LISTENERS.contains(l)) LISTENERS.add(l);
    }

    public static void unwatch(Listener l) {
        LISTENERS.remove(l);
    }

    private static void notifyChanged() {
        UI.post(() -> {
            for (Listener l : LISTENERS) {
                try {
                    l.onDownloadChanged();
                } catch (Exception ignored) {
                }
            }
        });
    }

    // ---------------------------------------------------------------- 规则

    public static boolean isFile(String url) {
        String ext = extOf(url);
        if (ext.isEmpty()) return false;
        for (String e : EXTS) if (e.equals(ext)) return true;
        return false;
    }

    public static String extOf(String url) {
        if (url == null) return "";
        String u = url;
        int q = u.indexOf('?');
        if (q > 0) u = u.substring(0, q);
        int h = u.indexOf('#');
        if (h > 0) u = u.substring(0, h);
        int slash = u.lastIndexOf('/');
        int dot = u.lastIndexOf('.');
        if (dot < 0 || dot < slash) return "";
        String ext = u.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.length() > 5 ? "" : ext;
    }

    /** 从 URL 猜一个能落盘的文件名。 */
    public static String nameOf(String url, String fallback) {
        String base = "文件";
        try {
            String u = url == null ? "" : url;
            int q = u.indexOf('?');
            if (q > 0) u = u.substring(0, q);
            int slash = u.lastIndexOf('/');
            if (slash >= 0 && slash < u.length() - 1) base = u.substring(slash + 1);
        } catch (Exception ignored) {
        }
        base = safe(base);
        if (base.isEmpty()) base = fallback == null ? "文件" : fallback;
        if (!base.contains(".")) {
            String ext = extOf(url);
            if (!ext.isEmpty()) base = base + "." + ext;
        }
        return base;
    }

    private static String safe(String name) {
        return (name == null ? "" : name).replaceAll("[/\\\\:*?\"<>|]", "_").trim();
    }

    public static File dir(Context ctx) {
        File d = ctx.getExternalFilesDir("download");
        if (d == null) d = new File(ctx.getFilesDir(), "download");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** 已经下完就返回本地文件，没有就返回 null。 */
    public static File existing(Context ctx, String url) {
        synchronized (LOCK) {
            Item t = TASKS.get(url);
            if (t != null && t.state == STATE_DONE) {
                File f = t.file();
                if (f != null && f.exists() && f.length() > 0) return f;
            }
        }
        for (Item it : list(ctx)) {
            if (it.url.equals(url)) {
                File f = it.file();
                if (f != null && f.exists() && f.length() > 0) return f;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- 开始 / 暂停

    public static void start(Context ctx, String url, String name) {
        if (ctx == null || url == null || url.isEmpty()) return;
        final Context app = ctx.getApplicationContext();
        synchronized (LOCK) {
            Item t = TASKS.get(url);
            if (t != null && (t.state == STATE_RUN || t.state == STATE_WAIT)) return;
            if (t == null) {
                t = new Item();
                t.url = url;
                String nm = safe(name);
                if (nm.isEmpty()) nm = nameOf(url, "文件");
                t.name = nm;
                t.path = new File(dir(app), nm).getAbsolutePath();
                t.time = System.currentTimeMillis();
                TASKS.put(url, t);
            } else {
                t.time = System.currentTimeMillis();
            }
            t.state = STATE_WAIT;
            t.error = "";
            t.speed = 0;
            File done = t.file();
            if (done != null && done.exists() && done.length() > 0) {
                t.state = STATE_DONE;
                t.done = t.total = done.length();
                notifyChanged();
                return;
            }
        }
        notifyChanged();
        POOL.submit(() -> run(app, url));
        DownloadService.ensure(app);
    }

    /** 暂停：线程读到标志后退出，已下的字节留在 .part 里，下次续传。 */
    public static void pause(String url) {
        synchronized (LOCK) {
            Item t = TASKS.get(url);
            if (t == null) return;
            if (t.state == STATE_RUN || t.state == STATE_WAIT) t.state = STATE_PAUSE;
        }
        notifyChanged();
    }

    // ---------------------------------------------------------------- 干活

    private static void run(Context ctx, String url) {
        Item t;
        synchronized (LOCK) {
            t = TASKS.get(url);
            if (t == null || t.state == STATE_PAUSE) return;
            t.state = STATE_RUN;
        }
        notifyChanged();

        File target = new File(t.path);
        File part = new File(t.path + ".part");
        HttpURLConnection conn = null;
        try {
            long have = part.exists() ? part.length() : 0;
            long total = 0;

            conn = open(url, have);
            int code = conn.getResponseCode();

            // 416：要的区间比文件还大，说明 .part 坏了，删掉重来
            if (code == 416) {
                part.delete();
                close(conn);
                have = 0;
                conn = open(url, 0);
                code = conn.getResponseCode();
            }
            if (code != 200 && code != 206) {
                throw new IOException("HTTP " + code + reasonOf(code));
            }
            if (code == 200) {
                // 服务端不认 Range，只能从头下
                have = 0;
                if (part.exists()) part.delete();
            }
            long len = conn.getContentLength();
            if (len > 0) total = code == 206 ? have + len : len;
            synchronized (LOCK) {
                t.total = total;
                t.done = have;
            }

            long lastEmit = 0;
            long lastBytes = have;
            long lastAt = System.currentTimeMillis();
            long done = have;

            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(part, true)) {
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    synchronized (LOCK) {
                        Item cur = TASKS.get(url);
                        if (cur != t || t.state == STATE_PAUSE) throw new InterruptedException("paused");
                    }
                    out.write(buf, 0, n);
                    done += n;
                    long now = System.currentTimeMillis();
                    if (now - lastEmit >= 260) {
                        long dt = Math.max(1, now - lastAt);
                        long inst = (done - lastBytes) * 1000 / dt;
                        synchronized (LOCK) {
                            t.done = done;
                            t.speed = t.speed <= 0 ? inst : (t.speed * 2 + inst) / 3;
                        }
                        notifyChanged();
                        lastEmit = now;
                        lastBytes = done;
                        lastAt = now;
                    }
                }
            }

            if (target.exists()) target.delete();
            if (!part.renameTo(target)) throw new IOException("落盘失败：改名不成");

            synchronized (LOCK) {
                t.state = STATE_DONE;
                t.done = t.total = target.length();
                t.speed = 0;
            }
            record(ctx, t);
            notifyDone(ctx, t);
            notifyChanged();
        } catch (InterruptedException e) {
            synchronized (LOCK) {
                if (t.state != STATE_PAUSE) t.state = STATE_PAUSE;
                t.speed = 0;
            }
            notifyChanged();
        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg == null || msg.isEmpty()) msg = e.getClass().getSimpleName();
            synchronized (LOCK) {
                t.state = STATE_FAIL;
                t.speed = 0;
                t.error = msg;
            }
            notifyChanged();
        } finally {
            close(conn);
        }
    }

    private static HttpURLConnection open(String url, long from) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "BlogAdmin/" + BuildConfig.VERSION_NAME);
        c.setRequestProperty("Accept-Encoding", "identity");
        if (from > 0) c.setRequestProperty("Range", "bytes=" + from + "-");
        return c;
    }

    private static void close(HttpURLConnection c) {
        if (c != null) {
            try {
                c.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    private static String reasonOf(int code) {
        if (code == 403) return "（没有权限）";
        if (code == 404) return "（地址不存在）";
        if (code == 500 || code == 502 || code == 503) return "（服务器忙）";
        return "";
    }

    // ---------------------------------------------------------------- 记录

    private static void record(Context ctx, Item it) {
        try {
            JSONArray arr = new JSONArray(Prefs.get(ctx).downloads());
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!it.url.equals(o.optString("url"))) next.put(o);
            }
            next.put(new JSONObject()
                    .put("name", it.name)
                    .put("url", it.url)
                    .put("path", it.path)
                    .put("time", it.time));
            Prefs.get(ctx).saveDownloads(next.toString());
        } catch (Exception ignored) {
        }
    }

    public static List<Item> list(Context ctx) {
        List<Item> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        synchronized (LOCK) {
            for (Item it : TASKS.values()) {
                if (it.state == STATE_DONE) continue;
                out.add(it);
                seen.add(it.url);
            }
        }
        try {
            JSONArray arr = new JSONArray(Prefs.get(ctx).downloads());
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.name = o.optString("name");
                it.url = o.optString("url");
                it.path = o.optString("path");
                it.time = o.optLong("time");
                it.state = STATE_DONE;
                if (seen.contains(it.url)) continue;
                File f = it.file();
                it.done = it.total = f != null && f.exists() ? f.length() : 0;
                out.add(it);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    /** 当前正在跑的任务数，外部用来决定要不要提示「后台还在下」。 */
    public static int running() {
        int n = 0;
        synchronized (LOCK) {
            for (Item it : TASKS.values()) if (it.state == STATE_RUN || it.state == STATE_WAIT) n++;
        }
        return n;
    }

    public static void forget(Context ctx, Item item) {
        if (item == null) return;
        synchronized (LOCK) {
            Item t = TASKS.get(item.url);
            if (t != null) {
                t.state = STATE_PAUSE;
                TASKS.remove(item.url);
            }
        }
        try {
            JSONArray arr = new JSONArray(Prefs.get(ctx).downloads());
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!item.url.equals(o.optString("url"))) next.put(o);
            }
            Prefs.get(ctx).saveDownloads(next.toString());
        } catch (Exception ignored) {
        }
        File f = item.file();
        if (f != null && f.exists()) f.delete();
        File part = item.path == null ? null : new File(item.path + ".part");
        if (part != null && part.exists()) part.delete();
        notifyChanged();
    }

    // ---------------------------------------------------------------- 打开 / 文案

    public static String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        int dot = n.lastIndexOf('.');
        if (dot >= 0 && dot < n.length() - 1) {
            String ext = n.substring(dot + 1);
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (m != null && !m.isEmpty()) return m;
        }
        if (n.endsWith(".md")) return "text/plain";
        if (n.endsWith(".epub")) return "application/epub+zip";
        if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
        return "application/octet-stream";
    }

    public static void open(Context ctx, File file, String name) {
        String mime = mimeOf(name);
        // 装包这一步最常见的「点了没反应」就是没给「安装未知应用」授权，先引过去
        if ("application/vnd.android.package-archive".equals(mime) && !UpdateManager.canInstall(ctx)) {
            U.toast(ctx, "请先允许「安装未知应用」，再回来点一次打开");
            UpdateManager.askInstallPermission(ctx);
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", file);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) {
            U.toast(ctx, "没有能打开这种文件的应用，文件在 " + file.getAbsolutePath());
        }
    }

    public static String sizeText(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.CHINA, "%.0f KB", bytes / 1024f);
        return String.format(Locale.CHINA, "%.1f MB", bytes / 1024f / 1024f);
    }

    /** 给阅读页的附件卡片用：本机是否已经有一份。 */
    public static String localSize(Context ctx, String url) {
        File f = existing(ctx, url);
        return f == null ? "" : sizeText(f.length());
    }

    // ---------------------------------------------------------------- 通知

    private static void notifyDone(Context ctx, Item t) {
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "下载",
                        NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("附件、安装包下载完成");
                nm.createNotificationChannel(ch);
            }
            Intent i = new Intent(ctx, DownloadsActivity.class);
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification n = new NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("下载完成")
                    .setContentText(t.name + " · " + sizeText(t.total))
                    .setAutoCancel(true)
                    .setContentIntent(pi)
                    .build();
            nm.notify(t.url.hashCode(), n);
        } catch (Exception ignored) {
        }
    }

    /**
     * 外链兜底：没有扩展名的下载地址（/releases/assets/123、?id=45 这类）
     * 先发一个 Range: bytes=0-0 探一次 Content-Type，是文件就在软件内下，是网页才交给浏览器。
     * 这样「下载」这一步永远不落到系统下载器或浏览器手里。
     */
    public static void tryInternal(Context ctx, String url, Runnable elseOpen) {
        if (ctx == null || url == null || url.isEmpty()) return;
        final Context app = ctx.getApplicationContext();
        if (isFile(url)) {
            start(ctx, url, nameOf(url, "附件"));
            U.toast(ctx, "已在软件内开始下载，可在「我的 → 下载管理」里看");
            return;
        }
        POOL.submit(() -> {
            boolean file = probeFile(url);
            UI.post(() -> {
                if (file) {
                    start(app, url, nameOf(url, "附件"));
                    U.toast(app, "已在软件内开始下载，可在「我的 → 下载管理」里看");
                } else if (elseOpen != null) {
                    elseOpen.run();
                }
            });
        });
    }

    private static boolean probeFile(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(4500);
            c.setReadTimeout(4500);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Range", "bytes=0-0");
            c.setRequestProperty("Accept-Encoding", "identity");
            c.setRequestProperty("User-Agent", "BlogAdmin/" + BuildConfig.VERSION_NAME);
            int code = c.getResponseCode();
            if (code != 200 && code != 206) return false;
            String cd = c.getHeaderField("Content-Disposition");
            if (cd != null && cd.toLowerCase(Locale.ROOT).contains("attachment")) return true;
            String ct = c.getContentType();
            if (ct == null) return false;
            ct = ct.toLowerCase(Locale.ROOT).trim();
            if (ct.startsWith("text/") || ct.contains("html") || ct.contains("json")
                    || ct.contains("javascript") || ct.contains("xml")) return false;
            return ct.startsWith("application/") || ct.startsWith("audio/")
                    || ct.startsWith("video/") || ct.startsWith("font/")
                    || ct.startsWith("binary/") || ct.startsWith("multipart/");
        } catch (Exception e) {
            return false;
        } finally {
            close(c);
        }
    }

    /** 把状态翻成人话，界面直接用。 */
    public static String stateText(Item it) {
        switch (it.state) {
            case STATE_WAIT:
                return "等待中";
            case STATE_RUN: {
                StringBuilder sb = new StringBuilder();
                if (it.total > 0) {
                    sb.append(sizeText(it.done)).append(" / ").append(sizeText(it.total));
                    sb.append(" · ").append(it.percent()).append("%");
                } else {
                    sb.append(sizeText(it.done));
                }
                if (it.speed > 0) sb.append(" · ").append(sizeText(it.speed)).append("/s");
                return sb.toString();
            }
            case STATE_DONE:
                return sizeText(it.size());
            case STATE_FAIL:
                return "失败：" + (it.error == null || it.error.isEmpty() ? "未知原因" : it.error);
            case STATE_PAUSE:
                return it.done > 0 ? "已暂停 · " + sizeText(it.done) : "已暂停";
            default:
                return "";
        }
    }
}
