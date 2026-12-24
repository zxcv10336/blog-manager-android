package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;

import androidx.core.content.ContextCompat;

/**
 * 液体玻璃：一层真正的「折射过的背面」。
 *
 * 画法（全部走 Canvas 老接口，不吃 GPU 私有 API，任何机型都一样）：
 *  1. 背面小图放大铺底 —— 字压成色雾，看得出内容在动；
 *  2. 玻璃层：上亮下暗的冷白（夜间冷黑），顶端一道高光；
 *  3. 镜片边：把同一张背面图放大一点点，只画在离边 9dp 的环里 —— 边缘视觉上被「折」进来；
 *  4. 色散：同一圈再叠红、蓝两遍，错开 1px，边缘泛一点彩边；
 *  5. 外圈 1dp 渐变描边 + 底部内阴影，让玻璃有厚度。
 */
public final class LiquidGlass extends Drawable {

    public static final int BAR = 0;
    public static final int CARD = 1;
    public static final int LENS = 2;

    private final Context app;
    private final float density;
    final boolean night;
    /** 磨砂主题：白雾更浓、色散收掉、描边更亮 —— 磨砂要的是「雾」，不是「镜片彩边」。 */
    final boolean frost;
    /** 主题色偏：0 云蓝 / 1 薄荷 / 2 暮紫。玻璃面朝主题色偏一点点，顶栏底栏才不是三套一模一样的白。 */
    final int tone;
    /** 纯黑主题：霜面直接落黑，别用带蓝的夜雾。 */
    final boolean ink;
    private final int mode;

    private final Paint blur = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint inner = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chroma = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint lensPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF ring = new RectF();
    private final Matrix matrix = new Matrix();
    private final Path clip = new Path();
    private final Path ringPath = new Path();

    private Bitmap backdrop;
    private float radiusDp = 26f;

    public LiquidGlass(Context ctx, int mode) {
        this.app = ctx.getApplicationContext();
        this.density = ctx.getResources().getDisplayMetrics().density;
        this.night = Skin.dark(ctx);
        String key = Prefs.get(ctx).uiTheme();
        this.frost = Skin.THEME_FROST.equals(key);
        this.tone = Skin.THEME_JADE.equals(key) ? 1
                : Skin.THEME_INDIGO.equals(key) ? 2
                : Skin.THEME_SAND.equals(key) ? 3
                : Skin.THEME_CELADON.equals(key) ? 4
                : Skin.THEME_SUNSET.equals(key) ? 5 : 0;
        this.ink = Skin.THEME_BLACK.equals(key);
        this.mode = mode;
        blur.setFilterBitmap(true);
        chroma.setAlpha(mode == LENS ? 0 : (frost ? 12 : 46));
        chroma.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density * 1.1f));
        inner.setStyle(Paint.Style.STROKE);
        inner.setStrokeWidth(density * 6f);
        lensPaint.setAlpha(mode == LENS ? 0 : 120);
    }

    float density() {
        return density;
    }

    public LiquidGlass radius(float dp) {
        this.radiusDp = dp;
        return this;
    }

    /** 背面快照：越小越糊，也越省。传 null 表示没有背面（纯霜面）。 */
    public void setBackdrop(Bitmap b) {
        this.backdrop = b;
        if (b != null) {
            blur.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            lensPaint.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            chroma.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        }
        invalidateSelf();
    }

    private void syncMatrix(Paint p, float scale) {
        if (!(p.getShader() instanceof BitmapShader) || backdrop == null) return;
        if (box.width() <= 0 || box.height() <= 0) return;
        float sx = box.width() / backdrop.getWidth();
        float sy = box.height() / backdrop.getHeight();
        matrix.setScale(sx * scale, sy * scale);
        matrix.postTranslate(box.centerX() - box.width() * scale / 2f,
                box.centerY() - box.height() * scale / 2f);
        p.getShader().setLocalMatrix(matrix);
    }

    @Override public void draw(Canvas canvas) {
        box.set(getBounds());
        if (box.isEmpty()) return;
        float r = radiusDp * density;
        clip.reset();
        clip.addRoundRect(box, r, r, Path.Direction.CW);

        int save = canvas.save();
        canvas.clipPath(clip);

        // 1. 背面（镜片不加背面，只在玻璃上浮一层更亮的高光）
        if (mode != LENS && backdrop != null && !backdrop.isRecycled()) {
            syncMatrix(blur, 1f);
            canvas.drawRect(box, blur);
        } else {
            canvas.drawColor(ContextCompat.getColor(app, R.color.glass_card));
        }

        // 2. 霜面（上亮下暗）
        int vTop, vBottom;
        if (mode == LENS) {
            vTop = night ? 0x2EFFFFFF : 0x66FFFFFF;
            vBottom = night ? 0x14FFFFFF : 0x33FFFFFF;
        } else if (ink) {
            vTop = mode == CARD ? 0xE60A0A0C : 0xF20A0A0C;
            vBottom = mode == CARD ? 0xD9000000 : 0xE6000000;
        } else if (mode == CARD) {
            vTop = night ? (frost ? 0xA6141A26 : 0x8A141A26) : (frost ? 0xD9FFFFFF : 0x8AFFFFFF);
            vBottom = night ? (frost ? 0x7A10151F : 0x5910151F) : (frost ? 0xB8FFFFFF : 0x4DFFFFFF);
        } else {
            vTop = night ? (frost ? 0xC71B2230 : 0xB31B2230) : (frost ? 0xE6FFFFFF : 0xB8FFFFFF);
            vBottom = night ? (frost ? 0xA610151F : 0x8C10151F) : (frost ? 0xC7FFFFFF : 0x8CFFFFFF);
        }
        veil.setShader(new LinearGradient(box.left, box.top, box.left, box.bottom,
                tone(vTop), tone(vBottom), Shader.TileMode.CLAMP));
        canvas.drawRect(box, veil);

        // 3. 镜片边：同一张背面放大 1.12 只画边缘环
        if (backdrop != null && !backdrop.isRecycled() && mode != LENS) {
            ring.set(box);
            float inset = 9f * density;
            ring.inset(inset, inset);
            ringPath.reset();
            ringPath.addRoundRect(box, r, r, Path.Direction.CW);
            Path hole = new Path();
            hole.addRoundRect(ring, Math.max(0f, r - inset), Math.max(0f, r - inset), Path.Direction.CW);
            ringPath.op(hole, Path.Op.DIFFERENCE);
            int s2 = canvas.save();
            canvas.clipPath(ringPath);
            syncMatrix(lensPaint, 1.12f);
            canvas.drawRect(box, lensPaint);
            // 4. 色散：红蓝各偏一点
            chroma.setColorFilter(new ColorMatrixColorFilter(strip(false)));
            syncMatrix(chroma, 1.13f);
            canvas.drawRect(box, chroma);
            chroma.setColorFilter(new ColorMatrixColorFilter(strip(true)));
            syncMatrix(chroma, 1.11f);
            canvas.drawRect(box, chroma);
            chroma.setColorFilter(null);
            canvas.restoreToCount(s2);
        }

        // 5. 顶部高光
        gloss.setShader(new RadialGradient(box.left + box.width() * 0.22f, box.top - box.height() * 0.12f,
                Math.max(box.width(), box.height()) * 0.72f,
                ink ? 0x0FFFFFFF
                        : (night ? (frost ? 0x2EFFFFFF : 0x1FFFFFFF) : (frost ? 0x80FFFFFF : 0x66FFFFFF)),
                0x00FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRect(box, gloss);
        canvas.restoreToCount(save);

        // 6. 描边：上白下暗，厚度感
        rim.setShader(new LinearGradient(box.left, box.top, box.left, box.bottom,
                ink ? 0x4DFFFFFF : (night ? (frost ? 0x8CFFFFFF : 0x66FFFFFF) : (frost ? 0xE6FFFFFF : 0xB3FFFFFF)),
                ink ? 0x14FFFFFF : (night ? (frost ? 0x1FFFFFFF : 0x14FFFFFF) : (frost ? 0x4DFFFFFF : 0x33FFFFFF)),
                Shader.TileMode.CLAMP));
        float inset = Math.max(0.5f, density * 0.55f);
        RectF edge = new RectF(box);
        edge.inset(inset, inset);
        canvas.drawRoundRect(edge, Math.max(1f, r - inset), Math.max(1f, r - inset), rim);

        // 7. 底部内阴影
        inner.setShader(new LinearGradient(box.left, box.bottom - 10f * density, box.left, box.bottom,
                0x00000000, night ? 0x40000000 : 0x1A1B2A44, Shader.TileMode.CLAMP));
        RectF shadow = new RectF(box);
        shadow.inset(inset + density, inset + density);
        canvas.drawRoundRect(shadow, Math.max(1f, r - inset), Math.max(1f, r - inset), inner);
    }

    /** 往主题色里偏一点（磨砂不偏，它要的是纯白雾）。 */
    /** 玻璃要偏向的那一支主题色；夜间用提亮过的值，暗底上才偏得出来。 */
    private int toneColor() {
        switch (tone) {
            case 1: return 0x0EA394;
            case 2: return night ? 0x8B7BF0 : 0x6C5CE7;
            case 3: return night ? 0xD79A5C : 0xA8622E;
            case 4: return night ? 0x6FB79F : 0x3F7F6C;
            case 5: return night ? 0xEF7558 : 0xD9533C;
            default: return 0;
        }
    }

    private int tone(int c) {
        if (tone == 0 || frost) return c;
        int t = toneColor();
        float amt = night ? 0.16f : 0.11f;
        int a = (c >>> 24) & 0xFF;
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        int tr = (t >> 16) & 0xFF, tg = (t >> 8) & 0xFF, tb = t & 0xFF;
        r = Math.round(r * (1 - amt) + tr * amt);
        g = Math.round(g * (1 - amt) + tg * amt);
        b = Math.round(b * (1 - amt) + tb * amt);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /** 只留一个通道的色散滤镜：红边 / 蓝边。 */
    private static ColorMatrix strip(boolean red) {
        ColorMatrix m = new ColorMatrix();
        if (red) {
            m.set(new float[]{
                    1f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f});
        } else {
            m.set(new float[]{
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 1f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f});
        }
        return m;
    }

    @Override public void setAlpha(int alpha) {
        veil.setAlpha(alpha);
    }

    @Override public void setColorFilter(android.graphics.ColorFilter cf) {
    }

    @Override public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }

    @Override public void getOutline(Outline outline) {
        outline.setRoundRect(getBounds(), radiusDp * density);
    }

    /**
     * 按压回弹：按下去缩到 0.955，松手用带过冲的弹簧弹回。
     * 只改 scale，不动布局，列表里也不会跳。
     */
    public static void spring(final View v) {
        if (v == null) return;
        final float pressed = 0.955f;
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    view.animate().cancel();
                    view.animate().scaleX(pressed).scaleY(pressed).setDuration(110).start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(320)
                            .setInterpolator(new OvershootInterpolator(1.6f))
                            .start();
                    break;
            }
            return false;
        });
    }
}
