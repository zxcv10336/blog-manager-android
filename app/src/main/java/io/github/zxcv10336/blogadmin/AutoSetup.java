package io.github.zxcv10336.blogadmin;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 全自动配置：只给一个 Token，其余（仓库、分支、部署工作流、站点）全部自己探测并落盘。
 * 每一步都会回调给界面，方便显示进度。
 */
public final class AutoSetup {

    public static final int STEP_REPO = 0;
    public static final int STEP_BRANCH = 1;
    public static final int STEP_WORKFLOW = 2;
    public static final int STEP_SITE = 3;

    public static final String[] LABELS = {
            "校验 Token、读取仓库",
            "自动识别默认分支",
            "自动识别部署工作流",
            "自动校验站点可访问"
    };

    public interface Callback {
        /** state: 0 进行中，1 成功，2 失败 */
        void onStep(int step, int state, String detail);

        void onFinish(boolean ok, String message);
    }

    private AutoSetup() {
    }

    /** 内部自己开线程，界面线程可以直接调。token 传空表示用已保存的。 */
    public static void run(Context ctx, String token, Callback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> runBlocking(app, token, cb), "auto-setup").start();
    }

    private static void runBlocking(Context app, String token, Callback cb) {
        Prefs p = Prefs.get(app);
        boolean ok = true;
        String full = "";

        try {
            if (token != null && !token.trim().isEmpty()) p.saveToken(token);
            String saved = p.token();
            if (saved.isEmpty()) {
                cb.onStep(STEP_REPO, 2, "没有 Token");
                cb.onFinish(false, "先粘贴 GitHub Token");
                return;
            }

            // 单包里仓库信息默认是空的：给了 Token 就先自己认出来，不用手填 owner/repo
            if (p.owner().isEmpty() || p.repo().isEmpty()) {
                cb.onStep(STEP_REPO, 0, "正在识别你的 Pages 仓库…");
                String[] found = discover(p, saved);
                if (found != null) {
                    p.save(found[0], found[1], p.branch(), saved, p.site(), p.api());
                } else {
                    cb.onStep(STEP_REPO, 2, "没找到 Pages 仓库，去「站点与仓库」手填仓库名");
                    cb.onFinish(false, "授权成功，但仓库要手动填一次");
                    return;
                }
            }

            Api api = new Api(p);
            JSONObject repo = api.repoInfo();
            full = repo.optString("full_name", p.owner() + "/" + p.repo());
            String perms = repo.optJSONObject("permissions") == null ? ""
                    : (repo.optJSONObject("permissions").optBoolean("push") ? "可写" : "只读");
            ui(cb, STEP_REPO, 1, full + (perms.isEmpty() ? "" : " · " + perms));

            String def = repo.optString("default_branch", "");
            if (!def.isEmpty()) {
                p.saveBranch(def);
                ui(cb, STEP_BRANCH, 1, def);
            } else {
                p.saveBranch(p.branch());
                ui(cb, STEP_BRANCH, 1, p.branch() + "（默认值）");
            }

            String wf = "";
            try {
                JSONArray arr = api.workflows();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject w = arr.getJSONObject(i);
                    String name = w.optString("name", "");
                    String path = w.optString("path", "");
                    String id = String.valueOf(w.optLong("id"));
                    if (wf.isEmpty()) wf = id;
                    String low = (name + " " + path).toLowerCase(java.util.Locale.ROOT);
                    if (low.contains("deploy") || low.contains("pages") || low.contains("hexo")) {
                        wf = id;
                        break;
                    }
                }
            } catch (Exception ignored) {
            }
            if (!wf.isEmpty()) {
                p.setWorkflow(wf);
                ui(cb, STEP_WORKFLOW, 1, "已记住，可手动重新部署");
            } else {
                ui(cb, STEP_WORKFLOW, 2, "没找到工作流，push 仍会自动构建");
            }

            String site = p.site();
            String siteState = checkSite(site);
            if (siteState.startsWith("2") || siteState.startsWith("3")) {
                ui(cb, STEP_SITE, 1, site);
            } else {
                ui(cb, STEP_SITE, 2, site + " · " + siteState);
            }

            p.setAutoDone(true);
            cb.onFinish(true, "已就绪：" + full);
        } catch (Api.ApiException e) {
            ok = false;
            int code = e.code;
            String hint;
            if (code == 401) hint = "Token 无效或已过期（401）";
            else if (code == 403) hint = "Token 权限不足或被限流（403）";
            else if (code == 404) hint = "仓库不存在，或 Token 没有这个仓库的权限（404）";
            else hint = e.getMessage();
            ui(cb, STEP_REPO, 2, hint);
            cb.onFinish(false, hint);
        } catch (Exception e) {
            ok = false;
            String msg = e.getMessage() == null ? e.toString() : e.getMessage();
            ui(cb, STEP_REPO, 2, msg);
            cb.onFinish(false, msg);
        }
    }

    private static void ui(Callback cb, int step, int state, String detail) {
        U.ui(() -> cb.onStep(step, state, detail));
    }

    private static String checkSite(String site) {
        try {
            OkHttpClient c = new OkHttpClient.Builder()
                    .connectTimeout(6, TimeUnit.SECONDS)
                    .readTimeout(6, TimeUnit.SECONDS)
                    .build();
            Request req = new Request.Builder().url(site).head().build();
            try (Response r = c.newCall(req).execute()) {
                return String.valueOf(r.code());
            }
        } catch (Exception e) {
            return "打不开";
        }
    }

    /** 同步版识别（在后台线程直接调用）：返回 {owner, repo}，识别不出返回 null。 */
    public static String[] resolve(Prefs p) {
        String t = p.token();
        if (t.isEmpty()) return null;
        return discover(p, t);
    }

    /** 用 Token 认领博客仓库：优先 <login>.github.io，其次开过 Pages 的仓库。 */
    private static String[] discover(Prefs p, String token) {
        try {
            OkHttpClient http = Net.client(p.context());
            Request me = new Request.Builder()
                    .url("https://api.github.com/user")
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Yunshangyi-BlogAdmin")
                    .build();
            Response r1 = http.newCall(me).execute();
            String b1 = r1.body() == null ? "" : r1.body().string();
            if (!r1.isSuccessful()) return null;
            String login = new JSONObject(b1).optString("login", "");
            if (login.isEmpty()) return null;

            Request list = new Request.Builder()
                    .url("https://api.github.com/user/repos?per_page=100&sort=updated&affiliation=owner")
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "Yunshangyi-BlogAdmin")
                    .build();
            Response r2 = http.newCall(list).execute();
            String b2 = r2.body() == null ? "" : r2.body().string();
            if (!r2.isSuccessful()) return null;
            JSONArray arr = new JSONArray(b2);

            String want = login.toLowerCase(java.util.Locale.ROOT) + ".github.io";
            String pages = "";
            String blog = "";
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String name = o.optString("name", "");
                String low = name.toLowerCase(java.util.Locale.ROOT);
                if (low.equals(want)) return new String[]{login, name};
                boolean hasPages = o.optBoolean("has_pages", false);
                if (hasPages && pages.isEmpty()) pages = name;
                if (blog.isEmpty() && hasPages
                        && (low.contains("blog") || low.contains("hexo") || low.contains("site"))) blog = name;
            }
            if (!blog.isEmpty()) return new String[]{login, blog};
            if (!pages.isEmpty()) return new String[]{login, pages};
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}
