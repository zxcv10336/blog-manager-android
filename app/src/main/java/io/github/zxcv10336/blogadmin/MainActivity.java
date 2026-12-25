package io.github.zxcv10336.blogadmin;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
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

    /** 文章之外的三个 tab 是否已经挂上（延迟挂载，省首屏时间）。 */
    private boolean restTabsAdded;
    private final Runnable restTabs = new Runnable() {
        @Override public void run() {
            if (restTabsAdded || isFinishing() || isDestroyed()) return;
            restTabsAdded = true;
            try {
                getSupportFragmentManager().beginTransaction()
                        .add(R.id.container, momentsFragment, "moments").hide(momentsFragment)
                        .add(R.id.container, dmFragment, "dm").hide(dmFragment)
                        .add(R.id.container, meFragment, "me").hide(meFragment)
                        .commitAllowingStateLoss();
            } catch (Throwable ignored) {
            }
        }
    };

    /** 要切 tab 了，先把还没挂的三个补上，免得 show() 一个不在 FragmentManager 里的对象。 */
    private void flushTabs() {
        if (restTabsAdded) return;
        View c = findViewById(R.id.container);
        if (c != null) c.removeCallbacks(restTabs);
        restTabs.run();
    }

    private PostsFragment postsFragment;
    private MomentsFragment momentsFragment;
    /** 首页顶部三段：0 文章、1 精选、2 动态。 */
    private static final int FEED_POSTS = 0;
    private static final int FEED_PICK = 1;
    private static final int FEED_MOMENTS = 2;
    private int feed = FEED_POSTS;
    /** 滑动胶囊当前停在 0..2 的哪个位置（浮点，动画中介值）。 */
    private float segPos = -1f;
    private ValueAnimator segAnim;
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

    // 顶栏流体云：一个胶囊承载未读消息与「接着读」，点开是面板
    private android.widget.LinearLayout ambient;
    private TextView ambientText;
    private View ambientDot;
    private int lastUnread;
    private int lastCommentUnread;
    private int lastDmUnread;
    private android.widget.PopupWindow cloud;
    private String ambientPath = "", ambientTitle = "", ambientWhen = "";
    /** 胶囊轮播：多条通知时每 4.2 秒换一条。 */
    private int ambientIdx = 0;
    private final android.os.Handler ambientSpin =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable ambientSpinTick = new Runnable() {
        @Override public void run() {
            ambientIdx++;
            updateAmbient();
        }
    };
    /** 通知栈一变就重画胶囊与角标；真来了新东西才抬头提醒。 */
    private final Runnable ambientWatcher = new Runnable() {
        @Override public void run() {
            ambientIdx = 0;
            int now = Account.loggedIn() ? Inbox.unread() : 0;
            if (navBadge != null) paintBadge(now);
            else updateAmbient();
            java.util.List<Inbox.Ev> evs = Account.loggedIn() ? Inbox.list()
                    : java.util.Collections.<Inbox.Ev>emptyList();
            if (evs.isEmpty()) return;
            Inbox.Ev top = evs.get(0);
            if (top.at <= lastLoudAt) return;
            boolean loud = !top.quiet;
            lastLoudAt = top.at;
            // 历史那批只记时间，不吵人；真新消息才响
            if (loud) nudgeAmbient();
        }
    };
    /** 已经提醒过的最大时间戳：比它新才算「来了新通知」。 */
    private long lastLoudAt;
    /** 提醒用的那声短音，响完要自己收掉。 */
    private android.media.Ringtone ping;
    private final android.os.Handler pingStop =
            new android.os.Handler(android.os.Looper.getMainLooper());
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

        // 长按搜索 = 随便翻一篇，不用先想读什么
        searchBtn.setOnLongClickListener(v -> {
            if (tab != TAB_POSTS) switchTab(TAB_POSTS);
            if (postsFragment != null) postsFragment.randomPost();
            return true;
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
            if (feed == FEED_MOMENTS) {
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
        ambient = findViewById(R.id.ambient);
        ambientText = findViewById(R.id.ambient_text);
        ambientDot = findViewById(R.id.ambient_dot);
        if (ambient != null) ambient.setOnClickListener(v -> onAmbientTap());
        Inbox.ensure();
        lastLoudAt = newestAt();
        Inbox.watch(ambientWatcher);
        updateAmbient();
        Notify.setOnNew(this::refreshDmBadge);

        postsFragment = new PostsFragment();
        dmFragment = new DmFragment();
        dmFragment.setUnreadListener(this::paintBadge);
        momentsFragment = new MomentsFragment();
        meFragment = new MeFragment();

        // 首屏只挂文章。四个一起 add，等于冷启动时同时建三张列表、同时发三路请求，
        // 首帧要等它们，点开 App 会先白一下。另外三个等第一帧画完再挂。
        getSupportFragmentManager().beginTransaction()
                .add(R.id.container, postsFragment, "posts")
                .commit();
        shown = postsFragment;
        View container = findViewById(R.id.container);
        if (container != null) container.postDelayed(restTabs, 220);
        Account.watch(accountWatcher);
        paintNav();
        Neue.shell(this);
        if (!Neue.isSpace(this)) {
            glassBar = GlassBar.install(this);
        }
        View navBar = findViewById(R.id.nav_bar);
        if (navBar instanceof GlassNavBar) {
            navBar.post(() -> paintNav());
        }
        LiquidGlass.spring(findViewById(R.id.nav_posts));
        LiquidGlass.spring(findViewById(R.id.nav_dm));
        LiquidGlass.spring(findViewById(R.id.nav_me));
        openFromIntent(getIntent());

        findViewById(R.id.seg_posts).setOnClickListener(v -> setFeed(FEED_POSTS));
        findViewById(R.id.seg_featured).setOnClickListener(v -> setFeed(FEED_PICK));
        findViewById(R.id.seg_moments).setOnClickListener(v -> setFeed(FEED_MOMENTS));
        View seg = findViewById(R.id.seg);
        if (seg != null) {
            // 首帧拿不到宽度，尺寸定了再把胶囊摆到位（旋转、字体变化也走这里）
            seg.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (segPos >= 0) placeCursor(segPos);
            });
        }
        if (fab != null) Press.shineOnTap(fab);   // FAB 自带按下缩放，这里只补一道扫光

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
        flushTabs();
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

    /** 顶栏三段：文章 / 精选 / 动态。精选不是另一个列表，是文章流的一种排序视图。 */
    private void setFeed(int mode) {
        if (tab != TAB_POSTS) switchTab(TAB_POSTS);
        if (feed == mode) {
            if (mode == FEED_MOMENTS && momentsFragment != null) momentsFragment.refresh();
            else if (mode == FEED_POSTS && postsFragment != null) postsFragment.refresh();
            return;
        }
        boolean wasMoments = feed == FEED_MOMENTS;
        feed = mode;
        boolean nowMoments = mode == FEED_MOMENTS;
        // 无论点哪一段，都从这一段的顶部开始：看到的是最新的内容
        if (nowMoments) {
            if (momentsFragment != null) momentsFragment.scrollToTop();
        } else if (postsFragment != null) {
            postsFragment.scrollToTop();
        }
        if (postsFragment != null) postsFragment.setFeatured(mode == FEED_PICK);
        if (wasMoments != nowMoments) {
            Fragment target = nowMoments ? momentsFragment : postsFragment;
            Fragment from = nowMoments ? postsFragment : momentsFragment;
            if (target != null && from != null) {
                getSupportFragmentManager().beginTransaction().hide(from).show(target).commit();
                shown = target;
            }
        }
        paintFeed();
    }

    /**
     * 胶囊位置：p 是 0..2 的连续值，只改 translationX —— 不 setLayoutParams，
     * 所以 260ms 的滑动里每帧都不触发布局，滑动是顺的。
     */
    private void placeCursor(float p) {
        View seg = findViewById(R.id.seg);
        View cur = findViewById(R.id.seg_cursor);
        if (seg == null || cur == null) return;
        final float d = getResources().getDisplayMetrics().density;
        int pad = Math.round(d * 3);
        int cell = (seg.getWidth() - pad * 2) / 3;
        if (cell <= 0) return;

        if (Neue.active(this)) {
            // 下划线：只有当前那一格中间的一小段，贴底。整格换成实心块太吵
            int h = Math.round(d * 3);
            int w = Math.round(cell * 0.40f);
            FrameLayout.LayoutParams slp = (FrameLayout.LayoutParams) cur.getLayoutParams();
            if (slp.width != w || slp.height != h) {
                slp.width = w;
                slp.height = h;
                cur.setLayoutParams(slp);
            }
            cur.setTranslationX(p * cell + (cell - w) / 2f);
            cur.setTranslationY(seg.getHeight() - h - Math.round(d * 5));
            return;
        }

        int h = seg.getHeight() - pad * 2;
        if (h <= 0) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) cur.getLayoutParams();
        if (lp.width != cell || lp.height != h) {
            lp.width = cell;
            lp.height = h;
            cur.setLayoutParams(lp);
        }
        cur.setTranslationX(p * cell);
    }

    /** 文字颜色按「离胶囊多远」插值：胶囊正下方的段是白的，其余退回淡墨。 */
    private void paintSegLabels(TextView[] all, float p) {
        final boolean space = Neue.active(this);
        final int on = space ? Skin.ink(this) : getColor(R.color.on_brand);
        final int off = space ? Skin.inkFaint(this) : getColor(R.color.ink_faint);
        final ArgbEvaluator ev = new ArgbEvaluator();
        for (int i = 0; i < all.length; i++) {
            if (all[i] == null) continue;
            float k = 1f - Math.min(1f, Math.abs(p - i));
            all[i].setTextColor((Integer) ev.evaluate(k, off, on));
            all[i].setTypeface(all[i].getTypeface(), k > 0.5f
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
    }

    private void paintFeed() {
        TextView po = findViewById(R.id.seg_posts);
        TextView pk = findViewById(R.id.seg_featured);
        TextView mo = findViewById(R.id.seg_moments);
        if (po == null || mo == null || pk == null) return;
        final TextView[] all = {po, pk, mo};
        for (TextView t : all) t.setBackground(null);

        final float from = segPos < 0f ? feed : segPos;
        final float to = feed;
        if (segAnim != null) segAnim.cancel();
        if (Math.abs(from - to) < 0.001f) {
            segPos = to;
            placeCursor(to);
            paintSegLabels(all, to);
        } else {
            // 胶囊滑过去的那 260ms 里，文字颜色跟着胶囊一起走，不会出现「白字浮在浅底上」
            segAnim = ValueAnimator.ofFloat(from, to);
            segAnim.setDuration(260);
            segAnim.setInterpolator(new DecelerateInterpolator(1.5f));
            segAnim.addUpdateListener(a -> {
                float p = (float) a.getAnimatedValue();
                segPos = p;
                placeCursor(p);
                paintSegLabels(all, p);
            });
            segAnim.start();
        }
        if (fab != null && tab != TAB_POSTS) {
            fab.setVisibility(View.GONE);
        } else if (fab != null) {
            if (feed == FEED_MOMENTS) {
                fab.setText("发说说");
                fab.setVisibility(Account.loggedIn() ? View.VISIBLE : View.GONE);
            } else if (feed == FEED_PICK) {
                // 精选是看的地方，不是发的地方
                fab.setVisibility(View.GONE);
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
        flushTabs();
        // 点底栏「文章」= 回到文章模块，动态页收起来
        if (next == TAB_POSTS && feed != FEED_POSTS) {
            feed = FEED_POSTS;
            if (postsFragment != null) postsFragment.setFeatured(false);
            if (shown == momentsFragment && postsFragment != null) {
                getSupportFragmentManager().beginTransaction()
                        .hide(momentsFragment).show(postsFragment).commit();
                shown = postsFragment;
            }
            paintFeed();
        }
        if (tab == next) {
            if (next == TAB_POSTS && shown == postsFragment && postsFragment != null) {
                postsFragment.refresh();
                postsFragment.scrollToTop();
            }
            else if (next == TAB_POSTS && shown == momentsFragment && momentsFragment != null) {
                momentsFragment.refresh();
                momentsFragment.scrollToTop();
            }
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
                // 消息/我的两页顶上一块白玻璃横条没有内容，撤掉背景但保留高度，别让内容跳动
                if (Neue.active(this)) {
                    shell.setBackgroundColor(Neue.paper(this));
                } else {
                    shell.setBackgroundResource(home ? R.drawable.bg_glass_header_flat : 0);
                }
            }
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
        Inbox.unwatch(ambientWatcher);
        ambientSpin.removeCallbacks(ambientSpinTick);
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        // 说说配图存相册：老系统要存储权限，结果从这里回到看图逻辑
        io.github.zxcv10336.blogadmin.ui.Photos.onPermissionResult(this, requestCode, grantResults);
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
        if (applyAutoSkin()) return;   // 跨过时段了：先按新皮重建，别拿旧皮继续画
        if (glassBar != null) glassBar.start();
        Account.init(this);
        refreshRoleUi();
        refreshDmBadge();
        updateAmbient();
        // 手册先看：第一次装完先把怎么用说清楚，关掉之后再弹该身份的那份须知
        // 注意别 return，消息轮询、来电看守这些初始化还得照常跑完
        if (!maybeShowManual()) maybeShowGuide();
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

    /** 第一次打开软件：把使用手册推给他；看过一次就不再打扰。 */
    private boolean maybeShowManual() {
        if (Prefs.get(this).manualSeen()) return false;
        Prefs.get(this).setManualSeen(true);
        ManualActivity.open(this, true);
        return true;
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

    /** 顶栏流体云：有新通知就轮播最新几条，没有通知就挂「接着读」。 */
    /**
     * 到点换皮：开了自动主题、且生效主题跟上次不一样，就更新记录并让界面重建一次。
     * 只在主界面回到前台时做，别的页面正开着不会被粗暴打断。
     */
    private boolean applyAutoSkin() {
        String now = Skin.effective(this);
        Prefs p = Prefs.get(this);
        String last = p.lastSkin();
        if (last.isEmpty()) {
            p.setLastSkin(now);
        } else if (!now.equals(last)) {
            p.setLastSkin(now);
            recreate();
            return true;
        }
        // 纯黑/纯白主题自带明暗：跨时段进来时把日夜也校正一次
        int want = Skin.nightModeFor(now, p.nightMode());
        if (androidx.appcompat.app.AppCompatDelegate.getDefaultNightMode() != want) {
            androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(want);
        }
        return false;
    }

    private void updateAmbient() {
        if (ambient == null) return;
        Prefs p = Prefs.get(this);
        String path = "", title = "", when = "";
        try {
            org.json.JSONArray arr = new org.json.JSONArray(p.readHistory());
            if (arr.length() > 0) {
                org.json.JSONObject o = arr.optJSONObject(0);
                if (o != null) {
                    path = o.optString("path", "");
                    title = o.optString("title", "");
                    when = Inbox.ago(o.optLong("ts", 0L));
                }
            }
        } catch (Exception ignored) {
        }
        java.util.List<Inbox.Ev> evs = Account.loggedIn()
                ? Inbox.list() : new java.util.ArrayList<Inbox.Ev>();
        boolean hasResume = !path.isEmpty() && !path.equals(p.resumeDismissed());
        ambientPath = hasResume ? path : "";
        ambientTitle = title;
        ambientWhen = when;
        lastUnread = evs.size();
        if (evs.isEmpty() && !hasResume) {
            ambientSpin.removeCallbacks(ambientSpinTick);
            ambient.setVisibility(View.GONE);
            if (cloud != null) closeCloud();
            return;
        }
        ambient.setVisibility(View.VISIBLE);
        if (evs.isEmpty()) {
            ambientSpin.removeCallbacks(ambientSpinTick);
            ambientText.setText("接着读" + (when.isEmpty() ? "" : " · " + when));
            ambientText.setTextColor(Skin.ink(this));
            ambientDot.setAlpha(0.45f);
            return;
        }
        if (ambientIdx < 0 || ambientIdx >= evs.size()) ambientIdx = 0;
        Inbox.Ev e = evs.get(ambientIdx);
        String line = e.title == null ? "" : e.title;
        if (e.text != null && !e.text.isEmpty()) {
            line = line + " · " + e.text;
        }
        ambientText.setText(clip(line, 15));
        ambientText.setTextColor(tintOf(e.kind));
        ambientDot.setAlpha(1f);
        ambientSpin.removeCallbacks(ambientSpinTick);
        if (evs.size() > 1 && cloud == null) ambientSpin.postDelayed(ambientSpinTick, 4200);
    }

    /**
     * 胶囊抬头：来新通知时鼓一下、圆点闪两下，再配一声短提示 + 一下振动。
     * 不打断手头的事，但余光能看见、耳朵能听见。
     */
    private void nudgeAmbient() {
        // 退到后台时画面没人看，提示交给系统通知，别在这儿白响一声
        if (!App.foreground()) return;
        if (ambient == null || ambient.getVisibility() != View.VISIBLE) return;
        ambient.animate().cancel();
        ambient.setScaleX(1f);
        ambient.setScaleY(1f);
        ambient.animate().scaleX(1.07f).scaleY(1.07f).setDuration(110)
                .withEndAction(() -> ambient.animate().scaleX(1f).scaleY(1f).setDuration(220).start())
                .start();
        if (ambientDot != null) {
            ambientDot.animate().cancel();
            ambientDot.setAlpha(1f);
            android.animation.ObjectAnimator blink = android.animation.ObjectAnimator.ofFloat(
                    ambientDot, "alpha", 1f, 0.18f, 1f, 0.18f, 1f);
            blink.setDuration(900);
            blink.start();
        }
        if (!Prefs.get(this).ambientAlert()) return;
        // 用系统的通知音：手机静音或开了勿扰就自然不出声，不硬顶着来
        boolean rang = false;
        try {
            android.net.Uri uri = android.media.RingtoneManager.getDefaultUri(
                    android.media.RingtoneManager.TYPE_NOTIFICATION);
            if (uri != null) {
                pingStop.removeCallbacksAndMessages(null);
                if (ping != null) {
                    try { ping.stop(); } catch (Exception ignored) { }
                }
                ping = android.media.RingtoneManager.getRingtone(this, uri);
                if (ping != null) {
                    if (android.os.Build.VERSION.SDK_INT >= 28) ping.setLooping(false);
                    ping.play();
                    rang = true;
                    // 有的机器通知音会一直哼，0.9 秒后统一收掉
                    pingStop.postDelayed(() -> {
                        try { if (ping != null) ping.stop(); } catch (Exception ignored) { }
                    }, 900);
                }
            }
        } catch (Exception ignored) { }
        // 通知音被设成「无」时上面那声是哑的，用系统短音兜一下，别让胶囊白闪
        if (!rang) {
            try {
                final android.media.ToneGenerator tone = new android.media.ToneGenerator(
                        android.media.AudioManager.STREAM_NOTIFICATION, 80);
                tone.startTone(android.media.ToneGenerator.TONE_PROP_ACK, 180);
                pingStop.postDelayed(() -> {
                    try { tone.release(); } catch (Exception ignored) { }
                }, 600);
            } catch (Exception ignored) { }
        }
        try {
            android.os.Vibrator vb = (android.os.Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vb != null && vb.hasVibrator()) {
                if (android.os.Build.VERSION.SDK_INT >= 26) {
                    vb.vibrate(android.os.VibrationEffect.createOneShot(
                            45, android.os.VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vb.vibrate(45);
                }
            }
        } catch (Exception ignored) { }
    }

    /** 栈里最新一条的时间：进页面时用来把已有的通知当成「看过了」。 */
    private long newestAt() {
        java.util.List<Inbox.Ev> evs = Account.loggedIn() ? Inbox.list()
                : java.util.Collections.<Inbox.Ev>emptyList();
        return evs.isEmpty() ? 0L : evs.get(0).at;
    }

    /** 按通知类型给胶囊文字上色：评论朱红、私信深朱、群聊墨绿、投稿橙。 */
    private int tintOf(String kind) {
        String k = kind == null ? "" : kind;
        if ("group".equals(k)) return Skin.ok(this);
        if ("submit".equals(k)) return Skin.warn(this);
        if ("review".equals(k)) return Skin.brandDeep(this);
        if ("dm".equals(k)) return Skin.brandDeep(this);
        return Skin.brand(this);
    }

    private String clip(String s, int n) {
        if (s == null) return "";
        s = s.replace("\n", " ").trim();
        return s.length() <= n ? s : s.substring(0, n) + "…";
    }

    private void onAmbientTap() {
        java.util.List<Inbox.Ev> evs = Account.loggedIn()
                ? Inbox.list() : new java.util.ArrayList<Inbox.Ev>();
        if (evs.size() == 1 && ambientPath.isEmpty()) {
            openEv(evs.get(0));
            return;
        }
        if (evs.isEmpty() && !ambientPath.isEmpty()) {
            openAmbientPost();
            return;
        }
        if (!evs.isEmpty() || !ambientPath.isEmpty()) showCloud();
    }

    /** 点一条通知：先消掉，再去对应的地方。 */
    private void openEv(Inbox.Ev e) {
        if (e == null) return;
        ambientSpin.removeCallbacks(ambientSpinTick);
        Inbox.drop(e);
        ambientIdx = 0;
        updateAmbient();
        paintBadge(Inbox.unread());
        String k = e.kind == null ? "" : e.kind;
        if ("dm".equals(k)) {
            if (e.uid != null && !e.uid.isEmpty()) DmChatActivity.open(this, e.uid, e.name);
            else switchTab(TAB_DM);
            return;
        }
        if ("group".equals(k)) {
            if (e.gid != null && !e.gid.isEmpty()) DmChatActivity.openGroup(this, e.gid, e.name);
            else GroupListActivity.open(this);
            return;
        }
        if ("submit".equals(k)) {
            startActivity(new Intent(this, SubmissionsActivity.class));
            return;
        }
        if ("review".equals(k)) {
            startActivity(new Intent(this, SubmitActivity.class));
            return;
        }
        // 说说被赞 / 被评论 / 被回复：直接进那条说说的详情
        if ("momcomment".equals(k) || "momreply".equals(k) || "like".equals(k) || "fav".equals(k)) {
            final String mid = e.mid == null ? "" : e.mid;
            if (!mid.isEmpty()) {
                final String fallbackPage = e.page == null ? "" : e.page;
                final String fallbackTitle = e.title == null ? "" : e.title;
                Comments.findMoment(mid, new Comments.MomentOneCb() {
                    @Override
                    public void ok(Comments.Moment m) {
                        MomentDetailActivity.open(MainActivity.this, m);
                    }

                    @Override
                    public void fail(String message) {
                        if (!fallbackPage.isEmpty()) {
                            Intent i = new Intent(MainActivity.this, ReadActivity.class);
                            i.putExtra("path", fallbackPage);
                            i.putExtra("title", fallbackTitle);
                            startActivity(i);
                        } else {
                            switchTab(TAB_POSTS);
                        }
                    }
                });
                return;
            }
            switchTab(TAB_POSTS);
            return;
        }
        if (e.page != null && !e.page.isEmpty()) {
            Intent i = new Intent(this, ReadActivity.class);
            i.putExtra("path", e.page);
            i.putExtra("title", e.title);
            startActivity(i);
        } else {
            switchTab(TAB_DM);
        }
    }

    private void openAmbientPost() {
        if (ambientPath == null || ambientPath.isEmpty()) return;
        Intent i = new Intent(this, ReadActivity.class);
        i.putExtra("path", ambientPath);
        i.putExtra("title", ambientTitle);
        startActivity(i);
    }

    private void closeCloud() {
        if (cloud != null) {
            try {
                cloud.dismiss();
            } catch (Throwable ignored) {
            }
            cloud = null;
        }
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    /** 点胶囊弹出的面板：每条通知一行，右边 ✕ 点掉；底部接「查看全部」和「接着读」。 */
    private void showCloud() {
        closeCloud();
        ambientSpin.removeCallbacks(ambientSpinTick);
        com.google.android.material.card.MaterialCardView card =
                new com.google.android.material.card.MaterialCardView(this);
        card.setRadius(dp(16));
        card.setCardElevation(dp(10));
        card.setCardBackgroundColor(Skin.surface(this));
        card.setStrokeWidth((int) dp(1));
        card.setStrokeColor(Skin.line(this));

        android.widget.LinearLayout box = new android.widget.LinearLayout(this);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding((int) dp(6), (int) dp(8), (int) dp(6), (int) dp(8));

        java.util.List<Inbox.Ev> evs = Account.loggedIn()
                ? Inbox.list() : new java.util.ArrayList<Inbox.Ev>();

        android.widget.TextView head = new android.widget.TextView(this);
        head.setText(evs.isEmpty() ? "通知" : "通知 · " + evs.size() + " 条");
        head.setTextSize(10f);
        head.setTextColor(Skin.inkFaint(this));
        head.setPadding((int) dp(10), (int) dp(2), (int) dp(10), (int) dp(6));
        box.addView(head);

        int shown = 0;
        for (final Inbox.Ev e : evs) {
            if (shown >= 6) break;
            shown++;
            String sub = Inbox.ago(e.at);
            if (e.text != null && !e.text.isEmpty()) {
                sub = sub.isEmpty() ? e.text : sub + " · " + e.text;
            }
            addCloudRow(box, e.title == null ? "新消息" : e.title, sub,
                    () -> {
                        Inbox.drop(e);
                        ambientIdx = 0;
                        paintBadge(Inbox.unread());
                        updateAmbient();
                        if (Inbox.unread() == 0 && ambientPath.isEmpty()) closeCloud();
                    },
                    () -> {
                        closeCloud();
                        openEv(e);
                    });
        }

        if (evs.size() > 6) {
            addCloudRow(box, "还有 " + (evs.size() - 6) + " 条，进消息页看全部", "", null, () -> {
                closeCloud();
                switchTab(TAB_DM);
            });
        }

        if (!ambientPath.isEmpty()) {
            String when = ambientWhen.isEmpty() ? "" : ambientWhen;
            addCloudRow(box, "接着读：" + (ambientTitle.isEmpty() ? ambientPath : ambientTitle),
                    when, () -> {
                        Prefs.get(this).setResumeDismissed(ambientPath);
                        closeCloud();
                        updateAmbient();
                    }, () -> {
                        closeCloud();
                        openAmbientPost();
                    });
        }

        if (!evs.isEmpty()) {
            addCloudRow(box, "全部标为已读", "", null, () -> {
                Inbox.dismissAll();
                ambientIdx = 0;
                paintBadge(0);
                updateAmbient();
                closeCloud();
            });
        }

        card.addView(box);
        int width = (int) (getResources().getDisplayMetrics().widthPixels - dp(40));
        android.widget.PopupWindow pw = new android.widget.PopupWindow(card,
                width, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0x00000000));
        pw.setOutsideTouchable(true);
        pw.setOnDismissListener(() -> {
            cloud = null;
            updateAmbient();
        });
        pw.showAsDropDown(ambient, 0, (int) dp(6));
        cloud = pw;
    }

    private void addCloudRow(android.widget.LinearLayout box, String title, String sub,
                             Runnable close, Runnable tap) {
        android.widget.LinearLayout row = new android.widget.LinearLayout(this);
        row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding((int) dp(10), (int) dp(9), (int) dp(6), (int) dp(9));
        row.setOnClickListener(v -> {
            if (tap != null) tap.run();
        });

        android.widget.LinearLayout texts = new android.widget.LinearLayout(this);
        texts.setOrientation(android.widget.LinearLayout.VERTICAL);
        texts.setLayoutParams(new android.widget.LinearLayout.LayoutParams(0,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        android.widget.TextView t = new android.widget.TextView(this);
        t.setText(title);
        t.setTextSize(13f);
        t.setTextColor(Skin.ink(this));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(t);

        if (sub != null && !sub.isEmpty()) {
            android.widget.TextView st = new android.widget.TextView(this);
            st.setText(sub);
            st.setTextSize(10.5f);
            st.setTextColor(Skin.inkFaint(this));
            st.setSingleLine(true);
            st.setEllipsize(android.text.TextUtils.TruncateAt.END);
            st.setPadding(0, (int) dp(2), 0, 0);
            texts.addView(st);
        }
        row.addView(texts);

        if (close != null) {
            android.widget.TextView x = new android.widget.TextView(this);
            x.setText("✕");
            x.setTextSize(12f);
            x.setGravity(android.view.Gravity.CENTER);
            x.setAlpha(0.5f);
            android.widget.LinearLayout.LayoutParams xlp = new android.widget.LinearLayout.LayoutParams(
                    (int) dp(34), (int) dp(34));
            x.setLayoutParams(xlp);
            x.setOnClickListener(v -> close.run());
            row.addView(x);
        }
        box.addView(row);
    }

    /** 底部消息页签的红点：评论、私信、群聊统一从通知栈算。 */
    public void refreshDmBadge() {
        if (navBadge == null) return;
        if (!Account.loggedIn()) {
            Inbox.reset();
            lastCommentUnread = 0;
            lastDmUnread = 0;
            paintBadge(0);
            return;
        }
        Comments.notices(new Comments.NoticesCb() {
            @Override public void ok(java.util.List<Comments.Notice> items, int unread) {
                Notify.feed(items);
                paintBadge(Inbox.unread());
            }

            @Override public void fail(String message) {
                paintBadge(Inbox.unread());
            }
        });
        Comments.dmCheck(new Comments.PingCb() {
            @Override public void ok(int unread, Comments.DmPing latest) {
                Notify.feedDm(latest);
                paintBadge(Inbox.unread());
            }

            @Override public void fail(String message) {
                paintBadge(Inbox.unread());
            }
        });
        Notify.pollGroup();
        paintBadge(Inbox.unread());
    }

    private void paintBadge(int n) {
        lastUnread = n;
        updateAmbient();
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
