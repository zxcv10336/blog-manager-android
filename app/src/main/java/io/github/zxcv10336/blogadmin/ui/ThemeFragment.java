package io.github.zxcv10336.blogadmin.ui;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import io.github.zxcv10336.blogadmin.MainActivity;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.ThemeManager;
import io.github.zxcv10336.blogadmin.U;

public class ThemeFragment extends Fragment implements MainActivity.Refreshable {

    private TextView currentName, currentMeta, currentDesc;
    private LinearLayout listBox;
    private boolean loading = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_theme, container, false);
        currentName = v.findViewById(R.id.current_name);
        currentMeta = v.findViewById(R.id.current_meta);
        currentDesc = v.findViewById(R.id.current_desc);
        listBox = v.findViewById(R.id.theme_list);

        v.findViewById(R.id.btn_visit).setOnClickListener(x ->
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Prefs.get(requireContext()).site()))));
        v.findViewById(R.id.btn_install).setOnClickListener(x -> installDialog());
        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (Prefs.get(requireContext()).configured()) refresh();
    }

    @Override
    public void refresh() {
        if (!isAdded() || loading) return;
        if (!Prefs.get(requireContext()).configured()) {
            currentName.setText("还没配置");
            currentMeta.setText("先去设置登录 GitHub");
            currentDesc.setText("");
            return;
        }
        loading = true;
        currentName.setText("读取中…");
        currentMeta.setText("");
        currentDesc.setText("");
        ThemeManager.load(requireContext(), new ThemeManager.ListCb() {
            @Override
            public void ok(List<ThemeManager.Theme> themes, String current) {
                loading = false;
                if (!isAdded()) return;
                bind(themes, current);
            }

            @Override
            public void fail(String msg) {
                loading = false;
                if (!isAdded()) return;
                currentName.setText("读取失败");
                currentMeta.setText(msg);
                currentDesc.setText("下拉或点右上角刷新重试");
            }
        });
    }

    private void bind(List<ThemeManager.Theme> themes, String current) {
        ThemeManager.Theme cur = null;
        for (ThemeManager.Theme t : themes) {
            if (t.name.equals(current)) {
                cur = t;
                break;
            }
        }
        if (cur == null) {
            currentName.setText(current.isEmpty() ? "未设置主题" : current);
            currentMeta.setText(current.isEmpty() ? "_config.yml 里没有 theme 字段" : "themes/" + current + "/");
            currentDesc.setText("仓库里可能还没装这个主题，下面可以安装一个。");
        } else {
            currentName.setText(cur.title);
            currentMeta.setText("themes/" + cur.name + "/  ·  " + cur.files + " 个文件"
                    + (cur.version.isEmpty() ? "" : "  ·  v" + cur.version));
            currentDesc.setText(cur.desc);
            currentDesc.setVisibility(cur.desc.isEmpty() ? View.GONE : View.VISIBLE);
        }

        listBox.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (final ThemeManager.Theme t : themes) {
            View row = inflater.inflate(R.layout.item_theme, listBox, false);
            TextView name = row.findViewById(R.id.t_theme_name);
            TextView meta = row.findViewById(R.id.t_theme_meta);
            TextView badge = row.findViewById(R.id.t_theme_badge);
            name.setText(t.title);
            meta.setText("themes/" + t.name + "  ·  " + t.files + " 个文件"
                    + (t.version.isEmpty() ? "" : "  ·  v" + t.version));
            badge.setText(t.current ? "使用中" : "切换");
            row.setOnClickListener(x -> {
                if (t.current) {
                    U.toast(getContext(), "已经在用这个主题了");
                    return;
                }
                confirmSwitch(t);
            });
            listBox.addView(row);
        }
        if (themes.isEmpty()) {
            TextView empty = new TextView(requireContext());
            empty.setText("themes/ 目录还是空的，先安装一个主题吧");
            empty.setTextColor(requireContext().getColor(R.color.ink_soft));
            empty.setTextSize(13);
            empty.setPadding(4, 24, 4, 8);
            listBox.addView(empty);
        }
    }

    private void confirmSwitch(final ThemeManager.Theme t) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("切换到 " + t.title + "？")
                .setMessage("会改 _config.yml 的 theme 字段并提交，约一分钟后站点换新样子。")
                .setNegativeButton("取消", null)
                .setPositiveButton("切换", (d, w) -> doSwitch(t))
                .show();
    }

    private void doSwitch(final ThemeManager.Theme t) {
        U.toast(getContext(), "正在切换…");
        ThemeManager.switchTo(requireContext(), t.name, new ThemeManager.ActionCb() {
            @Override
            public void ok(String msg) {
                U.toast(getContext(), msg);
                refresh();
            }

            @Override
            public void fail(String msg) {
                U.toast(getContext(), "切换失败：" + msg);
            }
        });
    }

    private void installDialog() {
        final EditText input = new EditText(requireContext());
        input.setHint("作者/仓库，如 theme-factory/hexo-theme-maple");
        input.setSingleLine(true);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        input.setPadding(pad, pad / 2, pad, pad / 2);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("从 GitHub 安装主题")
                .setMessage("填仓库地址即可，比如 https://github.com/theme-factory/hexo-theme-maple。安装后还要在这里切过去。")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("安装", (d, w) -> startInstall(input.getText().toString()))
                .show();
    }

    private void startInstall(String slug) {
        if (slug.trim().isEmpty()) {
            U.toast(getContext(), "先填仓库");
            return;
        }
        final TextView progress = new TextView(requireContext());
        progress.setText("准备中…");
        progress.setTextSize(14);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        progress.setPadding(pad, pad / 2, pad, pad);
        final AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("正在安装主题")
                .setView(progress)
                .setCancelable(false)
                .create();
        dialog.show();

        ThemeManager.install(requireContext(), slug, progress::setText, new ThemeManager.ActionCb() {
            @Override
            public void ok(String msg) {
                if (dialog.isShowing()) dialog.dismiss();
                U.toast(getContext(), msg);
                refresh();
            }

            @Override
            public void fail(String msg) {
                if (dialog.isShowing()) dialog.dismiss();
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("安装失败")
                        .setMessage(msg)
                        .setPositiveButton("知道了", null)
                        .show();
            }
        });
    }
}
