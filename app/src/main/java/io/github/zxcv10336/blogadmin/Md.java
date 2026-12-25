package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.media.MediaPlayer;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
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
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.VideoView;

import io.github.zxcv10336.blogadmin.ui.Photos;

import androidx.core.content.ContextCompat;

import java.io.File;
import java.net.URL;
import java.util.Locale;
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
    private static final Pattern MEDIA = Pattern.compile(
            "<(video|audio|iframe)\\b[^>]*?\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE);
    /** 一整段只有一个链接、且指向文件时，画成附件卡片。 */
    private static final Pattern ATTACH = Pattern.compile("^\\[([^\\]]{1,80})]\\((\\S+)\\)$");
    private static final Pattern ATTACH_HTML = Pattern.compile(
            "^<a\\b[^>]*?href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>([^<]*)</a>$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LIST = Pattern.compile("^\\s*([-*+]|\\d+[.)])\\s+(.*)$");
    /** 图片夹在文字里的情况：![](...) 后面还跟着尺寸、存原图之类。 */
    private static final Pattern IMAGE_ANY = Pattern.compile("!\\[([^\\]]*)]\\(([^)\\s]+)\\)");

    private static OkHttpClient http;

    /**
     * 正文里夹生的 HTML（壁纸站的「点击看图 / 存原图」就是一手 &lt;a download&gt;&lt;img&gt;）先翻译成 Markdown。
     * 否则这些标签会被当普通文字原样打出来，图也出不来。
     */
    private static final Pattern H_A_IMG = Pattern.compile(
            "(?is)<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>\\s*<img\\b[^>]*src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>\\s*</a>");
    private static final Pattern H_IMG = Pattern.compile(
            "(?i)<img\\b[^>]*src\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>");
    private static final Pattern H_ANCHOR = Pattern.compile(
            "(?is)<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"'][^>]*>(.*?)</a>");
    private static final Pattern H_TAG = Pattern.compile(
            "(?i)</?[a-z][a-z0-9]*(\\s[^<>]*)?/?>");

    private static String htmlToMd(String s) {
        if (s == null) return "";
        if (s.indexOf('<') < 0) return s;
        // 代码块里的尖括号是示例，不能当标签洗掉：按 ``` 切开，只处理正文段
        String[] parts = s.split("```", -1);
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < parts.length; i++) {
            sb.append(i % 2 == 0 ? htmlOne(parts[i]) : parts[i]);
            if (i < parts.length - 1) sb.append("```");
        }
        return sb.toString();
    }

    private static String htmlOne(String s) {
        if (s.indexOf('<') < 0) return s;
        s = s.replaceAll("(?is)<!--.*?-->", "");
        s = H_A_IMG.matcher(s).replaceAll("![]($2)");
        s = H_IMG.matcher(s).replaceAll("![]($1)");
        s = H_ANCHOR.matcher(s).replaceAll("[$2]($1)");
        s = s.replaceAll("(?i)<br\\s*/?>", "\n");
        s = s.replaceAll("(?i)</(p|div|section|figure|figcaption|h[1-6]|li|tr)>", "\n\n");
        s = s.replaceAll("(?i)<hr\\s*/?>", "\n---\n");
        return H_TAG.matcher(s).replaceAll("");
    }

    private Md() {
    }

    public static void render(Context ctx, LinearLayout box, String md, String siteBase) {
        box.removeAllViews();
        md = htmlToMd(md);

        // 先把全文图片按出现顺序收成一份图集：点开任意一张都能左右翻，和说说用同一个界面
        final java.util.List<String> gallery = new java.util.ArrayList<>();
        Matcher gm = Pattern.compile("!\\[[^\\]]*]\\(([^)\\s]+)").matcher(md);
        while (gm.find()) gallery.add(resolve(gm.group(1), siteBase));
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
            // 「1152 × 2047 · 存原图」这种尺寸注脚不再显示，改成图下的小按钮
            if (trim.matches("^[*_`\\s]*\\d{2,5}\\s*[×xX]\\s*\\d{2,5}.*$")) continue;

            // 图片外面套了链接（[![](x)](y)）先拆开，只留图片本身
            if (trim.contains("![")) {
                trim = trim.replaceAll(
                        "\\[!\\[([^\\]]*)]\\(([^)\\s]+)\\)]\\([^)]*\\)", "![$1]($2)");
            }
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
                addImage(ctx, box, resolve(img.group(2), siteBase), gallery);
                continue;
            }

            // 图片后面还挂着「1152 × 2047 · 存原图」时，图片照样画出来，剩下的当说明文字
            Matcher inlineImg = IMAGE_ANY.matcher(trim);
            if (inlineImg.find()) {
                flushPara(ctx, box, para, siteBase);
                int last = 0;
                do {
                    String before = trim.substring(last, inlineImg.start());
                    before = before.replaceAll("^[\\s·|\\-]+", "").replaceAll("[\\s·|\\-]+$", "");
                    if (!before.isEmpty() && !before.matches("[\\[\\]()*_·|\\-]+")) {
                        addText(ctx, box, before, siteBase);
                    }
                    addImage(ctx, box, resolve(inlineImg.group(2), siteBase), gallery);
                    last = inlineImg.end();
                } while (inlineImg.find());
                String after = trim.substring(last);
                after = after.replaceAll("^[\\s·|\\-]+", "").replaceAll("[\\s·|\\-]+$", "");
                if (!after.isEmpty() && !after.matches("[\\[\\]()*_·|\\-]+")) {
                    addText(ctx, box, after, siteBase);
                }
                continue;
            }

            Matcher attach = ATTACH.matcher(trim);
            if (attach.matches() && DownloadKit.isFile(attach.group(2))) {
                flushPara(ctx, box, para, siteBase);
                addAttachment(ctx, box, resolve(attach.group(2), siteBase), attach.group(1));
                continue;
            }
            Matcher attachHtml = ATTACH_HTML.matcher(trim);
            if (attachHtml.matches() && DownloadKit.isFile(attachHtml.group(1))) {
                flushPara(ctx, box, para, siteBase);
                String label = attachHtml.group(2).trim();
                addAttachment(ctx, box, resolve(attachHtml.group(1), siteBase),
                        label.isEmpty() ? DownloadKit.nameOf(attachHtml.group(1), "附件") : label);
                continue;
            }

            Matcher media = MEDIA.matcher(trim);
            if (media.find()) {
                flushPara(ctx, box, para, siteBase);
                String kind = media.group(1).toLowerCase(Locale.ROOT);
                String url = resolve(media.group(2), siteBase);
                if ("video".equals(kind)) addVideo(ctx, box, url);
                else if ("audio".equals(kind)) addAudio(ctx, box, url);
                else addMedia(ctx, box, kind, url);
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
        tv.setTypeface(Fonts.of(ctx, Fonts.themeKind(ctx), true));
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
        tv.setTypeface(Fonts.of(ctx, Fonts.MONO, false));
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

    /** 视频：原生 VideoView，16:9 盘子，点封面就开始播。 */
    private static void addVideo(Context ctx, LinearLayout box, String url) {
        FrameLayout frame = new FrameLayout(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF000000);
        bg.setCornerRadius(dp(ctx, 12));
        frame.setBackground(bg);
        frame.setClipToOutline(true);

        VideoView vv = new VideoView(ctx);
        MediaController mc = new MediaController(ctx);
        mc.setAnchorView(frame);
        vv.setMediaController(mc);
        frame.addView(vv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView play = new TextView(ctx);
        play.setText("▶");
        play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f);
        play.setTextColor(0xFFFFFFFF);
        play.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0x66000000);
        circle.setStroke(dp(ctx, 1), 0x55FFFFFF);
        play.setBackground(circle);
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(ctx, 56), dp(ctx, 56));
        plp.gravity = Gravity.CENTER;
        frame.addView(play, plp);

        int width = ctx.getResources().getDisplayMetrics().widthPixels - dp(ctx, 64);
        int height = Math.max(dp(ctx, 160), Math.round(width * 9f / 16f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height);
        lp.topMargin = dp(ctx, 16);
        box.addView(frame, lp);

        vv.setVideoPath(url);
        vv.setOnPreparedListener(mp -> mp.setLooping(false));
        vv.setOnCompletionListener(mp -> play.setVisibility(View.VISIBLE));
        play.setOnClickListener(v -> {
            play.setVisibility(View.GONE);
            vv.start();
        });
        frame.setOnClickListener(v -> {
            if (vv.isPlaying()) {
                vv.pause();
                play.setVisibility(View.VISIBLE);
            }
        });
        frame.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) {
                try { vv.stopPlayback(); } catch (Exception ignored) { }
            }
        });
    }

    /** 音频：一颗播放键、一条进度、一串时间，点一下就从头放。 */
    private static void addAudio(Context ctx, LinearLayout box, String url) {
        final MediaPlayer[] mp = new MediaPlayer[1];
        final Handler ui = new Handler(Looper.getMainLooper());

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(ctx, R.color.surface_alt));
        bg.setCornerRadius(dp(ctx, 14));
        card.setBackground(bg);
        int p = dp(ctx, 10);
        card.setPadding(p, p, p, p);

        final TextView btn = new TextView(ctx);
        btn.setText("▶");
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        btn.setTextColor(color(ctx, R.color.brand));
        btn.setGravity(Gravity.CENTER);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(color(ctx, R.color.surface));
        btn.setBackground(round);
        card.addView(btn, new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38)));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = dp(ctx, 12);
        card.addView(col, colLp);

        TextView name = new TextView(ctx);
        name.setText("音频");
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        name.setTextColor(color(ctx, R.color.ink));
        col.addView(name);

        final SeekBar bar = new SeekBar(ctx);
        bar.setMax(1000);
        col.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 26)));

        final TextView time = new TextView(ctx);
        time.setText("00:00");
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        time.setTextColor(color(ctx, R.color.ink_faint));
        col.addView(time);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 16);
        box.addView(card, lp);

        final Runnable tick = new Runnable() {
            @Override public void run() {
                if (mp[0] == null) return;
                try {
                    if (mp[0].isPlaying()) {
                        int pos = mp[0].getCurrentPosition();
                        int dur = Math.max(1, mp[0].getDuration());
                        bar.setProgress(pos * 1000 / dur);
                        time.setText(clock(pos) + " / " + clock(dur));
                    }
                } catch (Exception ignored) {
                }
                ui.postDelayed(this, 400);
            }
        };

        btn.setOnClickListener(v -> {
            if (mp[0] == null) {
                MediaPlayer player = new MediaPlayer();
                mp[0] = player;
                try {
                    player.setDataSource(url);
                    player.setOnPreparedListener(m -> {
                        try {
                            m.start();
                            btn.setText("❚❚");
                            time.setText("00:00 / " + clock(m.getDuration()));
                            ui.post(tick);
                        } catch (Exception ignored) {
                        }
                    });
                    player.setOnCompletionListener(m -> {
                        btn.setText("▶");
                        bar.setProgress(0);
                        try { m.seekTo(0); } catch (Exception ignored) { }
                    });
                    player.setOnErrorListener((m, what, extra) -> {
                        U.toast(ctx, "这段音频打不开，可以试试下载后本地播放");
                        btn.setText("▶");
                        return true;
                    });
                    player.prepareAsync();
                } catch (Exception e) {
                    U.toast(ctx, "音频加载失败");
                    mp[0] = null;
                }
                return;
            }
            try {
                if (mp[0].isPlaying()) {
                    mp[0].pause();
                    btn.setText("▶");
                } else {
                    mp[0].start();
                    btn.setText("❚❚");
                    ui.post(tick);
                }
            } catch (Exception ignored) {
            }
        });

        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (!fromUser || mp[0] == null) return;
                try {
                    mp[0].seekTo(mp[0].getDuration() * progress / 1000);
                } catch (Exception ignored) {
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });

        card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { }
            @Override public void onViewDetachedFromWindow(View v) {
                ui.removeCallbacksAndMessages(null);
                if (mp[0] != null) {
                    try { mp[0].release(); } catch (Exception ignored) { }
                    mp[0] = null;
                }
            }
        });
    }

    private static String clock(int ms) {
        int total = Math.max(0, ms) / 1000;
        return String.format(Locale.CHINA, "%02d:%02d", total / 60, total % 60);
    }

    /** 附件：一行名字一行说明，点一下进下载，已经下过就直接打开。 */
    private static void addAttachment(Context ctx, LinearLayout box, String url, String label) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(ctx, R.color.surface_alt));
        bg.setCornerRadius(dp(ctx, 14));
        row.setBackground(bg);
        int p = dp(ctx, 13);
        row.setPadding(p, p, p, p);

        TextView icon = new TextView(ctx);
        icon.setText("⤓");
        icon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f);
        icon.setTextColor(color(ctx, R.color.brand));
        icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(ctx, 30), dp(ctx, 30)));

        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = dp(ctx, 10);
        row.addView(col, colLp);

        TextView name = new TextView(ctx);
        name.setText(label);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        name.setTextColor(color(ctx, R.color.ink));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        col.addView(name);

        String ext = DownloadKit.extOf(url).toUpperCase(Locale.ROOT);
        TextView desc = new TextView(ctx);
        String size = DownloadKit.localSize(ctx, url);
        desc.setText((ext.isEmpty() ? "附件" : ext) + (size.isEmpty() ? " · 点击下载" : " · 已下载 " + size));
        desc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        desc.setTextColor(color(ctx, R.color.ink_faint));
        col.addView(desc);

        TextView go = new TextView(ctx);
        go.setText(size.isEmpty() ? "下载" : "打开");
        go.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        go.setTextColor(color(ctx, R.color.brand));
        row.addView(go);

        row.setOnClickListener(v -> open(ctx, url));
        add(box, row, 14);
    }

    private static void addImage(Context ctx, LinearLayout box, String url,
                                 java.util.List<String> gallery) {
        ImageView iv = new ImageView(ctx);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color(ctx, R.color.surface_alt));
        bg.setCornerRadius(dp(ctx, 10));
        iv.setBackground(bg);
        iv.setMinimumHeight(dp(ctx, 80));
        iv.setOnClickListener(v -> openPhoto(ctx, gallery, url));
        iv.setOnLongClickListener(v -> {
            saveImage(ctx, url);
            return true;
        });
        add(box, iv, 18);

        // 图脚：右下角一个小小的「存图」，长按图也可以
        TextView save = new TextView(ctx);
        save.setText("⤓ 存图");
        save.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        save.setTextColor(color(ctx, R.color.ink_faint));
        save.setGravity(Gravity.END);
        save.setPadding(0, dp(ctx, 4), dp(ctx, 2), dp(ctx, 4));
        save.setOnClickListener(v -> saveImage(ctx, url));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        box.addView(save, slp);

        TextView hint = new TextView(ctx);
        hint.setText("图片没加载出来 · 点一下重试");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        hint.setTextColor(color(ctx, R.color.ink_faint));
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(ctx, 6);
        box.addView(hint, hlp);
        hint.setVisibility(android.view.View.GONE);

        Runnable load = () -> {
            hint.setVisibility(android.view.View.GONE);
            Work.io(() -> {
                Bitmap bm = fetch(ctx, url, dp(ctx, 1200));
                U.ui(() -> {
                    if (bm != null) {
                        iv.setMinimumHeight(0);
                        iv.setImageBitmap(bm);
                        iv.setBackground(null);
                    } else {
                        hint.setVisibility(android.view.View.VISIBLE);
                    }
                });
            }, "md-image");
        };
        hint.setOnClickListener(v -> load.run());
        iv.setOnClickListener(v -> {
            if (iv.getDrawable() == null) load.run();
            else openPhoto(ctx, gallery, url);
        });
        load.run();
    }

    private static final String[] IMG_EXT =
            {".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".heic"};

    private static boolean isImageUrl(String url) {
        if (url == null) return false;
        String u = url.toLowerCase(Locale.ROOT);
        int q = u.indexOf('?');
        if (q > 0) u = u.substring(0, q);
        for (String e : IMG_EXT) if (u.endsWith(e)) return true;
        return false;
    }

    /** 存图：写进系统相册「Pictures/升卿」，相册里能直接找着。 */
    private static void saveImage(Context ctx, String url) {
        U.toast(ctx, "正在存…");
        Work.io(() -> {
            Bitmap bm = fetch(ctx, url, 4000);
            if (bm == null) {
                U.ui(() -> U.toast(ctx, "存不下，检查下网络"));
                return;
            }
            String shown;
            try {
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    android.content.ContentValues v = new android.content.ContentValues();
                    v.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME,
                            "shengqing-" + System.currentTimeMillis() + ".jpg");
                    v.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                    v.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/升卿");
                    v.put(android.provider.MediaStore.Images.Media.IS_PENDING, 1);
                    Uri out = ctx.getContentResolver().insert(
                            android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                    if (out == null) throw new Exception("相册不可写");
                    try (java.io.OutputStream os = ctx.getContentResolver().openOutputStream(out)) {
                        if (os == null) throw new Exception("相册不可写");
                        bm.compress(Bitmap.CompressFormat.JPEG, 96, os);
                    }
                    v.clear();
                    v.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0);
                    ctx.getContentResolver().update(out, v, null, null);
                    shown = "已存到相册 · Pictures/升卿";
                } else {
                    File dir = new File(ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES),
                            "升卿");
                    if (!dir.exists() && !dir.mkdirs()) throw new Exception("目录建不了");
                    File f = new File(dir, "shengqing-" + System.currentTimeMillis() + ".jpg");
                    try (java.io.FileOutputStream os = new java.io.FileOutputStream(f)) {
                        bm.compress(Bitmap.CompressFormat.JPEG, 96, os);
                    }
                    shown = "已存到 " + f.getAbsolutePath();
                }
            } catch (Exception e) {
                U.ui(() -> U.toast(ctx, "存图失败：" + e.getMessage()));
                return;
            }
            String msg = shown;
            U.ui(() -> U.toast(ctx, msg));
        }, "md-save");
    }

    /** 点开看大图：黑底、铺满、点一下关掉。 */
    /** 文章配图与说说配图共用一套看图界面（黑底 + 翻页 + 存相册）。 */
    private static void openPhoto(Context ctx, java.util.List<String> gallery, String url) {
        if (!(ctx instanceof android.app.Activity)) return;
        java.util.List<String> list = gallery == null || gallery.isEmpty()
                ? java.util.Collections.singletonList(url) : gallery;
        int idx = list.indexOf(url);
        if (idx < 0) {
            list = new java.util.ArrayList<>(list);
            list.add(0, url);
            idx = 0;
        }
        Photos.open((android.app.Activity) ctx, list, idx);
    }


    /** 普通一段字，跟着图片走的那种。 */
    private static void addText(Context ctx, LinearLayout box, String text, String base) {
        TextView tv = body(ctx);
        tv.setText(inline(ctx, text, base));
        tv.setMovementMethod(LinkMovementMethod.getInstance());
        add(box, tv, 8);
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
                out.append(inline(ctx, m.group(3), base));
                out.setSpan(new StyleSpan(Typeface.BOLD), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(4) != null) {
                int s = out.length();
                out.append(m.group(4));
                out.setSpan(new TypefaceSpan("monospace"), s, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(color(ctx, R.color.brand)), s, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (m.group(5) != null) {
                int s = out.length();
                out.append(inline(ctx, m.group(5), base));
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

    /** 站内链接在 App 里接着读；附件链接直接进下载；其余交给浏览器。 */
    private static void open(Context ctx, String url) {
        if (url == null || url.isEmpty()) return;
        if (DownloadKit.isFile(url)) {
            File local = DownloadKit.existing(ctx, url);
            if (local != null) {
                DownloadKit.open(ctx, local, local.getName());
            } else {
                DownloadKit.start(ctx, url, DownloadKit.nameOf(url, "附件"));
                U.toast(ctx, "已开始下载，可在「我的 → 下载管理」里看");
            }
            return;
        }
        if (isImageUrl(url)) {
            openPhoto(ctx, java.util.Collections.singletonList(url), url);
            return;
        }
        if (openInApp(ctx, url)) return;
        // 到这里还没定下来：先探一次类型，是文件就在软件内下，是网页才交出去
        DownloadKit.tryInternal(ctx, url, () -> {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                if (!(ctx instanceof android.app.Activity)) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                }
                ctx.startActivity(i);
            } catch (Exception ignored) {
            }
        });
    }

    /** 同一站点下的链接不再跳浏览器，直接开阅读页。 */
    private static boolean openInApp(Context ctx, String url) {
        try {
            URL u = new URL(url);
            String host = u.getHost();
            if (host == null) return false;
            String site = Prefs.get(ctx).site();
            String siteHost = new URL(site).getHost();
            if (siteHost == null || !siteHost.equalsIgnoreCase(host)) return false;

            String path = u.getPath();
            if (path == null || path.isEmpty()) path = "/";
            if (!path.endsWith("/") && DownloadKit.extOf(path).isEmpty()) path = path + "/";
            if (DownloadKit.isFile(path)) return false;
            // 首页、分类页、标签页这类静态页没有正文，还是留给浏览器
            if (path.equals("/") || path.startsWith("/categories") || path.startsWith("/tags")
                    || path.startsWith("/archives") || path.startsWith("/page")) return false;

            Intent i = new Intent(ctx, ReadActivity.class);
            i.putExtra("path", path);
            i.putExtra("title", "");
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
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

    /** 图片下载：先看本地缓存，没有再连网；下下来存一份，翻回去看第二遍就不用等。 */
    private static Bitmap fetch(Context ctx, String url, int maxWidth) {
        if (url == null || url.isEmpty()) return null;
        File cache = imgCache(ctx, url);
        Bitmap cached = decodeFile(cache, maxWidth);
        if (cached != null) return cached;

        try {
            if (http == null) {
                http = new OkHttpClient.Builder()
                        .connectTimeout(15, TimeUnit.SECONDS)
                        .readTimeout(30, TimeUnit.SECONDS)
                        .build();
            }
            Request req = new Request.Builder().url(url)
                    .header("User-Agent", "Yunshangyi-BlogAdmin")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .build();
            // 站点在 GitHub Pages 上，偶尔会 503 或超时；同站图片再走 jsDelivr / raw 两个镜像兜底
            for (String target : mirrors(url)) {
                Request attemptReq = target.equals(url) ? req
                        : req.newBuilder().url(target).build();
                for (int attempt = 0; attempt < 2; attempt++) {
                    try (Response r = http.newCall(attemptReq).execute()) {
                        if (!r.isSuccessful() || r.body() == null) break;
                        byte[] data = r.body().bytes();
                        if (data.length == 0) break;
                        Bitmap bm = decodeBytes(data, maxWidth);
                        if (bm == null) break;
                        try {
                            File dir = cache.getParentFile();
                            if (dir != null && !dir.exists()) dir.mkdirs();
                            try (java.io.FileOutputStream out = new java.io.FileOutputStream(cache)) {
                                out.write(data);
                            }
                        } catch (Exception ignored) {
                        }
                        return bm;
                    } catch (Exception ignored) {
                        // 换一次再来
                    }
                }
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 同一张图的可选地址：原站优先，然后 GitHub 仓库镜像（site/images 对应 repo 的 source/images）。
     * 只对 zxcv10336.github.io 这类「用户主页仓库」做映射，别的站点原样返回。
     */
    private static java.util.List<String> mirrors(String url) {
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(url);
        try {
            java.net.URL u = new java.net.URL(url);
            String host = u.getHost() == null ? "" : u.getHost();
            String path = u.getPath() == null ? "" : u.getPath();
            if (host.endsWith(".github.io") && path.startsWith("/images/")) {
                String user = host.substring(0, host.length() - ".github.io".length());
                String repo = host;
                String rel = "source" + path;
                out.add("https://cdn.jsdelivr.net/gh/" + user + "/" + repo + "@main/" + rel);
                out.add("https://raw.githubusercontent.com/" + user + "/" + repo + "/main/" + rel);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static File imgCache(Context ctx, String url) {
        long h = 1125899906842597L;
        for (int i = 0; i < url.length(); i++) h = 31 * h + url.charAt(i);
        String name = Long.toHexString(h) + "-" + Integer.toHexString(url.length()) + ".img";
        return new File(new File(ctx.getCacheDir(), "mdimg"), name);
    }

    private static Bitmap decodeFile(File f, int maxWidth) {
        if (f == null || !f.exists() || f.length() == 0) return null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleOf(bounds, maxWidth);
            return BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
        } catch (Exception e) {
            return null;
        }
    }

    private static Bitmap decodeBytes(byte[] data, int maxWidth) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sampleOf(bounds, maxWidth);
            return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        } catch (Exception e) {
            return null;
        }
    }

    private static int sampleOf(BitmapFactory.Options bounds, int maxWidth) {
        int sample = 1;
        if (bounds.outWidth > 0 && maxWidth > 0) {
            while (bounds.outWidth / sample > maxWidth) sample *= 2;
        }
        return sample;
    }

    private static int color(Context ctx, int id) {
        return ContextCompat.getColor(ctx, id);
    }

    private static int dp(Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
