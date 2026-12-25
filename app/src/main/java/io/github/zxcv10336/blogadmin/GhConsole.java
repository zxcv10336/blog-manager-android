package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * 「GitHub 控制台」数据源：仓库、提交活跃、流量、Actions、Pages、Release、配额。
 * 全部只读；各段独立并发，哪段失败就哪段标红，不影响其它段。
 */
public final class GhConsole {

    /** 一行读数；section=true 时是分组小标题。 */
    public static class Row {
        public final String label;
        public final String value;
        public final boolean warn;
        public final boolean section;

        public Row(String label, String value) {
            this(label, value, false, false);
        }

        public Row(String label, String value, boolean warn) {
            this(label, value, warn, false);
        }

        private Row(String label, String value, boolean warn, boolean section) {
            this.label = label;
            this.value = value;
            this.warn = warn;
            this.section = section;
        }

        static Row sec(String title) {
            return new Row(title, "", false, true);
        }
    }

    public interface Cb {
        void ok(List<Row> rows);

        void fail(String msg);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** 60 秒内复用上次结果，避免首页每次刷新都打十几个 GitHub 请求。 */
    private static List<Row> memo;
    private static String memoSlug = "";
    private static long memoAt;
    private static final long TTL = 60_000L;

    private GhConsole() {
    }

    public static void load(Context c, boolean force, Cb cb) {
        final Context ctx = c.getApplicationContext();
        Prefs pre = Prefs.get(ctx);
        final String slug = pre.owner() + "/" + pre.repo();
        if (!force && memo != null && slug.equals(memoSlug)
                && System.currentTimeMillis() - memoAt < TTL) {
            cb.ok(memo);
            return;
        }
        new Thread(() -> {
            Prefs p = Prefs.get(ctx);

            List<Callable<List<Row>>> jobs = Arrays.asList(
                    () -> repoBlock(p, slug),
                    () -> commitBlock(p, slug),
                    () -> trafficBlock(p, slug),
                    () -> actionsBlock(p, slug),
                    () -> pagesBlock(p, slug),
                    () -> releaseBlock(p, slug),
                    () -> quotaBlock(p),
                    () -> tokenBlock(p));

            List<Row> rows = new ArrayList<>();
            ExecutorService ex = Executors.newFixedThreadPool(4);
            try {
                List<Future<List<Row>>> done = ex.invokeAll(jobs);
                for (Future<List<Row>> f : done) {
                    try {
                        rows.addAll(f.get());
                    } catch (Exception ignored) {
                    }
                }
            } catch (InterruptedException ignored) {
            } finally {
                ex.shutdown();
            }

            if (rows.isEmpty()) {
                MAIN.post(() -> cb.fail("读不到 GitHub 数据"));
                return;
            }
            final List<Row> out = rows;
            memo = out;
            memoSlug = slug;
            memoAt = System.currentTimeMillis();
            MAIN.post(() -> cb.ok(out));
        }, "gh-console").start();
    }

    /** 清缓存：切仓库/换令牌后调用。 */
    public static void clear() {
        memo = null;
        memoSlug = "";
        memoAt = 0;
    }

    // ---------- 仓库 ----------

    private static List<Row> repoBlock(Prefs p, String slug) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("仓库"));
        Api api = new Api(p);
        try {
            JSONObject repo = api.get("/repos/" + slug);
            rs.add(new Row("仓库", slug + (repo.optBoolean("private") ? " · 私有" : " · 公开")));
            String desc = repo.optString("description", "");
            if (!desc.isEmpty()) rs.add(new Row("简介", cut(desc, 26)));
            long kb = repo.optLong("size", 0);
            rs.add(new Row("体积", kb >= 1024
                    ? String.format(Locale.CHINA, "%.1f MB", kb / 1024.0)
                    : kb + " KB"));
            rs.add(new Row("默认分支", repo.optString("default_branch", p.branch())));
            rs.add(new Row("创建时间", day(repo.optString("created_at", ""))));
            rs.add(new Row("最近推送", ago(repo.optString("pushed_at", ""))));
            rs.add(new Row("Star / Fork / Issue",
                    repo.optInt("stargazers_count", 0) + " / "
                            + repo.optInt("forks_count", 0) + " / "
                            + repo.optInt("open_issues_count", 0)));
            JSONObject lic = repo.optJSONObject("license");
            if (lic != null) {
                String spdx = lic.optString("spdx_id", "");
                if (!spdx.isEmpty() && !"NOASSERTION".equals(spdx)) rs.add(new Row("许可证", spdx));
            }
            JSONArray topics = repo.optJSONArray("topics");
            if (topics != null && topics.length() > 0) {
                rs.add(new Row("标签", join(topics, 3)));
            }
        } catch (Exception e) {
            rs.add(new Row("仓库", "读取失败：" + e.getMessage(), true));
            return rs;
        }

        try {
            JSONObject br = api.get("/repos/" + slug + "/branches?per_page=100");
            JSONArray a = br.optJSONArray("_array");
            if (a != null) rs.add(new Row("分支数", a.length() >= 100 ? "100+" : String.valueOf(a.length())));
        } catch (Exception ignored) {
        }

        try {
            JSONObject lg = api.get("/repos/" + slug + "/languages");
            String langs = langTop(lg);
            if (!langs.isEmpty()) rs.add(new Row("语言构成", langs));
        } catch (Exception ignored) {
        }
        return rs;
    }

    // ---------- 提交 ----------

    private static List<Row> commitBlock(Prefs p, String slug) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("提交"));
        Api api = new Api(p);
        try {
            JSONObject o = api.get("/repos/" + slug + "/commits?per_page=1");
            JSONArray arr = o.optJSONArray("_array");
            JSONObject c0 = arr != null && arr.length() > 0 ? arr.optJSONObject(0) : null;
            if (c0 != null) {
                String sha = c0.optString("sha", "");
                if (sha.length() > 7) sha = sha.substring(0, 7);
                JSONObject commit = c0.optJSONObject("commit");
                String msg = commit == null ? "" : commit.optString("message", "");
                msg = msg.split("\n")[0];
                String when = "";
                JSONObject ca = commit == null ? null : commit.optJSONObject("author");
                if (ca != null) when = ago(ca.optString("date", ""));
                rs.add(new Row("最近提交", sha + " · " + cut(msg, 20)));
                if (!when.isEmpty()) rs.add(new Row("提交时间", when));
            }
        } catch (Exception e) {
            rs.add(new Row("最近提交", "读取失败：" + e.getMessage(), true));
        }

        // GitHub 的 participation 是「每周一次」，延迟约一天但足够看活跃度
        try {
            JSONObject st = api.get("/repos/" + slug + "/stats/participation");
            JSONArray all = st == null ? null : st.optJSONArray("all");
            if (all != null && all.length() > 0) {
                int n = Math.min(4, all.length());
                int sum = 0;
                for (int i = all.length() - n; i < all.length(); i++) sum += all.optInt(i, 0);
                rs.add(new Row("近 " + n + " 周提交", sum + " 次"));
            }
        } catch (Exception ignored) {
        }
        return rs;
    }

    // ---------- 流量（14 天，需仓库推送权限） ----------

    private static List<Row> trafficBlock(Prefs p, String slug) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("流量 · 近 14 天"));
        Api api = new Api(p);
        try {
            JSONObject v = api.get("/repos/" + slug + "/traffic/views");
            rs.add(new Row("页面浏览", v.optInt("count", 0) + " 次 · " + v.optInt("uniques", 0) + " 人"));
        } catch (Exception e) {
            String m = String.valueOf(e.getMessage());
            rs.add(new Row("页面浏览", m.contains("403") ? "需要仓库推送权限" : "读取失败：" + m, true));
        }
        try {
            JSONObject cl = api.get("/repos/" + slug + "/traffic/clones");
            rs.add(new Row("克隆", cl.optInt("count", 0) + " 次 · " + cl.optInt("uniques", 0) + " 人"));
        } catch (Exception ignored) {
        }
        return rs;
    }

    // ---------- Actions ----------

    private static List<Row> actionsBlock(Prefs p, String slug) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("Actions"));
        Api api = new Api(p);
        try {
            JSONObject o = api.get("/actions/runs?per_page=30");
            JSONArray arr = o.optJSONArray("workflow_runs");
            if (arr == null) arr = o.optJSONArray("_array");
            int total = o.optInt("total_count", 0);
            rs.add(new Row("累计运行", total > 0 ? total + " 次" : "—"));
            if (arr != null && arr.length() > 0) {
                int ok = 0, bad = 0, run = 0;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject r = arr.optJSONObject(i);
                    if (r == null) continue;
                    String c = r.optString("conclusion", "");
                    if ("success".equals(c)) ok++;
                    else if ("failure".equals(c) || "timed_out".equals(c)) bad++;
                    else if (r.optString("status", "").equals("in_progress")) run++;
                }
                int n = arr.length();
                rs.add(new Row("近 " + n + " 次", ok + " 成功 · " + bad + " 失败"
                        + (run > 0 ? " · " + run + " 进行中" : "")));
                rs.add(new Row("成功率", n - bad - run > 0
                        ? Math.round((ok * 100f) / Math.max(1, ok + bad)) + "%" : "—"));
                JSONObject last = arr.optJSONObject(0);
                if (last != null) {
                    String c = last.optString("conclusion", last.optString("status", ""));
                    rs.add(new Row("最近一次", zh(c) + " · " + ago(last.optString("updated_at", ""))));
                }
            }
        } catch (Exception e) {
            rs.add(new Row("Actions", "读取失败：" + e.getMessage(), true));
        }
        return rs;
    }

    // ---------- Pages ----------

    private static List<Row> pagesBlock(Prefs p, String slug) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("Pages"));
        Api api = new Api(p);
        try {
            JSONObject pg = api.get("/repos/" + slug + "/pages");
            if (pg == null) return rs;
            String status = pg.optString("status", "");
            rs.add(new Row("状态", status.isEmpty() ? "已启用" : zh(status)));
            String url = pg.optString("html_url", "");
            if (!url.isEmpty()) rs.add(new Row("访问地址", url.replace("https://", "")));
            JSONObject src = pg.optJSONObject("source");
            if (src != null) {
                rs.add(new Row("发布来源", src.optString("branch", "") + " " + src.optString("path", "")));
            }
            String cname = pg.optString("cname", "");
            if (cname != null && !cname.isEmpty()) rs.add(new Row("自定义域名", cname));
            rs.add(new Row("强制 HTTPS", pg.optBoolean("https_enforced", false) ? "已开启" : "未开启"));
            JSONObject cert = pg.optJSONObject("https_certificate");
            if (cert != null) {
                rs.add(new Row("证书", zh(cert.optString("state", ""))));
            }
        } catch (Exception e) {
            String m = e.getMessage() == null ? "" : e.getMessage();
            if (m.contains("404") || m.toLowerCase(Locale.ROOT).contains("not found")) {
                rs.add(new Row("状态", "未在这个仓库启用"));
            } else {
                rs.add(new Row("状态", "读取失败：" + m, true));
            }
        }
        return rs;
    }

    // ---------- Release ----------

    private static List<Row> releaseBlock(Prefs p, String slug) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("Release"));
        Api api = new Api(p);
        try {
            JSONObject o = api.get("/repos/" + slug + "/releases?per_page=5");
            JSONArray arr = o.optJSONArray("_array");
            if (arr == null || arr.length() == 0) {
                rs.add(new Row("最新", "还没有发布"));
                return rs;
            }
            JSONObject r0 = arr.optJSONObject(0);
            String tag = r0 == null ? "" : r0.optString("tag_name", "");
            if (r0 != null && !tag.isEmpty()) {
                rs.add(new Row("最新", tag + " · " + ago(r0.optString("published_at", ""))));
            }
            long dl = 0;
            int assets = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject r = arr.optJSONObject(i);
                if (r == null) continue;
                JSONArray as = r.optJSONArray("assets");
                if (as == null) continue;
                for (int j = 0; j < as.length(); j++) {
                    JSONObject a = as.optJSONObject(j);
                    if (a != null) {
                        dl += a.optLong("download_count", 0);
                        assets++;
                    }
                }
            }
            rs.add(new Row("发布数", arr.length() >= 5 ? "5+" : String.valueOf(arr.length())));
            rs.add(new Row("附件下载", dl + " 次 · " + assets + " 个附件"));
        } catch (Exception e) {
            rs.add(new Row("最新", "读取失败：" + e.getMessage(), true));
        }
        return rs;
    }

    // ---------- API 配额 ----------

    private static List<Row> quotaBlock(Prefs p) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("API 配额"));
        try {
            Api api = new Api(p);
            JSONObject rl = api.get("/rate_limit");
            JSONObject res = rl.optJSONObject("resources");
            JSONObject core = res == null ? rl.optJSONObject("rate") : res.optJSONObject("core");
            if (core != null) {
                int left = core.optInt("remaining", 0);
                int limit = core.optInt("limit", 0);
                long reset = core.optLong("reset", 0);
                rs.add(new Row("本小时剩余", left + " / " + limit, left < 100));
                if (reset > 0) rs.add(new Row("重置", resetIn(reset)));
            }
            if (res != null) {
                JSONObject gql = res.optJSONObject("graphql");
                if (gql != null && gql.optInt("limit", 0) > 0) {
                    rs.add(new Row("GraphQL", gql.optInt("remaining", 0) + " / " + gql.optInt("limit", 0)));
                }
            }
        } catch (Exception e) {
            rs.add(new Row("本小时剩余", "读取失败：" + e.getMessage(), true));
        }
        return rs;
    }

    // ---------- 令牌与账号 ----------

    private static List<Row> tokenBlock(Prefs p) {
        List<Row> rs = new ArrayList<>();
        rs.add(Row.sec("令牌"));
        String token = p.token();
        rs.add(new Row("访问令牌", token.isEmpty() ? "未配置"
                : (token.length() > 8 ? token.substring(0, 6) + "••••" + token.substring(token.length() - 4)
                : "已配置")));
        if (!token.isEmpty()) {
            try {
                JSONObject me = new Api(p).get("/user");
                String login = me.optString("login", "");
                if (!login.isEmpty()) rs.add(new Row("登录账号", login));
                int repos = me.optInt("public_repos", -1);
                if (repos >= 0) rs.add(new Row("公开仓库", repos + " 个"));
                int priv = me.optInt("total_private_repos", -1);
                if (priv >= 0) rs.add(new Row("私有仓库", priv + " 个"));
            } catch (Exception ignored) {
            }
        }
        return rs;
    }

    // ---------- 小工具 ----------

    /** 2026-12-20T08:09:51Z → 3 小时前 */
    private static String ago(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        Date d = parse(iso);
        if (d == null) return iso;
        long diff = System.currentTimeMillis() - d.getTime();
        if (diff < 0) diff = 0;
        long min = diff / 60000;
        if (min < 1) return "刚刚";
        if (min < 60) return min + " 分钟前";
        long h = min / 60;
        if (h < 24) return h + " 小时前";
        long day = h / 24;
        if (day < 30) return day + " 天前";
        return new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(d);
    }

    private static String day(String iso) {
        Date d = parse(iso);
        return d == null ? "" : new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(d);
    }

    private static Date parse(String iso) {
        if (iso == null || iso.isEmpty()) return null;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            return f.parse(iso);
        } catch (Exception e) {
            return null;
        }
    }

    private static String resetIn(long epochSec) {
        long diff = epochSec * 1000L - System.currentTimeMillis();
        if (diff <= 0) return "即将重置";
        long min = diff / 60000;
        if (min < 60) return min + " 分钟后";
        return (min / 60) + " 小时后";
    }

    private static String cut(String s, int n) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > n ? s.substring(0, n) + "…" : s;
    }

    private static String join(JSONArray a, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(n, a.length()); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(a.optString(i, ""));
        }
        if (a.length() > n) sb.append(" +").append(a.length() - n);
        return sb.toString();
    }

    /** {HTML: 12000, JavaScript: 3000} → HTML 78% · JavaScript 20% */
    private static String langTop(JSONObject langs) {
        List<String[]> list = new ArrayList<>();
        long total = 0;
        for (Iterator<String> it = langs.keys(); it.hasNext(); ) {
            String k = it.next();
            long v = langs.optLong(k, 0);
            if (v <= 0) continue;
            total += v;
            list.add(new String[]{k, String.valueOf(v)});
        }
        if (total <= 0) return "";
        Collections.sort(list, new Comparator<String[]>() {
            @Override
            public int compare(String[] a, String[] b) {
                return Long.compare(Long.parseLong(b[1]), Long.parseLong(a[1]));
            }
        });
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(2, list.size()); i++) {
            if (i > 0) sb.append(" · ");
            long v = Long.parseLong(list.get(i)[1]);
            sb.append(list.get(i)[0]).append(" ").append(Math.round(v * 100f / total)).append("%");
        }
        return sb.toString();
    }

    /** GitHub 的英文状态码译成中文，读起来不费劲。 */
    private static String zh(String s) {
        if (s == null) return "";
        switch (s) {
            case "built":
                return "已构建";
            case "building":
                return "构建中";
            case "errored":
                return "构建失败";
            case "success":
                return "成功";
            case "failure":
                return "失败";
            case "cancelled":
                return "已取消";
            case "in_progress":
                return "进行中";
            case "queued":
                return "排队中";
            case "approved":
                return "已签发";
            case "pending":
                return "签发中";
            case "bad_authz":
            case "new":
                return "待验证";
            default:
                return s;
        }
    }
}
