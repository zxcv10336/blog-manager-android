package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatDelegate;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 软件设置 · 主题：预置主题 + 日夜模式。字号是单独一页。 */
public class StyleActivity extends BaseActivity {

    private LinearLayout box;

    private static final String[] THEME_KEYS = {Skin.THEME_ZHU, Skin.THEME_JADE,
            Skin.THEME_INDIGO, Skin.THEME_FROST};
    private static final String[] THEME_NAMES = {"云蓝", "薄荷", "暮紫", "磨砂"};
    private static final String[] THEME_DESC = {
            "电光蓝主色，默认的一套",
            "青绿主色，安静一点",
            "紫调主色，偏夜航",
            "冷雾底 + 半透白玻璃，卡片最透、白边最亮"
    };
    private static final int[] THEME_DOTS = {0xFF2F6BFF, 0xFF0EA394, 0xFF6C5CE7, 0xFF2C7BE5};

    private static final int[] MODE_VALUES = {
            AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            AppCompatDelegate.MODE_NIGHT_NO,
            AppCompatDelegate.MODE_NIGHT_YES};
    private static final String[] MODE_NAMES = {"跟随系统", "日间", "夜间"};
    private static final String[] MODE_DESC = {
            "系统开深色就跟着深色",
            "始终用暖纸底、墨色字",
            "深底浅字，晚上看不刺眼"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_style);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.style_scroll));
        toolbar.setTitle("主题");
        toolbar.setNavigationOnClickListener(v -> finish());

        box = findViewById(R.id.style_box);
        paint();
    }

    private void paint() {
        box.removeAllViews();

        addLabel("预置主题", "前三套只换主色；磨砂连玻璃面与底雾一起换");
        String cur = Prefs.get(this).uiTheme();
        for (int i = 0; i < THEME_KEYS.length; i++) {
            final String key = THEME_KEYS[i];
            addOption(THEME_DOTS[i], THEME_NAMES[i], THEME_DESC[i], key.equals(cur), () -> {
                if (key.equals(Prefs.get(this).uiTheme())) return;
                Prefs.get(this).setUiTheme(key);
                restart();
            });
        }

        addLabel("夜间模式 / 日间模式", "和博客一样有深色一套");
        int mode = Prefs.get(this).nightMode();
        for (int i = 0; i < MODE_VALUES.length; i++) {
            final int v = MODE_VALUES[i];
            addOption(0, MODE_NAMES[i], MODE_DESC[i], v == mode, () -> {
                Prefs.get(this).setNightMode(v);
                AppCompatDelegate.setDefaultNightMode(v);
                restart();
            });
        }

    }

    private void addLabel(String title, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(18);
        lp.bottomMargin = dp(8);
        lp.leftMargin = dp(2);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13f);
        t.setTextColor(Skin.ink(this));
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        row.addView(t);
        if (sub != null && !sub.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(sub);
            s.setTextSize(10.5f);
            s.setTextColor(Skin.inkFaint(this));
            s.setPadding(0, dp(2), 0, 0);
            row.addView(s);
        }
        box.addView(row, lp);
    }

    private void addOption(int dotColor, String title, String desc, boolean selected, Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        card.setLayoutParams(lp);
        if (selected) card.setBackground(selectedBg());

        if (dotColor != 0) {
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(dotColor);
            dot.setBackground(g);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(16), dp(16));
            dlp.rightMargin = dp(12);
            card.addView(dot, dlp);
        }

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13.5f);
        t.setTextColor(selected ? Skin.brand(this) : Skin.ink(this));
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        col.addView(t);
        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(10.5f);
        d.setTextColor(Skin.inkSoft(this));
        d.setPadding(0, dp(2), 0, 0);
        col.addView(d);
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView mark = new TextView(this);
        mark.setText(selected ? "✓" : "›");
        mark.setTextSize(selected ? 15f : 16f);
        mark.setTextColor(selected ? Skin.brand(this) : Skin.inkFaint(this));
        card.addView(mark);

        card.setOnClickListener(v -> onClick.run());
        box.addView(card);
    }

    /** 选中项：纸卡 + 一层很淡的主色描边。 */
    private GradientDrawable selectedBg() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Skin.surface(this));
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), Skin.alpha(Skin.brand(this), 0.45f));
        return g;
    }

    /** 换主题/字号/夜间都要整窗重建，直接用新的 Intent 重开主界面最干净。 */
    private void restart() {
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        overridePendingTransition(0, 0);
        finish();
        overridePendingTransition(0, 0);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
