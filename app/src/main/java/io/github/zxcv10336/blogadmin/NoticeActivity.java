package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.MsgFeedAdapter;

/**
 * 全部通知：评论、回复、点赞、收藏、新关注、投稿审核、被投稿，一条不落地列在这里。
 * 消息页顶部那张「通知」卡点进来就是这里。
 */
public class NoticeActivity extends BaseActivity {

    private RecyclerView list;
    private TextView state;
    private TextView empty;
    private TextView readAll;
    private MsgFeedAdapter adapter;
    private androidx.swiperefreshlayout.widget.SwipeRefreshLayout swipe;
    /** 一次只拉一份，下拉和返回触发撞在一起时别打两遍 */
    private boolean busy = false;

    private List<Comments.Notice> data = null;
    private int unread = 0;
    /** 这次打开 App 里已经点掉的通知，刷新回来也别再冒出来 */
    private final Set<String> gone = new HashSet<>();

    public static void open(android.content.Context ctx) {
        ctx.startActivity(new android.content.Intent(ctx, NoticeActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notice);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.nt_list);
        state = findViewById(R.id.nt_state);
        empty = findViewById(R.id.nt_empty);
        readAll = findViewById(R.id.nt_read_all);
        swipe = findViewById(R.id.nt_swipe);
        swipe.setOnRefreshListener(this::load);
        swipe.setColorSchemeColors(0xFF2F6BFF);

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MsgFeedAdapter(this::openNotice, null);
        adapter.showHeads = false;   // 这一页整页都是通知，不再需要分栏标题
        list.setAdapter(adapter);
        padBottom(list);

        gone.addAll(Prefs.get(NoticeActivity.this).readNotices());

        readAll.setOnClickListener(v -> {
            // 这一页是「历史账本」，标已读只是把红点摘掉，条目留着以后还能翻
            if (data != null) {
                for (Comments.Notice x : data) {
                    x.read = true;
                    gone.add(x.id);
                }
            }
            unread = 0;
            Prefs.get(NoticeActivity.this).saveReadNotices(gone);
            // 首页胶囊是另一份栈：这里不摘，点开过的通知还会在胶囊里挂着
            Inbox.dropAllNoticesFromElsewhere();
            Comments.saveNotices(new ArrayList<>(), 0);
            paint();
            MsgWatch.kick();
            io.github.zxcv10336.blogadmin.U.toast(NoticeActivity.this, "已全部标为已读");
            markRead("", 0);
        });

        Account.init(this);
        if (!Account.loggedIn()) {
            state.setText("登录后才能看通知");
            empty.setVisibility(View.VISIBLE);
            empty.setText("到「我的」用博客账号登录后，\n评论、回复、点赞和审核结果都会出现在这里。");
            readAll.setVisibility(View.GONE);
            return;
        }
        Comments.Snap<Comments.Notice> sn = Comments.cachedNoticesAll();
        if (sn.items.isEmpty()) sn = Comments.cachedNotices();
        if (!sn.items.isEmpty()) {
            data = sn.items;
            unread = sn.unread;
            paint();
        } else {
            state.setText("读取中…");
        }
        // 真正的请求交给 onResume：生命周期一定会走到那里，也不用在这里拉两遍
    }

    private void load() {
        if (busy) {
            if (swipe != null) swipe.setRefreshing(false);
            return;
        }
        busy = true;
        // all=true：评论、回复、点赞、关注、审核结果，连看过的历史一起拉（服务端给最近 120 条）
        Comments.notices(true, new Comments.NoticesCb() {
            @Override public void ok(List<Comments.Notice> items, int unreadIn) {
                busy = false;
                if (swipe != null) swipe.setRefreshing(false);
                if (isFinishing()) return;
                List<Comments.Notice> all = new ArrayList<>();
                Set<String> onServer = new HashSet<>();
                int unreadNow = 0;
                for (Comments.Notice x : items) {
                    onServer.add(x.id);
                    // 本地记过点过的也当已读：服务端没标上时不至于又红一片
                    if (gone.contains(x.id)) x.read = true;
                    if (!x.read) unreadNow++;
                    all.add(x);
                }
                gone.retainAll(onServer);
                Prefs.get(NoticeActivity.this).saveReadNotices(gone);
                data = all;
                unread = unreadNow;
                paint();
            }

            @Override public void fail(String message) {
                busy = false;
                if (swipe != null) swipe.setRefreshing(false);
                if (isFinishing()) return;
                if (data == null) {
                    state.setText("通知读取失败：" + message);
                    empty.setVisibility(View.VISIBLE);
                    empty.setText("网络稳一点再进来，\n或者下拉消息页刷一下。");
                }
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从详情页、审稿页回来，或者停在这一页时又来了通知：进来就重拉一遍
        if (!Account.loggedIn()) return;
        // 轮询刚同步过、手上又有缓存，就别再来一遍；没缓存时无论如何要拉
        if (data != null && System.currentTimeMillis() - MsgWatch.lastSyncAt() < 4000) return;
        load();
    }

    /** 历史里还没点开的那部分：给胶囊那份快照用。 */
    private List<Comments.Notice> unreadOnly() {
        List<Comments.Notice> out = new ArrayList<>();
        if (data == null) return out;
        for (Comments.Notice x : data) if (!x.read) out.add(x);
        return out;
    }

    private void paint() {
        if (list == null) return;
        adapter.set(data, null);
        int n = data == null ? 0 : data.size();
        state.setText(n == 0 ? "" : "共 " + n + " 条" + (unread > 0 ? " · " + unread + " 条未读" : " · 都看过了"));
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        if (n == 0) empty.setText("还没有通知\n有人评论、回复、点赞、关注你，或者投稿进来，都会出现在这里");
        readAll.setVisibility(unread > 0 && n > 0 ? View.VISIBLE : View.GONE);
    }

    /** 标已读：失败就重试两次。本地已经摘掉了，界面不用等它，但服务端得标上，网页端和别的设备才不会一直红点。 */
    private void markRead(final String id, final int attempt) {
        Comments.noticeRead(id, new Comments.DoneCb() {
            @Override public void ok() { }
            @Override public void fail(String message) {
                if (attempt >= 2) {
                    if (id.isEmpty()) io.github.zxcv10336.blogadmin.U.toast(NoticeActivity.this, "已全部标为已读，服务端稍后会跟上");
                    return;
                }
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                    if (!isFinishing()) markRead(id, attempt + 1);
                }, 1500);
            }
        });
    }

    /** 点一条：标已读（条目留在历史里），首页胶囊那份摘掉，再按类型跳页面。 */
    private void openNotice(Comments.Notice x) {
        boolean wasUnread = !x.read;
        x.read = true;
        gone.add(x.id);
        Prefs.get(NoticeActivity.this).addReadNotice(x.id);
        Inbox.dropNoticeFromElsewhere(x.id, x.createdAt);
        if (wasUnread && unread > 0) unread--;
        // 未读快照（胶囊那份）只留没点开的
        Comments.saveNotices(unreadOnly(), unread);
        paint();
        MsgWatch.kick();
        markRead(x.id, 0);
        NoticeRouter.open(this, x);
    }
}
