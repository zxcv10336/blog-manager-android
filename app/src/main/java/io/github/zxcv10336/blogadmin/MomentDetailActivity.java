package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.List;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.ShareCard;
import io.github.zxcv10336.blogadmin.ui.SharePreview;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.MomentActions;
import io.github.zxcv10336.blogadmin.ui.Photos;
import io.github.zxcv10336.blogadmin.ui.Pics;

/**
 * 单条说说的卡片页：从动态流或精选里点一条说说就到这里。
 *
 * 卡片用的就是列表里那张 {@code item_moment}，只是这里是完整版：
 * 正文不截断，图片按原比例摆开，底下接评论区，可以直接回复。
 *
 * 数据靠 Intent 带过来的快照，不再向后端要一次：网络差的时候也能先看清这条说了什么，
 * 只有评论和点赞这类要落库的动作才真的联网。
 */
public class MomentDetailActivity extends BaseActivity {

    private Comments.Moment moment = new Comments.Moment();
    private NestedScrollView scroller;
    private LinearLayout cmtList;
    private TextView cmtTitle;
    private TextView cmtEmpty;
    private EditText cmtInput;

    /** 卡片里那四个按钮的文字状态在详情页也要跟着变，这里留一份引用。 */
    private TextView like;
    private TextView cmt;
    private TextView fav;
    private TextView share;

    public static void open(Context ctx, Comments.Moment m) {
        Intent i = new Intent(ctx, MomentDetailActivity.class);
        i.putExtra("id", m.id);
        i.putExtra("mid", m.mid);
        i.putExtra("kind", m.kind);
        i.putExtra("text", m.text);
        i.putExtra("uid", m.uid);
        i.putExtra("name", m.name);
        i.putExtra("avatar", m.avatar);
        i.putExtra("role", m.role);
        i.putExtra("createdAt", m.createdAt);
        i.putExtra("vis", m.vis);
        i.putExtra("likeCount", m.likeCount);
        i.putExtra("favCount", m.favCount);
        i.putExtra("commentCount", m.commentCount);
        i.putExtra("forwardCount", m.forwardCount);
        i.putExtra("myLike", m.myLike);
        i.putExtra("myFav", m.myFav);
        i.putExtra("srcText", m.srcText);
        i.putExtra("srcName", m.srcName);
        i.putExtra("srcUid", m.srcUid);
        i.putExtra("srcAt", m.srcAt);
        i.putStringArrayListExtra("images", new ArrayList<>(m.images));
        i.putStringArrayListExtra("srcImages", new ArrayList<>(m.srcImages));
        ctx.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_moment_detail);

        MaterialToolbar bar = findViewById(R.id.toolbar);
        bar.setNavigationOnClickListener(v -> finish());
        bar.inflateMenu(R.menu.menu_moment);
        bar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_share) {
                shareMoment();
                return true;
            }
            return false;
        });
        // 内容画在系统栏下面，标题和输入条必须自己让开状态栏/导航栏，否则会压在一起
        padTop(bar);
        padBottom(findViewById(R.id.cmt_dock));

        scroller = findViewById(R.id.scroller);
        cmtList = findViewById(R.id.cmt_list);
        cmtTitle = findViewById(R.id.cmt_title);
        cmtEmpty = findViewById(R.id.cmt_empty);
        cmtInput = findViewById(R.id.cmt_input);
        readIntent();

        View card = LayoutInflater.from(this)
                .inflate(R.layout.item_moment, findViewById(R.id.card_host), false);
        ((android.view.ViewGroup) findViewById(R.id.card_host)).addView(card);
        bindCard(card);

        View sendBtn = findViewById(R.id.cmt_send);
        Press.tapShine(sendBtn);
        sendBtn.setOnClickListener(v -> sendComment());
        loadComments();
        hydrate();
    }

    /**
     * 从推荐清单点进来的说说只带正文快照，头像和配图是空的。
     * 有后端就去把这条原样捞回来，补上头像、图片和互动数；没有后端就保持快照。
     */
    private void hydrate() {
        if (moment.id.isEmpty() || !Comments.configured()) return;
        // 快照只是推荐那一刻的样子：头像可能改过，也可能是站内相对路径，统一以这条说说的现状为准
        boolean avBad = moment.avatar.isEmpty() || moment.avatar.startsWith("/");
        Comments.findMoment(moment.id, new Comments.MomentOneCb() {
            @Override public void ok(Comments.Moment m) {
                if (isFinishing() || m == null) return;
                boolean changed = false;
                if (!m.avatar.isEmpty() && !m.avatar.equals(moment.avatar)) {
                    moment.avatar = m.avatar;
                    changed = true;
                }
                if (moment.images.isEmpty() && !m.images.isEmpty()) {
                    moment.images.addAll(m.images);
                    changed = true;
                }
                if (moment.name.isEmpty() && !m.name.isEmpty()) {
                    moment.name = m.name;
                    changed = true;
                }
                if (moment.kind.isEmpty() || "moment".equals(moment.kind)) {
                    moment.kind = m.kind;
                    moment.srcText = m.srcText;
                    moment.srcName = m.srcName;
                    moment.srcImages.clear();
                    moment.srcImages.addAll(m.srcImages);
                    changed = true;
                }
                if (moment.createdAt <= 0 && m.createdAt > 0) {
                    moment.createdAt = m.createdAt;
                    changed = true;
                }
                moment.likeCount = m.likeCount;
                moment.favCount = m.favCount;
                moment.commentCount = m.commentCount;
                moment.forwardCount = m.forwardCount;
                moment.myLike = m.myLike;
                moment.myFav = m.myFav;
                if (changed) rebindCard(); else paintActs();
            }

            @Override public void fail(String message) {
                // 找不到就算了，快照还能看，不打扰
            }
        });
    }

    /** 补全数据后把卡片整个重画一遍，比逐字段改省事也不容易漏。 */
    private void rebindCard() {
        android.view.ViewGroup host = findViewById(R.id.card_host);
        host.removeAllViews();
        android.view.View card = LayoutInflater.from(this)
                .inflate(R.layout.item_moment, host, false);
        host.addView(card);
        bindCard(card);
    }

    private void readIntent() {
        Intent i = getIntent();
        moment.id = i.getStringExtra("id");
        moment.mid = i.getStringExtra("mid");
        moment.kind = i.getStringExtra("kind");
        moment.text = i.getStringExtra("text");
        moment.uid = i.getStringExtra("uid");
        moment.name = i.getStringExtra("name");
        moment.avatar = i.getStringExtra("avatar");
        moment.role = i.getStringExtra("role");
        moment.createdAt = i.getLongExtra("createdAt", 0L);
        moment.vis = i.getStringExtra("vis");
        moment.likeCount = i.getIntExtra("likeCount", 0);
        moment.favCount = i.getIntExtra("favCount", 0);
        moment.commentCount = i.getIntExtra("commentCount", 0);
        moment.forwardCount = i.getIntExtra("forwardCount", 0);
        moment.myLike = i.getBooleanExtra("myLike", false);
        moment.myFav = i.getBooleanExtra("myFav", false);
        moment.srcText = i.getStringExtra("srcText");
        moment.srcName = i.getStringExtra("srcName");
        moment.srcUid = i.getStringExtra("srcUid");
        moment.srcAt = i.getLongExtra("srcAt", 0L);
        List<String> imgs = i.getStringArrayListExtra("images");
        if (imgs != null) moment.images.addAll(imgs);
        List<String> src = i.getStringArrayListExtra("srcImages");
        if (src != null) moment.srcImages.addAll(src);

        if (moment.id == null) moment.id = "";
        if (moment.mid == null || moment.mid.isEmpty()) moment.mid = moment.id;
        if (moment.kind == null || moment.kind.isEmpty()) moment.kind = "moment";
        if (moment.name == null) moment.name = "";
        if (moment.avatar == null) moment.avatar = "";
        if (moment.role == null) moment.role = "user";
        if (moment.text == null) moment.text = "";
        if (moment.srcText == null) moment.srcText = "";
        if (moment.srcName == null) moment.srcName = "";
        if (moment.vis == null) moment.vis = "public";
    }

    // ---------------- 卡片 ----------------

    private void bindCard(View card) {
        TextView av = card.findViewById(R.id.m_av);
        TextView name = card.findViewById(R.id.m_name);
        TextView time = card.findViewById(R.id.m_time);
        TextView vis = card.findViewById(R.id.m_vis);
        TextView text = card.findViewById(R.id.m_text);
        TextView del = card.findViewById(R.id.m_del);
        LinearLayout images = card.findViewById(R.id.m_images);
        LinearLayout fwd = card.findViewById(R.id.m_fwd);
        TextView fwdText = card.findViewById(R.id.m_fwd_text);
        LinearLayout fwdImgs = card.findViewById(R.id.m_fwd_imgs);
        View acts = card.findViewById(R.id.m_acts);
        like = card.findViewById(R.id.m_like);
        cmt = card.findViewById(R.id.m_cmt);
        fav = card.findViewById(R.id.m_fav);
        share = card.findViewById(R.id.m_share);
        Press.tap(like);
        Press.tap(cmt);
        Press.tap(fav);
        Press.tap(share);

        Av.bind(av, moment.name, moment.avatar, 13f, moment.role);
        name.setText(moment.name.isEmpty() ? "读者" : moment.name);
        time.setText(when(moment.createdAt));
        text.setText(moment.text);
        LinkCard.attach(card.findViewById(R.id.m_link), moment.text);
        text.setVisibility(moment.text.isEmpty() ? View.GONE : View.VISIBLE);

        String visText = MomentActions.visLabel(moment.vis);
        vis.setVisibility(visText.isEmpty() ? View.GONE : View.VISIBLE);
        vis.setText(visText);

        // 图片：一张铺满，多张两列铺开，点开还是那套全屏看图
        float d = getResources().getDisplayMetrics().density;
        images.removeAllViews();
        if (moment.images.size() == 1) {
            ImageView iv = new ImageView(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int) (230 * d));
            lp.topMargin = (int) (12 * d);
            iv.setLayoutParams(lp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Pics.load(iv, moment.images.get(0), 12);
            iv.setOnClickListener(v -> Photos.open(this, moment.images, 0));
            images.addView(iv);
        } else if (moment.images.size() > 1) {
            int rows = (moment.images.size() + 1) / 2;
            for (int r = 0; r < rows; r++) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, (int) (126 * d));
                rl.topMargin = (int) (12 * d);
                row.setLayoutParams(rl);
                for (int c = 0; c < 2; c++) {
                    int at = r * 2 + c;
                    ImageView iv = new ImageView(this);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                            LinearLayout.LayoutParams.MATCH_PARENT, 1f);
                    if (c == 1) lp.leftMargin = (int) (6 * d);
                    iv.setLayoutParams(lp);
                    iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    if (at < moment.images.size()) {
                        Pics.load(iv, moment.images.get(at), 12);
                        final int tap = at;
                        iv.setOnClickListener(v -> Photos.open(this, moment.images, tap));
                    } else {
                        iv.setAlpha(0f);
                    }
                    row.addView(iv);
                }
                images.addView(row);
            }
        }

        // 转发：上面自己说的话，下面原贴快照
        if ("forward".equals(moment.kind)) {
            fwd.setVisibility(View.VISIBLE);
            String srcLine = moment.srcText.isEmpty() ? "（原说说没有文字）" : moment.srcText;
            fwdText.setText(moment.srcName.isEmpty() ? srcLine : moment.srcName + "：" + srcLine);
            fwdImgs.removeAllViews();
            fwdImgs.setVisibility(moment.srcImages.isEmpty() ? View.GONE : View.VISIBLE);
            int show = Math.min(3, moment.srcImages.size());
            for (int i = 0; i < show; i++) {
                ImageView iv = new ImageView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (72 * d), 1f);
                if (i > 0) lp.leftMargin = (int) (6 * d);
                iv.setLayoutParams(lp);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                Pics.load(iv, moment.srcImages.get(i), 10);
                final int tap = i;
                iv.setOnClickListener(v -> Photos.open(this, moment.srcImages, tap));
                fwdImgs.addView(iv);
            }
        } else {
            fwd.setVisibility(View.GONE);
        }

        paintActs();
        acts.setVisibility(View.VISIBLE);

        like.setOnClickListener(v -> {
            if (!Account.loggedIn()) {
                U.toast(this, "登录后才能点赞");
                return;
            }
            final boolean on = !moment.myLike;
            final int was = moment.likeCount;
            moment.myLike = on;
            moment.likeCount = Math.max(0, was + (on ? 1 : -1));
            paintActs();
            Comments.momentLike(moment.mid, on, new Comments.CountCb() {
                @Override public void ok(boolean now, int count) {
                    moment.myLike = now;
                    moment.likeCount = count;
                    paintActs();
                }

                @Override public void fail(String message) {
                    moment.myLike = !on;
                    moment.likeCount = was;
                    paintActs();
                    U.toast(MomentDetailActivity.this, "点赞失败：" + message);
                }
            });
        });

        cmt.setOnClickListener(v -> {
            // 评论区就在下面，点一下就滚过去，不再弹浮层
            if (scroller != null) {
                View card2 = findViewById(R.id.cmt_card);
                scroller.smoothScrollTo(0, card2 == null ? 0 : card2.getTop());
            }
        });

        fav.setOnClickListener(v -> {
            if (!Account.loggedIn()) {
                U.toast(this, "登录后才能收藏");
                return;
            }
            final boolean on = !moment.myFav;
            final int was = moment.favCount;
            moment.myFav = on;
            moment.favCount = Math.max(0, was + (on ? 1 : -1));
            paintActs();
            Comments.momentFav(moment.mid, on, new Comments.CountCb() {
                @Override public void ok(boolean now, int count) {
                    moment.myFav = now;
                    moment.favCount = count;
                    paintActs();
                }

                @Override public void fail(String message) {
                    moment.myFav = !on;
                    moment.favCount = was;
                    paintActs();
                    U.toast(MomentDetailActivity.this, "收藏失败：" + message);
                }
            });
        });

        share.setOnClickListener(v ->
                MomentActions.forward(this, moment, this::loadComments));

        View.OnClickListener profile = v -> {
            if (!moment.uid.isEmpty()) UserPageActivity.open(this, moment.uid, moment.name);
        };
        av.setOnClickListener(profile);
        name.setOnClickListener(profile);

        // 删除只给博主和编辑；删完这一页没有存在的必要了，直接退
        boolean manage = Account.loggedIn() && Account.canModerate() && !Prefs.get(this).readerMode();
        if (manage) {
            del.setVisibility(View.VISIBLE);
            del.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("删掉这条说说？")
                    .setMessage("删除后官网和作者的个人主页都会消失。")
                    .setNegativeButton("留着", null)
                    .setPositiveButton("删除", (d1, w) -> Comments.momentDelete(moment.id,
                            new Comments.DoneCb() {
                                @Override public void ok() {
                                    U.toast(MomentDetailActivity.this, "已删除");
                                    finish();
                                }

                                @Override public void fail(String message) {
                                    U.toast(MomentDetailActivity.this, "删除失败：" + message);
                                }
                            }))
                    .show());
        } else {
            del.setVisibility(View.GONE);
        }
    }

    private void paintActs() {
        if (like == null) return;
        like.setText(moment.likeCount > 0 ? "赞 " + moment.likeCount : "赞");
        like.setTextColor(moment.myLike ? getColor(R.color.brand) : getColor(R.color.ink_faint));
        cmt.setText(moment.commentCount > 0 ? "评论 " + moment.commentCount : "评论");
        fav.setText(moment.favCount > 0 ? "收藏 " + moment.favCount : "收藏");
        fav.setTextColor(moment.myFav ? getColor(R.color.brand) : getColor(R.color.ink_faint));
        share.setText(moment.forwardCount > 0 ? "转发 " + moment.forwardCount : "转发");
    }

    // ---------------- 评论 ----------------

    /**
     * 分享这条说说：同样先挑配色再做卡片，正文当主内容、作者当署名。
     * 说说在站点上的落点是动态页，所以链接统一给 /moments/。
     */
    private void shareMoment() {
        final String link = shareLink();
        int n = ShareCard.THEME_NAMES.length;
        String[] labels = new String[n + 1];
        System.arraycopy(ShareCard.THEME_NAMES, 0, labels, 0, n);
        labels[n] = "只发文字";
        int last = Prefs.get(this).shareTheme();
        String lastHint = ShareCard.THEME_NAMES[Math.max(0, Math.min(last, n - 1))].split(" · ")[0];
        AppDialog.sheet(this, "分享这条说说", "挑一套配色，生成一张能直接发的图（上次用的是 " + lastHint + "）",
                labels, -1, i -> {
                    if (i >= n) {
                        shareNoteText(link);
                        return;
                    }
                    Prefs.get(this).setShareTheme(i);
                    shareNoteCard(link, i);
                });
    }

    private void shareNoteText(String link) {
        String text = moment.text == null ? "" : moment.text.trim();
        String body = link.isEmpty() ? text : text + "\n" + link;
        Intent send = new Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, body);
        try {
            startActivity(Intent.createChooser(send, "分享这条说说"));
        } catch (Exception e) {
            U.toast(this, "没有可分享的应用");
        }
    }

    private void shareNoteCard(String link, int theme) {
        final String text = moment.text == null ? "" : moment.text;
        final String who = moment.name == null ? "" : moment.name;
        final String when = moment.createdAt > 0
                ? new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(new Date(moment.createdAt))
                : "";
        final String host = hostOf(link);
        final String body = text.trim().isEmpty() ? link : text.trim() + (link.isEmpty() ? "" : "\n" + link);
        U.toast(this, "正在生成分享卡…");
        Work.io(() -> {
            Bitmap bmp;
            try {
                // 配图最多带四张：一张满宽、两张并排、三四张拼宫格；哪张没下下来就少画一张
                java.util.List<Bitmap> pics = new java.util.ArrayList<>();
                int take = Math.min(4, moment.images.size());
                for (int k = 0; k < take; k++) {
                    Bitmap pic = io.github.zxcv10336.blogadmin.ui.Pics.sync(this, moment.images.get(k), 900);
                    if (pic != null) pics.add(pic);
                }
                bmp = ShareCard.renderNote(text, who, when, host, theme, pics, statsOf());
            } catch (Throwable t) {
                runOnUiThread(() -> U.toast(this, "卡片生成失败，再试一次"));
                return;
            }
            File dir = new File(getCacheDir(), "share");
            if (!dir.exists() && !dir.mkdirs()) {
                bmp.recycle();
                runOnUiThread(() -> U.toast(this, "卡片存不下，检查下存储空间"));
                return;
            }
            File file = new File(dir, "moment-" + System.currentTimeMillis() + ".png");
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
            runOnUiThread(() -> SharePreview.show(this, bmp, uri, theme, body,
                    () -> shareNoteCard(shareLink(), (theme + 1) % ShareCard.THEME_NAMES.length)));
        }, "share-note");
    }

    /** 卡片页脚那行小票：赞、评论、转发，都给零就干脆不印。 */
    private String statsOf() {
        int like = moment.likeCount;
        int cmt = moment.commentCount;
        int fwd = moment.forwardCount;
        if (like <= 0 && cmt <= 0 && fwd <= 0) return "";
        return "赞 " + like + " · 评 " + cmt + " · 转 " + fwd;
    }

    /**
     * 站点地址可能被用户在设置里改过，这里每次现取。
     * 有 mid 就带上 ?mid=，点开直接定位到这条（站点侧会滚过去并描一圈）。
     */
    private String shareLink() {
        String base = Prefs.get(this).site();
        if (base == null) base = "";
        base = base.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        if (base.isEmpty()) return "";
        String mid = moment == null ? "" : moment.mid;
        if (mid == null || mid.trim().isEmpty()) return base + "/moments/";
        return base + "/moments/?mid=" + android.net.Uri.encode(mid.trim());
    }

    private static String hostOf(String link) {
        try {
            java.net.URI uri = java.net.URI.create(link);
            String h = uri.getHost();
            return h == null ? "" : h;
        } catch (Exception e) {
            return "";
        }
    }

    private void loadComments() {
        if (moment.id.isEmpty()) {
            cmtEmpty.setText("这条说说没有编号，评论区打不开");
            return;
        }
        Comments.momentComments(moment.id, new Comments.CommentsCb() {
            @Override public void ok(List<Comments.MomentComment> items) {
                if (isFinishing()) return;
                renderComments(items);
            }

            @Override public void fail(String message) {
                if (isFinishing()) return;
                cmtEmpty.setVisibility(View.VISIBLE);
                cmtEmpty.setText(Comments.configured()
                        ? "评论读不出来：" + message
                        : "这个版本没配后端，评论区不可用");
            }
        });
    }

    private void renderComments(List<Comments.MomentComment> items) {
        cmtList.removeAllViews();
        cmtTitle.setText("评论 " + items.size());
        cmtEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        for (Comments.MomentComment c : items) {
            cmtList.addView(commentRow(c));
        }
    }

    /** 一条评论：小头像、昵称、时间、正文，管理员长按能删。 */
    private View commentRow(Comments.MomentComment c) {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, (int) (12 * d), 0, (int) (4 * d));

        TextView av = new TextView(this);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams((int) (30 * d), (int) (30 * d));
        av.setLayoutParams(avLp);
        Av.bind(av, c.name, c.avatar, 11.5f, c.role);
        row.addView(av);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        colLp.leftMargin = (int) (10 * d);
        col.setLayoutParams(colLp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);

        TextView name = new TextView(this);
        name.setText(c.name.isEmpty() ? "读者" : c.name);
        name.setTextColor(getColor(R.color.ink_soft));
        name.setTextSize(12f);
        name.setTypeface(name.getTypeface(), android.graphics.Typeface.BOLD);
        head.addView(name);

        TextView time = new TextView(this);
        time.setText(" · " + when(c.createdAt));
        time.setTextColor(getColor(R.color.ink_faint));
        time.setTextSize(10.5f);
        time.setPadding((int) (4 * d), 0, 0, 0);
        head.addView(time);
        col.addView(head);

        TextView body = new TextView(this);
        body.setText(c.text);
        body.setTextColor(getColor(R.color.ink));
        body.setTextSize(13.5f);
        body.setLineSpacing((int) (3 * d), 1f);
        body.setPadding(0, (int) (5 * d), 0, 0);
        col.addView(body);

        row.addView(col);

        if (Account.loggedIn() && Account.canModerate() && !Prefs.get(this).readerMode()) {
            row.setOnLongClickListener(v -> {
                new androidx.appcompat.app.AlertDialog.Builder(this)
                        .setTitle("删掉这条评论？")
                        .setNegativeButton("留着", null)
                        .setPositiveButton("删除", (d1, w) -> Comments.momentCommentDel(c.id,
                                new Comments.DoneCb() {
                                    @Override public void ok() {
                                        loadComments();
                                    }

                                    @Override public void fail(String message) {
                                        U.toast(MomentDetailActivity.this, "删除失败：" + message);
                                    }
                                }))
                        .show();
                return true;
            });
        }
        return row;
    }

    private void sendComment() {
        String text = cmtInput.getText() == null ? "" : cmtInput.getText().toString().trim();
        if (text.isEmpty()) {
            U.toast(this, "先写一句");
            return;
        }
        if (!Account.loggedIn()) {
            U.toast(this, "登录后才能评论");
            startActivity(new Intent(this, LoginActivity.class));
            return;
        }
        cmtInput.setText("");
        Comments.momentCommentAdd(moment.id, text, new Comments.CommentCb() {
            @Override public void ok(Comments.MomentComment c) {
                moment.commentCount++;
                paintActs();
                loadComments();
            }

            @Override public void fail(String message) {
                cmtInput.setText(text);
                U.toast(MomentDetailActivity.this, "发送失败：" + message);
            }
        });
    }

    private static String when(long ts) {
        if (ts <= 0) return "";
        long d = (System.currentTimeMillis() - ts) / 1000;
        if (d < 60) return "刚刚";
        if (d < 3600) return (d / 60) + " 分钟前";
        if (d < 86400) return (d / 3600) + " 小时前";
        if (d < 2592000) return (d / 86400) + " 天前";
        return U.DATE.format(new java.util.Date(ts)).substring(0, 10);
    }
}
