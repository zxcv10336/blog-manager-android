package io.github.zxcv10336.blogadmin;

import android.content.Context;

import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/** 统一的网络出口：可选手动代理（HTTP / SOCKS5），全部请求共用同一套超时。 */
public final class Net {

    private Net() {}

    public static OkHttpClient client(Context c) {
        return builder(c).build();
    }

    /** 下载大文件用：不设整体 callTimeout，只限制单次读写等待。 */
    public static OkHttpClient downloadClient(Context c) {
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

    public static String describe(Context c) {
        String raw = Prefs.get(c).proxy();
        return raw.isEmpty() ? "直连" : raw;
    }
}
