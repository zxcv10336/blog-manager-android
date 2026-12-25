package io.github.zxcv10336.blogadmin.ui;


import io.github.zxcv10336.blogadmin.Work;
import io.github.zxcv10336.blogadmin.Dialogs;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import android.widget.EditText;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.Account;
import io.github.zxcv10336.blogadmin.Api;
import io.github.zxcv10336.blogadmin.Comments;
import io.github.zxcv10336.blogadmin.MomentDetailActivity;
import io.github.zxcv10336.blogadmin.MainActivity;
import io.github.zxcv10336.blogadmin.Post;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.Recommend;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.RepoLoader;
import io.github.zxcv10336.blogadmin.SiteFeed;
import io.github.zxcv10336.blogadmin.U;
import io.github.zxcv10336.blogadmin.Views;

public class PostsFragment extends Fragment implements MainActivity.Refreshable {

    private RecyclerView list;
    private SwipeRefreshLayout swipe;
    private TextView empty;
    private EditText search;
    private ChipGroup chips;
    private TextView stats;
    private PostsAdapter adapter;
    private String bookFilter = "";
    private final LinkedHashMap<String, String> books = new LinkedHashMap<>();
    private List<Post> all = new ArrayList<>();
    private int totalViews = 0;
    /** 「推荐」里人工指定的项（文章与说说都在里面），null 表示还没拉过。 */
    private List<Recommend.Item> manual;
    private boolean manualLoading;
    /** 顶部「精选」：文章流的一种排序视图，和分类胶囊互不相干。 */
    private boolean featured;
    /** 已经向后端补过头像/配图的说说 id，避免来回切段时重复请求。 */
    private final java.util.Set<String> filledIds = new java.util.HashSet<>();

    /** 仓库读不出来时退回站点直读，只读不写。 */
    private void siteFallback(final String why) {
        SiteFeed.load(requireContext(), new SiteFeed.Cb() {
            @Override public void ok(List<Post> posts, boolean fromCache) {
                if (!isAdded()) return;
                all = posts;
                books.clear();
                applyFilter(search.getText() == null ? "" : search.getText().toString());
                loadViews();
                U.toast(getContext(), "仓库读取失败，已切到站点直读（暂时不能发帖）");
                if (posts.isEmpty()) {
                    empty.setText("没有读到文章");
                    empty.setVisibility(View.VISIBLE);
                }
            }

            @Override public void fail(String msg) {
                if (!isAdded()) return;
                empty.setText("加载失败\n" + why + "\n\n下拉重试，或到「我的 → 站点与仓库」检查 Token");
                empty.setVisibility(View.VISIBLE);
            }
        });
    }

    /** 只读站点模式：读 atom.xml，一个请求拿全部文章，不用 GitHub。 */
    private void loadSite() { loadSite(true); }

    private void loadSite(boolean show) {
        if (refreshing) return;
        refreshing = true;
        DIRTY = false;
        // 缓存先出：上次拉到的列表直接铺上去，首屏不用对着骨架屏等网络。
        // 网络回来后再整体替换，用户看到的是"立刻有内容，然后悄悄变新"。
        primeFromCache();
        if (show || all == null || all.isEmpty()) swipe.setRefreshing(true);
        showSkeleton();
        swipe.postDelayed(refreshGuard, 12_000L);
        SiteFeed.load(requireContext(), new SiteFeed.Cb() {
            @Override public void ok(List<Post> posts, boolean fromCache) {
                if (!isAdded()) { endRefresh(); return; }
                refreshing = false;
                lastLoadedAt = System.currentTimeMillis();
                all = posts;
                books.clear();
                applyFilter(search.getText() == null ? "" : search.getText().toString());
                endRefresh();
                loadViews();
                if (fromCache) U.toast(getContext(), "网络不稳，先用上次缓存的文章");
            }

            @Override public void fail(String msg) {
                if (!isAdded()) { endRefresh(); return; }
                refreshing = false;
                DIRTY = true;
                endRefresh();
                if (all.isEmpty()) {
                    empty.setText("读不到站点内容\n" + msg + "\n\n下拉重试，或到「我的 → 站点与仓库」改地址");
                    empty.setVisibility(View.VISIBLE);
                } else {
                    U.toast(getContext(), "刷新失败：" + msg);
                }
            }
        });
    }

    /** 收掉刷新圈：统一出口，顺带清掉看门狗。 */
    private void endRefresh() {
        refreshing = false;
        hideSkeleton();
        try {
            if (swipe != null) {
                swipe.removeCallbacks(refreshGuard);
                swipe.setRefreshing(false);
            }
        } catch (Throwable ignored) {
        }
    }

    /** 列表空着又正在拉数据时才亮骨架，已有缓存就不闪。 */
    private void showSkeleton() {
        if (skeleton == null || (all != null && !all.isEmpty())) return;
        if (skeleton.getVisibility() != View.VISIBLE) skeleton.setVisibility(View.VISIBLE);
        if (empty != null) empty.setVisibility(View.GONE);   // 骨架和空态不同时占屏
        if (skelAnim == null) {
            skelAnim = android.animation.ValueAnimator.ofFloat(0.5f, 0.95f);
            skelAnim.setDuration(760);
            skelAnim.setRepeatCount(android.animation.ValueAnimator.INFINITE);
            skelAnim.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            skelAnim.addUpdateListener(a -> {
                if (skeleton != null) skeleton.setAlpha((float) a.getAnimatedValue());
            });
        }
        if (!skelAnim.isStarted()) skelAnim.start();
    }

    /** 骨架块上色：淡墨圆角，跟主题走，深色皮肤下自动变浅。 */
    private void paintSkeleton() {
        if (!(skeleton instanceof android.view.ViewGroup)) return;
        int fill = io.github.zxcv10336.blogadmin.Skin.alpha(
                io.github.zxcv10336.blogadmin.Skin.ink(requireContext()), 0.055f);
        float r = 18 * getResources().getDisplayMetrics().density;
        android.view.ViewGroup box = (android.view.ViewGroup) skeleton;
        for (int i = 0; i < box.getChildCount(); i++) {
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setColor(fill);
            d.setCornerRadius(r);
            box.getChildAt(i).setBackground(d);
        }
    }

    private void hideSkeleton() {
        if (skelAnim != null) skelAnim.cancel();
        if (skeleton != null) {
            skeleton.setVisibility(View.GONE);
            skeleton.setAlpha(1f);
        }
    }

    private final Runnable refreshGuard = this::endRefresh;

    // 首屏骨架：还没读到文章时，先用三块卡的轮廓占住位置
    private View skeleton;
    private android.animation.ValueAnimator skelAnim;

    /** 发布、删除、切主题之后置脏，回到首页时再拉一次，避免每次 onResume 都全量重载。 */
    private static volatile boolean DIRTY = true;
    private boolean refreshing;
    private long lastLoadedAt;

    public static void markDirty() {
        DIRTY = true;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_posts, container, false);
        list = v.findViewById(R.id.list);
        swipe = v.findViewById(R.id.swipe);
        empty = v.findViewById(R.id.empty);
        skeleton = v.findViewById(R.id.skeleton);
        paintSkeleton();
        search = v.findViewById(R.id.search);
        // 分类胶囊与统计行都从界面撤掉了：这里不再找控件，筛选恒为「全部」
        chips = null;
        stats = null;

        adapter = new PostsAdapter(new PostsAdapter.Listener() {
            @Override
            public void onClick(Post post) {
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).openPost(post);
                }
            }

            @Override
            public void onLongClick(Post post) {
                showActions(post);
            }

            @Override
            public void onMomentClick(Recommend.Item item) {
                openMoment(item);
            }

            @Override
            public void onMomentLongClick(Recommend.Item item) {
                boolean manage = Account.canModerate() && !Prefs.get(requireContext()).readerMode();
                if (!manage) {
                    openMoment(item);
                    return;
                }
                new Dialogs(requireContext())
                        .setTitle("推荐里的说说")
                        .setItems(new String[]{"取消推荐"}, (d, w) -> unpinMoment(item))
                        .show();
            }
        });
        list.setLayoutManager(new LinearLayoutManager(getContext()));
        ScrollGate.attach(list);
        list.setAdapter(adapter);
        // 关掉增删/移动的默认动画和重复绘制缓存，滑动、刷新时不再出现拖影
        list.setItemAnimator(null);
        list.setHasFixedSize(true);
        list.setItemViewCacheSize(14);

        swipe.setColorSchemeColors(requireContext().getColor(R.color.brand));
        swipe.setProgressBackgroundColorSchemeColor(requireContext().getColor(R.color.surface));
        swipe.setDistanceToTriggerSync((int) (64 * getResources().getDisplayMetrics().density));
        swipe.setOnRefreshListener(this::refresh);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { applyFilter(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });

        if (!Prefs.get(requireContext()).siteOnly()) {
            List<Post> cached = RepoLoader.loadCache(requireContext(), books);
            if (!cached.isEmpty()) {
                all = cached;
                applyFilter("");
            }
        }
        // 精选清单先上本地的：缓存优先，首次装用内置那份，网络拉到新的再覆盖
        if (manual == null) {
            List<Recommend.Item> local = Recommend.cachedManual(requireContext());
            if (local.isEmpty()) local = Recommend.bundledManual(requireContext());
            manual = local;
        }
        ensureManual();
        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        // 自愈：上次因界面销毁等原因没收圈，回来顺手复位一次，杜绝「一直转」
        try {
            if (swipe != null && swipe.isRefreshing() && !refreshing) swipe.setRefreshing(false);
        } catch (Throwable ignored) {
        }
        if (!Prefs.get(requireContext()).configured()) return;
        // 首次进入、刚发布/删除过，或缓存超过 5 分钟才自动重载；普通返回不再整页刷新
        boolean stale = System.currentTimeMillis() - lastLoadedAt > 5 * 60 * 1000L;
        if (DIRTY || all.isEmpty() || stale) refresh(false);
    }

    /** 顶栏搜索按钮：展开/收起这一行搜索框，展开时自动聚焦弹键盘。 */
    /** 随便翻一篇：从当前书架里随机挑，闭着眼睛也能翻到旧文章。 */
    public void randomPost() {
        if (all == null || all.isEmpty()) {
            U.toast(requireContext(), "文章还没读出来，稍等一下再点");
            return;
        }
        Post p = all.get(new java.util.Random().nextInt(all.size()));
        U.toast(requireContext(), "翻到：" + p.title);
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).openPost(p);
    }

    public void toggleSearch() {
        View v = getView();
        if (v == null) return;
        View row = v.findViewById(R.id.search_row);
        if (row == null) return;
        boolean open = row.getVisibility() == View.VISIBLE;
        if (open) {
            if (search != null) search.setText("");
            row.setVisibility(View.GONE);
            hideKeyboard();
        } else {
            row.setVisibility(View.VISIBLE);
            if (search != null) {
                search.requestFocus();
                search.setSelection(search.getText().length());
                search.postDelayed(() -> {
                    android.view.inputmethod.InputMethodManager im =
                            (android.view.inputmethod.InputMethodManager)
                                    requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
                    if (im != null) im.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }, 120);
            }
        }
    }

    private void hideKeyboard() {
        View v = getView();
        if (v == null) return;
        android.view.inputmethod.InputMethodManager im =
                (android.view.inputmethod.InputMethodManager)
                        requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (im != null && search != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        if (search != null) search.clearFocus();
    }

    @Override
    public void refresh() {
        refresh(true);
    }

    /** show=false：列表已有内容时静默刷新，不弹转圈（数据到了直接替换）。 */
    public void refresh(boolean show) {
        if (refreshing) return;
        if (!Prefs.get(requireContext()).configured()) {
            swipe.setRefreshing(false);
            empty.setText("先到设置里填好仓库和 Token");
            empty.setVisibility(View.VISIBLE);
            return;
        }
        if (Prefs.get(requireContext()).siteOnly()) {
            loadSite(show);
            return;
        }
        refreshing = true;
        DIRTY = false;
        if (show || all == null || all.isEmpty()) swipe.setRefreshing(true);
        showSkeleton();
        // 看门狗：任何回调意外缺失（线程卡住、界面已销毁）时，30 秒后强制收圈，
        // 不允许首页出现「转个不停的刷新圈」这种状态
        swipe.postDelayed(refreshGuard, 12_000L);
        RepoLoader.load(requireContext(), new RepoLoader.Cb() {
            @Override
            public void ok(List<Post> posts, LinkedHashMap<String, String> b) {
                if (!isAdded()) { endRefresh(); return; }
                refreshing = false;
                lastLoadedAt = System.currentTimeMillis();
                all = posts;
                books.clear();
                books.putAll(b);
                applyFilter(search.getText() == null ? "" : search.getText().toString());
                endRefresh();
                loadViews();
            }

            @Override
            public void fail(String msg) {
                if (!isAdded()) { endRefresh(); return; }
                refreshing = false;
                DIRTY = true;
                endRefresh();
                U.toast(getContext(), "仓库读取失败：" + msg);
                // 令牌失效或没网时退回站点直读，至少先让文章能看
                siteFallback(msg);
            }
        });
    }

    /**
     * 用上次落盘的列表先把界面填上（只在列表还是空的时候做一次）。
     * 解析几十篇文章的 JSON 大约几十毫秒，比重走一遍网络快一个数量级。
     */
    private void primeFromCache() {
        if (all != null && !all.isEmpty()) return;
        if (!isAdded()) return;
        try {
            LinkedHashMap<String, String> b = new LinkedHashMap<>();
            java.util.List<Post> cached = RepoLoader.loadCache(requireContext(), b);
            if (cached == null || cached.isEmpty()) return;
            all = cached;
            books.clear();
            books.putAll(b);
            applyFilter(search == null || search.getText() == null ? "" : search.getText().toString());
        } catch (Throwable t) {
            io.github.zxcv10336.blogadmin.Soft.w("posts.cache", t);
        }
    }

    /** 拉一次浏览量，回填到各篇文章上，列表里就能看到「N 阅读」。 */
    private void loadViews() {
        // 只补还没有浏览量的前 30 篇：一次全查 50 篇既慢又抢连接，屏幕外的没人看
        final java.util.List<Post> snapshot = new ArrayList<>();
        for (Post p : all) {
            if (p.views <= 0) snapshot.add(p);
            if (snapshot.size() >= 30) break;
        }
        if (snapshot.isEmpty()) return;
        new Thread(() -> {
            final java.util.Map<String, Integer> pages =
                    java.util.Collections.synchronizedMap(new java.util.HashMap<>());
            // 十来篇文章，四条线一起问，别一篇文章等一次网络
            java.util.concurrent.ExecutorService pool =
                    java.util.concurrent.Executors.newFixedThreadPool(6);
            for (Post p : snapshot) {
                final Post one = p;
                pool.execute(() -> {
                    String page = Comments.pageOf(one.path, one.permalink);
                    pages.put(Views.keyOf(page), Views.get(page));
                });
            }
            pool.shutdown();
            try {
                pool.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
            final int total = Views.getTotal();
            U.ui(() -> {
                if (!isAdded()) return;
                totalViews = total;
                for (Post p : all) {
                    Integer v = pages.get(Views.keyOf(Comments.pageOf(p.path, p.permalink)));
                    p.views = v == null ? 0 : v;
                }
                applyFilter(search.getText() == null ? "" : search.getText().toString());
            });
        }, "views-load").start();
    }

    /**
     * 回到顶部。首页默认要看到最新的一条，而不是上次停在哪就从哪接着看。
     * 直接跳，不做动画：动画在长列表上会白屏一下。
     */
    public void scrollToTop() {
        rollToTop();
    }

    private void rollToTop() {
        if (list != null) list.scrollToPosition(0);
        if (swipe != null) swipe.setRefreshing(false);
    }

    /** 顶部切到「精选」时打开推荐流；切回「文章」就回到按月份排的时间线。 */
    public void setFeatured(boolean on) {
        if (featured == on) return;
        featured = on;
        if (chips != null) chips.setVisibility(on ? View.GONE : View.VISIBLE);
        applyFilter(search == null || search.getText() == null ? "" : search.getText().toString());
        if (on) ensureManual();
    }

    private void applyFilter(String q) {
        String key = q.trim().toLowerCase(Locale.ROOT);
        if (featured) {
            List<Recommend.Item> feed = Recommend.feed(requireContext(), all, manual);
            List<Recommend.Item> shown = new ArrayList<>();
            for (Recommend.Item it : feed) {
                boolean hit = key.isEmpty() || matches(it, key);
                if (hit) shown.add(it);
            }
            adapter.submitRec(shown);
            buildChips();
            empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
            if (shown.isEmpty()) {
                empty.setText(all.isEmpty() ? "文章还没读出来\n稍等一下，或下拉刷新" : "没有匹配的推荐");
            }
            // 精选页不摆那行统计：这里只需要内容本身
            if (stats != null) stats.setVisibility(View.GONE);
            rollToTop();
            ensureManual();
            fillMomentExtra(shown);
            return;
        }
        List<Post> filtered = new ArrayList<>();
        for (Post p : all) {
            boolean matchBook = bookFilter.isEmpty()
                    || bookFilter.equals(p.bookTitle == null || p.bookTitle.isEmpty() ? "未分类" : p.bookTitle);
            boolean matchKey = key.isEmpty()
                    || p.title.toLowerCase(Locale.ROOT).contains(key)
                    || p.desc.toLowerCase(Locale.ROOT).contains(key)
                    || p.tags.toString().toLowerCase(Locale.ROOT).contains(key);
            if (matchBook && matchKey) filtered.add(p);
        }
        // 站点直读（atom）回来的顺序不保证，统一按日期倒序再交给列表
        filtered.sort((a, b) -> dayKey(b).compareTo(dayKey(a)));
        adapter.submit(filtered, books);
        if (stats != null) stats.setVisibility(View.VISIBLE);
        buildChips();
        empty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        if (filtered.isEmpty()) {
            empty.setText(all.isEmpty() ? "还没有文章\n点右下角「写文章」开始" : "没有匹配的文章");
        }
        updateStats(filtered);
        rollToTop();
    }

    /**
     * 推荐清单里的说说快照可能没带头像和配图（旧条目更是如此）。
     * 一次拉最近 20 条说说，按 id 把头像、配图、昵称补进去，再局部刷新列表——
     * 只补字段不重排，所以不会把用户正在看的位置弹回顶部。
     */
    private void fillMomentExtra(List<Recommend.Item> shown) {
        boolean need = false;
        for (Recommend.Item it : shown) {
            if (!it.isMoment() || filledIds.contains(it.id)) continue;
            boolean avBad = it.avatar == null || it.avatar.isEmpty() || it.avatar.startsWith("/");
            if (avBad || it.images.isEmpty()) { need = true; break; }
        }
        if (!need || !Comments.configured()) return;
        Comments.momentList(0, new Comments.MomentListCb() {
            @Override public void ok(Comments.MomentPage page) {
                List<Comments.Moment> list = page == null ? null : page.items;
                if (!isAdded() || list == null || list.isEmpty()) return;
                java.util.Map<String, Comments.Moment> byId = new java.util.HashMap<>();
                for (Comments.Moment m : list) byId.put(m.id, m);
                boolean touched = false;
                for (Recommend.Item it : shown) {
                    if (!it.isMoment()) continue;
                    Comments.Moment m = byId.get(it.id);
                    if (m == null) continue;
                    filledIds.add(it.id);
                    // 清单里存的只是推荐当时的快照，头像可能改过、也可能是站内相对路径：
                    // 只要后端给出真实头像就以后端为准
                    if (m.avatar != null && !m.avatar.isEmpty() && !m.avatar.equals(it.avatar)) {
                        it.avatar = m.avatar;
                        touched = true;
                    }
                    if (it.images.isEmpty() && !m.images.isEmpty()) {
                        for (int i = 0; i < m.images.size() && i < 3; i++) it.images.add(m.images.get(i));
                        touched = true;
                    }
                    if ((it.by == null || it.by.isEmpty()) && m.name != null) {
                        it.by = m.name;
                        touched = true;
                    }
                    // 清单快照可能没存身份，作者升级成编辑后要把星补上
                    if (m.role != null && !m.role.isEmpty() && !m.role.equals(it.role)) {
                        it.role = m.role;
                        touched = true;
                    }
                }
                if (touched) adapter.notifyDataSetChanged();
            }

            @Override public void fail(String message) {
                // 补不到就显示首字头像，不影响看内容
            }
        });
    }

    /** 只取日期里的"年-月-日"，后面的时分秒有无都不影响比较。 */
    private static String dayKey(Post p) {
        String d = p == null || p.date == null ? "" : p.date.trim();
        return d.length() >= 10 ? d.substring(0, 10) : d;
    }

    private void buildChips() {
        if (chips == null) return;
        // 分类名从两处来：书架目录（作者端有）和文章自己的分类（读者端也能拿到）
        LinkedHashSet<String> names = new LinkedHashSet<>();
        for (String title : books.values()) {
            if (title != null && !title.trim().isEmpty()) names.add(title.trim());
        }
        for (Post p : all) {
            String t = p.bookTitle == null ? "" : p.bookTitle.trim();
            if (t.isEmpty() || "未分类".equals(t)) continue;
            if (t.equals(p.bookDir)) continue;   // 兜底成目录名的不算分类
            names.add(t);
        }
        int want = names.size() + 1;   // 「全部」+ 各分类
        if (chips.getChildCount() == want) return;

        chips.setOnCheckedStateChangeListener(null);
        chips.removeAllViews();
        chips.addView(makeChip("全部", ""));
        for (String title : names) {
            chips.addView(makeChip(title, title));
        }
        chips.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                bookFilter = "";
            } else {
                Chip c = group.findViewById(checkedIds.get(0));
                bookFilter = c == null || c.getTag() == null ? "" : String.valueOf(c.getTag());
            }
            applyFilter(search.getText() == null ? "" : search.getText().toString());
        });

        int idx = 0;
        for (int i = 0; i < chips.getChildCount(); i++) {
            Chip c = (Chip) chips.getChildAt(i);
            if (String.valueOf(c.getTag()).equals(bookFilter)) {
                idx = i;
                break;
            }
        }
        chips.check(chips.getChildAt(idx).getId());
    }

    private Chip makeChip(String label, String tag) {
        Chip c = new Chip(requireContext());
        c.setId(View.generateViewId());
        c.setText(label);
        c.setTag(tag);
        c.setCheckable(true);
        c.setClickable(true);
        c.setChipBackgroundColor(requireContext().getColorStateList(R.color.chip_bg));
        c.setTextColor(requireContext().getColorStateList(R.color.chip_text));
        c.setChipStrokeWidth(1f);
        c.setChipStrokeColor(requireContext().getColorStateList(R.color.chip_stroke));
        c.setCheckedIconVisible(false);
        c.setEnsureMinTouchTargetSize(false);
        c.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f);
        c.setChipMinHeight(dp(32));
        c.setChipStartPadding(dp(11));
        c.setChipEndPadding(dp(11));
        c.setTextStartPadding(dp(0));
        c.setTextEndPadding(dp(0));
        c.setChipCornerRadius(dp(16));
        return c;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

private void updateStats(List<?> shown) {
        if (stats == null) return;
        int booksCount = 0;
        HashSet<String> titles = new HashSet<>();
        for (Post p : all) {
            String t = p.bookTitle == null || p.bookTitle.isEmpty() ? "未分类" : p.bookTitle;
            titles.add(t);
        }
        booksCount = titles.size();
        String text;
        text = "共 " + all.size() + " 篇 · " + booksCount + " 个文集";
        if (totalViews > 0) text += " · 累计浏览 " + String.format(Locale.CHINA, "%,d", totalViews);
        if (shown.size() != all.size()) text += " · 当前 " + shown.size() + " 篇";
        stats.setText(text);
    }

    private void showActions(Post post) {
        // 读者摸到长按也只给看和分享；修改、删除是博主与编辑（且不在读者视角）才有的
        boolean manage = Account.canModerate() && !Prefs.get(requireContext()).readerMode();
        boolean pinned = Recommend.has(manual, post.path);
        List<String> menu = new ArrayList<>();
        if (manage) menu.add(pinned ? "取消推荐" : "推荐到首页");
        if (manage) menu.add("修改文章");
        menu.add("在浏览器打开");
        menu.add("复制链接");
        if (manage) menu.add("删除文章");
        String[] items = menu.toArray(new String[0]);
        new Dialogs(requireContext())
                .setTitle(post.title)
                .setItems(items, (d, which) -> {
                    String pick = items[which];
                    if ("推荐到首页".equals(pick) || "取消推荐".equals(pick)) {
                        togglePin(post, "推荐到首页".equals(pick));
                    } else if ("修改文章".equals(pick)) {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).editPost(post);
                        }
                    } else if ("在浏览器打开".equals(pick)) {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(post.webUrl())));
                    } else if ("复制链接".equals(pick)) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("url", post.webUrl()));
                        U.toast(getContext(), "链接已复制");
                    } else if ("删除文章".equals(pick)) {
                        confirmDelete(post);
                    }
                }).show();
    }

    /** 拉一次手动推荐清单；失败就当作空的，算法那一半照常工作。 */
    private void ensureManual() {
        if (manualLoading) return;
        manualLoading = true;
        if (manual == null) manual = new ArrayList<>();
        Work.io(() -> {
            final List<Recommend.Item> got =
                    Recommend.manualItems(requireContext().getApplicationContext());
            U.ui(() -> {
                manualLoading = false;
                if (!isAdded()) return;
                boolean changed = keysOf(got).size() != keysOf(manual).size()
                        || !keysOf(got).equals(keysOf(manual));
                manual = got;
                if (changed && featured) {
                    applyFilter(search.getText() == null ? "" : search.getText().toString());
                }
            });
        }, "rec-manual");
    }

    /** 博主、编辑长按文章：上推荐 / 撤推荐，写进仓库的 recommend.json，读者端一分钟内能刷到。 */
    private void togglePin(Post post, boolean pin) {
        if (!Account.canModerate() || Prefs.get(requireContext()).readerMode()) return;
        final String by = Account.name() == null ? "博主" : Account.name();
        U.toast(getContext(), pin ? "正在上推荐…" : "正在撤下推荐…");
        Work.io(() -> {
            Recommend.Done done = new Recommend.Done() {
                @Override public void ok(List<Recommend.Item> items) {
                    U.ui(() -> {
                        if (!isAdded()) return;
                        manual = items;
                        applyFilter(search.getText() == null ? "" : search.getText().toString());
                        U.toast(getContext(), pin ? "已上推荐 · 首页「推荐」里能看到了" : "已撤下推荐");
                    });
                }

                @Override public void fail(String message) {
                    U.ui(() -> U.toast(getContext(), (pin ? "上推荐失败：" : "撤下失败：") + message));
                }
            };
            android.content.Context app = requireContext().getApplicationContext();
            if (pin) Recommend.pin(app, post, by, done);
            else Recommend.unpin(app, post.path, done);
        }, "rec-write");
    }

    private static java.util.Set<String> keysOf(List<Recommend.Item> items) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        if (items == null) return out;
        for (Recommend.Item it : items) out.add(it.key());
        return out;
    }

    /** 搜索命中：文章看标题与摘要，说说看正文。 */
    private static boolean matches(Recommend.Item it, String key) {
        if (it.isMoment()) {
            return it.text != null && it.text.toLowerCase(Locale.ROOT).contains(key);
        }
        Post p = it.post;
        if (p == null) return false;
        return p.title.toLowerCase(Locale.ROOT).contains(key)
                || p.desc.toLowerCase(Locale.ROOT).contains(key);
    }

    /**
     * 打开推荐里的一条说说。App 没有单独的说说详情页，
     * 所以直接跳站点的动态页，任何版本（含去后端版）都能看。
     */
    private void openMoment(Recommend.Item item) {
        if (item.id == null || item.id.isEmpty()) {
            U.toast(getContext(), "这条说说缺少编号，打不开");
            return;
        }
        // 精选里只存了正文快照，先按快照把卡片摆出来，评论再联网要
        Comments.Moment m = new Comments.Moment();
        m.id = item.id;
        m.mid = item.id;
        m.text = item.text == null ? "" : item.text;
        m.name = item.by == null ? "" : item.by;
        m.createdAt = parseAt(item.at);
        m.avatar = item.avatar == null ? "" : item.avatar;
        m.role = item.role == null || item.role.isEmpty() ? "user" : item.role;
        m.images.addAll(item.images);
        MomentDetailActivity.open(requireContext(), m);
    }

    /** 快照里的时间是 ISO 串，读不出来就让详情页按「刚刚」之外的空值处理。 */
    private static long parseAt(String at) {
        if (at == null || at.length() < 19) return 0L;
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(
                    "yyyy-MM-dd'T'HH:mm:ssXXX", Locale.CHINA);
            java.util.Date d = f.parse(at);
            return d == null ? 0L : d.getTime();
        } catch (Exception e) {
            return 0L;
        }
    }

    /** 把一条说说从推荐里撤掉。 */
    private void unpinMoment(Recommend.Item item) {
        U.toast(getContext(), "正在撤下…");
        Work.io(() -> {
            Recommend.Done done = new Recommend.Done() {
                @Override public void ok(List<Recommend.Item> items) {
                    U.ui(() -> {
                        if (!isAdded()) return;
                        manual = items;
                        applyFilter(search.getText() == null ? "" : search.getText().toString());
                        U.toast(getContext(), "已撤下推荐");
                    });
                }

                @Override public void fail(String message) {
                    U.ui(() -> U.toast(getContext(), "撤下失败：" + message));
                }
            };
            Recommend.unpin(requireContext().getApplicationContext(), item.id, done);
        }, "rec-write");
    }

    private void confirmDelete(Post post) {
        new Dialogs(requireContext())
                .setTitle("删除这篇？")
                .setMessage(post.title + "\n\n会从仓库里删掉 " + post.path + "，提交后自动重新构建。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> delete(post))
                .show();
    }

    private void delete(Post post) {
        U.toast(getContext(), "正在删除…");
        Work.io(() -> {
            try {
                new Api(Prefs.get(requireContext())).delete(post.path, post.sha, "删除文章：" + post.title);
                U.ui(() -> {
                    U.toast(getContext(), "已删除，正在重新部署");
                    refresh();
                });
            } catch (Exception e) {
                U.toast(getContext(), "删除失败：" + e.getMessage());
            }
        });
    }
}
