package io.github.zxcv10336.blogadmin;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 后端清单。
 *
 * 评论、私信、投稿、友链这些要“服务端”的东西，统一走同一套 JSON 协议
 * （POST {action: "list" / "add" / …}），所以换后端只需要换一个地址：
 * CloudBase 云函数、Supabase Edge Function、Cloudflare Worker 都能接。
 * 这里负责记住地址、探测存活、以及在主后端停服时自动换下一个。
 */
public final class Backends {

    public static final int UNKNOWN = 0;
    public static final int OK = 1;
    public static final int DOWN = 2;
    public static final int EMPTY = 3;

    /** 一套后端。 */
    public static class B {
        public String id = "";
        public String name = "";
        public String url = "";
        /** cloudbase / edge / abacus */
        public String kind = "edge";
        public int status = UNKNOWN;
        public String note = "";

        public boolean configured() {
            return url != null && (url.startsWith("http://") || url.startsWith("https://"));
        }

        public String statusText() {
            if (!configured()) return "未配置";
            if (status == OK) return "运行正常";
            if (status == DOWN) return note.isEmpty() ? "连不上" : note;
            return "还没测";
        }
    }

    public interface Cb {
        void done(List<B> list);
    }

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build();

    private Backends() {
    }

    /** 出厂清单：CloudBase 默认带上编译进包的地址，另外两套等填 URL。 */
    public static List<B> defaults() {
        List<B> out = new ArrayList<>();
        out.add(make("supabase", "Supabase", BuildConfig.COMMENTS_API, "edge"));
        out.add(make("cloudbase", "CloudBase（腾讯云）", BuildConfig.COMMENTS_API2, "cloudbase"));
        out.add(make("worker", "Cloudflare Worker", "", "edge"));
        out.add(make("abacus", "abacus（浏览量）", "https://abacus.jasoncameron.dev", "abacus"));
        return out;
    }

    private static B make(String id, String name, String url, String kind) {
        B b = new B();
        b.id = id;
        b.name = name;
        b.url = url == null ? "" : url.trim();
        b.kind = kind;
        return b;
    }

    /** 已保存的清单，缺的用出厂值补上（以后加新后端也不用清数据）。 */
    public static List<B> list(Context ctx) {
        List<B> base = defaults();
        String raw = Prefs.get(ctx).backends();
        try {
            JSONArray arr = new JSONArray(raw == null || raw.isEmpty() ? "[]" : raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                B hit = null;
                for (B b : base) if (b.id.equals(id)) hit = b;
                if (hit == null) {
                    hit = make(id, o.optString("name", id), "", "edge");
                    base.add(hit);
                }
                String url = o.optString("url", "");
                if (!url.isEmpty()) hit.url = url;
                String name = o.optString("name", "");
                if (!name.isEmpty()) hit.name = name;
            }
        } catch (Exception ignored) {
        }
        for (B b : base) if (!b.configured()) b.status = EMPTY;
        return base;
    }

    public static void save(Context ctx, List<B> list) {
        JSONArray arr = new JSONArray();
        for (B b : list) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", b.id);
                o.put("name", b.name);
                o.put("url", b.url);
            } catch (Exception ignored) {
            }
            arr.put(o);
        }
        Prefs.get(ctx).saveBackends(arr.toString());
    }

    public static B byId(Context ctx, String id) {
        for (B b : list(ctx)) if (b.id.equals(id)) return b;
        return null;
    }

    /** 当前在用的那套；没指定过就挑第一个能用的。 */
    public static B active(Context ctx) {
        List<B> all = list(ctx);
        String id = Prefs.get(ctx).activeBackend();
        for (B b : all) if (b.id.equals(id) && b.configured()) return b;
        for (B b : all) if (b.configured() && !"abacus".equals(b.kind)) return b;
        for (B b : all) if (b.configured()) return b;
        return null;
    }

    public static void setActive(Context ctx, String id) {
        Prefs.get(ctx).setActiveBackend(id);
    }

    /** 自动换后端：主的那套不可用了，按顺序找下一套能用的。 */
    public static List<B> candidates(Context ctx) {
        List<B> all = list(ctx);
        B act = active(ctx);
        List<B> out = new ArrayList<>();
        if (act != null && act.configured() && !"abacus".equals(act.kind)) out.add(act);
        for (B b : all) {
            if (!b.configured() || "abacus".equals(b.kind)) continue;
            if (act != null && b.id.equals(act.id)) continue;
            out.add(b);
        }
        return out;
    }

    /** 停服、连不上这类“换一个也许就行”的错。 */
    public static boolean isDown(Throwable e) {
        if (e == null) return false;
        if (e instanceof IOException) return true;
        String m = e.getMessage() == null ? "" : e.getMessage();
        return m.contains("ENV_ABNORMAL") || m.contains("服务无响应")
                || m.contains("Failed to connect") || m.contains("timeout")
                || m.contains("timed out") || m.contains("Unable to resolve host");
    }

    public static void mark(Context ctx, String id, int status, String note) {
        B b = byId(ctx, id);
        if (b == null) return;
        b.status = status;
        b.note = note == null ? "" : note;
        // 状态只是内存里的探测结果，不落盘，避免下次启动还显示旧结论
    }

    /** 探一遍所有后端，结果回主线程。 */
    public static void probeAll(Context ctx, Cb cb) {
        final List<B> all = list(ctx);
        new Thread(() -> {
            for (B b : all) probe(b);
            U.ui(() -> cb.done(all));
        }, "backend-probe").start();
    }

    public static void probeOne(Context ctx, B b, Runnable after) {
        new Thread(() -> {
            probe(b);
            U.ui(after);
        }, "backend-probe").start();
    }

    private static void probe(B b) {
        if (!b.configured()) {
            b.status = EMPTY;
            b.note = "";
            return;
        }
        if ("abacus".equals(b.kind)) {
            // 计数服务：/get 未创建过会 404，只要不是连不上就算活着
            try {
                Request req = new Request.Builder()
                        .url(b.url + "/get/zxcv10336/site-total")
                        .header("User-Agent", "Yunshangyi-BlogAdmin")
                        .build();
                try (Response r = CLIENT.newCall(req).execute()) {
                    b.status = r.code() < 500 ? OK : DOWN;
                    b.note = b.status == OK ? "" : "HTTP " + r.code();
                }
            } catch (Exception e) {
                b.status = DOWN;
                b.note = "连不上";
            }
            return;
        }

        String body = "cloudbase".equals(b.kind)
                ? "{\"action\":\"viewstat\"}" : "{\"action\":\"ping\"}";
        try {
            Request req = new Request.Builder()
                    .url(b.url + "?_t=" + System.currentTimeMillis())
                    .post(RequestBody.create(JSON, body))
                    .addHeader("Content-Type", "application/json")
                    .build();
            try (Response r = CLIENT.newCall(req).execute()) {
                String text = r.body() == null ? "" : r.body().string();
                if (text.isEmpty()) {
                    b.status = DOWN;
                    b.note = "空响应（HTTP " + r.code() + "）";
                    return;
                }
                if (text.contains("ENV_ABNORMAL")) {
                    b.status = DOWN;
                    b.note = "已停服";
                    return;
                }
                JSONObject json = new JSONObject(text);
                if (json.optBoolean("ok") || json.has("data")) {
                    b.status = OK;
                    b.note = "";
                } else {
                    b.status = DOWN;
                    b.note = json.optString("message", json.optString("error", "返回异常"));
                }
            }
        } catch (Exception e) {
            b.status = DOWN;
            b.note = "连不上";
        }
    }
}
