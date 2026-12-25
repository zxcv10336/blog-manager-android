package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

/**
 * 站点账号：与博客 /admin 后台共用同一套账号体系（CloudBase）。
 * 评论管理与发评论都靠这里保存的会话令牌；博主权限由服务端 role=admin 判定。
 */
public final class Account {

    public interface Done {
        void ok();
        void fail(String message);
    }

    /** 账号资料变了（登录、退出、改昵称/头像）就喊一声，界面自己重画，不用退出重进。 */
    public interface Watcher {
        void onAccountChanged();
    }

    private static final java.util.List<Watcher> WATCHERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void watch(Watcher w) {
        if (w != null && !WATCHERS.contains(w)) WATCHERS.add(w);
    }

    public static void unwatch(Watcher w) {
        WATCHERS.remove(w);
    }

    private static void fire() {
        if (WATCHERS.isEmpty()) return;
        MAIN.post(() -> {
            for (Watcher w : WATCHERS) {
                try { w.onAccountChanged(); } catch (Throwable ignored) { }
            }
        });
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static String token = "";
    private static String name = "";
    private static String email = "";
    private static String role = "user";
    private static String avatar = "";
    private static String bio = "";
    private static String uid = "";

    private Account() {}

    public static void init(Context ctx) {
        Prefs p = Prefs.get(ctx);
        token = p.accountToken();
        name = p.accountName();
        email = p.accountEmail();
        role = p.accountRole();
        avatar = p.accountAvatar();
        bio = p.accountBio();
        uid = p.accountUid();
    }

    public static boolean loggedIn() { return !token.isEmpty(); }

    public static boolean isAdmin() { return loggedIn() && "admin".equals(role); }

    /** 编辑：能审稿、删文章说说、拉黑禁言，但进不了账号库和站点设置。 */
    public static boolean isEditor() { return loggedIn() && "editor".equals(role); }

    /** 博主与编辑共有的后台动作。 */
    public static boolean canModerate() { return isAdmin() || isEditor(); }

    /** 只有博主能碰站点本身：后端地址、仪表盘、部署、友链、主题、账号等级。 */
    public static boolean canManageSite() { return isAdmin(); }

    public static String role() { init(App.ctx()); return role; }

    public static String roleLabel() {
        if (isAdmin()) return "博主";
        if (isEditor()) return "编辑";
        return loggedIn() ? "读者" : "";
    }

    public static String token() { return token; }

    public static String name() { init(App.ctx()); return name.isEmpty() ? Prefs.get(App.ctx()).commentName() : name; }

    public static String email() { return email.isEmpty() ? Prefs.get(App.ctx()).commentEmail() : email; }

    public static String displayName() { return loggedIn() ? name : ""; }

    public static String uid() { init(App.ctx()); return uid; }

    public static String avatar() { init(App.ctx()); return avatar; }

    public static String bio() { init(App.ctx()); return bio; }

    public static void login(Context ctx, String account, String password, Done cb) {
        init(ctx);
        new Thread(() -> {
            try {
                JSONObject body = merge(new JSONObject()
                        .put("action", "login")
                        .put("account", account)
                        .put("password", password));
                JSONObject res = Comments.call(body);
                JSONObject data = res.optJSONObject("data");
                JSONObject user = data == null ? null : data.optJSONObject("user");
                if (user == null) throw new Exception("登录返回异常");
                apply(ctx, data.optString("token"), user);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(Comments.msgOf(e)));
            }
        }, "account-login").start();
    }

    public static void register(Context ctx, String nick, String mail, String password, Done cb) {
        init(ctx);
        new Thread(() -> {
            try {
                JSONObject body = merge(new JSONObject()
                        .put("action", "register")
                        .put("name", nick)
                        .put("email", mail)
                        .put("password", password));
                JSONObject res = Comments.call(body);
                JSONObject data = res.optJSONObject("data");
                JSONObject user = data == null ? null : data.optJSONObject("user");
                if (user == null) throw new Exception("注册返回异常");
                apply(ctx, data.optString("token"), user);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(Comments.msgOf(e)));
            }
        }, "account-register").start();
    }

    /** 用本地令牌换一次最新资料，顺便确认登录是否过期。 */
    public static void refresh(Context ctx, Done cb) {
        init(ctx);
        if (!loggedIn()) {
            cb.fail("未登录");
            return;
        }
        new Thread(() -> {
            try {
                JSONObject res = Comments.call(new JSONObject()
                        .put("action", "me").put("token", token));
                JSONObject data = res.optJSONObject("data");
                JSONObject user = data == null ? null : data.optJSONObject("user");
                if (user == null) throw new Exception("登录已过期");
                role = user.optString("role", "user");
                name = user.optString("name", name);
                email = user.optString("email", email);
                avatar = user.optString("avatar", avatar);
                bio = user.optString("bio", bio);
                uid = user.optString("uid", uid);
                Prefs.get(ctx).saveAccount(token, name, email, role, avatar, bio, uid);
                fire();
                MAIN.post(cb::ok);
            } catch (Exception e) {
                Prefs.get(ctx).clearAccount();
                token = "";
                fire();
                MAIN.post(() -> cb.fail(Comments.msgOf(e)));
            }
        }, "account-me").start();
    }

    public static void changePassword(Context ctx, String oldPass, String newPass, Done cb) {
        init(ctx);
        if (!loggedIn()) {
            cb.fail("请先登录");
            return;
        }
        new Thread(() -> {
            try {
                Comments.call(new JSONObject()
                        .put("action", "password")
                        .put("token", token)
                        .put("oldPassword", oldPass)
                        .put("newPassword", newPass));
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(Comments.msgOf(e)));
            }
        }, "account-pass").start();
    }

    /** 修改昵称 / 自我介绍 / 头像（头像是压缩后的 data URL）。 */
    public static void updateProfile(Context ctx, String newName, String newBio, String newAvatar, Done cb) {
        init(ctx);
        if (!loggedIn()) {
            cb.fail("请先登录");
            return;
        }
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "profile")
                        .put("token", token)
                        .put("name", newName)
                        .put("bio", newBio);
                if (newAvatar != null) body.put("avatar", newAvatar);
                JSONObject res = Comments.call(body);
                JSONObject data = res.optJSONObject("data");
                JSONObject user = data == null ? null : data.optJSONObject("user");
                if (user != null) {
                    name = user.optString("name", name);
                    avatar = user.optString("avatar", avatar);
                    bio = user.optString("bio", bio);
                    Prefs.get(ctx).saveAccount(token, name, email, role, avatar, bio);
                }
                fire();
                MAIN.post(cb::ok);
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(Comments.msgOf(e)));
            }
        }, "account-profile").start();
    }

    public static void logout(Context ctx) {
        final String t = token;
        token = "";
        name = "";
        email = "";
        role = "user";
        avatar = "";
        bio = "";
        Prefs.get(ctx).clearAccount();
        fire();
        BgPoll.cancel(ctx);
        CallService.stop(ctx);
        if (t.isEmpty()) return;
        new Thread(() -> {
            try {
                Comments.call(new JSONObject().put("action", "logout").put("token", t));
            } catch (Exception ignored) {
            }
        }, "account-logout").start();
    }

    private static void apply(Context ctx, String newToken, JSONObject user) {
        token = newToken == null ? "" : newToken;
        // 登录了就把后台来电看守拉起来：退到后台也得听得见
        CallService.start(ctx);
        name = user.optString("name", "");
        email = user.optString("email", "");
        role = user.optString("role", "user");
        avatar = user.optString("avatar", "");
        bio = user.optString("bio", "");
        uid = user.optString("uid", "");
        Prefs.get(ctx).saveAccount(token, name, email, role, avatar, bio, uid);
        fire();
    }

    /** 把设备来源（IP/归属地/时区/UA）合并进请求体，后台账号里就能看到注册与登录位置。 */
    private static JSONObject merge(JSONObject body) {
        try {
            JSONObject geo = Comments.geoJson();
            java.util.Iterator<String> it = geo.keys();
            while (it.hasNext()) {
                String k = it.next();
                if (!body.has(k)) body.put(k, geo.get(k));
            }
        } catch (Exception ignored) {
        }
        return body;
    }
}
