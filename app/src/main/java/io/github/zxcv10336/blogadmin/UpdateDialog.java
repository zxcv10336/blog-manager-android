package io.github.zxcv10336.blogadmin;

import android.app.Activity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.Locale;

/** 发现新版本时的弹窗：展示更新说明 → 下载 → 拉起安装器。 */
public final class UpdateDialog {

    private UpdateDialog() {}

    public static void show(Activity activity, UpdateManager.Info info) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_update, null, false);
        TextView title = view.findViewById(R.id.update_title);
        TextView notes = view.findViewById(R.id.update_notes);
        ProgressBar bar = view.findViewById(R.id.update_progress);
        TextView status = view.findViewById(R.id.update_status);

        title.setText("发现新版本 " + info.version);
        String body = info.notes == null ? "" : info.notes.trim();
        notes.setText(body.isEmpty() ? "包含若干改进与问题修复。" : body);

        String sizeText = info.size > 0
                ? String.format(Locale.CHINA, "%.1f MB", info.size / 1048576.0)
                : "大小未知";
        status.setText("安装包 " + sizeText + " · 八条连接并行 · 卡住会自动换线");
        bar.setVisibility(View.GONE);

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .setPositiveButton("立即更新", null)
                .setNegativeButton("稍后", null)
                .create();

        dialog.setOnShowListener(ignore -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setOnClickListener(v -> {
                positive.setEnabled(false);
                positive.setText("下载中…");
                dialog.setCancelable(false);
                bar.setVisibility(View.VISIBLE);
                bar.setProgress(0);

                status.setText("正在连接线路…");
                UpdateManager.download(activity, info,
                        (downloaded, total, speed) -> {
                            int pct = total > 0 ? (int) (downloaded * 100 / total) : 0;
                            bar.setProgress(pct);
                            if (downloaded <= 0) {
                                status.setText("正在连接线路…");
                            } else {
                                status.setText(String.format(Locale.CHINA,
                                        "%d%% · %.1f / %.1f MB · %.2f MB/s",
                                        pct, downloaded / 1048576.0, total / 1048576.0,
                                        speed / 1048576.0));
                            }
                        },
                        new UpdateManager.Done() {
                            @Override public void onDone(File apk) {
                                status.setText("下载完成，正在打开安装器…");
                                if (!UpdateManager.canInstall(activity)) {
                                    positive.setEnabled(true);
                                    positive.setText("去授权");
                                    positive.setOnClickListener(v2 -> UpdateManager.askInstallPermission(activity));
                                    status.setText("已下载完成，先允许「博客管理器」安装应用");
                                    dialog.setCancelable(true);
                                    return;
                                }
                                dialog.dismiss();
                                try {
                                    UpdateManager.install(activity, apk);
                                } catch (Exception e) {
                                    Toast.makeText(activity, "打开安装器失败：" + e.getMessage(),
                                            Toast.LENGTH_LONG).show();
                                }
                            }

                            @Override public void onError(String message) {
                                dialog.setCancelable(true);
                                positive.setEnabled(true);
                                positive.setText("重试");
                                bar.setVisibility(View.GONE);
                                status.setText("下载失败：" + message);
                            }
                        });
            });
        });

        dialog.show();
    }
}
