package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/** 友链管理：贴一个网址就能加，标题、简介、图标由服务端抓回来。 */
public class FriendsActivity extends BaseActivity {

    private LinearLayout list;
    private TextView state;
    private TextView msg;
    private EditText url;
    private MaterialButton add;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_friends);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        Account.init(this);
        if (!Account.isAdmin()) {
            Toast.makeText(this, "只有博主能改友链", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        list = findViewById(R.id.friends_list);
        state = findViewById(R.id.friends_state);
        msg = findViewById(R.id.friend_msg);
        url = findViewById(R.id.friend_url);
        add = findViewById(R.id.friend_add);

        add.setOnClickListener(v -> submit());
        url.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_SEND) {
                submit();
                return true;
            }
            return false;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null) load();
    }

    private void load() {
        state.setText("读取中…");
        Comments.friends(new Comments.FriendsCb() {
            @Override public void ok(List<Comments.Friend> items) {
                state.setText(items.isEmpty() ? "还没有友链" : "共 " + items.size() + " 个");
                render(items);
            }

            @Override public void fail(String message) {
                state.setText("读取失败：" + message);
            }
        });
    }

    private void render(List<Comments.Friend> items) {
        list.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有友链。在上面贴一个对方站点的网址，标题、简介和图标会自动补全，站点的友链页会立刻出现这张卡片。");
            empty.setTextSize(11.5f);
            empty.setTextColor(Skin.inkSoft(this));
            empty.setLineSpacing(dp(4), 1f);
            int pad = dp(14);
            empty.setPadding(pad, pad, pad, pad);
            empty.setBackgroundResource(R.drawable.bg_glass_sheet);
            list.addView(empty);
            return;
        }
        for (Comments.Friend f : items) list.addView(row(f));
    }

    private View row(final Comments.Friend f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_sheet);
        int pad = dp(14);
        box.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView av = new TextView(this);
        av.setGravity(Gravity.CENTER);
        av.setIncludeFontPadding(false);
        Av.bind(av, f.name, f.avatar, 13f);
        head.addView(av, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        clp.leftMargin = dp(10);
        head.addView(col, clp);

        TextView name = new TextView(this);
        name.setText(f.name == null || f.name.isEmpty() ? "（未命名站点）" : f.name);
        name.setTextSize(13.5f);
        name.setTextColor(Skin.ink(this));
        name.setTypeface(name.getTypeface(), Typeface.BOLD);
        col.addView(name);

        TextView host = new TextView(this);
        host.setText(f.url);
        host.setTextSize(10f);
        host.setTextColor(Skin.inkSoft(this));
        host.setPadding(0, dp(3), 0, 0);
        col.addView(host);

        if (f.desc != null && !f.desc.isEmpty()) {
            TextView desc = new TextView(this);
            desc.setText(f.desc);
            desc.setTextSize(11f);
            desc.setTextColor(Skin.inkSoft(this));
            desc.setLineSpacing(dp(3), 1f);
            desc.setPadding(0, dp(8), 0, 0);
            box.addView(desc);
        }
        box.addView(head);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(10), 0, 0);
        actions.addView(chip("访问", Skin.warn(this), v -> open(f.url)));
        actions.addView(chip("删除", Skin.brand(this), v -> askDelete(f)));
        box.addView(actions);
        return box;
    }

    private TextView chip(String text, int color, View.OnClickListener click) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11f);
        t.setTextColor(color);
        t.setBackgroundResource(R.drawable.bg_chip_line);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        t.setOnClickListener(click);
        return t;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private void open(String link) {
        if (link == null || link.isEmpty()) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link)));
        } catch (Exception e) {
            Toast.makeText(this, "打不开这个链接", Toast.LENGTH_SHORT).show();
        }
    }

    private void submit() {
        String text = url.getText() == null ? "" : url.getText().toString().trim();
        if (text.isEmpty()) {
            msg.setText("先粘一个网址。");
            url.requestFocus();
            return;
        }
        add.setEnabled(false);
        msg.setText("正在抓取站点信息…");
        Comments.friendAdd(text, new Comments.FriendCb() {
            @Override public void ok(Comments.Friend friend) {
                add.setEnabled(true);
                url.setText("");
                msg.setText("已添加：" + friend.name + "（" + friend.url + "）");
                load();
            }

            @Override public void fail(String message) {
                add.setEnabled(true);
                msg.setText(message);
            }
        });
    }

    private void askDelete(final Comments.Friend f) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("删除友链")
                .setMessage("把「" + f.name + "」从友链里删掉？站点友链页会立刻消失。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> Comments.friendDelete(f.id, new Comments.DoneCb() {
                    @Override public void ok() {
                        msg.setText("已删除：" + f.name);
                        load();
                    }

                    @Override public void fail(String message) {
                        Toast.makeText(FriendsActivity.this, "删除失败：" + message, Toast.LENGTH_SHORT).show();
                    }
                }))
                .show();
    }
}
