package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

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
import io.github.zxcv10336.blogadmin.ui.ManageRowAdapter;

/**
 * 说说管理：把后端里已经发出去的说说按时间倒序列出来，
 * 能点开看详情、能上/撤精选、能去作者主页、能删。
 */
public class MomentManageActivity extends BaseActivity {

    private static final int PAGE = 20;

    private RecyclerView list;
    private TextView count;
    private TextView emptyView;
    private EditText search;
    private ManageRowAdapter adapter;

    private final List<Comments.Moment> all = new ArrayList<>();
    private List<Recommend.Item> manual;
    private int total;
    private boolean loading;
    private boolean hasMore = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manage);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.mg_list));
        toolbar.setTitle("说说管理");
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.mg_list);
        count = findViewById(R.id.mg_count);
        emptyView = findViewById(R.id.mg_empty);
        search = findViewById(R.id.mg_search);
        search.setHint("搜正文、作者");

        LinearLayoutManager lm = new LinearLayoutManager(this);
        list.setLayoutManager(lm);
        adapter = new ManageRowAdapter(new ManageRowAdapter.Listener() {
            @Override public void onOpen(ManageRowAdapter.Row row) {
                if (row.tag instanceof Comments.Moment) {
                    MomentDetailActivity.open(MomentManageActivity.this, (Comments.Moment) row.tag);
                }
            }

            @Override public void onMore(ManageRowAdapter.Row row, View anchor) {
                if (row.tag instanceof Comments.Moment) menu((Comments.Moment) row.tag);
            }
        });
        list.setAdapter(adapter);

        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView rv, int dx, int dy) {
                if (dy <= 0) return;
                if (lm.findLastVisibleItemPosition() >= adapter.getItemCount() - 3) loadMore();
            }
        });

        findViewById(R.id.mg_refresh).setOnClickListener(v -> reload());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { render(); }

            @Override public void afterTextChanged(Editable s) { }
        });

        reload();
    }

    private void reload() {
        all.clear();
        total = 0;
        hasMore = true;
        adapter.submit(new ArrayList<>());
        load(0);
        loadManual();
    }

    private void loadMore() {
        if (loading || !hasMore) return;
        load(all.size());
    }

    private void load(int skip) {
        if (!Comments.configured()) {
            count.setText("还没配后端，说说读不出来");
            emptyView.setText("到「站点设置 · 后端与仪表盘」填一个地址");
            emptyView.setVisibility(View.VISIBLE);
            return;
        }
        loading = true;
        if (skip == 0) count.setText("正在读说说…");
        Comments.momentList(skip, new Comments.MomentListCb() {
            @Override public void ok(Comments.MomentPage page) {
                if (isFinishing()) return;
                loading = false;
                List<Comments.Moment> items = page == null ? new ArrayList<>() : page.items;
                total = page == null ? 0 : page.total;
                hasMore = page != null && page.hasMore && !items.isEmpty();
                all.addAll(items);
                render();
            }

            @Override public void fail(String message) {
                if (isFinishing()) return;
                loading = false;
                count.setText("读不出来：" + message);
                if (all.isEmpty()) {
                    emptyView.setText("说说没读出来\n" + message + "\n\n点右上「刷新」重试");
                    emptyView.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void loadManual() {
        new Thread(() -> {
            final List<Recommend.Item> got = Recommend.manualItems(getApplicationContext());
            U.ui(() -> manual = got);
        }, "moment-manage-rec").start();
    }

    private void render() {
        String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<ManageRowAdapter.Row> rows = new ArrayList<>();
        for (Comments.Moment m : all) {
            if (!q.isEmpty()) {
                String hay = (m.text + " " + m.name).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            rows.add(row(m));
        }
        adapter.submit(rows);
        String tail = hasMore ? " · 往下滑继续" : "";
        count.setText((q.isEmpty() ? "共 " + Math.max(total, all.size()) + " 条" : "筛出 " + rows.size() + " 条")
                + " · 已加载 " + all.size() + tail);
        emptyView.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        if (rows.isEmpty()) {
            emptyView.setText(all.isEmpty() ? "后端里还没有说说" : "没有匹配的说说");
        }
    }

    private ManageRowAdapter.Row row(Comments.Moment m) {
        ManageRowAdapter.Row r = new ManageRowAdapter.Row();
        r.tag = m;
        r.showAvatar = true;
        r.avatar = m.avatar;
        r.avatarName = m.name;
        r.role = m.role;
        r.title = m.text == null || m.text.trim().isEmpty()
                ? (m.images.isEmpty() ? "（空说说）" : "（只有图片）")
                : m.text.replace('\n', ' ');
        StringBuilder meta = new StringBuilder();
        meta.append(m.name == null || m.name.isEmpty() ? "读者" : m.name);
        meta.append(" · ").append(when(m.createdAt));
        meta.append(" · ").append(visLabel(m.vis));
        if (!m.images.isEmpty()) meta.append(" · ").append(m.images.size()).append(" 张图");
        meta.append(" · 赞 ").append(m.likeCount)
                .append(" 评 ").append(m.commentCount)
                .append(" 转 ").append(m.forwardCount);
        if (manual != null && Recommend.has(manual, m.id)) meta.append(" · 已精选");
        r.meta = meta.toString();
        r.sub = "";
        return r;
    }

    private static String visLabel(String vis) {
        if ("private".equals(vis)) return "仅自己";
        if ("followers".equals(vis)) return "仅好友";
        return "公开";
    }

    private static String when(long ts) {
        if (ts <= 0) return "时间不明";
        long d = (System.currentTimeMillis() - ts) / 1000;
        if (d < 60) return "刚刚";
        if (d < 3600) return (d / 60) + " 分钟前";
        if (d < 86400) return (d / 3600) + " 小时前";
        if (d < 2592000) return (d / 86400) + " 天前";
        return new SimpleDateFormat("yyyy.MM.dd", Locale.CHINA).format(new Date(ts));
    }

    private void menu(Comments.Moment m) {
        final boolean pinned = manual != null && Recommend.has(manual, m.id);
        String[] labels = pinned
                ? new String[]{"看这张卡片", "撤下精选", "看作者主页", "删除说说"}
                : new String[]{"看这张卡片", "推上精选", "看作者主页", "删除说说"};
        AppDialog.sheet(this, "这条说说", m.name + " · " + when(m.createdAt), labels,
                labels.length - 1, index -> {
                    switch (labels[index]) {
                        case "看这张卡片":
                            MomentDetailActivity.open(this, m);
                            break;
                        case "推上精选":
                        case "撤下精选":
                            pin(m, "推上精选".equals(labels[index]));
                            break;
                        case "看作者主页":
                            if (m.uid == null || m.uid.isEmpty()) {
                                Toast.makeText(this, "这条说说没有作者信息", Toast.LENGTH_SHORT).show();
                            } else {
                                UserPageActivity.open(this, m.uid, m.name);
                            }
                            break;
                        case "删除说说":
                            confirmDelete(m);
                            break;
                        default:
                            break;
                    }
                });
    }

    private void pin(Comments.Moment m, boolean on) {
        final String by = Account.name() == null || Account.name().isEmpty() ? "博主" : Account.name();
        Toast.makeText(this, on ? "正在推上精选…" : "正在撤下…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Recommend.Done done = new Recommend.Done() {
                @Override public void ok(List<Recommend.Item> items) {
                    U.ui(() -> {
                        if (isFinishing()) return;
                        manual = items;
                        render();
                        Toast.makeText(MomentManageActivity.this,
                                on ? "已上精选，首页「精选」里能看到" : "已撤下精选", Toast.LENGTH_SHORT).show();
                    });
                }

                @Override public void fail(String message) {
                    U.ui(() -> Toast.makeText(MomentManageActivity.this,
                            (on ? "上精选失败：" : "撤下失败：") + message, Toast.LENGTH_LONG).show());
                }
            };
            if (on) Recommend.pinMoment(getApplicationContext(), m, by, done);
            else Recommend.unpin(getApplicationContext(), m.id, done);
        }, "moment-manage-pin").start();
    }

    private void confirmDelete(Comments.Moment m) {
        AppDialog.sheet(this, "删掉这条说说？", "删除后官网、App 和个人主页都会消失，评论也一起没。",
                new String[]{"删除"}, 0, index -> {
                    Toast.makeText(this, "正在删除…", Toast.LENGTH_SHORT).show();
                    Comments.momentDelete(m.id, new Comments.DoneCb() {
                        @Override public void ok() {
                            U.ui(() -> {
                                all.remove(m);
                                render();
                                Toast.makeText(MomentManageActivity.this, "已删除", Toast.LENGTH_SHORT).show();
                            });
                        }

                        @Override public void fail(String message) {
                            U.ui(() -> Toast.makeText(MomentManageActivity.this,
                                    "删除失败：" + message, Toast.LENGTH_LONG).show());
                        }
                    });
                });
    }
}
