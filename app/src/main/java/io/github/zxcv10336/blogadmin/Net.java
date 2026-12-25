package io.github.zxcv10336.blogadmin;

import android.content.Context;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/**
 * 统一的网络出口：可选手动代理（HTTP / SOCKS5），全部请求共用同一套超时。
 *
 * 客户端按「代理配置」缓存复用：OkHttpClient 自带连接池和线程池，每请求 new 一个
 * 等于每次都重新 TCP + TLS 握手、重建线程池，页面切换会明显发钝。这里只建一次。
 */
public final class Net {

    private Net() {}

    private static volatile OkHttpClient base;
    private static volatile String baseKey = "";
    private static volatile OkHttpClient dl;
    private static volatile String dlKey = "";

    /** 普通接口：连接池 8 条、5 分钟空闲回收，读超时 25s。 */
    public static OkHttpClient client(Context c) {
        String key = key(c);
        OkHttpClient k = base;
        if (k != null && key.equals(baseKey)) return k;
        synchronized (Net.class) {
            if (base == null || !key.equals(baseKey)) {
                base = builder(c).connectionPool(new okhttp3.ConnectionPool(8, 5, TimeUnit.MINUTES)).build();
                baseKey = key;
            }
            return base;
        }
    }

    /** 下载大文件用：不设整体 callTimeout，只限制单次读写等待。 */
    public static OkHttpClient downloadClient(Context c) {
        String key = "dl|" + key(c);
        OkHttpClient k = dl;
        if (k != null && key.equals(dlKey)) return k;
        synchronized (Net.class) {
            if (dl == null || !key.equals(dlKey)) {
                dl = buildDownload(c);
                dlKey = key;
            }
            return dl;
        }
    }

    private static String key(Context c) {
        return Prefs.get(c).proxy();
    }

    private static OkHttpClient buildDownload(Context c) {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                // 分段下载要同时开多条连接，池子小了会排队重连
                .connectionPool(new okhttp3.ConnectionPool(12, 5, TimeUnit.MINUTES))
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true);
        Proxy proxy = proxy(c);
        if (proxy != null) b.proxy(proxy);
        return b.build();
    }

    public static OkHttpClient.Builder builder(Context c) {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(40, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true);
        Proxy proxy = proxy(c);
        if (proxy != null) b.proxy(proxy);
        return b;
    }

    /** 解析设置里的代理字符串，格式不对或为空返回 null（直连）。 */
    public static Proxy proxy(Context c) {
        String raw = Prefs.get(c).proxy();
        if (raw.isEmpty()) return null;
        String s = raw.trim();
        Proxy.Type type = Proxy.Type.HTTP;
        if (s.startsWith("socks5://")) {
            type = Proxy.Type.SOCKS;
            s = s.substring("socks5://".length());
        } else if (s.startsWith("socks://")) {
            type = Proxy.Type.SOCKS;
            s = s.substring("socks://".length());
        } else if (s.startsWith("http://")) {
            s = s.substring("http://".length());
        }
        int idx = s.lastIndexOf(':');
        if (idx <= 0 || idx == s.length() - 1) return null;
        try {
            String host = s.substring(0, idx);
            int port = Integer.parseInt(s.substring(idx + 1));
            return new Proxy(type, new InetSocketAddress(host, port));
        } catch (Exception e) {
            return null;
        }
    }

    /** 有没有可用的网络。断网时立刻给出结论，别让请求干等到超时。 */
    public static boolean online(Context c) {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager)
                    c.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return true;
            android.net.NetworkInfo ni = cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) {
            // 拿不到状态就当有网，交给真正的请求去判
            return true;
        }
    }

    public static String describe(Context c) {
        String raw = Prefs.get(c).proxy();
        return raw.isEmpty() ? "直连" : raw;
    }
}
