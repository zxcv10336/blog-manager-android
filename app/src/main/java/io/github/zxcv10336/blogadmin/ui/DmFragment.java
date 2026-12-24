package io.github.zxcv10336.blogadmin.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

import io.github.zxcv10336.blogadmin.Account;
import io.github.zxcv10336.blogadmin.Comments;
import io.github.zxcv10336.blogadmin.DmActivity;
import io.github.zxcv10336.blogadmin.DmChatActivity;
import io.github.zxcv10336.blogadmin.MsgWatch;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.MomentDetailActivity;
import io.github.zxcv10336.blogadmin.ReadActivity;
import io.github.zxcv10336.blogadmin.SubmissionsActivity;
import io.github.zxcv10336.blogadmin.UserPageActivity;

/**
 * 消息：底部第二个页签。上面是评论与回复，下面是私信会话，
 * 两边未读加起来就是底栏图标上的角标数字。
 */
public class DmFragment extends Fragment {

    public interface Unread {
        void onUnread(int n);
    }

    private RecyclerView list;
    private TextView state;
    private TextView empty;
    /** 消息页第一屏那张通知卡：条数、最新一条摘要、未读角标 */
    private TextView noticeSub;
    private TextView noticeBadge;
    /** 消息页第一屏那张群入口卡：副标题写几个群，右边挂未读数 */
    private TextView groupSub;
    private TextView groupBadge;
    /** 群的总数，用来写「3 个群」还是「建个群」；-1 表示还没读到，别急着下结论 */
    private int groupCount = -1;
    private MsgFeedAdapter adapter;
    private Unread unreadCb;
    private int seq = 0;

    private List<Comments.Notice> notices;
    private List<Comments.DmConv> convs;
    private int noticeUnread = 0;
    private int dmUnread = 0;
    private int groupUnread = 0;
    /** 上一次真正连网的时间：切页签、返回页面都别重复拉同一份数据 */
    private long lastFetch = 0L;
    /** 这次打开 App 里已经点掉的通知：后端还没标完时刷新回来也别再冒出来 */
    private final java.util.Set<String> gone = new java.util.HashSet<>();
    /** 缓存是不是已经铺上去了，铺过就不显示「读取中…」 */
    private boolean painted = false;

    public void setUnreadListener(Unread cb) { this.unreadCb = cb; }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View root = inflater.inflate(R.layout.fragment_dm, container, false);
        list = root.findViewById(R.id.dm_list);
        state = root.findViewById(R.id.dm_state);
        empty = root.findViewById(R.id.dm_empty);
        noticeSub = root.findViewById(R.id.dm_notice_sub);
        noticeBadge = root.findViewById(R.id.dm_notice_badge);
        root.findViewById(R.id.dm_notice_card).setOnClickListener(v ->
                io.github.zxcv10336.blogadmin.NoticeActivity.open(requireContext()));
        groupSub = root.findViewById(R.id.dm_group_sub);
        groupBadge = root.findViewById(R.id.dm_group_badge);
        root.findViewById(R.id.dm_group_card).setOnClickListener(v ->
                io.github.zxcv10336.blogadmin.GroupListActivity.open(requireContext()));

        list.setLayoutManager(new LinearLayoutManager(getContext()));
        ScrollGate.attach(list);
        adapter = new MsgFeedAdapter(this::openNotice,
                t -> DmChatActivity.open(requireContext(), t.uid, t.name));
        list.setAdapter(adapter);
        gone.addAll(Prefs().readNotices());

        paintCached();
        return root;
    }

    @Override
    public void onResume() {
        super.onResume();
        paintCached();
        refresh();
    }

    /**
     * 把上次的列表立刻铺上去（内存里没有就读本地快照）。
     * 点开消息页第一眼就有内容，不再先看几秒「读取中…」。
     */
    private final MsgWatch.OnData watcher = (noticesIn, nu, convsIn, cu) -> {
        if (!isAdded() || getView() == null) return;
        if (noticesIn != null) {
            java.util.List<Comments.Notice> kept = new java.util.ArrayList<>();
            for (Comments.Notice x : noticesIn) if (!x.read && !gone.contains(x.id)) kept.add(x);
            notices = kept;
            noticeUnread = Math.max(0, nu - (noticesIn.size() - kept.size()));
            painted = true;
        }
        if (convsIn != null) {
            convs = convsIn;
            dmUnread = cu;
            painted = true;
        }
        // 群未读跟着同一条轮询回来，不用等切页签才刷
        if (MsgWatch.groupsKnown()) {
            groupUnread = MsgWatch.groupUnread();
            groupCount = MsgWatch.groupCount();
        }
        paint();
    };

    @Override
    public void onStart() {
        super.onStart();
        MsgWatch.add(watcher);
    }

    @Override
    public void onStop() {
        MsgWatch.remove(watcher);
        super.onStop();
    }

    private void paintCached() {
        if (state == null || !isAdded()) return;
        Account.init(requireContext());
        if (!Account.loggedIn()) return;
        if (notices == null) {
            Comments.Snap<Comments.Notice> sn = Comments.cachedNotices();
            if (!sn.items.isEmpty()) {
                notices = sn.items;
                noticeUnread = sn.unread;
            }
        }
        if (convs == null) {
            Comments.Snap<Comments.DmConv> sc = Comments.cachedConvs();
            if (!sc.items.isEmpty()) {
                convs = sc.items;
                dmUnread = sc.unread;
            }
        }
        if (notices != null || convs != null) {
            painted = true;
            paint();
        }
    }

    public void refresh() { refresh(false); }

    /** force=true 时忽略节流（下拉、手动刷新用）。 */
    public void refresh(boolean force) {
        if (state == null) return;
        Account.init(requireContext());
        // 前台看守每 20 秒已经在同步，刚拉过就别再打一遍网络
        if (!force && painted && System.currentTimeMillis() - lastFetch < 8000) return;
        lastFetch = System.currentTimeMillis();
        if (!Account.loggedIn()) {
            notices = null;
            convs = null;
            adapter.set(null, null);
            state.setText("未登录");
            empty.setVisibility(View.VISIBLE);
            empty.setText("到「我的」用博客账号登录后，\n评论回复和私信都会出现在这里。");
            if (unreadCb != null) unreadCb.onUnread(0);
            return;
        }
        final int mine = ++seq;
        if (!painted) state.setText("读取中…");
        final boolean hadNotice = notices != null;
        final boolean hadConv = convs != null;
        Comments.notices(new Comments.NoticesCb() {
            @Override public void ok(List<Comments.Notice> items, int unread) {
                if (mine != seq || !isAdded()) return;
                java.util.List<Comments.Notice> kept = new java.util.ArrayList<>();
                java.util.Set<String> onServer = new java.util.HashSet<>();
                for (Comments.Notice x : items) {
                    onServer.add(x.id);
                    if (!x.read && !gone.contains(x.id)) kept.add(x);
                }
                gone.retainAll(onServer);
                Prefs().saveReadNotices(gone);
                notices = kept;
                noticeUnread = Math.max(0, unread - (items.size() - kept.size()));
                painted = true;
                Comments.saveNotices(items, unread);
                paint();
            }

            @Override public void fail(String message) {
                if (mine != seq || !isAdded()) return;
                // 已有缓存就留着，别因为一次网络抖动把列表清空
                if (!hadNotice) {
                    notices = null;
                    noticeUnread = 0;
                    state.setText("评论回复读取失败：" + message);
                }
                paint();
            }
        });
        Comments.threads(new Comments.ThreadsCb() {
            @Override public void ok(List<Comments.DmConv> items, int unread) {
                if (mine != seq || !isAdded()) return;
                convs = items;
                dmUnread = unread;
                painted = true;
                Comments.saveConvs(items, unread);
                paint();
            }

            @Override public void fail(String message) {
                if (mine != seq || !isAdded()) return;
                if (!hadConv) {
                    convs = null;
                    dmUnread = 0;
                }
                paint();
            }
        });
        Comments.groupList(new Comments.GroupListCb() {
            @Override public void ok(List<Comments.Group> items, int unread) {
                if (mine != seq || !isAdded()) return;
                groupUnread = unread;
                groupCount = items == null ? 0 : items.size();
                paintGroupCard();
                paint();
            }

            @Override public void fail(String message) { /* 群列表读不到不影响消息页 */ }
        });
    }

    /**
     * 通知卡：没通知就写一句「这里会有评论和回复」，有通知就把最新那条的来人说清楚，
     * 未读数单独挂红角标。点卡片进「全部通知」页。
     */
    private void paintNoticeCard() {
        if (!isAdded() || noticeSub == null) return;
        int n = notices == null ? 0 : notices.size();
        if (n == 0) {
            noticeSub.setText("评论、回复、点赞、关注、审核结果都在这");
        } else {
            Comments.Notice top = notices.get(0);
            String who = top.fromName == null || top.fromName.isEmpty() ? "有人" : top.fromName;
            String tail = top.excerpt == null ? "" : top.excerpt.trim();
            if (tail.length() > 16) tail = tail.substring(0, 16) + "…";
            String body = tail.isEmpty() ? who + " 有新动态" : who + "：" + tail;
            noticeSub.setText(n + " 条 · " + body);
        }
        if (noticeBadge != null) {
            if (noticeUnread > 0) {
                noticeBadge.setVisibility(View.VISIBLE);
                noticeBadge.setText(noticeUnread > 99 ? "99+" : String.valueOf(noticeUnread));
            } else {
                noticeBadge.setVisibility(View.GONE);
            }
        }
    }

    /**
     * 群入口卡：有群就写「3 个群 · 2 条新消息」，没群就写「建个群…」，
     * 未读数单独挂一个红色角标，扫一眼就知道要不要点进去。
     */
    private void paintGroupCard() {
        if (!isAdded()) return;
        if (groupSub != null) {
            if (groupCount < 0) {
                // 还没读到群列表，先不动文案，别让人以为群没了
            } else if (groupCount == 0) {
                groupSub.setText("建个群，把几个人拉进来一起聊");
            } else if (groupUnread > 0) {
                groupSub.setText(groupCount + " 个群 · " + groupUnread + " 条新消息");
            } else {
                groupSub.setText(groupCount + " 个群 · 都看完了");
            }
        }
        if (groupBadge != null) {
            if (groupUnread > 0) {
                groupBadge.setVisibility(View.VISIBLE);
                groupBadge.setText(groupUnread > 99 ? "99+" : String.valueOf(groupUnread));
            } else {
                groupBadge.setVisibility(View.GONE);
            }
        }
    }

    private void paint() {
        if (!isAdded() || adapter == null) return;
        paintNoticeCard();
        paintGroupCard();
        boolean hasNotice = notices != null && !notices.isEmpty();
        boolean hasConv = convs != null && !convs.isEmpty();
        adapter.set(null, convs);   // 通知已经收进上面的卡片，列表只留私信
        int total = noticeUnread + dmUnread + groupUnread;
        if (unreadCb != null) unreadCb.onUnread(total);
        empty.setVisibility(hasConv ? View.GONE : View.VISIBLE);
        if (!hasConv) {
            empty.setText("还没有私信\n评论和回复在上面那张「通知」卡里\n群里的话点「我的群聊」");
        }
        StringBuilder sb = new StringBuilder();
        if (hasNotice) sb.append(notices.size()).append(" 条通知");
        if (hasConv) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(convs.size()).append(" 个私信会话");
        }
        if (total > 0) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(total).append(" 条未读");
        }
        state.setText(sb.length() == 0 ? "读取中…" : sb.toString());
    }

    /**
     * 点一条通知：先从本地摘掉，再去后端标已读，然后交给 NoticeRouter 决定跳哪。
     */
    private void openNotice(Comments.Notice n) {
        removeLocally(n);
        markReadOnServer(n.id, 0);
        io.github.zxcv10336.blogadmin.NoticeRouter.open(requireContext(), n);
    }

    /** 本地摘掉一条：列表、未读数、底栏角标、落盘快照一次同步。 */
    private void removeLocally(Comments.Notice n) {
        if (notices != null) notices.remove(n);
        gone.add(n.id);
        n.read = true;
        Prefs().addReadNotice(n.id);
        io.github.zxcv10336.blogadmin.Inbox.dropNoticeFromElsewhere(n.id, n.createdAt);
        if (noticeUnread > 0) noticeUnread--;
        if (notices != null && notices.isEmpty()) noticeUnread = 0;
        Comments.saveNotices(notices == null ? new java.util.ArrayList<>() : notices, noticeUnread);
        paint();
        MsgWatch.kick();
    }

    /** 标已读失败就静默重试，最多两次；界面上那条已经没了，不用回滚。 */
    private void markReadOnServer(String id, int attempt) {
        Comments.noticeRead(id, new Comments.DoneCb() {
            @Override public void ok() { }

            @Override public void fail(String message) {
                if (attempt >= 2 || !isAdded() || state == null) return;
                state.postDelayed(() -> {
                    if (isAdded() && state != null) markReadOnServer(id, attempt + 1);
                }, 1500);
            }
        });
    }

    private void toast(String message) {
        if (isAdded()) android.widget.Toast.makeText(requireContext(), message,
                android.widget.Toast.LENGTH_SHORT).show();
    }

    private io.github.zxcv10336.blogadmin.Prefs Prefs() {
        return io.github.zxcv10336.blogadmin.Prefs.get(requireContext());
    }

    private void pickPeer() {
        Comments.dmPeers(new Comments.PeersCb() {
            @Override public void ok(List<Comments.User> users) {
                if (!isAdded()) return;
                if (users.isEmpty()) {
                    AppDialog.sheet(requireContext(), "还没有读者",
                            "等有人注册账号后就能私信了。", new String[]{"知道了"}, -1, i -> {});
                    return;
                }
                String[] labels = new String[users.size()];
                for (int i = 0; i < users.size(); i++) {
                    Comments.User u = users.get(i);
                    labels[i] = u.name + (u.isAdmin() ? "（博主）" : (u.isEditor() ? "（编辑）" : ""));
                }
                AppDialog.sheet(requireContext(), "给谁发消息", "选一位读者单独聊天", labels, -1, index -> {
                    Comments.User u = users.get(index);
                    DmChatActivity.open(requireContext(), u.uid, u.name);
                });
            }

            @Override public void fail(String message) {
                if (!isAdded()) return;
                AppDialog.sheet(requireContext(), "读取读者失败", io.github.zxcv10336.blogadmin.CloudStatus.friendly(message), new String[]{"知道了"}, -1, i -> {});
            }
        });
    }

    public static void openList(android.content.Context ctx) {
        Intent i = new Intent(ctx, DmActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }
}
