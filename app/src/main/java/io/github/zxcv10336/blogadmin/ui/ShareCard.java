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
 * 分享卡片：把一篇内容画成一张能直接发出去的图，而不是一段「标题 + 链接」。
 *
 * 两个入口：
 * - {@link #render} 文章卡：大标题 + 摘要
 * - {@link #renderNote} 说说卡：正文当主内容，字号收小、行数放宽
 *
 * 四套配色（宣纸、墨夜、朱砂、青瓷），版式 1080×1350，纯 Canvas 手绘，不联网、不用图片库。
 */
public final class ShareCard {

    public static final int PAPER = 0;
    public static final int INK = 1;
    public static final int CINNABAR = 2;
    public static final int CELADON = 3;

    public static final String[] THEME_NAMES = {
            "宣纸 · 米底墨字", "墨夜 · 黑底暖白", "朱砂 · 红底米字", "青瓷 · 青底靛字"
    };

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
     * 文章卡：title 必填；excerpt 可空（空就不留摘要区）。domain 显示在底部。
     */
    public static Bitmap render(String title, String excerpt, String author, String date,
                                String domain, String tag, int theme) {
        String safeTitle = title == null || title.trim().isEmpty() ? "无题" : title.trim();
        String byline = author == null || author.trim().isEmpty() ? null : author.trim();
        return draw(safeTitle, 76f, 108f, 4, byline, clean(excerpt), 36f, 60f, 5,
                footOf(author, domain), tag, date, theme, null, null);
    }

    /**
     * 说说卡：没有标题，正文当主内容；字号收小、行数放宽，短句不发虚、长句不至于拦腰断。
     */
    public static Bitmap renderNote(String text, String author, String date, String domain, int theme) {
        return renderNote(text, author, date, domain, theme, (java.util.List<Bitmap>) null, null);
    }

    public static Bitmap renderNote(String text, String author, String date, String domain, int theme,
                                    Bitmap photo) {
        java.util.List<Bitmap> one = photo == null ? null : java.util.Collections.singletonList(photo);
        return renderNote(text, author, date, domain, theme, one, null);
    }

    /**
     * 带配图的说说卡：图在正文下方，一张满宽、两张并排、三到四张拼 2×2。
     * 文字优先——字多就先减行保住整段话，图区按剩下的空间给，最短 180、最长 400。
     * stats 是互动数据（赞 3 · 评 2 · 转 1），为空就不画。
     */
    public static Bitmap renderNote(String text, String author, String date, String domain, int theme,
                                    java.util.List<Bitmap> photos, String stats) {
        String body = plain(text);
        String byline = author == null || author.trim().isEmpty() ? null : author.trim();
        return draw(body, 58f, 88f, 10, byline, "", 0f, 0f, 0,
                footOf(null, domain), "", date, theme, photos, stats);
    }

    private static String footOf(String author, String domain) {
        String who = author == null ? "" : author.trim();
        String host = domain == null ? "" : domain.trim();
        if (who.isEmpty()) return host;
        if (host.isEmpty()) return who;
        return who + " · " + host;
    }

    /** 一张卡的全部绘制：顶部站点与日期、说明行、主块、底部署名与印章。 */
    private static Bitmap draw(String head, float headSize, float headLine, int headMax,
                               String byline, String body, float bodySize, float bodyLine, int bodyMax,
                               String foot, String tag, String date, int theme,
                               List<Bitmap> photos, String stats) {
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
        String stamp = date == null ? "" : date.trim();
        if (!stamp.isEmpty()) {
            c.drawText(stamp, W - PAD - p.measureText(stamp), PAD + 44, p);
        }
        p.setLetterSpacing(0f);

        // 折行：主块与摘要分开算，再按总高度把这一块在版心里垂直居中
        Paint hp = new Paint(Paint.ANTI_ALIAS_FLAG);
        hp.setColor(ink);
        hp.setTextSize(headSize);
        hp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));

        Paint bp = new Paint(Paint.ANTI_ALIAS_FLAG);
        bp.setColor(soft);
        bp.setTextSize(bodySize);
        bp.setTypeface(Typeface.DEFAULT);

        float bylineH = byline == null ? 0f : 96f;
        float top = PAD + 190f;
        float bottom = H - PAD - 150f;
        float avail = bottom - top;

        // 只留能画的图：坏了、空了、超出四张都不要
        List<Bitmap> pics = new ArrayList<>();
        if (photos != null) {
            for (Bitmap b : photos) {
                if (b != null && !b.isRecycled() && b.getWidth() > 0 && b.getHeight() > 0) {
                    pics.add(b);
                    if (pics.size() >= 4) break;
                }
            }
        }
        boolean withPhoto = !pics.isEmpty();
        float photoGap = withPhoto ? 40f : 0f;
        float photoH = 0f;

        List<String> headLines;
        if (withPhoto) {
            // 文字优先：先保证整段话放得下，行数让步到只剩一行，再按剩下的高度给图
            int maxUse = Math.max(1, headMax);
            headLines = wrap(head, hp, W - PAD * 2, maxUse);
            for (;;) {
                float need = bylineH + headLines.size() * headLine + 62f + photoGap + 200f;
                if (need <= avail || maxUse <= 1) break;
                maxUse--;
                headLines = wrap(head, hp, W - PAD * 2, maxUse);
            }
            photoH = Math.min(400f, Math.max(180f,
                    avail - (bylineH + headLines.size() * headLine + 62f + photoGap)));
        } else {
            headLines = wrap(head, hp, W - PAD * 2, headMax);
        }

        List<String> bodyLines = (body == null || body.isEmpty() || bodyMax <= 0)
                ? new ArrayList<>() : wrap(body, bp, W - PAD * 2, bodyMax);

        float headH = headLines.size() * headLine;
        float blockH = bylineH + headH + 62f + (withPhoto ? photoGap + photoH : 0f)
                + (bodyLines.isEmpty() ? 0f : 78f + bodyLines.size() * bodyLine);
        float y = top + Math.max(0f, (avail - blockH) / 2f);

        if (byline != null) {
            Paint lp = new Paint(Paint.ANTI_ALIAS_FLAG);
            lp.setColor(soft);
            lp.setTextSize(30f);
            lp.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            c.drawText(byline, PAD, y, lp);
            y += bylineH - 6f;
        }

        for (int i = 0; i < headLines.size(); i++) {
            c.drawText(headLines.get(i), PAD, y + i * headLine, hp);
        }

        // 主块下的朱红短线
        float lineY = y + headH + 14f;
        Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        bar.setColor(hint);
        c.drawRoundRect(new RectF(PAD, lineY, PAD + 132, lineY + 6), 3, 3, bar);

        // 配图：一张满宽、两张并排、三四张 2×2；每格都居中等比裁切，圆角与内框同一套语气
        if (withPhoto && photoH > 0f) {
            float ax = PAD, ay = lineY + photoGap;
            float aw = W - PAD * 2f, ah = photoH;
            float g = 12f;
            int n = pics.size();
            if (n == 1) {
                tile(c, p, pics.get(0), new RectF(ax, ay, ax + aw, ay + ah), hint);
            } else if (n == 2) {
                float tw = (aw - g) / 2f;
                tile(c, p, pics.get(0), new RectF(ax, ay, ax + tw, ay + ah), hint);
                tile(c, p, pics.get(1), new RectF(ax + tw + g, ay, ax + aw, ay + ah), hint);
            } else {
                float tw = (aw - g) / 2f;
                float th = (ah - g) / 2f;
                for (int i = 0; i < 4; i++) {
                    if (i >= n) break;
                    float tx = ax + (i % 2) * (tw + g);
                    float ty = ay + (i / 2) * (th + g);
                    tile(c, p, pics.get(i), new RectF(tx, ty, tx + tw, ty + th), hint);
                }
            }
        }

        if (!bodyLines.isEmpty()) {
            float ey = lineY + 78f;
            for (int i = 0; i < bodyLines.size(); i++) {
                c.drawText(bodyLines.get(i), PAD, ey + i * bodyLine, bp);
            }
        }

        // 底部：署名 · 域名 + 话题 + 印章
        Paint fp = new Paint(Paint.ANTI_ALIAS_FLAG);
        fp.setColor(soft);
        fp.setTextSize(28f);
        c.drawText(foot == null ? "" : foot, PAD, H - PAD - 6, fp);

        if (tag != null && !tag.trim().isEmpty()) {
            fp.setTextSize(26f);
            fp.setColor(withAlpha(soft, 190));
            c.drawText("#" + tag.trim(), PAD, H - PAD - 50, fp);
        }

        float sealSize = 108f;
        // 互动数据：一条说说有多少人赞、多少条评论，一并印在页脚，像一张小票
        if (stats != null && !stats.trim().isEmpty()) {
            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(withAlpha(soft, 200));
            tp.setTextSize(26f);
            String st = stats.trim();
            float right = W - PAD - sealSize - 24f;
            c.drawText(st, right - tp.measureText(st), H - PAD - 6, tp);
        }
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
        float cx = sx + sealSize / 2f;
        String first = String.valueOf(SEAL.charAt(0));
        c.drawText(first, cx - sp.measureText(first) / 2f, sy + 48, sp);
        if (SEAL.length() > 1) {
            String second = String.valueOf(SEAL.charAt(1));
            c.drawText(second, cx - sp.measureText(second) / 2f, sy + 96, sp);
        }

        return bmp;
    }

    /** 一格配图：居中等比裁切、圆角裁出来，再描一圈很淡的边。 */
    private static void tile(Canvas c, Paint p, Bitmap bmp, RectF dst, int hint) {
        float targetRatio = dst.width() / Math.max(1f, dst.height());
        float sw = bmp.getWidth(), sh = bmp.getHeight();
        android.graphics.Rect src;
        if (sw / sh > targetRatio) {
            float nw = sh * targetRatio;
            src = new android.graphics.Rect(Math.round((sw - nw) / 2f), 0,
                    Math.round((sw + nw) / 2f), Math.round(sh));
        } else {
            float nh = sw / targetRatio;
            src = new android.graphics.Rect(0, Math.round((sh - nh) / 2f),
                    Math.round(sw), Math.round((sh + nh) / 2f));
        }
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(dst, 16, 16, android.graphics.Path.Direction.CW);
        c.save();
        c.clipPath(clip);
        Paint ip = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(bmp, src, dst, ip);
        c.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2f);
        p.setColor(withAlpha(hint, 44));
        c.drawRoundRect(dst, 16, 16, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** 逐字折行，最多 maxLines 行，最后一行超长补省略号。 */
    private static List<String> wrap(String text, Paint p, float maxWidth, int maxLines) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty() || maxLines <= 0) return out;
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
        if (p.measureText(text) <= maxWidth) return text;
        String t = text;
        while (t.length() > 1 && p.measureText(t + "…") > maxWidth) {
            t = t.substring(0, t.length() - 1);
        }
        return t + "…";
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

    /** 说说/正文类内容：不截到 95 字，交给折行按行数收尾。 */
    public static String plain(String body) {
        if (body == null) return "";
        String s = body;
        s = s.replaceAll("!\\[[^\\]]*\\]\\([^)]*\\)", " ");
        s = s.replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1");
        s = s.replaceAll("<[^>]+>", " ");
        s = s.replaceAll("\\s+", " ").trim();
        return s;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }
}
