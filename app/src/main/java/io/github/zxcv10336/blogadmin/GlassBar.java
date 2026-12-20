package io.github.zxcv10336.blogadmin;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * 底栏采样：每 16~100ms 把底栏后面那一条内容截成一张极小的图，喂给 GlassNavBar。
 * 只截那条窄带，并按实测耗时自适应节流，主线程不会被拖住。
 */
public final class GlassBar {

    private static final int SAMPLE_W = 132;
    private static final long MIN_GAP = 16L;
    private static final long MAX_GAP = 100L;

    private final View content;
    private final GlassNavBar bar;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Bitmap last;
    private boolean running;
    private long lastSnap;
    private long gap = MIN_GAP;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            long now = System.nanoTime() / 1_000_000L;
            if (now - lastSnap >= gap) {
                lastSnap = now;
                long t0 = System.nanoTime();
                snap();
                long cost = (System.nanoTime() - t0) / 1_000_000L;
                gap = Math.min(MAX_GAP, Math.max(MIN_GAP, cost * 3));
            }
            handler.postDelayed(this, MIN_GAP);
        }
    };

    private GlassBar(View content, GlassNavBar bar) {
        this.content = content;
        this.bar = bar;
    }

    /** 主界面：底栏玻璃。顶栏下面是环境光，不需要采样。 */
    public static GlassBar install(Activity a) {
        View content = a.findViewById(R.id.container);
        View nav = a.findViewById(R.id.nav_bar);
        if (content == null || !(nav instanceof GlassNavBar)) return null;
        GlassBar gb = new GlassBar(content, (GlassNavBar) nav);
        nav.post(gb::start);
        return gb;
    }

    void start() {
        if (running) return;
        running = true;
        lastSnap = 0;
        gap = MIN_GAP;
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    public void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }

    private void snap() {
        int bw = bar.getWidth();
        int bh = bar.getHeight();
        if (!bar.isShown() || bw <= 0 || bh <= 0) return;
        if (content.getWidth() <= 0 || content.getHeight() <= 0) return;
        int[] c = new int[2];
        int[] b = new int[2];
        content.getLocationOnScreen(c);
        bar.getLocationOnScreen(b);
        int dx = b[0] - c[0];
        int dy = b[1] - c[1];
        float k = SAMPLE_W / (float) bw;
        int w = Math.max(12, Math.round(bw * k));
        int h = Math.max(6, Math.round(bh * k));
        Bitmap bmp = last;
        if (bmp == null || bmp.isRecycled() || bmp.getWidth() != w || bmp.getHeight() != h) {
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            last = bmp;
        } else {
            bmp.eraseColor(Color.TRANSPARENT);
        }
        try {
            Canvas canvas = new Canvas(bmp);
            canvas.drawColor(Skin.night(bar.getContext())
                    ? Color.rgb(0x0B, 0x0F, 0x16) : Color.rgb(0xF4, 0xF6, 0xFB));
            canvas.scale(k, k);
            canvas.clipRect(dx, dy, dx + bw, dy + bh);
            canvas.translate(-dx, -dy);
            content.draw(canvas);
        } catch (Throwable ignored) {
            return;
        }
        bar.setBackdrop(bmp);
    }
}
