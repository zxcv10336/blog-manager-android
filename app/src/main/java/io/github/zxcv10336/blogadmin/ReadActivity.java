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
        if (title.trim().isEmpty()) {
            commentsStatus.setText("这篇文章没有标题，无法关联评论");
            commentInput.setEnabled(false);
            commentSend.setEnabled(false);
            return;
        }
        if (!Prefs.get(this).configured()) {
            commentsStatus.setText("登录 GitHub 后可查看和发表评论");
            commentInput.setEnabled(false);
            commentSend.setEnabled(false);
            return;
        }
        commentsStatus.setText("正在读取评论…");
        commentsStatus.setOnClickListener(null);
        Comments.load(this, title, new Comments.Cb() {
            @Override public void ok(Comments.Discussion thread) {
                renderComments(thread);
            }

            @Override public void fail(String message) {
                String hint = "";
                if (message != null && (message.contains("Resource not accessible")
                        || message.contains("FORBIDDEN")
                        || message.toLowerCase().contains("discussion"))) {
                    hint = "\n当前登录缺少讨论读写权限，请到「部署」页重新登录 GitHub 后再试。";
                }
                commentsStatus.setText("评论读取失败：" + message + hint + "\n点这里重试");
                commentsStatus.setOnClickListener(v -> loadComments());
            }
        });
    }

    private void renderComments(Comments.Discussion thread) {
        commentsList.removeAllViews();
        int count = thread.items.size();
        commentsTitle.setText(count > 0 ? "评论 · " + count : "评论");
        if (count == 0) {
            commentsStatus.setText("还没有评论，来写第一条。");
        } else {
            commentsStatus.setText("");
        }
        for (Comments.Item item : thread.items) {
            commentsList.addView(commentView(item));
        }
    }

    private View commentView(Comments.Item item) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(2);
        box.setPadding(0, dp(10), 0, dp(10));

        TextView head = new TextView(this);
        head.setText(item.author + " · " + prettyTime(item.createdAt));
        head.setTextSize(12f);
        head.setTextColor(0xFF8A8279);
        box.addView(head);

        TextView text = new TextView(this);
        text.setText(item.body);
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
        return box;
    }

    private void sendComment() {
        final String text = commentInput.getText().toString().trim();
        if (text.isEmpty()) {
            Toast.makeText(this, "先写点内容", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!Prefs.get(this).configured()) {
            Toast.makeText(this, "请先在「部署」页登录 GitHub", Toast.LENGTH_SHORT).show();
            return;
        }
        commentSend.setEnabled(false);
        commentsStatus.setText("正在发送…");
        Comments.post(this, title, text, new Comments.Cb() {
            @Override public void ok(Comments.Discussion thread) {
                commentSend.setEnabled(true);
                commentInput.setText("");
                commentsStatus.setText("");
                renderComments(thread);
                Toast.makeText(ReadActivity.this, "评论已发布", Toast.LENGTH_SHORT).show();
            }

            @Override public void fail(String message) {
                commentSend.setEnabled(true);
                commentsStatus.setText("发送失败：" + message);
            }
        });
    }

    private String prettyTime(String iso) {
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            in.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = in.parse(iso);
            SimpleDateFormat out = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA);
            return d == null ? iso : out.format(d);
        } catch (Exception e) {
            return iso.length() > 16 ? iso.substring(0, 16).replace('T', ' ') : iso;
        }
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
