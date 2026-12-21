package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Xml;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 只读站点模式：直接读站点根目录的 atom.xml 拿全部文章（标题、链接、发布时间、正文 HTML）。
 * 一个请求就够，不需要 GitHub、不需要 Token，也不消耗 GitHub 的匿名额度。
 */
public final class SiteFeed {

    public interface Cb {
        void ok(List<Post> posts, boolean fromCache);
        void fail(String msg);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static List<Post> CACHE = new ArrayList<>();

    private SiteFeed() {}

    public static boolean isSiteMode() {
        return Prefs.get(App.ctx()).siteOnly();
    }

    /** 已在本次进程里读过就直接用，阅读页不必再请求一次。 */
    public static Post find(String path) {
        for (Post p : CACHE) if (p.path.equals(path)) return p;
        return null;
    }

    public static void load(final Context ctx, final Cb cb) {
        new Thread(() -> {
            String base = Prefs.get(ctx).site();
            List<Post> cached = readCache(ctx);
            String err = null;
            List<Post> posts = null;
            try {
                posts = fetch(base + "/atom.xml");
            } catch (Exception e) {
                err = Comments.msgOf(e);
            }
            if (posts != null && !posts.isEmpty()) {
                CACHE = posts;
                writeCache(ctx, posts);
                final List<Post> done = posts;
                MAIN.post(() -> cb.ok(done, false));
                return;
            }
            if (!cached.isEmpty()) {
                CACHE = cached;
                MAIN.post(() -> cb.ok(cached, true));
                return;
            }
            final String message = err == null ? "站点没有 atom.xml" : err;
            MAIN.post(() -> cb.fail(message));
        }, "site-feed").start();
    }

    private static List<Post> fetch(String feedUrl) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(feedUrl).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "BlogAdmin/" + BuildConfig.VERSION_NAME);
        c.setInstanceFollowRedirects(true);
        int code = c.getResponseCode();
        if (code >= 400) throw new Exception("HTTP " + code);
        InputStream in = c.getInputStream();
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) buf.write(b, 0, n);
        in.close();
        c.disconnect();
        String xml = new String(buf.toByteArray(), StandardCharsets.UTF_8);

        List<Post> out = new ArrayList<>();
        XmlPullParser p = Xml.newPullParser();
        p.setInput(new java.io.StringReader(xml));
        int ev = p.getEventType();
        String title = null, link = null, date = null, html = null, category = null;
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                String name = p.getName();
                if ("entry".equals(name)) {
                    title = link = date = html = category = null;
                } else if ("title".equals(name)) {
                    title = text(p);
                } else if ("link".equals(name)) {
                    String href = p.getAttributeValue(null, "href");
                    if (href != null && !href.isEmpty()) link = href;
                } else if ("published".equals(name) || "updated".equals(name)) {
                    String t = text(p);
                    if (date == null || "published".equals(name)) date = t;
                } else if ("content".equals(name)) {
                    html = text(p);
                } else if ("category".equals(name)) {
                    String term = p.getAttributeValue(null, "term");
                    if (term != null && !term.isEmpty()) {
                        if (category == null) category = term;
                    }
                }
            } else if (ev == XmlPullParser.END_TAG && "entry".equals(p.getName())) {
                if (link != null && !link.isEmpty()) {
                    Post one = toPost(title, link, date, html);
                    if (category != null) one.bookTitle = category;
                    out.add(one);
                }
            }
            ev = p.next();
        }
        return out;
    }

    private static String text(XmlPullParser p) {
        try { return p.nextText(); } catch (Exception e) { return ""; }
    }

    private static Post toPost(String title, String link, String date, String html) {
        Post post = new Post();
        post.siteMode = true;
        post.html = html == null ? "" : html;
        post.permalink = pathOf(link);
        post.path = post.permalink;
        post.title = title == null || title.trim().isEmpty() ? post.slug() : title.trim();
        post.date = date == null ? "" : date;
        post.raw = "";
        post.desc = Html2Md.plain(post.html, 80);
        post.url = link;
        return post;
    }

    /** https://host/blog/x/ → /blog/x/ */
    private static String pathOf(String link) {
        try {
            URL u = new URL(link);
            String path = u.getPath();
            if (path == null || path.isEmpty()) path = "/";
            return path.endsWith("/") ? path : path + "/";
        } catch (Exception e) {
            return "/";
        }
    }

    private static File cacheFile(Context ctx) {
        return new File(ctx.getCacheDir(), "site-feed-v2.json");
    }

    private static void writeCache(Context ctx, List<Post> posts) {
        try {
            JSONArray arr = new JSONArray();
            for (Post p : posts) {
                arr.put(new JSONObject()
                        .put("title", p.title)
                        .put("path", p.path)
                        .put("date", p.date)
                        .put("desc", p.desc)
                        .put("url", p.url == null ? "" : p.url)
                        .put("book", p.bookTitle == null ? "" : p.bookTitle)
                        .put("html", p.html == null ? "" : p.html));
            }
            try (FileOutputStream fo = new FileOutputStream(cacheFile(ctx))) {
                fo.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    private static List<Post> readCache(Context ctx) {
        List<Post> out = new ArrayList<>();
        File f = cacheFile(ctx);
        if (!f.exists()) return out;
        try (FileInputStream fi = new FileInputStream(f)) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = fi.read(b)) > 0) buf.write(b, 0, n);
            JSONArray arr = new JSONArray(new String(buf.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Post p = new Post();
                p.siteMode = true;
                p.title = o.optString("title");
                p.path = o.optString("path");
                p.permalink = p.path;
                p.date = o.optString("date");
                p.desc = o.optString("desc");
                p.url = o.optString("url");
                p.html = o.optString("html");
                p.bookTitle = o.optString("book");
                out.add(p);
            }
        } catch (Exception ignored) {
        }
        return out;
    }
}
