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

    public static final String API =
            "https://blog-comments-d2gksh59ma1ca2251-1302066905.ap-shanghai.app.tcloudbase.com/comments";

    /** 仅编译进自用包；开源包里为空，管理接口直接拒绝。 */
    static final String ADMIN_TOKEN = BuildConfig.COMMENTS_TOKEN;

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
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

    /** 管理操作走登录账号；未登录时回退到自用包里编译的管理令牌。 */
    public static String authToken() {
        if (Account.loggedIn()) return Account.token();
        return ADMIN_TOKEN;
    }

    public static boolean hasAdmin() {
        return Account.isAdmin() || !ADMIN_TOKEN.isEmpty();
    }

    /** 文章路径形如 /blog/novel-writer-android/，与站点 location.pathname 一致。 */
    public static String pageOf(String sourcePath, String permalink) {
        if (permalink != null && permalink.startsWith("/")) {
            return permalink.endsWith("/") ? permalink : permalink + "/";
        }
        String p = sourcePath == null ? "" : sourcePath;
        int slash = p.lastIndexOf('/');
        String slug = slash >= 0 ? p.substring(slash + 1) : p;
        if (slug.endsWith(".md")) slug = slug.substring(0, slug.length() - 3);
        return "/blog/" + slug + "/";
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
            } catch (Exception e) {
                MAIN.post(() -> cb.fail(msg(e)));
            }
        }, "comments-load").start();
    }

    public static void post(Context ctx, String page, String name, String email, String content, OneCb cb) {
        new Thread(() -> {
            try {
                JSONObject body = new JSONObject()
                        .put("action", "add")
                        .put("page", page)
                        .put("name", name)
                        .put("email", email)
                        .put("content", content);
                if (Account.loggedIn()) body.put("token", Account.token());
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

    static JSONObject call(JSONObject body) throws Exception {
        Request req = new Request.Builder()
                .url(API)
                .post(RequestBody.create(JSON, body.toString()))
                .addHeader("Content-Type", "application/json")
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
        return it;
    }

    static String msgOf(Exception e) { return msg(e); }

    private static String msg(Exception e) {
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }
}
