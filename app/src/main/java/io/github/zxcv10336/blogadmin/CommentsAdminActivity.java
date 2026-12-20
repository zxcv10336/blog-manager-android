package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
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
import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.UserCard;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 评论管理：登录博主账号后查看、置顶、删除全站评论。 */
public class CommentsAdminActivity extends BaseActivity {

    private LinearLayout list;
    private TextView status;
    private TextView acctState;
    private TextView acctLogin;
    private TextView acctLogout;
    private TextView acctPass;
    private TextView acctDm;
    private LinearLayout profileCard;
    private ImageView pcAvatar;
    private TextView pcName;
    private TextView pcBio;
    private MaterialToolbar toolbar;
    private int loadSeq = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_comments);

        toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.admin_list);
        status = findViewById(R.id.admin_status);
        status.setOnClickListener(v -> load());

        profileCard = findViewById(R.id.profile_card);
        pcAvatar = findViewById(R.id.pc_avatar);
        pcName = findViewById(R.id.pc_name);
        pcBio = findViewById(R.id.pc_bio);
        profileCard.setOnClickListener(v -> startActivity(new android.content.Intent(this, ProfileActivity.class)));

        acctState = findViewById(R.id.acct_state);
        acctLogin = findViewById(R.id.acct_login);
        acctLogout = findViewById(R.id.acct_logout);
        acctPass = findViewById(R.id.acct_pass);
        acctDm = findViewById(R.id.acct_dm);
        acctDm.setOnClickListener(v -> startActivity(new android.content.Intent(this, DmActivity.class)));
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

    /** 登录后显示资料卡；主页标题按角色切换，普通账号只看个人信息。 */
    private void paintProfileCard(boolean in) {
        profileCard.setVisibility(in ? View.VISIBLE : View.GONE);
        if (toolbar != null) toolbar.setTitle(in && !Account.canModerate() ? "个人中心" : "评论管理");
        if (!in) return;
        pcName.setText(Account.name()
                + (Account.roleLabel().isEmpty() ? "" : " · " + Account.roleLabel()));
        pcBio.setText(Account.bio().isEmpty() ? "还没写自我介绍，点这里完善。" : Account.bio());
        String av = Account.avatar();
        if (av == null || av.isEmpty()) {
            pcAvatar.setImageResource(R.drawable.bg_avatar);
        } else {
            try {
                String pure = av.contains(",") ? av.substring(av.indexOf(',') + 1) : av;
                byte[] bytes = android.util.Base64.decode(pure, android.util.Base64.DEFAULT);
                android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bmp != null) {
                    androidx.core.graphics.drawable.RoundedBitmapDrawable d =
                            androidx.core.graphics.drawable.RoundedBitmapDrawableFactory.create(getResources(), bmp);
                    d.setCircular(true);
                    pcAvatar.setImageDrawable(d);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private void paintAccount() {
        boolean in = Account.loggedIn();
        paintProfileCard(in);
        if (in) {
            acctState.setText("已登录 · " + Account.displayName()
                    + (Account.roleLabel().isEmpty() ? "" : " · " + Account.roleLabel()));
            acctLogin.setVisibility(View.GONE);
            acctLogout.setVisibility(View.VISIBLE);
            acctPass.setVisibility(View.VISIBLE);
            acctDm.setVisibility(View.VISIBLE);
        } else {
            acctState.setText(Comments.ADMIN_TOKEN.isEmpty() ? "未登录 · 登录后可管理评论" : "未登录 · 可先用内置令牌");
            acctLogin.setVisibility(View.VISIBLE);
            acctLogout.setVisibility(View.GONE);
            acctPass.setVisibility(View.GONE);
            acctDm.setVisibility(View.GONE);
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
        // 未登录 App 账号时也能用内置管理令牌读评论，不再一进来就空白
        if (!Account.canModerate() && Comments.ADMIN_TOKEN.isEmpty()) {
            status.setVisibility(View.GONE);
            list.setVisibility(View.GONE);
            return;
        }
        status.setVisibility(View.VISIBLE);
        list.setVisibility(View.VISIBLE);
        status.setText("正在读取评论…");
        list.removeAllViews();
        // 并发刷新只认最后一次请求，避免同一条评论被渲染两遍
        final int seq = ++loadSeq;
        Comments.loadAll(new Comments.ListCb() {
            @Override public void ok(List<Comments.Item> items) {
                if (seq != loadSeq) return;
                render(items);
            }

            @Override public void fail(String message) {
                if (seq != loadSeq) return;
                status.setText("读取失败：" + message + "\n点这里重试");
            }
        });
    }

    private void render(List<Comments.Item> items) {
        if (items.isEmpty()) {
            status.setText("还没有任何评论。");
            return;
        }
        list.removeAllViews();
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

        TextView av = new TextView(this);
        av.setGravity(android.view.Gravity.CENTER);
        av.setIncludeFontPadding(false);
        Av.bind(av, item.name, item.avatar, 13f);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(32), dp(32));
        avLp.rightMargin = dp(9);
        av.setOnClickListener(v -> UserPageActivity.open(this, item.uid, item.name));
        headRow.addView(av, avLp);

        TextView head = new TextView(this);
        head.setText(item.name + (item.isReply() ? "  回复 @" + item.replyToName : "")
                + (item.email.isEmpty() ? "" : "  <" + item.email + ">"));
        head.setTextSize(13f);
        head.setTextColor(Skin.ink(this));
        head.setTypeface(head.getTypeface(), android.graphics.Typeface.BOLD);
        head.setOnClickListener(v -> UserPageActivity.open(this, item.uid, item.name));
        headRow.addView(head, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (item.pinned) {
            TextView badge = new TextView(this);
            badge.setText("置顶");
            badge.setTextSize(10f);
            badge.setTextColor(0xFFFFFFFF);
            badge.setBackgroundColor(Skin.brand(this));
            badge.setPadding(dp(5), dp(1), dp(5), dp(1));
            headRow.addView(badge);
        }
        box.addView(headRow);

        TextView meta = new TextView(this);
        meta.setText(item.page + " · " + fmt(item.createdAt) + "\n" + sourceLine(item));
        meta.setTextSize(10.5f);
        meta.setTextColor(Skin.inkSoft(this));
        meta.setPadding(0, dp(3), 0, 0);
        box.addView(meta);

        TextView body = new TextView(this);
        body.setText(item.content);
        body.setTextSize(14f);
        body.setTextColor(Skin.ink(this));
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
        pin.setTextColor(Skin.warn(this));
        pin.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        pin.setStrokeColor(android.content.res.ColorStateList.valueOf(Skin.alpha(Skin.brand(this), 0.2f)));
        pin.setStrokeWidth(dp(1));
        pin.setCornerRadius(dp(10));
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        pinLp.topMargin = dp(8);
        pinLp.rightMargin = dp(8);
        pin.setLayoutParams(pinLp);
        pin.setOnClickListener(v -> togglePin(item));
        actions.addView(pin);

        MaterialButton reply = new MaterialButton(this);
        reply.setText("回复");
        reply.setTextSize(12f);
        reply.setAllCaps(false);
        reply.setTextColor(Skin.ok(this));
        reply.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        reply.setStrokeColor(android.content.res.ColorStateList.valueOf(0x332B6B5A));
        reply.setStrokeWidth(dp(1));
        reply.setCornerRadius(dp(10));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(34));
        rlp.topMargin = dp(8);
        rlp.rightMargin = dp(8);
        reply.setLayoutParams(rlp);
        reply.setOnClickListener(v -> replyTo(item));
        actions.addView(reply);

        MaterialButton del = new MaterialButton(this);
        del.setText("删除");
        del.setTextSize(12f);
        del.setAllCaps(false);
        del.setTextColor(Skin.brand(this));
        del.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        del.setStrokeColor(android.content.res.ColorStateList.valueOf(Skin.alpha(Skin.brand(this), 0.2f)));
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
        line.setBackgroundColor(Skin.line(this));
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lineLp.topMargin = dp(12);
        box.addView(line, lineLp);
        return box;
    }

    /** 博主回复某条评论，对方会在 App / 网页收到消息提醒。 */
    private void replyTo(Comments.Item item) {
        AppDialog.prompt(this, "回复 " + item.name,
                item.content.length() > 40 ? item.content.substring(0, 40) + "…" : item.content,
                "写回复…", "", (dlg, text) -> {
                    dlg.dismiss();
                    status.setText("正在发送回复…");
                    Comments.post(this, item.page, Account.name(), Account.email(), text, item.id, new Comments.OneCb() {
                        @Override public void ok(Comments.Item posted) {
                            Toast.makeText(CommentsAdminActivity.this, "回复已发出", Toast.LENGTH_SHORT).show();
                            load();
                        }

                        @Override public void fail(String message) {
                            status.setText("回复失败：" + message);
                        }
                    });
                });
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

    private String sourceLine(Comments.Item it) {
        StringBuilder sb = new StringBuilder();
        if (!it.ip.isEmpty()) sb.append(it.ip);
        String geo = join(it.city, it.region, it.country);
        if (!geo.isEmpty()) { if (sb.length() > 0) sb.append(" · "); sb.append(geo); }
        if (sb.length() == 0) sb.append("无来源信息");
        if (!it.client.isEmpty()) sb.append(" · ").append("android".equals(it.client) ? "App" : "网页");
        if (!it.ua.isEmpty()) sb.append(" · ").append(it.ua.length() > 48 ? it.ua.substring(0, 48) + "…" : it.ua);
        return sb.toString();
    }

    private String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(p);
        }
        return sb.toString();
    }

    private String fmt(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(ms));
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
