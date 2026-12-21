package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

import okhttp3.FormBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * GitHub 设备码登录（OAuth Device Flow）：不用手填 Token。
 * App 拿到一个 8 位码，用户在 github.com/login/device 输入并授权，App 轮询拿 token。
 * 只需要 public client_id，不需要 client_secret。
 */
public final class DeviceLogin {

    /** 可在高级设置里换成自己 OAuth App 的 Client ID。 */
    public static final String DEFAULT_CLIENT_ID = "178c6fc778ccc68e1d6a";
    private static final String SCOPE = "repo workflow write:discussion";

    public interface Callback {
        void onCode(String userCode, String verifyUrl);

        void onToken(String token);

        void onError(String message);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final OkHttpClient http;

    public DeviceLogin(Context context) {
        this.http = Net.client(context.getApplicationContext());
    }

    private volatile boolean cancelled = false;
    private volatile long slowDown = 0;

    public void cancel() {
        cancelled = true;
    }

    public void start(String clientId, Callback cb) {
        final String cid = (clientId == null || clientId.trim().isEmpty()) ? DEFAULT_CLIENT_ID : clientId.trim();
        new Thread(() -> {
            try {
                JSONObject code = post("https://github.com/login/device/code",
                        new FormBody.Builder()
                                .add("client_id", cid)
                                .add("scope", SCOPE)
                                .build());
                if (code == null) {
                    ui(cb, "GitHub 返回了无法解析的内容，检查网络或代理是否正常");
                    return;
                }
                String deviceCode = code.optString("device_code", "");
                String userCode = code.optString("user_code", "");
                if (deviceCode.isEmpty() || userCode.isEmpty()) {
                    String why = code.optString("error_description",
                            code.optString("error", ""));
                    ui(cb, why.isEmpty() ? "GitHub 没有返回设备码，请稍后再试" : "GitHub 返回：" + why);
                    return;
                }
                String uri = code.optString("verification_uri", "https://github.com/login/device");
                int interval = Math.max(5, code.optInt("interval", 5));
                long expireAt = System.currentTimeMillis() + code.optLong("expires_in", 900) * 1000L;

                main.post(() -> cb.onCode(userCode, uri));

                while (!cancelled && System.currentTimeMillis() < expireAt) {
                    Thread.sleep((interval + slowDown) * 1000L);
                    if (cancelled) return;
                    JSONObject res = post("https://github.com/login/oauth/access_token",
                            new FormBody.Builder()
                                    .add("client_id", cid)
                                    .add("device_code", deviceCode)
                                    .add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                                    .build());
                    if (res == null) continue;
                    String token = res.optString("access_token", "");
                    if (!token.isEmpty()) {
                        final String t = token;
                        main.post(() -> cb.onToken(t));
                        return;
                    }
                    String err = res.optString("error", "");
                    if ("authorization_pending".equals(err)) continue;
                    if ("slow_down".equals(err)) {
                        slowDown += 5;
                        continue;
                    }
                    if ("expired_token".equals(err)) {
                        ui(cb, "设备码过期了，重新点一次登录");
                        return;
                    }
                    if ("access_denied".equals(err)) {
                        ui(cb, "授权被取消");
                        return;
                    }
                    ui(cb, "登录失败：" + (err.isEmpty() ? res.toString() : err));
                    return;
                }
            } catch (IOException e) {
                ui(cb, friendly(e) + "（也可先手动粘贴 Token）");
            } catch (Exception e) {
                ui(cb, "登录出错：" + (e.getMessage() == null ? e.toString() : e.getMessage()));
            }
        }).start();
    }

    private static String friendly(IOException e) {
        if (e instanceof UnknownHostException) return "解析不到 github.com，域名被拦截或 DNS 异常";
        if (e instanceof SocketTimeoutException) return "连接 github.com 超时，网络不通或需要代理";
        String m = e.getMessage();
        return "连不上 github.com" + (m == null || m.isEmpty() ? "" : "：" + m);
    }

    private void ui(Callback cb, String msg) {
        main.post(() -> cb.onError(msg));
    }

    private JSONObject post(String url, RequestBody body) throws IOException {
        Request req = new Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "yunshangyi-blog-admin")
                .post(body)
                .build();
        try (Response r = http.newCall(req).execute()) {
            String s = r.body() == null ? "" : r.body().string();
            if (s.isEmpty()) return null;
            try {
                return new JSONObject(s);
            } catch (Exception e) {
                return null;
            }
        }
    }
}
