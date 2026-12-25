package io.github.zxcv10336.blogadmin.ui;


import io.github.zxcv10336.blogadmin.Work;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.media.MediaPlayer;
import android.util.Base64;
import android.util.LruCache;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.RecyclerView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.Comments;
import io.github.zxcv10336.blogadmin.RefCodec;
import io.github.zxcv10336.blogadmin.R;

/**
 * 私信对话气泡：文字、图片、文件、位置。
 * 图片像微信那样直接在气泡里显示缩略图（点开看大图）；
 * 文件画成带图标的卡片（点开交给系统应用打开）；位置给一张地图缩略卡。
 */
public class DmMsgAdapter extends RecyclerView.Adapter<DmMsgAdapter.VH> {

    private static final int IMG_SIDE = 176;
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return Math.max(1, value.getByteCount() / 1024);
        }
    };

    private final List<Comments.DmMsg> data = new ArrayList<>();

    public void set(List<Comments.DmMsg> rows) {
        data.clear();
        if (rows != null) data.addAll(rows);
        notifyDataSetChanged();
    }

    /** 落盘用：当前列表的副本（含占位气泡，保存时会自动跳过）。 */
    public List<Comments.DmMsg> snapshot() {
        return new ArrayList<>(data);
    }

    public void add(Comments.DmMsg m) {
        data.add(m);
        notifyItemInserted(data.size() - 1);
    }

    /** 服务器回话了：把占位气泡换成真消息。 */
    public void replacePending(Comments.DmMsg pending, Comments.DmMsg real) {
        int i = data.indexOf(pending);
        if (i < 0) {
            data.add(real);
            notifyItemInserted(data.size() - 1);
            return;
        }
        data.set(i, real);
        notifyItemChanged(i);
    }

    /** 没送出去：气泡留着，标一句「没发出去」，点一下能重发。 */
    public void failPending(Comments.DmMsg pending) {
        int i = data.indexOf(pending);
        if (i >= 0) notifyItemChanged(i);
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_dm_msg, parent, false));
    }

    /** 群聊模式：别人的消息在气泡上方标出发送者 */
    private boolean showFrom = false;

    public void setShowFrom(boolean on) { this.showFrom = on; }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Comments.DmMsg m = data.get(position);
        final Context ctx = h.itemView.getContext();
        h.media.removeAllViews();
        h.media.setVisibility(View.GONE);
        h.bubble.setVisibility(View.VISIBLE);
        h.from.setVisibility(showFrom && !m.mine && m.fromName != null && !m.fromName.isEmpty()
                ? View.VISIBLE : View.GONE);
        h.from.setText(m.fromName == null ? "" : m.fromName);
        String stamp = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(m.createdAt));
        h.time.setText(m.pending ? (stamp + " · 发送中") : m.failed ? (stamp + " · 没发出去") : stamp);
        LinearLayout row = (LinearLayout) h.itemView;
        row.setGravity(m.mine ? Gravity.END : Gravity.START);
        h.bubble.setBackgroundResource(m.mine ? R.drawable.bg_dm_out : R.drawable.bg_dm_in);
        h.bubble.setTextColor(ctx.getColor(m.mine ? R.color.on_brand : R.color.ink));

        String kind = m.kind == null ? "text" : m.kind;
        if (m.sys || "sys".equals(kind)) {
            h.bubble.setVisibility(View.GONE);
            h.from.setVisibility(View.GONE);
            row.setGravity(Gravity.CENTER);
            h.media.setVisibility(View.VISIBLE);
            TextView t = new TextView(ctx);
            String txt = m.content == null ? "" : m.content.replace("[:sys:] ", "");
            t.setText(txt);
            t.setTextSize(11f);
            t.setTextColor(ctx.getColor(R.color.ink_faint));
            t.setBackgroundResource(R.drawable.bg_dm_call);
            int ph = dp(ctx, 7);
            t.setPadding(ph * 2, ph, ph * 2, ph);
            h.media.addView(t);
            h.time.setVisibility(View.VISIBLE);
            return;
        }
        if ("image".equals(kind)) {
            h.bubble.setVisibility(View.GONE);
            bindImage(ctx, h, m);
            return;
        }
        if ("file".equals(kind) && isVoice(m)) {
            h.bubble.setVisibility(View.GONE);
            bindVoice(ctx, h, m);
            return;
        }
        if ("file".equals(kind)) {
            h.bubble.setVisibility(View.GONE);
            bindFile(ctx, h, m);
            return;
        }
        if ("location".equals(kind)) {
            h.bubble.setVisibility(View.GONE);
            bindLocation(ctx, h, m);
            return;
        }
        if ("ref".equals(kind)) {
            h.bubble.setVisibility(View.GONE);
            h.media.setVisibility(View.VISIBLE);
            bindRef(ctx, h, m, m.refTitle, m.refText);
            return;
        }
        // 普通文字里夹着引用标记：把标记摘掉，剩下的字照常显示，再挂一张卡
        if ("text".equals(kind) && m.content.contains("[[ref:")) {
            Comments.DmMsg ref = new Comments.DmMsg();
            String plain = RefCodec.strip(m.content, ref);
            if (!ref.refTitle.isEmpty() || !ref.refId.isEmpty()) {
                // 卡片要用解出来的那份（原消息里 refId/封面/摘要都是空的）
                ref.id = m.id;
                ref.mine = m.mine;
                ref.pending = m.pending;
                h.bubble.setVisibility(View.GONE);
                h.media.setVisibility(View.VISIBLE);
                bindRef(ctx, h, ref, ref.refTitle.isEmpty() ? plain : ref.refTitle, plain);
                return;
            }
        }
        if ("call".equals(kind)) {
            // 通话记录：灰底小条居中，和微信一样不占气泡
            h.bubble.setVisibility(View.GONE);
            row.setGravity(Gravity.CENTER);
            h.media.setVisibility(View.VISIBLE);
            TextView t = new TextView(ctx);
            t.setText(m.content);
            t.setTextSize(11.5f);
            t.setTextColor(ctx.getColor(R.color.ink_soft));
            t.setBackgroundResource(R.drawable.bg_dm_call);
            int ph = dp(ctx, 8);
            t.setPadding(ph * 2, ph, ph * 2, ph);
            h.media.addView(t);
            return;
        }
        h.bubble.setText(m.content);
        h.bubble.setAlpha(m.pending ? 0.62f : 1f);
        h.bubble.setClickable(false);
        h.bubble.setOnClickListener(null);
    }

    // ---------------- 图片：直接显示缩略图 ----------------
    private void bindImage(final Context ctx, VH h, final Comments.DmMsg m) {
        h.media.setVisibility(View.VISIBLE);
        final ImageView iv = new ImageView(ctx);
        int side = dp(ctx, IMG_SIDE);
        iv.setLayoutParams(new LinearLayout.LayoutParams(side, side));
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackgroundResource(R.drawable.bg_dm_img);
        iv.setContentDescription("图片消息");
        h.media.addView(iv);
        iv.setOnClickListener(v -> {
            android.graphics.drawable.Drawable d = iv.getDrawable();
            if (d instanceof android.graphics.drawable.BitmapDrawable) {
                showBitmap(ctx, ((android.graphics.drawable.BitmapDrawable) d).getBitmap());
            } else {
                Toast.makeText(ctx, "图片还在读取，稍等一下再看", Toast.LENGTH_SHORT).show();
            }
        });

        final String key = m.fileId.isEmpty() ? "id:" + m.id : "f:" + m.fileId;
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        if (!m.local.isEmpty()) {
            Bitmap b = Av.decode(m.local);
            if (b != null) {
                CACHE.put(key, b);
                iv.setImageBitmap(b);
                return;
            }
        }
        Work.io(() -> {
            try {
                Bitmap bmp = decode(loadBytes(m), 900);
                if (bmp == null) return;
                CACHE.put(key, bmp);
                if (iv.getContext() instanceof Activity) {
                    ((Activity) iv.getContext()).runOnUiThread(() -> iv.setImageBitmap(bmp));
                }
            } catch (Exception ignored) {
            }
        }, "dm-thumb");
    }

    // ---------------- 语音：按秒数拉长的气泡 ----------------

    /** 语音复用了文件通道，用文件名 voice-<秒>s.m4a 区分，后端不用改。 */
    public static boolean isVoice(Comments.DmMsg m) {
        if (m == null || m.fileName == null) return false;
        return m.fileName.matches("voice-\\d+s\\.m4a");
    }

    public static int voiceSec(Comments.DmMsg m) {
        if (m == null || m.fileName == null) return 1;
        java.util.regex.Matcher mt = java.util.regex.Pattern.compile("voice-(\\d+)s").matcher(m.fileName);
        if (!mt.find()) return 1;
        try { return Math.max(1, Integer.parseInt(mt.group(1))); } catch (Exception e) { return 1; }
    }

    private static MediaPlayer PLAYER;
    private static View PLAYING;

    private void bindVoice(final Context ctx, VH h, final Comments.DmMsg m) {
        h.media.setVisibility(View.VISIBLE);
        final int sec = voiceSec(m);
        final LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int width = dp(ctx, Math.min(212, 86 + sec * 3));
        bar.setLayoutParams(new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.setBackgroundResource(m.mine ? R.drawable.bg_dm_out : R.drawable.bg_dm_in);
        int ph = dp(ctx, 13);
        bar.setPadding(ph, dp(ctx, 11), ph, dp(ctx, 11));
        bar.setContentDescription("语音消息 " + sec + " 秒");

        ImageView icon = new ImageView(ctx);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, 17), dp(ctx, 17)));
        icon.setImageResource(R.drawable.ic_wave);
        icon.setColorFilter(ctx.getColor(m.mine ? R.color.on_brand : R.color.brand));
        icon.setContentDescription(null);
        bar.addView(icon);

        final TextView label = new TextView(ctx);
        label.setText(sec + "″");
        label.setTextSize(13f);
        label.setTextColor(ctx.getColor(m.mine ? R.color.on_brand : R.color.ink));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(ctx, 8);
        label.setLayoutParams(tlp);
        bar.addView(label);

        h.media.addView(bar);
        bar.setOnClickListener(v -> toggleVoice(ctx, m, bar, label));
    }

    private File voiceFile(Context ctx, Comments.DmMsg m) {
        String key = m.fileId == null || m.fileId.isEmpty() ? ("id" + m.id) : m.fileId;
        return new File(ctx.getCacheDir(), "dm_voice_" + key + ".m4a");
    }

    private void toggleVoice(final Context ctx, final Comments.DmMsg m, final View bar, final TextView label) {
        if (PLAYING == bar) {
            stopVoice();
            label.setText(voiceSec(m) + "″");
            return;
        }
        stopVoice();
        File f = voiceFile(ctx, m);
        if (f.exists() && f.length() > 0) {
            playFile(ctx, f, bar, label, m);
            return;
        }
        label.setText("加载中…");
        Work.io(() -> {
            try {
                byte[] bytes = loadBytes(m);
                if (bytes == null || bytes.length == 0) throw new Exception("空文件");
                File out = voiceFile(ctx, m);
                try (FileOutputStream fo = new FileOutputStream(out)) {
                    fo.write(bytes);
                }
                if (ctx instanceof Activity) {
                    ((Activity) ctx).runOnUiThread(() -> playFile(ctx, out, bar, label, m));
                }
            } catch (Exception e) {
                if (ctx instanceof Activity) {
                    ((Activity) ctx).runOnUiThread(() -> {
                        label.setText(voiceSec(m) + "″");
                        Toast.makeText(ctx, "语音加载失败，稍后再试", Toast.LENGTH_SHORT).show();
                    });
                }
            }
        }, "dm-voice");
    }

    private void playFile(final Context ctx, File f, final View bar, final TextView label, final Comments.DmMsg m) {
        try {
            stopVoice();
            MediaPlayer mp = new MediaPlayer();
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            mp.start();
            PLAYER = mp;
            PLAYING = bar;
            label.setText("播放中");
            mp.setOnCompletionListener(p -> {
                if (PLAYING == bar) {
                    stopVoice();
                    label.setText(voiceSec(m) + "″");
                }
            });
        } catch (Exception e) {
            stopVoice();
            label.setText(voiceSec(m) + "″");
            Toast.makeText(ctx, "这段语音放不出来", Toast.LENGTH_SHORT).show();
        }
    }

    /** 页面关了就把声音停掉，别在后台继续念。 */
    public static void stopPlayback() {
        stopVoice();
    }

    private static void stopVoice() {
        if (PLAYER != null) {
            try { PLAYER.stop(); } catch (Exception ignored) {}
            try { PLAYER.release(); } catch (Exception ignored) {}
            PLAYER = null;
        }
        PLAYING = null;
    }

    // ---------------- 文件：一张带图标的卡片 ----------------
    private void bindFile(final Context ctx, VH h, final Comments.DmMsg m) {
        h.media.setVisibility(View.VISIBLE);
        View card = LayoutInflater.from(ctx).inflate(R.layout.view_dm_file, h.media, false);
        TextView name = card.findViewById(R.id.df_name);
        TextView meta = card.findViewById(R.id.df_meta);
        ImageView icon = card.findViewById(R.id.df_icon);
        String file = m.fileName == null || m.fileName.isEmpty() ? "文件" : m.fileName;
        name.setText(file);
        name.setTextColor(ctx.getColor(m.mine ? R.color.on_brand : R.color.ink));
        meta.setText((m.fileSize > 0 ? size(m.fileSize) + " · " : "") + "点击打开");
        meta.setTextColor(ctx.getColor(m.mine ? R.color.on_brand : R.color.ink_soft));
        icon.setColorFilter(ctx.getColor(m.mine ? R.color.on_brand : R.color.brand));
        card.setBackgroundResource(m.mine ? R.drawable.bg_dm_out : R.drawable.bg_dm_in);
        card.setOnClickListener(v -> openFile(ctx, m, file));
        h.media.addView(card);
    }

    // ---------------- 位置：地图缩略卡 ----------------
    private void bindLocation(final Context ctx, VH h, final Comments.DmMsg m) {
        h.media.setVisibility(View.VISIBLE);
        View card = LayoutInflater.from(ctx).inflate(R.layout.view_dm_loc, h.media, false);
        TextView place = card.findViewById(R.id.dl_place);
        TextView meta = card.findViewById(R.id.dl_meta);
        place.setText(m.place.isEmpty() ? "我的位置" : m.place);
        place.setTextColor(ctx.getColor(m.mine ? R.color.on_brand : R.color.ink));
        meta.setTextColor(ctx.getColor(m.mine ? R.color.on_brand : R.color.ink_soft));
        card.setBackgroundResource(m.mine ? R.drawable.bg_dm_out : R.drawable.bg_dm_in);
        card.setOnClickListener(v -> openMap(ctx, m));
        h.media.addView(card);
    }

    // ---------------- 引用：一张长方形小预览 ----------------
    private void bindRef(final Context ctx, VH h, final Comments.DmMsg m,
                         String cardTitle, String plainText) {
        h.media.setVisibility(View.VISIBLE);
        boolean moment = "moment".equals(m.refKind);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(m.mine ? Gravity.END : Gravity.START);
        // dm_media 是 FrameLayout，自己不排位置的话卡片会一直贴左
        box.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                m.mine ? Gravity.END : Gravity.START));

        // 引用时随手写的那句话，照常是气泡，贴在卡片上方
        if (plainText != null && !plainText.isEmpty()) {
            TextView t = new TextView(ctx);
            t.setText(plainText);
            t.setTextSize(14f);
            t.setLineSpacing(dp(ctx, 3), 1f);
            t.setPadding(dp(ctx, 13), dp(ctx, 9), dp(ctx, 13), dp(ctx, 9));
            t.setTextColor(ctx.getColor(m.mine ? R.color.on_brand : R.color.ink));
            t.setBackgroundResource(m.mine ? R.drawable.bg_dm_out : R.drawable.bg_dm_in);
            t.setMaxWidth(dp(ctx, 280));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(ctx, 5);
            box.addView(t, lp);
        }

        View card = LayoutInflater.from(ctx).inflate(R.layout.view_dm_ref, box, false);
        TextView badge = card.findViewById(R.id.rf_badge);
        TextView by = card.findViewById(R.id.rf_by);
        TextView title = card.findViewById(R.id.rf_title);
        TextView sum = card.findViewById(R.id.rf_sum);
        TextView foot = card.findViewById(R.id.rf_foot);
        ImageView cover = card.findViewById(R.id.rf_cover);

        // 引用卡是白纸卡，不跟着自己的蓝色气泡走，才好和普通消息分开
        int tone = ctx.getColor(moment ? R.color.brand_indigo : R.color.brand_jade);
        View bar = card.findViewById(R.id.rf_bar);
        if (bar != null) bar.setBackgroundColor(tone);
        badge.setText(moment ? "说说" : "文章");
        badge.setTextColor(tone);
        badge.setBackground(roundRect(tint(tone, 0.13f), dp(ctx, 5)));
        title.setTextColor(ctx.getColor(R.color.brand_deep));
        sum.setTextColor(ctx.getColor(R.color.ink_soft));
        by.setTextColor(ctx.getColor(R.color.ink_faint));
        foot.setTextColor(ctx.getColor(R.color.ink_faint));
        card.setBackgroundResource(R.drawable.bg_dm_ref);
        card.setElevation(dp(ctx, 1));

        title.setText(cardTitle == null || cardTitle.isEmpty()
                ? (moment ? "一条说说" : "一篇文章") : cardTitle);
        sum.setText(m.refSummary);
        sum.setVisibility(m.refSummary.isEmpty() ? View.GONE : View.VISIBLE);
        String who = m.refAuthor.trim();
        String when = m.refAt > 0 ? new SimpleDateFormat("M月d日", Locale.CHINA).format(new Date(m.refAt)) : "";
        by.setText(who + (when.isEmpty() ? "" : (who.isEmpty() ? "" : " · ") + when));
        foot.setText(moment ? "点开看这条说说 ›" : "点开看全文 ›");

        if (!m.refCover.isEmpty()) {
            cover.setVisibility(View.VISIBLE);
            Pics.load(cover, m.refCover, 10f);
        }

        card.setOnClickListener(v -> openRef(ctx, m));
        box.addView(card);
        h.media.addView(box);
    }

    /** 引用卡点开：文章进阅读页，说说进详情页。 */
    private void openRef(Context ctx, Comments.DmMsg m) {
        try {
            if ("moment".equals(m.refKind)) {
                Comments.Moment mo = new Comments.Moment();
                mo.id = m.refId;
                mo.mid = m.refId;
                mo.kind = "moment";
                mo.text = m.refSummary.isEmpty() ? m.refTitle : m.refSummary;
                mo.name = m.refAuthor;
                mo.createdAt = m.refAt;
                io.github.zxcv10336.blogadmin.MomentDetailActivity.open(ctx, mo);
                return;
            }
            String path = m.refId;
            if (path == null || path.isEmpty()) path = m.refUrl;
            if (path != null && path.startsWith("http")) {
                java.net.URL u = new java.net.URL(path);
                path = u.getPath() == null ? "/" : u.getPath();
            }
            if (path == null || path.isEmpty()) {
                Toast.makeText(ctx, "这条引用没有地址", Toast.LENGTH_SHORT).show();
                return;
            }
            Intent i = new Intent(ctx, io.github.zxcv10336.blogadmin.ReadActivity.class);
            i.putExtra("path", path);
            i.putExtra("title", m.refTitle);
            ctx.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(ctx, "打不开这条引用", Toast.LENGTH_SHORT).show();
        }
    }

    private String size(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format(Locale.CHINA, "%.0f KB", b / 1024.0);
        return String.format(Locale.CHINA, "%.1f MB", b / 1048576.0);
    }

    /** 取附件原始字节：刚发出的用本地 data URL，其余走接口（大文件按片拼）。 */
    private byte[] loadBytes(Comments.DmMsg m) throws Exception {
        if (!m.local.isEmpty()) return decodeDataUrl(m.local);
        if (m.fileId.isEmpty()) throw new Exception("附件已过期");
        Comments.FileMeta meta = Comments.dmFileMeta(m.fileId);
        if (meta.total > 0) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            for (int i = 0; i < meta.total; i++) {
                bo.write(Base64.decode(Comments.dmFileChunkGet(m.fileId, i), Base64.DEFAULT));
            }
            return bo.toByteArray();
        }
        if (!meta.data.isEmpty()) return decodeDataUrl(meta.data);
        return new byte[0];
    }

    private byte[] decodeDataUrl(String url) {
        int comma = url.indexOf(',');
        String body = comma >= 0 ? url.substring(comma + 1) : url;
        return Base64.decode(body, Base64.DEFAULT);
    }

    private Bitmap decode(byte[] bytes, int maxSide) {
        if (bytes == null || bytes.length == 0) return null;
        BitmapFactory.Options probe = new BitmapFactory.Options();
        probe.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, probe);
        int sample = 1;
        int big = Math.max(probe.outWidth, probe.outHeight);
        while (big / sample > maxSide * 2) sample *= 2;
        BitmapFactory.Options opt = new BitmapFactory.Options();
        opt.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opt);
    }

    private void showBitmap(Context ctx, Bitmap bmp) {
        Dialog d = new Dialog(ctx, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        ImageView iv = new ImageView(ctx);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setBackgroundColor(Color.BLACK);
        iv.setOnClickListener(v -> d.dismiss());
        d.setContentView(iv);
        d.show();
    }

    /** 文件写到缓存目录，再交给系统里能打开的应用（WPS、看图工具、播放器都行）。 */
    private void openFile(Context ctx, Comments.DmMsg m, String name) {
        Toast.makeText(ctx, "正在准备文件…", Toast.LENGTH_SHORT).show();
        Work.io(() -> {
            try {
                byte[] bytes = loadBytes(m);
                if (bytes.length == 0) throw new Exception("文件内容为空");
                File dir = new File(ctx.getCacheDir(), "dm");
                if (!dir.exists()) dir.mkdirs();
                File out = new File(dir, safeName(name));
                FileOutputStream fos = new FileOutputStream(out);
                fos.write(bytes);
                fos.close();
                ((Activity) ctx).runOnUiThread(() -> launchFile(ctx, out, name));
            } catch (Exception e) {
                ((Activity) ctx).runOnUiThread(() -> Toast.makeText(ctx,
                        "读取失败：" + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }, "dm-file");
    }

    private void launchFile(Context ctx, File file, String name) {
        try {
            Uri uri = FileProvider.getUriForFile(ctx, ctx.getPackageName() + ".fileprovider", file);
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, mimeOf(name));
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(ctx, "手机里没有能打开这种文件的应用，文件已存到 " + file.getAbsolutePath(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private String safeName(String name) {
        String nm = name == null || name.isEmpty() ? "私信文件" : name;
        return nm.replaceAll("[/\\\\:*?\"<>|]", "_");
    }

    private String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".log")) return "text/plain";
        if (n.endsWith(".mp4")) return "video/mp4";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".zip")) return "application/zip";
        if (n.endsWith(".doc") || n.endsWith(".docx")) return "application/msword";
        if (n.endsWith(".xls") || n.endsWith(".xlsx")) return "application/vnd.ms-excel";
        if (n.endsWith(".ppt") || n.endsWith(".pptx")) return "application/vnd.ms-powerpoint";
        return "application/octet-stream";
    }

    private void openMap(Context ctx, Comments.DmMsg m) {
        try {
            String url = String.format(Locale.US,
                    "https://uri.amap.com/marker?position=%f,%f&name=%s", m.lng, m.lat,
                    Uri.encode(m.place.isEmpty() ? "私信位置" : m.place));
            ctx.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(ctx, "没装地图应用", Toast.LENGTH_SHORT).show();
        }
    }

    private static GradientDrawable roundRect(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(color);
        g.setCornerRadius(radius);
        return g;
    }

    /** 同一个色相的浅底，用来给徽标垫一层。 */
    private static int tint(int color, float alpha) {
        return android.graphics.Color.argb((int) (alpha * 255),
                android.graphics.Color.red(color),
                android.graphics.Color.green(color),
                android.graphics.Color.blue(color));
    }

    private int dp(Context ctx, int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final FrameLayout media;
        final TextView bubble;
        final TextView time;
        final TextView from;

        VH(@NonNull View v) {
            super(v);
            media = v.findViewById(R.id.dm_media);
            bubble = v.findViewById(R.id.dm_bub);
            time = v.findViewById(R.id.dm_time);
            from = v.findViewById(R.id.dm_from);
        }
    }
}
