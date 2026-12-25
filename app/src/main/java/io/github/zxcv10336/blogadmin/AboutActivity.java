package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 关于：这个软件是什么、能干什么、去哪儿找我、源代码在哪。
 * 全部是从「我的 → 关于」进来的，不设分享、不带统计。
 */
public class AboutActivity extends BaseActivity {

    /**
     * 社交入口：{名称, 链接, 品牌色, 图标字符}。
     * 图标不做彩色位图，用「品牌色小方块 + 白色字符」，深浅主题下都不会糊。
     */
    private static final String[][] LINKS = {
            {"酷安", "https://www.coolapk.com/u/697912", "#0FAE6B", "酷"},
            {"微博", "https://weibo.com/u/7340282687", "#E6162D", "微"},
            {"小红书", "https://www.xiaohongshu.com/user/profile/5da824c70000000001007f1a", "#FF2E4D", "红"},
            {"B 站", "https://space.bilibili.com/1339203925", "#FB7299", "B"},
            {"抖音", "https://www.douyin.com/user/MS4wLjABAAAATDfxVpUxBYARJCy8fdHFWoQO3Ro69R_XDlYYWZ796l0Q6dRl3T5GdVQpxbrHfGYr", "#171823", "♪"},
            {"GitHub", "https://github.com/zxcv10336", "#24292E", "G"},
            {"邮箱", "mailto:1370773709@qq.com", "#3B6FE0", "@"}
    };

    private static final String SITE = "https://zxcv10336.github.io";
    private static final String REPO = "https://github.com/zxcv10336/blog-manager";

    public static void open(Context ctx) {
        ctx.startActivity(new Intent(ctx, AboutActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_section);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setTitle("关于");
        toolbar.setNavigationOnClickListener(v -> finish());

        LinearLayout box = findViewById(R.id.section_box);
        View scroll = findViewById(R.id.section_scroll);
        padBottom(scroll);

        addBrand(box);
        addIntro(box);
        addFeatures(box);
        addLinks(box);
        addFooter(box);
    }

    // ---------------------------------------------------------------- 顶部品牌

    private void addBrand(LinearLayout box) {
        LinearLayout card = card();

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        int s = dp(56);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(s, s);
        ilp.rightMargin = dp(14);
        icon.setLayoutParams(ilp);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setBackgroundResource(R.drawable.bg_round_icon);
        icon.setClipToOutline(true);
        head.addView(icon);

        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText("博客管理器");
        title.setTextSize(21f);
        title.setTypeface(typeface());
        title.setTextColor(Skin.ink(this));
        names.addView(title);

        TextView ver = new TextView(this);
        String code = BuildConfig.VERSION_NAME + "（" + BuildConfig.VERSION_CODE + "）";
        ver.setText(App.siteBase() == null || App.siteBase().isEmpty()
                ? "v" + code + " · 开源版"
                : "v" + code + " · 升卿");
        ver.setTextSize(11.5f);
        ver.setLetterSpacing(0.04f);
        ver.setTextColor(Skin.inkFaint(this));
        ver.setPadding(0, dp(4), 0, 0);
        names.addView(ver);

        head.addView(names);
        card.addView(head);

        TextView line = new TextView(this);
        line.setText("一个纯原生的博客客户端。不套网页，不做跳转，读完就走。");
        line.setTextSize(13f);
        line.setTextColor(Skin.inkSoft(this));
        line.setLineSpacing(dp(6), 1f);
        line.setPadding(0, dp(14), 0, 0);
        card.addView(line);

        box.addView(card);
    }

    // ---------------------------------------------------------------- 介绍

    private void addIntro(LinearLayout box) {
        para(box, "这是给我自己的博客写的手机端。站点是 Hexo，文章都在 GitHub 仓库里，"
                + "所以这个软件做的事很朴素：把仓库里的东西取下来，用原生的列表和排版给你看；"
                + "要写、要改、要发，也在这里直接做完，不用开电脑。");

        para(box, "不用 WebView 是有意的。网页套壳省事，但滚动、图片、返回键、深色模式、"
                + "字号这些细枝末节全都不受控。这里每一个页面都是原生写的，"
                + "为的就是在手机上看长文章不别扭。");

        para(box, "软件里没有广告、没有埋点、没有第三方统计。文章缓存在本机，"
                + "草稿存在本机，登录凭据也只存在本机。");
    }

    // ---------------------------------------------------------------- 能做什么

    private void addFeatures(LinearLayout box) {
        section(box, "能做这些");

        String[][] rows = {
                {"读", "文章列表按文集分组，原生排版，代码块、表格、图片都在"},
                {"写", "新建与修改文章，草稿自动保存，发布走 GitHub"},
                {"投稿", "没有账号也能交给博主审，通过了再上线"},
                {"审稿", "编辑与博主各自看到该看的稿子，退回要写理由"},
                {"说说", "短内容、图片、点赞与评论，和站点共用一套数据"},
                {"群聊私信", "站内群聊、单聊、语音消息"},
                {"阅读账本", "继续读、近七天时长、连续天数、12 周热力格"},
                {"离线", "存下来的正文没网也能读"},
                {"主题", "多套预设主题，整层换皮，深色浅色各自成对"},
                {"通知", "站内通知、角标与声音，新消息一进来就亮"}
        };
        LinearLayout card = card();
        for (int i = 0; i < rows.length; i++) {
            card.addView(featureRow(rows[i][0], rows[i][1], i == rows.length - 1));
        }
        box.addView(card);
    }

    private View featureRow(String tag, String desc, boolean last) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, dp(11), 0, dp(11));

        TextView t = new TextView(this);
        t.setText(tag);
        t.setTextSize(11.5f);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Skin.brand(this));
        t.setBackgroundResource(R.drawable.bg_chip_line);
        t.setPadding(dp(9), dp(3), dp(9), dp(3));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.rightMargin = dp(12);
        tlp.topMargin = dp(1);
        t.setLayoutParams(tlp);
        row.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(13f);
        d.setTextColor(Skin.inkSoft(this));
        d.setLineSpacing(dp(5), 1f);
        d.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(d);

        if (last) return row;

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row);
        View line = new View(this);
        line.setBackgroundColor(Skin.line(this));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        llp.leftMargin = dp(46);
        line.setLayoutParams(llp);
        wrap.addView(line);
        return wrap;
    }

    // ---------------------------------------------------------------- 找到我

    private void addLinks(LinearLayout box) {
        section(box, "找到我");

        LinearLayout card = card();

        TextView hint = new TextView(this);
        hint.setText("软件的事、文章的事、想让我写点什么，都可以在下面任意一处找到我。");
        hint.setTextSize(12.5f);
        hint.setTextColor(Skin.inkFaint(this));
        hint.setLineSpacing(dp(5), 1f);
        card.addView(hint);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, dp(12), 0, 0);
        card.addView(wrap);

        LinearLayout line = null;
        int per = 3;
        for (int i = 0; i < LINKS.length; i++) {
            if (i % per == 0) {
                line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = dp(8);
                line.setLayoutParams(lp);
                wrap.addView(line);
            }
            View chip = chip(LINKS[i][0], LINKS[i][1], LINKS[i][2], LINKS[i][3]);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            clp.rightMargin = (i % per == per - 1 || i == LINKS.length - 1) ? 0 : dp(8);
            chip.setLayoutParams(clp);
            line.addView(chip);
        }

        addDivider(card);

        card.addView(linkRow("站点", "zxcv10336.github.io", SITE, true));
        card.addView(linkRow("源代码", "MIT 协议，都在 GitHub", REPO, true));
        card.addView(linkRow("使用手册", "从进软件到发稿、审稿", "app://manual", true));
        card.addView(linkRow("隐私说明", "哪些数据在本地、哪些会上传", "app://privacy", false));

        box.addView(card);
    }

    private View chip(final String label, final String url, String hex, String symbol) {
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        pill.setBackgroundResource(R.drawable.bg_glass_btn_outline);
        pill.setPadding(dp(9), dp(8), dp(9), dp(8));

        int brand;
        try {
            brand = android.graphics.Color.parseColor(hex);
        } catch (Exception e) {
            brand = Skin.brand(this);
        }

        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        bg.setColor(brand);
        bg.setCornerRadius(dp(5));
        // 抖音、GitHub 这类近黑底在纯黑主题里会和背景黏在一起，描一道极淡的边分开
        bg.setStroke(Math.max(1, dp(1) / 2), Skin.alpha(Skin.ink(this), 0.16f));

        TextView ic = new TextView(this);
        ic.setText(symbol);
        ic.setTextSize(symbol.length() > 1 ? 8.5f : 10f);
        ic.setGravity(Gravity.CENTER);
        ic.setTextColor(0xFFFFFFFF);
        ic.setBackground(bg);
        int s = dp(19);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(s, s);
        ilp.rightMargin = dp(6);
        ic.setLayoutParams(ilp);
        pill.addView(ic);

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(12.5f);
        t.setTextColor(Skin.ink(this));
        t.setMaxLines(1);
        t.setIncludeFontPadding(false);
        pill.addView(t);

        pill.setOnClickListener(v -> openUrl(url));
        return pill;
    }

    private View linkRow(String title, String desc, final String target, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(12), 0, dp(12));
        row.setBackgroundResource(selectable());

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(13.5f);
        t.setTextColor(Skin.ink(this));
        texts.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(11f);
        d.setTextColor(Skin.inkFaint(this));
        d.setPadding(0, dp(3), 0, 0);
        texts.addView(d);
        row.addView(texts);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(18f);
        arrow.setTextColor(Skin.inkFaint(this));
        row.addView(arrow);

        row.setOnClickListener(v -> {
            if ("app://manual".equals(target)) {
                ManualActivity.open(this, false);
            } else if ("app://privacy".equals(target)) {
                startActivity(new Intent(this, PrivacyActivity.class));
            } else {
                openUrl(target);
            }
        });

        if (!divider) return row;

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.addView(row);
        View line = new View(this);
        line.setBackgroundColor(Skin.line(this));
        line.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        wrap.addView(line);
        return wrap;
    }

    // ---------------------------------------------------------------- 页脚

    private void addFooter(LinearLayout box) {
        TextView foot = new TextView(this);
        foot.setText("© 2026 升卿　·　本软件以 MIT 协议开源\n数据都在你自己的手机和你的博客上");
        foot.setTextSize(11f);
        foot.setGravity(Gravity.CENTER);
        foot.setTextColor(Skin.inkFaint(this));
        foot.setLineSpacing(dp(6), 1f);
        foot.setPadding(0, dp(26), 0, dp(10));
        box.addView(foot);
    }

    // ---------------------------------------------------------------- 小工具

    private void para(LinearLayout box, String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13.5f);
        t.setLineSpacing(dp(8), 1f);
        t.setTextColor(Skin.inkSoft(this));
        t.setPadding(0, dp(12), 0, 0);
        box.addView(t);
    }

    private void section(LinearLayout box, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(10.5f);
        t.setLetterSpacing(0.16f);
        t.setTypeface(t.getTypeface(), Typeface.BOLD);
        t.setTextColor(Skin.inkFaint(this));
        t.setPadding(0, dp(26), 0, dp(9));
        box.addView(t);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_glass_card);
        c.setPadding(dp(18), dp(18), dp(18), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        return c;
    }

    private void addDivider(LinearLayout card) {
        View line = new View(this);
        line.setBackgroundColor(Skin.line(this));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(14);
        lp.bottomMargin = dp(2);
        line.setLayoutParams(lp);
        card.addView(line);
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "这台机器上没有能打开它的应用", Toast.LENGTH_SHORT).show();
        }
    }

    private Typeface typeface() {
        try {
            Typeface t = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.long_cang);
            return t == null ? Typeface.DEFAULT : t;
        } catch (Exception e) {
            return Typeface.DEFAULT;
        }
    }

    private int selectable() {
        android.util.TypedValue tv = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
