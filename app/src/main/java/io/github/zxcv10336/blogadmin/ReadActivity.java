package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 已发布文章的阅读页：原生渲染正文，顶部和底部都能进「修改文章」。 */
public class ReadActivity extends BaseActivity {

    private MaterialToolbar toolbar;
    private TextView meta, titleView, tagsView;
    private LinearLayout body;

    private LinearLayout commentsList;
    private TextView commentsTitle, commentsStatus;
    private EditText commentInput;
    private MaterialButton commentSend;

    private String path = "";
    private String page = "";
    private String title = "";
    private String date = "";
    private boolean edited;
    private boolean loadedOnce;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_read);

        toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.inflateMenu(R.menu.menu_read);
        toolbar.setOnMenuItemClickListener(this::onMenu);

        meta = findViewById(R.id.read_meta);
        titleView = findViewById(R.id.read_title);
        tagsView = findViewById(R.id.read_tags);
        body = findViewById(R.id.read_body);

        path = getIntent().getStringExtra("path");
        title = getIntent().getStringExtra("title");
        date = getIntent().getStringExtra("date");
        if (path == null) path = "";
        if (title == null) title = "";
        if (date == null) date = "";
        page = Comments.pageOf(path, null);

        titleView.setText(title);
        meta.setText(date);

        commentsTitle = findViewById(R.id.comments_title);
        commentsStatus = findViewById(R.id.comments_status);
        commentsList = findViewById(R.id.comments_list);
        commentInput = findViewById(R.id.comment_input);
        commentSend = findViewById(R.id.comment_send);
        commentSend.setOnClickListener(v -> sendComment());

        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (edited) {
            edited = false;
            load();
            loadComments();
            return;
        }
        if (!loadedOnce) {
            loadedOnce = true;
            loadComments();
        }
    }

    private void loadComments() {
        if (page.isEmpty()) {
            commentsStatus.setText("这篇文章没有可用的页面路径，无法关联评论");
            commentInput.setEnabled(false);
            commentSend.setEnabled(false);
            return;
        }
        commentsStatus.setText("正在读取评论…");
        commentsStatus.setOnClickListener(null);
        Comments.load(this, page, new Comments.ListCb() {
            @Override public void ok(List<Comments.Item> items) {
                renderComments(items);
            }

            @Override public void fail(String message) {
                commentsStatus.setText("评论读取失败：" + message + "\n点这里重试");
                commentsStatus.setOnClickListener(v -> loadComments());
            }
        });
    }

    private void renderComments(List<Comments.Item> items) {
        commentsList.removeAllViews();
        int count = items.size();
        commentsTitle.setText(count > 0 ? "评论 · " + count : "评论");
        String who = Account.loggedIn()
                ? "已登录 · " + Account.displayName() + "，评论会带上这个名字。"
                : "还没有评论，来写第一条。昵称和邮箱填一次就会记住。";
        commentsStatus.setText(count == 0 ? who : (Account.loggedIn() ? "以 " + Account.displayName() + " 身份评论" : ""));
        List<Comments.Item> sorted = new java.util.ArrayList<>(items);
        sorted.sort((a, b) -> {
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            return Long.compare(a.createdAt, b.createdAt);
        });
        for (Comments.Item item : sorted) {
            commentsList.addView(commentView(item));
        }
    }

    private View commentView(Comments.Item item) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(10), 0, dp(10));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView head = new TextView(this);
        head.setText(item.name + " · " + prettyTime(item.createdAt));
        head.setTextSize(12f);
        head.setTextColor(0xFF8A8279);
        headRow.addView(head);

        if (item.pinned) {
            TextView badge = new TextView(this);
            badge.setText("置顶");
            badge.setTextSize(9.5f);
            badge.setTextColor(0xFFFFFFFF);
            badge.setBackgroundColor(0xFF9E3B2E);
            badge.setPadding(dp(4), dp(1), dp(4), dp(1));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = dp(6);
            headRow.addView(badge, blp);
        }
        box.addView(headRow);

        TextView text = new TextView(this);
        text.setText(item.content);
        text.setTextSize(14f);
        text.setTextColor(0xFF2B2B2E);
        text.setLineSpacing(dp(3), 1f);
        text.setTextIsSelectable(true);
        text.setPadding(0, dp(4), 0, 0);
        box.addView(text);

        View line = new View(this);
        line.setBackgroundColor(0xFFEDEAE3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        lp.topMargin = dp(10);
        box.addView(line, lp);

        if (Comments.hasAdmin()) {
            box.setOnLongClickListener(v -> {
                showCommentActions(item);
                return true;
            });
        }
        return box;
    }

    private void showCommentActions(Comments.Item item) {
        boolean pinned = item.pinned;
        String[] labels = pinned
                ? new String[]{"取消置顶", "删除评论"}
                : new String[]{"置顶评论", "删除评论"};
        String sub = item.name + " · " + prettyTime(item.createdAt)
                + (pinned ? " · 已置顶" : "");
        AppDialog.sheet(this, "评论操作", sub, labels, 1, index -> {
            if (index == 0) {
                Comments.setPinned(item.id, !pinned, new Comments.DoneCb() {
                    @Override public void ok() { loadComments(); }
                    @Override public void fail(String message) {
                        Toast.makeText(ReadActivity.this, message, Toast.LENGTH_SHORT).show();
                    }
                });
            } else {
                String preview = item.content.length() > 40
                        ? item.content.substring(0, 40) + "…" : item.content;
                AppDialog.confirm(this, "删除这条评论？", preview, "删除", true, () ->
                        Comments.delete(item.id, new Comments.DoneCb() {
                            @Override public void ok() { loadComments(); }
                            @Override public void fail(String message) {
                                Toast.makeText(ReadActivity.this, message, Toast.LENGTH_SHORT).show();
                            }
                        }));
            }
        });
    }

    private void sendComment() {
        final String text = commentInput.getText().toString().trim();
        if (text.isEmpty()) {
            Toast.makeText(this, "先写点内容", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Account.loggedIn() && !Prefs.get(this).hasCommentIdentity()) {
            askIdentity(() -> doSend(text));
            return;
        }
        doSend(text);
    }

    private void doSend(String text) {
        commentSend.setEnabled(false);
        commentsStatus.setText("正在发送…");
        Prefs p = Prefs.get(this);
        String name = Account.loggedIn() ? Account.name() : p.commentName();
        String mail = Account.loggedIn() ? Account.email() : p.commentEmail();
        Comments.post(this, page, name, mail, text, new Comments.OneCb() {
            @Override public void ok(Comments.Item item) {
                commentSend.setEnabled(true);
                commentInput.setText("");
                commentsStatus.setText("");
                Toast.makeText(ReadActivity.this, "评论已发布", Toast.LENGTH_SHORT).show();
                loadComments();
            }

            @Override public void fail(String message) {
                commentSend.setEnabled(true);
                commentsStatus.setText("发送失败：" + message);
            }
        });
    }

    /** 第一次评论时问一次昵称和邮箱，之后自动带上。 */
    private void askIdentity(Runnable after) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        box.setPadding(pad, dp(8), pad, 0);

        EditText name = new EditText(this);
        name.setHint("昵称（会公开显示）");
        name.setSingleLine(true);
        name.setText(Prefs.get(this).commentName());
        box.addView(name);

        EditText email = new EditText(this);
        email.setHint("邮箱（不会公开，只用于识别）");
        email.setSingleLine(true);
        email.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(Prefs.get(this).commentEmail());
        box.addView(email);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("留个称呼")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存并发送", (d, w) -> {
                    String n = name.getText().toString().trim();
                    String e = email.getText().toString().trim();
                    if (n.isEmpty() || !e.contains("@")) {
                        Toast.makeText(this, "昵称和邮箱都要填", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Prefs.get(this).saveCommentIdentity(n, e);
                    after.run();
                })
                .show();
    }

    private String prettyTime(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(ms));
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private boolean onMenu(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_edit) {
            openEdit();
            return true;
        }
        return false;
    }

    private void openEdit() {
        if (path.isEmpty()) return;
        edited = true;
        Intent i = new Intent(this, EditActivity.class);
        i.putExtra("path", path);
        startActivity(i);
    }

    private void load() {
        if (path.isEmpty()) {
            meta.setText("没有文章路径");
            return;
        }
        if (!loadedOnce) {
            meta.setText(date.isEmpty() ? "读取中…" : date + " · 读取中…");
        }
        new Thread(() -> {
            try {
                Api.Content c = new Api(Prefs.get(this)).content(path);
                Doc d = Doc.parse(c.text);
                String bodyText = d.body == null ? "" : d.body;
                String t = d.str("title");
                String dt = d.str("date");
                List<String> tags = d.list("tags");
                final String finalTitle = t.isEmpty() ? title : t;
                final String finalDate = dt.isEmpty() ? date : dt;
                final String finalBody = bodyText;
                U.ui(() -> bind(finalTitle, finalDate, tags, finalBody));
            } catch (Exception e) {
                U.ui(() -> {
                    U.toast(this, "读取失败：" + e.getMessage());
                    if (!loadedOnce) finish();
                });
            }
        }, "read-load").start();
    }

    private void bind(String t, String dt, List<String> tags, String bodyText) {
        loadedOnce = true;
        title = t;
        date = dt;
        titleView.setText(t);

        int chars = bodyText.replaceAll("\\s", "").length();
        int minutes = Math.max(1, Math.round(chars / 350f));
        StringBuilder m = new StringBuilder();
        if (!dt.isEmpty()) m.append(dt.length() >= 10 ? dt.substring(0, 10) : dt).append("   ·   ");
        m.append(String.format(java.util.Locale.CHINA, "%,d", chars)).append(" 字   ·   ")
                .append(minutes).append(" 分钟");
        meta.setText(m.toString());

        if (tags == null || tags.isEmpty()) {
            tagsView.setVisibility(android.view.View.GONE);
        } else {
            tagsView.setVisibility(android.view.View.VISIBLE);
            StringBuilder sb = new StringBuilder();
            for (String tag : tags) {
                if (sb.length() > 0) sb.append("    ");
                sb.append("#").append(tag);
            }
            tagsView.setText(sb.toString());
        }

        Md.render(this, body, bodyText, App.siteBase());
    }
}
