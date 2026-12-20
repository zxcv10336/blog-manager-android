package io.github.zxcv10336.blogadmin;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 个人信息：改昵称、改头像、写自我介绍，站点与 App 共用同一份资料。 */
public class ProfileActivity extends BaseActivity {

    private ImageView avatar;
    private EditText nameInput;
    private EditText bioInput;
    private TextView count;
    private TextView status;
    private TextView save;

    private SwitchCompat viewSwitch;
    private TextView viewDesc;

    /** 权限视角开关：只切换浏览身份，博主权限不动。 */
    private void bindReaderSwitch() {
        viewSwitch = findViewById(R.id.prf_view_switch);
        viewDesc = findViewById(R.id.prf_view_desc);
        viewSwitch.setChecked(Prefs.get(this).readerMode());
        paintViewMode();
        viewSwitch.setOnCheckedChangeListener((b, on) -> {
            Prefs.get(this).setReaderMode(on);
            paintViewMode();
            Toast.makeText(this, on ? "已切到读者视角" : "已切回博主视角", Toast.LENGTH_SHORT).show();
        });
    }

    private void paintViewMode() {
        boolean reader = Prefs.get(this).readerMode();
        // 普通账号没有管理功能，这一栏不出现
        boolean boss = Account.isAdmin();
        View box = findViewById(R.id.prf_view_box);
        if (box != null) box.setVisibility(boss ? View.VISIBLE : View.GONE);
        viewSwitch.setEnabled(boss);
        if (!boss) {
            viewDesc.setText("当前不是博主账号，默认就是读者视角");
            return;
        }
        viewDesc.setText(reader
                ? "读者视角：评论管理、置顶、删除都已隐藏"
                : "博主视角：可管评论、置顶、删除、发私信");
    }

    private String pendingAvatar = null;
    private ActivityResultLauncher<String> picker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        avatar = findViewById(R.id.prf_avatar);
        nameInput = findViewById(R.id.prf_name);
        bioInput = findViewById(R.id.prf_bio);
        count = findViewById(R.id.prf_count);
        status = findViewById(R.id.prf_status);
        save = findViewById(R.id.prf_save);

        bindReaderSwitch();

        Account.init(this);
        ((TextView) findViewById(R.id.prf_mail)).setText(
                Account.email() + (Account.roleLabel().isEmpty() ? "" : " · " + Account.roleLabel()));

        nameInput.setText(Account.name());
        bioInput.setText(Account.bio());
        count.setText(bioInput.getText().length() + " / 200");
        renderAvatar(Account.avatar());

        bioInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                count.setText(s.length() + " / 200");
            }
        });

        picker = registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
            if (uri != null) loadPicked(uri);
        });

        findViewById(R.id.prf_pick).setOnClickListener(v -> picker.launch("image/*"));
        save.setOnClickListener(v -> saveProfile());

        Account.refresh(this, new Account.Done() {
            @Override public void ok() {
                nameInput.setText(Account.name());
                bioInput.setText(Account.bio());
                renderAvatar(Account.avatar());
            }

            @Override public void fail(String message) {
                status.setText("资料读取失败：" + message);
            }
        });
    }

    /** 头像用圆形裁切，和站点、后台保持一致。 */
    private void renderAvatar(String base64) {
        if (base64 == null || base64.isEmpty()) {
            avatar.setImageResource(R.drawable.bg_avatar);
            return;
        }
        try {
            String pure = base64.contains(",") ? base64.substring(base64.indexOf(',') + 1) : base64;
            byte[] bytes = Base64.decode(pure, Base64.DEFAULT);
            Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            if (bmp != null) showCircle(bmp);
        } catch (Exception ignored) {
            avatar.setImageResource(R.drawable.bg_avatar);
        }
    }

    private void showCircle(Bitmap bmp) {
        RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(getResources(), bmp);
        d.setCircular(true);
        avatar.setImageDrawable(d);
    }

    /** 选图后：居中裁成正方形、缩到 160px、压成 JPEG，再转 data URL。 */
    private void loadPicked(Uri uri) {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            Bitmap src = BitmapFactory.decodeStream(in);
            if (src == null) {
                status.setText("这张图读不出来，换一张试试。");
                return;
            }
            int side = Math.min(src.getWidth(), src.getHeight());
            int left = (src.getWidth() - side) / 2;
            int top = (src.getHeight() - side) / 2;
            Bitmap square = Bitmap.createBitmap(src, left, top, side, side);
            Bitmap small = Bitmap.createScaledBitmap(square, 160, 160, true);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 82, out);
            pendingAvatar = "data:image/jpeg;base64,"
                    + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            showCircle(small);
            status.setText("头像已选好，点保存生效。");
        } catch (Exception e) {
            status.setText("读取图片失败：" + e.getMessage());
        }
    }

    private void saveProfile() {
        String name = nameInput.getText().toString().trim();
        String bio = bioInput.getText().toString().trim();
        if (name.length() < 2) {
            status.setText("昵称至少 2 个字。");
            return;
        }
        save.setEnabled(false);
        status.setText("保存中…");
        Account.updateProfile(this, name, bio, pendingAvatar, new Account.Done() {
            @Override public void ok() {
                save.setEnabled(true);
                pendingAvatar = null;
                status.setText("已保存。");
                Toast.makeText(ProfileActivity.this, "资料已更新", Toast.LENGTH_SHORT).show();
            }

            @Override public void fail(String message) {
                save.setEnabled(true);
                status.setText("保存失败：" + message);
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (avatar != null && pendingAvatar == null) renderAvatar(Account.avatar());
        if (viewSwitch != null) {
            viewSwitch.setChecked(Prefs.get(this).readerMode());
            paintViewMode();
        }
    }
}
