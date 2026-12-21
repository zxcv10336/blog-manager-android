package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 关注 / 粉丝名单：谁关注了谁。每一行都能直接关注、取消关注或回关，
 * 点昵称进对方主页。
 */
public class FollowListActivity extends BaseActivity {

    private static final String EXTRA_UID = "uid";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_FANS = "fans";

    private TextView state;
    private LinearLayout list;
    private String uid = "";
    private String nick = "";
    private boolean fans = false;

    public static void open(Context ctx, String uid, String name, boolean fans) {
        Intent i = new Intent(ctx, FollowListActivity.class);
        i.putExtra(EXTRA_UID, uid == null ? "" : uid);
        i.putExtra(EXTRA_NAME, name == null ? "" : name);
        i.putExtra(EXTRA_FANS, fans);
        ctx.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_follow_list);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        uid = getIntent().getStringExtra(EXTRA_UID);
        nick = getIntent().getStringExtra(EXTRA_NAME);
        fans = getIntent().getBooleanExtra(EXTRA_FANS, false);
        if (uid == null) uid = "";
        if (nick == null) nick = "";

        state = findViewById(R.id.fl_state);
        list = findViewById(R.id.fl_list);
        toolbar.setTitle((nick.isEmpty() ? "TA" : nick) + (fans ? " 的粉丝" : " 的关注"));
        load();
    }

    private void load() {
        state.setText("读取中…");
        list.removeAllViews();
        Comments.followList(uid, fans ? "followers" : "following", new Comments.FollowListCb() {
            @Override public void ok(Comments.FollowList fl) {
                state.setText(fl.items.isEmpty()
                        ? (fans ? "还没有粉丝。写好文章、多发说说，读者自然会来。" : "还没有关注任何人。")
                        : (fans ? "共 " + fl.items.size() + " 位粉丝" : "共关注 " + fl.items.size() + " 人"));
                for (Comments.FollowUser f : fl.items) list.addView(row(f));
            }

            @Override public void fail(String message) {
                state.setText("读取失败：" + message);
            }
        });
    }

    private View row(final Comments.FollowUser f) {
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
        Av.bind(av, f.name, f.avatar, 13f, f.role);
        head.addView(av, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(10);
        head.addView(col, clp);

        TextView name = new TextView(this);
        name.setText(f.name + ("admin".equals(f.role) ? " · 博主" : ("editor".equals(f.role) ? " · 编辑" : "")));
        name.setTextSize(13.5f);
        name.setTextColor(Skin.ink(this));
        name.setTypeface(name.getTypeface(), Typeface.BOLD);
        col.addView(name);

        long days = f.createdAt <= 0 ? 0 : Math.max(1,
                (System.currentTimeMillis() - f.createdAt) / 86400000L);
        TextView meta = new TextView(this);
        String rel = f.mutual ? "互相关注" : (f.following ? "已关注" : (f.followedBy ? "关注了你" : ""));
        String line = (f.bio == null || f.bio.isEmpty() ? "" : f.bio);
        StringBuilder sb = new StringBuilder();
        if (!line.isEmpty()) sb.append(line);
        if (days > 0) sb.append(sb.length() > 0 ? "  ·  " : "").append("加入 ").append(days).append(" 天");
        if (!rel.isEmpty()) sb.append(sb.length() > 0 ? "  ·  " : "").append(rel);
        meta.setText(sb.toString());
        meta.setTextSize(10f);
        meta.setTextColor(Skin.inkSoft(this));
        meta.setPadding(0, dp(3), 0, 0);
        meta.setMaxLines(2);
        col.addView(meta);

        if (!f.self) head.addView(btn(f));
        box.addView(head);

        box.setOnClickListener(v -> UserPageActivity.open(this, f.uid, f.name));
        return box;
    }

    private TextView btn(final Comments.FollowUser f) {
        final boolean on = f.following;
        String label = f.mutual ? "互关" : (on ? "已关注" : (f.followedBy ? "回关" : "关注"));
        final TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(11.5f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(6), dp(14), dp(6));
        t.setTextColor(on ? Skin.inkSoft(this) : 0xFFFFFFFF);
        t.setBackgroundResource(on ? R.drawable.bg_glass_btn_outline : R.drawable.bg_pill_brand);
        t.setOnClickListener(v -> {
            if (!Account.loggedIn()) {
                Toast.makeText(this, "登录后才能关注", Toast.LENGTH_SHORT).show();
                return;
            }
            final boolean next = !f.following;
            final boolean wasFollowing = f.following;
            final boolean wasMutual = f.mutual;
            // 按钮当场变，不等网络：关注/回关/取消关注都在手指离开时生效
            f.following = next;
            f.mutual = next && f.followedBy;
            paintBtn(t, f);
            Comments.follow(f.uid, next, new Comments.DoneCb() {
                @Override public void ok() {
                    f.following = next;
                    f.mutual = next && f.followedBy;
                    paintBtn(t, f);
                    Toast.makeText(FollowListActivity.this,
                            next ? (f.mutual ? "已互相关注，可以随便聊了" : "已关注") : "已取消关注",
                            Toast.LENGTH_SHORT).show();
                }

                @Override public void fail(String message) {
                    f.following = wasFollowing;
                    f.mutual = wasMutual;
                    paintBtn(t, f);
                    Toast.makeText(FollowListActivity.this, message, Toast.LENGTH_SHORT).show();
                }
            });
        });
        return t;
    }

    /** 一颗按钮的字和颜色只跟着关系走，乐观更新和回滚都用它。 */
    private void paintBtn(TextView t, Comments.FollowUser f) {
        boolean on = f.following;
        t.setText(f.mutual ? "互关" : (on ? "已关注" : (f.followedBy ? "回关" : "关注")));
        t.setTextColor(on ? Skin.inkSoft(this) : 0xFFFFFFFF);
        t.setBackgroundResource(on ? R.drawable.bg_glass_btn_outline : R.drawable.bg_pill_brand);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
