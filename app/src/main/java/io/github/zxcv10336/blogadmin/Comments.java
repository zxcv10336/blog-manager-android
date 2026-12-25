package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * CloudBase 匿名评论客户端：站点和 App 共用同一套数据。
 * 访客只填昵称 + 邮箱，不需要 GitHub 登录；删除靠管理令牌。
 */
public final class Comments {

    /**
     * 评论 / 账号 / 私信后端地址。开源版不内置任何地址，
     * 必须在 local.properties 里填 blogadmin.comments.api 才会编译进包里。
     */
    public static final String API = BuildConfig.COMMENTS_API;

    /** 没配后端时统一拦在这里，避免请求打到一个空地址。 */
    public static boolean configured() {
        return !Backends.candidates(App.ctx()).isEmpty();
    }

    /** 仅编译进自用包；开源包里为空，管理接口直接拒绝。 */
    static final String ADMIN_TOKEN = BuildConfig.COMMENTS_TOKEN;

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    /**
     * 全 App 共用一条连接池：以前每次请求都可能新开 TLS 握手（Edge 在国内握手 1–2 秒），
     * 现在是 keep-alive 复用，连发几条私信也不会一条一条重新握手。
     */
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .connectionPool(new okhttp3.ConnectionPool(8, 5, java.util.concurrent.TimeUnit.MINUTES))
            .dispatcher(new okhttp3.Dispatcher(java.util.concurrent.Executors.newFixedThreadPool(8)))
            .build();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static class Item {
        public String id = "";
        public String page = "";
        public String name = "";
        public String email = "";
        public String content = "";
        public long createdAt;
        public boolean pinned;
        public String ip = "";
        public String city = "";
        public String region = "";
        public String country = "";
        public String ua = "";
        public String ref = "";
        public String tz = "";
        public String client = "";
        public String parentId = "";
        public String replyToName = "";
        public String uid = "";
        public String avatar = "";
        public boolean anon;

        public boolean isReply() { return parentId != null && !parentId.isEmpty(); }
    }

    public interface ListCb {
        void ok(List<Item> items);
        void fail(String message);
    }

    public interface OneCb {
        void ok(Item item);
        void fail(String message);
    }

    public interface DoneCb {
        void ok();
        void fail(String message);
    }

    private Comments() {}

    private static volatile String geoIp = "";
    private static volatile String geoCity = "";
    private static volatile String geoRegion = "";
    private static volatile String geoCountry = "";
    private static volatile long geoAt = 0L;

    /** 取一次公网 IP 与归属地，缓存 6 小时；多个免费来源依次兜底。 */
    public static void warmGeo() {
        if (System.currentTimeMillis() - geoAt < 6L * 3600 * 1000) return;
        new Thread(() -> {
            if (tryIpip()) return;
            if (tryVore()) return;
            tryIpapi();
        }, "geo-lookup").start();
    }

    private static String get(String url) throws Exception {
        Request req = new Request.Builder()
                .url(url)
                .header("User-Agent", deviceUa())
                .build();
        try (Response resp = CLIENT.newCall(req).execute()) {
            return resp.body() == null ? "" : resp.body().string();
        }
    }

    /** myip.ipip.net：国内直连稳定，返回 IP + 省市区。 */
    private static boolean tryIpip() {
        try {
            JSONObject j = new JSONObject(get("https://myip.ipip.net/json"));
            JSONObject d = j.optJSONObject("data");
            if (d == null) return false;
            String ip = d.optString("ip", "");
            if (ip.isEmpty()) return false;
            JSONArray loc = d.optJSONArray("location");
            geoIp = ip;
            geoCountry = loc != null && loc.length() > 0 ? loc.optString(0, "") : "";
            geoRegion = loc != null && loc.length() > 1 ? loc.optString(1, "") : "";
            geoCity = loc != null && loc.length() > 2 ? loc.optString(2, "") : "";
            geoAt = System.currentTimeMillis();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** api.vore.top：备用国内源，ip 在 ipinfo.text。 */
    private static boolean tryVore() {
        try {
            JSONObject j = new JSONObject(get("https://api.vore.top/api/IPdata"));
            JSONObject d = j.optJSONObject("ipdata");
            JSONObject info = j.optJSONObject("ipinfo");
            String ip = d == null ? "" : d.optString("ip", "");
            if (ip.isEmpty() && info != null) ip = info.optString("text", "");
            if (ip.isEmpty()) return false;
            geoIp = ip;
            geoRegion = d == null ? "" : d.optString("info1", "");
            geoCity = d == null ? "" : d.optString("info2", "");
            geoCountry = d == null ? "" : d.optString("info3", "");
            geoAt = System.currentTimeMillis();
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    /** ipapi.co：海外源，国内可能被 Cloudflare 拦，只作最后兜底。 */
    private static boolean tryIpapi() {
        try {
            JSONObject j = new JSONObject(get("https://ipapi.co/json/"));
            geoIp = j.optString("ip", "");
            geoCity = j.optString("city", "");
            geoRegion = j.optString("region", "");
            geoCountry = j.optString("country_name", "");
            geoAt = System.currentTimeMillis();
            return !geoIp.isEmpty();
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 当前设备的上报字段：IP、归属地、时区、UA、客户端，供登录/注册/评论复用。 */
    public static JSONObject geoJson() {
        JSONObject o = new JSONObject();
        try {
            if (!geoIp.isEmpty()) o.put("ip", geoIp);
            if (!geoCity.isEmpty()) o.put("city", geoCity);
            if (!geoRegion.isEmpty()) o.put("region", geoRegion);
            if (!geoCountry.isEmpty()) o.put("country", geoCountry);
            o.put("ua", deviceUa());
            String tz = "";
            try {
                tz = java.util.TimeZone.getDefault().getID();
            } catch (Throwable ignored) {
            }
            if (tz != null && !tz.isEmpty()) o.put("tz", tz);
            o.put("client", "android");
        } catch (Exception ignored) {
        }
        return o;
    }

    private static String deviceUa() {
        String v = "BlogAdmin/" + BuildConfig.VERSION_NAME;
        try {
            v += " (Android " + android.os.Build.VERSION.RELEASE + "; " + android.os.Build.MODEL + ")";
        } catch (Throwable ignored) {
        }
        return v;
    }

    /** 管理操作走登录账号；未登录时回退到自用包里编译的管理令牌。 */
    public static String authToken() {
        if (Account.loggedIn()) return Account.token();
        return ADMIN_TOKEN;
    }

    public static boolean hasAdmin() {
        // 单包里没有内置管理令牌，管理动作一律靠账号会话；读者视角下只读
        if (Prefs.get(App.ctx()).readerMode()) return false;
        return Account.canModerate();
    }

    /** 文章路径形如 /blog/novel-writer-android/，与站点 location.pathname 一致。 */
    public static String pageOf(String sourcePath, String permalink) {
        String p = normalizePage(permalink);
        if (p.isEmpty()) p = normalizePage(sourcePath);
        if (!p.isEmpty()) return p;
        return "/blog/";
    }

    /**
     * 统一成 /blog/xxx/ 这种路径。传入的可能是完整链接、带查询串的地址，
     * 或者是仓库里的 Markdown 路径，都要落到站点真实的 location.pathname。
     */
    static String normalizePage(String raw) {
        if (raw == null) return "";
        String p = raw.trim();
        if (p.isEmpty()) return "";
        if (p.startsWith("http://") || p.startsWith("https://")) {
            try {
                java.net.URI uri = java.net.URI.create(p);
                p = uri.getPath() == null ? "" : uri.getPath();
            } catch (Exception e) {
                int idx = p.indexOf('/', p.indexOf("//") + 2);
                p = idx > 0 ? p.substring(idx) : "";
            }
        }
        int q = p.indexOf('?');
        if (q >= 0) p = p.substring(0, q);
        int h = p.indexOf('#');
        if (h >= 0) p = p.substring(0, h);
        if (p.endsWith(".html")) p = p.substring(0, p.length() - 5);
        if (p.endsWith(".md")) p = p.substring(0, p.length() - 3);
        if (!p.startsWith("/")) {
            int slash = p.lastIndexOf('/');
            p = "/blog/" + (slash >= 0 ? p.substring(slash + 1) : p);
        }
        // 去掉重复斜杠，末尾补一个
        p = p.replaceAll("/{2,}", "/");
        if (!p.endsWith("/")) p = p + "/";
        return p;
    }

    public static void load(Context ctx, String page, ListCb cb) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject().put("action", "list").put("page", page);
                JSONObject res = call(body);
                JSONArray arr = res.optJSONArray("data");
                final List<Item> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) out.add(parse(arr.optJSONObject(i)));
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Throwable e) {
                final String message = e.getMessage() == null ? String.valueOf(e) : e.getMessage();
                MAIN.post(() -> cb.fail(message));
            }
        }, "comments-load").start();
    }

    public static void post(Context ctx, String page, String name, String email, String content, OneCb cb) {
        post(ctx, page, name, email, content, null, cb);
    }

    /** parentId 不为空时是回复某条评论，服务端会给对方发消息。 */
    public static void post(Context ctx, String page, String name, String email, String content,
                            String parentId, OneCb cb) {
        post(ctx, page, name, email, content, parentId, false, cb);
    }

    /** anon=true 表示匿名评论：只留昵称，不带账号身份。 */
    public static void post(Context ctx, String page, String name, String email, String content,
                            String parentId, boolean anon, OneCb cb) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "add")
                        .put("page", page)
                        .put("name", name)
                        .put("content", content);
                if (email != null && !email.isEmpty()) body.put("email", email);
                if (anon) body.put("anon", true);
                else if (Account.loggedIn()) body.put("token", Account.token());
                if (parentId != null && !parentId.isEmpty()) body.put("parentId", parentId);
                body.put("ip", geoIp).put("city", geoCity).put("region", geoRegion)
                        .put("country", geoCountry).put("geoSource", geoAt > 0 ? "ipapi" : "")
                        .put("ua", deviceUa())
                        .put("tz", java.util.TimeZone.getDefault().getID())
                        .put("client", "android");
                JSONObject res = call(body);
                final Item item = parse(res.optJSONObject("data"));
                MAIN.post(() -> cb.ok(item));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "comments-post").start();
    }

    public static void loadAll(ListCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("请先登录博主账号"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject().put("action", "all").put("token", auth);
                JSONObject res = call(body);
                JSONArray arr = res.optJSONArray("data");
                final List<Item> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) out.add(parse(arr.optJSONObject(i)));
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "comments-all").start();
    }

    public static void setPinned(String id, boolean pinned, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("请先登录博主账号"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "pin")
                        .put("token", auth)
                        .put("id", id)
                        .put("pinned", pinned);
                call(body);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "comments-pin").start();
    }

    public static void delete(String id, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("请先登录博主账号"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "delete")
                        .put("token", auth)
                        .put("id", id);
                call(body);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "comments-del").start();
    }

    /** 友链：只存网址，标题/简介/图标由服务端抓取后回填。 */
    public static class Friend {
        public String id = "";
        public String url = "";
        public String name = "";
        public String desc = "";
        public String avatar = "";
        public long createdAt = 0;
    }

    public static class User {
        public String uid = "";
        public String name = "";
        public String email = "";
        public String role = "user";
        public String avatar = "";
        public String bio = "";
        public int comments = 0;
        public long createdAt = 0;
        public long lastLoginAt = 0;
        public String regIp = "";
        public String regCity = "";
        public String regRegion = "";
        public String regCountry = "";
        public String regClient = "";
        public String lastIp = "";
        public String lastCity = "";
        public String lastRegion = "";
        public String lastCountry = "";
        public String lastClient = "";
        public boolean blocked = false;
        public String blockReason = "";
        /** 禁言到期，0 表示没禁言 */
        public long mutedUntil;

        public boolean isAdmin() { return "admin".equals(role); }
        public boolean isEditor() { return "editor".equals(role); }
        public boolean isStaff() { return isAdmin() || isEditor(); }
    }

    /** 读者名片：注册天数、简介、评论数。 */
    public static class Card {
        public String uid = "";
        public String name = "";
        public String avatar = "";
        public String bio = "";
        public String role = "user";
        public long createdAt;
        public int comments;
        /** 禁言到期时间戳，0 表示没禁言 */
        public long mutedUntil;
        public boolean isAdmin() { return "admin".equals(role); }
        public boolean isEditor() { return "editor".equals(role); }
    }

    public interface CardCb {
        void ok(Card card);
        void fail(String message);
    }

    /** 按 uid 或昵称取读者名片；查不到时 card 为 null。 */
    public static void card(String uid, String name, CardCb cb) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject().put("action", "card");
                if (uid != null && !uid.isEmpty()) body.put("uid", uid);
                if (name != null && !name.isEmpty()) body.put("name", name);
                JSONObject res = call(body);
                JSONObject o = res.optJSONObject("data");
                if (o == null) {
                    MAIN.post(() -> cb.ok(null));
                    return;
                }
                Card c = new Card();
                c.uid = o.optString("uid", "");
                c.name = o.optString("name", "");
                c.avatar = o.optString("avatar", "");
                c.bio = o.optString("bio", "");
                c.role = o.optString("role", "user");
                c.createdAt = o.optLong("createdAt", 0L);
                c.comments = o.optInt("comments", 0);
                c.mutedUntil = o.optLong("mutedUntil", 0L);
                MAIN.post(() -> cb.ok(c));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "card").start();
    }

    public static class Notice {
        public String id = "";
        public String kind = "comment";
        public String page = "";
        public String commentId = "";
        /** 说说 id / 投稿 id：点通知时用来跳到对应内容 */
        public String mid = "";
        public String submissionId = "";
        public String status = "";
        public String fromName = "";
        public String fromUid = "";
        public String excerpt = "";
        public long createdAt = 0;
        public boolean read = false;

        /** 一条通知在列表里怎么念：评论、回复、说说、点赞、审核结果、关注 */
        public String label() {
            String who = fromName == null || fromName.isEmpty() ? "有人" : fromName;
            switch (kind == null ? "" : kind) {
                case "reply": return who + " 回复了你的评论";
                case "comment": return who + " 评论了文章";
                case "momcomment": return who + " 评论了你的说说";
                case "momreply": return who + " 回复了你的说说评论";
                case "like": return who + " 赞了你的说说";
                case "fav": return who + " 收藏了你的说说";
                case "forward": return who + " 转发了你的说说";
                case "follow": return who + " 关注了你";
                case "review": return "published".equals(status) ? "投稿已通过审核" : "投稿被退回了";
                case "submit": return who + " 投稿给你";
                default: return who + " 有新消息";
            }
        }
    }

    public interface NoticesCb {
        void ok(List<Notice> items, int unread);
        void fail(String message);
    }

    /** 拉取自己的消息（回复 / 新评论），返回列表与未读数。 */

    /** 撤回：把自己的待审/被退回稿子收回，改成可编辑状态。 */
    public static void submitWithdraw(String id, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("未登录")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "submitwithdraw").put("token", auth).put("id", id));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "submit-withdraw").start();
    }

    /** 撤回改完重新提交：回到待审队列。 */
    public static void submitUpdate(String id, String title, String intro, String content, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("未登录")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "submitupdate")
                        .put("token", auth)
                        .put("id", id)
                        .put("title", title == null ? "" : title)
                        .put("intro", intro == null ? "" : intro)
                        .put("content", content == null ? "" : content));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "submit-update").start();
    }

    /** 说说撤回后改文字/删图重提：images 传保留下来的图片地址。 */
    public static void momentUpdate(String id, String text, java.util.List<String> images,
                                    java.util.List<String> newImageIds, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("未登录")); return; }
        new Thread(() -> {
            try {
                JSONArray arr = new JSONArray();
                for (String u : images) arr.put(u);
                JSONArray arr2 = new JSONArray();
                for (String u : newImageIds) arr2.put(u);
                call(new JSONObject()
                        .put("action", "submitupdate")
                        .put("token", auth)
                        .put("id", id)
                        .put("text", text == null ? "" : text)
                        .put("images", arr)
                        .put("imageIds", arr2));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-update").start();
    }

    // ---------- 站内投稿箱 ----------
    public static class Submit {
        public String id = "";
        public String uid = "";
        public String name = "";
        public String title = "";
        public String intro = "";
        public String content = "";
        public String status = "pending";
        public String reason = "";
        public String publishedPath = "";
        public long createdAt;
        public long reviewedAt;
        public String kind = "post";
        public String text = "";
        public java.util.List<String> images = new ArrayList<>();
        public long updatedAt;
        public long withdrawnAt;

        public boolean isMoment() { return "moment".equals(kind); }
    }

    public interface SubmitListCb {
        void ok(List<Submit> items);
        void fail(String message);
    }

    private static Submit parseSubmit(JSONObject o) {
        Submit s = new Submit();
        s.id = o.optString("id");
        s.uid = o.optString("uid");
        s.name = o.optString("name");
        s.title = o.optString("title");
        s.intro = o.optString("intro");
        s.content = o.optString("content");
        s.status = o.optString("status", "pending");
        s.reason = o.optString("reason");
        s.publishedPath = o.optString("publishedPath");
        s.kind = o.optString("kind", "post");
        s.text = o.optString("text", "");
        JSONArray imgs = o.optJSONArray("images");
        for (int i = 0; imgs != null && i < imgs.length(); i++) {
            String u = imgs.optString(i, "");
            if (!u.isEmpty()) s.images.add(u);
        }
        s.createdAt = o.optLong("createdAt");
        s.reviewedAt = o.optLong("reviewedAt");
        s.updatedAt = o.optLong("updatedAt");
        s.withdrawnAt = o.optLong("withdrawnAt");
        return s;
    }

    public static void submitSend(String title, String content, String intro, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("未登录")); return; }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject()
                        .put("action", "submitsend")
                        .put("token", auth)
                        .put("title", title)
                        .put("content", content)
                        .put("intro", intro));
                MAIN.post(cb::ok);
                if (res == null) return;
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "submit-send").start();
    }

    public static void submitList(SubmitListCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("未登录")); return; }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "submitlist").put("token", auth));
                JSONArray arr = res.optJSONArray("data");
                final List<Submit> out = new ArrayList<>();
                for (int i = 0; arr != null && i < arr.length(); i++) {
                    out.add(parseSubmit(arr.optJSONObject(i)));
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "submit-list").start();
    }

    public static void submitReview(String id, boolean approve, String reason, String path, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("没有管理权限")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "submitreview")
                        .put("token", auth)
                        .put("id", id)
                        .put("approve", approve)
                        .put("reason", reason == null ? "" : reason)
                        .put("path", path == null ? "" : path));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "submit-review").start();
    }

    public static void submitDelete(String id, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("未登录")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "submitdelete").put("token", auth).put("id", id));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "submit-delete").start();
    }

    public static void notices(NoticesCb cb) { notices(false, cb); }

    /** 上次同步拿到的未读数，给前台看守直接用。 */
    public static volatile int lastNoticeUnread = 0;
    public static volatile int lastThreadsUnread = 0;

    /** all=true 时连历史（已读）一起拉，App「我的 · 评论」用。 */
    public static void notices(boolean all, NoticesCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                final List<Notice> out = noticesSync(all);
                final int unread = lastNoticeUnread;
                MAIN.post(() -> cb.ok(out, unread));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "notices").start();
    }

    /** 同步版：前台看守、消息页、下拉刷新都走这一个实现，避免两套解析逻辑跑偏。 */
    public static List<Notice> noticesSync() throws Exception { return noticesSync(false); }

    public static List<Notice> noticesSync(boolean all) throws Exception {
        String auth = Account.token();
        if (auth.isEmpty()) throw new Exception("未登录");
        JSONObject q = new JSONObject().put("action", "notices").put("token", auth);
        if (all) q.put("all", true);
        JSONObject res = call(q);
        JSONObject data = res.optJSONObject("data");
        JSONArray arr = data == null ? null : data.optJSONArray("items");
        List<Notice> out = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Notice n = new Notice();
                n.id = o.optString("id", "");
                n.kind = o.optString("kind", "comment");
                n.page = o.optString("page", "");
                n.commentId = o.optString("commentId", "");
                n.mid = o.optString("mid", "");
                n.submissionId = o.optString("submissionId", "");
                n.status = o.optString("status", "");
                n.fromName = o.optString("fromName", "");
                n.fromUid = o.optString("fromUid", "");
                n.excerpt = o.optString("excerpt", "");
                n.createdAt = o.optLong("createdAt", 0L);
                n.read = o.optBoolean("read", false);
                out.add(n);
            }
        }
        int unread = data == null ? 0 : data.optInt("unread", 0);
        lastNoticeUnread = unread;
        saveNotices(out, unread);
        // 历史视图另存一份：已读的也要留着，通知页翻旧账靠它
        if (all) saveNoticesAll(out, unread);
        return out;
    }

    // ---------- 通知 / 会话列表的本地快照 ----------
    // 每次成功拉取就存一份，下次打开消息页先铺这份，网络回来再覆盖。

    public static final class Snap<T> {
        public List<T> items = new ArrayList<>();
        public int unread = 0;
        public long at = 0L;
    }

    public static Snap<Notice> cachedNotices() {
        return readNotices("notices", true);
    }

    /** 通知页铺底用：连已读的一起铺，历史不会因为「看过了」就消失。 */
    public static Snap<Notice> cachedNoticesAll() {
        return readNotices("notices_all", false);
    }

    private static Snap<Notice> readNotices(String key, boolean onlyUnread) {
        Snap<Notice> snap = new Snap<>();
        String raw = Cache.get(key);
        if (raw.isEmpty()) return snap;
        try {
            JSONObject j = new JSONObject(raw);
            snap.unread = j.optInt("u", 0);
            snap.at = j.optLong("t", 0L);
            JSONArray arr = j.optJSONArray("i");
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Notice n = new Notice();
                n.id = o.optString("id", "");
                n.kind = o.optString("k", "comment");
                n.page = o.optString("p", "");
                n.commentId = o.optString("c", "");
                n.mid = o.optString("m", "");
                n.submissionId = o.optString("s", "");
                n.status = o.optString("st", "");
                n.fromName = o.optString("fn", "");
                n.fromUid = o.optString("fu", "");
                n.excerpt = o.optString("e", "");
                n.createdAt = o.optLong("t2", 0L);
                n.read = o.optBoolean("r", false);
                if (n.id.isEmpty()) continue;
                if (onlyUnread && n.read) continue;
                snap.items.add(n);
            }
            if (onlyUnread) {
                // 旧版本可能把已读的一起存过：这里再按本地已读集合过一遍
                java.util.Set<String> gone = readGone();
                snap.items.removeIf(x -> gone.contains(x.id));
            } else {
                // 历史视图：本地记过的已读也算已读，数量对得上
                java.util.Set<String> gone = readGone();
                for (Notice x : snap.items) if (gone.contains(x.id)) x.read = true;
            }
            if (snap.unread > snap.items.size()) snap.unread = snap.items.size();
        } catch (Exception ignored) {
        }
        return snap;
    }

    /** 本地记下的「点过哪些通知」；拿不到就当空集，不让它打断流程。 */
    private static java.util.Set<String> readGone() {
        try {
            return Prefs.get(App.ctx()).readNotices();
        } catch (Throwable t) {
            return new java.util.HashSet<>();
        }
    }

    /**
     * 存通知快照。只存「还没点开的」：服务端标了已读的、本地记过点过的都剔掉。
     *
     * 快照是给界面开场铺底用的，如果连已读的一起存，冷启动先把已读的铺出来、
     * 网络回来之前就一直挂着，看起来就是「看过的通知不消失」。未读数同理，按剔完的算。
     */
    public static void saveNotices(List<Notice> items, int unread) {
        List<Notice> kept = new ArrayList<>();
        java.util.Set<String> gone = readGone();
        if (items != null) {
            for (Notice n : items) {
                if (n == null || n.id.isEmpty()) continue;
                if (n.read || gone.contains(n.id)) continue;
                kept.add(n);
            }
        }
        int unreadNow = Math.min(unread, kept.size());
        if (kept.isEmpty() && unreadNow > 0) unreadNow = 0;
        JSONArray arr = new JSONArray();
        for (Notice n : kept) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", n.id).put("k", n.kind).put("p", n.page).put("c", n.commentId)
                        .put("m", n.mid).put("s", n.submissionId).put("st", n.status)
                        .put("fn", n.fromName).put("fu", n.fromUid).put("e", n.excerpt)
                        .put("t2", n.createdAt).put("r", n.read);
            } catch (Exception ignored) {
            }
            arr.put(o);
        }
        JSONObject j = new JSONObject();
        try {
            j.put("u", unreadNow).put("t", System.currentTimeMillis()).put("i", arr);
        } catch (Exception ignored) {
        }
        Cache.put("notices", j.toString());
    }

    /**
     * 历史快照（含已读）。序列化结构和「只存未读」那份一样，只是不过滤：
     * 通知页要能翻到上周谁点过赞、哪条投稿过了审。
     */
    public static void saveNoticesAll(List<Notice> items, int unread) {
        JSONArray arr = new JSONArray();
        if (items != null) {
            for (Notice n : items) {
                if (n == null || n.id.isEmpty()) continue;
                JSONObject o = new JSONObject();
                try {
                    o.put("id", n.id).put("k", n.kind).put("p", n.page).put("c", n.commentId)
                            .put("m", n.mid).put("s", n.submissionId).put("st", n.status)
                            .put("fn", n.fromName).put("fu", n.fromUid).put("e", n.excerpt)
                            .put("t2", n.createdAt).put("r", n.read);
                } catch (Exception ignored) {
                }
                arr.put(o);
            }
        }
        JSONObject j = new JSONObject();
        try {
            j.put("u", unread).put("t", System.currentTimeMillis()).put("i", arr);
        } catch (Exception ignored) {
        }
        Cache.put("notices_all", j.toString());
    }

    public static Snap<DmConv> cachedConvs() {
        Snap<DmConv> snap = new Snap<>();
        String raw = Cache.get("convs");
        if (raw.isEmpty()) return snap;
        try {
            JSONObject j = new JSONObject(raw);
            snap.unread = j.optInt("u", 0);
            snap.at = j.optLong("t", 0L);
            JSONArray arr = j.optJSONArray("i");
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                DmConv c = new DmConv();
                c.uid = o.optString("uid", "");
                c.name = o.optString("n", "");
                c.avatar = o.optString("av", "");
                c.last = o.optString("l", "");
                c.at = o.optLong("t2", 0L);
                c.mine = o.optBoolean("me", false);
                c.unread = o.optInt("u2", 0);
                snap.items.add(c);
            }
        } catch (Exception ignored) {
        }
        return snap;
    }

    public static void saveConvs(List<DmConv> items, int unread) {
        JSONArray arr = new JSONArray();
        for (DmConv c : items) {
            JSONObject o = new JSONObject();
            try {
                o.put("uid", c.uid).put("n", c.name).put("av", c.avatar).put("l", c.last)
                        .put("t2", c.at).put("me", c.mine).put("u2", c.unread);
            } catch (Exception ignored) {
            }
            arr.put(o);
        }
        JSONObject j = new JSONObject();
        try {
            j.put("u", unread).put("t", System.currentTimeMillis()).put("i", arr);
        } catch (Exception ignored) {
        }
        Cache.put("convs", j.toString());
    }

    /** 我发出去的评论，用来在自己的「评论」页管理。 */
    public static void myComments(ListCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "mycomments").put("token", auth));
                JSONArray arr = res.optJSONArray("data");
                final List<Item> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) out.add(parse(arr.optJSONObject(i)));
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "my-comments").start();
    }

    /** 标一条已读；id 传空串表示全部标已读。 */
    public static void noticeRead(String id, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject().put("action", "readnotice").put("token", auth);
                if (id != null && !id.isEmpty()) body.put("id", id);
                call(body);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "notice-read").start();
    }

    // ---------------- 私信 ----------------
    public static class DmMsg {
        public String id = "";
        public String content = "";
        public long createdAt = 0L;
        public boolean mine;
        /** text / image / file / location */
        public String kind = "text";
        public String fileId = "";
        public String fileName = "";
        public long fileSize = 0L;
        public double lat = 0, lng = 0;
        public String place = "";
        /** 引用卡片：kind = ref 时有效，k 是 post / moment */
        public String refKind = "";
        public String refId = "";
        public String refTitle = "";
        public String refSummary = "";
        public String refCover = "";
        public String refUrl = "";
        public String refAuthor = "";
        public long refAt = 0L;
        /** 随引用一起写的那句话 */
        public String refText = "";
        /** 刚发出去、还没从服务器取回来的本地 data URL，用来立刻显示图片 */
        public String local = "";
        /** 已经画在列表里、还在往服务器送 */
        public boolean pending;
        /** 送失败了，气泡旁边标一句 */
        public boolean failed;
        /** 群消息带上发送者，群里要按人分气泡 */
        public String fromUid = "";
        public String fromName = "";
        /** 群系统消息（谁进群、谁改名）居中显示 */
        public boolean sys;
    }

    // ---------------- 群组：多人会话 ----------------
    public static class Group {
        public String gid = "";
        public String name = "";
        public String avatar = "";
        public String ownerUid = "";
        public String last = "";
        public String lastFrom = "";
        public String lastKind = "text";
        public int memberCount = 0;
        public int unread = 0;
        public boolean isOwner = false;
        public long at = 0L;
    }

    public static class GroupMember {
        public String uid = "";
        public String name = "";
        public String avatar = "";
        public String role = "user";
        public boolean owner = false;
    }

    public static class GroupInfo {
        public Group group = new Group();
        public final List<GroupMember> members = new ArrayList<>();
    }

    public interface GroupListCb {
        void ok(List<Group> groups, int unread);
        void fail(String message);
    }

    public interface GroupInfoCb {
        void ok(GroupInfo info);
        void fail(String message);
    }

    public interface GroupThreadCb {
        void ok(GroupInfo info, List<DmMsg> items);
        void fail(String message);
    }

    public interface GidCb {
        void ok(String gid);
        void fail(String message);
    }

    private static Group parseGroup(JSONObject o) {
        Group g = new Group();
        if (o == null) return g;
        g.gid = o.optString("gid", "");
        g.name = o.optString("name", "");
        g.avatar = o.optString("avatar", "");
        g.ownerUid = o.optString("ownerUid", "");
        g.last = o.optString("last", "");
        g.lastFrom = o.optString("lastFrom", "");
        g.lastKind = o.optString("lastKind", "text");
        g.memberCount = o.optInt("memberCount", 0);
        g.unread = o.optInt("unread", 0);
        g.isOwner = o.optBoolean("isOwner", false);
        g.at = o.optLong("at", 0L);
        return g;
    }

    private static GroupInfo parseGroupInfo(JSONObject o) {
        GroupInfo info = new GroupInfo();
        if (o == null) return info;
        info.group = parseGroup(o);
        if (info.group.gid.isEmpty()) info.group.gid = o.optString("gid", "");
        JSONArray arr = o.optJSONArray("members");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.optJSONObject(i);
                if (m == null) continue;
                GroupMember gm = new GroupMember();
                gm.uid = m.optString("uid", "");
                gm.name = m.optString("name", "");
                gm.avatar = m.optString("avatar", "");
                gm.role = m.optString("role", "user");
                gm.owner = m.optBoolean("owner", false);
                info.members.add(gm);
            }
        }
        return info;
    }

    /** 我加入的群，按最后一条消息时间倒序。 */
    public static void groupList(GroupListCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "grouplist").put("token", auth));
                JSONObject data = res.optJSONObject("data");
                JSONArray arr = data == null ? null : data.optJSONArray("items");
                final List<Group> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) out.add(parseGroup(arr.optJSONObject(i)));
                }
                final int unread = data == null ? 0 : data.optInt("unread", 0);
                MAIN.post(() -> cb.ok(out, unread));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-list").start();
    }

    /**
     * 同步版群列表：只给后台轮询线程用，返回 {未读总数, 群个数}。
     * 消息页那张群卡要跟着别人发来的群消息实时跳数字，不能等用户切页签才刷。
     */
    public static int[] groupListSync() throws Exception {
        String auth = Account.token();
        if (auth.isEmpty()) throw new Exception("未登录");
        JSONObject res = call(new JSONObject().put("action", "grouplist").put("token", auth));
        JSONObject data = res.optJSONObject("data");
        JSONArray arr = data == null ? null : data.optJSONArray("items");
        int unread = data == null ? 0 : data.optInt("unread", 0);
        int count = arr == null ? 0 : arr.length();
        return new int[]{unread, count};
    }

    /** 建群：自己 + uids。 */
    public static void groupCreate(String name, List<String> uids, GidCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONArray arr = new JSONArray();
                if (uids != null) for (String u : uids) arr.put(u);
                JSONObject res = call(new JSONObject()
                        .put("action", "groupcreate").put("token", auth)
                        .put("name", name).put("uids", arr));
                JSONObject data = res.optJSONObject("data");
                final String gid = data == null ? "" : data.optString("gid", "");
                if (gid.isEmpty()) throw new Exception("建群失败");
                MAIN.post(() -> cb.ok(gid));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-create").start();
    }

    /** 群消息 + 群信息，顺带把已读位置推到最新。 */
    public static void groupThread(String gid, GroupThreadCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject()
                        .put("action", "groupthread").put("token", auth).put("gid", gid));
                JSONObject data = res.optJSONObject("data");
                final GroupInfo info = parseGroupInfo(data == null ? null : data.optJSONObject("group"));
                JSONArray arr = data == null ? null : data.optJSONArray("items");
                final List<DmMsg> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        DmMsg m = new DmMsg();
                        m.id = o.optString("id", "");
                        m.content = o.optString("content", "");
                        m.createdAt = o.optLong("createdAt", 0L);
                        m.mine = o.optBoolean("mine", false);
                        m.kind = o.optString("kind", "text");
                        m.fromUid = o.optString("fromUid", "");
                        m.fromName = o.optString("fromName", "");
                        m.sys = "sys".equals(m.kind);
                        m.fileId = o.optString("fileId", "");
                        m.fileName = o.optString("fileName", "");
                        m.fileSize = o.optLong("fileSize", 0L);
                        m.lat = o.optDouble("lat", 0);
                        m.lng = o.optDouble("lng", 0);
                        m.place = o.optString("place", "");
                        out.add(m);
                    }
                }
                if (gid != null && !gid.isEmpty()) cacheThread(gid, out);
                MAIN.post(() -> cb.ok(info, out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-thread").start();
    }

    public static void groupInfo(String gid, GroupInfoCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject()
                        .put("action", "groupinfo").put("token", auth).put("gid", gid));
                final GroupInfo info = parseGroupInfo(res.optJSONObject("data"));
                MAIN.post(() -> cb.ok(info));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-info").start();
    }

    public static void groupSend(String gid, String content, DoneCb cb) {
        groupSendRaw(gid, "text", content, "", 0L, "", "", 0, 0, cb);
    }

    public static void groupSendMedia(String gid, String kind, String content, String fileName,
                                      long fileSize, String dataUrl, DoneCb cb) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "groupsend").put("token", Account.token())
                        .put("gid", gid).put("kind", kind).put("content", content)
                        .put("fileName", fileName).put("fileSize", fileSize);
                if (dataUrl != null && !dataUrl.isEmpty()) body.put("data", dataUrl);
                call(body);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-media").start();
    }

    public static void groupSendFileRef(String gid, String kind, String content, String fileName,
                                        long fileSize, String fileId, DoneCb cb) {
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "groupsend").put("token", Account.token())
                        .put("gid", gid).put("kind", kind).put("content", content)
                        .put("fileName", fileName).put("fileSize", fileSize).put("fileId", fileId));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-file").start();
    }

    public static void groupSendLocation(String gid, double lat, double lng, String place, DoneCb cb) {
        groupSendRaw(gid, "location", place, "", 0L, "", "", lat, lng, cb);
    }

    private static void groupSendRaw(String gid, String kind, String content, String fileName,
                                     long fileSize, String fileId, String dataUrl,
                                     double lat, double lng, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "groupsend").put("token", auth)
                        .put("gid", gid).put("kind", kind).put("content", content);
                if (!fileName.isEmpty()) body.put("fileName", fileName).put("fileSize", fileSize);
                if (!fileId.isEmpty()) body.put("fileId", fileId);
                if (dataUrl != null && !dataUrl.isEmpty()) body.put("data", dataUrl);
                if ("location".equals(kind)) body.put("lat", lat).put("lng", lng).put("place", content);
                call(body);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-send").start();
    }

    public static void groupAdd(String gid, List<String> uids, DoneCb cb) {
        groupAdmin("groupadd", gid, uids, "", cb);
    }

    public static void groupKick(String gid, String uid, DoneCb cb) {
        groupAdmin("groupkick", gid, null, uid, cb);
    }

    public static void groupQuit(String gid, DoneCb cb) {
        groupAdmin("groupquit", gid, null, "", cb);
    }

    public static void groupDel(String gid, DoneCb cb) {
        groupAdmin("groupdel", gid, null, "", cb);
    }

    public static void groupRename(String gid, String name, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "grouprename").put("token", auth)
                        .put("gid", gid).put("name", name));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-rename").start();
    }

    private static void groupAdmin(String action, String gid, List<String> uids, String uid, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", action).put("token", auth).put("gid", gid);
                if (uids != null) {
                    JSONArray arr = new JSONArray();
                    for (String u : uids) arr.put(u);
                    body.put("uids", arr);
                }
                if (uid != null && !uid.isEmpty()) body.put("uid", uid);
                call(body);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "group-admin").start();
    }

    public static class DmConv {
        public String uid = "";
        public String name = "";
        public String avatar = "";
        public String last = "";
        public long at = 0L;
        public boolean mine;
        public int unread = 0;
    }

    public interface ThreadsCb {
        void ok(List<DmConv> items, int unread);
        void fail(String message);
    }

    public interface ThreadCb {
        void ok(String peerName, String peerAvatar, List<DmMsg> items);
        void fail(String message);

        /** 会话关系：是否已关注、是否互关（好友）、陌生人限一条时还能不能发。 */
        default void relation(boolean following, boolean followedBy, boolean mutual,
                              boolean limited, boolean canSend) {
        }
    }

    /** 会话列表（含未读数）。 */
    public static void threads(ThreadsCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                final List<DmConv> out = threadsSync();
                final int unread = lastThreadsUnread;
                MAIN.post(() -> cb.ok(out, unread));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-threads").start();
    }

    /** 同步版会话列表：前台看守与消息页共用。 */
    public static List<DmConv> threadsSync() throws Exception {
        String auth = Account.token();
        if (auth.isEmpty()) throw new Exception("未登录");
        JSONObject res = call(new JSONObject().put("action", "dmthreads").put("token", auth));
        JSONObject data = res.optJSONObject("data");
        JSONArray arr = data == null ? null : data.optJSONArray("items");
        List<DmConv> out = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                DmConv t = new DmConv();
                t.uid = o.optString("uid", "");
                t.name = o.optString("name", "");
                t.avatar = o.optString("avatar", "");
                t.last = o.optString("last", "");
                t.at = o.optLong("at", 0L);
                t.mine = o.optBoolean("mine", false);
                t.unread = o.optInt("unread", 0);
                out.add(t);
            }
        }
        int unread = data == null ? 0 : data.optInt("unread", 0);
        lastThreadsUnread = unread;
        saveConvs(out, unread);
        return out;
    }

    /** 上一次打开某个会话时的消息：先贴出来，网络回来再替换，不用盯着空屏等。 */
    /** 只留最近打开的 12 个会话：聊得多了不至于把整段历史全压在内存里。 */
    private static final android.util.LruCache<String, List<DmMsg>> THREAD_CACHE =
            new android.util.LruCache<String, List<DmMsg>>(12) {
                @Override protected int sizeOf(String k, List<DmMsg> v) {
                    return 1;
                }
            };

    /**
     * 先内存、再本地磁盘。进程被杀之后内存没了，磁盘里那份还在，
     * 冷启动点进会话也是立刻有内容，不再白屏几秒。
     */
    public static List<DmMsg> cachedThread(String uid) {
        if (uid == null || uid.isEmpty()) return new ArrayList<>();
        List<DmMsg> l = THREAD_CACHE.get(uid);
        if (l != null) return new ArrayList<>(l);
        String raw = Cache.get("dm_" + uid);
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        List<DmMsg> disk = readThread(raw);
        if (!disk.isEmpty()) THREAD_CACHE.put(uid, new ArrayList<>(disk));
        return disk;
    }

    /** 会话内容落盘：只留最近 120 条，够铺满一屏还多。 */
    public static void cacheThread(String uid, List<DmMsg> items) {
        if (uid == null || uid.isEmpty() || items == null) return;
        List<DmMsg> copy = new ArrayList<>(items);
        THREAD_CACHE.put(uid, copy);
        int from = Math.max(0, copy.size() - 120);
        org.json.JSONArray arr = new org.json.JSONArray();
        for (int i = from; i < copy.size(); i++) {
            DmMsg m = copy.get(i);
            if (m == null || m.pending) continue;
            org.json.JSONObject o = new org.json.JSONObject();
            try {
                o.put("id", m.id).put("c", m.content).put("t", m.createdAt).put("m", m.mine)
                        .put("k", m.kind).put("fid", m.fileId).put("fn", m.fileName)
                        .put("fs", m.fileSize).put("lat", m.lat).put("lng", m.lng).put("pl", m.place)
                        .put("rk", m.refKind).put("ri", m.refId).put("rt", m.refTitle)
                        .put("rs", m.refSummary).put("rc", m.refCover).put("ru", m.refUrl)
                        .put("ra", m.refAuthor).put("rat", m.refAt).put("rtx", m.refText);
            } catch (Exception ignored) {
            }
            arr.put(o);
        }
        Cache.put("dm_" + uid, arr.toString());
    }

    private static List<DmMsg> readThread(String raw) {
        List<DmMsg> out = new ArrayList<>();
        try {
            org.json.JSONArray arr = new org.json.JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                DmMsg m = new DmMsg();
                m.id = o.optString("id", "");
                m.content = o.optString("c", "");
                m.createdAt = o.optLong("t", 0L);
                m.mine = o.optBoolean("m", false);
                m.kind = o.optString("k", "text");
                m.fileId = o.optString("fid", "");
                m.fileName = o.optString("fn", "");
                m.fileSize = o.optLong("fs", 0L);
                m.lat = o.optDouble("lat", 0);
                m.lng = o.optDouble("lng", 0);
                m.place = o.optString("pl", "");
                m.refKind = o.optString("rk", "");
                m.refId = o.optString("ri", "");
                m.refTitle = o.optString("rt", "");
                m.refSummary = o.optString("rs", "");
                m.refCover = o.optString("rc", "");
                m.refUrl = o.optString("ru", "");
                m.refAuthor = o.optString("ra", "");
                m.refAt = o.optLong("rat", 0L);
                m.refText = o.optString("rtx", "");
                out.add(m);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 拉取与某个人的全部消息，顺带把他发来的未读标记为已读。 */
    public static void thread(String uid, ThreadCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject()
                        .put("action", "dmthread").put("token", auth).put("withUid", uid));
                JSONObject data = res.optJSONObject("data");
                JSONObject peer = data == null ? null : data.optJSONObject("peer");
                JSONArray arr = data == null ? null : data.optJSONArray("items");
                final List<DmMsg> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        DmMsg m = new DmMsg();
                        m.id = o.optString("id", "");
                        m.content = o.optString("content", "");
                        m.createdAt = o.optLong("createdAt", 0L);
                        m.mine = o.optBoolean("mine", false);
                        m.kind = o.optString("kind", "text");
                        m.fileId = o.optString("fileId", "");
                        m.fileName = o.optString("fileName", "");
                        m.fileSize = o.optLong("fileSize", 0L);
                        m.lat = o.optDouble("lat", 0);
                        m.lng = o.optDouble("lng", 0);
                        m.place = o.optString("place", "");
                        JSONObject rf = o.optJSONObject("ref");
                        if (rf != null) {
                            m.refKind = rf.optString("k", "post");
                            m.refId = rf.optString("id", "");
                            m.refTitle = rf.optString("title", "");
                            m.refSummary = rf.optString("summary", "");
                            m.refCover = rf.optString("cover", "");
                            m.refUrl = rf.optString("url", "");
                            m.refAuthor = rf.optString("author", "");
                            m.refAt = rf.optLong("at", 0L);
                        }
                        m.refText = o.optString("text", "");
                        out.add(m);
                    }
                }
                final String name = peer == null ? "" : peer.optString("name", "");
                final String avatar = peer == null ? "" : peer.optString("avatar", "");
                JSONObject rel = data == null ? null : data.optJSONObject("relation");
                final boolean following = rel != null && rel.optBoolean("following", false);
                final boolean followedBy = rel != null && rel.optBoolean("followedBy", false);
                final boolean mutual = rel != null && rel.optBoolean("mutual", false);
                final boolean limited = rel != null && rel.optBoolean("limited", false);
                final boolean canSend = rel == null || rel.optBoolean("canSend", true);
                if (uid != null && !uid.isEmpty()) cacheThread(uid, out);
                MAIN.post(() -> {
                    cb.ok(name, avatar, out);
                    cb.relation(following, followedBy, mutual, limited, canSend);
                });
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-thread").start();
    }

    /** 发一条私信（图片/文件/位置走同一个接口，由 kind 区分）。 */
    public static void sendDmMedia(String uid, String kind, String content, String fileName,
                                   long fileSize, String dataUrl, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "dmsend").put("token", auth)
                        .put("toUid", uid).put("kind", kind)
                        .put("content", content == null ? "" : content)
                        .put("fileName", fileName == null ? "" : fileName)
                        .put("fileSize", fileSize);
                if (dataUrl != null && !dataUrl.isEmpty()) body.put("data", dataUrl);
                call(body);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-send-media").start();
    }

    /** 发位置：坐标和地名放正文之外，方便点开看地图。 */
    public static void sendDmLocation(String uid, double lat, double lng, String place, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "dmsend").put("token", auth)
                        .put("toUid", uid).put("kind", "location")
                        .put("content", "📍 " + (place == null || place.isEmpty() ? "我的位置" : place))
                        .put("lat", lat).put("lng", lng)
                        .put("place", place == null ? "" : place));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-send-loc").start();
    }

    // ---------- 大文件分片 ----------
    // 单个数据库文档装不下几 MB 的文件，先占一条记录，再按 300KB 切片上传。

    /** 登记一个待上传的附件，拿到 fileId。 */
    public static String dmFileBegin(String toUid, String name, long size, String mime) throws Exception {
        JSONObject res = call(new JSONObject()
                .put("action", "dmfilebegin").put("token", Account.token())
                .put("toUid", toUid).put("name", name)
                .put("size", size).put("mime", mime == null ? "" : mime));
        JSONObject d = res.optJSONObject("data");
        if (d == null) throw new Exception("登记附件失败");
        return d.optString("fileId", "");
    }

    /** 上传一片（base64，不带 data: 前缀）。 */
    public static void dmFileChunk(String fileId, int idx, String base64) throws Exception {
        call(new JSONObject()
                .put("action", "dmfilechunk").put("token", Account.token())
                .put("fileId", fileId).put("idx", idx).put("data", base64));
    }

    /** 分片传完后，发一条带 fileId 的私信。 */
    public static void sendDmFileRef(String uid, String kind, String content, String fileName,
                                     long fileSize, String fileId, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "dmsend").put("token", auth)
                        .put("toUid", uid).put("kind", kind)
                        .put("content", content == null ? "" : content)
                        .put("fileName", fileName == null ? "" : fileName)
                        .put("fileSize", fileSize)
                        .put("fileId", fileId));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-send-ref").start();
    }

    public static class FileMeta {
        public String name = "";
        public String mime = "";
        public int total = 0;
        public long size = 0L;
        public String data = "";
    }

    /** 附件元信息：单文档小文件直接带 data，大文件只是 total>0。 */
    public static FileMeta dmFileMeta(String id) throws Exception {
        JSONObject res = call(new JSONObject().put("action", "dmfile").put("token", Account.token()).put("id", id));
        JSONObject d = res.optJSONObject("data");
        FileMeta m = new FileMeta();
        if (d == null) return m;
        m.name = d.optString("name", "");
        m.mime = d.optString("mime", "");
        m.total = d.optInt("total", 0);
        m.size = d.optLong("size", 0L);
        m.data = d.optString("data", "");
        return m;
    }

    /** 取第 idx 片内容（base64）。 */
    public static String dmFileChunkGet(String fileId, int idx) throws Exception {
        JSONObject res = call(new JSONObject()
                .put("action", "dmfilechunkget").put("token", Account.token())
                .put("fileId", fileId).put("idx", idx));
        JSONObject d = res.optJSONObject("data");
        return d == null ? "" : d.optString("data", "");
    }

    public interface FileCb {
        void ok(String name, String dataUrl);
        void fail(String message);
    }

    /** 取私信附件（图片/文件），返回 data URL。 */
    public static void dmFile(String id, FileCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "dmfile").put("token", auth).put("id", id));
                JSONObject d = res.optJSONObject("data");
                final String name = d == null ? "" : d.optString("name", "");
                final String url = d == null ? "" : d.optString("data", "");
                MAIN.post(() -> cb.ok(name, url));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-file").start();
    }

    /** 发一条纯文字私信。 */

    /** 通话记录：挂在私信里，双方都在同一条时间线上看到。 */
    // 刚挂断的那条通话记录：服务端落库要一个来回，先在对方会话里本地显示，
    // 等 load() 拿到真记录再撤掉这条占位，避免「挂断后半天不出现」
    public static volatile String pendingCallUid = "";
    public static volatile String pendingCallText = "";
    public static volatile long pendingCallAt = 0L;

    public static void markLocalCall(String uid, String text) {
        pendingCallUid = uid == null ? "" : uid;
        pendingCallText = text == null ? "" : text;
        pendingCallAt = System.currentTimeMillis();
    }

    public static void clearLocalCall() {
        pendingCallUid = "";
        pendingCallText = "";
        pendingCallAt = 0L;
    }

    public static void sendDmCall(String uid, String text) {
        final String auth = Account.token();
        if (auth.isEmpty()) return;
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "dmsend").put("token", auth)
                        .put("toUid", uid).put("content", text).put("kind", "call"));
            } catch (Exception ignored) {
            }
        }, "dm-call").start();
    }

    public static void sendDm(String uid, String content, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "dmsend").put("token", auth)
                        .put("toUid", uid).put("content", content));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-send").start();
    }

    public static class DmPing {
        public String fromUid = "";
        public String fromName = "";
        public String excerpt = "";
        public long createdAt = 0L;
    }

    public interface PingCb {
        void ok(int unread, DmPing latest);
        void fail(String message);
    }

    /** 只查未读私信，用于顶部横幅提醒。 */
    public static void dmCheck(PingCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "dmcheck").put("token", auth));
                JSONObject data = res.optJSONObject("data");
                JSONArray arr = data == null ? null : data.optJSONArray("items");
                DmPing p = null;
                if (arr != null && arr.length() > 0) {
                    JSONObject o = arr.optJSONObject(0);
                    if (o != null) {
                        p = new DmPing();
                        p.fromUid = o.optString("fromUid", "");
                        p.fromName = o.optString("fromName", "");
                        p.excerpt = o.optString("excerpt", "");
                        p.createdAt = o.optLong("createdAt", 0L);
                    }
                }
                final int unread = data == null ? 0 : data.optInt("unread", 0);
                final DmPing latest = p;
                MAIN.post(() -> cb.ok(unread, latest));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-check").start();
    }

    public interface PeersCb {
        void ok(List<User> users);
        void fail(String message);
    }

    /** 可私信的人（博主用来挑读者）。 */
    public static void dmPeers(PeersCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("未登录"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "dmpeers").put("token", auth));
                JSONArray arr = res.optJSONArray("data");
                final List<User> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        User u = new User();
                        u.uid = o.optString("uid", "");
                        u.name = o.optString("name", "");
                        u.role = o.optString("role", "user");
                        out.add(u);
                    }
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "dm-peers").start();
    }

    public interface UsersCb {
        void ok(List<User> users);
        void fail(String message);
    }

    /** 后台账号列表（含评论数、注册与最近登录时间），仅博主可读。 */
    public static void users(UsersCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("请先登录博主账号"));
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "users").put("token", auth));
                JSONArray arr = res.optJSONArray("data");
                final List<User> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        User u = new User();
                        u.uid = o.optString("uid", "");
                        u.name = o.optString("name", "");
                        u.email = o.optString("email", "");
                        u.role = o.optString("role", "user");
                        u.avatar = o.optString("avatar", "");
                        u.bio = o.optString("bio", "");
                        u.comments = o.optInt("comments", 0);
                        u.createdAt = o.optLong("createdAt", 0L);
                        u.lastLoginAt = o.optLong("lastLoginAt", 0L);
                        u.regIp = o.optString("regIp", "");
                        u.regCity = o.optString("regCity", "");
                        u.regRegion = o.optString("regRegion", "");
                        u.regCountry = o.optString("regCountry", "");
                        u.regClient = o.optString("regClient", "");
                        u.lastIp = o.optString("lastIp", "");
                        u.lastCity = o.optString("lastCity", "");
                        u.lastRegion = o.optString("lastRegion", "");
                        u.lastCountry = o.optString("lastCountry", "");
                        u.lastClient = o.optString("lastClient", "");
                        u.blocked = o.optBoolean("blocked", false);
                        u.blockReason = o.optString("blockReason", "");
                        u.mutedUntil = o.optLong("mutedUntil", 0L);
                        out.add(u);
                    }
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "users-all").start();
    }

    public interface ViewStatCb {
        void ok(int total, java.util.Map<String, Integer> pages);

        void fail(String message);
    }

    /** 全站浏览量 + 每篇文章阅读数（公开接口，未登录也能读）。 */
    public static void viewStat(ViewStatCb cb) {
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "viewstat"));
                JSONObject data = res.optJSONObject("data");
                final int total = data == null ? 0 : data.optInt("total", 0);
                final java.util.Map<String, Integer> pages = new java.util.HashMap<>();
                JSONObject map = data == null ? null : data.optJSONObject("pages");
                if (map != null) {
                    java.util.Iterator<String> it = map.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        pages.put(k, map.optInt(k, 0));
                    }
                }
                MAIN.post(() -> cb.ok(total, pages));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "view-stat").start();
    }

    /** 记一次浏览，失败也不打扰用户。 */
    public static void viewAdd(String path) {
        if (path == null || path.isEmpty()) return;
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "view").put("path", path));
            } catch (Exception ignored) {
            }
        }, "view-add").start();
    }

    public interface FriendsCb {
        void ok(List<Friend> items);
        void fail(String message);
    }

    public interface FriendCb {
        void ok(Friend friend);
        void fail(String message);
    }

    /** 友链列表，公开接口，未登录也能看。 */
    public static void friends(FriendsCb cb) {
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "friendlist"));
                JSONArray arr = res.optJSONArray("data");
                final List<Friend> out = new ArrayList<>();
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) out.add(parseFriend(arr.optJSONObject(i)));
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "friends-list").start();
    }

    /** 加友链：只给网址，服务端抓标题/简介/图标。 */
    public static void friendAdd(String url, FriendCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("请先登录博主账号")); return; }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "friendadd")
                        .put("token", auth).put("url", url));
                final Friend f = parseFriend(res.optJSONObject("data"));
                MAIN.post(() -> cb.ok(f));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(friendMsg(e)));
            }
        }, "friend-add").start();
    }

    /** 删友链。 */
    public static void friendDelete(String id, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("请先登录博主账号")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "frienddel").put("token", auth).put("id", id));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "friend-del").start();
    }

    private static String friendMsg(Exception e) {
        String m = msg(e);
        if ("bad_url".equals(m)) return "网址不对，检查一下";
        if ("exists".equals(m)) return "这个网址已经在友链里了";
        if ("forbidden".equals(m)) return "没有管理权限，请用博主账号登录";
        return m;
    }

    private static Friend parseFriend(JSONObject o) {
        Friend f = new Friend();
        if (o == null) return f;
        f.id = o.optString("id", "");
        f.url = o.optString("url", "");
        f.name = o.optString("name", "");
        f.desc = o.optString("desc", "");
        f.avatar = o.optString("avatar", "");
        f.createdAt = o.optLong("createdAt", 0L);
        // 有的部署把整个对象放在 data.friend 里，兜一手
        if (f.url.isEmpty()) {
            JSONObject inner = o.optJSONObject("friend");
            if (inner != null) return parseFriend(inner);
        }
        return f;
    }

    /** 拉黑 / 解除拉黑。拉黑会顺带清掉他的登录态。 */
    public static void block(String uid, boolean on, String reason, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("没有管理权限")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "block").put("token", auth)
                        .put("uid", uid).put("on", on).put("reason", reason == null ? "" : reason));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "user-block").start();
    }

    /** 删号：用户、登录态、评论、私信、投稿一并清掉（不可恢复）。 */
    public static void userDelete(String uid, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("没有管理权限")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "userdel").put("token", auth).put("uid", uid));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "user-del").start();
    }

    /** 设等级：user 读者 / editor 编辑 / admin 博主，只有博主能调。 */
    public static void setRole(String uid, String role, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("请先登录博主账号"));
            return;
        }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "setrole").put("token", auth)
                        .put("uid", uid).put("role", role));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "users-setrole").start();
    }

    /** 禁言：days=0 解除；编辑与博主都能用。 */
    public static void mute(String uid, int days, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("请先登录"));
            return;
        }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "mute").put("token", auth)
                        .put("uid", uid).put("days", days));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "users-mute").start();
    }

    /** 调整账号角色：admin 为博主，user 为普通读者。 */
    public static void grant(String email, String role, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) {
            MAIN.post(() -> cb.fail("请先登录博主账号"));
            return;
        }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "grant")
                        .put("token", auth)
                        .put("email", email)
                        .put("role", role));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "users-grant").start();
    }

    /**
     * 所有业务请求都从这里出去。按「当前在用 → 备用」的顺序试，
     * 哪套停服或者连不上就自动换下一套，换成功了就把它记成当前在用的。
     */
    /** 管理端统计：评论、今日、注册账号、匿名读者、覆盖页面、热门页与城市。 */
    public static JSONObject adminStats() throws Exception {
        return call(new JSONObject().put("action", "stats").put("token", authToken()));
    }

    /** 一通语音的状态：SDP 与 ICE 都跟着它走。 */
    public static class CallInfo {
        public String id = "";
        public String from = "";
        public String to = "";
        public String fromName = "";
        public String fromAvatar = "";
        public String state = "ringing";
        public String offer = "";
        public String answer = "";
        public final java.util.List<IceItem> iceF = new ArrayList<>();
        public final java.util.List<IceItem> iceT = new ArrayList<>();
        public long createdAt;
        public long answeredAt;
        public long endedAt;

        public boolean ended() {
            return "ended".equals(state) || "declined".equals(state) || "missed".equals(state);
        }
    }

    /** 一条 ICE 候选：mid 和 mline 必须原样带回去，否则 addIceCandidate 无处安放。 */
    public static class IceItem {
        public String mid = "0";
        public int idx = 0;
        public String sdp = "";

        public IceItem() {
        }

        public IceItem(String mid, int idx, String sdp) {
            this.mid = mid;
            this.idx = idx;
            this.sdp = sdp;
        }
    }

    private static void fillIce(JSONArray a, java.util.List<IceItem> out) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            Object o = a.opt(i);
            if (o instanceof JSONObject) {
                JSONObject j = (JSONObject) o;
                String c = j.optString("c", "");
                if (!c.isEmpty()) out.add(new IceItem(j.optString("m", "0"), j.optInt("i", 0), c));
            } else {
                String c = String.valueOf(o == null ? "" : o);
                if (!c.isEmpty()) out.add(new IceItem("0", 0, c));
            }
        }
    }

    private static CallInfo parseCall(JSONObject d) {
        if (d == null) return null;
        CallInfo c = new CallInfo();
        c.id = d.optString("id", "");
        c.from = d.optString("from", "");
        c.to = d.optString("to", "");
        c.fromName = d.optString("fromName", "");
        c.fromAvatar = d.optString("fromAvatar", "");
        c.state = d.optString("state", "ringing");
        c.offer = d.optString("offer", "");
        c.answer = d.optString("answer", "");
        c.createdAt = d.optLong("createdAt", 0);
        c.answeredAt = d.optLong("answeredAt", 0);
        c.endedAt = d.optLong("endedAt", 0);
        fillIce(d.optJSONArray("iceF"), c.iceF);
        fillIce(d.optJSONArray("iceT"), c.iceT);
        return c;
    }

    /** 发起通话：只有互关好友能打通。 */
    public static String callStart(String to) throws Exception {
        JSONObject r = call(new JSONObject().put("action", "callstart")
                .put("token", authToken()).put("to", to));
        if (!r.optBoolean("ok", false)) {
            throw new Exception(r.optString("message", r.optString("error", "无法发起通话")));
        }
        return r.optJSONObject("data") == null ? "" : r.optJSONObject("data").optString("id", "");
    }

    public static CallInfo callState(String id) throws Exception {
        JSONObject r = call(new JSONObject().put("action", "callstate")
                .put("token", authToken()).put("id", id));
        if (!r.optBoolean("ok", false)) throw new Exception(r.optString("error", "通话状态读取失败"));
        return parseCall(r.optJSONObject("data"));
    }

    /** 有人正在打给我：没有就返回 null。后端还没打通话接口时抛 backend_no_call。 */
    public static CallInfo callIncoming() throws Exception {
        JSONObject r = call(new JSONObject().put("action", "callincoming").put("token", authToken()));
        if (!r.optBoolean("ok", false)) {
            // 后端那套没部署通话接口：别当成「没人打来」一直空转
            if ("unknown_action".equals(r.optString("error", ""))) throw new Exception("backend_no_call");
            return null;
        }
        return parseCall(r.optJSONObject("data"));
    }

    public static void callOffer(String id, String sdp) throws Exception {
        call(new JSONObject().put("action", "calloffer").put("token", authToken())
                .put("id", id).put("offer", sdp));
    }

    public static void callAnswer(String id, String sdp) throws Exception {
        JSONObject r = call(new JSONObject().put("action", "callanswer").put("token", authToken())
                .put("id", id).put("answer", sdp));
        if (!r.optBoolean("ok", false)) throw new Exception(r.optString("error", "接听失败"));
    }

    /** 上行一块语音（base64 的 μ-law，约 320ms）；返回是否真的送到后端。 */
    public static boolean callAudioOk(String id, int seq, String d) {
        try {
            JSONObject r = call(new JSONObject().put("action", "callaudio")
                    .put("token", authToken()).put("id", id).put("seq", seq).put("d", d));
            return r.optBoolean("ok", false);
        } catch (Exception e) {
            return false;
        }
    }

    /** 取对方刚发的语音块；服务端挂 6 秒长轮询，没新块就返回空表。 */
    public static java.util.List<String[]> callAudioFetch(String id, String peer, long since) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        try {
            JSONObject r = call(new JSONObject().put("action", "callaudiofetch")
                    .put("token", authToken()).put("id", id).put("peer", peer).put("since", since));
            JSONObject data = r.optJSONObject("data");
            if (data == null) return out;
            JSONArray a = data.optJSONArray("items");
            if (a == null) return out;
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                out.add(new String[]{String.valueOf(o.optLong("seq", 0)), o.optString("d", "")});
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void callIce(String id, boolean toSide, String mid, int idx, String cand) {
        try {
            call(new JSONObject().put("action", "callice").put("token", authToken())
                    .put("id", id).put("side", toSide ? "to" : "from")
                    .put("mid", mid == null ? "0" : mid).put("idx", idx).put("cand", cand));
        } catch (Exception ignored) {
        }
    }

    public static void callEnd(String id) {
        try {
            call(new JSONObject().put("action", "callend").put("token", authToken()).put("id", id));
        } catch (Exception ignored) {
        }
    }

    public static void callDecline(String id) {
        try {
            call(new JSONObject().put("action", "calldecline").put("token", authToken()).put("id", id));
        } catch (Exception ignored) {
        }
    }

    /** 活跃度的一天：北京时间的日期与当天互动条数。 */
    public static class TrendDay {
        public String day = "";
        public String label = "";
        public int events;
    }

    /** 近 14 天互动量，加一条承载红线；超过红线就该限流。 */
    public static class Trend {
        public final java.util.List<TrendDay> days = new ArrayList<>();
        public int limit = 2000;
        public int warn = 1500;
        public int today;
        public int peak;
        public int avg;
        public boolean over;
        public boolean near;
        public String note = "";
    }

    /** 后台活跃度 + 承载红线，只有博主能读（后端 activity）。 */
    public static Trend activity() throws Exception {
        JSONObject r = call(new JSONObject().put("action", "activity").put("token", authToken()));
        if (!r.optBoolean("ok", false)) throw new Exception(r.optString("error", "读取失败"));
        JSONObject d = r.optJSONObject("data");
        if (d == null) d = new JSONObject();
        Trend t = new Trend();
        t.limit = d.optInt("limit", 2000);
        t.warn = d.optInt("warn", 1500);
        t.today = d.optInt("today", 0);
        t.peak = d.optInt("peak", 0);
        t.avg = d.optInt("avg", 0);
        t.over = d.optBoolean("over", false);
        t.near = d.optBoolean("near", false);
        t.note = d.optString("note", "");
        JSONArray a = d.optJSONArray("days");
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                TrendDay x = new TrendDay();
                x.day = o.optString("day", "");
                x.label = o.optString("label", "");
                x.events = o.optInt("events", 0);
                t.days.add(x);
            }
        }
        return t;
    }

    /** 本月出站流量：后端自己按响应字节攒的，官方接口查不到这个数。 */
    public static JSONObject usage() throws Exception {
        return call(new JSONObject().put("action", "usage"));
    }

    /**
     * 只问指定的那一套后端，不参与「当前在用 → 备用」的自动换。
     * 仪表盘必须各算各的，否则一套停了会把另一套的数字画上来，看着像同一份数据。
     */
    public static JSONObject usageOf(Backends.B b) throws Exception {
        if (b == null || !b.configured()) throw new Exception("这套后端还没填地址");
        return post(b.url, new JSONObject().put("action", "usage"));
    }

    /** 指定后端的评论/账号统计，同样不走自动换；token 只对这套后端有效。 */
    public static JSONObject statsOf(Backends.B b) throws Exception {
        if (b == null || !b.configured()) throw new Exception("这套后端还没填地址");
        return post(b.url, new JSONObject().put("action", "stats").put("token", authToken()));
    }

    /**
     * 用户选中的后端排第一；它连不上就临时用别的兜底，但**绝不改用户的选择**。
     * 以前兜底成功会把「在用」改成备胎，于是切到 CloudBase 后过一会儿自己跳回 Supabase。
     */
    private static final java.util.Map<String, Long> DOWN_UNTIL = new java.util.HashMap<>();
    private static volatile String fallbackNote = "";

    /** 仪表盘和「我的」页拿来提示：选择的是谁、这次是谁在兜底。 */
    public static String fallbackNote() { return fallbackNote; }

    /** 重新选中某套后端时清掉它的失败缓存，让下一次请求立刻重试它。 */
    public static void clearDown(String id) {
        if (id == null || id.isEmpty()) return;
        synchronized (DOWN_UNTIL) { DOWN_UNTIL.remove(id); }
        fallbackNote = "";
    }

    /**
     * 通话用的 Realtime WebSocket 地址：从当前选中的后端地址里推出来（只认 Supabase Edge）。
     * 不是 Supabase 就返回空，上层自动退回原来的后端中转。
     */
    public static String rtUrl() {
        try {
            Backends.B b = Backends.active(App.ctx());
            if (b == null || b.url == null || !b.url.startsWith("https://")) return "";
            java.net.URL u = new java.net.URL(b.url);
            String host = u.getHost();
            // 只有这份后端自带 Realtime 才直连 wss，其它后端退回中转
            if (!host.contains("supabase")) return "";
            if (BuildConfig.SUPABASE_ANON.isEmpty()) return "";
            return "wss://" + host + "/realtime/v1/websocket?apikey="
                    + java.net.URLEncoder.encode(BuildConfig.SUPABASE_ANON, "UTF-8") + "&vsn=1.0.0";
        } catch (Exception e) {
            return "";
        }
    }

    static JSONObject call(JSONObject body) throws Exception {
        android.content.Context ctx = App.ctx();
        Backends.B chosen = Backends.active(ctx);
        java.util.List<Backends.B> list = Backends.candidates(ctx);
        if (list.isEmpty()) {
            throw new Exception("还没配好后端，进「站点设置 · 后端与仪表盘」填一个地址");
        }
        long now = System.currentTimeMillis();
        java.util.List<Backends.B> order = new java.util.ArrayList<>();
        if (chosen != null) {
            long until = DOWN_UNTIL.getOrDefault(chosen.id, 0L);
            if (until <= now) order.add(chosen);
        }
        for (Backends.B b : list) {
            if (chosen != null && b.id.equals(chosen.id)) continue;
            long until = DOWN_UNTIL.getOrDefault(b.id, 0L);
            if (until > now) continue;
            order.add(b);
        }
        if (order.isEmpty()) {
            // 全在冷却里：至少把选中的那套再试一次，别让界面一直没数据
            if (chosen != null) order.add(chosen);
            else order.addAll(list);
        }

        Exception last = null;
        String chosenErr = "";
        for (Backends.B b : order) {
            boolean isChosen = chosen != null && b.id.equals(chosen.id);
            try {
                JSONObject json = post(b.url, body);
                if (isChosen) {
                    fallbackNote = "";
                    DOWN_UNTIL.remove(b.id);
                } else if (chosen != null) {
                    fallbackNote = chosen.name + " 暂时不可用"
                            + (chosenErr.isEmpty() ? "" : "（" + chosenErr + "）")
                            + "，本次由 " + b.name + " 兜底，选择没有变";
                }
                return json;
            } catch (Exception e) {
                // 业务性拒绝（比如没互关不让继续发私信）不能触发换后端，也不能算后端掉线
                if (e instanceof NeedFollow) throw e;
                last = e;
                if (isChosen) chosenErr = msg(e);
                DOWN_UNTIL.put(b.id, System.currentTimeMillis()
                        + (Backends.isDown(e) ? 180000 : 60000));
                if (!Backends.isDown(e) && !isChosen) throw e;
            }
        }
        if (chosen != null) {
            fallbackNote = chosen.name + " 暂时不可用"
                    + (chosenErr.isEmpty() ? "" : "（" + chosenErr + "）")
                    + "，本次没有后备可用";
        }
        throw last == null ? new Exception("后端都没响应") : last;
    }

    /** 往某一个地址发一次请求。 */
    private static JSONObject post(String base, JSONObject body) throws Exception {
        // 网关会缓存同 URL 的 POST 响应，带上时间戳才能拿到最新的评论列表
        String url = base + "?_t=" + System.currentTimeMillis();
        Request req = new Request.Builder()
                .url(url)
                .post(RequestBody.create(JSON, body.toString()))
                .addHeader("Content-Type", "application/json")
                .addHeader("Cache-Control", "no-cache")
                .build();
        try (Response resp = CLIENT.newCall(req).execute()) {
            String text = resp.body() == null ? "" : resp.body().string();
            if (text.isEmpty()) throw new Exception("服务无响应（HTTP " + resp.code() + "）");
            JSONObject json = new JSONObject(text);
            if (!json.optBoolean("ok")) {
                String err = json.optString("error", "unknown");
                if ("bad_email".equals(err)) throw new Exception("邮箱格式不对");
                if ("missing_name".equals(err)) throw new Exception("昵称不能为空");
                if ("missing_content".equals(err)) throw new Exception("内容不能为空");
                if ("forbidden".equals(err)) throw new Exception("没有管理权限，请用博主账号登录");
                if ("email_taken".equals(err)) throw new Exception("这个邮箱已经注册过了");
                if ("name_taken".equals(err)) throw new Exception("这个昵称已被占用");
                if ("taken".equals(err)) throw new Exception("昵称或邮箱已被占用");
                if ("bad_credentials".equals(err)) throw new Exception("账号或密码不对");
                if ("bad_password".equals(err)) throw new Exception("密码至少 6 位");
                if ("bad_name".equals(err)) throw new Exception("昵称至少 2 个字");
                if ("bad_old_password".equals(err)) throw new Exception("当前密码不对");
                if ("session_expired".equals(err)) throw new Exception("登录已过期，请重新登录");
                if ("need_follow".equals(err)) throw new NeedFollow();
                throw new Exception(json.optString("message", err));
            }
            return json;
        }
    }

    private static Item parse(JSONObject o) {
        Item it = new Item();
        if (o == null) return it;
        it.id = o.optString("id", "");
        it.page = o.optString("page", "");
        it.name = o.optString("name", "");
        it.email = o.optString("email", "");
        it.content = o.optString("content", "");
        it.createdAt = o.optLong("createdAt", 0);
        it.pinned = o.optBoolean("pinned", false);
        it.ip = o.optString("ip", "");
        it.city = o.optString("city", "");
        it.region = o.optString("region", "");
        it.country = o.optString("country", "");
        it.ua = o.optString("ua", "");
        it.ref = o.optString("ref", "");
        it.tz = o.optString("tz", "");
        it.client = o.optString("client", "");
        it.uid = o.optString("uid", "");
        it.avatar = o.optString("avatar", "");
        it.anon = o.optBoolean("anon", false);
        it.parentId = o.optString("parentId", "");
        it.replyToName = o.optString("replyToName", "");
        return it;
    }


    // ---------- 说说（动态） ----------
    public static class Moment {
        public String id = "";
        /** 互动都挂在原说说上：转发卡片也带着它。 */
        public String mid = "";
        public String kind = "moment";
        public String text = "";
        public java.util.List<String> images = new ArrayList<>();
        public String uid = "";
        public String name = "";
        public String avatar = "";
        /** 级职：博主 admin / 编辑 editor / 读者 user，头像角标用 */
        public String role = "user";
        public long createdAt;
        public int likes;
        public String vis = "public";
        public int likeCount;
        public int favCount;
        public int commentCount;
        public int forwardCount;
        public boolean myLike;
        public boolean myFav;
        /** 转发时引用的原说说（顺带存一份快照，原贴删了也还看得见说了什么）。 */
        public String srcText = "";
        public String srcName = "";
        public String srcUid = "";
        public long srcAt;
        public final java.util.List<String> srcImages = new ArrayList<>();

        public boolean isForward() { return "forward".equals(kind); }

        static Moment parse(JSONObject o) {
            Moment m = new Moment();
            if (o == null) return m;
            m.id = o.optString("id", "");
            m.mid = o.optString("mid", m.id);
            if (m.mid.isEmpty()) m.mid = m.id;
            m.kind = o.optString("kind", "moment");
            m.text = o.optString("text", "");
            m.uid = o.optString("uid", "");
            m.name = o.optString("name", "");
            m.avatar = o.optString("avatar", "");
            m.role = o.optString("role", "user");
            m.createdAt = o.optLong("createdAt", 0L);
            m.likes = o.optInt("likes", 0);
            m.vis = o.optString("vis", "public");
            m.likeCount = o.optInt("likeCount", m.likes);
            m.favCount = o.optInt("favCount", 0);
            m.commentCount = o.optInt("commentCount", 0);
            m.forwardCount = o.optInt("forwardCount", 0);
            m.myLike = o.optBoolean("myLike", false);
            m.myFav = o.optBoolean("myFav", false);
            JSONArray a = o.optJSONArray("images");
            for (int i = 0; a != null && i < a.length(); i++) {
                String u = a.optString(i, "");
                if (!u.isEmpty()) m.images.add(u);
            }
            JSONObject src = o.optJSONObject("src");
            if (src != null) {
                m.srcText = src.optString("text", "");
                m.srcName = src.optString("name", "");
                m.srcUid = src.optString("uid", "");
                m.srcAt = src.optLong("createdAt", 0L);
                JSONArray sa = src.optJSONArray("images");
                for (int i = 0; sa != null && i < sa.length(); i++) {
                    String u = sa.optString(i, "");
                    if (!u.isEmpty()) m.srcImages.add(u);
                }
            }
            return m;
        }
    }

    public static class MomentComment {
        public String id = "";
        public String uid = "";
        public String name = "";
        public String avatar = "";
        public String text = "";
        public String role = "user";
        public long createdAt;
        /** 个人主页「评论」栏用：被评论的那条说说写了什么 */
        public String onText = "";
        public String onName = "";

        static MomentComment parse(JSONObject o) {
            MomentComment c = new MomentComment();
            if (o == null) return c;
            c.id = o.optString("id", "");
            c.uid = o.optString("uid", "");
            c.name = o.optString("name", "");
            c.avatar = o.optString("avatar", "");
            c.role = o.optString("role", "user");
            c.text = o.optString("text", "");
            c.createdAt = o.optLong("createdAt", 0L);
            c.onText = o.optString("onText", "");
            c.onName = o.optString("onName", "");
            return c;
        }
    }

    public interface CommentCb { void ok(MomentComment c); void fail(String message); }
    public interface CommentsCb { void ok(List<MomentComment> items); void fail(String message); }
    public interface CountCb { void ok(boolean on, int count); void fail(String message); }
    public interface PrivacyCb { void ok(JSONObject data); void fail(String message); }

    public static class MomentPage {
        public java.util.List<Moment> items = new ArrayList<>();
        public int total = 0;
        public boolean hasMore = false;
    }

    public interface MomentListCb {
        void ok(MomentPage page);
        void fail(String message);
    }

    /** 公开说说流，按时间倒序。 */
    public static void momentList(int skip, MomentListCb cb) {
        new Thread(() -> {
            try {
                JSONObject req = new JSONObject().put("action", "momentlist").put("skip", skip).put("size", 20);
                String tk = Account.token();
                if (!tk.isEmpty()) req.put("token", tk);
                JSONObject res = call(req);
                JSONObject d = res.optJSONObject("data");
                MomentPage page = new MomentPage();
                if (d != null) {
                    page.total = d.optInt("total", 0);
                    page.hasMore = d.optBoolean("hasMore", false);
                    JSONArray arr = d.optJSONArray("items");
                    for (int i = 0; arr != null && i < arr.length(); i++) {
                        page.items.add(Moment.parse(arr.optJSONObject(i)));
                    }
                }
                MAIN.post(() -> cb.ok(page));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-list").start();
    }

    public interface MomentOneCb {
        void ok(Moment m);

        void fail(String message);
    }

    /**
     * 按 id 找一条说说。后端没有单条接口，就翻列表前几页找；
     * 推荐清单里只存了正文快照，头像和图片要在这里补回来。
     */
    public static void findMoment(String id, MomentOneCb cb) {
        new Thread(() -> {
            try {
                for (int page = 0; page < 3; page++) {
                    JSONObject req = new JSONObject()
                            .put("action", "momentlist")
                            .put("skip", page * 20)
                            .put("size", 20);
                    String tk = Account.token();
                    if (!tk.isEmpty()) req.put("token", tk);
                    JSONObject res = call(req);
                    JSONObject d = res.optJSONObject("data");
                    JSONArray arr = d == null ? null : d.optJSONArray("items");
                    if (arr == null || arr.length() == 0) break;
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o != null && id.equals(o.optString("id", ""))) {
                            Moment m = Moment.parse(o);
                            MAIN.post(() -> cb.ok(m));
                            return;
                        }
                    }
                    if (!d.optBoolean("hasMore", false)) break;
                }
                MAIN.post(() -> cb.fail("后端里没找到这条说说"));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-one").start();
    }

    /** 发一条说说：先传图拿 id，再提交审核。 */
    public static void momentAdd(String text, java.util.List<String> imageIds, DoneCb cb) {
        momentAdd(text, imageIds, "public", cb);
    }

    public static void momentAdd(String text, java.util.List<String> imageIds, String vis, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("登录后才能发说说")); return; }
        new Thread(() -> {
            try {
                JSONArray ids = new JSONArray();
                for (String id : imageIds) ids.put(id);
                call(new JSONObject()
                        .put("action", "momentadd")
                        .put("token", auth)
                        .put("text", text)
                        .put("vis", vis == null || vis.isEmpty() ? "public" : vis)
                        .put("imageIds", ids));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-add").start();
    }

    public static void momentDelete(String id, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("没有权限")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "momentdel").put("token", auth).put("id", id));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-del").start();
    }

    /** 个人主页：资料 + 已上线文章 + 已上线说说。 */
    public static class UserPage {
        public Card user = new Card();
        public final java.util.List<Submit> posts = new ArrayList<>();
        public final java.util.List<Moment> moments = new ArrayList<>();
        public final java.util.List<Moment> forwards = new ArrayList<>();
        public final java.util.List<Moment> likes = new ArrayList<>();
        public final java.util.List<Moment> favs = new ArrayList<>();
        public final java.util.List<MomentComment> comments = new ArrayList<>();
        public boolean self;
        /** 这一页是不是我自己（博主看别人时 self=true，但 isMe=false） */
        public boolean isMe;
        public boolean following;
        /** 对方有没有关注我：只他没关注我时按钮写「回关」 */
        public boolean followedBy;
        public boolean mutual;
        /** 关注了多少人 / 被多少人关注 */
        public int followCount;
        public int fansCount;
        public boolean showForwards = true;
        public boolean showLikes = true;
        public boolean showFavs = true;
        public boolean showComments = true;
    }

    public interface UserPageCb {
        void ok(UserPage page);
        void fail(String message);
    }

    public static void userPage(String uid, String name, UserPageCb cb) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject().put("action", "userpage");
                if (uid != null && !uid.isEmpty()) body.put("uid", uid);
                if (name != null && !name.isEmpty()) body.put("name", name);
                String tk = Account.token();
                if (!tk.isEmpty()) body.put("token", tk);
                JSONObject d = call(body).optJSONObject("data");
                UserPage page = new UserPage();
                JSONObject u = d == null ? null : d.optJSONObject("user");
                if (u != null) {
                    page.user.uid = u.optString("uid", "");
                    page.user.name = u.optString("name", "");
                    page.user.avatar = u.optString("avatar", "");
                    page.user.bio = u.optString("bio", "");
                    page.user.role = u.optString("role", "user");
                    page.user.createdAt = u.optLong("createdAt", 0L);
                    page.followCount = u.optInt("followCount", 0);
                    page.fansCount = u.optInt("fansCount", 0);
                }
                JSONArray ps = d == null ? null : d.optJSONArray("posts");
                for (int i = 0; ps != null && i < ps.length(); i++) {
                    JSONObject o = ps.optJSONObject(i);
                    Submit sp = new Submit();
                    sp.id = o.optString("id", "");
                    sp.title = o.optString("title", "");
                    sp.intro = o.optString("intro", "");
                    sp.publishedPath = o.optString("path", "");
                    sp.status = "published";
                    sp.createdAt = o.optLong("createdAt", 0L);
                    sp.name = page.user.name;
                    sp.uid = page.user.uid;
                    page.posts.add(sp);
                }
                JSONArray ms = d == null ? null : d.optJSONArray("moments");
                for (int i = 0; ms != null && i < ms.length(); i++) {
                    Moment m = Moment.parse(ms.optJSONObject(i));
                    m.uid = page.user.uid;
                    m.name = page.user.name;
                    m.avatar = page.user.avatar;
                    page.moments.add(m);
                }
                JSONArray fs = d == null ? null : d.optJSONArray("forwards");
                for (int i = 0; fs != null && i < fs.length(); i++) {
                    page.forwards.add(Moment.parse(fs.optJSONObject(i)));
                }
                JSONArray ls = d == null ? null : d.optJSONArray("likes");
                for (int i = 0; ls != null && i < ls.length(); i++) {
                    page.likes.add(Moment.parse(ls.optJSONObject(i)));
                }
                JSONArray vs = d == null ? null : d.optJSONArray("favs");
                for (int i = 0; vs != null && i < vs.length(); i++) {
                    page.favs.add(Moment.parse(vs.optJSONObject(i)));
                }
                JSONArray cs = d == null ? null : d.optJSONArray("comments");
                for (int i = 0; cs != null && i < cs.length(); i++) {
                    page.comments.add(MomentComment.parse(cs.optJSONObject(i)));
                }
                JSONObject uu = d == null ? null : d.optJSONObject("user");
                if (uu != null) {
                    page.self = uu.optBoolean("self", false);
                    page.isMe = uu.optBoolean("isMe", false);
                    page.following = uu.optBoolean("following", false);
                    page.followedBy = uu.optBoolean("followedBy", false);
                    page.mutual = uu.optBoolean("mutual", false);
                    JSONObject pv = uu.optJSONObject("privacy");
                    if (pv != null) {
                        page.showForwards = pv.optBoolean("showForwards", true);
                        page.showLikes = pv.optBoolean("showLikes", true);
                        page.showFavs = pv.optBoolean("showFavs", true);
                        page.showComments = pv.optBoolean("showComments", true);
                    }
                }
                MAIN.post(() -> cb.ok(page));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "user-page").start();
    }

    // ---------- 说说互动：点赞 / 收藏 / 转发 / 评论 / 关注 / 隐私 ----------
    private static void toggleReact(String act, String id, boolean on, CountCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("登录后才能操作")); return; }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject()
                        .put("action", act).put("token", auth).put("id", id).put("on", on));
                JSONObject d = res.optJSONObject("data");
                boolean state = d != null && d.optBoolean("on", on);
                int count = d == null ? 0 : d.optInt("count", 0);
                MAIN.post(() -> cb.ok(state, count));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-react").start();
    }

    public static void momentLike(String id, boolean on, CountCb cb) {
        toggleReact("momlike", id, on, cb);
    }

    public static void momentFav(String id, boolean on, CountCb cb) {
        toggleReact("momfav", id, on, cb);
    }

    public static void momentForward(String id, String text, String vis, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("登录后才能转发")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject()
                        .put("action", "momforward").put("token", auth)
                        .put("id", id).put("text", text == null ? "" : text)
                        .put("vis", vis == null || vis.isEmpty() ? "public" : vis));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-forward").start();
    }

    public static void forwardDelete(String id, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("没有权限")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "fwddel").put("token", auth).put("id", id));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "forward-del").start();
    }

    public static void momentComments(String id, CommentsCb cb) {
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "momcomments").put("id", id));
                JSONObject d = res.optJSONObject("data");
                List<MomentComment> list = new ArrayList<>();
                JSONArray arr = d == null ? null : d.optJSONArray("items");
                for (int i = 0; arr != null && i < arr.length(); i++) {
                    list.add(MomentComment.parse(arr.optJSONObject(i)));
                }
                MAIN.post(() -> cb.ok(list));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-comments").start();
    }

    public static void momentCommentAdd(String id, String text, CommentCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("登录后才能评论")); return; }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject()
                        .put("action", "momcommentadd").put("token", auth)
                        .put("id", id).put("text", text));
                JSONObject d = res.optJSONObject("data");
                MomentComment c = MomentComment.parse(d);
                if (d != null && c.id.isEmpty()) c.id = d.optString("id", "");
                MAIN.post(() -> cb.ok(c));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-comment-add").start();
    }

    public static void momentCommentDel(String id, DoneCb cb) {
        final String auth = authToken();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("没有权限")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "momcommentdel").put("token", auth).put("id", id));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "moment-comment-del").start();
    }

    /** 关注名单里的一行：他和我之间是什么关系，决定按钮写「关注 / 已关注 / 互关 / 回关」 */
    public static class FollowUser {
        public String uid = "";
        public String name = "读者";
        public String avatar = "";
        public String role = "user";
        public String bio = "";
        public long createdAt;
        public boolean self;
        public boolean following;
        public boolean followedBy;
        public boolean mutual;
    }

    public static class FollowList {
        public String kind = "following";
        public final java.util.List<FollowUser> items = new ArrayList<>();
    }

    public interface FollowListCb {
        void ok(FollowList list);
        void fail(String message);
    }

    public static void followList(String uid, String kind, FollowListCb cb) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject().put("action", "followlist")
                        .put("uid", uid == null ? "" : uid)
                        .put("kind", "followers".equals(kind) ? "followers" : "following");
                String tk = Account.token();
                if (!tk.isEmpty()) body.put("token", tk);
                JSONObject d = call(body).optJSONObject("data");
                FollowList out = new FollowList();
                if (d != null) out.kind = d.optString("kind", "following");
                JSONArray arr = d == null ? null : d.optJSONArray("items");
                for (int i = 0; arr != null && i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    FollowUser f = new FollowUser();
                    f.uid = o.optString("uid", "");
                    f.name = o.optString("name", "读者");
                    f.avatar = o.optString("avatar", "");
                    f.role = o.optString("role", "user");
                    f.bio = o.optString("bio", "");
                    f.createdAt = o.optLong("createdAt", 0L);
                    f.self = o.optBoolean("self", false);
                    f.following = o.optBoolean("following", false);
                    f.followedBy = o.optBoolean("followedBy", false);
                    f.mutual = o.optBoolean("mutual", false);
                    out.items.add(f);
                }
                MAIN.post(() -> cb.ok(out));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "follow-list").start();
    }

    public static void follow(String uid, boolean on, DoneCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("登录后才能关注")); return; }
        new Thread(() -> {
            try {
                call(new JSONObject().put("action", "follow").put("token", auth)
                        .put("uid", uid).put("on", on));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "follow").start();
    }

    public static void getPrivacy(PrivacyCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("登录后才有隐私设置")); return; }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "privacy").put("token", auth));
                JSONObject d = res.optJSONObject("data");
                MAIN.post(() -> cb.ok(d == null ? new JSONObject() : d));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "privacy-get").start();
    }

    public static void setPrivacy(JSONObject set, PrivacyCb cb) {
        final String auth = Account.token();
        if (auth.isEmpty()) { MAIN.post(() -> cb.fail("登录后才有隐私设置")); return; }
        new Thread(() -> {
            try {
                JSONObject res = call(new JSONObject().put("action", "privacy")
                        .put("token", auth).put("set", set));
                JSONObject d = res.optJSONObject("data");
                MAIN.post(() -> cb.ok(d == null ? new JSONObject() : d));
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "privacy-set").start();
    }

    // ---------- 说说配图：切块上传，后端给一个公开地址 ----------
    public static String momentImageBegin(long size, String mime) throws Exception {
        JSONObject res = call(new JSONObject()
                .put("action", "momentimgbegin")
                .put("token", Account.token())
                .put("mime", mime)
                .put("size", size));
        JSONObject d = res.optJSONObject("data");
        String id = d == null ? "" : d.optString("fileId", "");
        if (id.isEmpty()) throw new Exception("图床没有返回文件号");
        return id;
    }

    public static void momentImageChunk(String fileId, int idx, String base64) throws Exception {
        call(new JSONObject()
                .put("action", "momentimgchunk")
                .put("token", Account.token())
                .put("fileId", fileId)
                .put("idx", idx)
                .put("data", base64));
    }

    static String msgOf(Exception e) { return msg(e); }

    private static String msg(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    /** 陌生人只准发一条：要继续聊得先互相关注。 */
    public static class NeedFollow extends Exception {
        public NeedFollow() {
            super("对方还没关注你，互关之后才能继续发消息");
        }
    }
}
