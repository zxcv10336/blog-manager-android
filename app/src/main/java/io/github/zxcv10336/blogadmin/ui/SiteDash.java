package io.github.zxcv10336.blogadmin.ui;


import io.github.zxcv10336.blogadmin.BuildConfig;
import io.github.zxcv10336.blogadmin.Work;
import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import io.github.zxcv10336.blogadmin.Backends;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;

/**
 * 各套后端的仪表盘卡片：CloudBase 的套餐与资源点、Supabase 的流量与评论数量、
 * abacus 的浏览量，各读各的接口，一张一张摊开。
 * 原来挂在「站点设置」最上面，现在整块搬进「后端与仪表盘」，站点设置只留选项。
 */
public class SiteDash {

    /** 卡片要能切换后端、长按改地址，动作交回宿主页面处理。 */
    public interface Actions {
        void onTap(Backends.B b);
        void onEdit(Backends.B b);
        /** 改完地址、校准完到期日之后整页重画。 */
        void onReload();
    }

    private final Activity ctx;
    private final Actions actions;
    private LinearLayout host;

    public SiteDash(Activity ctx, Actions actions) {
        this.ctx = ctx;
        this.actions = actions;
    }

    /** 把整套仪表盘画进指定容器，调用方负责清空与滚动。 */
    public void render(LinearLayout container) {
        this.host = container;
        addServiceCards();
    }

    /** 「站点设置」最上面的云服务状态：按当前在用的后端，换成一整套对应的仪表盘。 */
    private TextView servicePill;
    private LinearLayout usageBox;
    private TextView serviceGo;

    /**
     * 每套后端一张卡，各读各的数据。以前只画「当前在用」那一套，
     * 切后端时数字会跟着换皮，看着像同一份统计，这里彻底分开。
     */
    private void addServiceCards() {
        java.util.List<io.github.zxcv10336.blogadmin.Backends.B> all =
                io.github.zxcv10336.blogadmin.Backends.list(ctx);
        io.github.zxcv10336.blogadmin.Backends.B act =
                io.github.zxcv10336.blogadmin.Backends.active(ctx);

        TextView head = new TextView(ctx);
        head.setText("各后端仪表盘明细");
        head.setTextSize(11f);
        head.setLetterSpacing(0.14f);
        head.setTypeface(head.getTypeface(), android.graphics.Typeface.BOLD);
        head.setTextColor(Skin.inkFaint(ctx));
        head.setPadding(dp(4), 0, dp(4), dp(2));
        host.addView(head);

        TextView tip = new TextView(ctx);
        tip.setText("每张卡只读自己那套后端的接口，数字不合并、不互相顶替；"
                + "哪套没登录就只显示它自己的公开用量。");
        tip.setTextSize(10.5f);
        tip.setTextColor(Skin.inkFaint(ctx));
        tip.setPadding(dp(4), 0, dp(4), dp(12));
        host.addView(tip);

        String fb = io.github.zxcv10336.blogadmin.Comments.fallbackNote();
        if (fb != null && !fb.isEmpty()) {
            TextView warn = new TextView(ctx);
            warn.setText(fb);
            warn.setTextSize(10.5f);
            warn.setTextColor(Skin.warn(ctx));
            warn.setPadding(dp(4), 0, dp(4), dp(12));
            host.addView(warn);
        }

        int shown = 0;
        for (io.github.zxcv10336.blogadmin.Backends.B b : all) {
            if (!b.configured()) continue;
            if ("cloudbase".equals(b.id)) addCloudBaseCard(b);
            else addEdgeCard(b);
            shown++;
        }
        if (shown == 0) {
            TextView none = new TextView(ctx);
            none.setText("还没有可用后端，先在上面填地址。");
            none.setTextSize(12f);
            none.setTextColor(Skin.inkSoft(ctx));
            none.setPadding(dp(4), 0, dp(4), dp(14));
            host.addView(none);
        }
    }

    /** 非 CloudBase 的后端（Supabase / Worker / 计数器）：地址、承载业务、实时响应。 */
    private void addEdgeCard(io.github.zxcv10336.blogadmin.Backends.B b) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        card.setPadding(dp(18), dp(16), dp(18), dp(16));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(14);
        host.addView(card, cardLp);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        final boolean inUse = io.github.zxcv10336.blogadmin.Backends.active(ctx) != null
                && b.id.equals(io.github.zxcv10336.blogadmin.Backends.active(ctx).id);
        TextView name = new TextView(ctx);
        name.setText(titleOfBackend(b) + (inUse ? " · 在用" : " · 备用"));
        name.setTextSize(12f);
        name.setTextColor(inUse ? Skin.brand(ctx) : Skin.inkSoft(ctx));
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView pill = new TextView(ctx);
        pill.setText("正在探测…");
        pill.setTextSize(11f);
        pill.setTextColor(Skin.inkSoft(ctx));
        android.graphics.drawable.GradientDrawable pillBg =
                new android.graphics.drawable.GradientDrawable();
        pillBg.setCornerRadius(dp(99));
        pillBg.setColor(0x1497A3B8);
        pill.setBackground(pillBg);
        pill.setPadding(dp(9), dp(3), dp(9), dp(3));
        head.addView(pill);

        TextView switchBtn = new TextView(ctx);
        switchBtn.setText("切换 ›");
        switchBtn.setTextSize(11f);
        switchBtn.setTextColor(Skin.brand(ctx));
        switchBtn.setPadding(dp(10), dp(2), 0, dp(2));
        switchBtn.setOnClickListener(v -> {
            if (actions != null) actions.onTap(b);
        });
        head.addView(switchBtn);
        card.addView(head);

        TextView big = new TextView(ctx);
        big.setText("—");
        big.setTextColor(Skin.ink(ctx));
        big.setTextSize(26f);
        big.setPadding(0, dp(10), 0, 0);
        card.addView(big);

        TextView sub = new TextView(ctx);
        sub.setText(b.configured() ? hostOf(b.url) : "还没填地址 · 点下面「填地址」");
        sub.setTextSize(11.5f);
        sub.setTextColor(Skin.inkSoft(ctx));
        sub.setPadding(0, dp(4), 0, 0);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        card.addView(sub);

        LinearLayout duties = new LinearLayout(ctx);
        duties.setOrientation(LinearLayout.VERTICAL);
        duties.setPadding(0, dp(12), 0, 0);
        card.addView(duties);

        // 和腾讯云那张卡一样，给足明细：指标先占位，网络回来再填
        final LinearLayout statTotal = new LinearLayout(ctx);
        statTotal.setOrientation(LinearLayout.VERTICAL);
        addKv(statTotal, "评论总数", "…");
        addKv(statTotal, "今日新增", "…");
        addKv(statTotal, "注册账号", "…");
        addKv(statTotal, "匿名读者", "…");
        addKv(statTotal, "覆盖页面", "…");
        addKv(statTotal, "置顶评论", "…");
        card.addView(statTotal);

        final LinearLayout statExtra = new LinearLayout(ctx);
        statExtra.setOrientation(LinearLayout.VERTICAL);
        card.addView(statExtra);
        for (String d : dutiesOf(b)) addKv(statExtra, d, "");

        LinearLayout acts = new LinearLayout(ctx);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.setPadding(0, dp(12), 0, 0);

        TextView again = new TextView(ctx);
        again.setText("重新探测 ›");
        again.setTextSize(13f);
        again.setTextColor(Skin.brandDeep(ctx));
        again.setPadding(0, dp(4), dp(16), dp(4));
        acts.addView(again);

        TextView edit = new TextView(ctx);
        edit.setText(b.configured() ? "改地址 ›" : "填地址 ›");
        edit.setTextSize(13f);
        edit.setTextColor(Skin.brand(ctx));
        edit.setPadding(0, dp(4), 0, dp(4));
        acts.addView(edit);
        card.addView(acts);

        Runnable probe = () -> {
            if (ctx.isFinishing()) return;
            pill.setText("正在探测…");
            pill.setTextColor(Skin.inkSoft(ctx));
            pillBg.setColor(0x1497A3B8);
            long t0 = System.currentTimeMillis();
            io.github.zxcv10336.blogadmin.Backends.probeOne(ctx, b, () -> {
                if (ctx.isFinishing()) return;
                long ms = Math.max(1, System.currentTimeMillis() - t0);
                int tone;
                String text;
                switch (b.status) {
                    case io.github.zxcv10336.blogadmin.Backends.OK:
                        tone = Skin.ok(ctx);
                        text = "运行正常";
                        big.setText(ms + " ms");
                        big.setTextColor(Skin.ink(ctx));
                        break;
                    case io.github.zxcv10336.blogadmin.Backends.DOWN:
                        tone = Skin.bad(ctx);
                        text = "连不上";
                        big.setText("连不上");
                        big.setTextColor(Skin.bad(ctx));
                        break;
                    case io.github.zxcv10336.blogadmin.Backends.EMPTY:
                        tone = Skin.inkFaint(ctx);
                        text = "未配置";
                        big.setText("未配置");
                        big.setTextColor(Skin.inkFaint(ctx));
                        break;
                    default:
                        tone = Skin.warn(ctx);
                        text = "状态未知";
                        break;
                }
                pill.setText(text);
                pill.setTextColor(tone);
                pillBg.setColor((tone & 0x00FFFFFF) | 0x22000000);
                if (b.status == io.github.zxcv10336.blogadmin.Backends.OK) {
                    sub.setText(hostOf(b.url) + " · 响应 " + ms + " ms");
                    loadStats(b, statTotal, statExtra);
                } else if (b.status == io.github.zxcv10336.blogadmin.Backends.DOWN) {
                    loadStats(b, statTotal, statExtra);
                }
            });
        };

        again.setOnClickListener(v -> probe.run());
        edit.setOnClickListener(v -> editUrl(b, probe));
        card.setOnClickListener(v -> {
            if (actions != null) actions.onTap(b);
        });
        card.setOnLongClickListener(v -> {
            if (actions != null) actions.onEdit(b);
            return true;
        });

        probe.run();
    }

    /**
     * 每张卡只跟自己的后端说话：Supabase 的流量、CloudBase 的套餐、abacus 的浏览量
     * 各读各的，不经过「当前在用 → 备用」的自动换，避免一套停了把另一套的数字顶上来。
     */
    private void loadStats(io.github.zxcv10336.blogadmin.Backends.B b,
                           LinearLayout total, LinearLayout extra) {
        final boolean inUse = b != null
                && io.github.zxcv10336.blogadmin.Backends.active(ctx) != null
                && b.id.equals(io.github.zxcv10336.blogadmin.Backends.active(ctx).id);
        final String own = "本卡数据只来自 " + titleOfBackend(b) + "，与其它后端不相通。";
        Work.io(() -> {
            String[][] rows = null;
            String note = own;
            try {
                if ("abacus".equals(b.id)) {
                    long views = abacusTotal(b.url);
                    rows = new String[][]{
                            {"全站浏览量", views < 0 ? "—" : String.valueOf(views)},
                            {"服务地址", hostOf(b.url)},
                            {"命名空间", "zxcv10336"},
                            {"计数键", "blog-<分类>-<文章>，另有 site-total"},
                            {"预计使用", "免费无上限，长期可用"},
                    };
                    note = own + " 公共无服务器计数器，只存浏览量，不碰账号与评论。";
                } else if ("worker".equals(b.id)) {
                    rows = new String[][]{
                            {"接口路径", "/comments（POST，JSON 体带 action）"},
                            {"承载业务", "评论、浏览量"},
                            {"账号体系", "不支持 · 账号请在 Supabase 上"},
                            {"额度", "免费 10 万次/天，超额当天限流"},
                            {"预计使用", "每天重置、不累计，长期可用"},
                    };
                    note = own + (b.configured() ? " 已填地址，可直接切过去用。" : " 还没填地址。");
                } else {
                    long usedBytes = -1;
                    long limitBytes = 5L * 1024 * 1024 * 1024;
                    long todayBytes = -1;
                    long avgBytes = -1;
                    int etaDays = -1;
                    long etaAt = 0;
                    int dayCount = 0;
                    long lastAt = 0;
                    int pauseInDays = -1;
                    int calls = -1;
                    String month = "";
                    String flowErr = "";
                    try {
                        org.json.JSONObject u = io.github.zxcv10336.blogadmin.Comments.usageOf(b);
                        org.json.JSONObject ud = u.optJSONObject("data");
                        if (ud != null) {
                            usedBytes = ud.optLong("bytes", 0);
                            limitBytes = ud.optLong("limit", limitBytes);
                            todayBytes = ud.optLong("today", -1);
                            avgBytes = ud.optLong("avgBytes", -1);
                            etaDays = ud.optInt("etaDays", -1);
                            etaAt = ud.optLong("etaAt", 0);
                            dayCount = ud.optInt("dayCount", 0);
                            lastAt = ud.optLong("lastAt", 0);
                            pauseInDays = ud.optInt("pauseInDays", -1);
                            calls = ud.optInt("calls", 0);
                            month = ud.optString("month", "");
                        }
                    } catch (Throwable e) {
                        flowErr = shortErr(e);
                    }

                    org.json.JSONObject d = null;
                    String statErr = "";
                    if (!inUse) {
                        statErr = "这套不是当前在用的后端，App 的登录会话只属于当前那套，"
                                + "所以这里不读评论与账号明细，避免把别家的数字画上来。";
                    } else {
                        try {
                            d = io.github.zxcv10336.blogadmin.Comments.statsOf(b)
                                    .optJSONObject("data");
                        } catch (Throwable e) {
                            statErr = "评论统计读取失败：" + shortErr(e);
                        }
                    }

                    StringBuilder top = new StringBuilder();
                    if (d != null) {
                        org.json.JSONArray pages = d.optJSONArray("topPages");
                        if (pages != null) {
                            for (int i = 0; i < pages.length() && i < 3; i++) {
                                org.json.JSONObject o = pages.optJSONObject(i);
                                if (o == null) continue;
                                if (top.length() > 0) top.append(" · ");
                                top.append(shortPage(o.optString("key"))).append(" ")
                                        .append(o.optInt("count"));
                            }
                        }
                    }
                    String flow = usedBytes < 0 ? "—"
                            : size(usedBytes) + " / " + size(limitBytes);
                    String left = usedBytes < 0 ? "—"
                            : size(Math.max(0, limitBytes - usedBytes));
                    String callsText = calls < 0 ? "—" : (calls + " / 50 万次");
                    rows = new String[][]{
                            {"评论总数", d == null ? "—" : String.valueOf(d.optInt("total"))},
                            {"今日新增", d == null ? "—" : String.valueOf(d.optInt("today"))},
                            {"注册账号", d == null ? "—" : String.valueOf(d.optInt("accounts"))},
                            {"匿名读者", d == null ? "—" : String.valueOf(d.optInt("anonPeople"))},
                            {"覆盖页面", d == null ? "—" : String.valueOf(d.optInt("pages"))},
                            {"置顶评论", d == null ? "—" : String.valueOf(d.optInt("pinned"))},
                            {"热门页面", d == null || top.length() == 0 ? "—" : top.toString()},
                            {"本月流量", flow},
                            {"剩余流量", left},
                            {"今日流量", todayBytes < 0 ? "—" : size(todayBytes)},
                            {"日均流量", avgBytes <= 0 ? "攒数据中" : size(avgBytes)},
                            {"预计可用", etaText(etaDays, etaAt, dayCount)},
                            {"最近请求", lastAt <= 0 ? "—"
                                    : new java.text.SimpleDateFormat("MM-dd HH:mm",
                                    java.util.Locale.CHINA).format(new java.util.Date(lastAt))},
                            {"空闲暂停", pauseInDays < 0 ? "—"
                                    : (pauseInDays <= 0
                                    ? "已满 7 天没请求，可能被暂停"
                                    : "还能闲 " + pauseInDays + " 天（免费项目 7 天无请求会暂停）")},
                            {"本月请求", callsText},
                    };
                    StringBuilder sb = new StringBuilder(own);
                    if ("supabase".equals(b.id)) {
                        sb.append(" Supabase 免费额度：出站 5GB/月、数据库 500MB、"
                                + "文件 1GB、函数 50 万次/月。");
                    }
                    if (!flowErr.isEmpty()) sb.append(" 流量读取失败：").append(flowErr).append("。");
                    if (!statErr.isEmpty()) sb.append(" ").append(statErr);
                    if (dayCount <= 1) {
                        sb.append(" 按天流量从 v1.45.5 开始记，之前的只计入本月总量；"
                                + "满两天后给出预计用完时间。");
                    }
                    if (!month.isEmpty()) sb.append(" 流量统计月份：").append(month).append("。");
                    note = sb.toString();
                }
            } catch (Throwable e) {
                note = own + " 统计拉不到：" + shortErr(e);
            }
            final String[][] out = rows;
            final String tip = note;
            ctx.runOnUiThread(() -> {
                if (ctx.isFinishing() || total == null) return;
                if (out != null) fillKv(total, out);
                if (tip != null && extra != null) {
                    extra.removeAllViews();
                    addKv(extra, "说明", tip);
                }
            });
        }, "backend-stats");
    }

    /**
     * 预计使用时间：额度按月重置，所以先看能不能撑到月底；
     * 攒不满两天就先说数据不够，别拿一条请求的量算出几万年。
     */
    private static String etaText(int etaDays, long etaAt, int dayCount) {
        if (dayCount < 2) return "数据还不够（满 2 天后给预计）";
        if (etaDays < 0) return "按当前用量，额度用不完";
        java.util.Calendar end = java.util.Calendar.getInstance();
        int leftDays = end.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
                - end.get(java.util.Calendar.DAY_OF_MONTH) + 1;
        if (etaDays >= leftDays) return "够用到月底（额度每月重置）";
        if (etaDays == 0) return "今天可能见底";
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("MM-dd", java.util.Locale.CHINA);
        return etaDays + " 天（约 " + f.format(new java.util.Date(etaAt)) + " 用完）";
    }

    /** 字节换成人话：<1MB 给 KB，其余给 MB/GB。 */
    private static String size(long bytes) {
        if (bytes < 0) return "—";
        if (bytes < 1024) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return String.format(java.util.Locale.CHINA, "%.0f KB", kb);
        double mb = kb / 1024.0;
        if (mb < 1024) return String.format(java.util.Locale.CHINA, "%.1f MB", mb);
        return String.format(java.util.Locale.CHINA, "%.2f GB", mb / 1024.0);
    }

    private static String shortPage(String key) {
        if (key == null) return "";
        String k = key;
        int i = k.indexOf("blog/");
        if (i >= 0) k = k.substring(i + 5);
        if (k.endsWith("/")) k = k.substring(0, k.length() - 1);
        return k.isEmpty() ? "首页" : k;
    }

    private static String shortErr(Throwable e) {
        String m = e == null ? "" : String.valueOf(e.getMessage());
        if (m.length() > 40) m = m.substring(0, 40) + "…";
        return m.isEmpty() ? "网络异常" : m;
    }

    private void fillKv(LinearLayout host, String[][] rows) {
        host.removeAllViews();
        for (String[] r : rows) addKv(host, r[0], r[1]);
    }

    /** abacus：GET /get/zxcv10336/site-total，拿全站累计浏览量。 */
    private long abacusTotal(String base) {
        try {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                    new java.net.URL(base + "/get/zxcv10336/site-total").openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", "Yunshangyi-BlogAdmin");
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[512];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            org.json.JSONObject o = new org.json.JSONObject(bos.toString("UTF-8"));
            return o.optLong("value", -1);
        } catch (Throwable e) {
            return -1;
        }
    }

    /** 一行左标题右数值，CloudBase 的用量明细和别的后端共用同一套排法。 */
    private void addKv(LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(5), 0, 0);

        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextSize(12f);
        l.setTextColor(Skin.inkSoft(ctx));
        row.addView(l, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView r = new TextView(ctx);
        r.setText(value);
        r.setTextSize(12f);
        r.setTextColor(Skin.ink(ctx));
        row.addView(r);

        parent.addView(row);
    }

    private String titleOfBackend(io.github.zxcv10336.blogadmin.Backends.B b) {
        if ("supabase".equals(b.id)) return "Supabase 后端";
        if ("worker".equals(b.id)) return "Cloudflare Worker";
        if ("abacus".equals(b.id)) return "abacus 计数器";
        return b.name == null || b.name.isEmpty() ? "自定义后端" : b.name;
    }

    private java.util.List<String> dutiesOf(io.github.zxcv10336.blogadmin.Backends.B b) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if ("abacus".equals(b.id)) {
            out.add("承载 · 全站与文章浏览量");
            out.add("说明 · 公共无服务器计数，不存任何账号数据");
        } else if ("worker".equals(b.id)) {
            out.add("承载 · 评论、浏览量");
            out.add("说明 · Cloudflare 免费额度，超额当天限流");
        } else {
            out.add("承载 · 评论、账号、私信、投稿、友链");
            out.add("说明 · Postgres 单表 docs，7 天无请求会自动休眠");
        }
        return out;
    }

    private static String hostOf(String url) {
        if (url == null || url.isEmpty()) return "";
        try {
            java.net.URL u = new java.net.URL(url);
            return u.getHost();
        } catch (Exception e) {
            return url;
        }
    }

    private void editUrl(io.github.zxcv10336.blogadmin.Backends.B b, Runnable after) {
        final android.widget.EditText input = new android.widget.EditText(ctx);
        input.setText(b.url);
        input.setHint("https://…/comments");
        input.setTextSize(13f);
        input.setSingleLine(true);
        input.setPadding(dp(14), dp(10), dp(14), dp(10));
        input.setBackgroundResource(R.drawable.bg_glass_field);
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(ctx)
                .setTitle("改后端地址")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("保存", (d, w) -> {
                    String url = input.getText().toString().trim();
                    java.util.List<io.github.zxcv10336.blogadmin.Backends.B> all =
                            io.github.zxcv10336.blogadmin.Backends.list(ctx);
                    for (io.github.zxcv10336.blogadmin.Backends.B it : all) {
                        if (it.id.equals(b.id)) it.url = url;
                    }
                    io.github.zxcv10336.blogadmin.Backends.save(ctx, all);
                    b.url = url;
                    if (actions != null) actions.onReload();
                })
                .show();
    }

    /** CloudBase 专用仪表盘：套餐、到期日、资源点用量、停服原因、续费入口。 */
    private void addCloudBaseCard(io.github.zxcv10336.blogadmin.Backends.B cbIn) {
        Prefs p = Prefs.get(ctx);
        long expire = p.planExpire();
        long start = p.planStart();
        long now = System.currentTimeMillis();
        long days = (expire - now) / 86400000L;

        int tone;
        String pillText;
        if (days < 0) {
            tone = Skin.bad(ctx);
            pillText = "已到期";
        } else if (days <= 30) {
            tone = Skin.warn(ctx);
            pillText = "续费窗口已开";
        } else {
            tone = Skin.ok(ctx);
            pillText = "运行正常";
        }

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        card.setPadding(dp(18), dp(16), dp(18), dp(14));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(14);
        host.addView(card, cardLp);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        final boolean inUseCb = io.github.zxcv10336.blogadmin.Backends.active(ctx) != null
                && "cloudbase".equals(io.github.zxcv10336.blogadmin.Backends.active(ctx).id);
        TextView name = new TextView(ctx);
        name.setText("CloudBase 云服务" + (inUseCb ? " · 在用" : " · 备用"));
        name.setTextSize(12f);
        name.setTextColor(Skin.inkSoft(ctx));
        head.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        servicePill = new TextView(ctx);
        servicePill.setText(pillText);
        servicePill.setTextSize(11f);
        servicePill.setTextColor(tone);
        android.graphics.drawable.GradientDrawable pillBg =
                new android.graphics.drawable.GradientDrawable();
        pillBg.setCornerRadius(dp(99));
        pillBg.setColor((tone & 0x00FFFFFF) | 0x22000000);
        servicePill.setBackground(pillBg);
        servicePill.setPadding(dp(9), dp(3), dp(9), dp(3));
        head.addView(servicePill);

        TextView more = new TextView(ctx);
        more.setText("切换使用 ›");
        more.setTextSize(11f);
        more.setTextColor(Skin.brand(ctx));
        more.setPadding(dp(10), dp(2), 0, dp(2));
        more.setOnClickListener(v -> {
            if (actions != null) actions.onTap(cbIn);
        });
        head.addView(more);
        card.addView(head);

        TextView big = new TextView(ctx);
        if (days < 0) {
            big.setText("已到期 · 进入 15 天隔离期");
            big.setTextColor(Skin.bad(ctx));
            big.setTextSize(18f);
        } else {
            big.setText("还剩 " + days + " 天");
            big.setTextColor(Skin.ink(ctx));
            big.setTextSize(26f);
        }
        big.setPadding(0, dp(10), 0, 0);
        card.addView(big);

        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA);
        TextView sub = new TextView(ctx);
        sub.setText(f.format(new java.util.Date(expire)) + " 到期 · 手动续费，每次 6 个月");
        sub.setTextSize(11.5f);
        sub.setTextColor(Skin.inkSoft(ctx));
        sub.setPadding(0, dp(4), 0, 0);
        sub.setOnLongClickListener(v -> {
            editExpire();
            return true;
        });
        card.addView(sub);

        android.widget.ProgressBar bar = new android.widget.ProgressBar(
                ctx, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        long total = Math.max(1, expire - start);
        long used = Math.min(total, Math.max(0, now - start));
        int pct = (int) (used * 1000 / total);
        bar.setProgress(days < 0 ? 1000 : pct);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(tone));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(6));
        barLp.topMargin = dp(14);
        card.addView(bar, barLp);

        // 资源点用量：先放上次缓存，网络回来了再刷一遍
        usageBox = new LinearLayout(ctx);
        usageBox.setOrientation(LinearLayout.VERTICAL);
        usageBox.setPadding(0, dp(16), 0, 0);
        card.addView(usageBox);
        fillUsage(io.github.zxcv10336.blogadmin.CloudStatus.cached(ctx), null);

        // 和别的后端一样，也把评论/账号这套数据摊开
        final LinearLayout statTotal = new LinearLayout(ctx);
        statTotal.setOrientation(LinearLayout.VERTICAL);
        statTotal.setPadding(0, dp(12), 0, 0);
        addKv(statTotal, "评论总数", "…");
        addKv(statTotal, "今日新增", "…");
        addKv(statTotal, "注册账号", "…");
        addKv(statTotal, "匿名读者", "…");
        addKv(statTotal, "覆盖页面", "…");
        addKv(statTotal, "置顶评论", "…");
        card.addView(statTotal);
        final LinearLayout statExtra = new LinearLayout(ctx);
        statExtra.setOrientation(LinearLayout.VERTICAL);
        card.addView(statExtra);
        loadStats(cbIn, statTotal, statExtra);

        LinearLayout acts = new LinearLayout(ctx);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.setPadding(0, dp(10), 0, 0);
        serviceGo = new TextView(ctx);
        serviceGo.setText("去控制台续费 ›");
        serviceGo.setTextSize(13f);
        serviceGo.setTextColor(Skin.brandDeep(ctx));
        serviceGo.setPadding(0, dp(4), 0, dp(4));
        serviceGo.setOnClickListener(v -> openConsole());
        acts.addView(serviceGo, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(acts);

        // 实时探一次后端：环境被停服时把它写在脸上，别还挂着「运行正常」
        io.github.zxcv10336.blogadmin.CloudStatus.refresh(ctx, (info, backend) -> {
            if (ctx.isFinishing()) return;
            paintPill(backend, info);
            fillUsage(info, backend);
        });
    }

    /** 状态标签：后端活着且没超额才算正常。 */
    private void paintPill(String backend, io.github.zxcv10336.blogadmin.CloudStatus.Info info) {
        if (servicePill == null) return;
        long days = (Prefs.get(ctx).planExpire() - System.currentTimeMillis()) / 86400000L;
        boolean suspended = stopped(backend, info);

        int tone;
        String text;
        if (days < 0) {
            tone = Skin.bad(ctx);
            text = "已到期";
        } else if (suspended) {
            tone = Skin.bad(ctx);
            text = "已停服 · 额度超限";
        } else if ("error".equals(backend)) {
            tone = Skin.warn(ctx);
            text = "后端异常";
        } else if ("down".equals(backend)) {
            tone = Skin.warn(ctx);
            text = "连不上后端";
        } else if (days <= 30) {
            tone = Skin.warn(ctx);
            text = "续费窗口已开";
        } else {
            tone = Skin.ok(ctx);
            text = "运行正常";
        }
        servicePill.setText(text);
        servicePill.setTextColor(tone);
        android.graphics.drawable.GradientDrawable bg =
                new android.graphics.drawable.GradientDrawable();
        bg.setCornerRadius(dp(99));
        bg.setColor((tone & 0x00FFFFFF) | 0x22000000);
        servicePill.setBackground(bg);

        if (serviceGo != null) {
            serviceGo.setText(suspended ? "去控制台升级套餐 ›" : "去控制台续费 ›");
        }
    }

    /** 资源点用量块：总额度、已用、分项，超了标红。 */
    private void fillUsage(io.github.zxcv10336.blogadmin.CloudStatus.Info info, String backend) {
        if (usageBox == null) return;
        usageBox.removeAllViews();

        boolean suspended = stopped(backend, info);

        TextView title = new TextView(ctx);
        title.setText("资源点用量");
        title.setTextSize(12f);
        title.setTextColor(Skin.inkSoft(ctx));
        usageBox.addView(title);

        if (info == null || !info.hasData()) {
            TextView none = new TextView(ctx);
            none.setText("还没拿到用量数据，联网后自动刷新");
            none.setTextSize(11.5f);
            none.setTextColor(Skin.inkFaint(ctx));
            none.setPadding(0, dp(6), 0, 0);
            usageBox.addView(none);
            return;
        }

        int tone = info.overQuota() ? Skin.bad(ctx) : Skin.ok(ctx);

        LinearLayout line = new LinearLayout(ctx);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(6), 0, 0);
        TextView num = new TextView(ctx);
        num.setText(fmt(info.used) + " / " + fmt(info.quota) + " 点");
        num.setTextSize(17f);
        num.setTextColor(tone);
        line.addView(num, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView cycle = new TextView(ctx);
        cycle.setText(info.cycleStart.isEmpty() ? "" : info.cycleStart.substring(5)
                + " ~ " + (info.cycleEnd.isEmpty() ? "" : info.cycleEnd.substring(5)));
        cycle.setTextSize(11f);
        cycle.setTextColor(Skin.inkFaint(ctx));
        line.addView(cycle);
        usageBox.addView(line);

        TextView sum = new TextView(ctx);
        sum.setText(info.overQuota()
                ? "已超 " + fmt(info.over) + " 点"
                : "还剩 " + fmt(Math.max(0, info.quota - info.used)) + " 点");
        sum.setTextSize(11f);
        sum.setTextColor(info.overQuota() ? Skin.bad(ctx) : Skin.inkFaint(ctx));
        sum.setPadding(0, dp(6), 0, 0);
        usageBox.addView(sum);

        addKv(usageBox, "预计可用", cloudbaseEta(info));

        for (io.github.zxcv10336.blogadmin.CloudStatus.Item it : info.items) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(7), 0, 0);
            TextView n = new TextView(ctx);
            n.setText(it.usage.isEmpty() ? it.name : it.name + " · " + it.usage);
            n.setTextSize(11.5f);
            n.setTextColor(Skin.inkSoft(ctx));
            n.setSingleLine(true);
            n.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(n, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView pts = new TextView(ctx);
            pts.setText(fmt(it.points) + " 点");
            pts.setTextSize(11.5f);
            pts.setTextColor(Skin.inkSoft(ctx));
            pts.setPadding(dp(10), 0, 0, 0);
            row.addView(pts);
            usageBox.addView(row);
        }

    }

    /**
     * CloudBase 资源点的预计使用：按本计费周期已经过掉的天数摊出日均消耗，
     * 再看剩下的点数能撑几天；撑得过周期结束就说够用。
     */
    private String cloudbaseEta(io.github.zxcv10336.blogadmin.CloudStatus.Info info) {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA);
        try {
            long now = System.currentTimeMillis();
            long cs = 0, ce = 0;
            if (info.cycleStart != null && !info.cycleStart.isEmpty()) {
                java.util.Date d = f.parse(info.cycleStart.substring(0, 10));
                if (d != null) cs = d.getTime();
            }
            if (info.cycleEnd != null && !info.cycleEnd.isEmpty()) {
                java.util.Date d = f.parse(info.cycleEnd.substring(0, 10));
                if (d != null) ce = d.getTime() + 86399999L;
            }
            double left = Math.max(0, info.quota - info.used);
            double elapsedDays = cs > 0 ? Math.max(1, (now - cs) / 86400000.0) : 0;
            double burn = elapsedDays > 0 ? info.used / elapsedDays : 0;
            if (burn <= 0 || info.quota <= 0) return "还在攒用量，满一天后给预计";
            double etaDays = left / burn;
            double cycleLeft = ce > now ? (ce - now) / 86400000.0 : 0;
            if (cycleLeft > 0 && etaDays >= cycleLeft) {
                return "够用到本周期结束（还有 " + (int) Math.ceil(cycleLeft) + " 天）";
            }
            if (etaDays < 1) return "今天可能就超";
            long at = now + (long) (etaDays * 86400000L);
            return (int) etaDays + " 天（约 "
                    + new java.text.SimpleDateFormat("MM-dd", java.util.Locale.CHINA)
                    .format(new java.util.Date(at)) + " 超额度）";
        } catch (Throwable e) {
            return "—";
        }
    }

    /**
     * 现在的结论以「真连一次后端」为准：探活回 ok 就说明环境在服务，
     * 哪怕站点上那份用量 JSON 还是旧的超额快照（没配密钥刷新时会停在那儿）。
     */
    private boolean stopped(String backend, io.github.zxcv10336.blogadmin.CloudStatus.Info info) {
        if ("ok".equals(backend)) return false;
        if ("off".equals(backend)) {
            return info != null && (info.overQuota() || "suspended".equals(info.state));
        }
        if ("suspended".equals(backend)) return true;
        if ("error".equals(backend) || "down".equals(backend)) return false;
        return info != null && ("suspended".equals(info.state) || info.overQuota());
    }

    /** 3307.31 -> 3307.3；3000.0 -> 3000 */
    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.05) return String.valueOf((long) Math.rint(v));
        return String.format(java.util.Locale.CHINA, "%.1f", v);
    }

    /**
     * 控制台地址不写死：环境 ID 就在后端域名里（blog-comments-xxxx-1302066905.ap-shanghai.app.tcloudbase.com
     * 的第一段去掉末尾的 "-<APPID>"）。没配后端、或者后端不是 CloudBase，就别给这个入口。
     */
    private void openConsole() {
        String envId = consoleEnvId();
        if (envId.isEmpty()) {
            Toast.makeText(ctx, "当前后端不是腾讯云 CloudBase，没有可打开的控制台", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            ctx.startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(
                    "https://tcb.cloud.tencent.com/dev?envId=" + envId + "#/env/package-usage/basic")));
        } catch (Exception e) {
            Toast.makeText(ctx, "没找到浏览器", Toast.LENGTH_SHORT).show();
        }
    }

    private static String consoleEnvId() {
        String api = BuildConfig.COMMENTS_API == null ? "" : BuildConfig.COMMENTS_API.trim();
        if (api.isEmpty()) return "";
        String host;
        try {
            host = android.net.Uri.parse(api).getHost();
        } catch (Exception e) {
            return "";
        }
        if (host == null || !host.endsWith(".app.tcloudbase.com")) return "";
        String first = host.substring(0, host.indexOf('.'));
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?)-\\d+$").matcher(first);
        return m.matches() ? m.group(1) : first;
    }

    /** 续费之后到期日变了，自己改一下，卡片和天数就跟着走。 */
    private void editExpire() {
        Prefs p = Prefs.get(ctx);
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA);
        AppDialog.prompt(ctx, "校准到期日", "填控制台里显示的到期日期", "2027-06-14",
                f.format(new java.util.Date(p.planExpire())), (dialog, text) -> {
                    try {
                        java.util.Date d = f.parse(text.trim());
                        if (d == null) throw new Exception();
                        p.setPlanExpire(d.getTime() + 86399999L);
                        dialog.dismiss();
                        if (actions != null) actions.onReload();
                    } catch (Exception e) {
                        Toast.makeText(ctx, "日期格式要像 2027-06-14", Toast.LENGTH_SHORT).show();
                    }
                });
    }
    private int dp(float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
