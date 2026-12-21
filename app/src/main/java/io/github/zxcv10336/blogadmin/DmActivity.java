package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.List;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.DmAdapter;

/** 私信列表：博主可以从这里挑一位读者单独发消息，读者也能在这里查看和回复。 */
public class DmActivity extends BaseActivity {

    private RecyclerView list;
    private TextView state;
    private TextView empty;
    private TextView newBtn;
    private DmAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dm);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.dm_list);
        state = findViewById(R.id.dm_state);
        empty = findViewById(R.id.dm_empty);
        newBtn = findViewById(R.id.dm_new);
        findViewById(R.id.dm_groups).setOnClickListener(v -> GroupListActivity.open(this));

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new DmAdapter(t -> DmChatActivity.open(this, t.uid, t.name));
        list.setAdapter(adapter);
        padBottom(list);

        newBtn.setVisibility(Account.isAdmin() ? View.VISIBLE : View.GONE);
        newBtn.setOnClickListener(v -> pickPeer());

        Account.init(this);
        if (!Account.loggedIn()) {
            state.setText("登录后才能收发私信");
            empty.setVisibility(View.VISIBLE);
            empty.setText("先到「评论管理」登录账号");
            return;
        }
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Account.loggedIn()) load();
    }

    private void load() {
        state.setText("读取中…");
        Comments.threads(new Comments.ThreadsCb() {
            @Override public void ok(List<Comments.DmConv> items, int unread) {
                adapter.set(items);
                empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                empty.setText(Account.isAdmin()
                        ? "还没有私信\n点上方「新私信」挑一位读者"
                        : "还没有私信");
                state.setText(items.isEmpty()
                        ? ""
                        : "共 " + items.size() + " 个会话" + (unread > 0 ? " · 未读 " + unread + " 条" : ""));
            }

            @Override public void fail(String message) {
                state.setText("读取失败：" + message);
                empty.setVisibility(View.VISIBLE);
                empty.setText("读取失败，稍后重试");
            }
        });
    }

    /** 博主：列出所有注册账号，选一位开始对话。 */
    private void pickPeer() {
        Comments.dmPeers(new Comments.PeersCb() {
            @Override public void ok(List<Comments.User> users) {
                if (users.isEmpty()) {
                    AppDialog.sheet(DmActivity.this, "还没有读者", "等有人注册账号后就能私信了。", new String[]{"知道了"}, -1, i -> {});
                    return;
                }
                String[] labels = new String[users.size()];
                for (int i = 0; i < users.size(); i++) {
                    Comments.User u = users.get(i);
                    labels[i] = u.name + (u.isAdmin() ? "（博主）" : (u.isEditor() ? "（编辑）" : ""));
                }
                AppDialog.sheet(DmActivity.this, "给谁发消息", "选一位读者单独聊天", labels, -1, index -> {
                    Comments.User u = users.get(index);
                    DmChatActivity.open(DmActivity.this, u.uid, u.name);
                });
            }

            @Override public void fail(String message) {
                AppDialog.sheet(DmActivity.this, "读取读者失败", io.github.zxcv10336.blogadmin.CloudStatus.friendly(message), new String[]{"知道了"}, -1, i -> {});
            }
        });
    }

    /** 横幅点进来时可以直接定位到某个人。 */
    public static void openChat(android.content.Context ctx, String uid, String name) {
        Intent i = new Intent(ctx, DmChatActivity.class);
        i.putExtra("uid", uid);
        i.putExtra("name", name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }
}
