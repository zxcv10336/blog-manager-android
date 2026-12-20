package io.github.zxcv10336.blogadmin;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 注册用户一览：看注册天数、评论数，可以拉黑（禁令）或彻底删号。 */
public class UsersActivity extends BaseActivity {

    private LinearLayout list;
    private TextView state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_users);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        Account.init(this);
        if (!Account.canModerate()) {
            Toast.makeText(this, "只有博主和编辑能看注册用户", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        list = findViewById(R.id.users_list);
        state = findViewById(R.id.users_state);
        load();
    }

    private void load() {
        state.setText("读取中…");
        Comments.users(new Comments.UsersCb() {
            @Override public void ok(List<Comments.User> items) {
                int blocked = 0;
                for (Comments.User u : items) if (u.blocked) blocked++;
                state.setText("共 " + items.size() + " 个账号" + (blocked > 0 ? " · 已拉黑 " + blocked : ""));
                render(items);
            }

            @Override public void fail(String message) {
                state.setText("读取失败：" + message);
            }
        });
    }

    private void render(List<Comments.User> items) {
        list.removeAllViews();
        for (Comments.User u : items) list.addView(row(u));
    }

    private View row(final Comments.User u) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_sheet);
        int pad = dp(14);
        box.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView av = new TextView(this);
        av.setGravity(Gravity.CENTER);
        av.setIncludeFontPadding(false);
        Av.bind(av, u.name, u.avatar, 13f, u.role);
        head.addView(av, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(10);
        head.addView(col, clp);

        TextView name = new TextView(this);
        name.setText(u.name + (u.isAdmin() ? " · 博主" : (u.isEditor() ? " · 编辑" : "")));
        name.setTextSize(13.5f);
        name.setTextColor(Skin.ink(this));
        name.setTypeface(name.getTypeface(), Typeface.BOLD);
        col.addView(name);

        TextView meta = new TextView(this);
        long days = u.createdAt <= 0 ? 0 : Math.max(1,
                (System.currentTimeMillis() - u.createdAt) / 86400000L);
        meta.setText(u.email + "  ·  注册 " + days + " 天  ·  评论 " + u.comments);
        meta.setTextSize(10f);
        meta.setTextColor(Skin.inkSoft(this));
        meta.setPadding(0, dp(3), 0, 0);
        col.addView(meta);

        if (u.blocked) {
            TextView flag = new TextView(this);
            flag.setText("已拉黑" + (u.blockReason.isEmpty() ? "" : "：" + u.blockReason));
            flag.setTextSize(10f);
            flag.setTextColor(Skin.brand(this));
            flag.setPadding(0, dp(3), 0, 0);
            col.addView(flag);
        }
        box.addView(head);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(10), 0, 0);
        boolean self = u.uid.equals(Account.uid());
        boolean upper = Account.isAdmin() && !self && !u.isAdmin();
        if (upper) {
            // 三档等级收进一个入口，点开再选，避免一排按钮把行挤满
            actions.addView(chip("权限管理", Skin.brand(this), v -> askRole(u)));
        }
        if (!u.isAdmin() && !self && (Account.isAdmin() || !u.isEditor())) {
            final boolean muted = u.mutedUntil > System.currentTimeMillis();
            actions.addView(chip(muted ? "解除禁言" : "禁言 7 天",
                    Skin.warn(this), v -> toggleMute(u, muted ? 0 : 7)));
            actions.addView(chip(u.blocked ? "解除拉黑" : "拉黑",
                    Skin.warn(this), v -> toggleBlock(u)));
        }
        actions.addView(chip("发私信", Skin.brandDeep(this),
                v -> DmChatActivity.open(this, u.uid, u.name)));
        if (Account.isAdmin()) {
            actions.addView(chip("删除账号", Skin.brand(this), v -> askDelete(u)));
        }
        box.addView(actions);
        return box;
    }

    private TextView chip(String text, int color, View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11f);
        t.setTextColor(color);
        t.setBackgroundResource(R.drawable.bg_chip_line);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        t.setOnClickListener(click);
        return t;
    }

    /** 一个入口选等级：博主 / 编辑 / 读者，当前等级高亮。 */
    private void askRole(final Comments.User u) {
        final String[] roles = {"admin", "editor", "user"};
        final String[] labels = {"博主 · 全部权限", "编辑 · 审稿、删文、拉黑禁言", "读者 · 只能发说说和互动"};
        int cur = 2;
        for (int i = 0; i < roles.length; i++) if (roles[i].equals(u.role)) cur = i;
        new MaterialAlertDialogBuilder(this)
                .setTitle(u.name + " 的权限")
                .setSingleChoiceItems(labels, cur, (d, which) -> {
                    d.dismiss();
                    if (!roles[which].equals(u.role)) setRole(u, roles[which]);
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 设等级：只有博主能调，读/编/博三档。 */
    private void setRole(final Comments.User u, final String role) {
        if (u.role.equals(role)) return;
        String label = "user".equals(role) ? "读者" : ("editor".equals(role) ? "编辑" : "博主");
        AppDialog.confirm(this, "设为" + label + "？",
                "user".equals(role) ? u.name + " 只能发说说、评论、私信和投稿。"
                        : ("editor".equals(role)
                        ? u.name + " 可以审稿、删文章和说说、拉黑禁言，但进不了账号库和站点设置。"
                        : u.name + " 将获得全部后台权限。"),
                "设为" + label, true, () ->
                        Comments.setRole(u.uid, role, new Comments.DoneCb() {
                            @Override public void ok() {
                                Toast.makeText(UsersActivity.this, "已设为" + label,
                                        Toast.LENGTH_SHORT).show();
                                load();
                            }

                            @Override public void fail(String message) {
                                Toast.makeText(UsersActivity.this, "操作失败：" + message,
                                        Toast.LENGTH_SHORT).show();
                            }
                        }));
    }

    /** 禁言 / 解除禁言：days=0 解除。 */
    private void toggleMute(final Comments.User u, final int days) {
        AppDialog.confirm(this, days == 0 ? "解除禁言？" : "禁言 " + u.name + " " + days + " 天？",
                days == 0 ? "解除后可以正常发说说、评论、私信和投稿。"
                        : "禁言期间不能发说说、评论、私信和投稿，已发布内容不受影响。",
                days == 0 ? "解除" : "禁言", true, () ->
                        Comments.mute(u.uid, days, new Comments.DoneCb() {
                            @Override public void ok() {
                                Toast.makeText(UsersActivity.this,
                                        days == 0 ? "已解除禁言" : "已禁言", Toast.LENGTH_SHORT).show();
                                load();
                            }

                            @Override public void fail(String message) {
                                Toast.makeText(UsersActivity.this, "操作失败：" + message,
                                        Toast.LENGTH_SHORT).show();
                            }
                        }));
    }

    /** 设为博主 / 取消博主：走后端 grant，按邮箱改角色。 */
    private void toggleRole(final Comments.User u) {
        final boolean toAdmin = !u.isAdmin();
        if (u.email == null || u.email.isEmpty()) {
            Toast.makeText(this, "这个账号没有邮箱，改不了角色", Toast.LENGTH_SHORT).show();
            return;
        }
        if (u.email.equalsIgnoreCase(Account.email())) {
            Toast.makeText(this, "不能改自己的角色", Toast.LENGTH_SHORT).show();
            return;
        }
        AppDialog.confirm(this, toAdmin ? "设为博主？" : "取消博主？",
                toAdmin ? u.name + " 将获得置顶、删除评论和账号管理权限。"
                        : u.name + " 将失去后台管理权限。",
                toAdmin ? "设为博主" : "取消", toAdmin, () ->
                        Comments.grant(u.email, toAdmin ? "admin" : "user", new Comments.DoneCb() {
                            @Override public void ok() {
                                Toast.makeText(UsersActivity.this,
                                        toAdmin ? "已设为博主" : "已取消博主", Toast.LENGTH_SHORT).show();
                                load();
                            }

                            @Override public void fail(String message) {
                                Toast.makeText(UsersActivity.this, "操作失败：" + message,
                                        Toast.LENGTH_SHORT).show();
                            }
                        }));
    }

    private void toggleBlock(final Comments.User u) {
        if (u.isAdmin()) {
            Toast.makeText(this, "博主账号不能拉黑", Toast.LENGTH_SHORT).show();
            return;
        }
        if (u.blocked) {
            Comments.block(u.uid, false, "", new Comments.DoneCb() {
                @Override public void ok() {
                    Toast.makeText(UsersActivity.this, "已解除拉黑", Toast.LENGTH_SHORT).show();
                    load();
                }

                @Override public void fail(String message) {
                    Toast.makeText(UsersActivity.this, "操作失败：" + message, Toast.LENGTH_SHORT).show();
                }
            });
            return;
        }
        final EditText reason = new EditText(this);
        reason.setHint("原因，会写进黑名单（可留空）");
        reason.setInputType(InputType.TYPE_CLASS_TEXT);
        int pad = dp(18);
        reason.setPadding(pad, dp(6), pad, 0);
        new MaterialAlertDialogBuilder(this)
                .setTitle("拉黑 " + u.name + "？")
                .setMessage("拉黑后他会被踢下线，无法登录、评论、私信和投稿。")
                .setView(reason)
                .setNegativeButton("取消", null)
                .setPositiveButton("拉黑", (d, w) -> Comments.block(u.uid, true,
                        reason.getText().toString().trim(), new Comments.DoneCb() {
                            @Override public void ok() {
                                Toast.makeText(UsersActivity.this, "已拉黑", Toast.LENGTH_SHORT).show();
                                load();
                            }

                            @Override public void fail(String message) {
                                Toast.makeText(UsersActivity.this, "操作失败：" + message, Toast.LENGTH_SHORT).show();
                            }
                        }))
                .show();
    }

    private void askDelete(final Comments.User u) {
        if (u.isAdmin()) {
            Toast.makeText(this, "博主账号不能删除", Toast.LENGTH_SHORT).show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("删除账号 " + u.name + "？")
                .setMessage("账号、登录态、评论、私信、投稿会一起清掉，不能恢复。只想禁止发言就选拉黑。")
                .setNegativeButton("取消", null)
                .setPositiveButton("彻底删除", (d, w) -> Comments.userDelete(u.uid, new Comments.DoneCb() {
                    @Override public void ok() {
                        Toast.makeText(UsersActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                        load();
                    }

                    @Override public void fail(String message) {
                        Toast.makeText(UsersActivity.this, "删除失败：" + message, Toast.LENGTH_SHORT).show();
                    }
                }))
                .show();
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
