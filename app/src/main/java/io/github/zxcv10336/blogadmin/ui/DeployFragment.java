package io.github.zxcv10336.blogadmin.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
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
import io.github.zxcv10336.blogadmin.MainActivity;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.U;

public class DeployFragment extends Fragment implements MainActivity.Refreshable {

    private static final int[] STEP_IDS = {R.id.step0, R.id.step1, R.id.step2, R.id.step3};

    private TextView statusTitle, statusValue, statusDesc;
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

    private void updateAccount() {
        Prefs p = Prefs.get(requireContext());
        boolean ok = p.configured();
        accountText.setText(ok ? (p.owner() + " / " + p.repo()) : "还没登录 GitHub");
        accountSub.setText(ok ? (p.branch() + "  ·  " + p.site().replace("https://", ""))
                : "登录后可自动识别仓库、分支和部署工作流");
        switchBtn.setVisibility(ok ? View.VISIBLE : View.GONE);

        if (ok) {
            hideLogin();
            loadProfile();
        } else {
            profileBlock.setVisibility(View.GONE);
            guestBlock.setVisibility(View.VISIBLE);
            accountText.setText("还没登录 GitHub");
            accountSub.setText("登录后可自动识别仓库、分支和部署工作流");
            String saved = p.token();
            if (!saved.isEmpty() && !autoTried) {
                autoTried = true;
                token.setText(saved);
                showLogin();
                status.setTextColor(getResources().getColor(R.color.ink_soft));
                status.setText("已读取本机保存的 Token，正在自动配置…");
                autoConfig();
                return;
            }
            if (!loginOpen) showLogin();
        }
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
                .setNegativeButton("取消", null)
                .create();
        dlg.setOnDismissListener(d -> login.cancel());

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
                token.setText(t);
                if (dlg.isShowing()) dlg.dismiss();
                autoConfig();
            }

            @Override
            public void onError(String msg) {
                if (!isAdded()) return;
                codeView.setText("— — — —");
                loginStatus.setTextColor(0xFFC62828);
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
            tv.setTextColor(getResources().getColor(R.color.ink_soft));
            tv.setText("○ " + AutoSetup.LABELS[i]);
        }

        AutoSetup.run(requireContext(), t, new AutoSetup.Callback() {
            @Override
            public void onStep(int step, int state, String detail) {
                if (!isAdded() || getView() == null) return;
                TextView tv = getView().findViewById(STEP_IDS[step]);
                String prefix = state == 0 ? "… " : (state == 1 ? "✓ " : "✕ ");
                tv.setText(prefix + AutoSetup.LABELS[step] + (detail == null || detail.isEmpty() ? "" : "\n    " + detail));
                tv.setTextColor(state == 1 ? getResources().getColor(R.color.ok)
                        : (state == 2 ? getResources().getColor(R.color.bad) : getResources().getColor(R.color.ink_soft)));
            }

            @Override
            public void onFinish(boolean ok, String message) {
                if (!isAdded()) return;
                busy = false;
                autoBtn.setEnabled(true);
                autoBtn.setText("自动配置");
                status.setTextColor(ok ? getResources().getColor(R.color.ok) : getResources().getColor(R.color.bad));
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

    private void refresh(boolean showSpinner) {
        if (!Prefs.get(requireContext()).configured()) {
            swipe.setRefreshing(false);
            if (!loginOpen) showLogin();
            return;
        }
        if (showSpinner) swipe.setRefreshing(true);
        new Thread(() -> {
            try {
                JSONArray runs = new Api(Prefs.get(requireContext())).runs();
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
                statusValue.setTextColor(0xFFEF6C00);
                statusDesc.setText(when + " · " + branch + " · " + r.optString("name", "部署"));
            } else if ("success".equals(conclusion)) {
                statusValue.setText("部署成功");
                statusValue.setTextColor(0xFF2E7D32);
                statusDesc.setText(when + " · " + branch + " · " + r.optString("name", "部署"));
            } else {
                statusValue.setText("部署失败");
                statusValue.setTextColor(0xFFC62828);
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
                Api api = new Api(Prefs.get(requireContext()));
                String wf = Prefs.get(requireContext()).lastWorkflow();
                if (wf.isEmpty()) {
                    wf = api.firstWorkflow();
                    if (!wf.isEmpty()) Prefs.get(requireContext()).setWorkflow(wf);
                }
                if (wf.isEmpty()) throw new Exception("仓库里没找到 Actions 工作流");
                api.dispatch(wf);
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
