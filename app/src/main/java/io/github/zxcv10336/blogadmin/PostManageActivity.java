package io.github.zxcv10336.blogadmin;

import android.content.Intent;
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.ManageRowAdapter;

/**
 * 文章管理：把仓库里已经发布的文章全列出来，能读、能改、能上推荐、能删。
 * 和管理说说的区别只在数据源——一个来自 GitHub 仓库，一个来自评论后端。
 */
public class PostManageActivity extends BaseActivity {

    private RecyclerView list;
    private TextView count;
    private TextView emptyView;
    private EditText search;
    private ManageRowAdapter adapter;

    private final List<Post> all = new ArrayList<>();
    /** 推荐清单，用来决定菜单里是「上推荐」还是「撤推荐」。 */
    private List<Recommend.Item> manual;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manage);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.mg_list));
        toolbar.setTitle("文章管理");
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.mg_list);
        count = findViewById(R.id.mg_count);
        emptyView = findViewById(R.id.mg_empty);
        search = findViewById(R.id.mg_search);
        search.setHint("搜标题、摘要、标签");

        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new ManageRowAdapter(new ManageRowAdapter.Listener() {
            @Override public void onOpen(ManageRowAdapter.Row row) {
                if (row.tag instanceof Post) openRead((Post) row.tag);
            }

            @Override public void onMore(ManageRowAdapter.Row row, View anchor) {
                if (row.tag instanceof Post) menu((Post) row.tag);
            }
        });
        list.setAdapter(adapter);

        findViewById(R.id.mg_refresh).setOnClickListener(v -> load());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { render(); }

            @Override public void afterTextChanged(Editable s) { }
        });

        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 从编辑页回来，正文可能已经改过，静默重拉一次
        if (!all.isEmpty()) load();
    }

    private void load() {
        count.setText("正在读仓库里的文章…");
        if (all.isEmpty()) emptyView.setVisibility(View.GONE);
        RepoLoader.load(this, new RepoLoader.Cb() {
            @Override public void ok(List<Post> posts, java.util.LinkedHashMap<String, String> books) {
                if (isFinishing()) return;
                all.clear();
                all.addAll(posts);
                // 新的在前，管理页先看到刚发的
                all.sort((a, b) -> (b.date == null ? "" : b.date).compareTo(a.date == null ? "" : a.date));
                render();
                loadManual();
            }

            @Override public void fail(String msg) {
                if (isFinishing()) return;
                count.setText("读不出来：" + msg);
                if (all.isEmpty()) {
                    emptyView.setText("仓库读不到文章\n" + msg + "\n\n点右上「刷新」重试，或到「站点与仓库」检查 Token");
                    emptyView.setVisibility(View.VISIBLE);
                }
            }
        });
    }

    private void loadManual() {
        new Thread(() -> {
            final List<Recommend.Item> got = Recommend.manualItems(getApplicationContext());
            U.ui(() -> manual = got);
        }, "post-manage-rec").start();
    }

    private void render() {
        String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<ManageRowAdapter.Row> rows = new ArrayList<>();
        for (Post p : all) {
            if (!q.isEmpty()) {
                String hay = (p.title + " " + p.desc + " " + p.tags).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) continue;
            }
            rows.add(row(p));
        }
        adapter.submit(rows);
        count.setText(q.isEmpty()
                ? "共 " + all.size() + " 篇 · 点开阅读，长按或「⋯」管理"
                : "筛出 " + rows.size() + " 篇 · 共 " + all.size() + " 篇");
        emptyView.setVisibility(rows.isEmpty() ? View.VISIBLE : View.GONE);
        if (rows.isEmpty()) {
            emptyView.setText(all.isEmpty() ? "仓库里还没有文章" : "没有匹配的文章");
        }
    }

    private ManageRowAdapter.Row row(Post p) {
        ManageRowAdapter.Row r = new ManageRowAdapter.Row();
        r.tag = p;
        r.title = p.title == null || p.title.isEmpty() ? p.slug() : p.title;
        String body = p.doc == null || p.doc.body == null ? "" : p.doc.body;
        String plain = body.replaceAll("[#>*`\\-\\[\\]()!]", " ").replaceAll("\\s+", " ").trim();
        r.sub = plain.isEmpty() ? "（没有正文）" : plain;
        StringBuilder meta = new StringBuilder();
        if (p.date != null && p.date.length() >= 10) meta.append(p.date.substring(0, 10).replace('-', '.'));
        if (p.bookTitle != null && !p.bookTitle.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(p.bookTitle);
        }
        for (int i = 0; i < Math.min(2, p.tags.size()); i++) {
            meta.append(" · #").append(p.tags.get(i));
        }
        boolean pinned = manual != null && Recommend.has(manual, p.path);
        if (pinned) meta.append(" · 已推荐");
        r.meta = meta.toString();
        return r;
    }

    private void openRead(Post p) {
        Intent i = new Intent(this, ReadActivity.class);
        i.putExtra("path", p.path);
        i.putExtra("title", p.title);
        i.putExtra("date", p.date);
        startActivity(i);
    }

    private void openEdit(Post p) {
        Intent i = new Intent(this, EditActivity.class);
        i.putExtra("path", p.path);
        startActivity(i);
    }

    private void menu(Post p) {
        final boolean pinned = manual != null && Recommend.has(manual, p.path);
        String[] labels = pinned
                ? new String[]{"阅读", "编辑", "撤下推荐", "复制链接", "删除文章"}
                : new String[]{"阅读", "编辑", "上推荐", "复制链接", "删除文章"};
        final int danger = labels.length - 1;
        AppDialog.sheet(this, p.title, p.path, labels, danger, index -> {
            switch (labels[index]) {
                case "阅读": openRead(p); break;
                case "编辑": openEdit(p); break;
                case "上推荐": pin(p, true); break;
                case "撤下推荐": pin(p, false); break;
                case "复制链接":
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("url", p.webUrl()));
                    Toast.makeText(this, "链接已复制", Toast.LENGTH_SHORT).show();
                    break;
                case "删除文章": confirmDelete(p); break;
                default: break;
            }
        });
    }

    private void pin(Post p, boolean on) {
        final String by = Account.name() == null || Account.name().isEmpty() ? "博主" : Account.name();
        Toast.makeText(this, on ? "正在上推荐…" : "正在撤下推荐…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            Recommend.Done done = new Recommend.Done() {
                @Override public void ok(List<Recommend.Item> items) {
                    U.ui(() -> {
                        if (isFinishing()) return;
                        manual = items;
                        render();
                        Toast.makeText(PostManageActivity.this,
                                on ? "已上推荐，首页精选里能看到" : "已撤下推荐", Toast.LENGTH_SHORT).show();
                    });
                }

                @Override public void fail(String message) {
                    U.ui(() -> Toast.makeText(PostManageActivity.this,
                            (on ? "上推荐失败：" : "撤下失败：") + message, Toast.LENGTH_SHORT).show());
                }
            };
            if (on) Recommend.pin(getApplicationContext(), p, by, done);
            else Recommend.unpin(getApplicationContext(), p.path, done);
        }, "post-manage-pin").start();
    }

    private void confirmDelete(Post p) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("删除这篇？")
                .setMessage(p.title + "\n\n会从仓库里删掉 " + p.path + "，提交后自动重新构建。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    Toast.makeText(this, "正在删除…", Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        try {
                            new Api(Prefs.get(this)).delete(p.path, p.sha, "删除文章：" + p.title);
                            U.ui(() -> {
                                Toast.makeText(this, "已删除，正在重新部署", Toast.LENGTH_SHORT).show();
                                load();
                            });
                        } catch (Exception e) {
                            U.ui(() -> Toast.makeText(this, "删除失败：" + e.getMessage(), Toast.LENGTH_LONG).show());
                        }
                    }, "post-manage-del").start();
                })
                .show();
    }
}
