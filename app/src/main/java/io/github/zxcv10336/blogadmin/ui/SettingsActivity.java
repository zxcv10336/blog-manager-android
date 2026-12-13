package io.github.zxcv10336.blogadmin.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.BuildConfig;
import io.github.zxcv10336.blogadmin.DeployActivity;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.ThemeActivity;
import io.github.zxcv10336.blogadmin.UpdateDialog;
import io.github.zxcv10336.blogadmin.UpdateManager;
import io.github.zxcv10336.blogadmin.NetDiag;

public class SettingsActivity extends BaseActivity {

    private TextView summary;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_settings);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padSystemBars(findViewById(R.id.root));
        toolbar.setNavigationOnClickListener(v -> finish());

        summary = findViewById(R.id.config_summary);
        TextView version = findViewById(R.id.version_text);
        version.setText("博客管理器 v" + BuildConfig.VERSION_NAME + " · 开源版");

        findViewById(R.id.go_theme).setOnClickListener(v ->
                startActivity(new Intent(this, ThemeActivity.class)));
        findViewById(R.id.go_deploy).setOnClickListener(v ->
                startActivity(new Intent(this, DeployActivity.class)));
        findViewById(R.id.go_update).setOnClickListener(v -> checkUpdate());
        findViewById(R.id.go_diag).setOnClickListener(v -> {
            Toast.makeText(this, "正在诊断网络…", Toast.LENGTH_SHORT).show();
            NetDiag.run(this, report -> new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setTitle("网络诊断")
                    .setMessage(report)
                    .setPositiveButton("好", null)
                    .show());
        });
        findViewById(R.id.go_repo).setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(UpdateManager.REPO_URL)));
            } catch (Exception e) {
                Toast.makeText(this, UpdateManager.REPO_URL, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void checkUpdate() {
        Toast.makeText(this, "正在检查更新…", Toast.LENGTH_SHORT).show();
        UpdateManager.check(this, new UpdateManager.CheckCallback() {
            @Override public void onUpdate(UpdateManager.Info info) {
                UpdateDialog.show(SettingsActivity.this, info);
            }
            @Override public void onLatest() {
                Toast.makeText(SettingsActivity.this,
                        "已是最新版本 v" + BuildConfig.VERSION_NAME, Toast.LENGTH_SHORT).show();
            }
            @Override public void onError(String message) {
                Toast.makeText(SettingsActivity.this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        Prefs p = Prefs.get(this);
        if (p.configured()) {
            summary.setText("当前账号：" + p.owner() + "/" + p.repo() + " · " + p.branch());
        } else if (!p.token().isEmpty()) {
            summary.setText("已保存 Token，进「部署与登录」会自动配置。");
        } else {
            summary.setText("还没登录 GitHub，去「部署与登录」页登录。");
        }
    }
}
