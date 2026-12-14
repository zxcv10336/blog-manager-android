package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.AccountDialog;
import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 评论管理：登录博主账号后查看、置顶、删除全站评论。 */
public class CommentsAdminActivity extends BaseActivity {

    private LinearLayout list;
    private TextView status;
    private TextView acctState;
    private TextView acctLogin;
    private TextView acctLogout;
    private TextView acctPass;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_comments);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.admin_list);
        status = findViewById(R.id.admin_status);
        status.setOnClickListener(v -> load());

        acctState = findViewById(R.id.acct_state);
        acctLogin = findViewById(R.id.acct_login);
        acctLogout = findViewById(R.id.acct_logout);
        acctPass = findViewById(R.id.acct_pass);
        acctLogin.setOnClickListener(v -> pickAuthMode());
        acctLogout.setOnClickListener(v -> {
            Account.logout(this);
            paintAccount();
            toast("已退出");
        });
        acctPass.setOnClickListener(v -> changePassword());

        Account.init(this);
        paintAccount();
        if (Account.loggedIn()) {
            Account.refresh(this, new Account.Done() {
                @Override public void ok() { paintAccount(); load(); }
                @Override public void fail(String message) {
                    paintAccount();
                    status.setText("登录已过期，请重新登录。");
                }
            });
        }
        load();
    }

    private void paintAccount() {
        boolean in = Account.loggedIn();
        if (in) {
            acctState.setText("已登录 · " + Account.displayName() + (Account.isAdmin() ? " · 博主" : ""));
            acctLogin.setVisibility(View.GONE);
            acctLogout.setVisibility(View.VISIBLE);
            acctPass.setVisibility(View.VISIBLE);
        } else {
            acctState.setText(Comments.ADMIN_TOKEN.isEmpty() ? "未登录 · 登录后可管理评论" : "未登录 · 可先用内置令牌");
            acctLogin.setVisibility(View.VISIBLE);
            acctLogout.setVisibility(View.GONE);
            acctPass.setVisibility(View.GONE);
        }
    }

    private void pickAuthMode() {
        AppDialog.sheet(this, "账号", "站点与 App 共用同一个账号", new String[]{"登录", "注册新账号"}, -1, index -> {
            if (index == 0) openAuth(AccountDialog.LOGIN);
            else openAuth(AccountDialog.REGISTER);
        });
    }

    private void openAuth(int mode) {
        final android.app.Dialog dlg = AccountDialog.show(this, mode,
                (d, name, account, password, newPassword) -> {
                    Account.Done done = new Account.Done() {
                        @Override public void ok() {
                            AccountDialog.close(d);
                            paintAccount();
                            toast(mode == AccountDialog.REGISTER ? "注册成功，已登录" : "登录成功");
                            load();
                        }

                        @Override public void fail(String message) {
                            AccountDialog.error(d, message);
                        }
                    };
                    if (mode == AccountDialog.REGISTER) Account.register(this, name, account, password, done);
                    else Account.login(this, account, password, done);
                });
        if (mode == AccountDialog.REGISTER) dlg.setTitle("注册账号");
    }

    private void changePassword() {
        final android.app.Dialog dlg = AccountDialog.show(this, AccountDialog.PASSWORD,
                (d, name, account, password, newPassword) -> {
                    if (newPassword.length() < 6) {
                        AccountDialog.error(d, "新密码至少 6 位");
                        return;
                    }
                    Account.changePassword(this, password, newPassword, new Account.Done() {
                        @Override public void ok() {
                            AccountDialog.close(d);
                            toast("密码已更新");
                        }

                        @Override public void fail(String message) {
                            AccountDialog.error(d, message);
                        }
                    });
                });
        dlg.setTitle("修改密码");
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private void load() {
        status.setText("正在读取评论…");
        list.removeAllViews();
        Comments.loadAll(new Comments.ListCb() {
            @Override public void ok(List<Comments.Item> items) {
                render(items);
            }

            @Override public void fail(String message) {
                status.setText("读取失败：" + message + "\n点这里重试");
            }
        });
    }

    private void render(List<Comments.Item> items) {
        if (items.isEmpty()) {
            status.setText("还没有任何评论。");
            return;
        }
        int pinned = 0;
        for (Comments.Item item : items) if (item.pinned) pinned++;
        status.setText("共 " + items.size() + " 条评论" + (pinned > 0 ? " · 置顶 " + pinned + " 条" : ""));
        List<Comments.Item> sorted = new java.util.ArrayList<>(items);
        sorted.sort((a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            return Long.compare(b.createdAt, a.createdAt);
        });
        for (Comments.Item item : sorted) {
            list.addView(row(item));
        }
    }

    private View row(Comments.Item item) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(12), 0, dp(12));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView head = new TextView(this);
        head.setText(item.name + (item.email.isEmpty() ? "" : "  <" + item.email + ">"));
        head.setTextSize(13f);
        head.setTextColor(0xFF2B2B2E);
        head.setTypeface(head.getTypeface(), android.graphics.Typeface.BOLD);
        headRow.addView(head, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (item.pinned) {
            TextView badge = new TextView(this);
            badge.setText("置顶");
            badge.setTextSize(10f);
            badge.setTextColor(0xFFFFFFFF);
            badge.setBackgroundColor(0xFF9E3B2E);
            badge.setPadding(dp(5), dp(1), dp(5), dp(1));
            headRow.addView(badge);
        }
        box.addView(headRow);

        TextView meta = new TextView(this);
        meta.setText(item.page + " · " + fmt(item.createdAt));
        meta.setTextSize(10.5f);
        meta.setTextColor(0xFF8A8279);
        meta.setPadding(0, dp(3), 0, 0);
        box.addView(meta);

        TextView body = new TextView(this);
        body.setText(item.content);
        body.setTextSize(14f);
        body.setTextColor(0xFF3A3A3D);
        body.setLineSpacing(dp(3), 1f);
        body.setPadding(0, dp(7), 0, 0);
        body.setTextIsSelectable(true);
        box.addView(body);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        MaterialButton pin = new MaterialButton(this);
        pin.setText(item.pinned ? "取消置顶" : "置顶");
        pin.setTextSize(12f);
        pin.setAllCaps(false);
        pin.setTextColor(0xFF8C5A1E);
        pin.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        pin.setStrokeColor(android.content.res.ColorStateList.valueOf(0x338C5A1E));
        pin.setStrokeWidth(dp(1));
        pin.setCornerRadius(dp(10));
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        pinLp.topMargin = dp(8);
        pinLp.rightMargin = dp(8);
        pin.setLayoutParams(pinLp);
        pin.setOnClickListener(v -> togglePin(item));
        actions.addView(pin);

        MaterialButton del = new MaterialButton(this);
        del.setText("删除");
        del.setTextSize(12f);
        del.setAllCaps(false);
        del.setTextColor(0xFF9E3B2E);
        del.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        del.setStrokeColor(android.content.res.ColorStateList.valueOf(0x339E3B2E));
        del.setStrokeWidth(dp(1));
        del.setCornerRadius(dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        lp.topMargin = dp(8);
        del.setLayoutParams(lp);
        del.setOnClickListener(v -> confirmDelete(item));
        actions.addView(del);
        box.addView(actions);

        View line = new View(this);
        line.setBackgroundColor(0xFFEDEAE3);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lineLp.topMargin = dp(12);
        box.addView(line, lineLp);
        return box;
    }

    private void togglePin(Comments.Item item) {
        boolean target = !item.pinned;
        status.setText(target ? "正在置顶…" : "正在取消置顶…");
        Comments.setPinned(item.id, target, new Comments.DoneCb() {
            @Override public void ok() {
                Toast.makeText(CommentsAdminActivity.this, target ? "已置顶" : "已取消置顶",
                        Toast.LENGTH_SHORT).show();
                load();
            }

            @Override public void fail(String message) {
                status.setText("操作失败：" + message);
            }
        });
    }

    private void confirmDelete(Comments.Item item) {
        AppDialog.confirm(this, "删除这条评论？",
                item.name + "：" + (item.content.length() > 40
                        ? item.content.substring(0, 40) + "…" : item.content),
                "删除", true, () -> doDelete(item));
    }

    private void doDelete(Comments.Item item) {
        status.setText("正在删除…");
        Comments.delete(item.id, new Comments.DoneCb() {
            @Override public void ok() {
                Toast.makeText(CommentsAdminActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                load();
            }

            @Override public void fail(String message) {
                status.setText("删除失败：" + message);
            }
        });
    }

    private String fmt(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(ms));
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
