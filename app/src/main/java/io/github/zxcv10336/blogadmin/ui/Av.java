package io.github.zxcv10336.blogadmin.ui;


import io.github.zxcv10336.blogadmin.Work;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.LruCache;
import android.widget.TextView;

import java.util.WeakHashMap;

import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;

import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 圆形头像：账号里存的是 data URL（base64）就直接解，存的是 http 链接就异步下载，
 * 都没有才退回昵称首字，和站点、后台同一套做法。用 TextView 承担，省掉一层 FrameLayout。
 */
public final class Av {

    private Av() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final OkHttpClient CLIENT = new OkHttpClient();
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    /** data URL 每次解 base64 很贵，解出来的位图按地址记住，滚动时不重复解。 */
    private static final LruCache<String, Bitmap> B64 = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    /** 头像角标：博主金色星、编辑紫色星，角色变了就地换，不用重进页面。 */
    private static final java.util.Map<TextView, String> ROLES = new WeakHashMap<>();
    private static final int GOLD = Color.parseColor("#D4A017");
    private static final int PURPLE = Color.parseColor("#7C4DFF");

    public static void bind(TextView view, String name, String avatar, float initialSp, String role) {
        ROLES.put(view, role == null ? "" : role);
        bind(view, name, avatar, initialSp);
    }

    /** 角色补刷：列表复用时头像不变也要能把星换对。 */
    public static void role(TextView view, String role) {
        ROLES.put(view, role == null ? "" : role);
        dress(view);
    }

    private static void dress(TextView view) {
        String role = ROLES.get(view);
        Drawable base = view.getBackground();
        if (base instanceof Badge) {
            Drawable inner = ((Badge) base).base;
            boolean gold = "admin".equals(role);
            boolean purple = "editor".equals(role);
            if (!gold && !purple) { view.setBackground(inner); return; }
            view.setBackground(new Badge(inner, gold));
            return;
        }
        boolean gold = "admin".equals(role);
        boolean purple = "editor".equals(role);
        if ((gold || purple) && base != null) view.setBackground(new Badge(base, gold));
    }

    /** 把圆形头像原样画一遍，右下角压一颗白底星星。 */
    private static final class Badge extends Drawable implements Drawable.Callback {
        final Drawable base;
        final boolean gold;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path star = new Path();

        Badge(Drawable base, boolean gold) {
            this.base = base;
            this.gold = gold;
            base.setCallback(this);
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(1.2f);
            ring.setColor(Color.parseColor("#33FFFFFF"));
            fill.setColor(gold ? GOLD : PURPLE);
        }

        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            base.setBounds(b);
            base.draw(canvas);
            float w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            float r = Math.max(w, h) * 0.22f;
            float cx = b.right - r - w * 0.015f;
            float cy = b.bottom - r - h * 0.015f;
            // 白色描边底盘，压在深色头像上也看得清
            fill.setStyle(Paint.Style.FILL);
            int color = fill.getColor();
            fill.setColor(Color.WHITE);
            canvas.drawCircle(cx, cy, r * 1.12f, fill);
            fill.setColor(color);
            canvas.drawCircle(cx, cy, r, fill);
            star.reset();
            float outer = r * 0.72f, inner = outer * 0.44f;
            for (int i = 0; i < 10; i++) {
                double ang = Math.toRadians(-90 + i * 36);
                float rad = (i % 2 == 0) ? outer : inner;
                float x = cx + (float) (Math.cos(ang) * rad);
                float y = cy + (float) (Math.sin(ang) * rad);
                if (i == 0) star.moveTo(x, y); else star.lineTo(x, y);
            }
            star.close();
            Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
            white.setColor(Color.WHITE);
            white.setStyle(Paint.Style.FILL);
            canvas.drawPath(star, white);
        }

        @Override public void setAlpha(int alpha) { base.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter cf) { base.setColorFilter(cf); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return base.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return base.getIntrinsicHeight(); }
        @Override public void invalidateDrawable(Drawable who) { invalidateSelf(); }
        @Override public void scheduleDrawable(Drawable who, Runnable what, long when) { scheduleSelf(what, when); }
        @Override public void unscheduleDrawable(Drawable who, Runnable what) { unscheduleSelf(what); }
    }

    public static void bind(TextView view, String name, String avatar, float initialSp) {
        String nm = name == null ? "" : name.trim();
        if (!nm.isEmpty()) view.setText(nm.substring(0, 1));
        view.setTextSize(initialSp);
        view.setTextColor(Skin.brand(view.getContext()));
        view.setBackgroundResource(R.drawable.bg_avatar);

        Bitmap bmp = decode(avatar);
        if (bmp != null) {
            apply(view, bmp);
            return;
        }
        if (avatar != null && avatar.startsWith("http")) loadUrl(view, avatar);
        else view.setText(nm.isEmpty() ? "" : nm.substring(0, 1));
        dress(view);
    }

    private static void loadUrl(final TextView view, final String url) {
        Bitmap hit = CACHE.get(url);
        if (hit != null) {
            apply(view, hit);
            return;
        }
        final String tag = url + "#" + System.identityHashCode(view);
        view.setTag(R.id.up_av, tag);
        Work.io(() -> {
            try (Response resp = CLIENT.newCall(new Request.Builder().url(url).build()).execute()) {
                if (resp.body() == null) return;
                byte[] bytes = resp.body().bytes();
                final Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bmp == null) return;
                CACHE.put(url, bmp);
                MAIN.post(() -> {
                    if (tag.equals(view.getTag(R.id.up_av))) apply(view, bmp);
                });
            } catch (Exception e) {
                // 网络图失败就保留首字，不打扰用户
            }
        }, "avatar");
    }

    private static void apply(TextView view, Bitmap bmp) {
        RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(view.getResources(), bmp);
        d.setCircular(true);
        view.setText("");
        view.setBackground(d);
        dress(view);
    }

    public static Bitmap decode(String avatar) {
        if (avatar == null || avatar.isEmpty() || avatar.startsWith("http")) return null;
        Bitmap cached = B64.get(avatar);
        if (cached != null) return cached;
        try {
            String pure = avatar.contains(",") ? avatar.substring(avatar.indexOf(',') + 1) : avatar;
            byte[] bytes = Base64.decode(pure, Base64.DEFAULT);
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bmp != null) B64.put(avatar, bmp);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    /** 名片里的大头像半径更宽裕，单独给个色。 */
    public static void bindLarge(TextView view, String name, String avatar) {
        bind(view, name, avatar, 20f);
        dress(view);
        if (decode(avatar) == null) view.setTextColor(Skin.brand(view.getContext()));
    }

    static int fadeBrand() { return Color.parseColor("#1FB3342B"); }
}
