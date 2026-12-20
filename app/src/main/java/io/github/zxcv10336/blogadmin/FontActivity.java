package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 软件设置 · 字号：四档字号 + 预览，只做这一件事。 */
public class FontActivity extends BaseActivity {

    private LinearLayout box;
    private static final float[] VALUES = {0.88f, 1f, 1.15f, 1.3f};
    private static final String[] NAMES = {"小", "标准", "大", "特大"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_style);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.style_scroll));
        toolbar.setTitle("字号调节");
        toolbar.setNavigationOnClickListener(v -> finish());

        box = findViewById(R.id.style_box);
        paint();
    }

    private void paint() {
        box.removeAllViews();
        addLabel("字号", "整站文字一起放大，四档可选");
        float cur = Prefs.get(this).fontScale();
        for (int i = 0; i < VALUES.length; i++) {
            final float v = VALUES[i];
            boolean on = Math.abs(v - cur) < 0.02f;
            addOption(NAMES[i], desc(v), on, () -> {
                Prefs.get(this).setFontScale(v);
                restart();
            });
        }
        addPreview();
    }

    private String desc(float v) {
        return Math.round(v * 100) + "% · "
                + (v < 1f ? "一屏能多看几行" : v > 1f ? "字大一点，夜里好认" : "跟原来一样");
    }

    private void addPreview() {
        TextView card = new TextView(this);
        card.setText("石墨云蓝，落笔成章。\n这是当前字号的正文示例，字号改了这里会一起变。");
        card.setTextSize(14f);
        card.setTextColor(Skin.inkSoft(this));
        card.setLineSpacing(dp(4), 1f);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        box.addView(card, lp);
    }

    private void addLabel(String title, String sub) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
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

    private void addOption(String title, String desc, boolean selected, Runnable onClick) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        card.setLayoutParams(lp);
        if (selected) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(Skin.surface(this));
            g.setCornerRadius(dp(16));
            g.setStroke(dp(1), Skin.alpha(Skin.brand(this), 0.45f));
            card.setBackground(g);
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
