package io.github.zxcv10336.blogadmin.ui;


import io.github.zxcv10336.blogadmin.Work;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.util.ArrayList;
import java.util.List;

import io.github.zxcv10336.blogadmin.Account;
import io.github.zxcv10336.blogadmin.Comments;
import io.github.zxcv10336.blogadmin.App;
import io.github.zxcv10336.blogadmin.MomentDetailActivity;
import io.github.zxcv10336.blogadmin.MainActivity;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.Recommend;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;
import io.github.zxcv10336.blogadmin.U;
import io.github.zxcv10336.blogadmin.UserPageActivity;

/** 首页第二页：说说（动态）流，按时间倒序，头像点开是个人主页。 */
public class MomentsFragment extends Fragment implements MainActivity.Refreshable {

    private RecyclerView list;
    private SwipeRefreshLayout swipe;
    private TextView empty;
    private Adapter adapter;
    private boolean loading = false;
    private long loadedAt = 0;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_moments, container, false);
        list = root.findViewById(R.id.m_list);
        swipe = root.findViewById(R.id.m_swipe);
        empty = root.findViewById(R.id.m_empty);

        adapter = new Adapter();
        list.setHasFixedSize(true);
        list.setItemAnimator(null);
        list.setItemViewCacheSize(10);
        list.setLayoutManager(new LinearLayoutManager(getContext()));
        ScrollGate.attach(list);
        list.setAdapter(adapter);
        swipe.setColorSchemeColors(Skin.brand(requireContext()));
        swipe.setOnRefreshListener(() -> load(true));
        load(false);
        return root;
    }

    @Override
    public void refresh() {
        load(true);
    }

    /** 切回动态页时回到顶部，看到的是最新一条。 */
    public void scrollToTop() {
        if (list != null) list.scrollToPosition(0);
        if (swipe != null) swipe.setRefreshing(false);
    }

    @Override
    public void onResume() {
        super.onResume();
        // 有内容就先显示旧内容，静静地在后面拉一次；没内容才空等网络
        if (adapter != null && adapter.getItemCount() > 0) {
            adapter.refreshSelf();
            if (System.currentTimeMillis() - loadedAt < 6_000L) return;
            load(true);
            return;
        }
        load(true);
    }

    /** 账号资料变了：自己的头像昵称就地换掉，不必重新请求。 */
    public void onAccountChanged() {
        if (adapter == null) return;
        adapter.refreshSelf();
        if (loadedAt > 0 && System.currentTimeMillis() - loadedAt > 3_000L) load(true);
    }

    public void load() {
        load(true);
    }

    public void load(boolean force) {
        if (loading) return;
        if (!force && adapter != null && adapter.getItemCount() > 0) return;
        loading = true;
        if (adapter.getItemCount() == 0) empty.setVisibility(View.GONE);
        Comments.momentList(0, new Comments.MomentListCb() {
            @Override public void ok(Comments.MomentPage page) {
                loading = false;
                if (!isAdded()) return;
                swipe.setRefreshing(false);
                loadedAt = System.currentTimeMillis();
                adapter.set(page.items);
                syncRecList();
                // 动态页同样从最新一条开始看
                if (list != null) list.scrollToPosition(0);
                boolean none = page.items.isEmpty();
                empty.setText(Comments.configured()
                        ? "还没有人发说说\n点右下角「发说说」，说两句就发出去"
                        : "还没配好后端，进「我的 · 站点设置」填一个地址");
                empty.setVisibility(none ? View.VISIBLE : View.GONE);
            }

            @Override public void fail(String message) {
                loading = false;
                if (!isAdded()) return;
                swipe.setRefreshing(false);
                if (adapter.getItemCount() == 0) {
                    empty.setText("读取失败：" + message + "\n下拉重试");
                    empty.setVisibility(View.VISIBLE);
                } else {
                    U.toast(getContext(), "刷新失败：" + message);
                }
            }
        });
    }

    /** 首页推荐清单的缓存，长按说说时用来判断「已经推荐过没有」。 */
    private List<Recommend.Item> recItems;

    private void syncRecList() {
        Work.io(() -> {
            List<Recommend.Item> got = Recommend.manualItems(App.ctx());
            U.ui(() -> {
                if (isAdded()) recItems = got;
            });
        }, "rec-sync");
    }

    /** 博主和编辑长按一条说说：推荐到首页，或撤下来。 */
    private void showRecMenu(Comments.Moment m) {
        if (recItems == null) {
            U.toast(getContext(), "推荐清单还在读，稍等一下再长按");
            syncRecList();
            return;
        }
        final boolean on = Recommend.has(recItems, m.id);
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
                .setTitle("这条说说")
                .setItems(new String[]{on ? "取消推荐" : "推荐到首页"}, (d, w) -> {
                    if (on) unpinMoment(m); else pinMoment(m);
                })
                .show();
    }

    private void pinMoment(Comments.Moment m) {
        final String by = Account.name() == null ? "博主" : Account.name();
        U.toast(getContext(), "正在上推荐…");
        Work.io(() -> {
            Recommend.Done done = new Recommend.Done() {
                @Override public void ok(List<Recommend.Item> items) {
                    U.ui(() -> {
                        if (!isAdded()) return;
                        recItems = items;
                        U.toast(getContext(), "已上推荐 · 首页「推荐」里能看到了");
                    });
                }

                @Override public void fail(String message) {
                    U.ui(() -> U.toast(getContext(), "上推荐失败：" + message));
                }
            };
            Recommend.pinMoment(App.ctx(), m, by, done);
        }, "rec-write");
    }

    private void unpinMoment(Comments.Moment m) {
        U.toast(getContext(), "正在撤下…");
        Work.io(() -> {
            Recommend.Done done = new Recommend.Done() {
                @Override public void ok(List<Recommend.Item> items) {
                    U.ui(() -> {
                        if (!isAdded()) return;
                        recItems = items;
                        U.toast(getContext(), "已撤下推荐");
                    });
                }

                @Override public void fail(String message) {
                    U.ui(() -> U.toast(getContext(), "撤下失败：" + message));
                }
            };
            Recommend.unpin(App.ctx(), m.id, done);
        }, "rec-write");
    }

    /**
     * 动态流里能看到「删除」的只有博主本人（并且不是读者视角）。
     * 普通读者发出去的说说，只能回自己的个人主页去删。
     */
    private boolean canManageFeed() {
        return Account.loggedIn() && Account.canModerate() && !Prefs.get(App.ctx()).readerMode();
    }

    private static String when(long ts) {
        if (ts <= 0) return "";
        long d = (System.currentTimeMillis() - ts) / 1000;
        if (d < 60) return "刚刚";
        if (d < 3600) return (d / 60) + " 分钟前";
        if (d < 86400) return (d / 3600) + " 小时前";
        if (d < 2592000) return (d / 86400) + " 天前";
        return U.DATE.format(new java.util.Date(ts)).substring(0, 10);
    }

    private class Adapter extends RecyclerView.Adapter<Holder> {

        private final List<Comments.Moment> items = new ArrayList<>();

        void set(List<Comments.Moment> data) {
            items.clear();
            items.addAll(data);
            notifyDataSetChanged();
        }

        /** 自己发的说说按当前账号资料就地改名换头像，后端回写之外再兜一层。 */
        void refreshSelf() {
            if (!Account.loggedIn()) return;
            String me = Account.uid();
            if (me.isEmpty()) return;
            for (Comments.Moment m : items) {
                if (me.equals(m.uid)) {
                    m.name = Account.name();
                    m.avatar = Account.avatar();
                    m.role = Account.role();
                }
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_moment, parent, false);
            io.github.zxcv10336.blogadmin.Press.card(v);
            return new Holder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            final Comments.Moment m = items.get(position);
            Av.bind(h.av, m.name, m.avatar, 13f, m.role);
            h.name.setText(m.name.isEmpty() ? "读者" : m.name);
            h.time.setText(when(m.createdAt));
            h.text.setText(m.text);
            io.github.zxcv10336.blogadmin.LinkCard.attach(h.link, m.text);
            h.text.setVisibility(m.text.isEmpty() ? View.GONE : View.VISIBLE);

            h.images.removeAllViews();
            if (!m.images.isEmpty()) {
                float d = h.images.getResources().getDisplayMetrics().density;
                h.images.removeAllViews();
                if (m.images.size() == 1) {
                    ImageView iv = new ImageView(h.images.getContext());
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, (int) (230 * d));
                    lp.topMargin = (int) (12 * d);
                    iv.setLayoutParams(lp);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    Pics.load(iv, m.images.get(0), 10);
                    iv.setOnClickListener(v -> Photos.open(requireActivity(), m.images, 0));
                    h.images.addView(iv);
                } else {
                    int rows = (m.images.size() + 1) / 2;
                    for (int r = 0; r < rows; r++) {
                        LinearLayout row = new LinearLayout(h.images.getContext());
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, (int) (126 * d));
                        rl.topMargin = (int) (12 * d);
                        row.setLayoutParams(rl);
                        for (int c = 0; c < 2; c++) {
                            int at = r * 2 + c;
                            ImageView iv = new ImageView(h.images.getContext());
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                                    LinearLayout.LayoutParams.MATCH_PARENT, 1f);
                            if (c == 1) lp.leftMargin = (int) (6 * d);
                            iv.setLayoutParams(lp);
                            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                            if (at < m.images.size()) {
                                Pics.load(iv, m.images.get(at), 10);
                                final int tap = at;
                                iv.setOnClickListener(v -> Photos.open(requireActivity(), m.images, tap));
                            } else {
                                iv.setAlpha(0f);
                            }
                            row.addView(iv);
                        }
                        h.images.addView(row);
                    }
                }
            }

            if (canManageFeed()) {
                h.del.setVisibility(View.VISIBLE);
                h.del.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(requireContext())
                        .setTitle("删掉这条说说？")
                        .setMessage("删除后官网和你的个人主页都会消失。")
                        .setNegativeButton("留着", null)
                        .setPositiveButton("删除", (d1, w) -> Comments.momentDelete(m.id, new Comments.DoneCb() {
                            @Override public void ok() {
                                load();
                                U.toast(getContext(), "已删除");
                            }

                            @Override public void fail(String message) {
                                U.toast(getContext(), "删除失败：" + message);
                            }
                        }))
                        .show());
            } else {
                h.del.setVisibility(View.GONE);
            }

            h.itemView.setOnClickListener(v -> MomentDetailActivity.open(requireContext(), m));

            if (canManageFeed()) {
                h.itemView.setOnLongClickListener(v -> {
                    showRecMenu(m);
                    return true;
                });
            } else {
                h.itemView.setOnLongClickListener(null);
            }

            // 可见范围只在非公开时露出，不占普通说说的版面
            String vis = MomentActions.visLabel(m.vis);
            h.vis.setVisibility(vis.isEmpty() ? View.GONE : View.VISIBLE);
            h.vis.setText(vis);

            // 转发卡片：上面是自己写的话，下面是原贴快照
            if (m.isForward()) {
                h.fwd.setVisibility(View.VISIBLE);
                String srcLine = m.srcText.isEmpty() ? "（原说说没有文字）" : m.srcText;
                h.fwdText.setText(m.srcName.isEmpty() ? srcLine : m.srcName + "：" + srcLine);
                float dd = h.fwdImgs.getResources().getDisplayMetrics().density;
                h.fwdImgs.removeAllViews();
                h.fwdImgs.setVisibility(m.srcImages.isEmpty() ? View.GONE : View.VISIBLE);
                int show = Math.min(3, m.srcImages.size());
                for (int i = 0; i < show; i++) {
                    ImageView iv = new ImageView(h.fwdImgs.getContext());
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                            (int) (72 * dd), 1f);
                    if (i > 0) lp.leftMargin = (int) (6 * dd);
                    iv.setLayoutParams(lp);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    Pics.load(iv, m.srcImages.get(i), 8);
                    final int tap = i;
                    iv.setOnClickListener(v -> Photos.open(requireActivity(), m.srcImages, tap));
                    h.fwdImgs.addView(iv);
                }
            } else {
                h.fwd.setVisibility(View.GONE);
            }

            paintActs(h, m);

            h.like.setOnClickListener(v -> {
                if (!Account.loggedIn()) { U.toast(getContext(), "登录后才能点赞"); return; }
                final boolean on = !m.myLike;
                final int wasCount = m.likeCount;
                // 先画再发：手指离开就变红、数字跟着动，失败再退回去
                m.myLike = on;
                m.likeCount = Math.max(0, wasCount + (on ? 1 : -1));
                paintActs(h, m);
                Comments.momentLike(m.mid, on, new Comments.CountCb() {
                    @Override public void ok(boolean now, int count) {
                        m.myLike = now;
                        m.likeCount = count;
                        repaint(h, m);
                    }

                    @Override public void fail(String message) {
                        m.myLike = !on;
                        m.likeCount = wasCount;
                        repaint(h, m);
                        U.toast(getContext(), "点赞失败：" + message);
                    }
                });
            });
            h.cmt.setOnClickListener(v -> MomentActions.comments(requireContext(), m,
                    () -> paintActs(h, m)));
            h.fav.setOnClickListener(v -> {
                if (!Account.loggedIn()) { U.toast(getContext(), "登录后才能收藏"); return; }
                final boolean on = !m.myFav;
                final int wasCount = m.favCount;
                // 同上：收藏立刻变色、计数立刻变，不等服务器
                m.myFav = on;
                m.favCount = Math.max(0, wasCount + (on ? 1 : -1));
                paintActs(h, m);
                Comments.momentFav(m.mid, on, new Comments.CountCb() {
                    @Override public void ok(boolean now, int count) {
                        m.myFav = now;
                        m.favCount = count;
                        repaint(h, m);
                        U.toast(getContext(), now ? "已收藏，在「我的主页 · 收藏」里" : "已取消收藏");
                    }

                    @Override public void fail(String message) {
                        m.myFav = !on;
                        m.favCount = wasCount;
                        repaint(h, m);
                        U.toast(getContext(), "收藏失败：" + message);
                    }
                });
            });
            h.share.setOnClickListener(v -> MomentActions.forward(requireContext(), m, () -> load(true)));

            h.av.setOnClickListener(v -> UserPageActivity.open(requireContext(), m.uid, m.name));
            h.name.setOnClickListener(v -> UserPageActivity.open(requireContext(), m.uid, m.name));
        }

        /** 四个按钮只改文字，不重建视图，点一下立刻有反馈。 */
        void paintActs(Holder h, Comments.Moment m) {
            h.like.setText(m.likeCount > 0 ? "赞 " + m.likeCount : "赞");
            h.like.setTextColor(m.myLike
                    ? h.like.getContext().getColor(R.color.brand)
                    : h.like.getContext().getColor(R.color.ink_faint));
            h.cmt.setText(m.commentCount > 0 ? "评论 " + m.commentCount : "评论");
            h.fav.setText(m.favCount > 0 ? "收藏 " + m.favCount : "收藏");
            h.fav.setTextColor(m.myFav
                    ? h.fav.getContext().getColor(R.color.brand)
                    : h.fav.getContext().getColor(R.color.ink_faint));
            h.share.setText(m.forwardCount > 0 ? "转发 " + m.forwardCount : "转发");
        }

        /** 服务器回来时那一行可能已经滑走或复用，位置对上才重画，避免错位。 */
        void repaint(Holder h, Comments.Moment m) {
            int p = h.getBindingAdapterPosition();
            if (p >= 0 && p < items.size() && items.get(p) == m) paintActs(h, m);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView av;
        final TextView name;
        final TextView time;
        final TextView text;
        final TextView del;
        final TextView vis;
        final LinearLayout images;
        final LinearLayout fwd;
        final TextView fwdText;
        final LinearLayout fwdImgs;
        final TextView like;
        final TextView cmt;
        final TextView fav;
        final TextView share;
        final android.widget.FrameLayout link;

        Holder(@NonNull View v) {
            super(v);
            av = v.findViewById(R.id.m_av);
            name = v.findViewById(R.id.m_name);
            time = v.findViewById(R.id.m_time);
            text = v.findViewById(R.id.m_text);
            del = v.findViewById(R.id.m_del);
            vis = v.findViewById(R.id.m_vis);
            images = v.findViewById(R.id.m_images);
            fwd = v.findViewById(R.id.m_fwd);
            fwdText = v.findViewById(R.id.m_fwd_text);
            fwdImgs = v.findViewById(R.id.m_fwd_imgs);
            like = v.findViewById(R.id.m_like);
            cmt = v.findViewById(R.id.m_cmt);
            fav = v.findViewById(R.id.m_fav);
            share = v.findViewById(R.id.m_share);
            link = v.findViewById(R.id.m_link);
            // 四个动作按钮各自能"按下去"，不是四块贴纸
            io.github.zxcv10336.blogadmin.Press.tap(like);
            io.github.zxcv10336.blogadmin.Press.tap(cmt);
            io.github.zxcv10336.blogadmin.Press.tap(fav);
            io.github.zxcv10336.blogadmin.Press.tap(share);
        }
    }
}
