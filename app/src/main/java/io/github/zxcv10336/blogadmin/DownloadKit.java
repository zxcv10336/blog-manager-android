package io.github.zxcv10336.blogadmin;

import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.webkit.MimeTypeMap;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 文章里的附件、音频、视频落盘。
 * 走系统 DownloadManager，下载完在「下载管理」里能看到、能打开、能删。
 */
public final class DownloadKit {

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

        public File file() {
            return path == null || path.isEmpty() ? null : new File(path);
        }

        public long size() {
            File f = file();
            return f != null && f.exists() ? f.length() : 0;
        }
    }

    private DownloadKit() {
    }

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

    /** 已经下过就返回本地文件，没有就返回 null。 */
    public static File existing(Context ctx, String url) {
        for (Item it : list(ctx)) {
            if (it.url.equals(url)) {
                File f = it.file();
                if (f != null && f.exists() && f.length() > 0) return f;
            }
        }
        return null;
    }

    public static void start(Context ctx, String url, String name) {
        String nm = safe(name);
        if (nm.isEmpty()) nm = nameOf(url, "文件");
        File out = new File(dir(ctx), unique(nm));
        record(ctx, nm, url, out);

        DownloadManager dm = (DownloadManager) ctx.getSystemService(Context.DOWNLOAD_SERVICE);
        if (dm == null) return;
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
        r.setTitle(nm);
        r.setDescription("升卿 · 保存到下载管理");
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        r.setMimeType(mimeOf(nm));
        r.setDestinationUri(Uri.fromFile(out));
        try {
            dm.enqueue(r);
        } catch (Exception ignored) {
            // 极少数机型不让写外部目录，退回缓存目录由阅读页自己拉
        }
    }

    private static String unique(String name) {
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        return base + "-" + System.currentTimeMillis() % 100000 + ext;
    }

    private static void record(Context ctx, String name, String url, File file) {
        try {
            JSONArray arr = new JSONArray(Prefs.get(ctx).downloads());
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!url.equals(o.optString("url"))) next.put(o);
            }
            next.put(new JSONObject()
                    .put("name", name)
                    .put("url", url)
                    .put("path", file.getAbsolutePath())
                    .put("time", System.currentTimeMillis()));
            Prefs.get(ctx).saveDownloads(next.toString());
        } catch (Exception ignored) {
        }
    }

    public static List<Item> list(Context ctx) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(Prefs.get(ctx).downloads());
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject o = arr.getJSONObject(i);
                Item it = new Item();
                it.name = o.optString("name");
                it.url = o.optString("url");
                it.path = o.optString("path");
                it.time = o.optLong("time");
                out.add(it);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void forget(Context ctx, Item item) {
        try {
            JSONArray arr = new JSONArray(Prefs.get(ctx).downloads());
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!item.url.equals(o.optString("url"))) next.put(o);
            }
            Prefs.get(ctx).saveDownloads(next.toString());
            File f = item.file();
            if (f != null && f.exists()) f.delete();
        } catch (Exception ignored) {
        }
    }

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
        try {
            Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", file);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mimeOf(name));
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
}
