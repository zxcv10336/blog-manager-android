package io.github.zxcv10336.blogadmin;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.appbar.MaterialToolbar;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.MomentActions;
import io.github.zxcv10336.blogadmin.ui.Pics;

/**
 * 写说说：正文 + 配图 + 可见范围，提交后进审稿台。
 * 正文、配图、字数都在一屏里够用；写一半退出去，文字落本机草稿，回来接着写。
 */
public class MomentEditActivity extends BaseActivity {

    private static final int MAX_TEXT = 800;
    private static final int MAX_IMAGES = 4;
    private static final int CHUNK = 420 * 1000; // base64 字符数
    private static final String DRAFT = "moment_draft";

    /** 站点分类，点一下插进正文当话题；自己攒的话题排在这些前面。 */
    private static final String[] TOPICS = {
            "软件", "古琴", "法资", "考公", "壁纸", "热点",
            "技术", "摄影", "书法", "国画", "篆刻", "陶艺"};

    /** 正文里自己写的 #话题，提交前扫一遍收进候选。 */
    private static final java.util.regex.Pattern TAG =
            java.util.regex.Pattern.compile("#([\\p{L}\\p{N}_]{1,12})");

    private EditText input;
    private TextView count;
    private TextView send;
    private TextView tip;
    private TextView addBtn;
    private TextView imgNote;
    private GridLayout images;
    private LinearLayout visBox;
    private FrameLayout linkBox;
    private String shownLink;

    private final List<Uri> picked = new ArrayList<>();
    private final List<String> keptImages = new ArrayList<>();
    private String editingId = "";
    private boolean busy = false;
    private boolean draftLoaded = false;
    /** 可见范围：public / friends / self，默认公开。 */
    private final String[] vis = {"public"};

    private ActivityResultLauncher<PickVisualMediaRequest> picker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_moment_edit);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        editingId = getIntent().getStringExtra("edit_id") == null ? "" : getIntent().getStringExtra("edit_id");
        input = findViewById(R.id.me_text);
        count = findViewById(R.id.me_count);
        send = findViewById(R.id.me_send);
        tip = findViewById(R.id.me_tip);
        addBtn = findViewById(R.id.me_add);
        imgNote = findViewById(R.id.me_img_note);
        images = findViewById(R.id.me_images);
        visBox = findViewById(R.id.me_vis);

        picker = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
            if (uri == null) return;
            if (picked.size() + keptImages.size() >= MAX_IMAGES) {
                Toast.makeText(this, "最多 " + MAX_IMAGES + " 张图", Toast.LENGTH_SHORT).show();
                return;
            }
            picked.add(uri);
            renderImages();
        });

        paintVis();

        addBtn.setOnClickListener(v -> {
            if (picked.size() + keptImages.size() >= MAX_IMAGES) {
                Toast.makeText(this, "已经有 4 张了，点图可以删一张", Toast.LENGTH_SHORT).show();
                return;
            }
            picker.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
        });

        findViewById(R.id.me_tag).setOnClickListener(v -> pickTopic());
        findViewById(R.id.me_link).setOnClickListener(v -> addLink());
        findViewById(R.id.me_ref).setOnClickListener(v -> quoteArticle());
        linkBox = findViewById(R.id.me_link_box);

        if (!editingId.isEmpty()) {
            String old = getIntent().getStringExtra("edit_text");
            input.setText(old == null ? "" : old);
            input.setSelection(input.getText() == null ? 0 : input.getText().length());
            ArrayList<String> imgs = getIntent().getStringArrayListExtra("edit_images");
            if (imgs != null) keptImages.addAll(imgs);
            toolbar.setTitle("编辑说说");
            toolbar.setSubtitle("改完重新提交，会再进一次审稿台");
            send.setText("重新提交");
            tip.setText("重新提交会覆盖原内容");
            renderImages();
        } else {
            restoreDraft();
            tip.setText(draftLoaded ? "已接上次的草稿 · 发出去自动清掉" : "草稿自动存在本机，不怕写到一半退出");
        }

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void afterTextChanged(Editable s) {
                paintCount(s.length());
                refreshLinkSoon();
            }
        });
        paintCount(input.getText() == null ? 0 : input.getText().length());

        send.setOnClickListener(v -> submit());
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveDraft();
    }

    // ---------------- 链接与引用文章 ----------------

    private void addLink() {
        AppDialog.prompt(this, "插入链接", "粘贴地址就行，会补全 https:// 并生成预览",
                "https:// 或 www.xxx.com", "", (dlg, text) -> {
                    String url = normalizeUrl(text);
                    if (url == null) {
                        Toast.makeText(this, "这不像一个网址", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    dlg.dismiss();
                    insert(" " + url + " ");
                    refreshLinkNow();
                });
    }

    private String normalizeUrl(String raw) {
        String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) return null;
        if (t.startsWith("www.")) t = "https://" + t;
        if (!t.matches("(?i)^https?://.+")) {
            if (t.contains(".") && !t.contains(" ")) t = "https://" + t;
            else return null;
        }
        return t;
    }

    /** 引用站内文章：从站点 feed 里挑，选中插入《标题》+ 链接。 */
    private void quoteArticle() {
        tip.setText("正在读文章列表…");
        SiteFeed.load(this, new SiteFeed.Cb() {
            @Override public void ok(List<Post> posts, boolean fromCache) {
                if (posts == null || posts.isEmpty()) {
                    tip.setText("站点没有可引用的文章");
                    return;
                }
                tip.setText(fromCache ? "用的是上次缓存的文章列表" : "选一篇引用");
                List<Post> sorted = new ArrayList<>(posts);
                sorted.sort((a, b) -> {
                    String da = a.date == null ? "" : a.date;
                    String db = b.date == null ? "" : b.date;
                    return db.compareTo(da);
                });
                int n = Math.min(sorted.size(), 24);
                String[] labels = new String[n];
                for (int i = 0; i < n; i++) {
                    Post p = sorted.get(i);
                    String d = p.date == null || p.date.length() < 10 ? "" : p.date.substring(0, 10);
                    labels[i] = (p.title == null || p.title.isEmpty() ? p.slug() : p.title)
                            + (d.isEmpty() ? "" : "  ·  " + d);
                }
                final List<Post> shown = sorted.subList(0, n);
                AppDialog.sheet(MomentEditActivity.this, "引用哪一篇", "插进正文后会自动生成预览卡", labels, -1, index -> {
                    Post p = shown.get(index);
                    String url = p.url != null && !p.url.isEmpty()
                            ? p.url
                            : Prefs.get(MomentEditActivity.this).site() + "/blog/" + p.slug() + "/";
                    String title = p.title == null || p.title.isEmpty() ? p.slug() : p.title;
                    insert("\n《" + title + "》 " + url + "\n");
                    refreshLinkNow();
                    tip.setText("已插入引用，正文里能拖动光标继续写");
                });
            }

            @Override public void fail(String message) {
                tip.setText("读不到文章列表（" + message + "），可以直接贴文章链接");
                addLink();
            }
        });
    }

    private void refreshLinkSoon() {
        if (linkBox == null) return;
        linkBox.removeCallbacks(linkTask);
        linkBox.postDelayed(linkTask, 420);
    }

    private final Runnable linkTask = () -> refreshLinkNow();

    private void refreshLinkNow() {
        if (linkBox == null) return;
        String u = LinkCard.pickUrl(input.getText() == null ? "" : input.getText().toString());
        if (u == null) {
            linkBox.setVisibility(View.GONE);
            linkBox.removeAllViews();
            shownLink = null;
            return;
        }
        if (u.equals(shownLink) && linkBox.getChildCount() > 0) return;
        shownLink = u;
        LinkCard.attach(linkBox, input.getText().toString());
    }

    private void paintCount(int n) {
        count.setText(n + " / " + MAX_TEXT);
        int color = n > MAX_TEXT ? 0xFFD14343
                : n > MAX_TEXT - 40 ? 0xFFE08A2E
                : Skin.inkFaint(this);
        count.setTextColor(color);
    }

    private void paintVis() {
        visBox.removeAllViews();
        TextView label = new TextView(this);
        label.setText("默认公开，改过之后下次还按这个来");
        label.setTextSize(10.5f);
        label.setTextColor(Skin.inkFaint(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Math.round(9 * getResources().getDisplayMetrics().density);
        label.setLayoutParams(lp);
        visBox.addView(label);
        visBox.addView(MomentActions.visPicker(this, "public", vis));
    }

    /** 精简话题面板：三列小胶囊，点一下插到光标处；正文里写的 #话题 也会收进来。 */
    private void pickTopic() {
        final com.google.android.material.bottomsheet.BottomSheetDialog dialog =
                new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        View root = View.inflate(this, R.layout.sheet_topic, null);
        final GridLayout grid = root.findViewById(R.id.tp_grid);
        final android.widget.ScrollView scroll = root.findViewById(R.id.tp_scroll);
        fillTopics(dialog, grid, scroll);
        root.findViewById(R.id.tp_new).setOnClickListener(v -> {
            dialog.dismiss();
            newTopic();
        });
        dialog.setContentView(root);
        dialog.show();
        // 让系统那层白底透掉，只留我们自己的玻璃卡
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setDimAmount(0.30f);
        }
        View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) sheet.setBackgroundColor(android.graphics.Color.TRANSPARENT);
    }

    private void fillTopics(android.app.Dialog dialog, GridLayout grid, android.widget.ScrollView scroll) {
        grid.removeAllViews();
        Prefs p = Prefs.get(this);
        final List<String> all = new ArrayList<>(p.customTopics());
        for (String t : TOPICS) if (!all.contains(t)) all.add(t);

        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < all.size(); i++) {
            final String t = all.get(i);
            TextView chip = new TextView(this);
            chip.setText("#" + t);
            chip.setTextSize(11f);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setTextColor(Skin.ink(this));
            chip.setBackgroundResource(R.drawable.bg_glass_pill);

            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = Math.round(32 * d);
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(0, 0, Math.round(7 * d), Math.round(7 * d));
            chip.setLayoutParams(lp);

            chip.setOnClickListener(v -> {
                dialog.dismiss();
                insert(" #" + t + " ");
                Prefs.get(this).touchTopic(t);
            });
            if (!isBuiltin(t)) {
                chip.setOnLongClickListener(v -> {
                    AppDialog.confirm(this, "删掉话题", "只从这台手机的候选里去掉，正文里的字不动。",
                            "删掉", true, () -> {
                                Prefs.get(this).forgetTopic(t);
                                fillTopics(dialog, grid, scroll);
                            });
                    return true;
                });
            }
            grid.addView(chip);
        }
        int rows = (all.size() + 2) / 3;
        scroll.getLayoutParams().height = Math.min(Math.round(rows * 39 * d), Math.round(248 * d));
        scroll.requestLayout();
    }

    private static boolean isBuiltin(String t) {
        for (String b : TOPICS) if (b.equals(t)) return true;
        return false;
    }

    private void newTopic() {
        AppDialog.prompt(this, "新建话题", "自己起一个，以后会排在话题面板最前面",
                "随笔 / 值班 / 读法条", "", (dlg, text) -> {
                    String t = text.trim().replace("#", "").replace(" ", "").replace("\n", "");
                    if (t.isEmpty()) return;
                    if (t.length() > 12) t = t.substring(0, 12);
                    Prefs.get(this).touchTopic(t);
                    dlg.dismiss();
                    insert(" #" + t + " ");
                    Toast.makeText(this, "已插入 #" + t, Toast.LENGTH_SHORT).show();
                });
    }

    /** 把正文里出现的 #话题 收进候选，下次点话题就能直接挑。 */
    private void harvestTopics() {
        String text = input.getText() == null ? "" : input.getText().toString();
        java.util.regex.Matcher m = TAG.matcher(text);
        Prefs p = Prefs.get(this);
        while (m.find()) {
            String t = m.group(1);
            if (t != null && !t.trim().isEmpty()) p.touchTopic(t);
        }
    }

    private void insert(String s) {
        Editable e = input.getText();
        if (e == null) {
            input.setText(s);
            input.setSelection(input.getText() == null ? 0 : input.getText().length());
            return;
        }
        int st = input.getSelectionStart();
        int en = input.getSelectionEnd();
        if (st < 0 || en < 0) {
            e.append(s);
            return;
        }
        e.replace(Math.min(st, en), Math.max(st, en), s);
    }

    private void saveDraft() {
        if (!editingId.isEmpty() || busy) return;
        harvestTopics();
        String t = input.getText() == null ? "" : input.getText().toString();
        if (t.trim().isEmpty()) {
            Prefs.get(this).removeDraft(DRAFT);
            return;
        }
        try {
            Prefs.get(this).saveDraft(DRAFT, new JSONObject().put("text", t).put("vis", vis[0]).toString());
        } catch (Exception ignored) {
        }
    }

    private void restoreDraft() {
        String raw = Prefs.get(this).loadDraft(DRAFT);
        if (raw == null || raw.trim().isEmpty()) return;
        try {
            JSONObject o = new JSONObject(raw);
            String t = o.optString("text", "");
            if (t.trim().isEmpty()) return;
            input.setText(t);
            input.setSelection(t.length());
            vis[0] = o.optString("vis", "public");
            paintVis();
            draftLoaded = true;
        } catch (Exception ignored) {
        }
    }

    private void renderImages() {
        images.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        int size = (int) (68 * d);
        int gap = (int) (8 * d);

        for (int i = 0; i < keptImages.size() + picked.size(); i++) {
            final boolean kept = i < keptImages.size();
            final int idx = kept ? i : i - keptImages.size();

            FrameLayout cell = new FrameLayout(this);
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = size;
            lp.height = size;
            lp.rightMargin = gap;
            lp.bottomMargin = gap;
            cell.setLayoutParams(lp);

            ImageView iv = new ImageView(this);
            iv.setLayoutParams(new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackgroundResource(R.drawable.bg_dm_img);
            if (kept) {
                Pics.load(iv, keptImages.get(idx), 10);
            } else {
                iv.setImageURI(picked.get(idx));
            }
            cell.addView(iv);

            TextView x = new TextView(this);
            FrameLayout.LayoutParams xp = new FrameLayout.LayoutParams((int) (20 * d), (int) (20 * d));
            xp.gravity = Gravity.END | Gravity.TOP;
            x.setLayoutParams(xp);
            x.setBackgroundResource(R.drawable.bg_round_icon);
            x.setGravity(Gravity.CENTER);
            x.setText("×");
            x.setTextSize(11f);
            x.setTextColor(0xFFFFFFFF);
            x.setOnClickListener(v -> removeImage(kept, idx));
            cell.addView(x);

            cell.setOnClickListener(v -> removeImage(kept, idx));
            images.addView(cell);
        }
        int n = picked.size() + keptImages.size();
        addBtn.setText(n == 0 ? "加图片" : "加图片 · " + n + "/" + MAX_IMAGES);
        addBtn.setAlpha(n >= MAX_IMAGES ? 0.45f : 1f);
        imgNote.setText(n == 0 ? "最多 4 张" : (n >= MAX_IMAGES ? "已满 · 点图可删" : "点图可删"));
    }

    private void removeImage(boolean kept, int idx) {
        if (idx < 0) return;
        if (kept) {
            if (idx < keptImages.size()) keptImages.remove(idx);
        } else if (idx < picked.size()) {
            picked.remove(idx);
        }
        renderImages();
    }

    private void submit() {
        if (busy) return;
        harvestTopics();
        String text = input.getText() == null ? "" : input.getText().toString().trim();
        if (text.length() < 2) {
            Toast.makeText(this, "写两句再发吧", Toast.LENGTH_SHORT).show();
            return;
        }
        if (text.length() > MAX_TEXT) {
            Toast.makeText(this, "最多 " + MAX_TEXT + " 字，现在 " + text.length() + " 字", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Account.loggedIn()) {
            Toast.makeText(this, "登录后才能发说说", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        final String idle = editingId.isEmpty() ? "提交审核" : "重新提交";
        send.setText("上传中…");
        tip.setText("正在上传，别退出去");

        final List<Uri> uris = new ArrayList<>(picked);
        new Thread(() -> {
            try {
                List<String> ids = new ArrayList<>();
                for (int i = 0; i < uris.size(); i++) {
                    final int n = i + 1;
                    U.ui(() -> tip.setText("上传图片 " + n + "/" + uris.size() + "…"));
                    ids.add(upload(uris.get(i)));
                }
                U.ui(() -> tip.setText("提交中…"));
                if (!editingId.isEmpty()) {
                    final List<String> keep = new ArrayList<>(keptImages);
                    Comments.momentUpdate(editingId, text, keep, ids, new Comments.DoneCb() {
                        @Override public void ok() {
                            U.ui(() -> {
                                busy = false;
                                send.setText(idle);
                                Toast.makeText(MomentEditActivity.this, "已重新提交，等博主再审一次", Toast.LENGTH_LONG).show();
                                finish();
                            });
                        }

                        @Override public void fail(String message) {
                            U.ui(() -> {
                                busy = false;
                                send.setText(idle);
                                tip.setText("没提交成功，内容还在");
                                Toast.makeText(MomentEditActivity.this, "提交失败：" + message, Toast.LENGTH_LONG).show();
                            });
                        }
                    });
                    return;
                }
                Comments.momentAdd(text, ids, vis[0], new Comments.DoneCb() {
                    @Override public void ok() {
                        U.ui(() -> {
                            busy = false;
                            send.setText(idle);
                            Prefs.get(MomentEditActivity.this).removeDraft(DRAFT);
                            Toast.makeText(MomentEditActivity.this, "已提交，等博主审核通过就上线", Toast.LENGTH_LONG).show();
                            setResult(RESULT_OK);
                            finish();
                        });
                    }

                    @Override public void fail(String message) {
                        U.ui(() -> {
                            busy = false;
                            send.setText(idle);
                            tip.setText("没提交成功，内容还在");
                            Toast.makeText(MomentEditActivity.this, "提交失败：" + message, Toast.LENGTH_LONG).show();
                        });
                    }
                });
            } catch (Exception e) {
                U.ui(() -> {
                    busy = false;
                    send.setText(idle);
                    tip.setText("上传失败，内容还在");
                    Toast.makeText(MomentEditActivity.this, "上传失败：" + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }, "moment-post").start();
    }

    /** 压缩后切片上传，返回图 id。 */
    private String upload(Uri uri) throws Exception {
        byte[] data = compress(uri);
        if (data == null) throw new Exception("图片读不出来");
        String fileId = Comments.momentImageBegin(data.length, "image/jpeg");
        String b64 = Base64.encodeToString(data, Base64.NO_WRAP);
        int idx = 0;
        for (int at = 0; at < b64.length(); at += CHUNK) {
            String part = b64.substring(at, Math.min(b64.length(), at + CHUNK));
            Comments.momentImageChunk(fileId, idx++, part);
        }
        if (idx == 0) Comments.momentImageChunk(fileId, 0, "");
        return fileId;
    }

    private byte[] compress(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, bounds);
        if (in != null) in.close();
        int sample = 1;
        while (bounds.outWidth / sample > 2400 || bounds.outHeight / sample > 2400) sample *= 2;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        in = getContentResolver().openInputStream(uri);
        Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
        if (in != null) in.close();
        if (bmp == null) return null;

        int max = 1600;
        float scale = Math.min(1f, (float) max / Math.max(bmp.getWidth(), bmp.getHeight()));
        if (scale < 1f) {
            bmp = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * scale),
                    Math.round(bmp.getHeight() * scale), true);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 84, out);
        return out.toByteArray();
    }
}
