package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 检查 GitHub Release / 多线程下载更新包 / 拉起系统安装器。
 * 不依赖仓库配置，更新源固定为本项目自己的开源仓库。
 */
public final class UpdateManager {

    /**
     * 带后端配置的包走自己的私有仓库（只放带后端包，陌生人看不到也下不到），
     * 去后端包走公开的开源仓库。两条渠道互不串包。
     */
    public static final boolean SELF_USE = !BuildConfig.COMMENTS_API.isEmpty();
    public static final String REPO_NAME = SELF_USE
            ? BuildConfig.UPDATE_REPO_SELFUSE : BuildConfig.UPDATE_REPO_OSS;
    private static final String GITHUB_API = "https://api.github.com/";
    public static final String REPO_URL = "https://github.com/" + BuildConfig.UPDATE_OWNER + "/" + REPO_NAME;
    private static final String LATEST_API = "https://api.github.com/repos/"
            + BuildConfig.UPDATE_OWNER + "/" + REPO_NAME + "/releases/latest";
    private static final String UA = "BlogManager-Android";
    // 8 条连接足够吃满家宽，片越小越平滑，但不能小到多付握手成本
    private static final int THREADS = 8;
    private static final long MIN_PARALLEL_SIZE = 1024 * 1024L;
    private static final int BUFFER = 128 * 1024;
    // 站点自托管的同一份安装包，路径固定；国内比 GitHub 直链快一个数量级
    private static final String SITE_APK_PATH = "/downloads/BlogManager-latest.apk";
    // GitHub Release 资产的公共加速前缀。2026-12 实测：ghfast.top 已停（连不上）、
    // ghproxy.cc / gh.llkk.cc / moeyy 都不通，只剩这两家还能给 Release 资产做转发。
    private static final String[] PROXIES = {
            "https://gh-proxy.com/",
            "https://ghproxy.net/"
    };
    // 测速只看开头 900ms，够分清快慢又不拖时间
    private static final int PROBE_BYTES = 192 * 1024;
    private static final long PROBE_WINDOW = 650;
    private static final long PROBE_TOTAL_WAIT = 4200;
    // 连续这么久没读到任何字节，就判定这条线路卡死，直接换线
    private static final long STALL_MS = 6000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UpdateManager() {}

    public static final class Info {
        public final String version;
        public final String notes;
        public final String url;
        public final long size;
        public final String publishedAt;

        Info(String version, String notes, String url, long size, String publishedAt) {
            this.version = version;
            this.notes = notes;
            this.url = url;
            this.size = size;
            this.publishedAt = publishedAt;
        }
    }

    public interface CheckCallback {
        void onUpdate(Info info);
        void onLatest();
        void onError(String message);
    }

    public interface Progress {
        void onProgress(long downloaded, long total, long bytesPerSecond);
    }

    public interface Done {
        void onDone(File apk);
        void onError(String message);
    }

    /** 请求 releases/latest，与当前版本比较。 */
    public static void check(Context ctx, CheckCallback cb) {
        final Context app = ctx.getApplicationContext();
        Work.io(() -> {
            String err = null;
            Info info = null;
            OkHttpClient http = Net.client(app);
            try {
                Request.Builder rb = new Request.Builder()
                        .url(LATEST_API)
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", UA);
                String token = Prefs.get(app).token();
                if (!token.isEmpty()) rb.header("Authorization", "token " + token);
                Response r = http.newCall(rb.build()).execute();
                try {
                    String body = r.body() == null ? "" : r.body().string();
                    if (r.code() == 404) {
                        err = SELF_USE
                                ? "自用渠道还没发布版本，或本机没登录 GitHub"
                                : "还没有发布版本";
                    } else if (r.code() == 403 || r.code() == 429) {
                        String left = r.header("X-RateLimit-Remaining");
                        err = "0".equals(left)
                                ? "GitHub 接口限流了（本机这一小时问得太勤），歇十来分钟再查；登录 GitHub 后额度更高"
                                : "GitHub 不让查了（HTTP " + r.code() + "）";
                    } else if (!r.isSuccessful()) {
                        err = "检查失败（HTTP " + r.code() + "）";
                    } else {
                        JSONObject o = new JSONObject(body);
                        String tag = o.optString("tag_name", "").trim();
                        String notes = o.optString("body", "");
                        String published = o.optString("published_at", "");
                        String apkUrl = null;
                        long size = 0;
                        JSONArray assets = o.optJSONArray("assets");
                        JSONObject pick = null;
                        JSONObject plain = null;
                        JSONObject other = null;
                        if (assets != null) {
                            // Release 里同时挂了「带后端」和「去后端」两个包，
                            // 本包是哪一个就挑哪一个，别把去后端的空壳装进带后端的机器上。
                            boolean withBackend = !BuildConfig.COMMENTS_API.isEmpty();
                            String want = withBackend ? "with-backend" : "no-backend";
                            String deny = withBackend ? "no-backend" : "with-backend";
                            for (int i = 0; i < assets.length(); i++) {
                                JSONObject a = assets.getJSONObject(i);
                                String name = a.optString("name", "").toLowerCase(java.util.Locale.ROOT);
                                if (!name.endsWith(".apk")) continue;
                                if (name.contains(want)) {
                                    pick = a;
                                    break;
                                }
                                if (name.contains(deny)) {
                                    if (other == null) other = a;
                                    continue;
                                }
                                if (plain == null) plain = a;
                            }
                            if (pick == null) {
                                // 带后端版绝不退到 no-backend 包，否则装完就是个空壳
                                pick = plain;
                            }
                        }
                        if (pick != null) {
                            apkUrl = pick.optString("browser_download_url", "");
                            size = pick.optLong("size", 0);
                            if (SELF_USE) {
                                long aid = pick.optLong("id", 0);
                                if (aid > 0) {
                                    apkUrl = GITHUB_API + "repos/" + BuildConfig.UPDATE_OWNER + "/"
                                            + REPO_NAME + "/releases/assets/" + aid;
                                }
                            }
                        }
                        if (tag.isEmpty() || apkUrl == null || apkUrl.isEmpty()) {
                            err = "这个版本没有附带 APK";
                        } else {
                            info = new Info(cleanVersion(tag), notes, apkUrl, size, published);
                        }
                    }
                } finally {
                    r.close();
                }
            } catch (Exception e) {
                err = "网络异常：" + e.getMessage();
            }
            if (info != null) {
                app.getSharedPreferences("update", Context.MODE_PRIVATE).edit()
                        .putString("remote_version", info.version)
                        .putLong("remote_when", System.currentTimeMillis())
                        .putString("remote_repo", REPO_NAME)
                        .apply();
            }
            final Info fi = info;
            final String fe = err;
            MAIN.post(() -> {
                if (fi == null) {
                    cb.onError(fe == null ? "检查失败" : fe);
                } else if (compareVersion(fi.version, BuildConfig.VERSION_NAME) > 0) {
                    cb.onUpdate(fi);
                } else {
                    cb.onLatest();
                }
            });
        }, "update-check");
    }

    /** 线路 id 翻成人话，设置页和排查的时候看得懂。 */
    public static String sourceLabel(String id) {
        if (id == null || id.isEmpty()) return "自动挑最快";
        if (id.equals("github")) return "GitHub 直连";
        if (id.equals("site")) return "站点自托管";
        if (id.contains("gh-proxy")) return "gh-proxy 镜像";
        if (id.contains("ghproxy")) return "ghproxy 镜像";
        return id;
    }

    /** 上一次成功查到的远端版本（离线也能看，用于设置页那行字）。 */
    public static String remoteVersion(Context c) {
        return c.getSharedPreferences("update", Context.MODE_PRIVATE).getString("remote_version", "");
    }

    public static long remoteWhen(Context c) {
        return c.getSharedPreferences("update", Context.MODE_PRIVATE).getLong("remote_when", 0L);
    }

    /** 上次查到的是哪个仓库，用来一眼看出"是不是查错了渠道"。 */
    public static String remoteRepo(Context c) {
        return c.getSharedPreferences("update", Context.MODE_PRIVATE).getString("remote_repo", "");
    }

    public static boolean isNewer(String remote, String local) {
        return compareVersion(remote, local) > 0;
    }

    /** 启动时静默检查，6 小时内只查一次，避免每次冷启动都打 API。 */
    public static void checkOnLaunch(android.app.Activity activity) {
        android.content.SharedPreferences sp = activity.getSharedPreferences("update", Context.MODE_PRIVATE);
        long last = sp.getLong("last_check", 0);
        if (System.currentTimeMillis() - last < 6 * 3600_000L) return;
        sp.edit().putLong("last_check", System.currentTimeMillis()).apply();
        check(activity, new CheckCallback() {
            @Override public void onUpdate(Info info) {
                if (!activity.isFinishing()) UpdateDialog.show(activity, info);
            }
            @Override public void onLatest() {}
            @Override public void onError(String message) {}
        });
    }

    /** 一个候选下载源；站点镜像可能还是旧文件，要拿大小核对。 */
    private static final class Source {
        final String id;
        final String label;
        final String url;
        final boolean checkSize;

        Source(String id, String label, String url, boolean checkSize) {
            this.id = id;
            this.label = label;
            this.url = url;
            this.checkSize = checkSize;
        }
    }

    /** 私有仓库的接口和资产都要带 GitHub 登录令牌；公开仓库一律不带，别把 token 撒出去。 */
    private static Request.Builder auth(Request.Builder b, String url) {
        b.header("User-Agent", UA);
        if (SELF_USE && url.startsWith(GITHUB_API)) {
            b.header("Accept", "application/octet-stream");
            String token = Prefs.get(App.ctx()).token();
            if (!token.isEmpty()) b.header("Authorization", "token " + token);
        }
        return b;
    }

    private static final class Probe {
        long speed = -1;   // 字节/秒，-1 表示连不上
        long total = -1;   // 服务器报出的文件总长，-1 表示未知
    }

    private static List<Source> sources(Info info) {
        List<Source> list = new ArrayList<>();
        if (SELF_USE) {
            // 私有仓库的资产只能带令牌直连，任何镜像/代理都会 404
            list.add(new Source("github", "自用", info.url, false));
            return list;
        }
        // 只在自己另配了站点、并且确实往站点放了包的时候才走站点这一路：
        // 现在安装包统一发在源码仓库的 Release 里，站点目录不再存包，
        // 以前那两条（站点 / jsDelivr 指向站点仓库 source/downloads）已经全 404，
        // 留着只会让每次下载先白试两次、白等一轮测速。
        String site = BuildConfig.DEFAULT_SITE == null ? "" : BuildConfig.DEFAULT_SITE.trim();
        while (site.endsWith("/")) site = site.substring(0, site.length() - 1);
        if (!site.isEmpty()) {
            list.add(new Source("site", "站点", site + SITE_APK_PATH, true));
        }
        list.add(new Source("github", "GitHub", info.url, false));
        for (String p : PROXIES) {
            String host = p.replace("https://", "").replace("/", "");
            list.add(new Source(host, host, p + info.url, false));
        }
        return list;
    }

    /**
     * 下载分两步，保证点了就动起来：
     * 1) 上次跑通的线路直接开跑（一次 Range 校验就知道是不是同一个包），完全不测速；
     * 2) 跑不通才并行测速，按速度挑最快的几条依次试。
     * 分片用任务队列喂 8 个连接，每片失败单独重试，长时间没进度就整条线路放弃、换下一条。
     */
    public static void download(Context ctx, Info info, Progress progress, Done done) {
        final Context app = ctx.getApplicationContext();
        Work.io(() -> {
            final OkHttpClient http = Net.downloadClient(app);
            final OkHttpClient probeClient = http.newBuilder()
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .build();
            final long total = info.size;
            MAIN.post(() -> progress.onProgress(0, Math.max(total, 0), 0));

            List<Source> all = sources(info);
            String cached = Prefs.get(app).updateSource();
            Source first = null;
            for (Source s : all) if (s.id.equals(cached)) first = s;

            AtomicReference<String> reason = new AtomicReference<>("");
            if (first != null && (!first.checkSize || fits(probeClient, first.url, total))) {
                File f = target(app, info.version);
                if (f != null && fetch(http, first.url, f, total, progress, reason)) {
                    Prefs.get(app).saveUpdateSource(first.id);
                    finish(app, f, total, progress, done, first.id);
                    return;
                }
                Prefs.get(app).saveUpdateSource("");
                if (f != null) f.delete();
            }

            List<Source> rest = new ArrayList<>();
            for (Source s : all) if (first == null || !s.id.equals(first.id)) rest.add(s);

            Probe[] probes = new Probe[rest.size()];
            List<Thread> ts = new ArrayList<>();
            for (int i = 0; i < rest.size(); i++) {
                final int idx = i;
                final Source src = rest.get(i);
                Thread t = new Thread(() -> {
                    Probe pr = probe(probeClient, src.url);
                    if (src.checkSize && total > 0 && pr.speed > 0 && pr.total > 0 && pr.total != total) {
                        pr.speed = -1; // 镜像上的还是旧包
                    }
                    probes[idx] = pr;
                }, "probe-" + i);
                ts.add(t);
                t.start();
            }
            long deadline = System.currentTimeMillis() + PROBE_TOTAL_WAIT;
            for (Thread t : ts) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 200) break;
                try {
                    t.join(left);
                } catch (InterruptedException ignored) {
                }
            }

            List<Source> ranked = new ArrayList<>();
            List<Long> speeds = new ArrayList<>();
            for (int i = 0; i < rest.size(); i++) {
                Probe pr = probes[i];
                if (pr == null || pr.speed <= 0) continue;
                int at = ranked.size();
                for (int j = 0; j < ranked.size(); j++) {
                    if (pr.speed > speeds.get(j)) {
                        at = j;
                        break;
                    }
                }
                ranked.add(at, rest.get(i));
                speeds.add(at, pr.speed);
            }
            // 一条都没测出来（可能全都超时）也按原顺序硬试一遍，别直接报失败
            if (ranked.isEmpty()) ranked.addAll(rest);

            for (Source src : ranked) {
                File f = target(app, info.version);
                if (f == null) continue;
                if (fetch(http, src.url, f, total, progress, reason)) {
                    Prefs.get(app).saveUpdateSource(src.id);
                    finish(app, f, total, progress, done, src.id);
                    return;
                }
                f.delete();
            }
            String hint = reason.get();
            if (hint == null || hint.isEmpty()) hint = "所有线路都没能下完，过一会儿重试";
            final String msg = hint;
            MAIN.post(() -> done.onError(msg));
        }, "update-download");
    }

    private static File target(Context app, String version) {
        File dir = new File(app.getCacheDir(), "updates");
        if (!dir.exists() && !dir.mkdirs()) return null;
        for (File old : dir.listFiles() == null ? new File[0] : dir.listFiles()) {
            if (old.isFile() && old.getName().endsWith(".apk")) old.delete();
        }
        return new File(dir, "BlogManager-" + version + ".apk");
    }

    private static void finish(Context app, File apk, long total, Progress progress, Done done, String id) {
        MAIN.post(() -> {
            progress.onProgress(Math.max(total, apk.length()), Math.max(total, apk.length()), 0);
            done.onDone(apk);
        });
    }

    /** 只取头 1 个字节，用 Content-Range 判断这条线路上是不是同一份文件。 */
    private static boolean fits(OkHttpClient http, String url, long total) {
        try {
            Request req = auth(new Request.Builder().url(url), url)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=0-0")
                    .build();
            Response r = http.newCall(req).execute();
            try {
                if (r.code() != 206) return r.isSuccessful();
                if (total <= 0) return true;
                String cr = r.header("Content-Range");
                if (cr == null) return true;
                int slash = cr.lastIndexOf('/');
                if (slash < 0) return true;
                return Long.parseLong(cr.substring(slash + 1).trim()) == total;
            } finally {
                r.close();
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static Probe probe(OkHttpClient http, String url) {
        Probe pr = new Probe();
        long t0 = System.currentTimeMillis();
        try {
            Request req = auth(new Request.Builder().url(url), url)
                    .header("Accept-Encoding", "identity")
                    .header("Range", "bytes=0-" + (PROBE_BYTES - 1))
                    .build();
            Response r = http.newCall(req).execute();
            try {
                if (!r.isSuccessful() || r.body() == null) return pr;
                String cr = r.header("Content-Range");
                if (cr != null) {
                    int slash = cr.lastIndexOf('/');
                    if (slash > 0) {
                        try {
                            pr.total = Long.parseLong(cr.substring(slash + 1).trim());
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                InputStream in = r.body().byteStream();
                byte[] buf = new byte[64 * 1024];
                long got = 0;
                int len;
                while (got < PROBE_BYTES && (len = in.read(buf)) != -1) {
                    got += len;
                    if (System.currentTimeMillis() - t0 > PROBE_WINDOW) break;
                }
                if (got > 0) pr.speed = got * 1000L / Math.max(1, System.currentTimeMillis() - t0);
            } finally {
                r.close();
            }
        } catch (Exception ignored) {
        }
        return pr;
    }

    private static boolean fetch(OkHttpClient http, String url, File out, long total,
                                 Progress progress, AtomicReference<String> reason) {
        try {
            if (out.exists() && !out.delete()) return false;
            if (chunkDownload(http, url, out, total, progress)
                    && looksLikeApk(out) && (total <= 0 || out.length() == total)) {
                return true;
            }
            if (out.exists()) out.delete();
            singleDownload(http, url, out, progress);
            return looksLikeApk(out) && (total <= 0 || out.length() == total);
        } catch (Exception e) {
            reason.set(tidy(e));
            if (out.exists()) out.delete();
            return false;
        }
    }

    /** 把人看得懂的原因留下来，别把 DNS 报错原文直接甩到界面上。 */
    private static String tidy(Exception e) {
        if (e instanceof java.net.UnknownHostException) return "域名解析失败，当前网络连不上这条线路";
        if (e instanceof java.net.SocketTimeoutException) return "线路超时";
        if (e instanceof javax.net.ssl.SSLException) return "线路加密握手失败";
        String m = e.getMessage();
        return m == null || m.isEmpty() ? e.getClass().getSimpleName() : m;
    }

    /**
     * 分片队列下载：把文件切成固定大小的小片，8 个连接谁空谁取下一片，
     * 一片失败只重跑这一片，不会像定长分段那样被一条慢连接拖死。
     */
    private static boolean chunkDownload(OkHttpClient http, String url, File out, long total, Progress progress)
            throws Exception {
        if (total < MIN_PARALLEL_SIZE) return false;
        final long unit = 384 * 1024L;
        final int units = (int) ((total + unit - 1) / unit);
        try (RandomAccessFile raf = new RandomAccessFile(out, "rw")) {
            raf.setLength(total);
        }

        final AtomicInteger nextUnit = new AtomicInteger(0);
        final AtomicLong doneBytes = new AtomicLong(0);
        final AtomicLong lastTick = new AtomicLong(System.currentTimeMillis());
        final AtomicLong lastReport = new AtomicLong(0);
        final AtomicBoolean bad = new AtomicBoolean(false);
        final long t0 = System.currentTimeMillis();

        Runnable worker = () -> {
            while (!bad.get()) {
                int u = nextUnit.getAndIncrement();
                if (u >= units) return;
                final long start = u * unit;
                final long end = Math.min(total - 1, start + unit - 1);
                boolean ok = false;
                for (int attempt = 0; attempt < 3 && !ok && !bad.get(); attempt++) {
                    try (RandomAccessFile raf = new RandomAccessFile(out, "rw")) {
                        Request req = auth(new Request.Builder().url(url), url)
                                .header("Accept-Encoding", "identity")
                                .header("Range", "bytes=" + start + "-" + end)
                                .build();
                        Response r = http.newCall(req).execute();
                        try {
                            if (r.code() != 206) {
                                bad.set(true);   // 不支持分段，交给单连接兜底
                                return;
                            }
                            InputStream in = r.body().byteStream();
                            raf.seek(start);
                            byte[] buf = new byte[BUFFER];
                            long pos = start;
                            int len;
                            while (pos <= end && (len = in.read(buf)) != -1) {
                                if (pos + len > end + 1) len = (int) (end + 1 - pos);
                                raf.write(buf, 0, len);
                                pos += len;
                                long got = doneBytes.addAndGet(len);
                                long now = System.currentTimeMillis();
                                lastTick.set(now);
                                if (now - lastReport.get() > 150) {
                                    lastReport.set(now);
                                    long speed = got * 1000L / Math.max(1, now - t0);
                                    MAIN.post(() -> progress.onProgress(got, total, speed));
                                }
                            }
                            ok = pos > end;
                        } finally {
                            r.close();
                        }
                    } catch (Exception ignored) {
                    }
                    if (!ok) {
                        try {
                            Thread.sleep(250);
                        } catch (InterruptedException ignored) {
                        }
                    }
                }
                if (!ok) {
                    bad.set(true);
                    return;
                }
            }
        };

        List<Thread> pool = new ArrayList<>();
        for (int i = 0; i < THREADS; i++) {
            Thread t = new Thread(worker, "chunk-" + i);
            pool.add(t);
            t.start();
        }
        final OkHttpClient client = http;
        Thread watchdog = new Thread(() -> {
            while (true) {
                boolean alive = false;
                for (Thread t : pool) {
                    if (t.isAlive()) {
                        alive = true;
                        break;
                    }
                }
                if (!alive) return;
                if (System.currentTimeMillis() - lastTick.get() > STALL_MS) {
                    bad.set(true);
                    client.dispatcher().cancelAll();
                    return;
                }
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }, "chunk-watch");
        watchdog.start();

        for (Thread t : pool) t.join();
        watchdog.interrupt();
        return !bad.get() && out.length() == total;
    }

    private static void singleDownload(OkHttpClient http, String url, File out, Progress progress) throws Exception {
        Request req = auth(new Request.Builder().url(url), url).build();
        Response r = http.newCall(req).execute();
        try (InputStream in = r.body().byteStream();
             FileOutputStream fos = new FileOutputStream(out)) {
            long total = r.body().contentLength();
            byte[] buf = new byte[BUFFER];
            long done = 0;
            long start = System.currentTimeMillis();
            long last = 0;
            int len;
            while ((len = in.read(buf)) != -1) {
                fos.write(buf, 0, len);
                done += len;
                long now = System.currentTimeMillis();
                if (now - last > 150) {
                    last = now;
                    long speed = done * 1000L / Math.max(1, now - start);
                    long d = done;
                    long t = total;
                    MAIN.post(() -> progress.onProgress(d, t, speed));
                }
            }
            long d = done;
            long t = total > 0 ? total : done;
            long speed = done * 1000L / Math.max(1, System.currentTimeMillis() - start);
            MAIN.post(() -> progress.onProgress(d, t, speed));
        } finally {
            r.close();
        }
    }

    private static boolean looksLikeApk(File f) {
        if (!f.exists() || f.length() < 1024) return false;
        try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
            return in.read() == 'P' && in.read() == 'K';
        } catch (Exception e) {
            return false;
        }
    }

    /** Android 8+ 要单独授权「安装未知应用」，没授权时安装器弹不出来。 */
    public static boolean canInstall(Context ctx) {
        if (android.os.Build.VERSION.SDK_INT < 26) return true;
        return ctx.getPackageManager().canRequestPackageInstalls();
    }

    public static void askInstallPermission(Context ctx) {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        try {
            Intent i = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + ctx.getPackageName()))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    /** 调系统安装器；Android 8+ 首次会引导用户允许“安装未知应用”。 */
    public static void install(Context ctx, File apk) {
        Uri uri = FileProvider.getUriForFile(ctx, BuildConfig.APPLICATION_ID + ".fileprovider", apk);
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    public static String cleanVersion(String tag) {
        String v = tag.trim();
        while (v.startsWith("v") || v.startsWith("V")) v = v.substring(1);
        return v;
    }

    /** 语义化版本比较，支持 1.10.0 这种多段数字。 */
    public static int compareVersion(String a, String b) {
        int[] x = parse(a);
        int[] y = parse(b);
        int len = Math.max(x.length, y.length);
        for (int i = 0; i < len; i++) {
            int xi = i < x.length ? x[i] : 0;
            int yi = i < y.length ? y[i] : 0;
            if (xi != yi) return xi > yi ? 1 : -1;
        }
        return 0;
    }

    private static int[] parse(String v) {
        String[] parts = cleanVersion(v).split("[^0-9]+");
        List<Integer> list = new ArrayList<>();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            try {
                list.add(Integer.parseInt(p));
            } catch (NumberFormatException ignored) {
            }
        }
        int[] r = new int[list.size()];
        for (int i = 0; i < r.length; i++) r[i] = list.get(i);
        return r;
    }
}
