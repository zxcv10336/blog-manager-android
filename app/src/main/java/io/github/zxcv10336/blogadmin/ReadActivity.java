package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.Photos;
import io.github.zxcv10336.blogadmin.ui.ShareCard;
import io.github.zxcv10336.blogadmin.ui.SharePreview;

/** 已发布文章的阅读页：原生渲染正文，顶部和底部都能进「修改文章」。 */
public class ReadActivity extends BaseActivity {

    /** meta 行的原始文案，右下角接阅读数用 */
    private String metaBase = "";

    private MaterialToolbar toolbar;
    private TextView meta, titleView, tagsView;
    private LinearLayout body;

    private LinearLayout commentsList;
    private TextView commentsTitle, commentsStatus;
    private EditText commentInput;
    private CheckBox anonBox;
    private MaterialButton commentSend;

    private String path = "";
    private String page = "";
    private String title = "";
    private String date = "";
    /** 第一个标签，分享卡底部当话题用。 */
    private String firstTag = "";
    private boolean edited;
    private boolean loadedOnce;
    private int loadSeq;

    // 朗读：正文转成段落交给系统语音，底部挂一条控制栏
    private TtsPlayer voice;
    private LinearLayout voiceBar;
    private TextView voiceTip;
    private String voiceBody = "";
    private final float[] rates = {1f, 1.25f, 0.85f};

    // 续读：按文章记住滚到哪儿了，下次进来接着看，不用重新翻
    private androidx.core.widget.NestedScrollView scroller;
    private float posSaved = -1f;
    private long readStart = 0L;       // 本次停留起点，用来记阅读时长
    private boolean sessionCounted = false;
    /** 跳转动画期间不记位置，否则会把中途那一下当成「读到这儿」。 */
    private boolean posQuiet = false;
    /** 缓存先画一遍、网络再刷一遍，别把提示条插两次。 */
    private boolean posTipShown = false;

    // 离线：自己存的正文，没网也能读
    private List<String> curTags = new java.util.ArrayList<>();
    private boolean offlineOnly = false;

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
        // 记一笔阅读足迹：下次从「我的 → 阅读足迹」直接接着看
        if (!path.isEmpty()) Prefs.get(this).pushRead(path, title, date);

        // 站点只读模式读的是静态页面，没有仓库里的 Markdown，改稿入口收起来
        if (path.startsWith("/")) {
            MenuItem editItem = toolbar.getMenu().findItem(R.id.action_edit);
            if (editItem != null) editItem.setVisible(false);
        }

        titleView.setText(title);
        meta.setText(date);

        bindScrollMemory();

        commentsTitle = findViewById(R.id.comments_title);
        commentsStatus = findViewById(R.id.comments_status);
        commentsList = findViewById(R.id.comments_list);
        commentInput = findViewById(R.id.comment_input);
        commentSend = findViewById(R.id.comment_send);
        anonBox = findViewById(R.id.comment_anon);
        anonBox.setChecked(Prefs.get(this).commentAnon());
        anonBox.setOnCheckedChangeListener((CompoundButton b, boolean on) ->
                Prefs.get(this).setCommentAnon(on));
        commentSend.setOnClickListener(v -> sendComment());

        offlineOnly = getIntent().getBooleanExtra("offline", false);
        if (offlineOnly) {
            Offline.Item off = Offline.load(this, path);
            if (off != null && !off.body.isEmpty()) {
                meta.setText("离线 · " + (off.date == null ? "" : off.date));
                bind(off.title, off.date, off.tags, off.body);
                U.toast(this, "读的是离线保存的那份");
            } else {
                offlineOnly = false;
                load();
            }
        } else {
            load();
        }
    }

    /** 菜单里「离线保存」的标题跟着状态走：存过就写「已离线」。 */
    @Override
    public boolean onPrepareOptionsMenu(android.view.Menu menu) {
        MenuItem it = menu.findItem(R.id.action_offline);
        if (it != null) {
            boolean site = path.startsWith("/");
            it.setVisible(!site);
            it.setTitle(Offline.has(this, path) ? "已离线（点此移除）" : "离线保存");
        }
        return super.onPrepareOptionsMenu(menu);
    }


    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        // 文章配图存相册：老系统要存储权限，结果从这里回到看图逻辑
        io.github.zxcv10336.blogadmin.ui.Photos.onPermissionResult(this, requestCode, grantResults);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 退出前把阅读位置记进「继续读」索引；读到 97% 以上算读完，行里会标出来
        if (!path.isEmpty()) {
            float r = posSaved >= 0f ? posSaved : posStore().getFloat(posKey(), 0f);
            ReadTrail.note(this, path, title, r);
        }
        // 本次停留算进阅读账本；被来电或跳转打断也算，按实际秒数记
        if (readStart > 0L) {
            ReadTrail.addSeconds(this, (System.currentTimeMillis() - readStart) / 1000L);
            readStart = 0L;
        }
    }

    @Override
    protected void onDestroy() {
        if (voice != null) {
            voice.release();
            voice = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        readStart = System.currentTimeMillis();
        if (!sessionCounted) {
            sessionCounted = true;
            ReadTrail.countSession(this);
            ReadTrail.prune(this);
        }
        if (edited) {
            edited = false;
            load();
        }
        // 每次回到页面都刷新一次，别人新发的评论、自己刚发的都能看到
        loadComments();
    }

    private void loadComments() {
        loadComments(1);
    }

    private void loadComments(final int attemptNo) {
        if (page.isEmpty()) {
            commentsStatus.setText("这篇文章没有可用的页面路径，无法关联评论");
            commentInput.setEnabled(false);
            commentSend.setEnabled(false);
            return;
        }
        commentsStatus.setText("正在读取评论…");
        commentsStatus.setOnClickListener(null);
        final int attempt = ++loadSeq;
        // 兜底：回调没回来（网络刚起、连接被掐断等）时先静默重试一次，再给手动重试
        commentsStatus.postDelayed(() -> {
            if (attempt != loadSeq) return;
            if (!"正在读取评论…".contentEquals(commentsStatus.getText())) return;
            if (attemptNo < 2) {
                loadComments(attemptNo + 1);
            } else {
                commentsStatus.setText("还没读到评论\n点这里重试");
                commentsStatus.setOnClickListener(v -> loadComments());
            }
        }, 7000);
        Comments.load(this, page, new Comments.ListCb() {
            @Override public void ok(List<Comments.Item> items) {
                loadSeq++;
                renderComments(items);
            }

            @Override public void fail(String message) {
                loadSeq++;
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

        // 头像：点它看名片（注册天数 / 简介 / 私信）
        TextView av = new TextView(this);
        av.setGravity(android.view.Gravity.CENTER);
        av.setIncludeFontPadding(false);
        int avSize = item.isReply() ? dp(30) : dp(34);
        Av.bind(av, item.name, item.avatar, item.isReply() ? 12f : 13.5f);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avSize, avSize);
        avLp.rightMargin = dp(9);
        av.setOnClickListener(v -> UserPageActivity.open(this, item.uid, item.name));
        headRow.addView(av, avLp);

        LinearLayout headCol = new LinearLayout(this);
        headCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        headRow.addView(headCol, colLp);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView name = new TextView(this);
        name.setText(item.name);
        name.setTextSize(item.isReply() ? 11.5f : 12.5f);
        name.setTextColor(Skin.brandDeep(this));
        name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
        name.setPadding(0, 0, 0, 0);
        name.setOnClickListener(v -> UserPageActivity.open(this, item.uid, item.name));
        nameRow.addView(name);

        if (item.isReply() && item.replyToName != null && !item.replyToName.isEmpty()) {
            TextView at = new TextView(this);
            at.setText(" 回复 @" + item.replyToName);
            at.setTextSize(10.5f);
            at.setTextColor(Skin.inkSoft(this));
            nameRow.addView(at);
        }

        if (item.anon) {
            TextView anon = new TextView(this);
            anon.setText("匿名");
            anon.setTextSize(9.5f);
            anon.setTextColor(Skin.inkSoft(this));
            anon.setBackgroundResource(R.drawable.bg_chip_line);
            anon.setPadding(dp(4), dp(1), dp(4), dp(1));
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.leftMargin = dp(6);
            nameRow.addView(anon, alp);
        }

        if (item.pinned) {
            TextView badge = new TextView(this);
            badge.setText("置顶");
            badge.setTextSize(9.5f);
            badge.setTextColor(0xFFFFFFFF);
            badge.setBackgroundColor(Skin.brand(this));
            badge.setPadding(dp(4), dp(1), dp(4), dp(1));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = dp(6);
            nameRow.addView(badge, blp);
        }
        headCol.addView(nameRow);

        TextView time = new TextView(this);
        time.setText(prettyTime(item.createdAt));
        time.setTextSize(10.5f);
        time.setTextColor(Skin.inkFaint(this));
        time.setPadding(0, dp(2), 0, 0);
        headCol.addView(time);

        box.addView(headRow);

        TextView text = new TextView(this);
        text.setText(item.content);
        text.setTextSize(14f);
        text.setTextColor(Skin.ink(this));
        text.setLineSpacing(dp(3), 1f);
        text.setTextIsSelectable(true);
        text.setPadding(dp(item.isReply() ? 39 : 43), dp(6), 0, 0);
        box.addView(text);

        // 一条评论一排操作，和站点同一顺序：回复 · 私信 · 置顶 · 删除
        boolean isMe = Account.loggedIn() && item.name.equals(Account.name());
        LinearLayout acts = new LinearLayout(this);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setPadding(dp(item.isReply() ? 39 : 43), dp(7), 0, 0);

        acts.addView(chip("回复", Skin.brandDeep(this), v -> replyTo(item)));
        if (!item.uid.isEmpty() && !item.anon && !isMe) {
            acts.addView(chip("私信", Skin.ok(this), v -> {
                if (!Account.loggedIn()) {
                    Toast.makeText(this, "登录后才能私信", Toast.LENGTH_SHORT).show();
                    return;
                }
                DmChatActivity.open(this, item.uid, item.name);
            }));
        }
        if (Comments.hasAdmin()) {
            acts.addView(chip(item.pinned ? "取消置顶" : "置顶", Skin.warn(this), v -> togglePin(item)));
            acts.addView(chip("删除", Skin.brand(this), v -> askDelete(item)));
        }
        box.addView(acts);

        View line = new View(this);
        line.setBackgroundColor(Skin.line(this));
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

    private TextView chip(String text, int color, View.OnClickListener onClick) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(10.5f);
        t.setTextColor(color);
        t.setPadding(dp(10), dp(3), dp(10), dp(3));
        t.setBackgroundResource(R.drawable.bg_chip_line);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        t.setLayoutParams(lp);
        t.setOnClickListener(onClick);
        return t;
    }

    private void replyTo(Comments.Item item) {
        AppDialog.prompt(this, "回复 " + item.name, "", "写回复…", null, (d, text) -> {
            d.dismiss();
            send(text, item.id);
        });
    }

    private void togglePin(Comments.Item item) {
        Comments.setPinned(item.id, !item.pinned, new Comments.DoneCb() {
            @Override public void ok() { loadComments(); }
            @Override public void fail(String message) {
                Toast.makeText(ReadActivity.this, message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void askDelete(Comments.Item item) {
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
        boolean anon = !Account.loggedIn() || anonBox.isChecked();
        if (anon && Prefs.get(this).commentName().isEmpty()) {
            askIdentity(() -> send(text, null));
            return;
        }
        send(text, null);
    }

    private void doSend(String text) { send(text, null); }

    private void send(String text, String parentId) {
        boolean anon = !Account.loggedIn() || anonBox.isChecked();
        commentSend.setEnabled(false);
        commentsStatus.setText("正在发送…");
        Prefs p = Prefs.get(this);
        String name = anon ? p.commentName() : Account.name();
        String mail = anon ? p.commentEmail() : Account.email();
        Comments.post(this, page, name, mail, text, parentId, anon, new Comments.OneCb() {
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
        email.setHint("邮箱（可选，只用来收回复提醒，不会公开）");
        email.setSingleLine(true);
        email.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setText(Prefs.get(this).commentEmail());
        box.addView(email);

        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("留个昵称就能发")
                .setView(box)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存并发送", (d, w) -> {
                    String n = name.getText().toString().trim();
                    String e = email.getText().toString().trim();
                    if (n.isEmpty()) {
                        Toast.makeText(this, "昵称不能为空", Toast.LENGTH_SHORT).show();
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
        if (item.getItemId() == R.id.action_voice) {
            toggleVoice();
            return true;
        }
        if (item.getItemId() == R.id.action_share) {
            sharePost();
            return true;
        }
        if (item.getItemId() == R.id.action_offline) {
            toggleOffline();
            return true;
        }
        if (item.getItemId() == R.id.action_edit) {
            openEdit();
            return true;
        }
        return false;
    }

    /**
     * 分享：先挑一套卡片配色，把文章画成图发出去；
     * 想省事也可以只发标题和链接。
     */
    private void sharePost() {
        String link = shareLink();
        if (link.isEmpty()) {
            U.toast(this, "还没设置站点地址，先去设置里填一下");
            return;
        }
        int n = ShareCard.THEME_NAMES.length;
        String[] labels = new String[n + 1];
        System.arraycopy(ShareCard.THEME_NAMES, 0, labels, 0, n);
        labels[n] = "只发标题和链接";
        int last = Prefs.get(this).shareTheme();
        String lastHint = ShareCard.THEME_NAMES[Math.max(0, Math.min(last, n - 1))].split(" · ")[0];
        AppDialog.sheet(this, "分享这篇文章", "挑一套配色，生成一张能直接发的图（上次用的是 " + lastHint + "）",
                labels, -1, i -> {
                    if (i >= n) shareText(link);
                    else {
                        Prefs.get(this).setShareTheme(i);
                        shareCard(link, i);
                    }
                });
    }

    /** 纯文字：标题 + 站内链接，交给系统分享面板。 */
    private void shareText(String link) {
        String name = title == null ? "" : title.trim();
        String text = name.isEmpty() ? link : name + "\n" + link;
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT, name)
                .putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(send, "分享这篇文章"));
        } catch (Exception e) {
            copyText(text, "没有可分享的应用，链接已复制");
        }
    }

    /** 生成分享卡：后台画图、写缓存目录，再通过 FileProvider 把图片交给别的应用。 */
    private void shareCard(String link, int theme) {
        final String name = title == null ? "" : title.trim();
        final String excerpt = ShareCard.clean(voiceBody);
        final String when = date == null ? "" : date.trim();
        final String host = hostOf(link);
        final String tag = firstTag;
        final String body = name.isEmpty() ? link : name + "\n" + link;
        U.toast(this, "正在生成分享卡…");
        new Thread(() -> {
            final Bitmap bmp;
            try {
                bmp = ShareCard.render(name, excerpt, "", when, host, tag, theme);
            } catch (Throwable t) {
                runOnUiThread(() -> U.toast(this, "卡片生成失败，再试一次"));
                return;
            }
            File dir = new File(getCacheDir(), "share");
            if (!dir.exists() && !dir.mkdirs()) {
                runOnUiThread(() -> U.toast(this, "卡片存不下，检查下存储空间"));
                return;
            }
            File file = new File(dir, "card-" + System.currentTimeMillis() + ".png");
            SharePreview.trimCache(dir);
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            } catch (Exception e) {
                runOnUiThread(() -> U.toast(this, "卡片生成失败，再试一次"));
                return;
            }
            android.net.Uri uri;
            try {
                uri = androidx.core.content.FileProvider.getUriForFile(
                        this, getPackageName() + ".fileprovider", file);
            } catch (Exception e) {
                runOnUiThread(() -> U.toast(this, "卡片路径没配上，先用文字分享"));
                return;
            }
            runOnUiThread(() -> SharePreview.show(ReadActivity.this, bmp, uri, theme, body,
                    () -> shareCard(shareLink(), (theme + 1) % ShareCard.THEME_NAMES.length)));
        }, "share-card").start();
    }

    private void copyText(String text, String tip) {
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("share", text));
        U.toast(this, tip);
    }

    /** 从完整链接里取域名，卡片底部只放这个，不写长网址。 */
    private static String hostOf(String link) {
        try {
            java.net.URI uri = java.net.URI.create(link);
            String h = uri.getHost();
            return h == null ? "" : h;
        } catch (Exception e) {
            return "";
        }
    }

    /** 站内路径加站点域名；page 为空时按来源文件推一个。 */
    private String shareLink() {
        String pagePath = page == null || page.isEmpty() ? Comments.pageOf(path, null) : page;
        String base = Prefs.get(this).site();
        if (base == null) base = "";
        base = base.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (base.isEmpty() || pagePath == null || pagePath.isEmpty()) return "";
        return base + pagePath;
    }

    /** 朗读 / 收起：正文为空时给个提示，别静默。 */
    private void toggleVoice() {
        if (voiceBar != null && voiceBar.getVisibility() == View.VISIBLE) {
            stopVoice();
            return;
        }
        java.util.List<String> chunks = TtsPlayer.chunks(voiceBody);
        if (chunks.isEmpty()) {
            U.toast(this, "正文还没读出来，稍等一下再点");
            return;
        }
        buildVoiceBar();
        voiceBar.setVisibility(View.VISIBLE);
        if (voice == null) voice = new TtsPlayer();
        voice.start(this, new TtsPlayer.Cb() {
            @Override public void onProgress(int idx, int total) {
                voiceTip.setText("朗读中 " + (idx + 1) + "/" + total + " 段");
            }

            @Override public void onFinish() {
                voiceTip.setText("读完了");
                voiceBar.postDelayed(() -> {
                    if (voiceBar != null) voiceBar.setVisibility(View.GONE);
                }, 1600);
            }

            @Override public void onUnavailable(String why) {
                U.toast(ReadActivity.this, why);
                if (voiceBar != null) voiceBar.setVisibility(View.GONE);
            }
        }, chunks, rates[0]);
    }

    private void stopVoice() {
        if (voice != null) voice.stop();
        if (voiceBar != null) voiceBar.setVisibility(View.GONE);
    }

    /** 底部控制栏：状态、语速、停止。只在朗读时出现。 */
    private void buildVoiceBar() {
        if (voiceBar != null) return;
        voiceBar = new LinearLayout(this);
        voiceBar.setOrientation(LinearLayout.HORIZONTAL);
        voiceBar.setGravity(Gravity.CENTER_VERTICAL);
        voiceBar.setBackgroundResource(R.drawable.bg_glass_field);
        voiceBar.setPadding(dp(14), dp(8), dp(8), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        int m = dp(12);
        lp.setMargins(m, 0, m, m);
        voiceBar.setLayoutParams(lp);

        TextView icon = new TextView(this);
        icon.setText("🔊");
        icon.setTextSize(13f);
        icon.setPadding(0, 0, dp(8), 0);
        voiceBar.addView(icon);

        voiceTip = new TextView(this);
        voiceTip.setTextSize(11.5f);
        voiceTip.setSingleLine(true);
        voiceTip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        voiceTip.setTextColor(Skin.inkSoft(this));
        voiceBar.addView(voiceTip, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        final int[] ri = {0};
        TextView rateBtn = new TextView(this);
        rateBtn.setText("1.0×");
        rateBtn.setTextSize(11.5f);
        rateBtn.setTextColor(Skin.brand(this));
        rateBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        rateBtn.setOnClickListener(v -> {
            ri[0] = (ri[0] + 1) % rates.length;
            float r = rates[ri[0]];
            rateBtn.setText(r == 1f ? "1.0×" : (r > 1f ? "1.25×" : "0.85×"));
            if (voice != null) voice.setRate(r);
        });
        voiceBar.addView(rateBtn);

        TextView stop = new TextView(this);
        stop.setText("停止");
        stop.setTextSize(11.5f);
        stop.setTextColor(Skin.inkSoft(this));
        stop.setPadding(dp(10), dp(6), dp(10), dp(6));
        stop.setOnClickListener(v -> stopVoice());
        voiceBar.addView(stop);

        View root = findViewById(R.id.root);
        if (root instanceof LinearLayout) ((LinearLayout) root).addView(voiceBar);
    }

    /** 存 / 取消离线：正文已经渲染出来才存，避免存下空壳。 */
    private void toggleOffline() {
        if (path.isEmpty() || path.startsWith("/")) return;
        if (Offline.has(this, path)) {
            Offline.remove(this, path);
            invalidateOptionsMenu();
            U.toast(this, "已从离线里移除");
            return;
        }
        final String body = voiceBody;
        if (body == null || body.trim().isEmpty()) {
            U.toast(this, "正文还没读出来，稍等一下再存");
            return;
        }
        final String t = titleView.getText() == null ? "" : titleView.getText().toString();
        final String dt = date == null ? "" : date;
        final List<String> tg = new ArrayList<>(curTags);
        new Thread(() -> {
            boolean ok = Offline.save(this, path, t, dt, tg, body);
            U.ui(() -> {
                invalidateOptionsMenu();
                U.toast(ReadActivity.this, ok ? "已存到离线，没网也能读" : "存不下，检查下存储空间");
            });
        }, "offline-save").start();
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
        if (path.startsWith("/")) {
            loadSite();
            return;
        }
        if (!loadedOnce) {
            meta.setText(date.isEmpty() ? "读取中…" : date + " · 读取中…");
        }
        new Thread(() -> {
            // 上次读过的正文先铺上去，再问 GitHub 要最新的：回头翻同一篇不用再等一次接口
            String cacheKey = "doc_" + path;
            final boolean[] cachedShown = {false};
            if (!loadedOnce) {
                String cached = Cache.get(cacheKey);
                if (!cached.isEmpty()) {
                    try {
                        org.json.JSONObject o = new org.json.JSONObject(cached);
                        List<String> ct = new java.util.ArrayList<>();
                        org.json.JSONArray ctArr = o.optJSONArray("tags");
                        for (int i = 0; ctArr != null && i < ctArr.length(); i++) ct.add(ctArr.optString(i, ""));
                        final String ctTitle = o.optString("title", title);
                        final String ctDate = o.optString("date", date);
                        final String ctBody = o.optString("body", "");
                        if (!ctBody.isEmpty()) {
                            cachedShown[0] = true;
                            U.ui(() -> bind(ctTitle, ctDate, ct, ctBody));
                        }
                    } catch (Exception ignored) {
                    }
                }
            }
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
                try {
                    org.json.JSONObject o = new org.json.JSONObject();
                    o.put("title", finalTitle).put("date", finalDate).put("body", finalBody);
                    org.json.JSONArray ta = new org.json.JSONArray();
                    for (String g : tags) ta.put(g);
                    o.put("tags", ta);
                    Cache.put(cacheKey, o.toString());
                } catch (Exception ignored) {
                }
                U.ui(() -> bind(finalTitle, finalDate, tags, finalBody));
            } catch (Exception e) {
                U.ui(() -> {
                    // 有上次缓存就留着让人继续读，别一断网就把页面关掉
                    Offline.Item off = Offline.load(this, path);
                    if (off != null && !off.body.isEmpty()) {
                        bind(off.title, off.date, off.tags, off.body);
                        U.toast(this, "网络不通，读的是离线保存的那份");
                        return;
                    }
                    if (cachedShown[0]) {
                        U.toast(this, "网络读取失败，正在看上次缓存的内容");
                    } else {
                        U.toast(this, "读取失败：" + e.getMessage());
                        if (!loadedOnce) finish();
                    }
                });
            }
        }, "read-load").start();
    }

    /** 站点模式：正文直接从 feed 缓存里取，取不到就现拉一次 atom.xml。 */
    private void loadSite() {
        Post cached = SiteFeed.find(path);
        if (cached != null) {
            renderSite(cached);
            return;
        }
        SiteFeed.load(this, new SiteFeed.Cb() {
            @Override public void ok(java.util.List<Post> posts, boolean fromCache) {
                Post p = SiteFeed.find(path);
                if (p != null) {
                    renderSite(p);
                } else {
                    U.toast(ReadActivity.this, "站点里没有这篇文章");
                }
            }

            @Override public void fail(String msg) {
                U.toast(ReadActivity.this, "读取失败：" + msg);
            }
        });
    }

    private void renderSite(Post p) {
        String md = Html2Md.convert(p.html, Prefs.get(this).site());
        List<String> tags = p.tags == null ? new java.util.ArrayList<>() : p.tags;
        bind(p.title.isEmpty() ? title : p.title, p.date.isEmpty() ? date : p.date, tags, md);
    }

    /** 这篇的阅读数：第一次打开计一次，回头再看只读不动。 */
    private void countView() {
        final String p = path;
        Views.hitOnce(p, new Views.Cb() {
            @Override public void ok(int count) {
                if (isFinishing() || count <= 0) return;
                meta.setText(metaBase + "   ·   阅读 "
                        + String.format(java.util.Locale.CHINA, "%,d", count));
            }

            @Override public void fail(String message) {
            }
        });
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
        metaBase = m.toString();
        meta.setText(metaBase);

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

        countView();

        firstTag = (tags == null || tags.isEmpty() || tags.get(0) == null) ? "" : tags.get(0);
        curTags = tags == null ? new java.util.ArrayList<>() : new ArrayList<>(tags);
        voiceBody = bodyText;
        invalidateOptionsMenu();
        Md.render(this, body, bodyText, App.siteBase());
        restorePos();
    }

    // ---------------- 续读 ----------------

    /** 位置按比例存（0–1），换了字号、换了屏宽也还落到同一段。 */
    private android.content.SharedPreferences posStore() {
        return getSharedPreferences("read_pos", MODE_PRIVATE);
    }

    private String posKey() {
        return "p_" + Integer.toHexString(path.hashCode());
    }

    private void bindScrollMemory() {
        scroller = findViewById(R.id.scroll);
        if (scroller == null) return;
        scroller.setOnScrollChangeListener((androidx.core.widget.NestedScrollView v, int x, int y, int ox, int oy) -> {
            if (posQuiet || path.isEmpty()) return;
            int span = v.getChildAt(0) == null ? 0
                    : Math.max(1, v.getChildAt(0).getHeight() - v.getHeight());
            float ratio = Math.min(1f, Math.max(0f, y / (float) span));
            if (Math.abs(ratio - posSaved) < 0.01f) return;
            posSaved = ratio;
            posStore().edit().putFloat(posKey(), ratio).apply();
        });
    }

    /** 读完回来：在正文顶上放一行「上次读到 62%」，点了回去，不点就从头看。 */
    private void restorePos() {
        if (posTipShown || scroller == null || path.isEmpty()) return;
        // 从「继续读」点进来：不弹提示行，直接落回那一段
        float jump = getIntent().getFloatExtra("jump", -1f);
        if (jump >= 0f) {
            posTipShown = true;
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> jumpTo(jump), 320);
            return;
        }
        final float ratio = posStore().getFloat(posKey(), 0f);
        if (ratio < 0.03f) return;
        final int pct = Math.round(ratio * 100);
        posTipShown = true;
        TextView tip = new TextView(this);
        tip.setText("上次读到 " + pct + "% · 点这里接着看");
        tip.setTextSize(11.5f);
        tip.setTextColor(Skin.brand(this));
        tip.setBackgroundResource(R.drawable.bg_glass_field);
        int ph = dp(10), pv = dp(8);
        tip.setPadding(ph + dp(2), pv, ph + dp(2), pv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        tip.setLayoutParams(lp);
        tip.setOnClickListener(v -> {
            jumpTo(ratio);
            tip.animate().alpha(0f).setDuration(180).withEndAction(() -> body.removeView(tip)).start();
        });
        body.addView(tip, 0);
        // 不点就一直挂着，读完这条下次进来会换成新的百分比
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            if (tip.getParent() != null) {
                tip.animate().alpha(0f).setDuration(400).withEndAction(() -> body.removeView(tip)).start();
            }
        }, 12000);
    }

    private void jumpTo(final float ratio) {
        if (scroller == null || scroller.getChildAt(0) == null) return;
        posQuiet = true;
        final int span = Math.max(0, scroller.getChildAt(0).getHeight() - scroller.getHeight());
        scroller.smoothScrollTo(0, Math.round(span * Math.min(1f, Math.max(0f, ratio))));
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            posSaved = ratio;
            posQuiet = false;
        }, 900);
    }
}
