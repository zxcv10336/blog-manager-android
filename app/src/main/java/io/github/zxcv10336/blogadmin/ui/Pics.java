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

import io.github.zxcv10336.blogadmin.Net;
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
    /** 共用 Net 的连接池与线程池，只额外挂一层磁盘缓存：换个页面不用重新握手。 */
    private static volatile OkHttpClient CLIENT = new OkHttpClient();

    /** 同一个地址同一时间只下一次：列表快速滚动时不让同一张图排队请求多次。 */
    private static final java.util.HashMap<String, java.util.ArrayList<ImageView>> WAIT = new java.util.HashMap<>();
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
                CLIENT = Net.client(ctx).newBuilder()
                        .cache(new okhttp3.Cache(dir, 64L * 1024 * 1024))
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
        if (!url.equals(view.getTag())) view.setImageDrawable(null);
        final boolean owner;
        synchronized (WAIT) {
            java.util.ArrayList<ImageView> q = WAIT.get(url);
            if (q == null) {
                q = new java.util.ArrayList<>();
                WAIT.put(url, q);
                owner = true;
            } else {
                owner = false;
            }
            q.add(view);
        }
        if (!owner) return;
        POOL.execute(() -> {
            Bitmap bmp = null;
            try {
                Request req = new Request.Builder().url(url).build();
                try (Response res = CLIENT.newCall(req).execute()) {
                    byte[] data = res.body() == null ? null : res.body().bytes();
                    if (data != null && data.length > 0) {
                        bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                    }
                }
                if (bmp != null) CACHE.put(url, bmp);
            } catch (Throwable ignored) {
            }
            final Bitmap got = bmp;
            final Bitmap r = got == null ? null : round(got, radiusDp);
            if (r != null) ROUNDED.put(key, r);
            final java.util.ArrayList<ImageView> waiters;
            synchronized (WAIT) {
                waiters = WAIT.remove(url);
            }
            MAIN.post(() -> {
                if (r == null || waiters == null) return;
                for (ImageView v : waiters) {
                    if (url.equals(v.getTag())) v.setImageBitmap(r);
                }
            });
        });
    }

    /**
     * 同步取一张图，给分享卡这类「必须等图到手才能画」的地方用。
     * 命中内存缓存直接返回；没命中就下一次，失败给 null（卡片按无图排版，不挡分享）。
     */
    public static Bitmap sync(android.content.Context ctx, String url, int maxWidth) {
        if (url == null || url.isEmpty()) return null;
        ensureDisk(ctx);
        Bitmap hit = CACHE.get(url);
        if (hit != null) return hit;
        try {
            Request req = new Request.Builder().url(url)
                    .header("User-Agent", "Yunshangyi-BlogAdmin")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .build();
            try (Response res = CLIENT.newCall(req).execute()) {
                if (!res.isSuccessful() || res.body() == null) return null;
                byte[] data = res.body().bytes();
                if (data == null || data.length == 0) return null;
                BitmapFactory.Options bound = new BitmapFactory.Options();
                bound.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, bound);
                int sample = 1;
                int cap = Math.max(240, maxWidth);
                while (bound.outWidth / (sample * 2) >= cap && sample < 8) sample *= 2;
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                Bitmap bm = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                if (bm != null) CACHE.put(url, bm);
                return bm;
            }
        } catch (Throwable t) {
            return null;
        }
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
