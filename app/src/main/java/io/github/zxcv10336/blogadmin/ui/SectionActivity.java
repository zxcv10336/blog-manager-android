package io.github.zxcv10336.blogadmin.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.Account;
import io.github.zxcv10336.blogadmin.BuildConfig;
import io.github.zxcv10336.blogadmin.BackendsActivity;
import io.github.zxcv10336.blogadmin.CommentsAdminActivity;
import io.github.zxcv10336.blogadmin.FontActivity;
import io.github.zxcv10336.blogadmin.FriendsActivity;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;
import io.github.zxcv10336.blogadmin.StyleActivity;
import io.github.zxcv10336.blogadmin.SubmissionsActivity;
import io.github.zxcv10336.blogadmin.DeployActivity;
import io.github.zxcv10336.blogadmin.NetDiag;
import io.github.zxcv10336.blogadmin.UpdateDialog;
import io.github.zxcv10336.blogadmin.UpdateManager;
import io.github.zxcv10336.blogadmin.UsersActivity;

/**
 * 「我的」的二级页：站点设置 / 博客管理 / 软件设置。
 * 每个二级页只放自己那一组选项，不再把三组挤在一个长列表里。
 */
public class SectionActivity extends BaseActivity {

    public static final String EXTRA = "section";
    public static final String SITE = "site";
    public static final String BLOG = "blog";
    public static final String APP = "app";

    private LinearLayout box;
    private String section = BLOG;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_section);

        section = getIntent().getStringExtra(EXTRA);
        if (section == null) section = BLOG;

        // 后台三档：博主看全部，编辑只看评论/投稿/读者账号，读者没有这一页
        if ((SITE.equals(section) || BLOG.equals(section)) && !Account.canModerate()) {
            android.widget.Toast.makeText(this, "没有后台权限", android.widget.Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.section_scroll));
        toolbar.setTitle(titleOf(section));
        toolbar.setNavigationOnClickListener(v -> finish());

        box = findViewById(R.id.section_box);
    }

    @Override
    protected void onResume() {
        super.onResume();
        paint();
    }

    private static String titleOf(String s) {
        if (SITE.equals(s)) return Account.isAdmin() ? "站点设置" : "站点管理";
        if (APP.equals(s)) return "软件设置";
        return "博客管理";
    }

    private void paint() {
        if (box == null) return;
        box.removeAllViews();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        box.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (SITE.equals(section)) {
            boolean boss = Account.canManageSite();
            // 博主：站点本身的一切；编辑：只有内容侧的三件事，后端/友链/部署不出现
            if (boss) {
                addRow(card, "后端与仪表盘", "CloudBase / Supabase / Worker + 计数，哪套停了一键换", v ->
                        startActivity(new Intent(this, BackendsActivity.class)), true);
            }
            addRow(card, "评论管理", boss ? "" : "删评论、置顶、拉黑与禁言", v ->
                    startActivity(new Intent(this, CommentsAdminActivity.class)), true);
            addRow(card, "投稿审核", boss ? "" : "读稿、通过或退回", v ->
                    startActivity(new Intent(this, SubmissionsActivity.class)), true);
            addRow(card, "注册用户", boss ? "" : "拉黑、禁言，改不了等级", v ->
                    startActivity(new Intent(this, UsersActivity.class)), true);
            if (boss) {
                addRow(card, "友链", "", v ->
                        startActivity(new Intent(this, FriendsActivity.class)), true);
                addRow(card, "部署与登录", "", v ->
                        startActivity(new Intent(this, DeployActivity.class)), true);
            }
            addRow(card, "网络诊断", "", v -> {
                // 点了立刻有反应：先弹「正在检测」，检测完把结果换进去
                final android.app.ProgressDialog pd = new android.app.ProgressDialog(this);
                pd.setMessage("正在检测 DNS、443 和 HTTPS…");
                pd.setCancelable(true);
                pd.show();
                NetDiag.run(this, report -> {
                    if (isFinishing() || isDestroyed()) return;
                    try { pd.dismiss(); } catch (Exception ignored) { }
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                            .setTitle("网络诊断")
                            .setMessage(report)
                            .setPositiveButton("好", null)
                            .show();
                });
            }, true);
            return;
        }

        if (APP.equals(section)) {
            addRow(card, "主题", "预置主题 · 夜间 / 日间模式", v ->
                    startActivity(new Intent(this, StyleActivity.class)), true);
            addRow(card, "字号调节", "整站文字放大缩小", v ->
                    startActivity(new Intent(this, FontActivity.class)), !Account.isAdmin());
            addRow(card, "检查更新", "当前版本 v" + BuildConfig.VERSION_NAME,
                    v -> checkUpdate(), true);
            addRow(card, "开源仓库", "源码与版本记录都在 GitHub 上", v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            android.net.Uri.parse(UpdateManager.REPO_URL)));
                } catch (Exception e) {
                    Toast.makeText(this, UpdateManager.REPO_URL, Toast.LENGTH_LONG).show();
                }
            }, false);
            return;
        }

        addRow(card, "评论管理", "审核、回复、置顶和删除", v ->
                startActivity(new Intent(this, CommentsAdminActivity.class)), true);
        addRow(card, "投稿审核", "看读者投来的稿子，一键上线", v ->
                startActivity(new Intent(this, SubmissionsActivity.class)), true);
        addRow(card, "注册用户", "看注册天数、设为博主、拉黑或删号", v ->
                startActivity(new Intent(this, UsersActivity.class)), true);
        addRow(card, "友链", "贴网址自动加，站上立刻出卡片", v ->
                startActivity(new Intent(this, FriendsActivity.class)), false);
    }


    private void checkUpdate() {
        AppDialog.sheet(SectionActivity.this, "检查更新", "正在问 GitHub 要最新版本…",
                new String[]{"知道了"}, -1, i -> {});
        UpdateManager.check(SectionActivity.this, new UpdateManager.CheckCallback() {
            @Override public void onUpdate(UpdateManager.Info info) {
                UpdateDialog.show(SectionActivity.this, info);
            }

            @Override public void onLatest() {
                Toast.makeText(SectionActivity.this, "已经是最新版 v" + BuildConfig.VERSION_NAME,
                        Toast.LENGTH_SHORT).show();
            }

            @Override public void onError(String message) {
                Toast.makeText(SectionActivity.this, "检查失败：" + message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private String githubDesc() {
        Prefs p = Prefs.get(this);
        if (p.token().isEmpty()) return "还没授权 · 发布和改稿前先授权一次";
        if (p.owner().isEmpty() || p.repo().isEmpty()) return "已授权 · 仓库还没识别";
        return "已授权 · " + p.owner() + "/" + p.repo();
    }

    private void askGithub() {
        GhLogin.start(this, new GhLogin.Done() {
            @Override public void ok(String token) {
                Toast.makeText(SectionActivity.this, "GitHub 已授权，可以发布和改稿了", Toast.LENGTH_SHORT).show();
                paint();
            }

            @Override public void fail(String message) {
                Toast.makeText(SectionActivity.this, message, Toast.LENGTH_LONG).show();
                paint();
            }
        });
    }

    private void addRow(LinearLayout card, String title, String desc, View.OnClickListener click, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_dm_row);
        row.setPadding(dp(16), dp(14), dp(14), dp(14));
        row.setOnClickListener(click);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14f);
        t.setTextColor(Skin.ink(this));
        col.addView(t);
        // 不再显示灰色说明小字，只保留主标题
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(17f);
        arrow.setTextColor(Skin.inkFaint(this));
        arrow.setPadding(dp(8), 0, dp(2), 0);
        row.addView(arrow);

        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(Skin.line(this));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.7f)));
            lp.leftMargin = dp(16);
            card.addView(line, lp);
        }
    }

    private int dp(float v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
