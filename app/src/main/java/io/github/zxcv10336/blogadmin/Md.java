package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import android.text.style.UnderlineSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import java.io.InputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 极简原生 Markdown 渲染：标题、段落、粗体、行内代码、链接、图片、引用、列表、代码块、音视频。
 * 不引入 WebView，阅读页全部是原生 View。
 */
public final class Md {

    private static final Pattern HEADING = Pattern.compile("^(#{1,4})\\s+(.*)$");
    private static final Pattern IMAGE = Pattern.compile("^!\\[([^\\]]*)]\\(([^)]+)\\)\\s*$");
    private static final Pattern MEDIA = Pattern.compile("<(audio|video|iframe)[^>]*src=\"([^\"]+)\"[^>]*>");
    private static final Pattern LIST = Pattern.compile("^\\s*([-*+]|\\d+[.)])\\s+(.*)$");

    private static OkHttpClient http;

    private Md() {
    }

    public static void render(Context ctx, LinearLayout box, String md, String siteBase) {
        box.removeAllViews();
        if (md == null) md = "";
        String[] lines = md.replace("\r\n", "\n").replace("\r", "\n").split("\n", -1);

        StringBuilder para = new StringBuilder();
        StringBuilder code = new StringBuilder();
        boolean inCode = false;

        for (String raw : lines) {
            String line = raw;
            String trim = line.trim();

            if (inCode) {
                if (trim.startsWith("```")) {
                    addCode(ctx, box, code.toString());
                    code.setLength(0);
                    inCode = false;
                } else {
                    code.append(line).append('\n');
                }
                continue;
            }
            if (trim.startsWith("```")) {
                flushPara(ctx, box, para, siteBase);
                inCode = true;
                continue;
            }
            if (trim.isEmpty()) {
                flushPara(ctx, box, para, siteBase);
                continue;
            }
            if (trim.startsWith("<!--")) continue;
            if (trim.matches("^(-{3,}|\\*{3,}|_{3,})$")) {
                flushPara(ctx, box, para, siteBase);
                addDivider(ctx, box);
                continue;
            }

            Matcher h = HEADING.matcher(trim);
            if (h.matches()) {
                flushPara(ctx, box, para, siteBase);
                addHeading(ctx, box, h.group(1).length(), h.group(2), siteBase);
                continue;
            }

            Matcher img = IMAGE.matcher(trim);
            if (img.matches()) {
                flushPara(ctx, box, para, siteBase);
                addImage(ctx, box, resolve(img.group(2), siteBase));
                continue;
            }

            Matcher media = MEDIA.matcher(trim);
            if (media.find()) {
                flushPara(ctx, box, para, siteBase);
                addMedia(ctx, box, media.group(1), resolve(media.group(2), siteBase));
                continue;
            }

            if (trim.startsWith(">")) {
                flushPara(ctx, box, para, siteBase);
                addQuote(ctx, box, trim.replaceAll("^>\\s?", ""), siteBase);
                continue;
            }

            Matcher li = LIST.matcher(line);
            if (li.matches()) {
                flushPara(ctx, box, para, siteBase);
                addList(ctx, box, li.group(1), li.group(2), siteBase);
                continue;
            }

            if (para.length() > 0) para.append('\n');
            para.append(trim);
        }

        if (inCode && code.length() > 0) addCode(ctx, box, code.toString());
        flushPara(ctx, box, para, siteBase);
    }

    private static void flushPara(Context ctx, LinearLayout box, StringBuilder para, String base) {
        if (para.length() == 0) return;
        String text = para.toString().trim();
        para.setLength(0);
        if (text.isEmpty()) return;
        TextView tv = body(ctx);
        tv.setText(inline(ctx, text, base));
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        add(box, tv, 14);
    }

    private static void addHeading(Context ctx, LinearLayout box, int level, String text, String base) {
        float size = level <= 1 ? 23f : level == 2 ? 20f : level == 3 ? 17.5f : 16f;
        TextView tv = body(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLineSpacing(0, 1.35f);
        tv.setText(inline(ctx, text, base));
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        add(box, tv, level <= 2 ? 26 : 22);
    }

    private static void addQuote(Context ctx, LinearLayout box, String text, String base) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        View bar = new View(ctx);
        bar.setBackgroundColor(color(ctx, R.color.brand));
        row.addView(bar, new LinearLayout.LayoutParams(dp(ctx, 3), ViewGroup.LayoutParams.MATCH_PARENT));

        TextView tv = body(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tv.setTextColor(color(ctx, R.color.ink_soft));
        tv.setText(inline(ctx, text, base));
        tv.setPadding(dp(ctx, 12), 0, 0, 0);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        add(box, row, 16);
    }

    private static void addList(Context ctx, LinearLayout box, String marker, String text, String base) {
        TextView tv = body(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        boolean ordered = Character.isDigit(marker.charAt(0));
        String prefix = ordered ? marker.replace(")", ".") + "  " : "·  ";
        tv.setText(inline(ctx, prefix + text, base));
        tv.setPadding(dp(ctx, 8), 0, 0, 0);
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        add(box, tv, 8);
    }

    private static void addCode(Context ctx, LinearLayout box, String code) {
        TextView tv = new TextView(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextColor(color(ctx, R.color.ink_soft));
        tv.setLineSpacing(dp(ctx, 3), 1.35f);
        tv.setText(code.trim());
        int p = dp(ctx, 13);
        tv.setPadding(p, p, p, p);
        tv.setTextIsSelectable(true);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(ctx, R.color.surface_alt));
        bg.setCornerRadius(dp(ctx, 12));
        tv.setBackground(bg);
        add(box, tv, 14);
    }

    private static void addDivider(Context ctx, LinearLayout box) {
        View v = new View(ctx);
        v.setBackgroundColor(color(ctx, R.color.line));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 0.7f)));
        lp.topMargin = dp(ctx, 16);
        lp.bottomMargin = dp(ctx, 6);
        box.addView(v, lp);
    }

    private static void addMedia(Context ctx, LinearLayout box, String kind, String url) {
        String label = "audio".equals(kind) ? "音频" : ("video".equals(kind) ? "视频" : "外部内容");
        TextView tv = new TextView(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTextColor(color(ctx, R.color.brand));
        tv.setText("▶ " + label + " · 在浏览器打开");
        tv.setGravity(Gravity.CENTER);
        int p = dp(ctx, 14);
        tv.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(ctx, R.color.surface_alt));
        bg.setCornerRadius(dp(ctx, 12));
        tv.setBackground(bg);
        tv.setOnClickListener(v -> open(ctx, url));
        add(box, tv, 16);
    }

    private static void addImage(Context ctx, LinearLayout box, String url) {
        ImageView iv = new ImageView(ctx);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(ctx, R.color.surface_alt));
        bg.setCornerRadius(dp(ctx, 10));
        iv.setBackground(bg);
        iv.setMinimumHeight(dp(ctx, 80));
        add(box, iv, 18);

        new Thread(() -> {
            Bitmap bm = fetch(url, dp(ctx, 1200));
            if (bm != null) U.ui(() -> {
                iv.setMinimumHeight(0);
                iv.setImageBitmap(bm);
                iv.setBackground(null);
            });
        }, "md-image").start();
    }

    private static void add(LinearLayout box, View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(box.getContext(), topDp);
        box.addView(v, lp);
    }

    private static TextView body(Context ctx) {
        TextView tv = new TextView(ctx);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        tv.setTextColor(color(ctx, R.color.ink));
        tv.setLineSpacing(dp(ctx, 6), 1.55f);
        tv.setIncludeFontPadding(false);
        return tv;
    }

    private static CharSequence inline(Context ctx, String text, String base) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        Matcher m = Pattern.compile(
                "\\[([^\\]]+)]\\(([^)]+)\\)|\\*\\*([^*]+)\\*\\*|`([^`]+)`|(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)")
                .matcher(text);
        int last = 0;
        while (m.find()) {
            if (m.start() > last) out.append(text, last, m.start());
            if (m.group(1) != null) {
                String label = m.group(1);
                String url = resolve(m.group(2), base);
                int s = out.length();
                out.append(label);
                out.setSpan(new LinkSpan(ctx, url), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new UnderlineSpan(), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(color(ctx, R.color.brand)), s, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(3) != null) {
                int s = out.length();
                out.append(m.group(3));
                out.setSpan(new StyleSpan(Typeface.BOLD), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(4) != null) {
                int s = out.length();
                out.append(m.group(4));
                out.setSpan(new TypefaceSpan("monospace"), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(color(ctx, R.color.brand)), s, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(5) != null) {
                int s = out.length();
                out.append(m.group(5));
                out.setSpan(new StyleSpan(Typeface.ITALIC), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            last = m.end();
        }
        if (last < text.length()) out.append(text, last, text.length());
        return out;
    }

    private static final class LinkSpan extends ClickableSpan {
        private final Context ctx;
        private final String url;

        LinkSpan(Context ctx, String url) {
            this.ctx = ctx;
            this.url = url;
        }

        @Override
        public void updateDrawState(TextPaint ds) {
            ds.setUnderlineText(true);
        }

        @Override
        public void onClick(View widget) {
            open(ctx, url);
        }
    }

    private static void open(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            ctx.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    private static String resolve(String url, String base) {
        if (url == null) return "";
        if (url.startsWith("http://") || url.startsWith("https://")) return url;
        if (base == null) base = "";
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (!url.startsWith("/")) url = "/" + url;
        return base + url;
    }

    private static Bitmap fetch(String url, int maxWidth) {
        try {
            if (http == null) {
                http = new OkHttpClient.Builder()
                        .connectTimeout(15, TimeUnit.SECONDS)
                        .readTimeout(30, TimeUnit.SECONDS)
                        .build();
            }
            Request req = new Request.Builder().url(url)
                    .header("User-Agent", "Yunshangyi-BlogAdmin").build();
            try (Response r = http.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) return null;
                InputStream in = r.body().byteStream();
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeStream(in, null, bounds);
                in.close();

                int sample = 1;
                while (bounds.outWidth / sample > maxWidth) sample *= 2;

                Response r2 = http.newCall(req).execute();
                if (!r2.isSuccessful() || r2.body() == null) return null;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                return BitmapFactory.decodeStream(r2.body().byteStream(), null, opts);
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static int color(Context ctx, int id) {
        return ContextCompat.getColor(ctx, id);
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
