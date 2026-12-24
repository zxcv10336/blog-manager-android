package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 继续读：把读过一半的文章排在一起，点一下就落回上次那一段。
 * 行里给标题、看到多少、什么时候读的，还画一条细进度线；长按单篇移除，右上角清空。
 */
public class ReadTrailActivity extends BaseActivity {

    private LinearLayout list;
    private TextView state;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_offline);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setTitle("继续读");
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.getMenu().add(0, 1, 0, "清空记录")
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) {
                new MaterialAlertDialogBuilder(this)
                        .setMessage("清空全部阅读记录？正文和离线存档都不动，只是这张表不再显示。")
                        .setNegativeButton("留着", null)
                        .setPositiveButton("清空", (d, w) -> {
                            ReadTrail.clear(this);
                            paint();
                        })
                        .show();
                return true;
            }
            return false;
        });

        list = findViewById(R.id.off_list);
        state = findViewById(R.id.off_state);
        paint();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null) paint();
    }

    private void paint() {
        if (isFinishing() || list == null) return;
        List<ReadTrail.Item> items = ReadTrail.list(this);
        list.removeAllViews();
        list.addView(statCard(items));
        if (items.isEmpty()) {
            state.setText("");
            TextView tip = new TextView(this);
            tip.setText("还没有读过的文章。\n在文章页往下翻一点再退出，这里就会记一笔，下次点开直接落回那一段。");
            tip.setTextSize(12.5f);
            tip.setTextColor(Skin.inkSoft(this));
            tip.setLineSpacing(dp(5), 1f);
            tip.setPadding(dp(4), dp(18), dp(4), 0);
            list.addView(tip);
            return;
        }
        int reading = 0;
        for (ReadTrail.Item it : items) if (!it.done()) reading++;
        state.setText("共 " + items.size() + " 篇 · 在读 " + reading + " 篇 · 长按可移除单篇");
        for (ReadTrail.Item it : items) list.addView(row(it));
    }

    /** 顶上的账本：本周读了多久、累计几篇几次、连着读了多少天。 */
    private View statCard(List<ReadTrail.Item> items) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_field);
        int p = dp(14);
        card.setPadding(p, dp(13), p, dp(13));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);

        TextView cap = new TextView(this);
        cap.setText("阅读账本");
        cap.setTextSize(10.5f);
        cap.setTextColor(Skin.inkFaint(this));
        cap.setLetterSpacing(0.12f);
        card.addView(cap);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(8);
        row.setLayoutParams(rlp);
        addStatCol(row, fmt(ReadTrail.weekSeconds(this)), "近七天");
        addStatCol(row, ReadTrail.sessions(this) + " 次", "打开文章");
        addStatCol(row, ReadTrail.streak(this) + " 天", "连续阅读");
        card.addView(row);

        TextView today = new TextView(this);
        long t = ReadTrail.todaySeconds(this);
        today.setText(t <= 0 ? "今天还没读" : "今天已读 " + fmt(t));
        today.setTextSize(11f);
        today.setTextColor(Skin.inkSoft(this));
        today.setPadding(0, dp(9), 0, 0);
        card.addView(today);
        return card;
    }

    private void addStatCol(LinearLayout row, String big, String label) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView n = new TextView(this);
        n.setText(big);
        n.setTextSize(17f);
        n.setTextColor(Skin.ink(this));
        col.addView(n);
        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(10.5f);
        l.setTextColor(Skin.inkFaint(this));
        l.setPadding(0, dp(3), 0, 0);
        col.addView(l);
        row.addView(col);
    }

    private static String fmt(long sec) {
        if (sec <= 0) return "—";
        long min = sec / 60;
        if (min < 1) return "不到 1 分";
        if (min < 60) return min + " 分钟";
        long h = min / 60;
        long m = min % 60;
        return m == 0 ? h + " 小时" : h + " 小时 " + m + " 分";
    }

    private View row(final ReadTrail.Item it) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_field);
        int p = dp(14);
        card.setPadding(p, dp(12), p, dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);

        TextView title = new TextView(this);
        title.setText(it.title == null || it.title.isEmpty() ? "（无题）" : it.title);
        title.setTextSize(15f);
        title.setTextColor(Skin.ink(this));
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        card.addView(title);

        TextView meta = new TextView(this);
        meta.setText(it.done() ? "已读完   ·   " + ago(it.ts)
                : "看到 " + it.percent() + "%   ·   " + ago(it.ts));
        meta.setTextSize(11f);
        meta.setTextColor(it.done() ? Skin.inkFaint(this) : Skin.brand(this));
        meta.setPadding(0, dp(5), 0, 0);
        card.addView(meta);

        // 一条 4dp 的细进度线：轨道用线色，已读部分用主色，读完的整条填满
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable track = new GradientDrawable();
        track.setColor(Skin.line(this));
        track.setCornerRadius(dp(2));
        bar.setBackground(track);
        View fg = new View(this);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(it.done() ? Skin.inkFaint(this) : Skin.brand(this));
        fill.setCornerRadius(dp(2));
        fg.setBackground(fill);
        float w = Math.max(0.02f, Math.min(1f, it.pct));
        bar.addView(fg, new LinearLayout.LayoutParams(0, dp(4), w));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        blp.topMargin = dp(9);
        bar.setLayoutParams(blp);
        card.addView(bar);

        card.setOnClickListener(v -> {
            Intent i = new Intent(this, ReadActivity.class);
            i.putExtra("path", it.path);
            i.putExtra("title", it.title == null ? "" : it.title);
            i.putExtra("jump", it.pct);
            startActivity(i);
        });
        card.setOnLongClickListener(v -> {
            new MaterialAlertDialogBuilder(this)
                    .setMessage("把《" + (it.title == null || it.title.isEmpty() ? "无题" : it.title)
                            + "》从「继续读」里移除？")
                    .setNegativeButton("留着", null)
                    .setPositiveButton("移除", (d, w2) -> {
                        ReadTrail.forget(this, it.path);
                        paint();
                    })
                    .show();
            return true;
        });
        return card;
    }

    /** 刚刚 / N 分钟前 / N 小时前 / N 天前，一周以上给日期。 */
    private static String ago(long ts) {
        if (ts <= 0) return "";
        long d = System.currentTimeMillis() - ts;
        if (d < 60_000L) return "刚刚";
        if (d < 3_600_000L) return (d / 60_000L) + " 分钟前";
        if (d < 86_400_000L) return (d / 3_600_000L) + " 小时前";
        if (d < 7 * 86_400_000L) return (d / 86_400_000L) + " 天前";
        return new SimpleDateFormat("MM-dd", Locale.CHINA).format(new Date(ts));
    }
}
