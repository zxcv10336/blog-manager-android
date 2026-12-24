package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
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
 * 离线文章：自己存下来的正文，点开就读，不联网。
 * 行里给标题、日期、字数，长按问一句再删。
 */
public class OfflineActivity extends BaseActivity {

    private LinearLayout list;

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
    private TextView state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_offline);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.off_list);
        state = findViewById(R.id.off_state);
        new Thread(this::paint, "offline-read").start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null) new Thread(this::paint, "offline-read").start();
    }

    private void paint() {
        final List<Offline.Item> items = Offline.list(this);
        final long chars = totalChars(items);
        runOnUiThread(() -> {
            if (isFinishing() || list == null) return;
            list.removeAllViews();
            if (items.isEmpty()) {
                state.setText("");
                TextView tip = new TextView(this);
                tip.setText("还没有离线文章。\n在文章页点右上角「离线保存」，存下来的正文没网也能读。");
                tip.setTextSize(12.5f);
                tip.setTextColor(Skin.inkSoft(this));
                tip.setLineSpacing(dp(5), 1f);
                tip.setPadding(dp(4), dp(18), dp(4), 0);
                list.addView(tip);
                return;
            }
            state.setText("共 " + items.size() + " 篇 · " + chars + " 字 · 长按可移除");
            for (Offline.Item it : items) list.addView(row(it));
        });
    }

    private static long totalChars(List<Offline.Item> items) {
        long n = 0;
        for (Offline.Item it : items) n += it.chars();
        return n;
    }

    private View row(final Offline.Item it) {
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
        String d = it.date == null ? "" : it.date;
        if (d.length() > 10) d = d.substring(0, 10);
        String saved = it.savedAt > 0
                ? new SimpleDateFormat("MM-dd", Locale.CHINA).format(new Date(it.savedAt)) : "";
        StringBuilder sb = new StringBuilder();
        if (!d.isEmpty()) sb.append(d).append("   ·   ");
        sb.append(it.chars()).append(" 字");
        if (!saved.isEmpty()) sb.append("   ·   ").append(saved).append(" 存下");
        meta.setText(sb.toString());
        meta.setTextSize(11f);
        meta.setTextColor(Skin.inkSoft(this));
        meta.setPadding(0, dp(5), 0, 0);
        card.addView(meta);

        if (!it.tags.isEmpty()) {
            TextView tags = new TextView(this);
            StringBuilder tg = new StringBuilder();
            for (String t : it.tags) {
                if (tg.length() > 0) tg.append("    ");
                tg.append("#").append(t);
            }
            tags.setText(tg.toString());
            tags.setTextSize(10.5f);
            tags.setTextColor(Skin.brand(this));
            tags.setPadding(0, dp(5), 0, 0);
            card.addView(tags);
        }

        card.setOnClickListener(v -> {
            Intent i = new Intent(this, ReadActivity.class);
            i.putExtra("path", it.path);
            i.putExtra("title", it.title == null ? "" : it.title);
            i.putExtra("date", it.date == null ? "" : it.date);
            i.putExtra("offline", true);
            startActivity(i);
        });
        card.setOnLongClickListener(v -> {
            new MaterialAlertDialogBuilder(this)
                    .setMessage("把《" + (it.title == null || it.title.isEmpty() ? "无题" : it.title) + "》从离线里移除？")
                    .setNegativeButton("留着", null)
                    .setPositiveButton("移除", (d1, w) -> {
                        Offline.remove(this, it.path);
                        new Thread(this::paint, "offline-read").start();
                    })
                    .show();
            return true;
        });
        return card;
    }
}
