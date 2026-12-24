package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.zxcv10336.blogadmin.ui.Pics;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 说说里的链接：从正文里认出第一个地址，抓一次页面标题与简介，画成一张长方形小卡。
 * 结果按地址缓存在本机，第二次打开不再联网。
 */
public final class LinkCard {

    /** 只认 http(s) 和 www 开头，中文标点当分隔符。 */
    private static final Pattern URL = Pattern.compile(
            "(?:https?://|www\\.)[^\\s\\u4e00-\\u9fff，。、；：！？（）【】「」《》“”]+");

    /** 链接前面写《标题》时，标题就不用抓了。 */
    private static final Pattern TITLED = Pattern.compile("《([^》]{1,60})》");

    /** 抓卡片在后台线程，取在上屏线程：必须并发安全，普通 HashMap 并发写会打转。 */
    private static final java.util.concurrent.ConcurrentHashMap<String, Meta> MEM =
            new java.util.concurrent.ConcurrentHashMap<>();

    private LinkCard() {
    }

    static final class Meta {
        String title = "";
        String desc = "";
        String image = "";
        String host = "";
    }

    private static final class Parts {
        TextView title;
        TextView host;
        TextView desc;
        ImageView thumb;
        int seq;
    }

    // ---------------- 文本识别 ----------------

    /** 取正文里第一个链接，没有就返回 null。 */
    public static String pickUrl(String text) {
        if (text == null || text.isEmpty()) return null;
        Matcher m = URL.matcher(text);
        if (!m.find()) return null;
        String u = m.group();
        // 尾巴上粘的标点砍掉
        while (u.length() > 0 && ".,;:!?)]}'\"、，。；：！？）】".indexOf(u.charAt(u.length() - 1)) >= 0) {
            u = u.substring(0, u.length() - 1);
        }
        if (u.startsWith("www.")) u = "https://" + u;
        return u.length() > 8 ? u : null;
    }

    /** 链接前面最近的《标题》。 */
    public static String pickTitle(String text, String url) {
        if (text == null) return null;
        int at = text.indexOf(url);
        if (at < 0) at = text.length();
        String head = text.substring(Math.max(0, at - 90), at);
        Matcher m = TITLED.matcher(head);
        String found = null;
        while (m.find()) found = m.group(1);
        return found == null ? null : found.trim();
    }

    public static String hostOf(String url) {
        try {
            java.net.URI u = java.net.URI.create(url);
            String h = u.getHost();
            if (h == null || h.isEmpty()) return url;
            return h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception e) {
            return url;
        }
    }

    // ---------------- 视图 ----------------

    /** 往容器里放一张卡片；正文没链接就把容器藏起来。 */
    public static void attach(ViewGroup box, String text) {
        if (box == null) return;
        String url = pickUrl(text);
        if (url == null) {
            box.setVisibility(View.GONE);
            box.removeAllViews();
            return;
        }
        box.setVisibility(View.VISIBLE);
        View card = box.getChildCount() > 0 ? box.getChildAt(0) : null;
        if (card == null) {
            card = create(box.getContext());
            box.addView(card, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        fill(box.getContext(), card, url, pickTitle(text, url));
    }

    private static View create(Context ctx) {
        float d = ctx.getResources().getDisplayMetrics().density;
        int pad = Math.round(10 * d);

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_glass_field);
        card.setPadding(pad, pad, pad, pad);

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        card.addView(left, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(ctx);
        title.setTextSize(12.5f);
        title.setTextColor(Skin.ink(ctx));
        title.setTypeface(title.getTypeface(), Typeface.BOLD);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        left.addView(title);

        TextView host = new TextView(ctx);
        host.setTextSize(9.5f);
        host.setTextColor(Skin.inkFaint(ctx));
        host.setSingleLine(true);
        host.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hp.topMargin = Math.round(2 * d);
        left.addView(host, hp);

        TextView desc = new TextView(ctx);
        desc.setTextSize(10.5f);
        desc.setTextColor(Skin.inkSoft(ctx));
        desc.setMaxLines(2);
        desc.setEllipsize(TextUtils.TruncateAt.END);
        desc.setVisibility(View.GONE);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dp.topMargin = Math.round(3 * d);
        left.addView(desc, dp);

        ImageView thumb = new ImageView(ctx);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.setBackgroundResource(R.drawable.bg_dm_img);
        thumb.setVisibility(View.GONE);
        int size = Math.round(54 * d);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(size, size);
        tp.leftMargin = Math.round(10 * d);
        card.addView(thumb, tp);

        Parts p = new Parts();
        p.title = title;
        p.host = host;
        p.desc = desc;
        p.thumb = thumb;
        card.setTag(p);
        return card;
    }

    private static void fill(Context ctx, View card, String url, String knownTitle) {
        Object tag = card.getTag();
        if (!(tag instanceof Parts)) return;
        final Parts p = (Parts) tag;
        final int seq = ++p.seq;

        String host = hostOf(url);
        p.title.setText(knownTitle != null && !knownTitle.isEmpty() ? knownTitle : "读取链接…");
        p.host.setText(host);
        p.desc.setVisibility(View.GONE);
        p.thumb.setVisibility(View.GONE);
        p.thumb.setImageDrawable(null);
        p.thumb.setTag(null);

        final View cardView = card;
        fetch(ctx, url, meta -> {
            if (p.seq != seq) return; // 这一格已经被别的说说复用了
            String t = knownTitle != null && !knownTitle.isEmpty() ? knownTitle
                    : (meta.title == null || meta.title.isEmpty() ? host : meta.title);
            p.title.setText(t);
            p.host.setText(host);
            if (meta.desc != null && !meta.desc.isEmpty()) {
                p.desc.setText(meta.desc);
                p.desc.setVisibility(View.VISIBLE);
            }
            if (meta.image != null && !meta.image.isEmpty()) {
                Pics.load(p.thumb, meta.image, 10);
                p.thumb.setVisibility(View.VISIBLE);
            }
            cardView.setContentDescription(t + " " + host);
        });
    }

    // ---------------- 抓取 ----------------

    interface Cb {
        void ok(Meta meta);
    }

    private static void fetch(Context ctx, String url, Cb cb) {
        Meta hit = MEM.get(url);
        if (hit != null) {
            cb.ok(hit);
            return;
        }
        final String key = "link:" + Integer.toHexString(url.hashCode());
        String disk = Prefs.get(ctx).loadDraft(key);
        if (disk != null) {
            try {
                JSONObject o = new JSONObject(disk);
                Meta m = new Meta();
                m.title = o.optString("title", "");
                m.desc = o.optString("desc", "");
                m.image = o.optString("image", "");
                m.host = o.optString("host", hostOf(url));
                MEM.put(url, m);
                cb.ok(m);
                return;
            } catch (Exception ignored) {
            }
        }

        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            Meta m = crawl(app, url);
            if (m == null) {
                m = new Meta();
                m.host = hostOf(url);
                m.title = hostOf(url);
                m.desc = "没能读取这个页面的信息";
            }
            if (m.host == null || m.host.isEmpty()) m.host = hostOf(url);
            MEM.put(url, m);
            try {
                Prefs.get(app).saveDraft(key, new JSONObject()
                        .put("title", m.title).put("desc", m.desc)
                        .put("image", m.image).put("host", m.host).toString());
            } catch (Exception ignored) {
            }
            final Meta done = m;
            U.ui(() -> cb.ok(done));
        }, "link-card").start();
    }

    private static Meta crawl(Context ctx, String url) {
        try {
            OkHttpClient http = Net.client(ctx).newBuilder()
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .callTimeout(9, TimeUnit.SECONDS)
                    .build();
            Request req = new Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android) BlogAdmin/" + BuildConfig.VERSION_NAME)
                    .header("Accept", "text/html,application/xhtml+xml")
                    .build();
            Response resp = http.newCall(req).execute();
            String html = "";
            try {
                if (resp.body() != null) html = resp.body().string();
            } catch (Exception ignored) {
            }
            resp.close();
            if (html.isEmpty()) return null;
            if (html.length() > 300000) html = html.substring(0, 300000);

            Meta m = new Meta();
            m.host = hostOf(url);
            m.title = first(meta(html, "og:title"), meta(html, "twitter:title"), tag(html));
            m.desc = first(meta(html, "og:description"), meta(html, "twitter:description"),
                    meta(html, "description"));
            String img = first(meta(html, "og:image"), meta(html, "twitter:image"));
            if (!img.isEmpty()) m.image = absolute(url, img);
            m.title = clean(m.title);
            m.desc = clean(m.desc);
            if (m.title.isEmpty()) m.title = m.host;
            if (m.desc.length() > 120) m.desc = m.desc.substring(0, 120) + "…";
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    private static String first(String... vals) {
        for (String v : vals) if (v != null && !v.trim().isEmpty()) return v.trim();
        return "";
    }

    /** 在 meta 标签里找某个 property/name 对应的 content。 */
    private static String meta(String html, String key) {
        Pattern tag = Pattern.compile("<meta\\b[^>]*>", Pattern.CASE_INSENSITIVE);
        Matcher t = tag.matcher(html);
        while (t.find()) {
            String one = t.group();
            if (!one.toLowerCase(java.util.Locale.ROOT).contains(key.toLowerCase(java.util.Locale.ROOT))) continue;
            Matcher c = Pattern.compile("content\\s*=\\s*[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE)
                    .matcher(one);
            if (c.find()) return c.group(1);
        }
        return "";
    }

    private static String tag(String html) {
        Matcher m = Pattern.compile("<title[^>]*>(.*?)</title>",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(html);
        return m.find() ? m.group(1) : "";
    }

    private static String clean(String s) {
        if (s == null) return "";
        String r = s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'")
                .replace("&nbsp;", " ").replace("&#8211;", "–").replace("&#8212;", "—")
                .replace("&#8230;", "…");
        r = r.replaceAll("\\s+", " ").trim();
        return r;
    }

    private static String absolute(String base, String href) {
        try {
            return java.net.URI.create(base).resolve(href).toString();
        } catch (Exception e) {
            return href;
        }
    }
}
