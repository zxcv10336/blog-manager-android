package io.github.zxcv10336.blogadmin;

import android.app.Dialog;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import io.github.zxcv10336.blogadmin.ui.AccountDialog;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.GhLogin;

/**
 * 登录页：一套账号两种身份。
 * 博客账号登录 → 读者端；博主账号登录 → 管理端；
 * GitHub 授权只拿写权限（发布、改稿），授权后再用博主账号登录即可进管理端。
 */
public class LoginActivity extends BaseActivity {

    private EditText account;
    private EditText password;
    private TextView submit;
    private TextView msg;
    private TextView github;
    private TextView ghHint;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        padSystemBars(findViewById(R.id.login_root));

        account = findViewById(R.id.lg_account);
        password = findViewById(R.id.lg_pass);
        submit = findViewById(R.id.lg_submit);
        msg = findViewById(R.id.lg_msg);
        github = findViewById(R.id.lg_github);
        ghHint = findViewById(R.id.lg_gh_hint);

        Prefs.get(this).setLoginSeen(true);
        if (!Account.email().isEmpty()) account.setText(Account.email());
        if (!Account.loggedIn() && password.getText().length() == 0) {
            // 密码框默认密码类型，防止第三方输入法记住
            password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }

        submit.setOnClickListener(v -> doLogin());
        findViewById(R.id.lg_register).setOnClickListener(v -> openRegister());
        findViewById(R.id.lg_skip).setOnClickListener(v -> {
            Prefs.get(this).setLoginSeen(true);
            finish();
        });
        github.setOnClickListener(v -> githubLogin());
        ghHint.setOnClickListener(v -> githubLogin());

        refreshGhHint();
    }

    private void refreshGhHint() {
        boolean authed = !Prefs.get(this).token().isEmpty();
        ghHint.setText(authed
                ? "GitHub 已授权：" + (Prefs.get(this).owner().isEmpty() ? "待识别仓库" : Prefs.get(this).owner() + "/" + Prefs.get(this).repo())
                        + "。博主账号登录后即可发布与进管理端。"
                : "博主授权后，再用博主账号登录，就能进管理端发文章、改稿。只读文章不用授权。");
        github.setText(authed ? "GitHub 已授权 · 重新授权" : "使用 GitHub 授权");
    }

    private void doLogin() {
        String a = text(account);
        String p = text(password);
        if (a.isEmpty() || p.isEmpty()) {
            error("邮箱和密码都要填");
            return;
        }
        busy(true, "登录中…");
        Account.login(this, a, p, new Account.Done() {
            @Override public void ok() {
                busy(false, null);
                Prefs.get(LoginActivity.this).setLoginSeen(true);
                Toast.makeText(LoginActivity.this,
                        Account.canModerate()
                                ? "已进入" + Account.roleLabel() + "后台" : "已登录 · 读者端",
                        Toast.LENGTH_SHORT).show();
                setResult(RESULT_OK);
                finish();
            }

            @Override public void fail(String message) {
                busy(false, message);
            }
        });
    }

    private void openRegister() {
        Dialog dlg = AccountDialog.show(this, AccountDialog.REGISTER,
                (d, nick, mail, pass, np) -> {
                    if (nick.isEmpty() || mail.isEmpty() || pass.isEmpty()) {
                        AccountDialog.error(d, "昵称、邮箱、密码都要填");
                        return;
                    }
                    Account.register(this, nick, mail, pass, new Account.Done() {
                        @Override public void ok() {
                            AccountDialog.close(d);
                            Prefs.get(LoginActivity.this).setLoginSeen(true);
                            Toast.makeText(LoginActivity.this, "注册成功，已登录", Toast.LENGTH_SHORT).show();
                            finish();
                        }

                        @Override public void fail(String message) {
                            AccountDialog.error(d, message);
                        }
                    });
                });
        dlg.setTitle("注册账号");
    }

    private void githubLogin() {
        error(null);
        GhLogin.start(this, new GhLogin.Done() {
            @Override public void ok(String token) {
                refreshGhHint();
                if (Account.loggedIn()) {
                    Toast.makeText(LoginActivity.this, "GitHub 已授权", Toast.LENGTH_SHORT).show();
                    finish();
                } else {
                    error("GitHub 已授权。再填博主账号密码登录，就能进管理端。");
                    account.requestFocus();
                }
            }

            @Override public void fail(String message) {
                error(message);
            }
        });
    }

    private void busy(boolean on, String message) {
        submit.setEnabled(!on);
        submit.setAlpha(on ? 0.55f : 1f);
        submit.setText(on ? "登录中…" : "登录");
        error(message);
    }

    private void error(String message) {
        if (msg == null) return;
        boolean show = message != null && !message.isEmpty();
        msg.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) msg.setText(message);
    }

    private static String text(EditText v) {
        return v.getText() == null ? "" : v.getText().toString().trim();
    }

    /** 让 dp 在这个类里也能用（少量动态样式）。 */
    static int dp(android.content.Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }
}
