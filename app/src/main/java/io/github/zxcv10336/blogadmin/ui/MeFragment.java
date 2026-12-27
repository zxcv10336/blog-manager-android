package io.github.zxcv10336.blogadmin.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import android.widget.CompoundButton;
import androidx.fragment.app.Fragment;

import io.github.zxcv10336.blogadmin.Account;
import io.github.zxcv10336.blogadmin.BuildConfig;
import io.github.zxcv10336.blogadmin.DeployActivity;
import io.github.zxcv10336.blogadmin.EditActivity;
import io.github.zxcv10336.blogadmin.PostManageActivity;
import io.github.zxcv10336.blogadmin.SubmissionsActivity;
import io.github.zxcv10336.blogadmin.DownloadsActivity;
import io.github.zxcv10336.blogadmin.GuideActivity;
import io.github.zxcv10336.blogadmin.LoginActivity;
import io.github.zxcv10336.blogadmin.MainActivity;
import io.github.zxcv10336.blogadmin.MyCommentsActivity;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.ProfileActivity;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;
import io.github.zxcv10336.blogadmin.SubmitActivity;
import io.github.zxcv10336.blogadmin.UpdateDialog;
import io.github.zxcv10336.blogadmin.UpdateManager;

/**
 * 我的。自用版按「站点设置 / 软件设置 / 投稿」分组；
 * 读者版只有「评论 / 软件设置 / 检查更新」，底栏消息仍是阅后即消失的那一列。
 */
public class MeFragment extends Fragment {

    private TextView av;
    private TextView name;
    private TextView sub;
    private TextView bio;
    private TextView loginBtn;
    private TextView registerBtn;
    private View actions;
    private CompoundButton viewSwitch;
    private View viewBox;
    /** 程序里回填开关状态时，别让它反过来再保存一次 */
    private boolean syncing;
    private TextView viewDesc;
    private LinearLayout rows;
    /** 待处理三行的右侧读数：投稿待审、编辑器草稿、上次部署 */
    private TextView todoSubmit;
    private TextView todoDraft;
    private TextView todoDeploy;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_me, container, false);
        av = root.findViewById(R.id.me_av);
        name = root.findViewById(R.id.me_name);
        sub = root.findViewById(R.id.me_sub);
        bio = root.findViewById(R.id.me_bio);
        loginBtn = root.findViewById(R.id.me_login);
        registerBtn = root.findViewById(R.id.me_register);
        actions = root.findViewById(R.id.me_actions);
        viewSwitch = root.findViewById(R.id.me_view_switch);
        viewBox = root.findViewById(R.id.me_view_box);
        viewDesc = root.findViewById(R.id.me_view_desc);
        rows = root.findViewById(R.id.me_rows);

        loginBtn.setOnClickListener(v -> auth(false));
        registerBtn.setOnClickListener(v -> auth(true));
        root.findViewById(R.id.me_profile).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ProfileActivity.class)));
        root.findViewById(R.id.me_password).setOnClickListener(v -> changePassword());
        root.findViewById(R.id.me_logout).setOnClickListener(v ->
                AppDialog.confirm(requireContext(), "退出登录？", "退出后评论会变成匿名身份。", "退出", true, () -> {
                    Account.logout(requireContext());
                    paint();
                    if (requireActivity() instanceof MainActivity) {
                        ((MainActivity) requireActivity()).refreshRoleUi();
                        ((MainActivity) requireActivity()).refreshDmBadge();
                    }
                }));

        viewSwitch.setOnCheckedChangeListener((b, on) -> {
            if (syncing) return;
            Prefs.get(requireContext()).setReaderMode(on);
            paintViewMode();
            paintRows();
            if (requireActivity() instanceof MainActivity) {
                ((MainActivity) requireActivity()).onViewModeChanged();
            }
            Toast.makeText(requireContext(), on ? "已切到读者视角" : "已切回博主视角",
                    Toast.LENGTH_SHORT).show();
        });
        if (viewBox != null) {
            viewBox.setOnClickListener(v -> {
                if (viewSwitch.isEnabled()) viewSwitch.toggle();
            });
        }

        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        Account.init(requireContext());
        paint();
    }

    private void paint() {
        if (name == null) return;
        boolean in = Account.loggedIn();
        if (in) {
            Av.bind(av, Account.name(), Account.avatar(), 19f, Account.role());
            name.setText(Account.roleLabel().isEmpty()
                    ? Account.name() : Account.name() + " · " + Account.roleLabel());
            sub.setText(Account.email());
            String b = Account.bio();
            bio.setVisibility(b == null || b.isEmpty() ? View.GONE : View.VISIBLE);
            bio.setText(b);
        } else {
            av.setText("未");
            av.setBackgroundResource(R.drawable.bg_avatar);
            name.setText("还没登录");
            sub.setText("用博客注册的账号登录，评论和私信都带身份");
            bio.setVisibility(View.GONE);
        }
        loginBtn.setVisibility(in ? View.GONE : View.VISIBLE);
        registerBtn.setVisibility(in ? View.GONE : View.VISIBLE);
        actions.setVisibility(in ? View.VISIBLE : View.GONE);
        syncing = true;
        viewSwitch.setChecked(Prefs.get(requireContext()).readerMode());
        syncing = false;
        paintViewMode();
        paintRows();
    }

    private void paintViewMode() {
        boolean reader = Prefs.get(requireContext()).readerMode();
        // 只有博主账号能切视角；普通账号默认就是读者端
        // 博主和编辑都能切视角；普通读者本来就是读者端，不给这个开关
        boolean canSwitch = Account.canModerate();
        if (viewBox != null) viewBox.setVisibility(canSwitch ? View.VISIBLE : View.GONE);
        if (viewSwitch != null) {
            viewSwitch.setEnabled(canSwitch);
            viewSwitch.setClickable(canSwitch);
        }
        if (!canSwitch) return;
        if (reader) {
            viewDesc.setText("读者视角：管理与审稿收起，只留阅读、评论和投稿");
        } else if (Account.isAdmin()) {
            viewDesc.setText("博主视角：可管评论、置顶、删除、发私信");
        } else {
            viewDesc.setText("编辑视角：可管评论与读者账号，写稿走投稿、审稿归博主");
        }
    }

    /** 我的只留三行：站点设置 / 博客管理 / 软件设置，具体选项进二级页。 */
    private void paintRows() {
        if (rows == null) return;
        rows.removeAllViews();
        // 行是整批重建的，旧读数引用必须丢掉，否则异步结果会写进已经不在树上的 TextView
        todoSubmit = null;
        todoDraft = null;
        todoDeploy = null;
        boolean reader = Prefs.get(requireContext()).readerMode();
        boolean admin = Account.isAdmin();
        boolean editor = Account.isEditor();

        if (admin && !reader) {
            // 先给读数，再给入口：不点进二级页也知道有没有活要干
            addSection("要处理的事");
            todoSubmit = addRowValue("待审投稿", "…", v ->
                    startActivity(new Intent(requireContext(), SubmissionsActivity.class)), true);
            todoDraft = addRowValue("未提交的改动", "…", v -> openDrafts(), true);
            todoDeploy = addRowValue("上次部署", "…", v ->
                    startActivity(new Intent(requireContext(), DeployActivity.class)), false);
            refreshTodo();

            addSection("管理");
            addRow("站点设置", "", v ->
                    openSection(SectionActivity.SITE), true);
            addRow("软件设置", "主题、字号、缓存、隐私与更新", v ->
                    openSection(SectionActivity.APP), false);
            addGuideRows();
            return;
        }

        if (editor && !reader) {
            // 编辑只开放审稿、评论管理（含拉黑禁言）与写文章，账号库和站点设置不给
            addSection("编辑后台");
            // 编辑的站点管理里只剩评论侧与读者账号：审稿是博主的活，后端/友链/部署一样不给
            addRow("站点管理", "评论管理、读者账号（审稿只归博主）", v ->
                    openSection(SectionActivity.SITE), true);
            addSection("我的");
            addRow("我的主页", "自己发的说说都在这里，可以删", v -> openMyPage(), false);
            addRow("我的群聊", "建房、拉人、群里的消息都在这里", v ->
                    io.github.zxcv10336.blogadmin.GroupListActivity.open(requireContext()), false);
            addSection("投稿");
            addRow("写稿投稿", "编辑写稿也走投稿，交博主审核", v ->
                    startActivity(new Intent(requireContext(), SubmitActivity.class)), false);
            addSection("外观");
            addRow("软件设置", "主题、字号、缓存、隐私与更新", v ->
                    openSection(SectionActivity.APP), false);
            addGuideRows();
            return;
        }

        if (admin) {
            // 博主切到读者视角：投稿出现，管理入口收起
            addSection("读者");
            addRow("我的主页", "自己发的说说都在这里，可以删", v -> openMyPage(), true);
            addRow("离线文章", "自己存下来的正文，没网也能读", v ->
                startActivity(new Intent(requireContext(), io.github.zxcv10336.blogadmin.OfflineActivity.class)), false);
            addRow("阅读账本", "继续读的篇目 + 近七天时长、连续天数、12 周热力格", v ->
                startActivity(new Intent(requireContext(), io.github.zxcv10336.blogadmin.ReadTrailActivity.class)), false);
            addRow("我的群聊", "建房、拉人、群里的消息都在这里", v ->
                    io.github.zxcv10336.blogadmin.GroupListActivity.open(requireContext()), false);
            addRow("评论", "收到的回复（含历史）和发出去的评论", v ->
                    startActivity(new Intent(requireContext(), MyCommentsActivity.class)), true);
            addSection("投稿");
            addRow("写稿投稿", "写好交博主审核，不用 GitHub", v ->
                    startActivity(new Intent(requireContext(), SubmitActivity.class)), false);
            addSection("外观");
            addRow("软件设置", "主题、字号、缓存、隐私与更新", v ->
                    openSection(SectionActivity.APP), false);
            addGuideRows();
            return;
        }

        addSection("我的");
        addRow("我的主页", "自己发的说说都在这里，可以删", v -> openMyPage(), true);
            addRow("离线文章", "自己存下来的正文，没网也能读", v ->
                startActivity(new Intent(requireContext(), io.github.zxcv10336.blogadmin.OfflineActivity.class)), false);
            addRow("阅读账本", "继续读的篇目 + 近七天时长、连续天数、12 周热力格", v ->
                startActivity(new Intent(requireContext(), io.github.zxcv10336.blogadmin.ReadTrailActivity.class)), false);
        addRow("我的群聊", "建房、拉人、群里的消息都在这里", v ->
                io.github.zxcv10336.blogadmin.GroupListActivity.open(requireContext()), false);
        addRow("评论", "收到的回复（含历史）和发出去的评论", v ->
                startActivity(new Intent(requireContext(), MyCommentsActivity.class)), false);
        addSection("投稿");
        addRow("写稿投稿", "写好交博主审核，通过后上线，不用 GitHub", v ->
                startActivity(new Intent(requireContext(), SubmitActivity.class)), false);
        addSection("外观");
        addRow("软件设置", "主题、字号、缓存、隐私与更新", v ->
                openSection(SectionActivity.APP), false);
        addGuideRows();
    }

    /** 「我的」里的须知入口：按身份给对应的那份，博主三份都能翻。 */
    private void addGuideRows() {
        addSection("须知");
        addRow("使用手册", "从进软件到发说说、投稿、审稿、网页端加友链", v ->
                io.github.zxcv10336.blogadmin.ManualActivity.open(requireContext(), false), true);
        if (Account.isAdmin()) {
            addRow("告博主书", "用法、审核安全边界、出事了怎么办", v ->
                    GuideActivity.open(requireContext(), "admin", false), true);
            addRow("告编辑书", "编辑能做什么、不能做什么，可转给编辑", v ->
                    GuideActivity.open(requireContext(), "editor", false), true);
            addRow("告读者书", "欢迎与软件用法，可转给新读者", v ->
                    GuideActivity.open(requireContext(), "reader", false), false);
        } else if (Account.isEditor()) {
            addRow("告编辑书", "你的权限、审稿责任与安全红线", v ->
                    GuideActivity.open(requireContext(), "editor", false), true);
            addRow("告读者书", "欢迎与软件用法", v ->
                    GuideActivity.open(requireContext(), "reader", false), false);
        } else {
            addRow("告读者书", "欢迎、用法与社区约定", v ->
                    GuideActivity.open(requireContext(), "reader", false), false);
        }
        addSection("关于");
        addRow("关于本软件", "是什么、能做哪些、找到我、源代码", v ->
                io.github.zxcv10336.blogadmin.AboutActivity.open(requireContext()), false);
    }

    private void openMyPage() {
        if (!Account.loggedIn() || Account.uid().isEmpty()) {
            Toast.makeText(requireContext(), "登录后才有主页", Toast.LENGTH_SHORT).show();
            return;
        }
        io.github.zxcv10336.blogadmin.UserPageActivity.open(requireContext(),
                Account.uid(), Account.name());
    }

    private void openDownloads() {
        startActivity(new Intent(requireContext(), DownloadsActivity.class));
    }

    private void openSection(String section) {
        Intent i = new Intent(requireContext(), SectionActivity.class);
        i.putExtra(SectionActivity.EXTRA, section);
        startActivity(i);
    }

    private void addSection(String title) {
        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextSize(10.5f);
        t.setLetterSpacing(0.16f);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setTextColor(Skin.inkFaint(requireContext()));
        int pad = Math.round(getResources().getDisplayMetrics().density * 16);
        t.setPadding(pad, Math.round(pad * 0.7f), pad, Math.round(pad * 0.35f));
        rows.addView(t);
    }

    private void addRow(String title, String desc, View.OnClickListener onClick, boolean divider) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.round(getResources().getDisplayMetrics().density * 16);
        row.setPadding(pad, pad, pad, pad);
        android.util.TypedValue tv = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);

        LinearLayout col = new LinearLayout(requireContext());
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextSize(13.5f);
        t.setTextColor(Skin.ink(requireContext()));
        col.addView(t);
        // 说明小字去掉：只留一行标题，列表更干净
        row.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView arrow = new TextView(requireContext());
        arrow.setText("›");
        arrow.setTextSize(16f);
        arrow.setTextColor(Skin.inkSoft(requireContext()));
        row.addView(arrow);

        row.setOnClickListener(onClick);
        io.github.zxcv10336.blogadmin.Press.tap(row);
        rows.addView(row);

        if (divider) {
            View line = new View(requireContext());
            line.setBackgroundColor(Skin.line(requireContext()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.round(getResources().getDisplayMetrics().density));
            int m = Math.round(getResources().getDisplayMetrics().density * 16);
            lp.leftMargin = m;
            lp.rightMargin = m;
            rows.addView(line, lp);
        }
    }

    /**
     * 和 addRow 同一种行，只是标题右边多一个读数（"2 篇待审""成功 · 3 小时前"）。
     * 读数返回给调用方，异步拿到数据后再往里塞字。
     */
    private TextView addRowValue(String title, String value, View.OnClickListener onClick, boolean divider) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.round(getResources().getDisplayMetrics().density * 16);
        row.setPadding(pad, pad, pad, pad);
        android.util.TypedValue tvv = new android.util.TypedValue();
        requireContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tvv, true);
        row.setBackgroundResource(tvv.resourceId);

        TextView t = new TextView(requireContext());
        t.setText(title);
        t.setTextSize(13.5f);
        t.setTextColor(Skin.ink(requireContext()));
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView val = new TextView(requireContext());
        val.setText(value);
        val.setTextSize(11.5f);
        val.setTextColor(Skin.inkSoft(requireContext()));
        row.addView(val);

        TextView arrow = new TextView(requireContext());
        arrow.setText("›");
        arrow.setTextSize(16f);
        arrow.setTextColor(Skin.inkSoft(requireContext()));
        android.widget.LinearLayout.LayoutParams al = new android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        al.leftMargin = Math.round(getResources().getDisplayMetrics().density * 6);
        row.addView(arrow, al);

        row.setOnClickListener(onClick);
        io.github.zxcv10336.blogadmin.Press.tap(row);
        rows.addView(row);

        if (divider) {
            View line = new View(requireContext());
            line.setBackgroundColor(Skin.line(requireContext()));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Math.round(getResources().getDisplayMetrics().density));
            int m = Math.round(getResources().getDisplayMetrics().density * 16);
            lp.leftMargin = m;
            lp.rightMargin = m;
            rows.addView(line, lp);
        }
        return val;
    }

    /**
     * 博主的「要处理的事」：不进去翻页面也知道有三件事有没有。
     * 三路各自独立取数，哪一路失败就那一行显示"读取失败"，不牵连其它两行。
     */
    private void refreshTodo() {
        if (todoSubmit == null && todoDraft == null && todoDeploy == null) return;
        final android.content.Context ctx = requireContext().getApplicationContext();

        // 草稿：纯本地，同步就有
        if (todoDraft != null) {
            int n = Prefs.get(ctx).draftCount();
            todoDraft.setText(n > 0 ? n + " 篇" : "没有");
        }

        if (todoSubmit != null) {
            io.github.zxcv10336.blogadmin.Comments.submitList(new io.github.zxcv10336.blogadmin.Comments.SubmitListCb() {
                @Override public void ok(java.util.List<io.github.zxcv10336.blogadmin.Model.Submit> items) {
                    int n = 0;
                    if (items != null) {
                        for (io.github.zxcv10336.blogadmin.Model.Submit s : items) {
                            if (s != null && "pending".equals(s.status)) n++;
                        }
                    }
                    final String txt = n > 0 ? n + " 篇待审" : "没有";
                    if (todoSubmit != null) todoSubmit.setText(txt);
                }
                @Override public void fail(String msg) {
                    if (todoSubmit != null) todoSubmit.setText("读取失败");
                }
            });
        }

        if (todoDeploy != null) {
            io.github.zxcv10336.blogadmin.Work.io(() -> {
                String txt;
                try {
                    org.json.JSONArray runs = new io.github.zxcv10336.blogadmin.Api(Prefs.get(ctx)).runs();
                    org.json.JSONObject first = runs == null || runs.length() == 0
                            ? null : runs.optJSONObject(0);
                    txt = deployText(first);
                } catch (Exception e) {
                    txt = "读取失败";
                }
                final String out = txt;
                io.github.zxcv10336.blogadmin.Work.ui(() -> {
                    if (todoDeploy != null) todoDeploy.setText(out);
                });
            }, "todo-deploy");
        }
    }

    /**
     * 未提交的改动：列出来，一篇一篇能接着改。
     * 之前只能进文章管理里碰运气，改到一半的稿子根本找不回来。
     */
    private void openDrafts() {
        final java.util.List<String[]> list = Prefs.get(requireContext()).draftList();
        if (list.isEmpty()) {
            Toast.makeText(requireContext(), "没有未提交的改动", Toast.LENGTH_SHORT).show();
            return;
        }
        int show = Math.min(list.size(), 8);
        String[] labels = new String[show + 1];
        for (int i = 0; i < show; i++) {
            String[] d = list.get(i);
            String when = d[3].equals("0") ? "" : " · " + agoOf(Long.parseLong(d[3]));
            labels[i] = d[1] + when;
        }
        labels[show] = "全部清掉";
        AppDialog.sheet(requireContext(), "未提交的改动",
                list.size() + " 篇改到一半还没发出去，点一篇接着改",
                labels, show, index -> {
                    if (index >= show) {
                        AppDialog.confirm(requireContext(), "清掉全部草稿？",
                                "这些改动没发出去就没了，线上文章不受影响。", "清掉", true, () -> {
                                    for (String[] d : list) Prefs.get(requireContext()).removeDraft(d[0]);
                                    paintRows();
                                });
                        return;
                    }
                    String[] d = list.get(index);
                    Intent i = new Intent(requireContext(), EditActivity.class);
                    if (!d[2].isEmpty()) i.putExtra("path", d[2]);
                    startActivity(i);
                });
    }

    private String agoOf(long at) {
        long d = Math.max(0, System.currentTimeMillis() - at);
        long min = d / 60000L;
        if (min < 1) return "刚刚";
        if (min < 60) return min + " 分钟前";
        long h = min / 60;
        if (h < 24) return h + " 小时前";
        long day = h / 24;
        if (day < 30) return day + " 天前";
        return (day / 30) + " 个月前";
    }

    /** 最近一次工作流的结论 + 多久以前，人话，不摆 ISO 时间。 */
    private String deployText(org.json.JSONObject run) {
        if (run == null) return "还没跑过";
        String status = run.optString("status", "");
        String concl = run.optString("conclusion", "");
        String when = ago(run.optString("created_at", ""));
        String head;
        if ("in_progress".equals(status) || "queued".equals(status) || "waiting".equals(status)) {
            head = "运行中";
        } else if ("success".equals(concl)) {
            head = "成功";
        } else if ("failure".equals(concl) || "timed_out".equals(concl)) {
            head = "失败";
        } else if ("cancelled".equals(concl)) {
            head = "已取消";
        } else {
            head = "未完成";
        }
        if (when.isEmpty()) return head;
        return head + " · " + when;
    }

    private String ago(String iso) {
        if (iso == null || iso.trim().isEmpty()) return "";
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return agoOf(f.parse(iso.trim()).getTime());
        } catch (Exception e) {
            return "";
        }
    }

    private void auth(boolean register) {
        if (!register) {
            startActivity(new Intent(requireContext(), LoginActivity.class));
            return;
        }
        int mode = AccountDialog.REGISTER;
        final android.app.Dialog dlg = AccountDialog.show(requireContext(), mode,
                (d, nick, account, password, newPassword) -> {
                    Account.Done done = new Account.Done() {
                        @Override public void ok() {
                            AccountDialog.close(d);
                            Account.init(requireContext());
                            paint();
                            Toast.makeText(requireContext(),
                                    register ? "注册成功，已登录" : "登录成功", Toast.LENGTH_SHORT).show();
                            if (requireActivity() instanceof MainActivity) {
                                ((MainActivity) requireActivity()).refreshDmBadge();
                            }
                        }

                        @Override public void fail(String message) {
                            AccountDialog.error(d, message);
                        }
                    };
                    if (register) Account.register(requireContext(), nick, account, password, done);
                    else Account.login(requireContext(), account, password, done);
                });
        if (register) dlg.setTitle("注册账号");
    }

    private void changePassword() {
        final android.app.Dialog dlg = AccountDialog.show(requireContext(), AccountDialog.PASSWORD,
                (d, n, account, password, newPassword) -> {
                    if (newPassword.length() < 6) {
                        AccountDialog.error(d, "新密码至少 6 位");
                        return;
                    }
                    Account.changePassword(requireContext(), password, newPassword, new Account.Done() {
                        @Override public void ok() {
                            AccountDialog.close(d);
                            Toast.makeText(requireContext(), "密码已更新", Toast.LENGTH_SHORT).show();
                        }

                        @Override public void fail(String message) {
                            AccountDialog.error(d, message);
                        }
                    });
                });
        dlg.setTitle("修改密码");
    }

    private void checkUpdate() {
        AppDialog.sheet(requireContext(), "检查更新", "正在问 GitHub 要最新版本…",
                new String[]{"知道了"}, -1, i -> {});
        UpdateManager.check(requireContext(), new UpdateManager.CheckCallback() {
            @Override public void onUpdate(UpdateManager.Info info) {
                if (!isAdded()) return;
                UpdateDialog.show(requireActivity(), info);
            }

            @Override public void onLatest() {
                if (!isAdded()) return;
                Toast.makeText(requireContext(), "已经是最新版 v" + BuildConfig.VERSION_NAME,
                        Toast.LENGTH_SHORT).show();
            }

            @Override public void onError(String message) {
                if (!isAdded()) return;
                Toast.makeText(requireContext(), "检查失败：" + message, Toast.LENGTH_SHORT).show();
            }
        });
    }
}
