package io.github.zxcv10336.blogadmin.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 轻量图片加载：只负责说说里的配图（后端返回的公开地址或站点图片）。
 * 走内存 LruCache + 圆角绘制，不引第三方库。
 */
public final class Pics {

    private Pics() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile OkHttpClient CLIENT = new OkHttpClient();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(3);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    /** 圆角图也缓存一份，滚动时不再每次重画整张。 */
    private static final LruCache<String, Bitmap> ROUNDED = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    private static volatile boolean diskReady = false;

    /** 给网络图加一层磁盘缓存，翻回上一屏不必再下一遍。 */
    private static void ensureDisk(android.content.Context ctx) {
        if (diskReady || ctx == null) return;
        synchronized (Pics.class) {
            if (diskReady) return;
            try {
                java.io.File dir = new java.io.File(ctx.getCacheDir(), "pics");
                if (!dir.exists()) dir.mkdirs();
                CLIENT = new OkHttpClient.Builder()
                        .cache(new okhttp3.Cache(dir, 48L * 1024 * 1024))
                        .build();
            } catch (Throwable ignored) {
            }
            diskReady = true;
        }
    }

    public static void load(final ImageView view, final String url, final float radiusDp) {
        if (url == null || url.isEmpty()) return;
        ensureDisk(view.getContext());
        view.setTag(url);
        String key = url + "@" + radiusDp;
        Bitmap done = ROUNDED.get(key);
        if (done != null) {
            view.setImageBitmap(done);
            return;
        }
        Bitmap hit = CACHE.get(url);
        if (hit != null) {
            Bitmap r = round(hit, radiusDp);
            if (r != null) ROUNDED.put(key, r);
            view.setImageBitmap(r);
            return;
        }
        view.setImageDrawable(null);
        POOL.execute(() -> {
            try {
                Request req = new Request.Builder().url(url).build();
                Response res = CLIENT.newCall(req).execute();
                byte[] data = res.body() == null ? null : res.body().bytes();
                if (data == null || data.length == 0) return;
                final Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                if (bmp == null) return;
                CACHE.put(url, bmp);
                final Bitmap r = round(bmp, radiusDp);
                if (r != null) ROUNDED.put(key, r);
                MAIN.post(() -> {
                    if (url.equals(view.getTag()) && r != null) view.setImageBitmap(r);
                });
            } catch (Throwable ignored) {
            }
        });
    }

    private static Bitmap round(Bitmap src, float radiusDp) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        float r = Math.max(0, radiusDp) * 3f;
        c.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
        return out;
    }

    /** 缩略图控件统一尺寸：宽度撑满、按 4:3 截高。 */
    public static void fit(ImageView view, int heightDp) {
        view.setAdjustViewBounds(false);
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setVisibility(View.VISIBLE);
        android.view.ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp != null) {
            lp.height = (int) (heightDp * view.getResources().getDisplayMetrics().density);
            view.setLayoutParams(lp);
        }
    }
}
