package io.github.zxcv10336.blogadmin;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 「留白」这一套的底层皮肤层。
 *
 * 和前面九套最大的区别不在配色，在语汇：
 * 那九套是「玻璃 + 底雾 + 描边 + 胶囊镜片」，这套是「平色纸 + 24dp 卡片 + 极淡边界 + 悬浮 dock」。
 * 所以它不走 XML 换皮那条路（改不动圆角），而是从 ViewTree 上重写每一层的形状与层级：
 *
 * 1. 底板：windowBackground 换成一块平色（bg_space_paper），没有渐变雾；
 * 2. 卡片：按原背景的资源名认出「这是卡片/凹陷/胶囊/圆形」，重建成留白对应的那一种；
 * 3. 边界：一律 1dp、透明度 6%~8%，靠一道几乎看不见的线收口，不用描边也不用阴影；
 * 4. 文字：letterSpacing 归零、includeFontPadding 关掉，标题统一中黑；
 * 5. 触感：可点元素按下 0.97 缩放，按下即有反应，不等 ripple；
 * 6. 列表：给每个 RecyclerView 挂 child attach 回调，后挂上来的行也照样加工。
 *
 * 只在 Skin.effective() == space 时生效，别的主题拿到的还是原样。
 */
public final class Neue {

    /** 处理过的 View 记这里，避免重复加工（也避免覆盖运行时自己改的背景）。 */
    private static final Map<View, Boolean> DONE = Collections.synchronizedMap(new WeakHashMap<>());

    /** 哪些 View 是「组卡」（一格里装多行的那种）。setBackground 之后背景资源名就没了，只能自己记住。 */
    private static final Map<View, Boolean> SHEET = Collections.synchronizedMap(new WeakHashMap<>());

    private Neue() {
    }

    /**
     * 一套「设计语言」的形状参数。换主题时这张表决定圆角、描边、阴影、字体、分段样式，
     * 颜色仍由主题属性给。space 是基准，其余四套在同一引擎上换参数。
     */
    public static final class Look {
        public final float stroke;    // 描边宽度 dp
        public final float alpha;     // 描边透明度
        public final float shadow;    // 硬阴影偏移 dp，0 = 不投
        public final int font;        // 0 系统 1 衬线 2 等宽
        public final boolean underline;
        public final float bar;       // 卡片左侧竖条宽度 dp，0 = 没有
        public final float top;       // 卡片顶部横线高度 dp，0 = 没有

        Look(float stroke, float alpha, float shadow, int font, boolean underline) {
            this(stroke, alpha, shadow, font, underline, 0f, 0f);
        }

        Look(float stroke, float alpha, float shadow, int font, boolean underline,
             float bar, float top) {
            this.stroke = stroke;
            this.alpha = alpha;
            this.shadow = shadow;
            this.font = font;
            this.underline = underline;
            this.bar = bar;
            this.top = top;
        }
    }

    public static Look look(Context c) {
        String k = "";
        try {
            k = Skin.effective(c);
        } catch (Throwable ignored) {
        }
        // 每套的卡片骨架也不一样：钢笔顶一条粗墨线，铅印和终端各在左边立一根条
        if (Skin.THEME_INK.equals(k)) return new Look(2f, 0.92f, 5f, 0, true, 0f, 2f);
        if (Skin.THEME_PRESS.equals(k)) return new Look(1f, 0.24f, 0f, 1, true, 3f, 0f);
        if (Skin.THEME_MONO.equals(k)) return new Look(1f, 0.42f, 0f, 2, true, 3f, 0f);
        if (Skin.THEME_CANDY.equals(k)) return new Look(1f, 0.10f, 0f, 0, true, 0f, 0f);
        return new Look(1f, 0.07f, 0f, 0, true);
    }

    /**
     * 后加进来的界面件也按主题加工一遍。
     * 文章列表是数据回来才往容器里塞的，setContentView 那一刻扫不到；
     * 只扫一遍就会出现"前两张变了、后面几张还是老样子"。
     */
    public static void polish(View v) {
        if (v == null) return;
        Context c = v.getContext();
        if (c == null || !active(c)) return;
        polishTree(c, v);
    }

    public static boolean isSpace(Context c) {
        try {
            return Skin.THEME_SPACE.equals(Skin.effective(c));
        } catch (Throwable t) {
            return false;
        }
    }

    /** 这些主题走同一套「重写形状」的引擎，不再只是换色。 */
    public static boolean active(Context c) {
        String k = "";
        try {
            k = Skin.effective(c);
        } catch (Throwable ignored) {
        }
        return Skin.THEME_SPACE.equals(k) || Skin.THEME_INK.equals(k) || Skin.THEME_PRESS.equals(k)
                || Skin.THEME_MONO.equals(k) || Skin.THEME_CANDY.equals(k);
    }

    // ---------------------------------------------------------------- 令牌

    public static int paper(Context c) {
        return Skin.attr(c, R.attr.cPaper);
    }

    public static int surface(Context c) {
        return Skin.attr(c, R.attr.cSurface);
    }

    public static int sunk(Context c) {
        return Skin.attr(c, R.attr.cSurfaceSunk);
    }

    public static int accent(Context c) {
        return Skin.attr(c, R.attr.cAccent);
    }

    public static float cardRadius(Context c) {
        // 上限 36：再大卡片就成胶囊了，四角会把里头的字咬掉
        return Math.min(dim(c, R.attr.cRadiusCard, 24f), 36f);
    }

    /** 胶囊类（chip、分段、按钮、dock）的圆角：终端是 0，果冻是 999。 */
    public static float pillRadius(Context c) {
        return dim(c, R.attr.cRadiusPill, 999f);
    }

    public static float sheetRadius(Context c) {
        return dim(c, R.attr.cRadiusSheet, 28f);
    }

    private static float dim(Context c, int attr, float fallbackDp) {
        TypedValue tv = new TypedValue();
        if (c != null && c.getTheme() != null && c.getTheme().resolveAttribute(attr, tv, true)) {
            if (tv.type == TypedValue.TYPE_DIMENSION) {
                return TypedValue.complexToDimension(tv.data, c.getResources().getDisplayMetrics());
            }
        }
        return dp(c, fallbackDp);
    }

    public static int dp(Context c, float v) {
        return Math.round(c.getResources().getDisplayMetrics().density * v);
    }

    // ---------------------------------------------------------------- 入口

    /** 在 setContentView 之后调用：把整棵树按留白的语汇重画一遍。 */
    public static void install(Activity a) {
        if (a == null) return;
        View root = a.getWindow().getDecorView();
        polishTree(a, root);
        hookRecyclers(a, root);

        // 布局定下来之后再补一遍：有些卡片要等测量完才知道自己是卡还是条
        final View content = a.findViewById(android.R.id.content);
        if (content != null && content.getViewTreeObserver().isAlive()) {
            content.getViewTreeObserver().addOnGlobalLayoutListener(
                    new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                        @Override
                        public void onGlobalLayout() {
                            if (content.getViewTreeObserver().isAlive()) {
                                content.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                            }
                            if (active(a)) polishTree(a, content);
                        }
                    });
        }
    }

    // ---------------------------------------------------------------- 树遍历

    private static void polishTree(Context c, View v) {
        if (v == null) return;
        polishOne(c, v);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) polishTree(c, g.getChildAt(i));
        }
    }

    private static void hookRecyclers(final Context c, View v) {
        if (v instanceof RecyclerView) {
            RecyclerView rv = (RecyclerView) v;
            rv.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(View view) {
                    if (active(c)) polishTree(c, view);
                }

                @Override
                public void onChildViewDetachedFromWindow(View view) {
                }
            });
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) hookRecyclers(c, g.getChildAt(i));
        }
    }

    private static void polishOne(Context c, View v) {
        if (DONE.containsKey(v)) return;
        boolean dark = Skin.dark(c);
        // 玻璃那九套不重写形状（会把磨砂质感洗掉），但卡片的裁剪圆角、图标着色、
        // 按钮圆角仍按主题令牌走一遍，否则换个主题这些件就掉队
        final boolean full = active(c);

        // 卡片：MaterialCardView 自己画底，不吃 background，得改它的 radius/stroke，
        // 否则里头背景做成直角，外头这层 24dp 圆角照样把四角裁圆，看着就像没换主题
        if (v instanceof com.google.android.material.card.MaterialCardView) {
            com.google.android.material.card.MaterialCardView m =
                    (com.google.android.material.card.MaterialCardView) v;
            // 描边只准内层那一层画。外框再描一遍，两条线半径一错位，四角就多出细线
            m.setStrokeWidth(0);
            m.setStrokeColor(Color.TRANSPARENT);
            m.setCardElevation(0f);
            m.setCardBackgroundColor(Color.TRANSPARENT);
            DONE.put(v, true);
            // 有些卡的内层背景是运行期才换上的，资源名已经读不到，
            // 父层这时顺手补一遍，免得同一列表里一张变了一张没变
            if (full) {
                // 只有重写形状的主题才动裁剪半径，玻璃那九套保持原来的 24dp
                m.setRadius(dp(c, cardRadius(c)));
                for (int i = 0; i < m.getChildCount(); i++) {
                    // 不再判断"之前加工过没有"：卡片内层可能是运行期换的背景，
                    // 也可能在主题切换后被别人改回去过。这里每次都按当前主题重画一遍，
                    // 才能保证同一个列表里张张一个形状。
                    paintBackground(c, m.getChildAt(i), dark);
                }
            }
        }

        // 图标按钮：线稿图标跟着主题的字色走，别一个纯黑图标趴在墨黑主题上
        if (v instanceof android.widget.ImageButton) {
            android.widget.ImageButton ib = (android.widget.ImageButton) v;
            android.content.res.ColorStateList tl = ib.getImageTintList();
            if (tl != null) {
                ib.setImageTintList(android.content.res.ColorStateList.valueOf(
                        Skin.attr(c, R.attr.cInkSoft)));
            }
        } else if (v instanceof android.widget.ImageView) {
            android.widget.ImageView iv = (android.widget.ImageView) v;
            android.content.res.ColorStateList tl = iv.getImageTintList();
            if (tl != null) {
                iv.setImageTintList(android.content.res.ColorStateList.valueOf(
                        Skin.attr(c, R.attr.cInkSoft)));
            }
        }

        // 文字按钮：圆角跟着主题的 pill 走（终端直角、果冻全圆），描边粗细跟 Look
        if (v instanceof com.google.android.material.button.MaterialButton) {
            com.google.android.material.button.MaterialButton mb =
                    (com.google.android.material.button.MaterialButton) v;
            final Look L3 = look(c);
            mb.setCornerRadius(dp(c, pillRadius(c)));
            if (L3.stroke > 1f) mb.setStrokeWidth(dp(c, L3.stroke));
        }

        if (!full) {
            DONE.put(v, true);
            return;
        }

        if (v instanceof MaterialToolbar) {
            MaterialToolbar tb = (MaterialToolbar) v;
            tb.setElevation(0f);
            tb.setBackgroundColor(Color.TRANSPARENT);
            for (int i = 0; i < tb.getChildCount(); i++) {
                View ch = tb.getChildAt(i);
                if (ch instanceof TextView) {
                    ((TextView) ch).setTextSize(19f);
                    ((TextView) ch).setLetterSpacing(0f);
                    ((TextView) ch).setTypeface(face(c, look(c).font, true));
                }
            }
            DONE.put(v, true);
            return;
        }

        if (v instanceof TextView) {
            TextView t = (TextView) v;
            t.setLetterSpacing(0f);
            final Look L = look(c);
            if (t.getTextSize() >= dp(c, 20)) {
                t.setTypeface(face(c, L.font, true));
            } else if (L.font != 0) {
                // 等宽 / 衬线主题连小字也换，否则只有标题变了，整页还是原样
                t.setTypeface(face(c, L.font, t.getTypeface() != null
                        && t.getTypeface().isBold()));
            }
        }

        paintBackground(c, v, dark);
        if (v.isClickable() && wantsPress(v)) pressScale(v);
        DONE.put(v, true);
    }

    // ---------------------------------------------------------------- 形状

    /**
     * setBackground 会拿新 drawable 的 padding 覆盖 View 自己的内边距，
     * 卡片本来 17dp 的留白会瞬间变 0，字就顶到圆角上被咬掉一截。
     */
    private static void paintBackground(Context c, View v, boolean dark) {
        int pl = v.getPaddingLeft(), pt = v.getPaddingTop();
        int pr = v.getPaddingRight(), pb = v.getPaddingBottom();
        styleBackground(c, v, dark);
        if (v.getPaddingLeft() != pl || v.getPaddingTop() != pt
                || v.getPaddingRight() != pr || v.getPaddingBottom() != pb) {
            v.setPadding(pl, pt, pr, pb);
        }
    }

    /** 按原背景的资源名认出它是哪一层，重建留白对应的那一种。 */
    private static void styleBackground(Context c, View v, boolean dark) {
        int res = bgResId(v);
        String name = res == 0 ? "" : entryName(c, res);
        if (name.isEmpty()) {
            // 少数卡片的内层背景是运行期换上的，资源名读不出来。
            // 只要它在卡片里、自己又是容器，就按卡片算，不然同一列表里会一张直角一张圆角
            if (v instanceof ViewGroup
                    && v.getParent() instanceof com.google.android.material.card.MaterialCardView) {
                name = "card";
            } else {
                return;
            }
        }
        if (name.startsWith("bg_space_")) return;
        final Look L = look(c);
        final int sw = Math.max(1, dp(c, L.stroke));
        final int edgeCol = edge(c, dark, L.alpha);

        // 顺序要紧：先精确认那几个"有名有姓"的件，剩下的再按类型归堆
        if (name.equals("bg_ambient")) {
            // 首页那层底雾：留白不要雾，直接压平成纸
            v.setBackgroundColor(paper(c));
            return;
        }
        if (name.contains("accent_bar")) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(accent(c));
            g.setCornerRadius(dp(c, 999));
            v.setBackground(g);
            return;
        }
        if (name.contains("btn_filled")) {
            // 实心按钮里是白字，底不能跟着变白
            GradientDrawable g = new GradientDrawable();
            g.setColor(Skin.brand(c));
            g.setCornerRadius(dp(c, 999));
            v.setBackground(g);
            return;
        }
        if (name.contains("btn_outline") || name.contains("glass_outline") || name.contains("dialog_btn")) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Color.TRANSPARENT);
            g.setCornerRadius(dp(c, 999));
            g.setStroke(sw, edgeCol);
            v.setBackground(g);
            return;
        }
        if (name.contains("call_")) {
            // 接听/挂断的红绿是功能色，形状收了、颜色不碰
            int keep = currentColor(v, dark ? 0xFF2A2D33 : 0xFFE8E8EC);
            GradientDrawable g = new GradientDrawable();
            g.setColor(keep);
            g.setCornerRadius(dp(c, 999));
            v.setBackground(g);
            return;
        }
        if (name.contains("dm_in") || name.contains("dm_ref")) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(sunk(c));
            g.setCornerRadius(dp(c, name.contains("ref") ? 12 : 18));
            v.setBackground(g);
            return;
        }
        if (name.contains("dm_out")) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Skin.brand(c));
            g.setCornerRadius(dp(c, 18));
            v.setBackground(g);
            return;
        }
        if (name.contains("dm_img")) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(surface(c));
            g.setCornerRadius(dp(c, 14));
            g.setStroke(sw, edgeCol);
            v.setBackground(g);
            return;
        }

        if (name.contains("sheet") || name.contains("card")) SHEET.put(v, true);

        if (name.contains("row")) {
            if (inSheet(v)) {
                // 组卡里的行：自己不要再长成一张卡，否则一行一块白，边界全粘在一起
                if (lastInGroup(v)) {
                    v.setBackground(new ColorDrawable(Color.TRANSPARENT));
                } else {
                    v.setBackground(new RowLine(Skin.attr(c, R.attr.cLine), dp(c, 16), dp(c, 1)));
                }
                return;
            }
            GradientDrawable rg = new GradientDrawable();
            rg.setColor(surface(c));
            rg.setCornerRadius(dp(c, cardRadius(c)));
            rg.setStroke(sw, edgeCol);
            v.setBackground(cast(c, rg, cardRadius(c), L));
            return;
        }

        boolean circle = name.contains("avatar") || name.startsWith("dot_") || name.endsWith("_dot");
        boolean brandish = name.contains("brand") || name.contains("badge") || name.contains("group_icon");

        GradientDrawable g = new GradientDrawable();
        if (brandish) {
            // 品牌件保持实心，只把形状收到留白的尺度
            g.setColor(Skin.brand(c));
            g.setCornerRadius(dp(c, name.contains("badge") ? 9 : 14));
        } else if (circle) {
            g.setShape(GradientDrawable.OVAL);
            g.setColor(surface(c));
            g.setStroke(sw, edgeCol);
        } else if (name.contains("field") || name.contains("sunk")) {
            g.setColor(sunk(c));
            g.setCornerRadius(dp(c, 16));
        } else if (name.contains("pill") || name.contains("chip") || name.contains("date")
                || name.contains("stats")) {
            g.setColor(sunk(c));
            g.setCornerRadius(dp(c, 999));
        } else if (name.contains("line")) {
            g.setColor(Skin.attr(c, R.attr.cLine));
        } else if (name.contains("banner") || name.contains("notice") || name.contains("round_icon")) {
            g.setColor(surface(c));
            g.setCornerRadius(dp(c, 12));
            g.setStroke(sw, edgeCol);
        } else if (name.contains("card") || name.contains("sheet") || name.contains("row")
                || name.contains("thumb") || name.contains("file_icon") || name.contains("map")
                || name.contains("glass")) {
            g.setColor(surface(c));
            float rDp = name.contains("sheet") ? sheetRadius(c) : cardRadius(c);
            float rPx = dp(c, rDp);
            g.setCornerRadius(rPx);
            g.setStroke(sw, edgeCol);
            v.setBackground(cast(c, decorated(c, g, L, rDp), rDp, L));
            return;
        } else {
            return;
        }
        v.setBackground(g);
    }

    /**
     * 卡片骨架：钢笔在顶上压一道墨线，铅印和终端在左边立一根条。
     * 条要躲开圆角，不然直角会从圆角里戳出来。
     */
    private static Drawable decorated(Context c, Drawable base, Look L, float radiusDp) {
        if (L.bar <= 0f && L.top <= 0f) return base;
        int bar = Math.round(dp(c, L.bar));
        int top = Math.round(dp(c, L.top));
        // 装饰条从边到边画满，圆角处交给 clipPath 收，不再自己缩一段；
        // 缩了就变成"条比卡短一截"，圆角越大缺口越明显
        int ins = 0;
        Drawable edge = new EdgeDecor(Skin.attr(c, R.attr.cAccent),
                Skin.attr(c, R.attr.cInk), bar, top, ins, dp(c, radiusDp));
        android.graphics.drawable.LayerDrawable ld =
                new android.graphics.drawable.LayerDrawable(new Drawable[]{base, edge});
        return ld;
    }

    /** 只画一条边的小件：要么左侧竖条，要么顶部横线。 */
    private static final class EdgeDecor extends Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int barColor, topColor, barW, topH, inset;
        private final float radius;

        EdgeDecor(int barColor, int topColor, int barW, int topH, int inset, float radius) {
            this.barColor = barColor;
            this.topColor = topColor;
            this.barW = barW;
            this.topH = topH;
            this.inset = inset;
            this.radius = radius;
        }

        @Override
        public void draw(android.graphics.Canvas cv) {
            android.graphics.Rect b = getBounds();
            if (radius > 0.5f) {
                // 卡片是圆角的话，条也要跟着圆角裁，否则直角端会在四个角戳出小刺
                android.graphics.Path clip = new android.graphics.Path();
                clip.addRoundRect(new android.graphics.RectF(b), radius, radius,
                        android.graphics.Path.Direction.CW);
                cv.save();
                cv.clipPath(clip);
            }
            if (barW > 0) {
                paint.setColor(barColor);
                cv.drawRect(b.left, b.top + inset, b.left + barW, b.bottom - inset, paint);
            }
            if (topH > 0) {
                // 线画满整宽，交给上面的圆角裁剪收边：
                // 自己再内缩一段，末端和圆角之间就会空出一条缝，看着像边框断了
                paint.setColor(topColor);
                cv.drawRect(b.left, b.top, b.right, b.top + topH, paint);
            }
            if (radius > 0.5f) cv.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** 取当前背景的实色（红绿功能色要留着，不能被重画掉）。 */
    private static int currentColor(View v, int fallback) {
        Drawable d = v.getBackground();
        if (d instanceof GradientDrawable) {
            try {
                android.content.res.ColorStateList cs = ((GradientDrawable) d).getColor();
                if (cs != null) return cs.getDefaultColor();
            } catch (Throwable ignored) {
            }
            return fallback;
        }
        if (d instanceof ColorDrawable) return ((ColorDrawable) d).getColor();
        return fallback;
    }

    /** 0 系统 / 1 衬线 / 2 等宽。bold 决定用对应的加粗族。 */
    private static android.graphics.Typeface face(Context c, int kind, boolean bold) {
        return Fonts.of(c, kind, bold);
    }

    /** 需要硬投影的语汇（钢笔）：把脸和影子叠一层，影子往右下错开几 dp。 */
    private static Drawable cast(Context c, GradientDrawable face, float radius, Look L) {
        return cast(c, (Drawable) face, radius, L);
    }

    /** 硬投影：底下垫一块同形状的墨色，往右下错开几 dp，像铅字压进纸里。 */
    private static Drawable cast(Context c, Drawable face, float radius, Look L) {
        if (L.shadow <= 0) return face;
        GradientDrawable back = new GradientDrawable();
        // 实心墨块：钢笔要的就是铅字压纸那种硬边，做淡了就成了没骨的阴影
        back.setColor(Skin.attr(c, R.attr.cInk));
        // 影子外轮廓要比脸更圆一点，跟脸同一个弧、整体外扩错位，
        // 四角才不会各弯各的、从白卡的圆角里戳出黑角
        float rPx = dp(c, radius);
        back.setCornerRadius(radius > 0.5f ? rPx + dp(c, L.shadow) : 0f);
        android.graphics.drawable.LayerDrawable ld =
                new android.graphics.drawable.LayerDrawable(new Drawable[]{back, face});
        int o = Math.max(1, Math.round(dp(c, L.shadow)));
        ld.setLayerInset(0, o, o, 0, 0);
        ld.setLayerInset(1, 0, 0, o, o);
        return ld;
    }

    /** 这一行是不是躺在某张组卡里（组卡背景名带 sheet / card）。 */
    private static boolean inSheet(View v) {
        android.view.ViewParent p = v.getParent();
        int guard = 0;
        while (p instanceof View && guard++ < 6) {
            View pv = (View) p;
            if (SHEET.containsKey(pv)) return true;
            int res = bgResId(pv);
            if (res != 0) {
                String n = entryName(pv.getContext(), res);
                if (n.contains("sheet") || n.contains("card")) return true;
            }
            p = pv.getParent();
        }
        return false;
    }

    /** 组里最后一行不画分隔线，免得贴着圆角。 */
    private static boolean lastInGroup(View v) {
        android.view.ViewParent p = v.getParent();
        if (!(p instanceof ViewGroup)) return true;
        ViewGroup g = (ViewGroup) p;
        boolean seen = false;
        for (int i = 0; i < g.getChildCount(); i++) {
            View ch = g.getChildAt(i);
            if (ch == v) {
                seen = true;
                continue;
            }
            if (seen && ch.getVisibility() == View.VISIBLE) return false;
        }
        return true;
    }

    /** 一行底部那道 1dp 的分隔线（左端从文字起始处开始，像原生设置页）。 */
    private static final class RowLine extends Drawable {
        private final android.graphics.Paint pen = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final int inset;
        private final int thick;

        RowLine(int color, int inset, int thick) {
            this.pen.setColor(color);
            this.inset = inset;
            this.thick = thick;
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            if (b.isEmpty()) return;
            canvas.drawRect(b.left + inset, b.bottom - thick, b.right, b.bottom, pen);
        }

        @Override
        public void setAlpha(int alpha) {
            pen.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            pen.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** 那道几乎看不见的边：日间用墨的 6%，夜间用白的 8%。 */
    private static int edge(Context c, boolean dark, float dayAlpha) {
        int base = Skin.attr(c, R.attr.cInk);
        return Skin.alpha(base, dark ? 0.10f : dayAlpha);
    }

    /** 背景资源 id：View 没有公开的 getter，读这一个字段最省事（同进程，无需权限）。 */
    private static int bgResId(View v) {
        try {
            Field f = View.class.getDeclaredField("mBackgroundResource");
            f.setAccessible(true);
            Object o = f.get(v);
            return o instanceof Integer ? (Integer) o : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    private static String entryName(Context c, int res) {
        try {
            return c.getResources().getResourceEntryName(res);
        } catch (Throwable t) {
            return "";
        }
    }

    // ---------------------------------------------------------------- 触感

    /** 只有小控件、且没人抢触摸时才接按压反馈。 */
    private static boolean wantsPress(View v) {
        if (!(v instanceof TextView) && !(v instanceof android.widget.ImageButton)) return false;
        int w = v.getWidth(), h = v.getHeight();
        if (w > dp(v.getContext(), 200) || h > dp(v.getContext(), 80)) return false;
        return !hasTouchListener(v);
    }

    private static boolean hasTouchListener(View v) {
        try {
            java.lang.reflect.Method m = View.class.getDeclaredMethod("getListenerInfo");
            m.setAccessible(true);
            Object li = m.invoke(v);
            if (li == null) return false;
            java.lang.reflect.Field f = li.getClass().getDeclaredField("mOnTouchListener");
            f.setAccessible(true);
            return f.get(li) != null;
        } catch (Throwable t) {
            return true;   // 读不到就当有人在用，宁可不动
        }
    }

    private static void pressScale(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        view.animate().scaleX(0.972f).scaleY(0.972f).setDuration(110).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1f).scaleY(1f).setDuration(170).start();
                        break;
                    default:
                        break;
                }
                return false;   // 不吃事件，click 与长按照旧
            }
        });
    }

    // ---------------------------------------------------------------- 首页外壳

    /**
     * 首页那一套壳：大标题 + 下划线式分段 + 悬浮 dock。
     * 只在 MainActivity 调用；其它页面靠 install() 的通用加工。
     */
    public static void shell(Activity a) {
        if (a == null || !active(a)) return;
        Context c = a;

        // 顶栏：只把玻璃换成平纸，账户行、搜索、登录都留在原位——
        // 之前把头像行撤掉、另加一个大标题，反而把身份和状态灯藏了，也不该由主题来决定有没有账户
        View shell = a.findViewById(R.id.header_shell);
        if (shell != null) {
            shell.setBackgroundColor(paper(c));
            shell.setPadding(dp(c, 20), shell.getPaddingTop(), dp(c, 20), dp(c, 4));
        }
        View ambient = a.findViewById(R.id.ambient);
        if (ambient != null) {
            // 「接着读」这一条：纸底 + 一道极淡的边，比实心凹陷轻
            Look L = look(c);
            GradientDrawable g = new GradientDrawable();
            g.setColor(surface(c));
            g.setCornerRadius(Math.min(dim(c, R.attr.cRadiusPill, 999f), dp(c, 999)));
            g.setStroke(Math.max(1, dp(c, L.stroke)), edge(c, Skin.dark(c), Math.max(L.alpha, 0.08f)));
            ambient.setBackground(g);
            ViewGroup.LayoutParams lp = ambient.getLayoutParams();
            if (lp != null) {
                lp.height = dp(c, 24);
                ambient.setLayoutParams(lp);
            }
        }

        // 分段：胶囊槽换成下划线，槽底透明，字放大一号
        View seg = a.findViewById(R.id.seg);
        if (seg != null) {
            seg.setBackgroundColor(Color.TRANSPARENT);
            ViewGroup.LayoutParams lp = seg.getLayoutParams();
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).topMargin = dp(c, 2);
            }
        }
        View cursor = a.findViewById(R.id.seg_cursor);
        if (cursor != null) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Skin.attr(c, R.attr.cInk));
            g.setCornerRadius(Math.min(dim(c, R.attr.cRadiusPill, 999f), dp(c, 4)));
            cursor.setBackground(g);
        }
        int[] labels = {R.id.seg_posts, R.id.seg_featured, R.id.seg_moments};
        for (int id : labels) {
            View t = a.findViewById(id);
            if (t instanceof TextView) {
                ((TextView) t).setTextSize(15f);
                ((TextView) t).setLetterSpacing(0f);
            }
        }

        // 登录：实心胶囊改成文字按钮
        View login = a.findViewById(R.id.header_login);
        if (login instanceof TextView) {
            TextView t = (TextView) login;
            GradientDrawable g = new GradientDrawable();
            g.setColor(Color.TRANSPARENT);
            g.setCornerRadius(dp(c, 999));
            t.setBackground(g);
            t.setTextColor(Skin.attr(c, R.attr.cBrand));
            t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            t.setPadding(dp(c, 6), 0, dp(c, 6), 0);
        }

        // 搜索：圆钮改成方形，尺寸收到 32dp，别顶到屏幕边
        View search = a.findViewById(R.id.btn_search);
        if (search != null) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(sunk(c));
            float sr = Math.min(dim(c, R.attr.cRadiusPill, 999f), dp(c, 10));
            g.setCornerRadius(sr);
            g.setStroke(Math.max(1, dp(c, look(c).stroke)),
                    edge(c, Skin.dark(c), look(c).alpha));
            search.setBackground(g);
            ViewGroup.LayoutParams lp = search.getLayoutParams();
            if (lp != null) {
                lp.width = dp(c, 32);
                lp.height = dp(c, 32);
                search.setLayoutParams(lp);
            }
        }

        // 底栏：玻璃条换成浮起来的 dock；不设 elevation，圆角外面不再有阴影
        View navWrap = a.findViewById(R.id.nav);
        if (navWrap instanceof ViewGroup) {
            ViewGroup w = (ViewGroup) navWrap;
            w.setPadding(dp(c, 24), 0, dp(c, 24), dp(c, 16));
        }
        View nav = a.findViewById(R.id.nav_bar);
        if (nav != null) {
            Look L = look(c);
            float dockR = Math.min(dim(c, R.attr.cRadiusSheet, 28f), dp(c, 30));
            GradientDrawable dock = new GradientDrawable();
            dock.setColor(surface(c));
            dock.setCornerRadius(dockR);
            dock.setStroke(Math.max(1, dp(c, L.stroke)), edge(c, Skin.dark(c), Math.max(L.alpha, 0.10f)));
            nav.setBackground(cast(c, dock, dockR, L));
            nav.setElevation(0f);
            ViewGroup.LayoutParams lp = nav.getLayoutParams();
            if (lp != null) {
                lp.height = dp(c, 60);
                nav.setLayoutParams(lp);
            }
            if (nav instanceof GlassNavBar) ((GlassNavBar) nav).setFlat(true);
        }
        int[] tabs = {R.id.tv_posts, R.id.tv_dm, R.id.tv_me};
        for (int id : tabs) {
            View t = a.findViewById(id);
            if (t != null) t.setVisibility(View.GONE);
        }
        int[] icons = {R.id.iv_posts, R.id.iv_dm, R.id.iv_me};
        for (int id : icons) {
            View t = a.findViewById(id);
            if (t instanceof ImageView) {
                ViewGroup.LayoutParams lp = t.getLayoutParams();
                if (lp != null) {
                    lp.width = dp(c, 22);
                    lp.height = dp(c, 22);
                }
            }
        }
        // 写文章按钮保持原样（原来的图标 + 文案 + 位置），只把圆角收成胶囊
        View fab = a.findViewById(R.id.fab);
        if (fab instanceof com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton) {
            com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton f =
                    (com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton) fab;
            f.setCornerRadius(dp(c, pillRadius(c)));
        }
    }

    /** 后面的页面切回首页时，顶栏的背景会被 paintNav 改回去，这里给它重新上一次纸。 */
    public static void repaintHeader(Activity a) {
        if (a == null || !active(a)) return;
        View shell = a.findViewById(R.id.header_shell);
        if (shell != null) shell.setBackgroundColor(paper(a));
    }
}
