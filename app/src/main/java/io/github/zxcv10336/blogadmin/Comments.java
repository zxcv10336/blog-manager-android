package io.github.zxcv10336.blogadmin;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * 基于 GitHub Discussions 的文章评论，与站点 giscus（mapping=specific）共用同一批讨论。
 * 只依赖仓库读写 Token，不需要额外服务。
 */
public final class Comments {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final String ENDPOINT = "https://api.github.com/graphql";

    public static class Item {
        public String author = "";
        public String body = "";
        public String createdAt = "";
    }

    public static class Discussion {
        public String id;          // discussion node id，空表示还没有讨论
        public int number;
        public int total;
        public final List<Item> items = new ArrayList<>();
    }

    public interface Cb {
        void ok(Discussion thread);
        void fail(String message);
    }

    private static String repoId;
    private static String generalCategoryId;

    private Comments() {}

    public static void load(Context ctx, String title, Cb cb) {
        final Context app = ctx.getApplicationContext();
        new java.lang.Thread(() -> {
            try {
                Discussion t = fetch(app, title);
                postMain(() -> cb.ok(t));
            } catch (Exception e) {
                postMain(() -> cb.fail(msg(e)));
            }
        }, "comments-load").start();
    }

    /** 发评论：没有讨论就先建讨论（正文放固定说明），用户内容始终作为第一条评论。 */
    public static void post(Context ctx, String title, String body, Cb cb) {
        final Context app = ctx.getApplicationContext();
        new java.lang.Thread(() -> {
            try {
                Discussion t = fetch(app, title);
                String id = t.id;
                if (id == null || id.isEmpty()) {
                    id = createDiscussion(app, title, "关于《" + title + "》的评论");
                    t.id = id;
                }
                Item item = addComment(app, id, body);
                if (item != null) {
                    t.items.add(item);
                    t.total = Math.max(t.total + 1, t.items.size());
                }
                final Discussion result = t;
                postMain(() -> cb.ok(result));
            } catch (Exception e) {
                postMain(() -> cb.fail(msg(e)));
            }
        }, "comments-post").start();
    }

    private static Discussion fetch(Context app, String title) throws Exception {
        String q = "query($owner:String!,$name:String!){repository(owner:$owner,name:$name){"
                + "id discussionCategories(first:20){nodes{id name}}"
                + "discussions(first:100,orderBy:{field:UPDATED_AT,direction:DESC}){"
                + "nodes{id number title body createdAt author{login} "
                + "comments(first:100){totalCount nodes{author{login} body createdAt}}}}}}";
        JSONObject vars = new JSONObject();
        vars.put("owner", Prefs.get(app).owner());
        vars.put("name", Prefs.get(app).repo());
        JSONObject data = call(app, q, vars);
        JSONObject repo = data.getJSONObject("repository");
        repoId = repo.optString("id", repoId);
        JSONArray cats = repo.optJSONObject("discussionCategories").optJSONArray("nodes");
        for (int i = 0; cats != null && i < cats.length(); i++) {
            JSONObject c = cats.getJSONObject(i);
            if ("General".equalsIgnoreCase(c.optString("name"))) {
                generalCategoryId = c.optString("id", generalCategoryId);
            }
        }

        Discussion thread = new Discussion();
        JSONArray nodes = repo.optJSONObject("discussions").optJSONArray("nodes");
        String wanted = norm(title);
        for (int i = 0; nodes != null && i < nodes.length(); i++) {
            JSONObject d = nodes.getJSONObject(i);
            if (!norm(d.optString("title", "")).equals(wanted)) continue;
            thread.id = d.optString("id", null);
            thread.number = d.optInt("number", 0);
            JSONObject comments = d.optJSONObject("comments");
            thread.total = comments == null ? 0 : comments.optInt("totalCount", 0);
            JSONArray items = comments == null ? null : comments.optJSONArray("nodes");
            for (int j = 0; items != null && j < items.length(); j++) {
                thread.items.add(itemOf(items.getJSONObject(j)));
            }
            // 兼容历史数据：早期版本把用户内容写进了讨论正文，评论数为 0。
            String dbody = d.optString("body", "").trim();
            if (thread.items.isEmpty() && !dbody.isEmpty()
                    && !dbody.equals("关于《" + title + "》的评论")) {
                Item legacy = new Item();
                JSONObject author = d.optJSONObject("author");
                legacy.author = author == null ? "ghost" : author.optString("login", "ghost");
                legacy.body = dbody;
                legacy.createdAt = d.optString("createdAt", "");
                thread.items.add(legacy);
                thread.total = 1;
            }
            break;
        }
        return thread;
    }

    private static Item itemOf(JSONObject c) {
        Item it = new Item();
        JSONObject author = c.optJSONObject("author");
        it.author = author == null ? "ghost" : author.optString("login", "ghost");
        it.body = c.optString("body", "");
        it.createdAt = c.optString("createdAt", "");
        return it;
    }

    private static String createDiscussion(Context app, String title, String body) throws Exception {
        if (repoId == null || generalCategoryId == null) fetch(app, title);
        String q = "mutation($repo:ID!,$cat:ID!,$title:String!,$body:String!){"
                + "createDiscussion(input:{repositoryId:$repo,categoryId:$cat,title:$title,body:$body})"
                + "{discussion{id}}}";
        JSONObject vars = new JSONObject();
        vars.put("repo", repoId);
        vars.put("cat", generalCategoryId);
        vars.put("title", title);
        vars.put("body", body);
        JSONObject data = call(app, q, vars);
        return data.getJSONObject("createDiscussion").getJSONObject("discussion").optString("id", "");
    }

    private static Item addComment(Context app, String discussionId, String body) throws Exception {
        String q = "mutation($id:ID!,$body:String!){"
                + "addDiscussionComment(input:{discussionId:$id,body:$body})"
                + "{comment{author{login} body createdAt}}}";
        JSONObject vars = new JSONObject();
        vars.put("id", discussionId);
        vars.put("body", body);
        JSONObject data = call(app, q, vars);
        JSONObject c = data.optJSONObject("addDiscussionComment");
        c = c == null ? null : c.optJSONObject("comment");
        return c == null ? null : itemOf(c);
    }

    /** 统一标题比较：去 HTML 实体（含数字实体）、全角空格、连续空白，避免 giscus 转义后匹配不上。 */
    private static String norm(String s) {
        if (s == null) return "";
        String t = s.replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&apos;", "'")
                .replace("&lt;", "<").replace("&gt;", ">")
                .replace("&nbsp;", " ").replace('\u00A0', ' ');
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("&#(x?[0-9a-fA-F]+);").matcher(t);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            try {
                String g = m.group(1);
                int cp = g.startsWith("x") || g.startsWith("X")
                        ? Integer.parseInt(g.substring(1), 16)
                        : Integer.parseInt(g);
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(
                        new String(Character.toChars(cp))));
            } catch (Exception ignore) {
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(m.group()));
            }
        }
        m.appendTail(sb);
        return sb.toString().trim().replaceAll("\\s+", " ");
    }

    private static JSONObject call(Context app, String query, JSONObject vars) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("query", query);
        payload.put("variables", vars);
        RequestBody body = RequestBody.create(JSON, payload.toString());
        Request req = new Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "bearer " + Prefs.get(app).token())
                .header("User-Agent", "BlogManager-Android")
                .post(body)
                .build();
        try (Response r = Net.client(app).newCall(req).execute()) {
            String s = r.body() == null ? "" : r.body().string();
            if (s.isEmpty()) throw new Exception("HTTP " + r.code());
            JSONObject o = new JSONObject(s);
            JSONArray errors = o.optJSONArray("errors");
            if (errors != null && errors.length() > 0) {
                throw new Exception(errors.getJSONObject(0).optString("message", "GraphQL 错误"));
            }
            if (!r.isSuccessful()) throw new Exception("HTTP " + r.code());
            return o.getJSONObject("data");
        }
    }

    private static void postMain(Runnable r) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(r);
    }

    private static String msg(Exception e) {
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }
}
