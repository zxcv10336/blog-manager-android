package io.github.zxcv10336.blogadmin;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class Post {
    public String path = "";
    public String sha = "";
    public String bookDir = "";
    public String bookTitle = "";
    public String raw = "";
    public Doc doc = new Doc();

    /** 站点只读模式：正文是站点 feed 里的 HTML，没有 GitHub 路径。 */
    public boolean siteMode;
    public String html = "";
    public String url = "";

    public String title = "";
    public String date = "";
    public String desc = "";
    public String permalink = "";
    /** 站点浏览量，列表里显示「N 阅读」。 */
    public int views = 0;
    public List<String> tags = new ArrayList<>();

    public static Post from(String path, String raw, String sha, String bookTitle) {
        Post p = new Post();
        p.path = path;
        p.raw = raw == null ? "" : raw;
        p.sha = sha == null ? "" : sha;
        p.bookTitle = bookTitle == null ? "" : bookTitle;
        int slash = path.lastIndexOf('/');
        String dir = path.substring(0, Math.max(0, slash));
        int slash2 = dir.lastIndexOf('/');
        p.bookDir = dir.substring(slash2 + 1);
        p.doc = Doc.parse(p.raw);
        p.title = p.doc.str("title");
        if (p.title.isEmpty()) p.title = p.slug();
        p.date = p.doc.str("date");
        p.desc = p.doc.str("description");
        p.permalink = p.doc.str("permalink");
        p.tags = p.doc.list("tags");
        return p;
    }

    public String slug() {
        String name = path;
        int i = name.lastIndexOf('/');
        if (i >= 0) name = name.substring(i + 1);
        return name.endsWith(".md") ? name.substring(0, name.length() - 3) : name;
    }

    public int day() {
        return datePart(Calendar.DAY_OF_MONTH, 1);
    }

    public String month() {
        int m = datePart(Calendar.MONTH, 0) + 1;
        String y = date.length() >= 4 ? date.substring(0, 4) : "";
        return y + "." + (m < 10 ? "0" + m : String.valueOf(m));
    }

    private int datePart(int field, int def) {
        try {
            String s = date.replace('T', ' ').trim();
            if (s.length() >= 10) {
                Calendar c = Calendar.getInstance();
                c.set(Integer.parseInt(s.substring(0, 4)),
                        Integer.parseInt(s.substring(5, 7)) - 1,
                        Integer.parseInt(s.substring(8, 10)));
                return c.get(field);
            }
        } catch (Exception ignored) {
        }
        return def;
    }

    public String webUrl() {
        String perm = permalink.isEmpty() ? ("blog/" + slug() + "/") : permalink;
        if (!perm.startsWith("/")) perm = "/" + perm;
        return Prefs.trimSlash(io.github.zxcv10336.blogadmin.App.siteBase()) + perm;
    }

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("path", path);
            o.put("sha", sha);
            o.put("raw", raw);
            o.put("book", bookTitle);
        } catch (Exception ignored) {
        }
        return o;
    }

    public static Post fromJson(JSONObject o) {
        return Post.from(o.optString("path"), o.optString("raw"), o.optString("sha"), o.optString("book"));
    }

    public static JSONArray toJson(List<Post> posts) {
        JSONArray arr = new JSONArray();
        for (Post p : posts) arr.put(p.toJson());
        return arr;
    }
}
