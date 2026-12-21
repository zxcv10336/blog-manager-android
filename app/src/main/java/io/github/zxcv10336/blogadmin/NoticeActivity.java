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

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new MsgFeedAdapter(this::openNotice, null);
        adapter.showHeads = false;   // 这一页整页都是通知，不再需要分栏标题
        list.setAdapter(adapter);
        padBottom(list);

        gone.addAll(Prefs.get(NoticeActivity.this).readNotices());

        readAll.setOnClickListener(v -> {
            if (data != null) {
                for (Comments.Notice x : data) gone.add(x.id);
                data.clear();
            }
            unread = 0;
            Prefs.get(NoticeActivity.this).saveReadNotices(gone);
            Comments.saveNotices(new ArrayList<>(), 0);
            paint();
            MsgWatch.kick();
            Comments.noticeRead("", new Comments.DoneCb() {
                @Override public void ok() { }
                @Override public void fail(String message) { io.github.zxcv10336.blogadmin.U.toast(NoticeActivity.this, message); }
            });
        });

        Account.init(this);
        if (!Account.loggedIn()) {
            state.setText("登录后才能看通知");
            empty.setVisibility(View.VISIBLE);
            empty.setText("到「我的」用博客账号登录后，\n评论、回复、点赞和审核结果都会出现在这里。");
            readAll.setVisibility(View.GONE);
            return;
        }
        Comments.Snap<Comments.Notice> sn = Comments.cachedNotices();
        if (!sn.items.isEmpty()) {
            data = sn.items;
            unread = sn.unread;
            paint();
        } else {
            state.setText("读取中…");
        }
        load();
    }

    private void load() {
        Comments.notices(new Comments.NoticesCb() {
            @Override public void ok(List<Comments.Notice> items, int unreadIn) {
                if (isFinishing()) return;
                List<Comments.Notice> kept = new ArrayList<>();
                Set<String> onServer = new HashSet<>();
                for (Comments.Notice x : items) {
                    onServer.add(x.id);
                    if (!x.read && !gone.contains(x.id)) kept.add(x);
                }
                gone.retainAll(onServer);
                Prefs.get(NoticeActivity.this).saveReadNotices(gone);
                data = kept;
                unread = Math.max(0, unreadIn - (items.size() - kept.size()));
                Comments.saveNotices(items, unreadIn);
                paint();
            }

            @Override public void fail(String message) {
                if (isFinishing()) return;
                if (data == null) {
                    state.setText("通知读取失败：" + message);
                    empty.setVisibility(View.VISIBLE);
                    empty.setText("网络稳一点再进来，\n或者下拉消息页刷一下。");
                }
            }
        });
    }

    private void paint() {
        if (list == null) return;
        adapter.set(data, null);
        int n = data == null ? 0 : data.size();
        state.setText(n == 0 ? "" : n + " 条通知" + (unread > 0 ? " · " + unread + " 条未读" : " · 都看过了"));
        empty.setVisibility(n == 0 ? View.VISIBLE : View.GONE);
        if (n == 0) empty.setText("还没有通知\n有人评论、回复、点赞、关注你，或者投稿进来，都会出现在这里");
        readAll.setVisibility(unread > 0 && n > 0 ? View.VISIBLE : View.GONE);
    }

    /** 点一条：先从本地摘掉，再去后端标已读，最后按类型跳页面。 */
    private void openNotice(Comments.Notice x) {
        if (data != null) data.remove(x);
        gone.add(x.id);
        x.read = true;
        Prefs.get(NoticeActivity.this).addReadNotice(x.id);
        if (unread > 0) unread--;
        if (data != null && data.isEmpty()) unread = 0;
        Comments.saveNotices(data == null ? new ArrayList<>() : data, unread);
        paint();
        MsgWatch.kick();
        Comments.noticeRead(x.id, new Comments.DoneCb() {
            @Override public void ok() { }
            @Override public void fail(String message) { }
        });
        NoticeRouter.open(this, x);
    }
}
