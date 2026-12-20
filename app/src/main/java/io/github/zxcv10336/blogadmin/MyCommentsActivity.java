package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 我的 · 评论：收到的（含历史，读完也不会消失）和发出去的。
 * 底栏「消息」里的评论回复仍旧阅后即消失，这里是留档的地方。
 */
public class MyCommentsActivity extends BaseActivity {

    private static final int TAB_IN = 0;
    private static final int TAB_MINE = 1;

    private MaterialToolbar toolbar;
    private TextView tabIn;
    private TextView tabMine;
    private TextView status;
    private LinearLayout list;

    private int tab = TAB_IN;
    private int seq = 0;
    private boolean loadedIn = false;

    private List<Comments.Notice> notices = new ArrayList<>();
    private List<Comments.Item> mine = new ArrayList<>();
    private int unread = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_my_comments);

        toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.mc_scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        tabIn = findViewById(R.id.mc_tab_in);
        tabMine = findViewById(R.id.mc_tab_mine);
        status = findViewById(R.id.mc_status);
        list = findViewById(R.id.mc_list);

        tabIn.setOnClickListener(v -> switchTab(TAB_IN));
        tabMine.setOnClickListener(v -> switchTab(TAB_MINE));

        Account.init(this);
        paintTabs();
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Account.init(this);
        paintTabs();
        load();
    }

    private void switchTab(int next) {
        if (tab == next) return;
        tab = next;
        paintTabs();
        load();
    }

    private void paintTabs() {
        boolean in = tab == TAB_IN;
        tabIn.setBackgroundResource(in ? R.drawable.bg_pill_brand : R.drawable.bg_dialog_btn_outline);
        tabIn.setTextColor(in ? Skin.onBrand(this) : Skin.ink(this));
        tabMine.setBackgroundResource(in ? R.drawable.bg_dialog_btn_outline : R.drawable.bg_pill_brand);
        tabMine.setTextColor(in ? Skin.ink(this) : Skin.onBrand(this));
        String inLabel = "收到的" + (unread > 0 ? " · " + unread : "");
        tabIn.setText(inLabel);
        tabMine.setText("我发出的");
    }

    private void load() {
        if (!Account.loggedIn()) {
            list.removeAllViews();
            status.setText("还没登录。到「我的」用博客账号登录后，这里能看到收到的回复。");
            return;
        }
        final int mine_ = ++seq;
        status.setText("正在读取…");
        list.removeAllViews();
        if (tab == TAB_IN) {
            Comments.notices(true, new Comments.NoticesCb() {
                @Override public void ok(List<Comments.Notice> items, int unreadN) {
                    if (mine_ != seq || isFinishing()) return;
                    notices = items;
                    unread = unreadN;
                    paintTabs();
                    renderNotices();
                }

                @Override public void fail(String message) {
                    if (mine_ != seq || isFinishing()) return;
                    status.setText("读取失败：" + message + "\n点这里重试");
                    status.setOnClickListener(v -> load());
                }
            });
        } else {
            Comments.myComments(new Comments.ListCb() {
                @Override public void ok(List<Comments.Item> items) {
                    if (mine_ != seq || isFinishing()) return;
                    mine = items;
                    renderMine();
                }

                @Override public void fail(String message) {
                    if (mine_ != seq || isFinishing()) return;
                    status.setText("读取失败：" + message + "\n点这里重试");
                    status.setOnClickListener(v -> load());
                }
            });
        }
    }

    // ---------------- 收到的 ----------------
    private void renderNotices() {
        list.removeAllViews();
        if (notices.isEmpty()) {
            status.setText("还没有收到过回复。\n有人在你的评论下回复，这里会留一条记录。");
            return;
        }
        status.setText("共 " + notices.size() + " 条" + (unread > 0 ? " · 未读 " + unread : ""));
        for (Comments.Notice n : notices) {
            list.addView(noticeRow(n));
        }
    }

    private View noticeRow(Comments.Notice n) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_sheet);
        box.setPadding(dp(14), dp(12), dp(14), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        box.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView av = new TextView(this);
        av.setGravity(Gravity.CENTER);
        av.setIncludeFontPadding(false);
        Av.bind(av, n.fromName, "", 11f);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(28), dp(28));
        avLp.rightMargin = dp(9);
        head.addView(av, avLp);

        TextView title = new TextView(this);
        title.setText(n.label());
        title.setTextSize(12.5f);
        title.setTextColor(Skin.ink(this));
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (!n.read) {
            View dot = new View(this);
            dot.setBackgroundResource(R.drawable.bg_dot);
            head.addView(dot, new LinearLayout.LayoutParams(dp(6), dp(6)));
        }
        box.addView(head);

        TextView body = new TextView(this);
        body.setText(n.excerpt == null || n.excerpt.isEmpty() ? "（没有文字内容）" : n.excerpt);
        body.setTextSize(13.5f);
        body.setTextColor(Skin.ink(this));
        body.setLineSpacing(dp(3), 1f);
        body.setPadding(0, dp(8), 0, 0);
        body.setTextIsSelectable(true);
        box.addView(body);

        TextView meta = new TextView(this);
        meta.setText(shortPage(n.page) + " · " + fmt(n.createdAt)
                + (n.read ? "" : " · 未读"));
        meta.setTextSize(10.5f);
        meta.setTextColor(Skin.inkFaint(this));
        meta.setPadding(0, dp(6), 0, 0);
        box.addView(meta);

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setPadding(0, dp(8), 0, 0);
        acts.addView(chip("回复", Skin.brand(this), v -> replyTo(n)));
        if (!n.page.isEmpty()) {
            acts.addView(chip("查看全部", Skin.brandDeep(this),
                    v -> openAll(n.page, n.commentId)));
        }
        box.addView(acts);
        return box;
    }

    private void replyTo(final Comments.Notice n) {
        if (n.page.isEmpty() || n.commentId.isEmpty()) {
            toast("这条提醒没有关联的评论");
            return;
        }
        AppDialog.prompt(this, "回复 " + n.fromName,
                n.excerpt.length() > 40 ? n.excerpt.substring(0, 40) + "…" : n.excerpt,
                "写回复…", "", (dlg, text) -> {
                    dlg.dismiss();
                    status.setText("正在发送回复…");
                    Comments.post(this, n.page, Account.name(), Account.email(), text, n.commentId,
                            new Comments.OneCb() {
                                @Override public void ok(Comments.Item posted) {
                                    status.setText("回复已发出");
                                    toast("回复已发出");
                                }

                                @Override public void fail(String message) {
                                    status.setText("回复失败：" + message);
                                }
                            });
                });
    }

    // ---------------- 我发出的 ----------------
    private void renderMine() {
        list.removeAllViews();
        if (mine.isEmpty()) {
            status.setText("还没发过评论。\n在文章底下留一句，这里会列出你发过的每一条。");
            return;
        }
        status.setText("共 " + mine.size() + " 条，长按可复制");
        for (Comments.Item it : mine) {
            list.addView(mineRow(it));
        }
    }

    private View mineRow(Comments.Item it) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_sheet);
        box.setPadding(dp(14), dp(12), dp(14), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        box.setLayoutParams(lp);

        TextView body = new TextView(this);
        body.setText(it.content);
        body.setTextSize(13.5f);
        body.setTextColor(Skin.ink(this));
        body.setLineSpacing(dp(3), 1f);
        body.setTextIsSelectable(true);
        box.addView(body);

        TextView meta = new TextView(this);
        meta.setText(shortPage(it.page) + " · " + fmt(it.createdAt)
                + (it.isReply() ? " · 回 @" + it.replyToName : "")
                + (it.anon ? " · 匿名" : ""));
        meta.setTextSize(10.5f);
        meta.setTextColor(Skin.inkFaint(this));
        meta.setPadding(0, dp(6), 0, 0);
        box.addView(meta);

        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setPadding(0, dp(8), 0, 0);
        if (!it.page.isEmpty()) {
            acts.addView(chip("查看全部", Skin.brandDeep(this),
                    v -> openAll(it.page, it.id)));
        }
        acts.addView(chip("删除", Skin.brand(this), v -> confirmDelete(it)));
        box.addView(acts);
        return box;
    }

    private void confirmDelete(final Comments.Item it) {
        AppDialog.confirm(this, "删除这条评论？",
                it.content.length() > 40 ? it.content.substring(0, 40) + "…" : it.content,
                "删除", true, () -> {
                    status.setText("正在删除…");
                    Comments.delete(it.id, new Comments.DoneCb() {
                        @Override public void ok() {
                            toast("已删除");
                            load();
                        }

                        @Override public void fail(String message) {
                            status.setText("删除失败：" + message);
                        }
                    });
                });
    }

    // ---------------- 小工具 ----------------
    private TextView chip(String label, int color, View.OnClickListener onClick) {
        MaterialButton b = new MaterialButton(this);
        b.setText(label);
        b.setTextSize(12f);
        b.setAllCaps(false);
        b.setTextColor(color);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
        b.setStrokeColor(android.content.res.ColorStateList.valueOf(Skin.alpha(color, 0.2f)));
        b.setStrokeWidth(dp(1));
        b.setCornerRadius(dp(10));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.rightMargin = dp(8);
        b.setLayoutParams(lp);
        b.setOnClickListener(onClick);
        return b;
    }

    /** 打开网页原文并滚到这条评论：站点给每条评论都打了 #c-<id> 锚点。 */
    private void openAll(String page, String commentId) {
        String base = Prefs.get(this).site();
        if (base == null || base.isEmpty()) {
            openPost(page);
            return;
        }
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        String p = page == null ? "" : page.trim();
        if (!p.startsWith("/")) p = "/" + p;
        StringBuilder url = new StringBuilder(base).append(p);
        if (commentId != null && !commentId.isEmpty()) {
            if (!p.endsWith("/")) url.append("/");
            url.append("#c-").append(commentId);
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url.toString())));
        } catch (Exception e) {
            openPost(page);
        }
    }

    private void openPost(String page) {
        Intent i = new Intent(this, ReadActivity.class);
        i.putExtra("path", page);
        i.putExtra("title", "");
        i.putExtra("date", "");
        startActivity(i);
    }

    private String shortPage(String page) {
        if (page == null) return "";
        String p = page.trim();
        if (p.isEmpty()) return "站点";
        if (p.length() > 34) p = p.substring(0, 34) + "…";
        return p;
    }

    private String fmt(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(new Date(ms));
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
