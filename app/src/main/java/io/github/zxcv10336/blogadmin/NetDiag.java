package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** 依次检查 DNS、443 端口、HTTPS，帮助判断是域名被拦、端口不通还是代理没生效。 */
public final class NetDiag {

    public interface Cb {
        void done(String report);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private NetDiag() {}

    public static void run(Context ctx, Cb cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            sb.append("代理：").append(Net.describe(app)).append("\n\n");
            check(app, sb, "github.com", "https://github.com/");
            sb.append('\n');
            check(app, sb, "api.github.com", "https://api.github.com/rate_limit");
            sb.append('\n');
            if (Prefs.get(app).proxy().isEmpty()) {
                sb.append("提示：两项都失败时，先在「部署 → 高级设置」填代理地址。\n")
                  .append("Clash 一般是 http://127.0.0.1:7890，\n")
                  .append("v2rayNG 一般是 socks5://127.0.0.1:10808。");
            } else {
                sb.append("已配置代理。若仍失败，确认代理软件正在运行，且允许本机（127.0.0.1）连接。");
            }
            String report = sb.toString();
            MAIN.post(() -> cb.done(report));
        }, "net-diag").start();
    }

    private static void check(Context app, StringBuilder sb, String host, String url) {
        sb.append(host).append('\n');
        sb.append("  DNS：").append(dns(host)).append('\n');
        sb.append("  443：").append(tcp(host)).append('\n');
        sb.append("  HTTPS：").append(https(app, url)).append('\n');
    }

    private static String dns(String host) {
        final String[] out = {"查询中"};
        Thread t = new Thread(() -> {
            try {
                InetAddress[] all = InetAddress.getAllByName(host);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(all.length, 3); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(all[i].getHostAddress());
                }
                out[0] = sb.length() == 0 ? "无结果" : sb.toString();
            } catch (Exception e) {
                out[0] = "失败（" + e.getClass().getSimpleName() + "）";
            }
        });
        t.start();
        try {
            t.join(6000);
        } catch (InterruptedException ignored) {
        }
        return t.isAlive() ? "超时" : out[0];
    }

    private static String tcp(String host) {
        long start = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, 443), 6000);
            return "通（" + (System.currentTimeMillis() - start) + "ms）";
        } catch (Exception e) {
            return "不通（" + e.getClass().getSimpleName() + "）";
        }
    }

    private static String https(Context app, String url) {
        long start = System.currentTimeMillis();
        OkHttpClient client = Net.client(app);
        Request req = new Request.Builder().url(url).header("User-Agent", "BlogManager-Diag").build();
        try (Response r = client.newCall(req).execute()) {
            return "HTTP " + r.code() + "（" + (System.currentTimeMillis() - start) + "ms）";
        } catch (Exception e) {
            return "失败（" + e.getClass().getSimpleName() + "）";
        }
    }
}
