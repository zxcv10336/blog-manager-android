package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 依次检查 DNS、443 端口、HTTPS，帮助判断是域名被拦、端口不通还是代理没生效。
 * 全部并发跑、每项都有硬超时：以前串行等 DNS，一步就能卡二十秒，点上去像没反应。
 */
public final class NetDiag {

    public interface Cb {
        void done(String report);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private NetDiag() {}

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build();

    private static final String[] HOSTS = {"github.com", "api.github.com"};
    private static final String[] URLS = {"https://github.com/", "https://api.github.com/rate_limit"};

    public static void run(Context ctx, Cb cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            final String[][] rows = new String[HOSTS.length][];
            ExecutorService pool = Executors.newFixedThreadPool(HOSTS.length * 3);
            final CountDownLatch latch = new CountDownLatch(HOSTS.length * 3);
            for (int i = 0; i < HOSTS.length; i++) {
                final int idx = i;
                final String host = HOSTS[i];
                final String url = URLS[i];
                rows[idx] = new String[]{"查询中", "连接中", "请求中"};
                pool.execute(() -> {
                    try {
                        rows[idx][0] = dns(host);
                    } finally {
                        latch.countDown();
                    }
                });
                pool.execute(() -> {
                    try {
                        rows[idx][1] = tcp(host);
                    } finally {
                        latch.countDown();
                    }
                });
                pool.execute(() -> {
                    try {
                        rows[idx][2] = https(app, url);
                    } finally {
                        latch.countDown();
                    }
                });
            }
            try {
                latch.await(14, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
            pool.shutdownNow();

            StringBuilder sb = new StringBuilder();
            sb.append("代理：").append(Net.describe(app)).append("\n\n");
            for (int i = 0; i < HOSTS.length; i++) {
                sb.append(HOSTS[i]).append('\n');
                sb.append("  DNS：").append(rows[i][0]).append('\n');
                sb.append("  443：").append(rows[i][1]).append('\n');
                sb.append("  HTTPS：").append(rows[i][2]).append('\n');
                if (i + 1 < HOSTS.length) sb.append('\n');
            }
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

    /** DNS 放进带超时的线程：系统解析器被拦时会卡住，不能让它拖死整个检测。 */
    private static String dns(String host) {
        final String[] out = {"超时"};
        Thread t = new Thread(() -> {
            try {
                InetAddress[] all = InetAddress.getAllByName(host);
                List<String> ips = new ArrayList<>();
                for (int i = 0; i < Math.min(all.length, 3); i++) ips.add(all[i].getHostAddress());
                out[0] = ips.isEmpty() ? "无结果" : String.join(", ", ips);
            } catch (Exception e) {
                out[0] = "失败（" + e.getClass().getSimpleName() + "）";
            }
        }, "diag-dns");
        t.setDaemon(true);
        t.start();
        try {
            t.join(4000);
        } catch (InterruptedException ignored) {
        }
        return out[0];
    }

    private static String tcp(String host) {
        long start = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, 443), 4000);
            return "通，耗时 " + (System.currentTimeMillis() - start) + " ms";
        } catch (Exception e) {
            return "不通（" + e.getClass().getSimpleName() + "）";
        }
    }

    private static String https(Context app, String url) {
        long start = System.currentTimeMillis();
        try (Response resp = CLIENT.newCall(new Request.Builder().url(url).get().build()).execute()) {
            return "HTTP " + resp.code() + "，耗时 " + (System.currentTimeMillis() - start) + " ms";
        } catch (Exception e) {
            return "失败（" + e.getClass().getSimpleName() + "）";
        }
    }
}
