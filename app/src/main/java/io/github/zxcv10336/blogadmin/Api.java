package io.github.zxcv10336.blogadmin;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public final class Api {
    public static class ApiException extends Exception {
        public final int code;
        public ApiException(int code, String msg) {
            super(msg);
            this.code = code;
        }
    }

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final OkHttpClient http;
    private final android.content.Context ctx;

    private final String base;
    private final String token;
    private final String owner;
    private final String repo;
    private final String branch;

    public Api(Prefs p) {
        this.ctx = p.context();
        this.http = Net.client(p.context());
        this.base = p.api();
        this.token = p.token();
        this.owner = p.owner();
        this.repo = p.repo();
        this.branch = p.branch();
    }

    private String url(String path) {
        return base + path;
    }

    private String repoPath() {
        return "/repos/" + owner + "/" + repo;
    }

    /** 控制台用：直接读任意 GitHub 接口（repo、rate_limit、commits、pages）。 */
    public JSONObject get(String path) throws Exception {
        return exec("GET", path, null, true);
    }

    public String repoSlug() {
        return owner + "/" + repo;
    }

    public String branchName() {
        return branch;
    }

    private JSONObject exec(String method, String path, JSONObject body, boolean allowEmpty) throws Exception {
        RequestBody rb = null;
        if (body != null) rb = RequestBody.create(JSON, body.toString());
        else if ("POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method) || "PATCH".equals(method)) {
            rb = RequestBody.create(JSON, "{}");
        }
        Request.Builder b = new Request.Builder()
                .url(url(path))
                .header("Authorization", "Bearer " + token)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("User-Agent", "Yunshangyi-BlogAdmin")
                .method(method, rb);
        // 断网时不必等到 12 秒连接超时，直接告诉用户
        if (!Net.online(ctx)) throw new ApiException(-1, "当前没有网络连接，请先联网再试");

        Response resp = null;
        try {
            resp = http.newCall(b.build()).execute();
        } catch (IOException e) {
            // GET 幂等，被打断就再试一次；POST/PUT/DELETE 绝不重试，免得重复提交
            if ("GET".equals(method)) {
                try {
                    resp = http.newCall(b.build()).execute();
                } catch (IOException e2) {
                    Soft.w("api " + method + " " + path, e2);
                    throw new ApiException(0, friendly(e2));
                }
            } else {
                Soft.w("api " + method + " " + path, e);
                throw new ApiException(0, friendly(e));
            }
        }
        String text = "";
        try {
            text = resp.body() != null ? resp.body().string() : "";
        } catch (IOException ignored) {
        }
        int code = resp.code();
        if (!resp.isSuccessful()) {
            String msg = "HTTP " + code;
            try {
                JSONObject err = new JSONObject(text);
                if (err.has("message")) msg = err.optString("message");
            } catch (Exception ignored) {
            }
            Soft.note("api " + method + " " + path, "HTTP " + code + " " + msg);
            throw new ApiException(code, msg);
        }
        if (text == null || text.trim().isEmpty()) {
            if (allowEmpty) return null;
            return new JSONObject();
        }
        try {
            if (text.trim().startsWith("[")) {
                JSONObject wrap = new JSONObject();
                wrap.put("_array", new JSONArray(text));
                return wrap;
            }
            return new JSONObject(text);
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    /** 把各种 IOException 归成一句人话，别把 SSLHandshakeException 这种原样甩给用户。 */
    private static String friendly(IOException e) {
        if (e == null) return "网络连接失败";
        String n = e.getClass().getSimpleName();
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (e instanceof java.net.SocketTimeoutException) return "连接超时，网络可能有点慢，稍后再试";
        if (e instanceof java.net.UnknownHostException) return "解析不到服务器地址，检查一下网络或代理设置";
        if (e instanceof javax.net.ssl.SSLException || n.contains("SSL")) return "安全连接建立失败，检查代理或系统时间";
        if (m.contains("timeout") || m.contains("timed out")) return "连接超时，网络可能有点慢，稍后再试";
        if (m.contains("Failed to connect") || m.contains("Connection refused")) return "连不上服务器，稍后再试";
        return "网络连接失败：" + (m.isEmpty() ? n : m);
    }

    public JSONObject me() throws Exception {
        return exec("GET", "/user", null, false);
    }

    public android.graphics.Bitmap avatar(String urlStr) throws Exception {
        if (urlStr == null || urlStr.isEmpty()) return null;
        Request req = new Request.Builder()
                .url(urlStr)
                .header("User-Agent", "Yunshangyi-BlogAdmin")
                .header("Accept", "image/*")
                .build();
        Response resp = http.newCall(req).execute();
        if (!resp.isSuccessful() || resp.body() == null) return null;
        byte[] bytes = resp.body().bytes();
        // 头像是小控件，但对方的图可能是几千像素的原图：先量尺寸再按 512px 采样解码，
        // 否则一张 4000x3000 的头像就能吃掉 48MB 堆。
        android.graphics.BitmapFactory.Options probe = new android.graphics.BitmapFactory.Options();
        probe.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, probe);
        int sample = 1;
        while (probe.outWidth / sample > 512 || probe.outHeight / sample > 512) sample *= 2;
        android.graphics.BitmapFactory.Options opts = new android.graphics.BitmapFactory.Options();
        opts.inSampleSize = sample;
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
    }

    public JSONObject repoInfo() throws Exception {
        return exec("GET", repoPath(), null, false);
    }

    public JSONArray tree() throws Exception {
        JSONObject o = exec("GET", repoPath() + "/git/trees/" + branch + "?recursive=1", null, false);
        return o.optJSONArray("tree");
    }

    public static class Content {
        public String path;
        public String sha;
        public String text;
    }

    public Content content(String path) throws Exception {
        String enc = path.replace(" ", "%20").replace("#", "%23");
        JSONObject o = exec("GET", repoPath() + "/contents/" + enc + "?ref=" + branch, null, false);
        Content c = new Content();
        c.path = o.optString("path", path);
        c.sha = o.optString("sha", "");
        String b64 = o.optString("content", "").replace("\n", "");
        try {
            c.text = new String(Base64.decode(b64, Base64.DEFAULT), "UTF-8");
        } catch (Exception e) {
            c.text = "";
        }
        return c;
    }

    public void putText(String path, String text, String message, String sha) throws Exception {
        JSONObject body = new JSONObject();
        body.put("message", message);
        body.put("content", Base64.encodeToString(text.getBytes("UTF-8"), Base64.NO_WRAP));
        body.put("branch", branch);
        if (sha != null && !sha.isEmpty()) body.put("sha", sha);
        exec("PUT", repoPath() + "/contents/" + path, body, true);
    }

    public void putBinary(String path, byte[] data, String message) throws Exception {
        JSONObject body = new JSONObject();
        body.put("message", message);
        body.put("content", Base64.encodeToString(data, Base64.NO_WRAP));
        body.put("branch", branch);
        exec("PUT", repoPath() + "/contents/" + path, body, true);
    }

    public void delete(String path, String sha, String message) throws Exception {
        JSONObject body = new JSONObject();
        body.put("message", message);
        body.put("sha", sha);
        body.put("branch", branch);
        exec("DELETE", repoPath() + "/contents/" + path, body, true);
    }

    public JSONArray runs() throws Exception {
        JSONObject o = exec("GET", repoPath() + "/actions/runs?per_page=15", null, false);
        return o.optJSONArray("workflow_runs");
    }

    // ---------- Git 底层（主题安装、批量提交用） ----------

    public String refHead() throws Exception {
        JSONObject o = exec("GET", repoPath() + "/git/ref/heads/" + branch, null, false);
        return o.optJSONObject("object") == null ? "" : o.optJSONObject("object").optString("sha", "");
    }

    public String commitTree(String commitSha) throws Exception {
        JSONObject o = exec("GET", repoPath() + "/git/commits/" + commitSha, null, false);
        return o.optJSONObject("tree") == null ? "" : o.optJSONObject("tree").optString("sha", "");
    }

    public String createBlob(String base64) throws Exception {
        JSONObject body = new JSONObject();
        body.put("content", base64);
        body.put("encoding", "base64");
        JSONObject o = exec("POST", repoPath() + "/git/blobs", body, false);
        return o.optString("sha", "");
    }

    public String createTree(String baseTree, JSONArray entries) throws Exception {
        JSONObject body = new JSONObject();
        if (baseTree != null && !baseTree.isEmpty()) body.put("base_tree", baseTree);
        body.put("tree", entries);
        JSONObject o = exec("POST", repoPath() + "/git/trees", body, false);
        return o.optString("sha", "");
    }

    public String createCommit(String message, String treeSha, String parent) throws Exception {
        JSONObject body = new JSONObject();
        body.put("message", message);
        body.put("tree", treeSha);
        body.put("parents", new JSONArray().put(parent));
        JSONObject o = exec("POST", repoPath() + "/git/commits", body, false);
        return o.optString("sha", "");
    }

    public void updateRef(String commitSha) throws Exception {
        JSONObject body = new JSONObject();
        body.put("sha", commitSha);
        body.put("force", false);
        exec("PATCH", repoPath() + "/git/refs/heads/" + branch, body, true);
    }

    public JSONArray workflows() throws Exception {
        JSONObject o = exec("GET", repoPath() + "/actions/workflows", null, false);
        JSONArray arr = o.optJSONArray("workflows");
        return arr == null ? new JSONArray() : arr;
    }

    public String firstWorkflow() throws Exception {
        JSONObject o = exec("GET", repoPath() + "/actions/workflows", null, false);
        JSONArray arr = o.optJSONArray("workflows");
        if (arr == null || arr.length() == 0) return "";
        return arr.getJSONObject(0).optString("id", "");
    }

    /** 触发工作流：ref 必填，缺了 GitHub 直接 422。 */
    public void dispatch(String workflowId, String ref) throws Exception {
        JSONObject body = new JSONObject();
        body.put("ref", ref == null || ref.trim().isEmpty() ? branch : ref.trim());
        exec("POST", repoPath() + "/actions/workflows/" + workflowId + "/dispatches", body, true);
    }

    /** 挑一个能手动触发的工作流：优先部署类，其次任意 active 的。 */
    public String pickWorkflow(String preferId) throws Exception {
        JSONArray arr = workflows();
        String firstActive = "";
        String deploy = "";
        for (int i = 0; i < arr.length(); i++) {
            JSONObject w = arr.getJSONObject(i);
            String id = String.valueOf(w.optLong("id"));
            String state = w.optString("state", "active");
            String path = w.optString("path", "");
            String low = (w.optString("name", "") + " " + path).toLowerCase(java.util.Locale.ROOT);
            boolean active = "active".equals(state);
            if (!active) continue;
            // 跳过 dynamic/ 下的内置工作流（如 pages-build-deployment），它们不允许 dispatch，调了必 404
            if (path.startsWith("dynamic/")) continue;
            if (firstActive.isEmpty()) firstActive = id;
            if (deploy.isEmpty() && (low.contains("deploy") || low.contains("pages") || low.contains("hexo"))) deploy = id;
        }
        // 记住的那个 id 还在列表里才用，否则一律重新挑（旧 id 会 404）
        if (preferId != null && !preferId.trim().isEmpty()) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject w = arr.getJSONObject(i);
                if (String.valueOf(w.optLong("id")).equals(preferId.trim())
                        && !w.optString("path", "").startsWith("dynamic/")
                        && "active".equals(w.optString("state", "active"))) {
                    return preferId.trim();
                }
            }
        }
        if (!deploy.isEmpty()) return deploy;
        return firstActive;
    }
}
