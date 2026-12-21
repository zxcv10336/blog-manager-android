package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 使用手册：从进软件到发文章、发说说、投稿审稿、网页端加友链，
 * 分门别类列在一页里。第一次打开软件自动弹出一次，之后从「我的 → 须知」随时翻。
 */
public class ManualActivity extends BaseActivity {

    public static final String EXTRA_FIRST = "first";

    public static void open(Context ctx, boolean first) {
        Intent i = new Intent(ctx, ManualActivity.class);
        i.putExtra(EXTRA_FIRST, first);
        ctx.startActivity(i);
    }

    /* ---------------- 内容：一条一条写清楚「在哪做、怎么做、做完什么样」 ---------------- */

    static final class Item {
        final String head;
        final String body;

        Item(String head, String body) {
            this.head = head;
            this.body = body;
        }
    }

    static final class Sec {
        final String name;
        final Item[] items;

        Sec(String name, Item... items) {
            this.name = name;
            this.items = items;
        }
    }

    private static final Sec[] SECTIONS = new Sec[]{

            new Sec("第一次打开",
                    new Item("界面怎么分层",
                            "顶部一条是自己的头像、昵称和站点；首页横着三段「文章 / 精选 / 动态」，点哪段换哪段内容；"
                                    + "最底下三格是「文章 / 消息 / 我的」。返回键只会退一层，不会一次退到底。"),
                    new Item("先登录（这是关键一步）",
                            "点右上角「登录」，用博客注册过的账号进去；没有账号就在同一个弹窗里点「注册」，填昵称、邮箱、"
                                    + "密码（至少 6 位）。登录后评论、私信、发说说才带你的名字；不登录也能看文章、"
                                    + "留一条匿名评论。"),
                    new Item("身份决定你能看到哪些入口",
                            "博主（头像右下金色★）能看全部管理项；编辑（紫色★）能写文章、审稿、删评论；"
                                    + "读者只能发说说、投稿、评论。博主在「我的」里可以切到读者视角看一遍，权限不会因此丢。"),
                    new Item("三份须知",
                            "第一次以某个身份进来，会弹「告博主书 / 告编辑书 / 告读者书」，看完点「我知道了」。"
                                    + "以后在「我的 → 须知」里随时重看，也能转给别人。")),

            new Sec("看推荐与文章",
                    new Item("精选就是本站的推荐位",
                            "首页顶部点「精选」，列出的是博主标过「推荐到首页」的文章，按推荐顺序排。这一页只用来读，"
                                    + "右下角不会出现发布按钮。"),
                    new Item("按文集筛文章",
                            "顶部「文章」是全部文章，上方一排胶囊是文集（分类）。点一个只看那一类，点「全部」回来；"
                                    + "下拉可以刷新，网络不稳时会先用上次的缓存顶着。"),
                    new Item("读一篇文章",
                            "点卡片进阅读页，正文里的图片、代码块、附件、音频都能直接用；滑到底就是这篇文章的评论区。"
                                    + "在文章卡片上长按，可以复制链接或用浏览器打开。"),
                    new Item("动态流",
                            "顶部「动态」是大家发的说说，卡片底部四个按钮：赞、评论、收藏、转发。点卡片空白处进详情，"
                                    + "那里能看完整正文和评论。")),

            new Sec("收藏与下载",
                    new Item("接着读",
                            "读过的文章会记住位置，顶栏的胶囊会显示「接着读 · 时间」，点它直接回到上次那篇，不用重新找。"),
                    new Item("收藏文章",
                            "在网页端文章页点「收藏」，会进 /saved/ 收藏夹，可以按标题搜。注意它存在你自己浏览器里，"
                                    + "换设备、清缓存就没了，别当网盘用。"),
                    new Item("下载附件",
                            "正文里的附件点一下就下，进度、暂停、重试、打开都在「我的 → 下载管理」里，一个文件一条记录。"),
                    new Item("把配图存进相册",
                            "点一下配图进黑底大图，可左右翻页，底部「保存到相册」就是原图存进手机；第一次会问你要相册权限。"),
                    new Item("草稿不用自己记",
                            "写文章、写投稿时每隔一会儿自动存一次，标题栏会显示「草稿已自动保存 · 时间」。"
                                    + "误关页面也不会白写，重新进来接着上次的内容。")),

            new Sec("写文章",
                    new Item("什么时候才有「写文章」",
                            "要同时满足三条：你是博主或编辑、没开读者视角、已经填好仓库 Token。都满足时，文章页右下角才有这个按钮。"),
                    new Item("一篇文章要填哪些",
                            "标题、路径（slug 可以自动生成）、正文（Markdown）、封面、文集、标签。正文里插图片、"
                                    + "代码块、分割线都按 Markdown 写。"),
                    new Item("发布之后发生什么",
                            "内容直接提交到 GitHub 仓库，Actions 自动构建，1–2 分钟后线上就能看到；"
                                    + "进度可以到「部署」页看，构建失败那里会写原因。"),
                    new Item("改稿和撤下",
                            "在文章卡片上长按：「修改文章」改完保存，线上跟着更新；同一个菜单里还有推荐到首页、"
                                    + "复制链接、在浏览器打开、删除文章。")),

            new Sec("发说说",
                    new Item("入口",
                            "顶部切到「动态」，右下角就是「发说说」（登录后才出现）。800 字以内，最多 4 张图。"),
                    new Item("话题",
                            "点「#」打开话题面板，三列小胶囊点一个就插进正文；不想点也行，正文里直接打 #话题 会被自动认出来。"
                                    + "面板底部「＋自定义」能自己建话题，自己建的长按可以删掉。"),
                    new Item("插链接和引用文章",
                            "「插链接」贴上网址就行，省了 https 会自动补；发出去正文里是可点链接，下面跟一张长方形预览卡。"
                                    + "「引用文章」从本站文章里挑一篇，自动插入《标题》+ 链接，卡片会显示那篇文章的标题、简介和封面。"),
                    new Item("谁能看见",
                            "公开、仅好友（互相关注）、仅自己三选一。选了「仅自己」就只有你自己在主页能看到。"),
                    new Item("为什么发完看不见",
                            "说说提交后进审核队列，博主通过才会上线。结果会从消息里告诉你，不用一直刷新。")),

            new Sec("投稿与审稿",
                    new Item("读者怎么投稿",
                            "「我的 → 写稿投稿」，填标题、一句话简介（会显示在文章题记）、正文。可用 Markdown 的标题、列表、"
                                    + "代码块。全程不需要 GitHub 账号，稿子只进站内投稿箱。"),
                    new Item("写作工具怎么用",
                            "正文上方的工具条：一键排版（中文标点全角、中英之间留空、列表对齐）、生成目录、套模板。"
                                    + "底部实时显示字数、段数、标题数、预计阅读分钟，写完可以先点「预览」看效果。"),
                    new Item("投出去还能改吗",
                            "能。投过的稿在「我的投稿」里，可以撤回；撤回后改完点「重新提交审核」，会重新排到待审队列。"),
                    new Item("博主/编辑怎么审",
                            "「我的 → 站点管理 → 投稿审核」，通过就发布上线，不通过要写清原因，作者会在消息里收到结果。"
                                    + "读者账号、评论置顶删除也在「站点管理」里，按权限开放。")),

            new Sec("编辑与删除",
                    new Item("文章",
                            "长按文章卡片：推荐到首页 / 修改文章 / 在浏览器打开 / 复制链接 / 删除文章。"
                                    + "推荐和删除要博主或编辑权限。"),
                    new Item("说说",
                            "自己的说说在「我的主页」里删；博主和编辑在动态流里能直接删任何人的。读者看不到别人的删除按钮。"),
                    new Item("评论",
                            "博主、编辑可以置顶或删除某条评论，删除后不留记录；被删的人下次收到回复还能正常点进来。"),
                    new Item("读者账号",
                            "「站点管理 → 注册用户」里能看到全部注册账号，可以设为博主/编辑、拉黑、删除账号。"
                                    + "被删除的账号下次登录会提示账号不存在。")),

            new Sec("消息、通知与群聊",
                    new Item("消息页怎么摆",
                            "底部「消息」进去，最上面并排两张卡：一张「通知」，一张「我的群聊」；下面才是私信会话。"
                                    + "右上角不再挂着零散的小按钮，通知和群聊都走这两张卡。"),
                    new Item("通知卡",
                            "卡上直接写有几条、最新一条是谁说了什么，右边红色角标是未读数；没通知时写「评论、回复、点赞、关注、审核结果都在这」。"
                                    + "点进去是「全部通知」，按时间从新到旧排。"),
                    new Item("全部通知里能做什么",
                            "点一条自动走对地方：回复跳原文，关注跳对方主页，审核结果弹「通过 / 没通过」，有人投稿直接进审稿页。"
                                    + "点过的自己就消失；想一次清干净点右上角「全部已读」，底栏的消息角标会跟着归零。"),
                    new Item("我的群聊",
                            "副标题写「3 个群 · 2 条新消息」，没建过群就提示先建一个；点进去能新建群、拉人、进群聊。"
                                    + "「我的」页「我的主页」下面也留了一个同名入口。")),

            new Sec("私信与语音通话",
                    new Item("聊天底栏那排按钮",
                            "输入框下面一排：表情、图片、文件、位置、引用；右边还能直接打语音。"
                                    + "图片超过 600K 会提示先压一下，文件、位置照常发。"),
                    new Item("引用文章和说说",
                            "点「引用」，从自己的文章或说说里挑一条，发出去是一条带标题的卡片；"
                                    + "对方点卡片直接跳到原文，看不到内容就是这个链接已经失效或被删了。"),
                    new Item("语音通话",
                            "只有互关好友能打通。打出去以后等对方接，45 秒没人接会自动变成「未接通」并留一条通话记录。"),
                    new Item("退到后台也响（默认关）",
                            "「软件设置 → 通知与通话 → 后台收语音来电」默认是关的，通知栏里不会有任何常驻条目，"
                                    + "这种情况下只有 App 开着的时候才能接到电话。"
                                    + "把它打开才退到后台也能响铃 + 振动 + 弹来电通知，锁屏上能接、通知上能拒；"
                                    + "但系统规定这种后台待命必须挂一条通知栏常驻条目，所以打开后会出现「语音来电待命中」那一行，避不开。"),
                    new Item("来电没响怎么办",
                            "先确认上面那个开关是开着的；开着还漏接，就看系统是不是把这条常驻通知连同 App 一起清掉了（不少省电模式会清），"
                                    + "把 App 加进电池白名单就稳了。"),
                    new Item("首页胶囊来消息的动静",
                            "评论、私信、群聊、投稿、审稿进来时，顶部胶囊会鼓一下、圆点闪两下，同时响一声提示音、振一下；"
                                    + "人正看着 App 时通知栏那条不再重复出声。嫌吵就去「软件设置 → 通知与通话 → 胶囊提示音与振动」关掉，只留画面上的脉冲。")),

            new Sec("网页端",
                    new Item("后台登录",
                            "浏览器打开站点 /admin/，用和 App 同一套账号登录。博主和编辑看到的板块不一样，"
                                    + "读者进去只有个人信息和隐私设置。"),
                    new Item("在网页上写说说",
                            "打开 /moments/，底部就是发布框：能选话题、插链接、引用文章、选可见范围，和 App 里一样。"
                                    + "网页端发完同样要审核。"),
                    new Item("加友链",
                            "「/admin/ → 友链管理」，把一个网址贴进去，会自动抓站点名、简介和图标，确认就加上；"
                                    + "/links/ 页面立刻跟着变。删友链也在同一块。"),
                    new Item("审稿、评论、私信",
                            "「/admin/」里的投稿审核、评论管理、私信、注册用户，和 App 里是同一份数据，在哪边操作另一边都同步。"),
                    new Item("长文为什么只在 App 里写",
                            "写文章要往 GitHub 仓库提交，需要仓库 Token，所以只放在 App 里做。"
                                    + "网页端负责说说、审稿、友链和看站点数据。")),

            new Sec("退出与求助",
                    new Item("退出登录",
                            "「我的」头像区 →「退出登录」。退出后你的评论会变成匿名身份，本地草稿、下载记录都还在。"),
                    new Item("换账号",
                            "退出后换一个账号登录即可。说说、投稿、收藏、消息都按账号分开，不会混在一起。"),
                    new Item("后端连不上",
                            "「我的 → 站点设置 → 后端」，一套后端不通就切到另一套，也可以填自己的地址；"
                                    + "「软件设置 → 网络诊断」能看 DNS、证书和接口通不通，比干等有用。"),
                    new Item("更新与问题反馈",
                            "「软件设置 → 检查更新」只检查带后端的正式版本。真遇到问题，先翻「我的 → 须知」里的告博主书，"
                                    + "还解决不了就截图发过来。"))
    };

    private LinearLayout box;
    private LinearLayout chips;
    private String filter = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_manual);

        boolean first = getIntent().getBooleanExtra(EXTRA_FIRST, false);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        padTop(toolbar);
        padBottom(findViewById(R.id.mn_scroll));

        box = findViewById(R.id.mn_box);
        chips = findViewById(R.id.mn_chips);

        TextView lead = findViewById(R.id.mn_lead);
        if (first) {
            lead.setVisibility(View.VISIBLE);
            lead.setText("第一次用，建议顺着看完这几页：从进软件、看文章，到发说说、投稿、审稿，"
                    + "最后是网页端怎么加友链。之后随时可以在「我的 → 须知 → 使用手册」里翻。");
        }

        buildChips();
        render("");

        View dock = findViewById(R.id.mn_dock);
        if (first) {
            dock.setVisibility(View.VISIBLE);
            padBottom(dock);
            findViewById(R.id.mn_done).setOnClickListener(v -> finish());
        }
    }

    private void buildChips() {
        chips.addView(chip("全部", ""));
        for (Sec s : SECTIONS) chips.addView(chip(s.name, s.name));
    }

    private TextView chip(String label, String key) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(11.5f);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        t.setLayoutParams(lp);
        styleChip(t, key.equals(filter));
        t.setOnClickListener(v -> {
            filter = key;
            for (int i = 0; i < chips.getChildCount(); i++) {
                View c = chips.getChildAt(i);
                String k = i == 0 ? "" : SECTIONS[i - 1].name;
                styleChip((TextView) c, k.equals(filter));
            }
            render(filter);
            View sc = findViewById(R.id.mn_scroll);
            if (sc != null) sc.scrollTo(0, 0);
        });
        return t;
    }

    private void styleChip(TextView t, boolean on) {
        t.setBackgroundResource(on ? R.drawable.bg_pill_brand : R.drawable.bg_glass_field);
        t.setTextColor(getColor(on ? R.color.on_brand : R.color.ink_soft));
        t.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
    }

    private void render(String which) {
        if (box == null) return;
        box.removeAllViews();
        for (Sec s : SECTIONS) {
            if (!which.isEmpty() && !s.name.equals(which)) continue;
            box.addView(sectionCard(s));
        }
    }

    private View sectionCard(Sec s) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_card);
        card.setPadding(dp(15), dp(13), dp(15), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);

        TextView h = new TextView(this);
        h.setText(s.name);
        h.setTextSize(14.5f);
        h.setTextColor(getColor(R.color.ink));
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(h);

        for (Item it : s.items) {
            TextView head = new TextView(this);
            head.setText("· " + it.head);
            head.setTextSize(12.5f);
            head.setTextColor(getColor(R.color.ink));
            head.setTypeface(null, android.graphics.Typeface.BOLD);
            head.setPadding(0, dp(11), 0, 0);
            card.addView(head);

            TextView body = new TextView(this);
            body.setText(it.body);
            body.setTextSize(12f);
            body.setTextColor(getColor(R.color.ink_soft));
            body.setLineSpacing(dp(3), 1f);
            body.setPadding(0, dp(3), 0, 0);
            card.addView(body);
        }
        return card;
    }

    private int dp(int v) {
        return (int) (getResources().getDisplayMetrics().density * v);
    }
}
