package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.MomentActions;
import io.github.zxcv10336.blogadmin.ui.Pics;

/**
 * 读者个人主页：头像、昵称、注册天数、自我介绍，下面分「文章」「说说」两块，
 * 只显示已经审核上线的投稿，点文章直接读，点说说里的头像回到对方主页。
 */
public class UserPageActivity extends BaseActivity {

    private static final String EXTRA_UID = "uid";
    private static final String EXTRA_NAME = "name";
    private static final String EXTRA_TAB = "tab";

    private TextView av;
    private TextView name;
    private TextView meta;
    private TextView bio;
    private TextView dm;
    private TextView tabPosts;
    private TextView tabMoments;
    private TextView tabForwards;
    private TextView tabLikes;
    private TextView tabComments;
    private TextView tabFavs;
    private TextView follow;
    private TextView followingBtn;
    private TextView fansBtn;
    private TextView state;
    private LinearLayout list;

    private String uid = "";
    private String nick = "";
    private Comments.UserPage page;
    /** 六个分栏：文章 / 说说 / 转发 / 点赞 / 评论 / 收藏 */
    private int tab = 0;
    private String pendingTab = "";
    private int wantTab = -1;
    /** 看的是不是自己的主页：自己的说说在这里能删，别人的只能作者本人或博主删。 */
    private boolean self = false;

    public static void open(Context ctx, String uid, String name) {
        openAt(ctx, uid, name, -1);
    }

    /** 带分栏：-1 默认，1 = 说说、3 = 点赞……通知点进来用 */
    public static void openAt(Context ctx, String uid, String name, int tab) {
        Intent i = new Intent(ctx, UserPageActivity.class);
        i.putExtra(EXTRA_UID, uid == null ? "" : uid);
        i.putExtra(EXTRA_NAME, name == null ? "" : name);
        i.putExtra(EXTRA_TAB, tab);
        ctx.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_user_page);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        av = findViewById(R.id.up_av);
        name = findViewById(R.id.up_name);
        meta = findViewById(R.id.up_meta);
        bio = findViewById(R.id.up_bio);
        dm = findViewById(R.id.up_dm);
        tabPosts = findViewById(R.id.up_tab_posts);
        tabMoments = findViewById(R.id.up_tab_moments);
        tabForwards = findViewById(R.id.up_tab_forwards);
        tabLikes = findViewById(R.id.up_tab_likes);
        tabComments = findViewById(R.id.up_tab_comments);
        tabFavs = findViewById(R.id.up_tab_favs);
        follow = findViewById(R.id.up_follow);
        followingBtn = findViewById(R.id.up_following);
        fansBtn = findViewById(R.id.up_fans);
        state = findViewById(R.id.up_state);
        list = findViewById(R.id.up_list);

        uid = getIntent().getStringExtra(EXTRA_UID);
        nick = getIntent().getStringExtra(EXTRA_NAME);
        wantTab = getIntent().getIntExtra(EXTRA_TAB, -1);
        if (uid == null) uid = "";
        if (nick == null) nick = "";
        if (!nick.isEmpty()) {
            name.setText(nick);
            Av.bind(av, nick, "", 21f);
            toolbar.setTitle(nick + " 的主页");
        }
        dm.setVisibility(View.GONE);

        tabPosts.setOnClickListener(v -> select(0));
        tabMoments.setOnClickListener(v -> select(1));
        tabForwards.setOnClickListener(v -> select(2));
        tabLikes.setOnClickListener(v -> select(3));
        tabComments.setOnClickListener(v -> select(4));
        tabFavs.setOnClickListener(v -> select(5));

        state.setText("读取中…");
        loadPage();
    }

    private void loadPage() {
        Comments.userPage(uid, nick, new Comments.UserPageCb() {
            @Override public void ok(Comments.UserPage p) {
                page = p;
                bind();
            }

            @Override public void fail(String message) {
                state.setText("读取失败：" + message);
            }
        });
    }

    private void bind() {
        if (page == null) return;
        Comments.Card u = page.user;
        uid = u.uid.isEmpty() ? uid : u.uid;
        Av.bind(av, u.name, u.avatar, 21f, u.role);
        name.setText(u.name.isEmpty() ? "读者" : u.name);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setTitle(
                (u.name.isEmpty() ? "读者" : u.name) + " 的主页");

        StringBuilder sb = new StringBuilder();
        if (u.isAdmin()) sb.append("博主");
        else if (u.isEditor()) sb.append("编辑");
        if (u.mutedUntil > System.currentTimeMillis()) {
            sb.append(sb.length() > 0 ? " · " : "").append("已禁言至 ")
                    .append(new SimpleDateFormat("MM-dd", Locale.CHINA).format(new Date(u.mutedUntil)));
        }
        long days = u.createdAt > 0
                ? Math.max(1, (System.currentTimeMillis() - u.createdAt) / 86400000L + 1) : 0;
        if (days > 0) sb.append(sb.length() > 0 ? " · " : "").append("加入第 ").append(days).append(" 天");
        if (u.createdAt > 0) {
            sb.append(sb.length() > 0 ? " · " : "")
                    .append(new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date(u.createdAt)))
                    .append(" 注册");
        }
        meta.setText(sb.toString());
        bio.setText(u.bio == null || u.bio.isEmpty() ? "还没有写自我介绍。" : u.bio);

        // 关注 / 粉丝：所有人的名单都公开，点进去能直接关注或回关
        followingBtn.setText("关注 " + page.followCount);
        fansBtn.setText("粉丝 " + page.fansCount);
        findViewById(R.id.up_stats).setVisibility(u.uid.isEmpty() ? View.GONE : View.VISIBLE);
        followingBtn.setOnClickListener(v -> {
            if (u.uid.isEmpty()) return;
            FollowListActivity.open(this, u.uid, u.name, false);
        });
        fansBtn.setOnClickListener(v -> {
            if (u.uid.isEmpty()) return;
            FollowListActivity.open(this, u.uid, u.name, true);
        });

        self = Account.loggedIn() && !u.uid.isEmpty() && u.uid.equals(Account.uid());
        if (self || u.uid.isEmpty()) {
            dm.setVisibility(View.GONE);
        } else {
            dm.setVisibility(View.VISIBLE);
            dm.setOnClickListener(v -> {
                if (!Account.loggedIn()) {
                    Toast.makeText(this, "登录后才能私信", Toast.LENGTH_SHORT).show();
                    return;
                }
                DmChatActivity.open(this, u.uid, u.name);
            });
        }

        tabPosts.setText("文章 " + page.posts.size());
        tabMoments.setText("说说 " + page.moments.size());
        tabForwards.setText("转发 " + page.forwards.size());
        tabLikes.setText("点赞 " + page.likes.size());
        tabComments.setText("评论 " + page.comments.size());
        tabFavs.setText("收藏 " + page.favs.size());
        // 隐私关掉的那几栏直接藏起来，别让人点进去看到一句「不可见」
        tabForwards.setVisibility(page.showForwards ? View.VISIBLE : View.GONE);
        tabLikes.setVisibility(page.showLikes ? View.VISIBLE : View.GONE);
        tabComments.setVisibility(page.showComments ? View.VISIBLE : View.GONE);
        tabFavs.setVisibility(page.showFavs ? View.VISIBLE : View.GONE);

        paintMod(u);
        // 关注按钮不再看登录态，也不能被「博主可看全部」的 self 误伤：
        // 只有真的是自己（isMe）才不显示，博主看别人照样能关注。
        boolean mine = page.isMe || (Account.loggedIn() && !u.uid.isEmpty() && u.uid.equals(Account.uid()));
        boolean showFollow = !mine && !u.uid.isEmpty();
        follow.setVisibility(showFollow ? View.VISIBLE : View.GONE);
        if (showFollow) paintFollow();
        paintTabs();
        render();
        if (wantTab >= 0 && wantTab <= 5) {
            int t = wantTab;
            wantTab = -1;
            select(t);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从关注名单、自己「我的」回来都重新拉一次：关注数、粉丝数、按钮状态跟着变
        if (page != null) {
            if (self) {
                Account.init(this);
                Av.bind(av, Account.name(), Account.avatar(), 21f, Account.role());
                name.setText(Account.name().isEmpty() ? "读者" : Account.name());
            }
            loadPage();
        }
    }

    /** 管理条：博主管所有人，编辑只能管普通读者；博主账号不能被禁言拉黑。 */
    private void paintMod(Comments.Card u) {
        LinearLayout mod = findViewById(R.id.up_mod);
        if (mod == null) return;
        mod.removeAllViews();
        boolean staff = Account.loggedIn() && Account.canModerate()
                && !Prefs.get(this).readerMode();
        if (!staff || self || u.uid.isEmpty() || u.isAdmin()
                || (u.isEditor() && !Account.isAdmin())) {
            mod.setVisibility(View.GONE);
            return;
        }
        final boolean muted = u.mutedUntil > System.currentTimeMillis();
        mod.setVisibility(View.VISIBLE);
        mod.addView(chip(muted ? "解除禁言" : "禁言 7 天", v -> askMute(u, muted ? 0 : 7)));
        if (!muted) mod.addView(chip("禁言 1 天", v -> askMute(u, 1)));
        mod.addView(chip("拉黑", v -> askBlock(u)));
    }

    private TextView chip(String text, View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11.5f);
        t.setTextColor(Skin.brand(this));
        t.setBackgroundResource(R.drawable.bg_glass_btn_outline);
        int pad = Math.round(getResources().getDisplayMetrics().density * 10);
        t.setPadding(pad, Math.round(pad * 0.5f), pad, Math.round(pad * 0.5f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = Math.round(getResources().getDisplayMetrics().density * 8);
        t.setLayoutParams(lp);
        t.setOnClickListener(click);
        return t;
    }

    private void askMute(final Comments.Card u, final int days) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(days == 0 ? "解除禁言？" : "禁言 " + u.name + " " + days + " 天？")
                .setMessage(days == 0 ? "解除后可以正常发说说、评论、私信和投稿。"
                        : "禁言期间不能发说说、评论、私信和投稿，已经发出去的内容不受影响。")
                .setNegativeButton("算了", null)
                .setPositiveButton(days == 0 ? "解除" : "禁言", (d, w) ->
                        Comments.mute(u.uid, days, new Comments.DoneCb() {
                            @Override public void ok() {
                                Toast.makeText(UserPageActivity.this,
                                        days == 0 ? "已解除禁言" : "已禁言", Toast.LENGTH_SHORT).show();
                                loadPage();
                            }

                            @Override public void fail(String message) {
                                Toast.makeText(UserPageActivity.this,
                                        "操作失败：" + message, Toast.LENGTH_SHORT).show();
                            }
                        }))
                .show();
    }

    private void askBlock(final Comments.Card u) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("拉黑 " + u.name + "？")
                .setMessage("拉黑后会踢下线，不能登录、评论、私信和投稿。只想让他安静几天用禁言。")
                .setNegativeButton("算了", null)
                .setPositiveButton("拉黑", (d, w) -> Comments.block(u.uid, true, "",
                        new Comments.DoneCb() {
                            @Override public void ok() {
                                Toast.makeText(UserPageActivity.this, "已拉黑", Toast.LENGTH_SHORT).show();
                                loadPage();
                            }

                            @Override public void fail(String message) {
                                Toast.makeText(UserPageActivity.this,
                                        "操作失败：" + message, Toast.LENGTH_SHORT).show();
                            }
                        }))
                .show();
    }

    private boolean canDeleteForward(Comments.Moment m) {
        if (!m.isForward()) return false;
        if (!Account.loggedIn()) return false;
        if (Prefs.get(this).readerMode()) return false;
        return Account.canModerate() || Account.uid().equals(m.uid);
    }

    private void confirmDeleteForward(Comments.Moment m) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("删掉这条转发？")
                .setNegativeButton("留着", null)
                .setPositiveButton("删除", (d, w) -> Comments.forwardDelete(m.id, new Comments.DoneCb() {
                    @Override public void ok() {
                        Toast.makeText(UserPageActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                        loadPage();
                    }

                    @Override public void fail(String message) {
                        Toast.makeText(UserPageActivity.this, "删除失败：" + message, Toast.LENGTH_SHORT).show();
                    }
                }))
                .show();
    }

    private boolean canDeleteMoment(Comments.Moment m) {
        if (!Account.loggedIn()) return false;
        if (Prefs.get(this).readerMode()) return false;
        if (Account.canModerate()) return true;
        return Account.uid().equals(m.uid);
    }

    private void confirmDeleteMoment(Comments.Moment m) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("删掉这条说说？")
                .setMessage("删除后官网和主页都会消失。")
                .setNegativeButton("留着", null)
                .setPositiveButton("删除", (d, w) -> Comments.momentDelete(m.id, new Comments.DoneCb() {
                    @Override public void ok() {
                        Toast.makeText(UserPageActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                        loadPage();
                    }

                    @Override public void fail(String message) {
                        Toast.makeText(UserPageActivity.this, "删除失败：" + message, Toast.LENGTH_SHORT).show();
                    }
                }))
                .show();
    }

    private void select(int which) {
        tab = which;
        paintTabs();
        render();
    }

    private void paintFollow() {
        if (!page.following) {
            follow.setText(page.followedBy ? "回关" : "关注");
            follow.setBackgroundResource(R.drawable.bg_pill_brand);
            follow.setTextColor(getColor(R.color.on_brand));
        } else {
            follow.setText(page.mutual ? "已互关" : "已关注");
            follow.setBackgroundResource(R.drawable.bg_glass_btn_outline);
            follow.setTextColor(getColor(R.color.ink_soft));
        }
        follow.setOnClickListener(v -> {
            if (!Account.loggedIn()) {
                Toast.makeText(this, "登录后才能关注", Toast.LENGTH_SHORT).show();
                startActivity(new Intent(this, LoginActivity.class));
                return;
            }
            // 已经关注了就别再静默取消：弹一句确认，明确给出「取消关注」
            if (page.following) {
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("取消关注")
                        .setMessage("不再关注 " + (page.user.name.isEmpty() ? "TA" : page.user.name) + "？")
                        .setNegativeButton("再想想", null)
                        .setPositiveButton("取消关注", (d, w) -> doFollow(false))
                        .show();
                return;
            }
            doFollow(true);
        });
    }

    private void doFollow(boolean target) {
        // 先改按钮再发请求：点下去当场变「已关注 / 已互关」，失败才退回原样
        final boolean wasFollowing = page.following;
        final boolean wasMutual = page.mutual;
        final int wasFans = page.fansCount;
        page.following = target;
        if (!target) page.mutual = false;
        page.fansCount = Math.max(0, wasFans + (target ? 1 : -1));
        fansBtn.setText("粉丝 " + page.fansCount);
        paintFollow();
        Comments.follow(page.user.uid, target, new Comments.DoneCb() {
            @Override public void ok() {
                page.following = target;
                page.mutual = target && page.followedBy;
                paintFollow();
                Toast.makeText(UserPageActivity.this,
                        target ? (page.followedBy ? "已回关，可以随便聊了" : "已关注") : "已取消关注",
                        Toast.LENGTH_SHORT).show();
            }

            @Override public void fail(String message) {
                page.following = wasFollowing;
                page.mutual = wasMutual;
                page.fansCount = wasFans;
                fansBtn.setText("粉丝 " + page.fansCount);
                paintFollow();
                Toast.makeText(UserPageActivity.this, "操作失败：" + message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void paintTabs() {
        TextView[] all = {tabPosts, tabMoments, tabForwards, tabLikes, tabComments, tabFavs};
        for (int i = 0; i < all.length; i++) {
            TextView t = all[i];
            if (t == null) continue;
            boolean on = i == tab;
            if (on) {
                t.setBackgroundResource(R.drawable.bg_pill_brand);
                t.setTextColor(getColor(R.color.on_brand));
                t.setTextSize(12f);
                t.setTypeface(null, android.graphics.Typeface.BOLD);
            } else {
                t.setBackground(null);
                t.setTextColor(getColor(R.color.ink_faint));
                t.setTypeface(null, android.graphics.Typeface.NORMAL);
            }
        }
    }

    private void render() {
        list.removeAllViews();
        if (page == null) return;
        if (tab == 0) {
            if (page.posts.isEmpty()) { state.setText("还没有上线的文章"); return; }
            state.setText("已上线 " + page.posts.size() + " 篇");
            for (Comments.Submit p : page.posts) list.addView(postRow(p));
            return;
        }
        if (tab == 1) {
            if (page.moments.isEmpty()) { state.setText("还没有上线的说说"); return; }
            state.setText("已上线 " + page.moments.size() + " 条");
            for (Comments.Moment m : page.moments) list.addView(momentRow(m, true));
            return;
        }
        if (tab == 2) {
            if (page.forwards.isEmpty()) { state.setText("还没有转发过说说"); return; }
            state.setText("转发 " + page.forwards.size() + " 条");
            for (Comments.Moment m : page.forwards) list.addView(momentRow(m, false));
            return;
        }
        if (tab == 3) {
            if (page.likes.isEmpty()) { state.setText("还没有点过赞"); return; }
            state.setText("赞过 " + page.likes.size() + " 条");
            for (Comments.Moment m : page.likes) list.addView(momentRow(m, false));
            return;
        }
        if (tab == 4) {
            if (page.comments.isEmpty()) { state.setText("还没有评论过说说"); return; }
            state.setText("评论 " + page.comments.size() + " 条");
            for (Comments.MomentComment c : page.comments) list.addView(commentRow(c));
            return;
        }
        if (page.favs.isEmpty()) { state.setText("还没有收藏过说说"); return; }
        state.setText("收藏 " + page.favs.size() + " 条");
        for (Comments.Moment m : page.favs) list.addView(momentRow(m, false));
    }

    private View commentRow(Comments.MomentComment c) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_card);
        int pad = dp(16);
        box.setPadding(pad, dp(14), pad, dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(18), dp(10), dp(18), 0);
        box.setLayoutParams(lp);

        TextView t = new TextView(this);
        t.setText(c.text);
        t.setTextColor(getColor(R.color.ink));
        t.setTextSize(13f);
        t.setLineSpacing(dp(4), 1f);
        box.addView(t);

        if (c.onText != null && !c.onText.isEmpty()) {
            TextView q = new TextView(this);
            q.setText("原说说：" + c.onText);
            q.setTextColor(getColor(R.color.ink_faint));
            q.setTextSize(11f);
            q.setMaxLines(2);
            q.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            qp.topMargin = dp(8);
            q.setLayoutParams(qp);
            box.addView(q);
        }

        TextView d = new TextView(this);
        d.setText(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(c.createdAt)));
        d.setTextColor(getColor(R.color.ink_faint));
        d.setTextSize(10f);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dp2.topMargin = dp(8);
        d.setLayoutParams(dp2);
        box.addView(d);

        if (Account.loggedIn() && (Account.canModerate() || c.uid.equals(Account.uid()))) {
            box.setOnLongClickListener(v -> {
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("删掉这条评论？")
                        .setNegativeButton("留着", null)
                        .setPositiveButton("删除", (x, y) -> Comments.momentCommentDel(c.id, new Comments.DoneCb() {
                            @Override public void ok() {
                                Toast.makeText(UserPageActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                                loadPage();
                            }

                            @Override public void fail(String message) {
                                Toast.makeText(UserPageActivity.this, "删除失败：" + message, Toast.LENGTH_SHORT).show();
                            }
                        }))
                        .show();
                return true;
            });
        }
        return box;
    }

    private View postRow(Comments.Submit p) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_card);
        int pad = dp(16);
        box.setPadding(pad, dp(14), pad, dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(18), dp(10), dp(18), 0);
        box.setLayoutParams(lp);

        TextView t = new TextView(this);
        t.setText(p.title.isEmpty() ? "无标题" : p.title);
        t.setTextColor(getColor(R.color.ink));
        t.setTextSize(14.5f);
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(t);

        if (p.intro != null && !p.intro.isEmpty()) {
            TextView s = new TextView(this);
            s.setText(p.intro);
            s.setTextColor(getColor(R.color.ink_soft));
            s.setTextSize(12f);
            s.setLineSpacing(dp(3), 1f);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            sp.topMargin = dp(7);
            s.setLayoutParams(sp);
            s.setMaxLines(3);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            box.addView(s);
        }

        TextView d = new TextView(this);
        d.setText(new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date(p.createdAt)));
        d.setTextColor(getColor(R.color.ink_faint));
        d.setTextSize(10f);
        LinearLayout.LayoutParams dp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        dp2.topMargin = dp(8);
        d.setLayoutParams(dp2);
        box.addView(d);

        box.setOnClickListener(v -> {
            String path = p.publishedPath == null ? "" : p.publishedPath;
            String url = path.isEmpty() ? App.siteBase() + "/" : (path.startsWith("http")
                    ? path : App.siteBase() + (path.startsWith("/") ? path : "/" + path));
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
            } catch (Exception e) {
                Toast.makeText(this, "打不开链接", Toast.LENGTH_SHORT).show();
            }
        });
        return box;
    }

    private View momentRow(Comments.Moment m, boolean ownMoments) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_card);
        int pad = dp(16);
        box.setPadding(pad, dp(14), pad, dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(18), dp(10), dp(18), 0);
        box.setLayoutParams(lp);

        if (m.isForward()) {
            TextView fw = new TextView(this);
            fw.setText("转发了 " + (m.srcName.isEmpty() ? "一条说说" : m.srcName + " 的说说"));
            fw.setTextColor(getColor(R.color.brand));
            fw.setTextSize(10.5f);
            fw.setTypeface(null, android.graphics.Typeface.BOLD);
            box.addView(fw);
        } else if (!ownMoments) {
            TextView from = new TextView(this);
            from.setText("来自 " + (m.name.isEmpty() ? "读者" : m.name));
            from.setTextColor(getColor(R.color.ink_faint));
            from.setTextSize(10f);
            box.addView(from);
        }

        String vis = MomentActions.visLabel(m.vis == null ? "" : m.vis);
        if (!vis.isEmpty()) {
            TextView chip = new TextView(this);
            chip.setText(vis);
            chip.setTextSize(9.5f);
            chip.setTextColor(getColor(R.color.ink_faint));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(6);
            chip.setLayoutParams(cp);
            box.addView(chip);
        }

        TextView txt = new TextView(this);
        txt.setText(m.text.isEmpty() ? "（没有写什么，只转发了这条）" : m.text);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(6);
        txt.setLayoutParams(tlp);
        txt.setTextColor(getColor(R.color.ink_soft));
        txt.setTextSize(13f);
        txt.setLineSpacing(dp(4), 1f);
        box.addView(txt);

        float dens = getResources().getDisplayMetrics().density;
        if (m.isForward() && !m.srcText.isEmpty()) {
            TextView q = new TextView(this);
            q.setText(m.srcName.isEmpty() ? m.srcText : m.srcName + "：" + m.srcText);
            q.setTextColor(getColor(R.color.ink_faint));
            q.setTextSize(11.5f);
            q.setLineSpacing(dp(3), 1f);
            q.setBackgroundResource(R.drawable.bg_glass_field);
            q.setPadding(dp(10), dp(8), dp(10), dp(8));
            LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            qp.topMargin = dp(8);
            q.setLayoutParams(qp);
            box.addView(q);
        }

        for (String url : m.images) {
            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (210 * dens));
            ip.topMargin = (int) (12 * dens);
            iv.setLayoutParams(ip);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Pics.load(iv, url, 10);
            box.addView(iv);
        }

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        fp.topMargin = dp(10);
        foot.setLayoutParams(fp);

        TextView d = new TextView(this);
        d.setText(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(m.createdAt)));
        d.setTextColor(getColor(R.color.ink_faint));
        d.setTextSize(10f);
        d.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        foot.addView(d);

        // 只有「说说」和「转发」两栏能给删除；点赞/收藏里那是别人的说说，不能从这里删
        boolean canDelHere = ownMoments
                && (m.isForward() ? canDeleteForward(m) : canDeleteMoment(m));
        if (canDelHere) {
            TextView del = new TextView(this);
            del.setText("删除");
            del.setTextColor(getColor(R.color.ink_faint));
            del.setTextSize(11f);
            del.setPadding(dp(10), dp(4), dp(2), dp(4));
            del.setOnClickListener(v -> {
                if (m.isForward()) confirmDeleteForward(m);
                else confirmDeleteMoment(m);
            });
            foot.addView(del);
        }
        box.addView(foot);
        return box;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
