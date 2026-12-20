package io.github.zxcv10336.blogadmin;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.MomentActions;
import io.github.zxcv10336.blogadmin.U;

/** 发说说：一段话 + 最多四张图，提交后进审稿台。 */
public class MomentEditActivity extends BaseActivity {

    private static final int MAX_TEXT = 800;
    private static final int MAX_IMAGES = 4;
    private static final int CHUNK = 420 * 1000; // base64 字符数

    private EditText input;
    private TextView count;
    private TextView send;
    private LinearLayout images;
    private final List<Uri> picked = new ArrayList<>();
    private final List<String> keptImages = new ArrayList<>();
    private String editingId = "";
    private boolean busy = false;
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
        images = findViewById(R.id.me_images);

        picker = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
            if (uri == null) return;
            if (picked.size() + keptImages.size() >= MAX_IMAGES) {
                Toast.makeText(this, "最多 4 张图", Toast.LENGTH_SHORT).show();
                return;
            }
            picked.add(uri);
            renderImages();
        });

        LinearLayout visBox = findViewById(R.id.me_vis);
        if (visBox != null) {
            TextView label = new TextView(this);
            label.setText("谁可以看");
            label.setTextSize(11f);
            label.setTextColor(getColor(R.color.ink_faint));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            llp.bottomMargin = Math.round(8 * getResources().getDisplayMetrics().density);
            label.setLayoutParams(llp);
            visBox.addView(label);
            visBox.addView(MomentActions.visPicker(this, "public", vis));
            TextView tip = new TextView(this);
            tip.setText("仅好友 = 你们互相关注才看得见");
            tip.setTextSize(9.5f);
            tip.setTextColor(getColor(R.color.ink_faint));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Math.round(6 * getResources().getDisplayMetrics().density);
            tip.setLayoutParams(tlp);
            visBox.addView(tip);
        }

        findViewById(R.id.me_add).setOnClickListener(v -> picker.launch(
                new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));

        if (!editingId.isEmpty()) {
            String old = getIntent().getStringExtra("edit_text");
            input.setText(old == null ? "" : old);
            input.setSelection(input.getText() == null ? 0 : input.getText().length());
            ArrayList<String> imgs = getIntent().getStringArrayListExtra("edit_images");
            if (imgs != null) keptImages.addAll(imgs);
            toolbar.setTitle("编辑说说");
            send.setText("重新提交审核");
            renderImages();
        }

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                count.setText(s.length() + " / " + MAX_TEXT);
            }
        });

        send.setOnClickListener(v -> submit());
    }

    private void renderImages() {
        images.removeAllViews();
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < keptImages.size(); i++) {
            final int idx = i;
            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (150 * d));
            lp.bottomMargin = (int) (10 * d);
            iv.setLayoutParams(lp);
            iv.setBackgroundResource(R.drawable.bg_dm_img);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            io.github.zxcv10336.blogadmin.ui.Pics.load(iv, keptImages.get(idx), 10);
            iv.setOnClickListener(v -> {
                keptImages.remove(idx);
                renderImages();
            });
            images.addView(iv);
        }
        for (int i = 0; i < picked.size(); i++) {
            final int idx = i;
            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (150 * d));
            lp.bottomMargin = (int) (10 * d);
            iv.setLayoutParams(lp);
            iv.setBackgroundResource(R.drawable.bg_dm_img);
            iv.setImageURI(picked.get(idx));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setOnClickListener(v -> {
                picked.remove(idx);
                renderImages();
            });
            images.addView(iv);
        }
    }

    private void submit() {
        if (busy) return;
        String text = input.getText() == null ? "" : input.getText().toString().trim();
        if (text.length() < 2) {
            Toast.makeText(this, "写两句再发吧", Toast.LENGTH_SHORT).show();
            return;
        }
        if (text.length() > MAX_TEXT) {
            Toast.makeText(this, "最多 " + MAX_TEXT + " 字", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Account.loggedIn()) {
            Toast.makeText(this, "登录后才能发说说", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        send.setText("上传中…");

        final List<Uri> uris = new ArrayList<>(picked);
        new Thread(() -> {
            try {
                List<String> ids = new ArrayList<>();
                for (int i = 0; i < uris.size(); i++) {
                    final int n = i + 1;
                    U.ui(() -> send.setText("上传图片 " + n + "/" + uris.size() + "…"));
                    ids.add(upload(uris.get(i)));
                }
                U.ui(() -> send.setText("提交中…"));
                if (!editingId.isEmpty()) {
                    final List<String> keep = new ArrayList<>(keptImages);
                    Comments.momentUpdate(editingId, text, keep, ids, new Comments.DoneCb() {
                        @Override public void ok() {
                            U.ui(() -> {
                                busy = false;
                                send.setText("重新提交审核");
                                Toast.makeText(MomentEditActivity.this, "已重新提交，等博主再审一次", Toast.LENGTH_LONG).show();
                                finish();
                            });
                        }

                        @Override public void fail(String message) {
                            U.ui(() -> {
                                busy = false;
                                send.setText("重新提交审核");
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
                            send.setText("提交审核");
                            Toast.makeText(MomentEditActivity.this, "已提交，等博主审核通过就上线", Toast.LENGTH_LONG).show();
                            setResult(RESULT_OK);
                            finish();
                        });
                    }

                    @Override public void fail(String message) {
                        U.ui(() -> {
                            busy = false;
                            send.setText("提交审核");
                            Toast.makeText(MomentEditActivity.this, "提交失败：" + message, Toast.LENGTH_LONG).show();
                        });
                    }
                });
            } catch (Exception e) {
                U.ui(() -> {
                    busy = false;
                    send.setText("提交审核");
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
