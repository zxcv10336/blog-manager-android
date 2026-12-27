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
import io.github.zxcv10336.blogadmin.Badge;
import io.github.zxcv10336.blogadmin.BuildConfig;
import io.github.zxcv10336.blogadmin.Cache;
import io.github.zxcv10336.blogadmin.CallService;
import io.github.zxcv10336.blogadmin.BackendsActivity;
import io.github.zxcv10336.blogadmin.CommentsAdminActivity;
import io.github.zxcv10336.blogadmin.Crash;
import io.github.zxcv10336.blogadmin.Soft;
import io.github.zxcv10336.blogadmin.FontActivity;
import io.github.zxcv10336.blogadmin.Fonts;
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

    /** 「崩溃日志」那一行右边的摘要，清空之后要就地把文字换掉 */
    private TextView crashValue;
    /** 「运行日志」那一行右边的摘要 */
    private TextView softValue;
    private TextView srcValue;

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

        if (SITE.equals(section)) {
            boolean boss = Account.canManageSite();
            // 站点本身就是三件事：内容、社区、运维。按这个顺序排，找东西不用来回翻
            LinearLayout content = addGroup("内容");
            if (boss) {
                addRow(content, "文章管理", "", v ->
                        startActivity(new Intent(this, io.github.zxcv10336.blogadmin.PostManageActivity.class)), true);
            }
            addRow(content, "说说管理", "", v ->
                    startActivity(new Intent(this, io.github.zxcv10336.blogadmin.MomentManageActivity.class)), true);
            addRow(content, "评论管理", "", v ->
                    startActivity(new Intent(this, CommentsAdminActivity.class)), true);
            // 审稿是博主的活：后端 submitreview 也硬校验 admin，这里先不给出入口
            if (boss) {
                addRow(content, "投稿审核", "", v ->
                        startActivity(new Intent(this, SubmissionsActivity.class)), true);
            }
            addRow(content, "写稿投稿", "编辑与读者都能写，交博主审", v ->
                    startActivity(new Intent(this, io.github.zxcv10336.blogadmin.SubmitActivity.class)), false);

            LinearLayout community = addGroup("社区");
            addRow(community, "注册用户", "", v ->
                    startActivity(new Intent(this, UsersActivity.class)), boss);
            if (boss) {
                addRow(community, "友链", "", v ->
                        startActivity(new Intent(this, FriendsActivity.class)), false);
            }

            if (boss) {
                LinearLayout ops = addGroup("运维");
                addRow(ops, "后端与仪表盘", backendNow(), v ->
                        startActivity(new Intent(this, BackendsActivity.class)), true);
                addRow(ops, "GitHub 控制台", "", v ->
                        startActivity(new Intent(this, DeployActivity.class)), false);
            }
            return;
        }

        if (APP.equals(section)) {
            paintApp();
            return;
        }

        LinearLayout content = addGroup("内容");
        addRow(content, "评论管理", "", v ->
                startActivity(new Intent(this, CommentsAdminActivity.class)), true);
        addRow(content, "投稿审核", "", v ->
                startActivity(new Intent(this, SubmissionsActivity.class)), false);
        LinearLayout community = addGroup("社区");
        addRow(community, "注册用户", "", v ->
                startActivity(new Intent(this, UsersActivity.class)), true);
        addRow(community, "友链", "", v ->
                startActivity(new Intent(this, FriendsActivity.class)), false);
    }

    /** 软件设置：外观、数据、隐私网络、关于四组，右边直接写当前值。 */
    private void paintApp() {
        Prefs p = Prefs.get(this);

        LinearLayout look = addGroup("外观与阅读");
        addRow(look, "主题", themeNow(), v ->
                startActivity(new Intent(this, StyleActivity.class)), true);
        addRow(look, "字号", Math.round(p.fontScale() * 100) + "%", v ->
                startActivity(new Intent(this, FontActivity.class)), false);
        // 包里自带三款中文字体，任何机型笔画都一致；不想要就走手机自己的字
        addSwitchRow(look, "使用系统字体", Fonts.useSystem(this), on -> {
            Prefs.get(this).setFontMode(on ? Fonts.MODE_SYSTEM : Fonts.MODE_BUILTIN);
            toast(on ? "已切到系统字体，重启后全部生效" : "已用内置字体，重启后全部生效");
            recreate();
        });

        LinearLayout data = addGroup("数据与存储");
        addRow(data, "下载管理", countOf(p.downloads(), "个文件"), v ->
                startActivity(new Intent(this, io.github.zxcv10336.blogadmin.DownloadsActivity.class)), true);
        addRow(data, "阅读足迹", countOf(p.readHistory(), "篇"), v ->
                startActivity(new Intent(this, io.github.zxcv10336.blogadmin.HistoryActivity.class)), true);
        addRow(data, "离线文章", countOfOffline(), v ->
                startActivity(new Intent(this, io.github.zxcv10336.blogadmin.OfflineActivity.class)), true);
        addRow(data, "清理缓存", cacheNow(), v -> clearCache(), false);

        LinearLayout call = addGroup("通知与通话");
        addSwitchRow(call, "胶囊提示音与振动", p.ambientAlert(), on -> {
            p.setAmbientAlert(on);
            Toast.makeText(this, on ? "已开启：首页胶囊来新消息会响一声、振一下"
                    : "已关闭：只有画面上的脉冲，不出声", Toast.LENGTH_SHORT).show();
        });
        addSwitchRow(call, "桌面图标角标", p.badge(), on -> {
            p.saveBadge(on);
            Badge.refresh(this);
            Toast.makeText(this, on
                    ? "已开启：桌面图标右上角显示未读数（能不能显示取决于桌面，小米、华为、OPPO、vivo 一般支持）"
                    : "已关闭：桌面不再显示未读数字", Toast.LENGTH_LONG).show();
        });
        addSwitchRow(call, "后台收语音来电", p.callRing(), on -> {
            p.setCallRing(on);
            if (on) {
                CallService.start(this);
                Toast.makeText(this, "已开启：退到后台也能接到电话，通知栏会挂一条「语音来电待命中」",
                        Toast.LENGTH_LONG).show();
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    android.app.NotificationManager nm =
                            (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null && !nm.canUseFullScreenIntent()) {
                        Toast.makeText(this, "系统没给全屏来电权限，来电会以横幅通知出现，点开照样能接",
                                Toast.LENGTH_LONG).show();
                    }
                }
            } else {
                CallService.stop(this);
                CallService.cancelFgNotice(this);
                Toast.makeText(this, "已关闭：通知栏那条已撤掉，之后只有 App 开着才能接到电话",
                        Toast.LENGTH_LONG).show();
            }
        });

        LinearLayout privacy = addGroup("隐私与网络");
        addRow(privacy, "隐私设置", "", v ->
                startActivity(new Intent(this, io.github.zxcv10336.blogadmin.PrivacyActivity.class)), true);
        addRow(privacy, "网络诊断", "DNS · 443 · HTTPS", v -> netDiag(), false);

        LinearLayout about = addGroup("关于");
        addRow(about, "检查更新", updateNow(), v -> checkUpdate(), true);
        crashValue = addRow(about, "崩溃日志", Crash.summary(this), v -> showCrash(), true);
        softValue = addRow(about, "运行日志", Soft.summary(this), v -> showSoft(), true);
        srcValue = addRow(about, "更新线路", UpdateManager.sourceLabel(Prefs.get(this).updateSource()),
                v -> resetUpdateSource(), true);
        addRow(about, "开源仓库", "", v -> openRepo(), false);
    }

    /** 主题那一行右边写清楚现在用的是哪套色 + 哪种明暗。 */
    private String themeNow() {
        // 显示"现在实际生效"的那套：开了按时段自动换皮，这里也就跟着变
        String key = Skin.effective(this);
        boolean auto = Prefs.get(this).autoTheme();
        String name = Skin.themeName(key) + (auto ? " · 自动" : "");
        int mode = Skin.nightModeFor(key, Prefs.get(this).nightMode());
        String m = mode == android.content.res.Configuration.UI_MODE_NIGHT_YES ? "夜间"
                : mode == android.content.res.Configuration.UI_MODE_NIGHT_NO ? "日间" : "跟随系统";
        return name + " · " + m;
    }

    /** 当前用的哪套后端，写在行右边，不用点进去才知道。 */
    private String backendNow() {
        io.github.zxcv10336.blogadmin.Backends.B b = io.github.zxcv10336.blogadmin.Backends.active(this);
        return b == null ? "未配置" : b.name;
    }

    private String countOf(String json, String unit) {
        int n = 0;
        try {
            org.json.JSONArray arr = new org.json.JSONArray(json == null || json.trim().isEmpty() ? "[]" : json);
            n = arr.length();
        } catch (Exception ignored) {
        }
        return n == 0 ? "暂无" : n + unit;
    }

    /** 缓存那行要能看出大头在哪：正文缓存和图片缓存分开写，不然"清了几兆"等于没说。 */
    private String cacheNow() {
        long all = Cache.size();
        long pics = io.github.zxcv10336.blogadmin.ui.Pics.diskSize();
        if (all <= 0) return "0 B";
        if (pics <= 0) return Cache.sizeText(all);
        return Cache.sizeText(all) + " · 图片 " + Cache.sizeText(pics);
    }

    private void clearCache() {
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("清理缓存")
                .setMessage("会删掉本地缓存的正文、私信，以及图片磁盘缓存，共占 "
                        + Cache.sizeText(Cache.size()) + "。\n\n"
                        + "不影响登录状态、阅读足迹和已下载的文件。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清理", (d, w) -> {
                    long before = Cache.size();
                    Cache.clearAll();
                    Toast.makeText(this, "已清理 " + Cache.sizeText(before), Toast.LENGTH_SHORT).show();
                    paint();
                })
                .show();
    }

    private void netDiag() {
        // 点击立刻给反馈：自绘弹层（ProgressDialog 在部分 ROM 上根本不显示，点了像没反应）
        final android.app.Dialog wait = AppDialog.sheet(this, "网络诊断",
                "正在检测 DNS、443 与 HTTPS…", new String[]{"取消"}, -1, i -> {});
        NetDiag.run(this, report -> {
            if (isFinishing() || isDestroyed()) return;
            try { wait.dismiss(); } catch (Exception ignored) { }
            AppDialog.sheet(this, "网络诊断", report, new String[]{"好"}, -1, i -> {});
        });
    }

    private void openRepo() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(UpdateManager.REPO_URL)));
        } catch (Exception e) {
            Toast.makeText(this, UpdateManager.REPO_URL, Toast.LENGTH_LONG).show();
        }
    }

    /** 离线那本册子有几篇，设置页上顺手给个数。 */
    private String countOfOffline() {
        int n = io.github.zxcv10336.blogadmin.Offline.list(this).size();
        return n == 0 ? "还没存" : n + " 篇";
    }

    /** 一组设置：小标题 + 一张玻璃卡，返回这张卡让 addRow 往里塞。 */
    private LinearLayout addGroup(String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(11.5f);
        t.setTextColor(Skin.inkFaint(this));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.leftMargin = dp(8);
        tp.topMargin = dp(16);
        tp.bottomMargin = dp(7);
        box.addView(t, tp);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        box.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    /** 带开关的一行：左边标题，右边自绘开关，整行都能点。 */
    private void addSwitchRow(LinearLayout card, String title, boolean checked,
                              java.util.function.Consumer<Boolean> onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_dm_row);
        row.setPadding(dp(16), dp(12), dp(14), dp(12));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14f);
        t.setTextColor(Skin.ink(this));
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        io.github.zxcv10336.blogadmin.Toggle sw = new io.github.zxcv10336.blogadmin.Toggle(this);
        sw.setChecked(checked);
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        sw.setOnCheckedChangeListener((b, on) -> onChange.accept(on));

        card.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void toast(String t) {
        android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_SHORT).show();
    }

    /**
     * 「检查更新」右边那行字要说清三件事：本机装的哪版、上次查到的远端是哪版、什么时候查的。
     * 老版本只写本机版本，看着像"停留在旧版"分不清是没更新还是没查过。
     */
    private String updateNow() {
        String local = BuildConfig.VERSION_NAME;
        String remote = UpdateManager.remoteVersion(this);
        String line = "本机 v" + local;
        if (remote.isEmpty()) return line + " · 还没查过远端";
        boolean newer = UpdateManager.isNewer(remote, local);
        long when = UpdateManager.remoteWhen(this);
        String t = when <= 0 ? "" : new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                .format(new java.util.Date(when));
        line = newer ? "可更新到 v" + remote : "本机 v" + local + "（远端 v" + remote + "）";
        if (!t.isEmpty()) line += " · " + t;
        return line;
    }

    /** 上次跑通的线路会优先复用；它要是哪天变慢或挂了，点这一行就清掉，下次重新测速。 */
    private void resetUpdateSource() {
        String now = UpdateManager.sourceLabel(Prefs.get(this).updateSource());
        Prefs.get(this).saveUpdateSource("");
        if (srcValue != null) srcValue.setText(UpdateManager.sourceLabel(""));
        Toast.makeText(this, "已清掉上次的线路（" + now + "），下次更新重新挑最快的",
                Toast.LENGTH_SHORT).show();
    }

    private void checkUpdate() {
        AppDialog.sheet(SectionActivity.this, "检查更新", "正在问 GitHub 要最新版本…",
                new String[]{"知道了"}, -1, i -> {});
        UpdateManager.check(SectionActivity.this, new UpdateManager.CheckCallback() {
            @Override public void onUpdate(UpdateManager.Info info) {
                UpdateDialog.show(SectionActivity.this, info);
            }

            @Override public void onLatest() {
                toast("已经是最新版 v" + BuildConfig.VERSION_NAME);
                paint();
            }

            @Override public void onError(String message) {
                toast("检查失败：" + message);
                paint();
            }
        });
    }

private TextView addRow(LinearLayout card, String title, String value, View.OnClickListener click, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_dm_row);
        row.setPadding(dp(16), dp(14), dp(14), dp(14));
        row.setClickable(true);
        row.setFocusable(true);
        android.util.TypedValue tv = new android.util.TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setForeground(androidx.core.content.ContextCompat.getDrawable(this, tv.resourceId));
        }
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

        // 右边先写当前值（现在用的主题、占用多少、版本号），再看箭头
        TextView nowView = null;
        if (value != null && !value.isEmpty()) {
            TextView now = new TextView(this);
            nowView = now;
            now.setText(value);
            now.setTextSize(11.5f);
            now.setTextColor(Skin.inkFaint(this));
            now.setMaxLines(1);
            now.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(now);
        }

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
        return nowView;
    }

    /** 崩溃现场：看全文、复制、清空。这里不做花哨排版，能看清堆栈最要紧。 */
    private void showCrash() {
        final String text = Crash.text(this);
        if (text == null || text.isEmpty()) {
            Toast.makeText(this, "还没有崩溃记录，最近没崩过", Toast.LENGTH_SHORT).show();
            return;
        }
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle("最近一次崩溃（共 " + Crash.count(this) + " 份）")
                .setMessage(text)
                .setPositiveButton("复制", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    String tail = Soft.tail(this, 60);
                    String all = text + (tail.isEmpty() ? ""
                            : "\n\n===== 崩溃前的运行记录 =====\n" + tail);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", all));
                    }
                    Toast.makeText(this, "已复制（含运行记录），可以直接贴给我看", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("清空", (d, w) -> {
                    Crash.clear(this);
                    if (crashValue != null) crashValue.setText("暂无记录");
                    Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("关闭", null)
                .create();
        dlg.show();
    }

    /** 运行日志：网络超时、图片解码失败这类软错误的现场，复制比截图准。 */
    private void showSoft() {
        final String text = Soft.text(this);
        if (text == null || text.trim().isEmpty()) {
            Toast.makeText(this, "还没有运行记录，最近没出过软错误", Toast.LENGTH_SHORT).show();
            return;
        }
        android.app.AlertDialog dlg = new android.app.AlertDialog.Builder(this)
                .setTitle("运行日志（最近 " + Math.min(320, text.split("\n").length) + " 条）")
                .setMessage(text)
                .setPositiveButton("复制", (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("runtime", text));
                    }
                    Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton("清空", (d, w) -> {
                    Soft.clear(this);
                    if (softValue != null) softValue.setText("暂无记录");
                    Toast.makeText(this, "已清空", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("关闭", null)
                .create();
        dlg.show();
    }

    private int dp(float v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
