package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 我加入的群：列出群会话，右上角新建。 */
public class GroupListActivity extends BaseActivity {

    private static final int REQ_PICK = 41;

    private RecyclerView list;
    private TextView state;
    private TextView empty;
    private final List<Comments.Group> data = new ArrayList<>();
    private Adapter adapter;
    private androidx.swiperefreshlayout.widget.SwipeRefreshLayout swipe;

    public static void open(android.content.Context ctx) {
        ctx.startActivity(new Intent(ctx, GroupListActivity.class));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_group_list);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.gl_list);
        state = findViewById(R.id.gl_state);
        empty = findViewById(R.id.gl_empty);
        TextView newBtn = findViewById(R.id.gl_new);
        newBtn.setVisibility(View.VISIBLE);
        swipe = findViewById(R.id.gl_swipe);
        swipe.setOnRefreshListener(this::load);
        swipe.setColorSchemeColors(0xFF2F6BFF);

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        list.setAdapter(adapter);
        padBottom(list);

        newBtn.setOnClickListener(v -> createGroup());
        Account.init(this);
        if (!Account.loggedIn()) {
            state.setText("登录后才能用群聊");
            empty.setVisibility(View.VISIBLE);
            empty.setText("先到「设置 → 账号」登录");
            newBtn.setVisibility(View.GONE);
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
        if (data.isEmpty()) state.setText("读取中…");
        Comments.groupList(new Comments.GroupListCb() {
            @Override public void ok(List<Comments.Group> groups, int unread) {
                if (swipe != null) swipe.setRefreshing(false);
                data.clear();
                data.addAll(groups);
                adapter.notifyDataSetChanged();
                state.setText(groups.isEmpty() ? "" : groups.size() + " 个群" + (unread > 0 ? " · " + unread + " 条未读" : ""));
                empty.setVisibility(groups.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override public void fail(String message) {
                if (swipe != null) swipe.setRefreshing(false);
                state.setText("读取失败：" + message);
                empty.setVisibility(data.isEmpty() ? View.VISIBLE : View.GONE);
                empty.setText("读取失败\n" + message);
            }
        });
    }

    private void createGroup() {
        AppDialog.prompt(this, "新建群聊", "先起个名字，下一步挑成员", "群名", "", (d, name) -> {
            d.dismiss();
            Intent i = new Intent(this, PickUsersActivity.class);
            i.putExtra("title", "选择成员");
            startActivityForResult(i, REQ_PICK);
            pendingName = name;
        });
    }

    private String pendingName = "";

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) return;
        ArrayList<String> uids = data.getStringArrayListExtra("uids");
        if (uids == null || uids.isEmpty()) {
            U.toast(this, "至少要选一个人");
            return;
        }
        state.setText("正在建群…");
        Comments.groupCreate(pendingName, uids, new Comments.GidCb() {
            @Override public void ok(String gid) {
                state.setText("");
                DmChatActivity.openGroup(GroupListActivity.this, gid, pendingName);
                load();
            }

            @Override public void fail(String message) {
                state.setText("建群失败：" + message);
            }
        });
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.VH> {

        class VH extends RecyclerView.ViewHolder {
            final TextView avatar, name, last, time, badge;
            final View root;

            VH(View v) {
                super(v);
                root = v;
                avatar = v.findViewById(R.id.dr_avatar);
                name = v.findViewById(R.id.dr_name);
                last = v.findViewById(R.id.dr_last);
                time = v.findViewById(R.id.dr_time);
                badge = v.findViewById(R.id.dr_badge);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(getLayoutInflater().inflate(R.layout.item_dm, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Comments.Group g = data.get(position);
            String title = g.name == null || g.name.isEmpty() ? "群聊" : g.name;
            h.avatar.setText(title.substring(0, 1));
            h.name.setText(title + (g.memberCount > 0 ? "  (" + g.memberCount + ")" : ""));
            String last = g.last == null ? "" : g.last;
            if (last.startsWith("[:sys:]")) last = last.replace("[:sys:] ", "");
            h.last.setText(last);
            h.time.setText(g.at > 0
                    ? new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(new Date(g.at)) : "");
            if (g.unread > 0) {
                h.badge.setVisibility(View.VISIBLE);
                h.badge.setText(g.unread > 99 ? "99+" : String.valueOf(g.unread));
            } else {
                h.badge.setVisibility(View.GONE);
            }
            h.root.setOnClickListener(v ->
                    DmChatActivity.openGroup(GroupListActivity.this, g.gid, title));
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }
}
