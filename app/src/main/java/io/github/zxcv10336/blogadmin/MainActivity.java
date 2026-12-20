package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.fragment.app.Fragment;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.DmFragment;
import io.github.zxcv10336.blogadmin.ui.MeFragment;
import io.github.zxcv10336.blogadmin.ui.MomentsFragment;
import io.github.zxcv10336.blogadmin.ui.PostsFragment;

/**
 * 主壳：纸面抬头 + 三个页签（文章 / 消息 / 我的）。
 * 写文章只在文章页出现，评论管理收进「我的」，顶栏只留刷新。
 */
public class MainActivity extends BaseActivity {

    public interface Refreshable {
        void refresh();
    }

    private static final int TAB_POSTS = 0;
    private static final int TAB_DM = 1;
    private static final int TAB_ME = 2;

    private PostsFragment postsFragment;
    private MomentsFragment momentsFragment;
    private boolean feedMoments = false;
    private DmFragment dmFragment;
    private MeFragment meFragment;
    private Fragment shown;
    private int tab = TAB_POSTS;

    private ExtendedFloatingActionButton fab;
    private GlassBar glassBar;
    private TextView headerName;
    private TextView headerAvatar;
    private View roleDot;
    private View headerLogin;
    private TextView navBadge;
    private boolean prompted = false;

    /** 账号资料一变（登录/退出/改名/换头像），顶栏和列表就地重画。 */
    private final Account.Watcher accountWatcher = () -> {
        Account.init(this);
        refreshRoleUi();
        if (momentsFragment != null) momentsFragment.onAccountChanged();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        padTop(findViewById(R.id.header_shell));
        padBottom(findViewById(R.id.nav));

        headerName = findViewById(R.id.header_name);
        headerAvatar = findViewById(R.id.header_avatar);
        roleDot = findViewById(R.id.role_dot);
        headerLogin = findViewById(R.id.header_login);

        // 顶栏不再写「管理端/读者端」四个字，改成一盏红绿小灯，省出来的位置放搜索
        ImageButton searchBtn = findViewById(R.id.btn_search);
        searchBtn.setOnClickListener(v -> {
            if (tab != TAB_POSTS) switchTab(TAB_POSTS);
            if (postsFragment != null) postsFragment.toggleSearch();
        });

        headerLogin.setOnClickListener(v ->
                startActivity(new Intent(this, LoginActivity.class)));

        findViewById(R.id.header_who).setOnClickListener(v -> {
            if (Account.loggedIn() && !Account.uid().isEmpty()) {
                UserPageActivity.open(this, Account.uid(), Account.name());
            }
        });

        fab = findViewById(R.id.fab);
        fab.setOnClickListener(v -> {
            if (feedMoments) {
                if (!Account.loggedIn()) {
                    Toast.makeText(this, "登录后才能发说说", Toast.LENGTH_SHORT).show();
                    startActivity(new Intent(this, LoginActivity.class));
                    return;
                }
                startActivity(new Intent(this, MomentEditActivity.class));
            } else {
                startActivity(new Intent(this, EditActivity.class));
            }
        });

        navBadge = findViewById(R.id.nav_dm_badge);
        Notify.setOnNew(this::refreshDmBadge);

        postsFragment = new PostsFragment();
        dmFragment = new DmFragment();
        dmFragment.setUnreadListener(n -> {
            if (navBadge == null) return;
            navBadge.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
            navBadge.setText(n > 99 ? "99+" : String.valueOf(n));
        });
        momentsFragment = new MomentsFragment();
        meFragment = new MeFragment();

        getSupportFragmentManager().beginTransaction()
                .add(R.id.container, postsFragment, "posts")
                .add(R.id.container, momentsFragment, "moments").hide(momentsFragment)
                .add(R.id.container, dmFragment, "dm").hide(dmFragment)
                .add(R.id.container, meFragment, "me").hide(meFragment)
                .commit();
        shown = postsFragment;
        Account.watch(accountWatcher);
        paintNav();
        glassBar = GlassBar.install(this);
        View navBar = findViewById(R.id.nav_bar);
        if (navBar instanceof GlassNavBar) {
            navBar.post(() -> paintNav());
        }
        LiquidGlass.spring(findViewById(R.id.nav_posts));
        LiquidGlass.spring(findViewById(R.id.nav_dm));
        LiquidGlass.spring(findViewById(R.id.nav_me));
        openFromIntent(getIntent());

        findViewById(R.id.seg_posts).setOnClickListener(v -> setFeed(false));
        findViewById(R.id.seg_moments).setOnClickListener(v -> setFeed(true));

        findViewById(R.id.nav_posts).setOnClickListener(v -> switchTab(TAB_POSTS));
        findViewById(R.id.nav_dm).setOnClickListener(v -> switchTab(TAB_DM));
        findViewById(R.id.nav_me).setOnClickListener(v -> switchTab(TAB_ME));

        UpdateManager.checkOnLaunch(this);

        // 第一次打开先过登录页：博客账号→读者端，博主账号→管理端，GitHub 只授权写权限
        if (!Account.loggedIn() && !Prefs.get(this).loginSeen()) {
            startActivity(new Intent(this, LoginActivity.class));
        }
    }

    /** 「我的」里点消息时直接落在消息页签。 */
    private void openFromIntent(Intent intent) {
        if (intent == null) return;
        int t = intent.getIntExtra("tab", -1);
        if (t == TAB_DM) switchTab(TAB_DM);
        else if (t == TAB_ME) switchTab(TAB_ME);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openFromIntent(intent);
    }

    /** 顶栏切换：文章 / 动态两个模块。 */
    private void setFeed(boolean moments) {
        if (tab != TAB_POSTS) switchTab(TAB_POSTS);
        if (feedMoments == moments) {
            if (moments && momentsFragment != null) momentsFragment.refresh();
            return;
        }
        feedMoments = moments;
        Fragment target = moments ? momentsFragment : postsFragment;
        Fragment from = moments ? postsFragment : momentsFragment;
        if (target != null && from != null) {
            getSupportFragmentManager().beginTransaction().hide(from).show(target).commit();
            shown = target;
        }
        paintFeed();
    }

    private void paintFeed() {
        TextView on = findViewById(R.id.seg_posts);
        TextView mo = findViewById(R.id.seg_moments);
        if (on == null || mo == null) return;
        if (feedMoments) {
            mo.setBackgroundResource(R.drawable.bg_pill_brand);
            mo.setTextColor(getColor(R.color.on_brand));
            mo.setTypeface(null, android.graphics.Typeface.BOLD);
            on.setBackground(null);
            on.setTextColor(getColor(R.color.ink_faint));
            on.setTypeface(null, android.graphics.Typeface.NORMAL);
        } else {
            on.setBackgroundResource(R.drawable.bg_pill_brand);
            on.setTextColor(getColor(R.color.on_brand));
            on.setTypeface(null, android.graphics.Typeface.BOLD);
            mo.setBackground(null);
            mo.setTextColor(getColor(R.color.ink_faint));
            mo.setTypeface(null, android.graphics.Typeface.NORMAL);
        }
        View chipsScroll = findViewById(R.id.chips_scroll);
        if (chipsScroll != null) {
            chipsScroll.setVisibility(tab == TAB_POSTS && !feedMoments ? View.VISIBLE : View.GONE);
        }
        if (fab != null && tab != TAB_POSTS) {
            // 消息、我的这两页没有发布入口，按钮得跟着页签一起收起来
            fab.setVisibility(View.GONE);
        } else if (fab != null) {
            if (feedMoments) {
                fab.setText("发说说");
                fab.setVisibility(Account.loggedIn() ? View.VISIBLE : View.GONE);
            } else {
                fab.setText("写文章");
                boolean canWrite = Account.canModerate()
                        && !Prefs.get(this).readerMode()
                        && !Prefs.get(this).token().isEmpty();
                fab.setVisibility(canWrite ? View.VISIBLE : View.GONE);
            }
        }
    }

    private void switchTab(int next) {
        // 点底栏「文章」= 回到文章模块，动态页收起来
        if (next == TAB_POSTS && feedMoments) {
            feedMoments = false;
            if (shown == momentsFragment && postsFragment != null) {
                getSupportFragmentManager().beginTransaction()
                        .hide(momentsFragment).show(postsFragment).commit();
                shown = postsFragment;
            }
            paintFeed();
        }
        if (tab == next) {
            if (next == TAB_POSTS && shown == postsFragment && postsFragment != null) postsFragment.refresh();
            else if (next == TAB_POSTS && shown == momentsFragment && momentsFragment != null) momentsFragment.refresh();
            if (next == TAB_DM && dmFragment != null) dmFragment.refresh();
            return;
        }
        Fragment target = next == TAB_POSTS ? postsFragment : next == TAB_DM ? dmFragment : meFragment;
        if (target != null && target != shown) {
            getSupportFragmentManager().beginTransaction()
                    .hide(shown).show(target).commit();
            shown = target;
        }
        tab = next;
        paintNav();
    }

    private void paintNav() {
        // 头像行、文章/动态切换、分类胶囊都只属于首页，切到消息和我的就收起来
        View headerBody = findViewById(R.id.header_body);
        if (headerBody != null) {
            boolean home = tab == TAB_POSTS;
            headerBody.setVisibility(home ? View.VISIBLE : View.GONE);
            View shell = findViewById(R.id.header_shell);
            if (shell != null) {
                int b = (int) (6 * getResources().getDisplayMetrics().density);
                shell.setPadding(shell.getPaddingLeft(), shell.getPaddingTop(),
                        shell.getPaddingRight(), home ? b : 0);
            }
        }
        // 分类胶囊只属于文章页，跟着页签一起显隐
        View chipsScroll = findViewById(R.id.chips_scroll);
        if (chipsScroll != null) {
            chipsScroll.setVisibility(tab == TAB_POSTS && !feedMoments ? View.VISIBLE : View.GONE);
        }
        int on = Skin.brand(this);
        int off = Skin.inkSoft(this);
        // 选中的页签由一颗会滑动的玻璃镜片表示，位置照抄那一格自己的实测布局
        View nav = findViewById(R.id.nav_bar);
        if (nav instanceof GlassNavBar) {
            ((GlassNavBar) nav).select(findViewById(tab == TAB_POSTS ? R.id.nav_posts
                    : tab == TAB_DM ? R.id.nav_dm : R.id.nav_me));
        }
        tint(R.id.iv_posts, R.id.tv_posts, tab == TAB_POSTS, on, off);
        tint(R.id.iv_dm, R.id.tv_dm, tab == TAB_DM, on, off);
        tint(R.id.iv_me, R.id.tv_me, tab == TAB_ME, on, off);
        // 博主与编辑、没切到读者视角、并且授权过 GitHub 才有写权限
        boolean canWrite = Account.canModerate()
                && !Prefs.get(this).readerMode()
                && !Prefs.get(this).token().isEmpty();
        paintFeed();
    }

    private void tint(int iconId, int labelId, boolean selected, int on, int off) {
        ImageView icon = findViewById(iconId);
        TextView label = findViewById(labelId);
        int color = selected ? on : off;
        if (icon != null) icon.setColorFilter(color);
        if (label != null) label.setTextColor(color);
    }

    @Override
    protected void onDestroy() {
        MsgWatch.stop();
        Account.unwatch(accountWatcher);
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (glassBar != null) glassBar.stop();
        // 来电看守不随页面暂停：切到私信页也得能响，进程结束才自然停
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (glassBar != null) glassBar.start();
        Account.init(this);
        refreshRoleUi();
        refreshDmBadge();
        maybeShowGuide();
        BgPoll.schedule(this);
        CallWatch.start(this);
        // 前台每 20 秒同步一次消息，角标和消息页跟着变，不用退出重进
        MsgWatch.start();
        if (!Prefs.get(this).configured() && !prompted && Account.canManageSite()) {
            prompted = true;
            Intent i = new Intent(this, io.github.zxcv10336.blogadmin.ui.SectionActivity.class);
            i.putExtra(io.github.zxcv10336.blogadmin.ui.SectionActivity.EXTRA,
                    io.github.zxcv10336.blogadmin.ui.SectionActivity.SITE);
            startActivity(i);
        }
    }

    /** 每个身份第一次进来（或刚被改了身份）先看一遍该看的须知。 */
    private void maybeShowGuide() {
        if (!Account.loggedIn()) return;
        final String role = GuideActivity.roleOf(Account.role());
        if (Prefs.get(this).guideSeen(role)) return;
        Prefs.get(this).setGuideSeen(role, true);
        GuideActivity.open(this, role, true);
    }

    /** 切了博主/读者视角：顶栏小灯和动态流的删除按钮都要跟着变。 */
    public void onViewModeChanged() {
        refreshRoleUi();
        if (momentsFragment != null) momentsFragment.onAccountChanged();
    }

    /** 顶栏换成头像 + 昵称 + 身份小灯：红灯管理端，绿灯读者端。 */
    public void refreshRoleUi() {
        if (headerName == null) return;
        boolean admin = Account.canModerate() && !Prefs.get(this).readerMode();
        boolean boss = Account.isAdmin() && !Prefs.get(this).readerMode();
        boolean in = Account.loggedIn();
        String name = in ? Account.name() : "";
        headerName.setText(in && !name.isEmpty() ? name : "未登录");
        io.github.zxcv10336.blogadmin.ui.Av.bind(headerAvatar, name, in ? Account.avatar() : "", 14f,
                in ? Account.role() : "");
        if (roleDot != null) {
            roleDot.setBackgroundResource(in
                    ? (boss ? R.drawable.bg_dot_admin
                    : (admin ? R.drawable.bg_dot_editor : R.drawable.bg_dot_reader))
                    : R.drawable.bg_dot_reader);
            roleDot.setAlpha(in ? 1f : 0.35f);
        }
        if (headerLogin != null) headerLogin.setVisibility(in ? View.GONE : View.VISIBLE);
        paintNav();
    }

    /** 底部消息页签的红点：评论回复 + 私信未读一起算。 */
    public void refreshDmBadge() {
        if (navBadge == null) return;
        if (!Account.loggedIn()) {
            navBadge.setVisibility(View.GONE);
            return;
        }
        // 评论回复 + 私信一起算，两种消息都提醒
        final int[] total = {0};
        final int[] done = {0};
        Comments.notices(new Comments.NoticesCb() {
            @Override public void ok(java.util.List<Comments.Notice> items, int unread) {
                total[0] += unread;
                if (++done[0] == 2) paintBadge(total[0]);
            }

            @Override public void fail(String message) {
                if (++done[0] == 2) paintBadge(total[0]);
            }
        });
        Comments.dmCheck(new Comments.PingCb() {
            @Override public void ok(int unread, Comments.DmPing latest) {
                total[0] += unread;
                if (++done[0] == 2) paintBadge(total[0]);
            }

            @Override public void fail(String message) {
                if (++done[0] == 2) paintBadge(total[0]);
            }
        });
    }

    private void paintBadge(int n) {
        if (navBadge == null) return;
        navBadge.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        navBadge.setText(n > 99 ? "99+" : String.valueOf(n));
    }

    private String hostOf(String site) {
        return site.replace("https://", "").replace("http://", "");
    }

    public void openPost(Post post) {
        Intent i = new Intent(this, ReadActivity.class);
        i.putExtra("path", post.path);
        i.putExtra("title", post.title);
        i.putExtra("date", post.date);
        startActivity(i);
    }

    public void editPost(Post post) {
        Intent i = new Intent(this, EditActivity.class);
        i.putExtra("path", post.path);
        startActivity(i);
    }
}
