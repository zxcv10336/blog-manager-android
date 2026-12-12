package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.util.List;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 已发布文章的阅读页：原生渲染正文，顶部和底部都能进「修改文章」。 */
public class ReadActivity extends BaseActivity {

    private MaterialToolbar toolbar;
    private TextView meta, titleView, tagsView;
    private LinearLayout body;
    private MaterialButton editBtn;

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
        editBtn = findViewById(R.id.btn_edit);

        path = getIntent().getStringExtra("path");
        title = getIntent().getStringExtra("title");
        date = getIntent().getStringExtra("date");
        if (path == null) path = "";
        if (title == null) title = "";
        if (date == null) date = "";

        titleView.setText(title);
        meta.setText(date);
        editBtn.setOnClickListener(v -> openEdit());
        editBtn.setVisibility(path.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);

        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (edited) {
            edited = false;
            load();
        }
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
