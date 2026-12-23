package io.github.zxcv10336.blogadmin.ui;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;

/**
 * 分享卡片：把一篇文章画成一张能直接发出去的图，而不是一段「标题 + 链接」。
 *
 * 四套配色自己挑（宣纸、墨夜、朱砂、青瓷），版式固定为 1080×1350：
 * 顶部站点、右上日期、大标题、朱红细线、摘要、底部署名与印章。
 * 不依赖图片库，纯 Canvas 手绘，字号与留白按 1080 宽等比给。
 */
public final class ShareCard {

    public static final int PAPER = 0;
    public static final int INK = 1;
    public static final int CINNABAR = 2;
    public static final int CELADON = 3;

    public static final String[] THEME_NAMES = {"宣纸 · 米底墨字", "墨夜 · 黑底暖白", "朱砂 · 红底米字", "青瓷 · 青底靛字"};

    private static final int W = 1080;
    private static final int H = 1350;
    private static final int PAD = 96;

    /** 印章两字：自用站的署名，换站改这里即可。 */
    private static final String SEAL = "升卿";

    private ShareCard() {
    }

    private static int bg(int theme) {
        switch (theme) {
            case INK: return Color.parseColor("#17171A");
            case CINNABAR: return Color.parseColor("#8B2B24");
            case CELADON: return Color.parseColor("#E7EFEC");
            default: return Color.parseColor("#F6F1E7");
        }
    }

    private static int fg(int theme) {
        switch (theme) {
            case INK: return Color.parseColor("#F3EFE7");
            case CINNABAR: return Color.parseColor("#FCF4EA");
            case CELADON: return Color.parseColor("#1D2A33");
            default: return Color.parseColor("#232019");
        }
    }

    private static int sub(int theme) {
        switch (theme) {
            case INK: return Color.parseColor("#A8A29A");
            case CINNABAR: return Color.parseColor("#E7C9B8");
            case CELADON: return Color.parseColor("#5E6E76");
            default: return Color.parseColor("#6F6A63");
        }
    }

    private static int accent(int theme) {
        switch (theme) {
            case INK: return Color.parseColor("#D1645C");
            case CINNABAR: return Color.parseColor("#F0C987");
            case CELADON: return Color.parseColor("#35617F");
            default: return Color.parseColor("#8B2B24");
        }
    }

    /**
     * 画一张卡。title 必填；excerpt 可空（空就不留摘要区）；domain 显示在底部右侧上方。
     */
    public static Bitmap render(String title, String excerpt, String author, String date,
                                String domain, String tag, int theme) {
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        int ink = fg(theme), soft = sub(theme), hint = accent(theme);
        c.drawColor(bg(theme));

        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // 内框：一圈很淡的线，纸面更像纸面
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f);
        p.setColor(withAlpha(hint, 46));
        c.drawRoundRect(new RectF(40, 40, W - 40, H - 40), 26, 26, p);
        p.setStyle(Paint.Style.FILL);

        // 顶部：站点名 + 右上日期
        p.setColor(hint);
        p.setTextSize(30f);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        p.setLetterSpacing(0.16f);
        c.drawText(SEAL, PAD, PAD + 44, p);
        p.setLetterSpacing(0.04f);
        p.setColor(soft);
        p.setTextSize(26f);
        p.setTypeface(Typeface.DEFAULT);
        String stamp = (date == null ? "" : date.trim());
        if (!stamp.isEmpty()) {
            c.drawText(stamp, W - PAD - p.measureText(stamp), PAD + 44, p);
        }

        // 先把标题和摘要折好行，再按总高度把这一块在版心里垂直居中：
        // 短文章不会挤在上半页、下半页空一大片。
        Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(ink);
        tp.setTextSize(76f);
        tp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        String safeTitle = title == null || title.trim().isEmpty() ? "无题" : title.trim();
        List<String> titleLines = wrap(safeTitle, tp, W - PAD * 2, 4);

        Paint ep = new Paint(Paint.ANTI_ALIAS_FLAG);
        ep.setColor(soft);
        ep.setTextSize(36f);
        ep.setTypeface(Typeface.DEFAULT);
        String body = clean(excerpt);
        List<String> bodyLines = body.isEmpty()
                ? new ArrayList<>() : wrap(body, ep, W - PAD * 2, 5);

        float titleH = titleLines.size() * 108f;
        float blockH = titleH + 62f + (bodyLines.isEmpty() ? 0 : 78f + bodyLines.size() * 60f);
        float top = PAD + 190f;           // 顶部站点行之下
        float bottom = H - PAD - 150f;     // 底部署名之上
        float y = top + Math.max(0f, (bottom - top - blockH) / 2f);

        for (int i = 0; i < titleLines.size(); i++) {
            c.drawText(titleLines.get(i), PAD, y + i * 108f, tp);
        }

        // 标题下的朱红短线
        float lineY = y + titleH + 14f;
        Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        bar.setColor(hint);
        c.drawRoundRect(new RectF(PAD, lineY, PAD + 132, lineY + 6), 3, 3, bar);

        if (!bodyLines.isEmpty()) {
            float ey = lineY + 78f;
            for (int i = 0; i < bodyLines.size(); i++) {
                c.drawText(bodyLines.get(i), PAD, ey + i * 60f, ep);
            }
        }

        // 底部：作者 · 域名，右侧印章
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        fp.setColor(soft);
        fp.setTextSize(28f);
        String who = author == null || author.trim().isEmpty() ? "" : author.trim();
        String host = domain == null ? "" : domain.trim();
        String left = who.isEmpty() ? host : (host.isEmpty() ? who : who + " · " + host);
        c.drawText(left, PAD, H - PAD - 6, fp);

        if (tag != null && !tag.trim().isEmpty()) {
            String t = "#" + tag.trim();
            fp.setTextSize(26f);
            fp.setColor(withAlpha(soft, 190));
            c.drawText(t, PAD, H - PAD - 50, fp);
        }

        float sealSize = 108f;
        float sx = W - PAD - sealSize;
        float sy = H - PAD - sealSize - 6;
        Paint sp = new Paint(Paint.ANTI_ALIAS_FLAG);
        sp.setStyle(Paint.Style.STROKE);
        sp.setStrokeWidth(4f);
        sp.setColor(withAlpha(hint, 220));
        c.drawRoundRect(new RectF(sx, sy, sx + sealSize, sy + sealSize), 12, 12, sp);
        sp.setStyle(Paint.Style.FILL);
        sp.setColor(hint);
        sp.setTextSize(40f);
        sp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        char a = SEAL.charAt(0);
        char b = SEAL.length() > 1 ? SEAL.charAt(1) : ' ';
        float cx = sx + sealSize / 2f;
        c.drawText(String.valueOf(a), cx - sp.measureText(String.valueOf(a)) / 2f, sy + 48, sp);
        if (b != ' ') {
            c.drawText(String.valueOf(b), cx - sp.measureText(String.valueOf(b)) / 2f, sy + 96, sp);
        }

        return bmp;
    }

    /** 逐字折行，最多 maxLines 行，最后一行超长补省略号。 */
    private static List<String> wrap(String text, Paint p, float maxWidth, int maxLines) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\n') {
                out.add(line.toString());
                line.setLength(0);
                if (out.size() >= maxLines) break;
                continue;
            }
            String next = line.toString() + ch;
            if (p.measureText(next) > maxWidth && line.length() > 0) {
                out.add(line.toString());
                line.setLength(0);
                if (out.size() >= maxLines) {
                    // 已经满了：把多出来的字并回最后一行，交给下面截断
                    line.append(ch);
                    break;
                }
                line.append(ch);
            } else {
                line.append(ch);
            }
        }
        if (out.size() < maxLines && line.length() > 0) out.add(line.toString());
        if (out.size() > maxLines) out = new ArrayList<>(out.subList(0, maxLines));
        if (!out.isEmpty()) {
            int last = out.size() - 1;
            out.set(last, ellipsize(out.get(last), p, maxWidth));
        }
        return out;
    }

    private static String ellipsize(String text, Paint p, float maxWidth) {
        String t = text;
        while (t.length() > 1 && p.measureText(t + "…") > maxWidth) {
            t = t.substring(0, t.length() - 1);
        }
        return p.measureText(text) > maxWidth ? t + "…" : text;
    }

    /** 正文转摘要：去掉 Markdown 记号、图片、代码块，压空白，取前 95 字。 */
    public static String clean(String body) {
        if (body == null) return "";
        String s = body;
        s = s.replaceAll("(?s)```.*?```", " ");
        s = s.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", " ");
        s = s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        s = s.replaceAll("(?m)^#{1,6}\\s*", "");
        s = s.replaceAll("(?m)^\\s*>\\s?", "");
        s = s.replaceAll("(?m)^\\s*[-*+]\\s+", "");
        s = s.replaceAll("[*_`~]", "");
        s = s.replaceAll("<[^>]+>", " ");
        s = s.replaceAll("\\s+", " ").trim();
        if (s.length() > 95) s = s.substring(0, 95) + "…";
        return s;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
