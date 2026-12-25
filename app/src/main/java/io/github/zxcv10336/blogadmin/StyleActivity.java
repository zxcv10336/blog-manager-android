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
            Skin.THEME_INDIGO, Skin.THEME_FROST,
            Skin.THEME_SAND, Skin.THEME_CELADON, Skin.THEME_SUNSET,
            Skin.THEME_WHITE, Skin.THEME_BLACK};
    private static final String[] THEME_NAMES = {"云蓝", "薄荷", "暮紫", "磨砂",
            "暖沙", "青瓷", "日落", "纯白", "纯黑"};
    private static final String[] THEME_DESC = {
            "冷灰底 + 电光蓝雾，雾白玻璃",
            "青雾底 + 青白玻璃，清新一档",
            "淡紫雾底 + 紫白玻璃，偏夜航",
            "冷蓝雾 + 高透白玻璃，白边最亮",
            "米黄底 + 暖棕，像旧信纸",
            "灰青底 + 釉青，光在釉面上",
            "暖粉底 + 珊瑚红，傍晚六点",
            "白到底：无雾、细灰边、近黑强调",
            "真黑底 + 深灰玻璃，夜里最省电"
    };
    /** 每套三块：底雾 · 玻璃面 · 主色。差异一眼看得出来，不用切过去比。 */
    private static final int[][] THEME_PALETTE = {
            {0xFFF3F5FA, 0xFFFDFEFF, 0xFF2F6BFF},
            {0xFFE8F5F1, 0xFFF7FFFC, 0xFF0EA394},
            {0xFFEEEBFA, 0xFFFBF8FF, 0xFF6C5CE7},
            {0xFFE8EEF9, 0xFFF0F4FC, 0xFF2C7BE5},
            {0xFFF7F2E7, 0xFFFDFAF2, 0xFFA8622E},
            {0xFFEAF1ED, 0xFFF8FCFA, 0xFF3F7F6C},
            {0xFFFCF0EA, 0xFFFFF9F5, 0xFFD9533C},
            {0xFFFFFFFF, 0xFFFFFFFF, 0xFF17181C},
            {0xFF000000, 0xFF101014, 0xFFF2F2F5}
    };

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
        addPreview();

        addLabel("预置主题", "四套各配底雾、玻璃面与描边，切过去整页都变");
        String cur = Prefs.get(this).uiTheme();
        for (int i = 0; i < THEME_KEYS.length; i++) {
            final String key = THEME_KEYS[i];
            addOption(THEME_PALETTE[i], THEME_NAMES[i], THEME_DESC[i], key.equals(cur), () -> {
                if (key.equals(Prefs.get(this).uiTheme())) return;
                Prefs.get(this).setUiTheme(key);
                Prefs.get(this).setLastSkin(Skin.effective(this));
                // 纯白固定日间、纯黑固定夜间：布局里还有写死的墨色，不能让两套极端主题错配明暗
                AppCompatDelegate.setDefaultNightMode(
                        Skin.nightModeFor(key, Prefs.get(this).nightMode()));
                restart();
            });
        }

        // 按时间自动换主题：白天一套、晚上一套，到点由主界面重建时切换
        addLabel("按时间自动换主题", "到点自动切一套；开了以后手选的主题会被时段覆盖");
        boolean auto = Prefs.get(this).autoTheme();
        addOption(auto ? THEME_PALETTE[7] : null, auto ? "已开启" : "已关闭",
                auto ? "白天 " + Skin.themeName(Prefs.get(this).autoDayTheme())
                        + " · 夜间 " + Skin.themeName(Prefs.get(this).autoNightTheme())
                        : "点一下开始按时段换皮",
                auto, () -> {
                    Prefs.get(this).setAutoTheme(!auto);
                    Prefs.get(this).setLastSkin(Skin.effective(this));
                    restart();
                });
        if (auto) {
            addOption(THEME_PALETTE[0], "白天用：" + Skin.themeName(Prefs.get(this).autoDayTheme()),
                    Prefs.get(this).autoDayHour() + ":00 之后换成它", false, () -> pickAutoTheme(true));
            addOption(THEME_PALETTE[8], "夜间用：" + Skin.themeName(Prefs.get(this).autoNightTheme()),
                    Prefs.get(this).autoNightHour() + ":00 之后换成它", false, () -> pickAutoTheme(false));
            addOption(null, "切换时段：" + Prefs.get(this).autoDayHour() + ":00 — "
                            + Prefs.get(this).autoNightHour() + ":00",
                    "点一下换一档（早睡/标准/晚睡）", false, this::pickAutoHours);
        }

        boolean forced = Skin.forcesNight(cur);
        addLabel("夜间模式 / 日间模式", forced
                ? "当前主题自带明暗，切回其他主题后可以单独调"
                : "和博客一样有深色一套");
        if (!forced) {
            int mode = Prefs.get(this).nightMode();
            for (int i = 0; i < MODE_VALUES.length; i++) {
                final int v = MODE_VALUES[i];
                addOption(null, MODE_NAMES[i], MODE_DESC[i], v == mode, () -> {
                    Prefs.get(this).setNightMode(v);
                    AppCompatDelegate.setDefaultNightMode(v);
                    restart();
                });
            }
        }

    }

    /** 当前这套的原理样：卡片、标题、正文、主按钮、描边芯片，全部按主题属性取色。
     *  切主题前先在这儿看一眼实际成色，比背色号直观。 */
    private void addPreview() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        TextView eyebrow = new TextView(this);
        eyebrow.setText("当前主题 · 原理样");
        eyebrow.setTextSize(9.5f);
        eyebrow.setLetterSpacing(0.18f);
        eyebrow.setTextColor(Skin.inkFaint(this));
        card.addView(eyebrow);

        TextView title = new TextView(this);
        title.setText("升卿 · 博客管理器");
        title.setTextSize(15f);
        title.setTextColor(Skin.ink(this));
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, dp(5), 0, 0);
        card.addView(title);

        TextView body = new TextView(this);
        body.setText("纸墨与玻璃，按你现在这套配色走。");
        body.setTextSize(11.5f);
        body.setTextColor(Skin.inkSoft(this));
        body.setPadding(0, dp(4), 0, dp(11));
        card.addView(body);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView btn = new TextView(this);
        btn.setText("主按钮");
        btn.setTextSize(11.5f);
        btn.setTextColor(Skin.onBrand(this));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Skin.brand(this));
        bg.setCornerRadius(dp(11));
        btn.setBackground(bg);
        btn.setPadding(dp(15), dp(7), dp(15), dp(7));
        row.addView(btn);

        TextView chip = new TextView(this);
        chip.setText("描边");
        chip.setTextSize(11f);
        chip.setTextColor(Skin.inkSoft(this));
        GradientDrawable cg = new GradientDrawable();
        cg.setColor(Skin.surface(this));
        cg.setCornerRadius(dp(11));
        cg.setStroke(dp(1), Skin.line(this));
        chip.setBackground(cg);
        chip.setPadding(dp(13), dp(7), dp(13), dp(7));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(8);
        row.addView(chip, clp);

        card.addView(row);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(2);
        box.addView(card, lp);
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

    private void addOption(int[] palette, String title, String desc, boolean selected, Runnable onClick) {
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

        if (palette != null) {
            LinearLayout sw = new LinearLayout(this);
            sw.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.rightMargin = dp(11);
            for (int c : palette) {
                View chip = new View(this);
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(dp(5));
                g.setColor(c);
                g.setStroke(dp(1), 0x22000000);
                chip.setBackground(g);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(dp(13), dp(13));
                clp.rightMargin = dp(3);
                sw.addView(chip, clp);
            }
            card.addView(sw, slp);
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

    /** 白天或夜间那套主题：弹单选框，九套一起列。 */
    private void pickAutoTheme(boolean day) {
        String curKey = day ? Prefs.get(this).autoDayTheme() : Prefs.get(this).autoNightTheme();
        int sel = 0;
        for (int i = 0; i < THEME_KEYS.length; i++) {
            if (THEME_KEYS[i].equals(curKey)) sel = i;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(day ? "白天用哪套" : "夜间用哪套")
                .setSingleChoiceItems(THEME_NAMES, sel, (d, which) -> {
                    String key = THEME_KEYS[which];
                    if (day) Prefs.get(this).setAutoDayTheme(key);
                    else Prefs.get(this).setAutoNightTheme(key);
                    Prefs.get(this).setLastSkin(Skin.effective(this));
                    d.dismiss();
                    restart();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 时段三档：早睡 / 标准 / 晚睡。 */
    private void pickAutoHours() {
        final int[][] presets = {{6, 18}, {7, 19}, {8, 20}};
        final String[] names = {"6:00 — 18:00（早睡）", "7:00 — 19:00（标准）", "8:00 — 20:00（晚睡）"};
        int sel = 1;
        for (int i = 0; i < presets.length; i++) {
            if (presets[i][0] == Prefs.get(this).autoDayHour()
                    && presets[i][1] == Prefs.get(this).autoNightHour()) sel = i;
        }
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("几点换皮")
                .setSingleChoiceItems(names, sel, (d, which) -> {
                    Prefs.get(this).setAutoHours(presets[which][0], presets[which][1]);
                    Prefs.get(this).setLastSkin(Skin.effective(this));
                    d.dismiss();
                    restart();
                })
                .setNegativeButton("取消", null)
                .show();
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
