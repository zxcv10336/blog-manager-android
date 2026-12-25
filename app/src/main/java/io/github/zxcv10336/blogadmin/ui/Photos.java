package io.github.zxcv10336.blogadmin.ui;


import io.github.zxcv10336.blogadmin.Work;
import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ScaleGestureDetector;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.Net;
import io.github.zxcv10336.blogadmin.Prefs;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 全屏看图 + 存相册。
 *
 * 说说、转发里的配图都走这里：点一下打开黑底大图，可左右翻，右下角保存原图到相册。
 * 不引图片库，缩放交给系统 ImageView；保存直接写原始字节，不经过重编码，画质不掉。
 */
public final class Photos {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int REQ_SAVE = 0x51;

    /** 等待授权的那个地址（授权回来后接着存）。 */
    private static String pendingUrl;

    private Photos() {
    }

    public static void open(Activity act, List<String> urls, int start) {
        if (act == null || urls == null || urls.isEmpty()) return;
        final List<String> list = new ArrayList<>(urls);
        final int idx = Math.max(0, Math.min(start, list.size() - 1));

        final Dialog d = new Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(act);
        root.setBackgroundColor(Color.BLACK);

        // 一页一张：RecyclerView 横向 + PagerSnapHelper，跟手滑、松手吸附一页
        final RecyclerView pager = new RecyclerView(act);
        final LinearLayoutManager lm = new LinearLayoutManager(act, RecyclerView.HORIZONTAL, false);
        pager.setLayoutManager(lm);
        new PagerSnapHelper().attachToRecyclerView(pager);
        pager.setOverScrollMode(View.OVER_SCROLL_NEVER);
        root.addView(pager, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 底部工具条：上一张 / 第几张 / 保存 / 下一张
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(act, 14), dp(act, 10), dp(act, 14), dp(act, 10));
        bar.setBackgroundColor(0xCC101725);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.BOTTOM;
        root.addView(bar, barLp);

        final TextView prev = barText(act, "‹");
        final TextView count = barText(act, "");
        final TextView save = barText(act, "保存到相册");
        final TextView next = barText(act, "›");
        bar.addView(prev);
        bar.addView(count, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(save);
        bar.addView(next);

        final int[] cur = {idx};

        pager.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                FrameLayout page = new FrameLayout(act);
                page.setLayoutParams(new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                ImageView iv = new ImageView(act);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                page.addView(iv, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
                ProgressBar sp = new ProgressBar(act);
                FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(
                        dp(act, 30), dp(act, 30));
                spLp.gravity = Gravity.CENTER;
                page.addView(sp, spLp);
                return new RecyclerView.ViewHolder(page) {
                };
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
                FrameLayout page = (FrameLayout) h.itemView;
                // 每一页都必须占满整个视口，PagerSnapHelper 才会一页一停
                page.setLayoutParams(new RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                ImageView iv = (ImageView) page.getChildAt(0);
                ProgressBar sp = (ProgressBar) page.getChildAt(1);
                final String url = list.get(position);
                iv.setTag(url);
                iv.setImageDrawable(null);
                sp.setVisibility(View.VISIBLE);
                loadInto(act, url, iv, sp);
                new Zoomer(pager, iv, d::dismiss);
            }

            @Override
            public int getItemCount() {
                return list.size();
            }
        });
        pager.scrollToPosition(idx);
        // 首次布局完成后再精确落到起始页，避免 PagerSnap 把位置吸回第一张


        final Runnable sync = () -> {
            int p = lm.findFirstCompletelyVisibleItemPosition();
            if (p < 0) p = lm.findFirstVisibleItemPosition();
            if (p < 0) p = cur[0];
            cur[0] = p;
            count.setText((p + 1) + " / " + list.size());
            prev.setAlpha(p > 0 ? 1f : 0.28f);
            next.setAlpha(p < list.size() - 1 ? 1f : 0.28f);
        };
        pager.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView rv, int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) sync.run();
            }
        });
        pager.post(() -> {
            lm.scrollToPositionWithOffset(idx, 0);
            sync.run();
        });

        prev.setOnClickListener(v -> {
            if (cur[0] > 0) pager.smoothScrollToPosition(cur[0] - 1);
        });
        next.setOnClickListener(v -> {
            if (cur[0] < list.size() - 1) pager.smoothScrollToPosition(cur[0] + 1);
        });
        save.setOnClickListener(v -> saveToAlbum(act, list.get(Math.max(0, Math.min(cur[0], list.size() - 1)))));

        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
        d.show();
    }

    /**
     * 单张图的缩放与拖动。
     *
     * 没放大的时候完全不拦手势，横向拖动交给外层翻页；一旦放大，立刻把后续事件
     * 从 RecyclerView 手里抢过来，改成平移，并且把平移钳在图片边界内。
     */
    private static final class Zoomer implements View.OnTouchListener {
        private static final float MAX_SCALE = 4f;
        private static final float DBL_SCALE = 2.5f;

        private final RecyclerView pager;
        private final ImageView iv;
        private final Runnable onTap;
        private final GestureDetector gd;
        private final ScaleGestureDetector sd;

        private float scale = 1f;
        private float tx, ty;
        private float lastX, lastY;
        private float baseSpan;

        Zoomer(RecyclerView pager, ImageView iv, Runnable onTap) {
            this.pager = pager;
            this.iv = iv;
            this.onTap = onTap;
            iv.animate().cancel();
            iv.setScaleX(1f);
            iv.setScaleY(1f);
            iv.setTranslationX(0f);
            iv.setTranslationY(0f);
            this.gd = new GestureDetector(iv.getContext(), new GestureDetector.SimpleOnGestureListener() {
                @Override
                public boolean onDown(MotionEvent e) {
                    return true;
                }

                @Override
                public boolean onSingleTapConfirmed(MotionEvent e) {
                    onTap.run();
                    return true;
                }

                @Override
                public boolean onDoubleTap(MotionEvent e) {
                    if (scale > 1.01f) {
                        reset();
                    } else {
                        zoomTo(DBL_SCALE, e.getX(), e.getY());
                    }
                    return true;
                }
            });
            this.sd = new ScaleGestureDetector(iv.getContext(),
                    new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        @Override
                        public boolean onScaleBegin(ScaleGestureDetector d) {
                            baseSpan = d.getCurrentSpan();
                            return true;
                        }

                        @Override
                        public boolean onScale(ScaleGestureDetector d) {
                            float raw = baseSpan <= 0 ? 1f : d.getCurrentSpan() / baseSpan;
                            baseSpan = d.getCurrentSpan();
                            float target = clamp(scale * raw, 1f, MAX_SCALE);
                            // 捏合以手指中心为锚点：视口中心 -> 焦点 的偏移乘上倍率差
                            float cx = d.getFocusX() - iv.getWidth() / 2f;
                            float cy = d.getFocusY() - iv.getHeight() / 2f;
                            float k = target / scale;
                            tx = (tx - cx) * k + cx;
                            ty = (ty - cy) * k + cy;
                            scale = target;
                            apply();
                            return true;
                        }

                        @Override
                        public void onScaleEnd(ScaleGestureDetector d) {
                            if (scale <= 1.02f) reset();
                            else apply();
                        }
                    });
            iv.setOnTouchListener(this);
        }

        @Override
        public boolean onTouch(View v, MotionEvent e) {
            sd.onTouchEvent(e);
            gd.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    lastX = e.getX();
                    lastY = e.getY();
                    // 已经放大了，这一下就不许外层翻页
                    if (scale > 1.01f) pager.requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_POINTER_DOWN:
                    pager.requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (scale > 1.01f && e.getPointerCount() == 1) {
                        pager.requestDisallowInterceptTouchEvent(true);
                        tx += e.getX() - lastX;
                        ty += e.getY() - lastY;
                        lastX = e.getX();
                        lastY = e.getY();
                        apply();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    pager.requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return true;
            }
        }

        /** 双击放大：点哪儿就放大哪儿，图片不往角上跑。 */
        private void zoomTo(float target, float px, float py) {
            float cx = px - iv.getWidth() / 2f;
            float cy = py - iv.getHeight() / 2f;
            tx = cx * (1 - target);
            ty = cy * (1 - target);
            scale = target;
            iv.animate().scaleX(target).scaleY(target).setDuration(180).start();
            iv.animate().translationX(tx).translationY(ty).setDuration(180).start();
            clampT();
        }

        private void reset() {
            scale = 1f;
            tx = 0f;
            ty = 0f;
            iv.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f)
                    .setDuration(160).start();
        }

        private void apply() {
            clampT();
            iv.setScaleX(scale);
            iv.setScaleY(scale);
            iv.setTranslationX(tx);
            iv.setTranslationY(ty);
        }

        /** 平移钳在边界内，避免拖到黑底上只剩半张图。 */
        private void clampT() {
            float vw = iv.getWidth();
            float vh = iv.getHeight();
            float[] fit = fit();
            float maxX = Math.max(0f, (fit[0] * scale - vw) / 2f);
            float maxY = Math.max(0f, (fit[1] * scale - vh) / 2f);
            tx = Math.max(-maxX, Math.min(maxX, tx));
            ty = Math.max(-maxY, Math.min(maxY, ty));
        }

        /** FIT_CENTER 之后图片真正占的宽高。 */
        private float[] fit() {
            Drawable dr = iv.getDrawable();
            float vw = iv.getWidth();
            float vh = iv.getHeight();
            if (dr == null || dr.getIntrinsicWidth() <= 0 || dr.getIntrinsicHeight() <= 0) {
                return new float[]{vw, vh};
            }
            float dw = dr.getIntrinsicWidth();
            float dh = dr.getIntrinsicHeight();
            float k = Math.min(vw / dw, vh / dh);
            return new float[]{dw * k, dh * k};
        }

        private static float clamp(float v, float lo, float hi) {
            return Math.max(lo, Math.min(hi, v));
        }
    }

    private static TextView barText(Activity act, String s) {
        TextView t = new TextView(act);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(13f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 8));
        return t;
    }

    /** 原图下载：按屏幕宽度做一次降采样，既清楚又不至于把内存吃满。 */
    private static void loadInto(final Activity act, final String url,
                                final ImageView iv, final View spin) {
        Work.io(() -> {
            try {
                byte[] raw = bytes(act, url);
                if (raw == null || raw.length == 0) throw new Exception("空文件");
                final Bitmap bmp = decode(raw, 2200);
                MAIN.post(() -> {
                    // 列表复用后这一格可能已经换图，tag 对不上就别往里塞
                    if (!url.equals(iv.getTag())) return;
                    if (bmp != null) {
                        iv.setImageBitmap(bmp);
                        spin.setVisibility(View.GONE);
                    } else {
                        spin.setVisibility(View.GONE);
                        Toast.makeText(act, "这张图读不出来", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception e) {
                MAIN.post(() -> {
                    if (!url.equals(iv.getTag())) return;
                    spin.setVisibility(View.GONE);
                    Toast.makeText(act, "加载失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }, "photo-load");
    }

    /** 存到系统相册 Pictures/升卿，文件名带时间，重复保存不会互相覆盖。 */
    public static void saveToAlbum(Activity act, String url) {
        if (url == null || url.isEmpty()) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && act.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            pendingUrl = url;
            act.requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_SAVE);
            return;
        }
        Toast.makeText(act, "开始保存…", Toast.LENGTH_SHORT).show();
        Work.io(() -> {
            try {
                byte[] raw = bytes(act, url);
                if (raw == null || raw.length == 0) throw new Exception("空文件");
                String name = "升卿_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA)
                        .format(new Date()) + (guessMime(url).equals("image/png") ? ".png" : ".jpg");
                String where = write(act, raw, name);
                MAIN.post(() -> Toast.makeText(act, "已保存到相册 · " + where, Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                MAIN.post(() -> Toast.makeText(act, "保存失败：" + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "photo-save");
    }

    /** Activity 的授权回调转进来；返回 true 表示已经接手。 */
    public static boolean onPermissionResult(Activity act, int requestCode, int[] grantResults) {
        if (requestCode != REQ_SAVE) return false;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (pendingUrl != null) saveToAlbum(act, pendingUrl);
        } else {
            Toast.makeText(act, "没有存储权限，存不进相册", Toast.LENGTH_LONG).show();
        }
        pendingUrl = null;
        return true;
    }

    private static String write(Context ctx, byte[] raw, String name) throws Exception {
        String mime = name.endsWith(".png") ? "image/png" : "image/jpeg";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Images.Media.MIME_TYPE, mime);
            v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/升卿");
            v.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = ctx.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("相册拒绝写入");
            OutputStream os = ctx.getContentResolver().openOutputStream(uri);
            if (os == null) throw new Exception("打不开目标文件");
            os.write(raw);
            os.close();
            v.clear();
            v.put(MediaStore.Images.Media.IS_PENDING, 0);
            ctx.getContentResolver().update(uri, v, null, null);
            return "相册/升卿";
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_PICTURES), "升卿");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("建不了目录");
        File f = new File(dir, name);
        FileOutputStream fos = new FileOutputStream(f);
        fos.write(raw);
        fos.close();
        MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()}, new String[]{mime}, null);
        return "相册/升卿";
    }

    /**
     * 把内存里的位图直接写进相册（分享卡用）：不经过网络，也不重编码两次。
     * 低版本系统没有存储权限时会失败，返回 false 让调用方提示。
     */
    public static boolean saveBitmap(Activity act, Bitmap bmp, String name) {
        if (act == null || bmp == null) return false;
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, bos);
            write(act, bos.toByteArray(), name.endsWith(".png") ? name : name + ".png");
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** 后端偶尔回相对路径，这里补成站点绝对地址再下载。 */
    private static String abs(Context ctx, String url) {
        if (url.startsWith("http://") || url.startsWith("https://")) return url;
        String site = Prefs.get(ctx).site();
        if (site == null || site.isEmpty()) return url;
        if (site.endsWith("/") && url.startsWith("/")) return site + url.substring(1);
        if (!site.endsWith("/") && !url.startsWith("/")) return site + "/" + url;
        return site + url;
    }

    private static byte[] bytes(Context ctx, String url) throws Exception {
        Request req = new Request.Builder().url(abs(ctx, url))
                .header("User-Agent", "Yunshangyi-BlogAdmin").build();
        try (Response r = Net.client(ctx).newCall(req).execute()) {
            if (!r.isSuccessful() || r.body() == null) {
                throw new Exception("HTTP " + r.code());
            }
            return r.body().bytes();
        }
    }

    private static Bitmap decode(byte[] raw, int maxSide) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
        int side = Math.max(o.outWidth, o.outHeight);
        int sample = 1;
        while (side / sample > maxSide) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(raw, 0, raw.length, o2);
    }

    private static String guessMime(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        return u.contains(".png") ? "image/png" : "image/jpeg";
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
