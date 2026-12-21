package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 阅读足迹：本地记最近 30 篇读过的文章，点一条直接回到正文。
 * 不联网、不上传，只存在这台手机的 SharedPreferences 里。
 */
public class HistoryActivity extends BaseActivity {

    private LinearLayout list;
    private TextView state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_clear) {
                Prefs.get(this).clearReadHistory();
                paint();
                U.toast(this, "已清空阅读足迹");
                return true;
            }
            return false;
        });

        list = findViewById(R.id.hist_list);
        state = findViewById(R.id.hist_state);
        paint();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null) paint();
    }

    private void paint() {
        list.removeAllViews();
        org.json.JSONArray arr;
        try {
            arr = new org.json.JSONArray(Prefs.get(this).readHistory());
        } catch (Exception e) {
            arr = new org.json.JSONArray();
        }
        state.setText(arr.length() == 0 ? "" : "共 " + arr.length() + " 篇 · 只存在本机，不上传");

        if (arr.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("还没读过文章\n\n随便点开一篇，读完退出，这里就有了");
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

        SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
        for (int i = 0; i < arr.length(); i++) {
            org.json.JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            addRow(o.optString("path", ""), o.optString("title", ""),
                    o.optString("date", ""), o.optLong("ts", 0L), fmt);
        }
    }

    private void addRow(final String path, final String title, final String date,
                        long ts, SimpleDateFormat fmt) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = dp(14);
        row.setPadding(p, p, p, p);

        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);

        TextView icon = new TextView(this);
        icon.setText("读");
        icon.setTextSize(13f);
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
        name.setText(title.isEmpty() ? path : title);
        name.setTextSize(13.5f);
        name.setTextColor(Skin.ink(this));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(name);

        TextView sub = new TextView(this);
        String when = ts > 0 ? fmt.format(new Date(ts)) : date;
        sub.setText(date.isEmpty() ? when : date + (when.isEmpty() ? "" : " · 读到 " + when));
        sub.setTextSize(11f);
        sub.setTextColor(Skin.inkFaint(this));
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(sub);

        row.setOnClickListener(v -> {
            Intent i = new Intent(HistoryActivity.this, ReadActivity.class);
            i.putExtra("path", path);
            i.putExtra("title", title);
            i.putExtra("date", date);
            startActivity(i);
        });
        list.addView(row);

        View line = new View(this);
        line.setBackgroundColor(Skin.line(this));
        list.addView(line, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
    }

    private int dp(float v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
