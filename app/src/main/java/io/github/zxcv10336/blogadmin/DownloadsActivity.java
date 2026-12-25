package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 下载管理：文章里点过的附件、音频、视频、安装包，下完都在这儿。
 * 正在下的行会显示进度、速度和续传状态，失败的那行直接写原因。
 */
public class DownloadsActivity extends BaseActivity implements DownloadKit.Listener {

    private LinearLayout list;
    private TextView state;

    private final Map<String, Row> rows = new HashMap<>();
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            if (DownloadKit.running() > 0) ui.postDelayed(this, 320);
        }
    };

    private static final class Row {
        DownloadKit.Item item;
        TextView icon;
        TextView name;
        TextView sub;
        TextView action;
        View barFill;
        View barTrack;
    }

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
        DownloadKit.watch(this);
        if (list != null) {
            paint();
            ui.post(ticker);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        DownloadKit.unwatch(this);
        ui.removeCallbacks(ticker);
    }

    @Override
    public void onDownloadChanged() {
        refresh();
        ui.removeCallbacks(ticker);
        ui.postDelayed(ticker, 320);
    }

    private void updateSummary(List<DownloadKit.Item> items) {
        long total = 0;
        int done = 0;
        int failed = 0;
        for (DownloadKit.Item it : items) {
            if (it.size() > 0 && it.state == DownloadKit.STATE_DONE) {
                done++;
                total += it.size();
            }
            if (it.state == DownloadKit.STATE_FAIL) failed++;
        }
        if (items.isEmpty()) {
            state.setText("");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("共 ").append(items.size()).append(" 项 · 已下好 ").append(done).append(" 项");
        if (total > 0) sb.append(" · 占用 ").append(DownloadKit.sizeText(total));
        if (failed > 0) sb.append(" · ").append(failed).append(" 项失败");
        state.setText(sb.toString());
    }

    private void paint() {
        list.removeAllViews();
        rows.clear();
        List<DownloadKit.Item> items = DownloadKit.list(this);
        updateSummary(items);

        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有下载过东西\n\n文章里的附件点一下就存到这里，音频、视频也能在这儿重看");
            empty.setTextSize(12.5f);
            empty.setTextColor(Skin.inkFaint(this));
            empty.setGravity(Gravity.CENTER);
            int p = dp(40);
            empty.setPadding(p, p, p, p);
            empty.setLineSpacing(dp(5), 1.5f);
            list.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        for (DownloadKit.Item it : items) addRow(it);
    }

    private void refresh() {
        List<DownloadKit.Item> items = DownloadKit.list(this);
        if (items.size() != rows.size()) {
            paint();
            return;
        }
        updateSummary(items);
        for (DownloadKit.Item it : items) {
            Row r = rows.get(it.url);
            if (r == null) {
                paint();
                return;
            }
            bind(r, it);
        }
    }

    private void addRow(final DownloadKit.Item src) {
        final Row r = new Row();
        r.item = src;

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(14);
        row.setPadding(p, p, p, p);

        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);

        r.icon = new TextView(this);
        r.icon.setTextSize(16f);
        r.icon.setGravity(Gravity.CENTER);
        row.addView(r.icon, new LinearLayout.LayoutParams(dp(30), dp(30)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = dp(10);
        row.addView(col, colLp);

        r.name = new TextView(this);
        r.name.setTextSize(13.5f);
        r.name.setTextColor(Skin.ink(this));
        r.name.setSingleLine(true);
        r.name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        col.addView(r.name);

        r.sub = new TextView(this);
        r.sub.setTextSize(11f);
        r.sub.setTextColor(Skin.inkFaint(this));
        r.sub.setPadding(0, dp(2), 0, 0);
        col.addView(r.sub);

        // 进度线：2dp 细线，未完成的才画，完成后收掉，行高不跳
        FrameLayout bar = new FrameLayout(this);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2));
        barLp.topMargin = dp(6);
        r.barTrack = new View(this);
        r.barTrack.setBackgroundColor(Skin.line(this));
        bar.addView(r.barTrack, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        r.barFill = new View(this);
        r.barFill.setBackgroundColor(Skin.brand(this));
        bar.addView(r.barFill, new FrameLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT));
        col.addView(bar, barLp);

        r.action = new TextView(this);
        r.action.setTextSize(12f);
        r.action.setTextColor(Skin.brand(this));
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.leftMargin = dp(12);
        row.addView(r.action, actLp);

        bind(r, src);

        row.setOnClickListener(v -> {
            DownloadKit.Item it = r.item;
            if (it.state == DownloadKit.STATE_DONE) {
                File file = it.file();
                if (file != null && file.exists() && file.length() > 0) {
                    DownloadKit.open(DownloadsActivity.this, file, it.name);
                } else {
                    // 文件被清掉了，记录还在：重下一份
                    DownloadKit.start(DownloadsActivity.this, it.url, it.name);
                    U.toast(DownloadsActivity.this, "文件不在了，重新下载");
                }
            } else if (it.state == DownloadKit.STATE_RUN || it.state == DownloadKit.STATE_WAIT) {
                DownloadKit.pause(it.url);
                U.toast(DownloadsActivity.this, "已暂停，点「继续」接着下");
            } else {
                DownloadKit.start(DownloadsActivity.this, it.url, it.name);
                U.toast(DownloadsActivity.this,
                        it.done > 0 ? "从 " + DownloadKit.sizeText(it.done) + " 处接着下" : "开始下载");
            }
            ui.removeCallbacks(ticker);
            ui.postDelayed(ticker, 320);
        });

        row.setOnLongClickListener(v -> {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("删掉这一项？")
                    .setMessage(r.item.name + "\n\n本地文件、没下完的临时文件都会一起删掉，云端的不受影响。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除", (d, w) -> {
                        DownloadKit.forget(DownloadsActivity.this, r.item);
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

        rows.put(src.url, r);
    }

    /** 把一条记录的最新状态刷到已有视图上，不重建，列表不闪。 */
    private void bind(Row r, DownloadKit.Item it) {
        r.item = it;
        r.name.setText(it.name);

        String when = it.time > 0
                ? new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(new Date(it.time)) : "";

        String subText;
        int subColor = Skin.inkFaint(this);
        if (it.state == DownloadKit.STATE_DONE) {
            subText = DownloadKit.sizeText(it.size());
        } else if (it.state == DownloadKit.STATE_FAIL) {
            subText = DownloadKit.stateText(it);
            subColor = Skin.bad(this);
        } else {
            subText = DownloadKit.stateText(it);
        }
        if (!when.isEmpty() && it.state != DownloadKit.STATE_RUN) {
            subText = subText.isEmpty() ? when : subText + " · " + when;
        }
        r.sub.setText(subText);
        r.sub.setTextColor(subColor);

        switch (it.state) {
            case DownloadKit.STATE_DONE:
                r.icon.setText("⤓");
                r.icon.setTextColor(Skin.brand(this));
                r.action.setText("打开");
                break;
            case DownloadKit.STATE_RUN:
            case DownloadKit.STATE_WAIT:
                r.icon.setText("↓");
                r.icon.setTextColor(Skin.brand(this));
                r.action.setText("暂停");
                break;
            case DownloadKit.STATE_FAIL:
                r.icon.setText("!");
                r.icon.setTextColor(Skin.bad(this));
                r.action.setText("重试");
                break;
            default:
                r.icon.setText("‖");
                r.icon.setTextColor(Skin.inkFaint(this));
                r.action.setText("继续");
                break;
        }

        boolean showBar = it.state != DownloadKit.STATE_DONE;
        r.barTrack.setVisibility(showBar ? View.VISIBLE : View.INVISIBLE);
        r.barFill.setVisibility(showBar ? View.VISIBLE : View.INVISIBLE);
        if (showBar) {
            int pct = it.state == DownloadKit.STATE_FAIL || it.state == DownloadKit.STATE_PAUSE
                    ? (it.total > 0 ? (int) Math.min(99, it.done * 100 / it.total) : 0)
                    : it.percent();
            ViewGroup.LayoutParams lp = r.barFill.getLayoutParams();
            int w = r.barTrack.getWidth();
            if (w <= 0) w = getResources().getDisplayMetrics().widthPixels - dp(120);
            lp.width = Math.max(dp(2), w * pct / 100);
            r.barFill.setLayoutParams(lp);
            r.barFill.setBackgroundColor(it.state == DownloadKit.STATE_FAIL
                    ? Skin.bad(this) : Skin.brand(this));
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
