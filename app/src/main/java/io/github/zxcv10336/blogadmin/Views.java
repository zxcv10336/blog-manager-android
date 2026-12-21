package io.github.zxcv10336.blogadmin;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 浏览量计数。
 *
 * 站点和 App 共用一份账：都打 abacus 这个免费的公共计数器，不用自建服务器。
 * 键名由页面路径推出来（/blog/bizhi-shuping/ → blog-bizhi-shuping），
 * 规则和主题里的 live.js 完全一致，所以网页上加的数、App 里加的数是同一个。
 */
public final class Views {

    private static final String BASE = "https://abacus.jasoncameron.dev";
    private static final String NS = "zxcv10336";

    private static final Set<String> SEEN = new HashSet<>();
    private static OkHttpClient http;

    private Views() {
    }

    public interface Cb {
        void ok(int count);

        void fail(String message);
    }

    /** 和 live.js 的 norm() 一致：去掉查询串，补斜杠。 */
    public static String normalize(String raw) {
        if (raw == null) return "/";
        String s = raw;
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int h = s.indexOf('#');
        if (h >= 0) s = s.substring(0, h);
        if (s.isEmpty()) s = "/";
        if (s.charAt(0) != '/') s = "/" + s;
        while (s.contains("//")) s = s.replace("//", "/");
        if (!s.endsWith("/") && !s.matches(".*\\.[a-zA-Z0-9]+$")) s = s + "/";
        return s;
    }

    /** 和 live.js 的 keyOf() 一致：只留小写字母、数字、短横。 */
    public static String keyOf(String path) {
        String s = normalize(path).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        s = s.replaceAll("^-+", "").replaceAll("-+$", "");
        if (s.isEmpty()) s = "home";
        return s.length() > 60 ? s.substring(0, 60) : s;
    }

    /** 读一个数，不动它。 */
    public static int get(String path) {
        return call("get", keyOf(path));
    }

    public static int getTotal() {
        return call("get", "site-total");
    }

    /** 记一次浏览，返回加完之后的数。 */
    public static int hit(String path) {
        return call("hit", keyOf(path));
    }

    /**
     * 本次进程里第一次打开这篇才计数，之后只读；回调里给的是当前数字。
     */
    public static void hitOnce(String path, final Cb cb) {
        final String key = keyOf(path);
        final boolean first;
        synchronized (SEEN) {
            first = SEEN.add("hit:" + key);
        }
        new Thread(() -> {
            if (first) {
                int n = call("hit", key);
                int total = call("hit", "site-total");
                if (n > 0 || total > 0) {
                    post(() -> cb.ok(n));
                    return;
                }
                post(() -> cb.fail("计数服务没响应"));
                return;
            }
            int n = call("get", key);
            if (n > 0) {
                post(() -> cb.ok(n));
            } else {
                post(() -> cb.fail("还没数到"));
            }
        }, "views-hit").start();
    }

    private static void post(Runnable r) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    private static int call(String op, String key) {
        try {
            if (http == null) {
                http = new OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(12, TimeUnit.SECONDS)
                        .build();
            }
            Request req = new Request.Builder()
                    .url(BASE + "/" + op + "/" + NS + "/" + key)
                    .header("User-Agent", "Yunshangyi-BlogAdmin")
                    .header("Cache-Control", "no-store")
                    .build();
            try (Response r = http.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) return 0;
                String body = r.body().string();
                try {
                    return new org.json.JSONObject(body).optInt("value", 0);
                } catch (Exception e) {
                    return 0;
                }
            }
        } catch (Exception e) {
            return 0;
        }
    }
}
