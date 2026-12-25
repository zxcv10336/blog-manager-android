package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 挑人：建群、拉人进群都用这一页，勾完点确定把人带回去。 */
public class PickUsersActivity extends BaseActivity {

    private final List<Comments.User> data = new ArrayList<>();
    private final Set<String> chosen = new HashSet<>();
    private final Set<String> skip = new HashSet<>();
    private Adapter adapter;
    private TextView state;
    private TextView done;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pick_users);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        String title = getIntent().getStringExtra("title");
        if (title != null && !title.isEmpty()) toolbar.setTitle(title);
        ArrayList<String> skipList = getIntent().getStringArrayListExtra("skip");
        if (skipList != null) skip.addAll(skipList);

        state = findViewById(R.id.pu_state);
        done = findViewById(R.id.pu_done);
        RecyclerView list = findViewById(R.id.pu_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new Adapter();
        list.setAdapter(adapter);
        padBottom(list);

        done.setOnClickListener(v -> {
            Intent out = new Intent();
            out.putStringArrayListExtra("uids", new ArrayList<>(chosen));
            setResult(RESULT_OK, out);
            finish();
        });
        paintDone();

        state.setText("读取联系人…");
        Comments.dmPeers(new Comments.PeersCb() {
            @Override public void ok(List<Comments.User> users) {
                data.clear();
                for (Comments.User u : users) {
                    if (skip.contains(u.uid)) continue;
                    data.add(u);
                }
                adapter.notifyDataSetChanged();
                state.setText(data.isEmpty() ? "还没有可以拉的人" : "共 " + data.size() + " 人，勾选后点确定");
            }

            @Override public void fail(String message) {
                state.setText("读取失败：" + message);
            }
        });
    }

    private void paintDone() {
        done.setText(chosen.isEmpty() ? "确定" : "确定（" + chosen.size() + "）");
        done.setAlpha(chosen.isEmpty() ? 0.6f : 1f);
    }

    private class Adapter extends RecyclerView.Adapter<Adapter.VH> {

        class VH extends RecyclerView.ViewHolder {
            final TextView avatar, name, last, badge;
            final View root;

            VH(View v) {
                super(v);
                root = v;
                avatar = v.findViewById(R.id.dr_avatar);
                name = v.findViewById(R.id.dr_name);
                last = v.findViewById(R.id.dr_last);
                badge = v.findViewById(R.id.dr_badge);
                v.findViewById(R.id.dr_time).setVisibility(View.GONE);
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(getLayoutInflater().inflate(R.layout.item_dm, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            Comments.User u = data.get(position);
            String name = u.name == null || u.name.isEmpty() ? "读者" : u.name;
            h.avatar.setText(name.substring(0, 1));
            h.name.setText(name);
            h.last.setText("admin".equals(u.role) ? "博主" : "editor".equals(u.role) ? "编辑" : "读者");
            boolean on = chosen.contains(u.uid);
            h.badge.setVisibility(on ? View.VISIBLE : View.GONE);
            h.badge.setText("✓");
            h.root.setOnClickListener(v -> {
                if (chosen.contains(u.uid)) chosen.remove(u.uid);
                else chosen.add(u.uid);
                notifyItemChanged(position);
                paintDone();
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }
}
