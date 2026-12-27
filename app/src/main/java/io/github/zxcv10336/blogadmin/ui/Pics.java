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
    /** 线程数跟核数走：一屏三张图时 3 个线程经常排队，8 核机上放到 6 个才跟得上。 */
    private static final int WORKERS = Math.max(3, Math.min(6,
            Runtime.getRuntime().availableProcessors()));
    private static final ExecutorService POOL = Executors.newFixedThreadPool(WORKERS);
    /** 位图缓存按可用内存取 1/8、封顶 48MB：低端机不会被顶爆，高端机多留两三屏。 */
    private static final int CACHE_BYTES = (int) Math.min(48L * 1024 * 1024,
            Runtime.getRuntime().maxMemory() / 8);
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(CACHE_BYTES) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    /** 圆角图也缓存一份，滚动时不再每次重画整张。 */
    private static final LruCache<String, Bitmap> ROUNDED =
            new LruCache<String, Bitmap>(Math.min(16 * 1024 * 1024, CACHE_BYTES / 2)) {
        @Override protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    private static volatile boolean diskReady = false;

    /** 列表在滑：新的图片请求先压着，停下再补。 */
    private static volatile boolean SCROLLING = false;
    private static final java.util.ArrayDeque<Runnable> DEFERRED = new java.util.ArrayDeque<>();
    private static final int DEFERRED_MAX = 40;

    /** 由 ScrollGate 在滚动状态变化时调用；多个列表共用一个计数，最后一个停下才恢复。 */
    public static void setScrolling(boolean scrolling) {
        SCROLLING = scrolling;
        if (scrolling) return;
        java.util.List<Runnable> run = new java.util.ArrayList<>();
        synchronized (DEFERRED) {
            while (!DEFERRED.isEmpty()) run.add(DEFERRED.poll());
        }
        for (Runnable r : run) r.run();
    }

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

    /** 图片磁盘缓存当前占用（OkHttp 是两级散列目录，要递归数）。 */
    public static long diskSize() {
        return sizeOf(new java.io.File(io.github.zxcv10336.blogadmin.App.ctx().getCacheDir(), "pics"));
    }

    private static long sizeOf(java.io.File d) {
        java.io.File[] fs = d == null ? null : d.listFiles();
        if (fs == null) return 0;
        long sum = 0;
        for (java.io.File f : fs) sum += f.isDirectory() ? sizeOf(f) : f.length();
        return sum;
    }

    /** 清空图片缓存：内存两层 + 磁盘，靠 OkHttp 自己的 evictAll，不手删目录免得留下半截文件。 */
    public static void evictDisk() {
        synchronized (Pics.class) {
            try {
                if (CLIENT != null && CLIENT.cache() != null) CLIENT.cache().evictAll();
            } catch (Throwable ignored) {
            }
        }
        CACHE.evictAll();
        ROUNDED.evictAll();
    }

    /** 采样宽度分桶：向上取到 160 的倍数，窗口抖几像素不会白白重解码。 */
    private static int bucket(int px) {
        return px <= 0 ? 0 : ((px + 159) / 160) * 160;
    }

    public static void load(final ImageView view, final String url, final float radiusDp) {
        if (url == null || url.isEmpty()) return;
        ensureDisk(view.getContext());
        // 同一张图在列表缩略图和详情大图里要的像素差好几倍：缓存按尺寸分桶，
        // 否则先解码的高清图会被小控件沿用（白占内存），先解码的小图会被大图放大（发虚）。
        final int wantPx = targetPx(view);
        final String ck = url + "#" + bucket(wantPx);
        String key = url + "@" + radiusDp;
        Bitmap done = ROUNDED.get(key);
        if (done != null) {
            view.setImageBitmap(done);
            return;
        }
        Bitmap hit = CACHE.get(ck);
        if (hit != null) {
            Bitmap r = round(hit, radiusDp);
            if (r != null) ROUNDED.put(key, r);
            view.setImageBitmap(r);
            return;
        }
        // 换图时先清掉上一张，别让旧图在新图到达前冒充（所以 tag 要在判断之后再写）
        if (!url.equals(view.getTag())) view.setImageDrawable(null);
        view.setTag(url);
        // 列表正在快速滑动：先记下来，停下来再发。滑过去的图本来也没人看，白占带宽还拖慢滚动。
        if (SCROLLING) {
            synchronized (DEFERRED) {
                if (DEFERRED.size() >= DEFERRED_MAX) DEFERRED.poll();
                DEFERRED.add(() -> load(view, url, radiusDp));
            }
            return;
        }
        final boolean owner;
        synchronized (WAIT) {
            java.util.ArrayList<ImageView> q = WAIT.get(ck);
            if (q == null) {
                q = new java.util.ArrayList<>();
                WAIT.put(ck, q);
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
                        bmp = decodeFit(data, wantPx);
                    }
                }
                if (bmp != null) CACHE.put(ck, bmp);
            } catch (Throwable ignored) {
            }
            final Bitmap got = bmp;
            final Bitmap r = got == null ? null : round(got, radiusDp);
            if (r != null) ROUNDED.put(key, r);
            final java.util.ArrayList<ImageView> waiters;
            synchronized (WAIT) {
                waiters = WAIT.remove(ck);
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
        final String ck = url + "#" + bucket(maxWidth);
        Bitmap hit = CACHE.get(ck);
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
                if (bm != null) CACHE.put(ck, bm);
                return bm;
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** 这张图最终要塞进多宽的格子：控件宽度优先，没量到时按屏宽六成估。 */
    private static int targetPx(ImageView v) {
        int w = v.getWidth();
        if (w <= 0) {
            android.view.ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && lp.width > 0) w = lp.width;
        }
        if (w <= 0) {
            w = (int) (v.getResources().getDisplayMetrics().widthPixels * 0.62f);
        }
        return Math.max(180, w);
    }

    /**
     * 按目标宽度采样解码。
     * 以前不管多大都整张解出来：1080×1440 的照片一次占 6 MB，圆角再复制一份，
     * 列表滚两屏就开始 GC，表现就是「滑一下卡一下」。采样到格子大小之后同样一张只占 0.4 MB 左右。
     */
    private static Bitmap decodeFit(byte[] data, int wantPx) {
        BitmapFactory.Options bound = new BitmapFactory.Options();
        bound.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, bound);
        int sample = 1;
        if (bound.outWidth > 0) {
            // 缩到「不小于目标的七成」为止：1080 宽的图在 680 的格子里取 2，
            // 540 宽铺回去肉眼看不出差别，内存却只有四分之一。
            while (bound.outWidth / (sample * 2) >= wantPx * 0.7 && sample < 8) sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        // 说说配图都是照片，RGB_565 够用，内存再省一半
        opts.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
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
