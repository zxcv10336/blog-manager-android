package io.github.zxcv10336.blogadmin.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;

import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.U;

/**
 * 分享卡预览：先让人看一眼再决定。
 * 三条出路——换一套配色、存相册、直接把图片分享出去；点空白处关掉。
 */
public final class SharePreview {

    private SharePreview() {
    }

    /** 缓存里只留最近 8 张卡片：分享频率高了别把 cache 撑满。 */
    public static void trimCache(java.io.File dir) {
        java.io.File[] all = dir == null ? null : dir.listFiles();
        if (all == null || all.length <= 8) return;
        java.util.Arrays.sort(all, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (int i = 0; i < all.length - 8; i++) {
            // 删不掉就算了，不能因为清理把分享流程卡住
            //noinspection ResultOfMethodCallIgnored
            all[i].delete();
        }
    }

    /**
     * @param bmp     已经画好的卡片
     * @param uri     缓存文件对应的 FileProvider 地址（分享时要交给别的应用）
     * @param theme   当前配色索引，用于标题里的名字与「换一套」
     * @param body    跟着图片一起发出去的文字（标题 + 链接）
     * @param onAgain 换一套的回调，由调用方负责重新出图
     */
    public static void show(final Activity act, final Bitmap bmp, final Uri uri, final int theme,
                            final String body, final Runnable onAgain) {
        if (act == null || act.isFinishing() || bmp == null) return;
        final Dialog dlg = new Dialog(act);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);

        float density = act.getResources().getDisplayMetrics().density;
        int pad = Math.round(18 * density);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(act.getColor(R.color.paper));
        shape.setCornerRadius(pad * 1.4f);
        box.setBackground(shape);

        TextView label = new TextView(act);
        String name = ShareCard.THEME_NAMES[Math.max(0, Math.min(theme, ShareCard.THEME_NAMES.length - 1))];
        label.setText("分享卡预览 · " + name.split(" · ")[0]);
        label.setTextSize(13f);
        label.setTextColor(act.getColor(R.color.ink));
        label.setPadding(0, 0, 0, pad / 2);
        box.addView(label);

        ImageView iv = new ImageView(act);
        iv.setAdjustViewBounds(true);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setImageBitmap(bmp);
        box.addView(iv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, pad, 0, 0);

        MaterialButton again = new MaterialButton(act);
        again.setText("换一套");
        again.setInsetTop(0);
        again.setInsetBottom(0);
        again.setTextSize(13f);
        again.setOnClickListener(v -> {
            dlg.dismiss();
            if (onAgain != null) onAgain.run();
        });

        MaterialButton save = new MaterialButton(act);
        save.setText("存相册");
        save.setInsetTop(0);
        save.setInsetBottom(0);
        save.setTextSize(13f);
        save.setOnClickListener(v -> {
            boolean ok = Photos.saveBitmap(act, bmp, "share-" + System.currentTimeMillis() + ".png");
            U.toast(act, ok ? "已存到相册/升卿" : "没存进去，检查下存储权限");
        });

        MaterialButton share = new MaterialButton(act);
        share.setText("分享");
        share.setInsetTop(0);
        share.setInsetBottom(0);
        share.setTextSize(13f);
        share.setOnClickListener(v -> {
            dlg.dismiss();
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("image/png")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_TEXT, body)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                act.startActivity(Intent.createChooser(send, "分享这张卡片"));
            } catch (Exception e) {
                U.toast(act, "没有可分享的应用");
            }
        });

        int gap = Math.round(8 * density);
        LinearLayout.LayoutParams third = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        third.rightMargin = gap;
        row.addView(again, third);
        LinearLayout.LayoutParams third2 = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        third2.rightMargin = gap;
        row.addView(save, third2);
        row.addView(share, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row);

        dlg.setContentView(box);
        dlg.setCanceledOnTouchOutside(true);
        dlg.show();
        // 窗口尺寸要在 show 之后设，之前设会被 show 重排覆盖
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int w = (int) (act.getResources().getDisplayMetrics().widthPixels * 0.88f);
            dlg.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }
}
