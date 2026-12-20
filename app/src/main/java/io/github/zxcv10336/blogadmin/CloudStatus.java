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
 * 云开发环境的用量看板。
 *
 * 数据来自站点上的一份 JSON（/status/cloudbase.json），由仓库的
 * 「Refresh CloudBase usage」工作流定时抓腾讯云接口后写进去。
 * 后端挂掉的时候这份文件还能读，正好用来看「为什么挂」。
 *
 * 同时还会实时探一下评论后端，判断环境是不是真的在服务，
 * 免得额度早就用完了、卡片上还写着「运行正常」。
 */
public final class CloudStatus {

    public static final class Item {
        public String name = "";
        public double points;
        public String usage = "";
    }

    public static final class Info {
        public long updated;
        public double quota;
        public double used;
        public double over;
        public String state = "";
        public String cycleStart = "";
        public String cycleEnd = "";
        public String pkg = "";
        public String expire = "";
        /** 原始 JSON，拿去缓存 */
        public String raw;
        public final List<Item> items = new ArrayList<>();

        public boolean hasData() {
            return quota > 0 || used > 0;
        }

        /** 额度层面的结论：已经超额。 */
        public boolean overQuota() {
            return hasData() && quota > 0 && used >= quota;
        }
    }

    /** backend：ok 正常 / suspended 环境停服 / error 业务报错 / down 连不上 / off 没配后端 */
    public interface Callback {
        void onDone(Info info, String backend);
    }

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .build();

    private CloudStatus() {}

    public static String url(Context c) {
        String site = Prefs.get(c).site();
        if (site == null || site.isEmpty()) return "";
        while (site.endsWith("/")) site = site.substring(0, site.length() - 1);
        return site + "/status/cloudbase.json";
    }

    /** 上次成功拿到的数据，先拿来占位，避免卡片空着。 */
    public static Info cached(Context c) {
        String raw = Prefs.get(c).cloudJson();
        return raw == null || raw.isEmpty() ? null : parse(raw);
    }

    public static void refresh(Context c, Callback cb) {
        final Context app = c.getApplicationContext();
        new Thread(() -> {
            Info info = fetch(c);
            if (info != null && info.raw != null) Prefs.get(app).saveCloudJson(info.raw);
            if (info == null) info = cached(app);
            String backend = probe(c);
            final Info out = info == null ? new Info() : info;
            MAIN.post(() -> cb.onDone(out, backend));
        }).start();
    }

    private static Info fetch(Context c) {
        String u = url(c);
        if (u.isEmpty()) return null;
        Request req = new Request.Builder()
                .url(u + "?v=" + System.currentTimeMillis())
                .addHeader("Cache-Control", "no-cache")
                .build();
        try (Response resp = Net.client(c).newCall(req).execute()) {
            if (!resp.isSuccessful() || resp.body() == null) return null;
            Info info = parse(resp.body().string());
            return info;
        } catch (Exception e) {
            return null;
        }
    }

    private static Info parse(String text) {
        try {
            JSONObject j = new JSONObject(text);
            Info info = new Info();
            info.raw = text;
            info.updated = j.optLong("updated");
            info.quota = j.optDouble("quota", 0);
            info.used = j.optDouble("used", 0);
            info.over = j.optDouble("over", 0);
            info.state = j.optString("state", "");
            info.cycleStart = j.optString("cycleStart", "");
            info.cycleEnd = j.optString("cycleEnd", "");
            info.pkg = j.optString("package", "");
            info.expire = j.optString("expire", "");
            JSONArray arr = j.optJSONArray("items");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Item it = new Item();
                    it.name = o.optString("name", "");
                    it.points = o.optDouble("points", 0);
                    it.usage = o.optString("usage", "");
                    if (!it.name.isEmpty()) info.items.add(it);
                }
            }
            return info;
        } catch (Exception e) {
            return null;
        }
    }

    /** 把平台返回的英文错误码翻成人话，弹窗里别再甩 ENV_ABNORMAL 给读者看。 */
    public static String friendly(String message) {
        String m = message == null ? "" : message.trim();
        if (m.contains("ENV_ABNORMAL") || m.contains("Env status is not normal")
                || m.contains("ENV_SUSPENDED") || m.contains("ENV_ISOLATED")
                || m.contains("Environment is isolated")) {
            return "云开发环境已停服：体验版每月 3000 资源点，用完后免费版不支持按量续费。"
                    + "去「我的 → 站点设置 → 云服务」看用量，升级套餐后立刻恢复。";
        }
        return m;
    }

    /** 真连一次后端：能回 ok 就是活着，回 ENV_ABNORMAL 就是环境被停。 */
    public static String probe(Context c) {
        if (!Comments.configured()) return "off";
        RequestBody body = RequestBody.create(JSON, "{\"action\":\"friendlist\"}");
        Request req = new Request.Builder()
                .url(Comments.API + "?probe=" + System.currentTimeMillis())
                .post(body)
                .addHeader("Content-Type", "application/json")
                .addHeader("Cache-Control", "no-cache")
                .build();
        try (Response resp = CLIENT.newCall(req).execute()) {
            String text = resp.body() == null ? "" : resp.body().string();
            if (text.contains("ENV_ABNORMAL") || text.contains("ENV_SUSPENDED")
                    || text.contains("ENV_ISOLATED")) {
                return "suspended";
            }
            if (text.contains("\"ok\":true") || text.contains("\"ok\": true")) return "ok";
            return "error";
        } catch (Exception e) {
            return "down";
        }
    }
}
