package io.github.zxcv10336.blogadmin.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import io.github.zxcv10336.blogadmin.Api;
import io.github.zxcv10336.blogadmin.AutoSetup;
import io.github.zxcv10336.blogadmin.DeviceLogin;
import io.github.zxcv10336.blogadmin.GhConsole;
import io.github.zxcv10336.blogadmin.MainActivity;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;
import io.github.zxcv10336.blogadmin.U;

public class DeployFragment extends Fragment implements MainActivity.Refreshable {

    private static final int[] STEP_IDS = {R.id.step0, R.id.step1, R.id.step2, R.id.step3};

    private TextView statusTitle, statusValue, statusDesc;
    private android.widget.LinearLayout consoleBody;
    private TextView accountText, accountSub, status;
    private TextInputEditText token;
    private MaterialButton autoBtn, loginBtn, pasteBtn, switchBtn, openBtn, advancedBtn, profileBtn;
    private ImageView avatar;
    private TextView acctName, acctLogin, statRepos, statFollowers, statFollowing;
    private View profileBlock, guestBlock;
    private String profileUrl = "";
    private View loginCard, deploySection;
    private SwipeRefreshLayout swipe;
    private RunsAdapter adapter;

    private final Handler poller = new Handler(Looper.getMainLooper());
    private final Runnable pollTask = () -> refresh(false);
    private boolean autoPolling = false;
    private boolean busy = false;
    private boolean loginOpen = false;
    private boolean autoTried = false;
    private boolean profileLoaded = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_deploy, container, false);

        accountText = v.findViewById(R.id.account_text);
        accountSub = v.findViewById(R.id.account_sub);
        avatar = v.findViewById(R.id.avatar);
        acctName = v.findViewById(R.id.acct_name);
        acctLogin = v.findViewById(R.id.acct_login);
        statRepos = v.findViewById(R.id.stat_repos);
        statFollowers = v.findViewById(R.id.stat_followers);
        statFollowing = v.findViewById(R.id.stat_following);
        profileBlock = v.findViewById(R.id.account_profile);
        guestBlock = v.findViewById(R.id.account_guest);
        profileBtn = v.findViewById(R.id.btn_profile);
        accountSub = v.findViewById(R.id.account_sub);
        switchBtn = v.findViewById(R.id.btn_switch);
        advancedBtn = v.findViewById(R.id.btn_advanced);
        loginCard = v.findViewById(R.id.login_card);
        token = v.findViewById(R.id.token);
        loginBtn = v.findViewById(R.id.btn_login);
        pasteBtn = v.findViewById(R.id.btn_paste);
        autoBtn = v.findViewById(R.id.btn_auto);
        openBtn = v.findViewById(R.id.btn_open);
        status = v.findViewById(R.id.status);

        statusTitle = v.findViewById(R.id.status_title);
        statusValue = v.findViewById(R.id.status_value);
        statusDesc = v.findViewById(R.id.status_desc);
        consoleBody = v.findViewById(R.id.console_body);
        View consoleCard = consoleBody.getParent() instanceof View ? (View) consoleBody.getParent() : null;
        if (consoleCard != null && Prefs.get(requireContext()).token().isEmpty()) {
            consoleCard.setVisibility(View.GONE);
        }
        swipe = v.findViewById(R.id.swipe);
        deploySection = v.findViewById(R.id.deploy_section);

        RecyclerView list = v.findViewById(R.id.runs);
        list.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new RunsAdapter();
        list.setAdapter(adapter);

        swipe.setOnRefreshListener(this::refresh);
        v.findViewById(R.id.btn_site).setOnClickListener(x ->
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Prefs.get(requireContext()).site()))));
        v.findViewById(R.id.btn_dispatch).setOnClickListener(x -> confirmDispatch());

        loginBtn.setOnClickListener(x -> loginWithGitHub());
        pasteBtn.setOnClickListener(x -> {
            String t = clipboardToken();
            if (t.isEmpty()) U.toast(getContext(), "剪贴板里没有 Token");
            else {
                token.setText(t);
                U.toast(getContext(), "已粘贴");
            }
        });
        autoBtn.setOnClickListener(x -> autoConfig());
        openBtn.setOnClickListener(x -> {
            hideLogin();
            refresh();
        });
        advancedBtn.setOnClickListener(x -> openAdvanced());
        profileBtn.setOnClickListener(x -> {
            if (!profileUrl.isEmpty()) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(profileUrl)));
        });
        switchBtn.setOnClickListener(x -> {
            showLogin();
            token.setText("");
            U.toast(getContext(), "可以重新登录或粘贴新 Token");
        });

        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        updateAccount();
        refresh(false);
    }

    @Override
    public void onPause() {
        super.onPause();
        stopPolling();
    }

    /**
     * 有 Token 就算已授权。
     * 仓库没识别出来只是"还没对上仓库"，不该把用户打回登录页——那张卡会提示补仓库。
     */
    private boolean ghReady() {
        Prefs p = Prefs.get(requireContext());
        if (p.token().isEmpty()) return false;
        ensureRepo(p);
        return true;
    }

    /** 仓库为空时，先从站点域名推（xxx.github.io），推不出来再留给自动识别。 */
    private void ensureRepo(Prefs p) {
        if (!p.owner().isEmpty() && !p.repo().isEmpty()) return;
        String site = p.site();
        try {
            String host = Uri.parse(site).getHost();
            if (host != null && host.endsWith(".github.io")) {
                String owner = host.substring(0, host.length() - ".github.io".length());
                if (owner.contains(".")) owner = owner.substring(owner.lastIndexOf('.') + 1);
                p.save(owner, owner + ".github.io", p.branch(), null, site, p.api());
            }
        } catch (Exception ignored) {
        }
    }

    private void updateAccount() {
        Prefs p = Prefs.get(requireContext());
        boolean gh = ghReady();
        String savedToken = p.token();
        if (!savedToken.isEmpty() && (token.getText() == null || token.getText().toString().trim().isEmpty())) {
            token.setText(savedToken);
        }
        if (gh) {
            accountText.setText(p.owner() + " / " + p.repo());
            accountSub.setText(p.branch() + "  ·  " + p.site().replace("https://", ""));
            switchBtn.setVisibility(View.VISIBLE);
            hideLogin();
            loadProfile();
            return;
        }

        profileBlock.setVisibility(View.GONE);
        guestBlock.setVisibility(View.VISIBLE);
        switchBtn.setVisibility(View.GONE);
        if (!p.token().isEmpty()) {
            String repoNow = (p.owner().isEmpty() || p.repo().isEmpty())
                    ? "" : p.owner() + " / " + p.repo();
            accountText.setText("已授权 GitHub");
            accountSub.setText(repoNow.isEmpty()
                    ? "还差一次仓库识别 · 点下面「自动配置」就好"
                    : repoNow + "  ·  仓库信息还在补");
            status.setTextColor(Skin.inkSoft(requireContext()));
            status.setText("点了自动配置就会把仓库、分支、工作流对上");
        } else {
            accountText.setText("还没授权 GitHub");
            accountSub.setText("发布、改稿要授权；只读文章不需要。");
        }
        statusValue.setText("—");
        statusValue.setTextColor(Skin.inkSoft(requireContext()));
        statusDesc.setText("授权后这里显示最近一次部署");

        String saved = p.token();
        if (!saved.isEmpty() && !autoTried) {
            autoTried = true;
            token.setText(saved);
            showLogin();
            status.setTextColor(Skin.inkSoft(requireContext()));
            status.setText("已读取本机保存的授权，正在自动识别仓库…");
            autoConfig();
            return;
        }
        if (!loginOpen) showLogin();
    }

    private void loadProfile() {
        if (profileLoaded) return;
        profileLoaded = true;
        new Thread(() -> {
            try {
                Api api = new Api(Prefs.get(requireContext()));
                JSONObject u = api.me();
                String login = u.optString("login", "");
                String name = u.optString("name", "");
                if (name == null || name.trim().isEmpty() || "null".equalsIgnoreCase(name.trim())) name = login;
                String created = u.optString("created_at", "");
                String joined = created.length() >= 7 ? created.substring(0, 7) : "";
                Bitmap bm = null;
                try {
                    bm = api.avatar(u.optString("avatar_url", ""));
                } catch (Exception ignored) {
                }
                String html = u.optString("html_url", "https://github.com/" + login);
                final String fName = name;
                final String fSub = "@" + login + (joined.isEmpty() ? "" : "  ·  加入于 " + joined);
                final Bitmap fBm = bm;
                U.ui(() -> {
                    if (!isAdded()) return;
                    profileUrl = html;
                    acctName.setText(fName);
                    acctLogin.setText(fSub);
                    statRepos.setText(String.valueOf(u.optInt("public_repos", 0)));
                    statFollowers.setText(String.valueOf(u.optInt("followers", 0)));
                    statFollowing.setText(String.valueOf(u.optInt("following", 0)));
                    if (fBm != null) avatar.setImageBitmap(fBm);
                    profileBlock.setVisibility(View.VISIBLE);
                    guestBlock.setVisibility(View.GONE);
                });
            } catch (Exception e) {
                profileLoaded = false;
                U.ui(() -> {
                    if (!isAdded()) return;
                    profileBlock.setVisibility(View.GONE);
                    guestBlock.setVisibility(View.VISIBLE);
                    Prefs p = Prefs.get(requireContext());
                    accountText.setText(p.owner() + " / " + p.repo());
                    accountSub.setText("账号信息读取失败：" + e.getMessage());
                });
            }
        }).start();
    }

    private void openAdvanced() {
        View dv = getLayoutInflater().inflate(R.layout.dialog_advanced, null);
        TextInputEditText o = dv.findViewById(R.id.adv_owner);
        TextInputEditText r = dv.findViewById(R.id.adv_repo);
        TextInputEditText br = dv.findViewById(R.id.adv_branch);
        TextInputEditText st = dv.findViewById(R.id.adv_site);
        TextInputEditText ap = dv.findViewById(R.id.adv_api);
        TextInputEditText pr = dv.findViewById(R.id.adv_proxy);
        Prefs p = Prefs.get(requireContext());
        o.setText(p.owner());
        r.setText(p.repo());
        br.setText(p.branch());
        st.setText(p.site());
        ap.setText(p.api());
        pr.setText(p.proxy());

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("高级设置")
                .setView(dv)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (d, w) -> {
                    String owner = txt(o), repo = txt(r);
                    if (owner.isEmpty() || repo.isEmpty()) {
                        U.toast(getContext(), "仓库所有者和仓库名不能为空");
                        return;
                    }
                    Prefs.get(requireContext()).save(owner, repo, txt(br), p.token(), txt(st), txt(ap));
                    Prefs.get(requireContext()).saveProxy(txt(pr));
                    U.toast(getContext(), "已保存");
                    updateAccount();
                    refresh();
                })
                .show();
    }

    private static String txt(TextInputEditText v) {
        return v.getText() == null ? "" : v.getText().toString().trim();
    }

    private void showLogin() {
        loginOpen = true;
        loginCard.setVisibility(View.VISIBLE);
        deploySection.setVisibility(View.GONE);
    }

    private void hideLogin() {
        loginOpen = false;
        loginCard.setVisibility(View.GONE);
        deploySection.setVisibility(View.VISIBLE);
    }

    // ---------- 登录 / 自动配置 ----------

    private String clipboardToken() {
        try {
            ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return "";
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return "";
            CharSequence cs = clip.getItemAt(0).coerceToText(requireContext());
            String s = cs == null ? "" : cs.toString().trim();
            if (s.startsWith("ghp_") || s.startsWith("github_pat_") || s.startsWith("gho_")
                    || s.startsWith("ghu_") || s.startsWith("ghs_")) return s;
        } catch (Exception ignored) {
        }
        return "";
    }

    private void loginWithGitHub() {
        View dv = getLayoutInflater().inflate(R.layout.dialog_device_login, null);
        TextView codeView = dv.findViewById(R.id.device_code);
        TextView loginText = dv.findViewById(R.id.login_text);
        TextView loginStatus = dv.findViewById(R.id.login_status);
        DeviceLogin login = new DeviceLogin(requireContext());
        final String[] url = {"https://github.com/login/device"};

        AlertDialog dlg = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("登录 GitHub")
                .setView(dv)
                .setNegativeButton("取消", (d, w) -> login.cancel())
                .create();

        MaterialButton copy = dv.findViewById(R.id.btn_copy_code);
        MaterialButton open = dv.findViewById(R.id.btn_open_github);
        copy.setEnabled(false);
        open.setEnabled(false);

        copy.setOnClickListener(v -> {
            String code = codeView.getText().toString();
            if (code.contains("—")) return;
            ClipboardManager cm = (ClipboardManager) requireContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("code", code));
            U.toast(getContext(), "已复制，去网页里粘贴");
        });
        open.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url[0]))));

        dlg.show();

        login.start(null, new DeviceLogin.Callback() {
            @Override
            public void onCode(String userCode, String verifyUrl) {
                codeView.setText(userCode);
                url[0] = verifyUrl;
                loginText.setText("在浏览器打开下面的网址，输入这串码并授权：");
                loginStatus.setText("授权完成后会自动继续，不用返回 App 操作。");
                copy.setEnabled(true);
                open.setEnabled(true);
            }

            @Override
            public void onToken(String t) {
                // 先落盘：哪怕这个页面已经被系统回收，Token 也不会丢
                Prefs.get(requireContext().getApplicationContext()).saveToken(t);
                token.setText(t);
                if (dlg.isShowing()) dlg.dismiss();
                if (!isAdded()) return;
                updateAccount();
                autoConfig();
            }

            @Override
            public void onError(String msg) {
                if (!isAdded()) return;
                codeView.setText("— — — —");
                loginStatus.setTextColor(Skin.bad(requireContext()));
                loginStatus.setText(msg);
            }
        });
    }

    private void autoConfig() {
        if (busy || !isAdded()) return;
        String t = token.getText() == null ? "" : token.getText().toString().trim();
        if (t.isEmpty()) {
            U.toast(getContext(), "先登录或粘贴 Token");
            return;
        }
        if (t.length() < 20) {
            U.toast(getContext(), "这不像 GitHub Token，检查有没有复制全");
            return;
        }
        busy = true;
        autoBtn.setEnabled(false);
        autoBtn.setText("配置中…");
        openBtn.setVisibility(View.GONE);
        status.setText("");
        for (int i = 0; i < STEP_IDS.length; i++) {
            TextView tv = getView().findViewById(STEP_IDS[i]);
            tv.setTextColor(Skin.inkSoft(requireContext()));
            tv.setText("○ " + AutoSetup.LABELS[i]);
        }

        AutoSetup.run(requireContext(), t, new AutoSetup.Callback() {
            @Override
            public void onStep(int step, int state, String detail) {
                if (!isAdded() || getView() == null) return;
                TextView tv = getView().findViewById(STEP_IDS[step]);
                String prefix = state == 0 ? "… " : (state == 1 ? "✓ " : "✕ ");
                tv.setText(prefix + AutoSetup.LABELS[step] + (detail == null || detail.isEmpty() ? "" : "\n    " + detail));
                tv.setTextColor(state == 1 ? Skin.ok(requireContext())
                        : (state == 2 ? Skin.bad(requireContext()) : Skin.inkSoft(requireContext())));
            }

            @Override
            public void onFinish(boolean ok, String message) {
                if (!isAdded()) return;
                busy = false;
                autoBtn.setEnabled(true);
                autoBtn.setText("自动配置");
                status.setTextColor(ok ? Skin.ok(requireContext()) : Skin.bad(requireContext()));
                status.setText(message);
                if (ok) {
                    U.toast(getContext(), "配置完成");
                    profileLoaded = false;
                    updateAccount();
                    hideLogin();
                    refresh();
                }
            }
        });
    }

    // ---------- 部署状态 ----------

    private void startPolling() {
        if (autoPolling) return;
        autoPolling = true;
        poller.postDelayed(pollTask, 6000);
    }

    private void stopPolling() {
        autoPolling = false;
        poller.removeCallbacks(pollTask);
    }

    @Override
    public void refresh() {
        refresh(true);
    }

    /** 控制台数据：仓库、提交、流量、Actions、Pages、Release、配额，一次刷进 console_body。 */
    private void loadConsole(boolean force) {
        if (consoleBody == null || !isAdded()) return;
        // 没配令牌就不占版面：整张控制台卡先收起来，登录成功刷新时再露出来
        View consoleCard = consoleBody.getParent() instanceof View ? (View) consoleBody.getParent() : null;
        if (Prefs.get(requireContext()).token().isEmpty()) {
            if (consoleCard != null) consoleCard.setVisibility(View.GONE);
            return;
        }
        if (consoleCard != null) consoleCard.setVisibility(View.VISIBLE);
        if (force || consoleBody.getChildCount() == 0) {
            consoleBody.removeAllViews();
            TextView loading = new TextView(requireContext());
            loading.setText("读取中…");
            loading.setTextSize(12f);
            loading.setTextColor(Skin.inkFaint(requireContext()));
            loading.setPadding(0, dp(8), 0, dp(8));
            consoleBody.addView(loading);
        }
        GhConsole.load(requireContext(), force, new GhConsole.Cb() {
            @Override public void ok(java.util.List<GhConsole.Row> rows) {
                if (!isAdded() || consoleBody == null) return;
                consoleBody.removeAllViews();
                for (GhConsole.Row r : rows) consoleBody.addView(consoleRow(r));
            }

            @Override public void fail(String msg) {
                if (!isAdded() || consoleBody == null) return;
                consoleBody.removeAllViews();
                TextView t = new TextView(requireContext());
                t.setText("控制台读数失败：" + msg);
                t.setTextSize(12f);
                t.setTextColor(Skin.bad(requireContext()));
                consoleBody.addView(t);
            }
        });
    }

    private View consoleRow(GhConsole.Row r) {
        if (r.section) {
            TextView head = new TextView(requireContext());
            head.setText(r.label);
            head.setTextSize(12f);
            head.setTypeface(null, android.graphics.Typeface.BOLD);
            head.setTextColor(Skin.brand(requireContext()));
            head.setPadding(0, dp(10), 0, dp(2));
            return head;
        }
        android.widget.LinearLayout row = new android.widget.LinearLayout(requireContext());
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(7), 0, dp(7));
        TextView k = new TextView(requireContext());
        k.setText(r.label);
        k.setTextSize(12f);
        k.setTextColor(Skin.inkSoft(requireContext()));
        row.addView(k, new android.widget.LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 0.42f));
        TextView val = new TextView(requireContext());
        val.setText(r.value);
        val.setTextSize(12f);
        val.setGravity(android.view.Gravity.END);
        val.setTextColor(r.warn ? Skin.bad(requireContext()) : Skin.ink(requireContext()));
        row.addView(val, new android.widget.LinearLayout.LayoutParams(0,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 0.58f));
        return row;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void refresh(boolean showSpinner) {
        if (!ghReady()) {
            swipe.setRefreshing(false);
            if (!loginOpen) showLogin();
            return;
        }
        if (showSpinner) swipe.setRefreshing(true);
        loadConsole(showSpinner);
        new Thread(() -> {
            try {
                Prefs pp = Prefs.get(requireContext());
                // 仓库名没对上（或对错了）就先自己认一次，别把 404 甩给用户
                if (pp.owner().isEmpty() || pp.repo().isEmpty()) {
                    String[] f = AutoSetup.resolve(pp);
                    if (f != null) pp.save(f[0], f[1], pp.branch(), null, pp.site(), pp.api());
                }
                JSONArray loaded;
                try {
                    loaded = new Api(pp).runs();
                } catch (Api.ApiException ex) {
                    if (ex.code != 404) throw ex;
                    String[] f = AutoSetup.resolve(pp);
                    if (f == null) {
                        throw new Exception("读不到仓库 “" + pp.owner() + "/" + pp.repo()
                                + "”（404）。请到「高级设置」确认仓库名");
                    }
                    pp.save(f[0], f[1], pp.branch(), null, pp.site(), pp.api());
                    loaded = new Api(pp).runs();
                }
                final JSONArray runs = loaded;
                U.ui(() -> {
                    if (!isAdded()) return;
                    swipe.setRefreshing(false);
                    adapter.submit(runs);
                    boolean running = bindLatest(runs);
                    if (running) startPolling();
                    else stopPolling();
                });
            } catch (Exception e) {
                U.ui(() -> {
                    if (!isAdded()) return;
                    swipe.setRefreshing(false);
                    statusValue.setText("读取失败");
                    statusDesc.setText(e.getMessage());
                });
            }
        }).start();
    }

    private boolean bindLatest(JSONArray runs) {
        if (runs == null || runs.length() == 0) {
            statusValue.setText("还没有构建记录");
            statusDesc.setText("");
            return false;
        }
        try {
            JSONObject r = runs.getJSONObject(0);
            String st = r.optString("status");
            String conclusion = r.optString("conclusion", "");
            String when = pretty(r.optString("created_at"));
            String branch = r.optString("head_branch");
            if (!"completed".equals(st)) {
                statusValue.setText("构建中…");
                statusValue.setTextColor(Skin.warn(requireContext()));
                statusDesc.setText(when + " · " + branch + " · " + r.optString("name", "部署"));
            } else if ("success".equals(conclusion)) {
                statusValue.setText("部署成功");
                statusValue.setTextColor(Skin.ok(requireContext()));
                statusDesc.setText(when + " · " + branch + " · " + r.optString("name", "部署"));
            } else {
                statusValue.setText("部署失败");
                statusValue.setTextColor(Skin.bad(requireContext()));
                statusDesc.setText(conclusion + " · " + when);
            }
            return !"completed".equals(st);
        } catch (Exception ignored) {
            return false;
        }
    }

    static String pretty(String iso) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT);
            in.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = in.parse(iso);
            SimpleDateFormat out = new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA);
            out.setTimeZone(TimeZone.getDefault());
            return out.format(d);
        } catch (ParseException e) {
            return iso;
        }
    }

    private void confirmDispatch() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("重新构建一次？")
                .setMessage("会触发 GitHub Actions 重新生成站点，约 1 分钟。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始", (d, w) -> dispatch())
                .show();
    }

    private void dispatch() {
        swipe.setRefreshing(true);
        new Thread(() -> {
            try {
                Prefs pp = Prefs.get(requireContext());
                Api api = new Api(pp);
                // 每次都重新核对一遍工作流 id：仓库里删过、改过名，旧 id 会直接 404
                String wf = api.pickWorkflow(pp.lastWorkflow());
                if (wf.isEmpty()) throw new Exception("仓库里没有可手动触发的工作流");
                pp.setWorkflow(wf);
                api.dispatch(wf, pp.branch());
                U.ui(() -> {
                    U.toast(getContext(), "已触发，稍等 1 分钟");
                    refresh();
                });
            } catch (Exception e) {
                U.ui(() -> {
                    swipe.setRefreshing(false);
                    U.toast(getContext(), "触发失败：" + e.getMessage());
                });
            }
        }).start();
    }
}
