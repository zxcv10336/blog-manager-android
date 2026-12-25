package io.github.zxcv10336.blogadmin.ui;

import io.github.zxcv10336.blogadmin.Dialogs;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import io.github.zxcv10336.blogadmin.AutoSetup;
import io.github.zxcv10336.blogadmin.DeviceLogin;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;

/**
 * GitHub 授权的一站式入口：设备码 → 拿 Token → 自动识别仓库/分支/工作流。
 * 登录页和「站点与仓库」共用同一套流程。
 */
public final class GhLogin {

    public interface Done {
        void ok(String token);
        void fail(String message);
    }

    private GhLogin() {}

    public static void start(final Activity a, final Done done) {
        if (a == null || a.isFinishing()) return;
        View dv = a.getLayoutInflater().inflate(R.layout.dialog_device_login, null);
        final TextView codeView = dv.findViewById(R.id.device_code);
        final TextView loginText = dv.findViewById(R.id.login_text);
        final TextView loginStatus = dv.findViewById(R.id.login_status);
        final DeviceLogin login = new DeviceLogin(a);
        final String[] url = {"https://github.com/login/device"};

        final AlertDialog dlg = new Dialogs(a)
                .setTitle("授权 GitHub")
                .setView(dv)
                .setNegativeButton("取消", null)
                .create();
        dlg.setOnDismissListener(d -> login.cancel());

        final MaterialButton copy = dv.findViewById(R.id.btn_copy_code);
        final MaterialButton open = dv.findViewById(R.id.btn_open_github);
        copy.setEnabled(false);
        open.setEnabled(false);

        copy.setOnClickListener(v -> {
            String code = codeView.getText().toString();
            if (code.contains("—")) return;
            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("code", code));
            Toast.makeText(a, "已复制，去网页里粘贴", Toast.LENGTH_SHORT).show();
        });
        open.setOnClickListener(v -> a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url[0]))));

        dlg.show();

        login.start(null, new DeviceLogin.Callback() {
            @Override public void onCode(String userCode, String verifyUrl) {
                codeView.setText(userCode);
                url[0] = verifyUrl;
                loginText.setText("在浏览器打开下面的网址，输入这串码并授权：");
                loginStatus.setTextColor(Skin.inkSoft(a));
                loginStatus.setText("授权完成后会自动继续，不用返回 App 操作。");
                copy.setEnabled(true);
                open.setEnabled(true);
            }

            @Override public void onToken(String t) {
                Prefs.get(a).saveToken(t);
                loginText.setText("已授权，正在识别仓库与站点…");
                loginStatus.setTextColor(Skin.inkSoft(a));
                loginStatus.setText("第一次授权会花几秒，之后不用再来。");
                AutoSetup.run(a, t, new AutoSetup.Callback() {
                    @Override public void onStep(int step, int state, String detail) {
                        if (a.isFinishing()) return;
                        String prefix = state == 0 ? "… " : (state == 1 ? "✓ " : "✕ ");
                        loginStatus.setTextColor(state == 1 ? 0xFF0FA97F
                                : (state == 2 ? 0xFFE5484D : Skin.inkSoft(a)));
                        loginStatus.setText(prefix + AutoSetup.LABELS[step]
                                + (detail == null || detail.isEmpty() ? "" : "\n" + detail));
                    }

                    @Override public void onFinish(boolean ok, String message) {
                        if (!a.isFinishing() && dlg.isShowing()) dlg.dismiss();
                        if (ok) done.ok(t);
                        else done.fail(message == null || message.isEmpty()
                                ? "GitHub 已授权，但没识别到仓库，去「站点与仓库」手动填一下"
                                : message);
                    }
                });
            }

            @Override public void onError(String msg) {
                if (a.isFinishing()) return;
                codeView.setText("— — — —");
                loginStatus.setTextColor(Skin.bad(a));
                loginStatus.setText(msg);
            }
        });
    }
}
