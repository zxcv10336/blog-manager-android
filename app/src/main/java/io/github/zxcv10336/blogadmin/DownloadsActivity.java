package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 下载管理：文章里点过的附件、音频、视频，下完都在这儿。 */
public class DownloadsActivity extends BaseActivity {

    private LinearLayout list;
    private TextView state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_downloads);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.dl_list);
        state = findViewById(R.id.dl_state);
        paint();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null) paint();
    }

    private void paint() {
        list.removeAllViews();
        List<DownloadKit.Item> items = DownloadKit.list(this);
        long total = 0;
        int done = 0;
        for (DownloadKit.Item it : items) {
            if (it.size() > 0) {
                done++;
                total += it.size();
            }
        }
        state.setText(items.isEmpty() ? "" :
                "共 " + items.size() + " 项 · 已下好 " + done + " 项" +
                        (total > 0 ? " · 占用 " + DownloadKit.sizeText(total) : ""));

        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有下载过东西\n\n文章里的附件点一下就存到这里，音频、视频也能在这儿重看");
            empty.setTextSize(12.5f);
            empty.setTextColor(Skin.inkFaint(this));
            empty.setGravity(Gravity.CENTER);
            int p = Math.round(getResources().getDisplayMetrics().density * 40);
            empty.setPadding(p, p, p, p);
            empty.setLineSpacing(Math.round(getResources().getDisplayMetrics().density * 5), 1.5f);
            list.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }

        for (DownloadKit.Item it : items) addRow(it);
    }

    private void addRow(final DownloadKit.Item it) {
        File f = it.file();
        boolean has = f != null && f.exists() && f.length() > 0;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(14);
        row.setPadding(p, p, p, p);

        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);

        TextView icon = new TextView(this);
        icon.setText(has ? "⤓" : "…");
        icon.setTextSize(16f);
        icon.setTextColor(Skin.brand(this));
        icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(30), dp(30)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = dp(10);
        row.addView(col, colLp);

        TextView name = new TextView(this);
        name.setText(it.name);
        name.setTextSize(13.5f);
        name.setTextColor(Skin.ink(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        col.addView(name);

        TextView sub = new TextView(this);
        String when = it.time > 0
                ? new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(it.time)) : "";
        String size = has ? DownloadKit.sizeText(it.size()) : "下载中或已取消";
        sub.setText(size + (when.isEmpty() ? "" : " · " + when));
        sub.setTextSize(11f);
        sub.setTextColor(Skin.inkFaint(this));
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(sub);

        TextView action = new TextView(this);
        action.setText(has ? "打开" : "重下");
        action.setTextSize(12f);
        action.setTextColor(Skin.brand(this));
        row.addView(action);

        row.setOnClickListener(v -> {
            File file = it.file();
            if (file != null && file.exists() && file.length() > 0) {
                DownloadKit.open(DownloadsActivity.this, file, it.name);
            } else {
                DownloadKit.start(DownloadsActivity.this, it.url, it.name);
                U.toast(DownloadsActivity.this, "重新开始下载");
            }
        });
        row.setOnLongClickListener(v -> {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("删掉这一项？")
                    .setMessage(it.name + "\n\n本地文件也会一起删掉，云端的不受影响。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除", (d, w) -> {
                        DownloadKit.forget(DownloadsActivity.this, it);
                        paint();
                    })
                    .show();
            return true;
        });

        list.addView(row);
        View line = new View(this);
        line.setBackgroundColor(Skin.line(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(54);
        lp.rightMargin = dp(16);
        list.addView(line, lp);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
