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

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static String token = "";
    private static String name = "";
    private static String email = "";
    private static String role = "user";

    private Account() {}

    public static void init(Context ctx) {
        Prefs p = Prefs.get(ctx);
        token = p.accountToken();
        name = p.accountName();
        email = p.accountEmail();
        role = p.accountRole();
    }

    public static boolean loggedIn() { return !token.isEmpty(); }

    public static boolean isAdmin() { return loggedIn() && "admin".equals(role); }

    public static String token() { return token; }

    public static String name() { return name.isEmpty() ? Prefs.get(App.ctx()).commentName() : name; }

    public static String email() { return email.isEmpty() ? Prefs.get(App.ctx()).commentEmail() : email; }

    public static String displayName() { return loggedIn() ? name : ""; }

    public static void login(Context ctx, String account, String password, Done cb) {
        init(ctx);
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "login")
                        .put("account", account)
                        .put("password", password);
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
                JSONObject body = new JSONObject()
                        .put("action", "register")
                        .put("name", nick)
                        .put("email", mail)
                        .put("password", password);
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
                Prefs.get(ctx).saveAccount(token, name, email, role);
                MAIN.post(cb::ok);
            } catch (Exception e) {
                Prefs.get(ctx).clearAccount();
                token = "";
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

    public static void logout(Context ctx) {
        final String t = token;
        token = "";
        name = "";
        email = "";
        role = "user";
        Prefs.get(ctx).clearAccount();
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
        name = user.optString("name", "");
        email = user.optString("email", "");
        role = user.optString("role", "user");
        Prefs.get(ctx).saveAccount(token, name, email, role);
    }
}
