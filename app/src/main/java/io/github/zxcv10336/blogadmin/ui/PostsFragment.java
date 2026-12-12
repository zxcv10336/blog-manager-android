package io.github.zxcv10336.blogadmin.ui;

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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.Api;
import io.github.zxcv10336.blogadmin.EditActivity;
import io.github.zxcv10336.blogadmin.MainActivity;
import io.github.zxcv10336.blogadmin.Post;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.RepoLoader;
import io.github.zxcv10336.blogadmin.U;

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
        search = v.findViewById(R.id.search);
        chips = v.findViewById(R.id.chips);
        stats = v.findViewById(R.id.stats);
        chips.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) {
                bookFilter = "";
            } else {
                Chip c = group.findViewById(checkedIds.get(0));
                bookFilter = c == null || c.getTag() == null ? "" : String.valueOf(c.getTag());
            }
            applyFilter(search.getText() == null ? "" : search.getText().toString());
        });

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
        });
        list.setLayoutManager(new LinearLayoutManager(getContext()));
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

        List<Post> cached = RepoLoader.loadCache(requireContext(), books);
        if (!cached.isEmpty()) {
            all = cached;
            applyFilter("");
        }
        return v;
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!Prefs.get(requireContext()).configured()) return;
        // 首次进入、刚发布/删除过，或缓存超过 5 分钟才自动重载；普通返回不再整页刷新
        boolean stale = System.currentTimeMillis() - lastLoadedAt > 5 * 60 * 1000L;
        if (DIRTY || all.isEmpty() || stale) refresh();
    }

    @Override
    public void refresh() {
        if (refreshing) return;
        if (!Prefs.get(requireContext()).configured()) {
            swipe.setRefreshing(false);
            empty.setText("先到设置里填好仓库和 Token");
            empty.setVisibility(View.VISIBLE);
            return;
        }
        refreshing = true;
        DIRTY = false;
        swipe.setRefreshing(true);
        RepoLoader.load(requireContext(), new RepoLoader.Cb() {
            @Override
            public void ok(List<Post> posts, LinkedHashMap<String, String> b) {
                if (!isAdded()) return;
                refreshing = false;
                lastLoadedAt = System.currentTimeMillis();
                all = posts;
                books.clear();
                books.putAll(b);
                applyFilter(search.getText() == null ? "" : search.getText().toString());
                swipe.setRefreshing(false);
            }

            @Override
            public void fail(String msg) {
                if (!isAdded()) return;
                refreshing = false;
                DIRTY = true;
                swipe.setRefreshing(false);
                U.toast(getContext(), "加载失败：" + msg);
                if (all.isEmpty()) {
                    empty.setText("加载失败\n" + msg + "\n\n下拉重试，或检查设置里的 Token");
                    empty.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void applyFilter(String q) {
        String key = q.trim().toLowerCase(Locale.ROOT);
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
        adapter.submit(filtered, books);
        buildChips();
        empty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
        if (filtered.isEmpty()) {
            empty.setText(all.isEmpty() ? "还没有文章\n点右下角「写文章」开始" : "没有匹配的文章");
        }
        updateStats(filtered);
    }

    private void buildChips() {
        if (chips == null) return;
        HashSet<String> names = new HashSet<>();
        for (String title : books.values()) {
            if (title != null && !title.isEmpty()) names.add(title);
        }
        int want = names.size() + 1;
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

    private int bookColorState() {
        return R.color.surface;
    }

    private void updateStats(List<Post> shown) {
        if (stats == null) return;
        int booksCount = 0;
        HashSet<String> titles = new HashSet<>();
        for (Post p : all) {
            String t = p.bookTitle == null || p.bookTitle.isEmpty() ? "未分类" : p.bookTitle;
            titles.add(t);
        }
        booksCount = titles.size();
        String text = "共 " + all.size() + " 篇 · " + booksCount + " 个文集";
        if (shown.size() != all.size()) text += " · 当前 " + shown.size() + " 篇";
        stats.setText(text);
    }

    private void showActions(Post post) {
        String[] items = {"修改文章", "在浏览器打开", "复制链接", "删除文章"};
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(post.title)
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).editPost(post);
                        }
                    } else if (which == 1) {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(post.webUrl())));
                    } else if (which == 2) {
                        android.content.ClipboardManager cm = (android.content.ClipboardManager)
                                requireContext().getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("url", post.webUrl()));
                        U.toast(getContext(), "链接已复制");
                    } else {
                        confirmDelete(post);
                    }
                }).show();
    }

    private void confirmDelete(Post post) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("删除这篇？")
                .setMessage(post.title + "\n\n会从仓库里删掉 " + post.path + "，提交后自动重新构建。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> delete(post))
                .show();
    }

    private void delete(Post post) {
        U.toast(getContext(), "正在删除…");
        new Thread(() -> {
            try {
                new Api(Prefs.get(requireContext())).delete(post.path, post.sha, "删除文章：" + post.title);
                U.ui(() -> {
                    U.toast(getContext(), "已删除，正在重新部署");
                    refresh();
                });
            } catch (Exception e) {
                U.toast(getContext(), "删除失败：" + e.getMessage());
            }
        }).start();
    }
}
