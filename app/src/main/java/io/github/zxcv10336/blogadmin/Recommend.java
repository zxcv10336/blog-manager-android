package io.github.zxcv10336.blogadmin;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import okhttp3.Request;
import okhttp3.Response;

/**
 * 首页「推荐」：
 *
 * 一半是人工，一半是算的。人工那一半存在仓库的 {@code source/_data/recommend.json}，
 * 博主和编辑在 App 里长按文章或说说就能加进去，读者端匿名读站点生成的那份 JSON 也能看到；
 * 算的那一半在本地跑，按阅读量、新鲜度和这个人读过的标签打分。
 *
 * 推荐流里文章和说说可以混排，顺序就是人工清单里的顺序。
 */
public final class Recommend {

    /** 仓库里的推荐清单，博客构建时会把它当成站点的 data 一起读走。 */
    public static final String FILE = "source/_data/recommend.json";

    /** 胶囊里「推荐」这一格的 tag，普通分类用的是分类名，这个值不会撞。 */
    public static final String CHIP = "__rec__";

    public static final int LIMIT = 8;

    /** 推荐流里的一项：要么是一篇文章，要么是一条说说。 */
    public static class Item {
        public String type = "post";
        public String path = "";
        public String id = "";
        public String title = "";
        public String text = "";
        public String by = "";
        public String at = "";
        /** 说说快照：作者头像（base64 头像太长就不存，详情页联网补）与配图地址。 */
        public String avatar = "";
        /** 作者身份，决定头像右下角的金星/紫星；快照里没有就渲染时联网补。 */
        public String role = "user";
        public final List<String> images = new ArrayList<>();
        /** 文章项在渲染时挂上原对象，找不到就是 null（文章被删了）。 */
        public Post post;

        public boolean isMoment() {
            return "moment".equals(type);
        }

        public String key() {
            return isMoment() ? id : path;
        }

        static Item ofPost(Post p) {
            Item it = new Item();
            it.type = "post";
            it.path = p.path;
            it.title = p.title == null ? "" : p.title;
            it.post = p;
            return it;
        }
    }

    public interface Done {
        void ok(List<Item> items);

        void fail(String message);
    }

    private Recommend() {
    }

    /**
     * 三个源按顺序试：站点根下的 recommend.json（构建时由 _data 生成，走 Pages CDN，
     * 国内外都通）→ jsDelivr → raw。raw 在大陆经常连不上，所以放在最后兜底。
     */
    private static List<String> sources(Context ctx) {
        Prefs p = Prefs.get(ctx);
        long v = System.currentTimeMillis() / 60000L;
        List<String> out = new ArrayList<>();
        String site = p.site();
        if (site != null && !site.isEmpty()) out.add(site + "/recommend.json?v=" + v);
        out.add("https://cdn.jsdelivr.net/gh/" + p.owner() + "/" + p.repo() + "@" + p.branch()
                + "/source/_data/recommend.json");
        out.add("https://raw.githubusercontent.com/" + p.owner() + "/" + p.repo() + "/"
                + p.branch() + "/" + FILE + "?v=" + v);
        return out;
    }

    /** 后台线程调用。三个源都读不到（没网、还没构建）就返回空表，不抛。 */
    public static List<Item> manualItems(Context ctx) {
        List<Item> got = fetchManual(ctx);
        if (!got.isEmpty()) Prefs.get(ctx).setManualJson(write(got));
        return got;
    }

    /** 上次拉到的清单，读 SharedPreferences，不碰网络，进页面立刻能用。 */
    public static List<Item> cachedManual(Context ctx) {
        try {
            String raw = Prefs.get(ctx).manualJson();
            if (raw == null || raw.trim().isEmpty()) return new ArrayList<>();
            return parse(new JSONObject(raw));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** 内置的一份清单（assets/recommend.json），首次安装还没联过网时用它顶一下。 */
    public static List<Item> bundledManual(Context ctx) {
        try (java.io.InputStream in = ctx.getAssets().open("recommend.json")) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return parse(new JSONObject(bos.toString("UTF-8")));
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    /** 清单序列化：缓存和写仓库用同一份结构。 */
    private static String write(List<Item> items) {
        try {
            JSONArray arr = new JSONArray();
            for (Item it : items) arr.put(toJson(it, it.at));
            return new JSONObject().put("items", arr).toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static List<Item> fetchManual(Context ctx) {
        for (String url : sources(ctx)) {
            try {
                Request req = new Request.Builder().url(url)
                        .header("User-Agent", "Yunshangyi-BlogAdmin").build();
                try (Response r = Net.client(ctx).newCall(req).execute()) {
                    if (!r.isSuccessful() || r.body() == null) continue;
                    List<Item> got = parse(new JSONObject(r.body().string()));
                    if (!got.isEmpty()) return got;
                }
            } catch (Exception ignored) {
            }
        }
        return new ArrayList<>();
    }

    private static List<Item> parse(JSONObject o) {
        List<Item> out = new ArrayList<>();
        JSONArray items = o.optJSONArray("items");
        if (items == null) return out;
        for (int i = 0; i < items.length(); i++) {
            JSONObject one = items.optJSONObject(i);
            if (one == null) continue;
            Item it = new Item();
            it.type = "moment".equals(one.optString("type", "")) ? "moment" : "post";
            it.path = one.optString("path", "").trim();
            it.id = one.optString("id", "").trim();
            it.title = one.optString("title", "");
            it.text = one.optString("text", "");
            it.by = one.optString("by", "");
            it.at = one.optString("at", "");
            it.avatar = one.optString("avatar", "");
            it.role = one.optString("role", "user");
            JSONArray imgs = one.optJSONArray("images");
            for (int k = 0; imgs != null && k < imgs.length() && k < 3; k++) {
                String u = imgs.optString(k, "");
                if (!u.isEmpty()) it.images.add(u);
            }
            if (it.isMoment() ? it.id.isEmpty() : it.path.isEmpty()) continue;
            out.add(it);
        }
        return out;
    }

    /**
     * 推荐流：人工项按清单顺序排在前面（文章卡、说说卡混着排），
     * 不够 {@link #LIMIT} 条时用算法挑的文章补齐。
     */
    public static List<Item> feed(Context ctx, List<Post> all, List<Item> manual) {
        List<Item> out = new ArrayList<>();
        Set<String> usedPost = new HashSet<>();
        Set<String> usedMoment = new HashSet<>();
        Map<String, Post> byPath = new HashMap<>();
        for (Post p : all) byPath.put(p.path, p);

        if (manual != null) {
            for (Item it : manual) {
                if (out.size() >= LIMIT) break;
                if (it.isMoment()) {
                    if (usedMoment.add(it.id)) out.add(it);
                } else {
                    Post p = byPath.get(it.path);
                    if (p == null || !usedPost.add(p.path)) continue;   // 文章删了就不显示
                    Item one = Item.ofPost(p);
                    one.by = it.by;
                    one.at = it.at;
                    out.add(one);
                }
            }
        }
        for (Post p : ranked(ctx, all)) {
            if (out.size() >= LIMIT) break;
            if (usedPost.add(p.path)) out.add(Item.ofPost(p));
        }
        return out;
    }

    /**
     * 算法打分：阅读量占一半，新鲜度占三成，与"你最近读过的分类和标签"的重合度占两成。
     * 同一分类最多两条，免得推荐栏变成一个文集的目录。
     */
    private static List<Post> ranked(Context ctx, List<Post> all) {
        Set<String> readPaths = new HashSet<>();
        Set<String> readBooks = new HashSet<>();
        Set<String> readTags = new HashSet<>();
        try {
            JSONArray hist = new JSONArray(Prefs.get(ctx).readHistory());
            Map<String, Post> byPath = new HashMap<>();
            for (Post p : all) byPath.put(p.path, p);
            for (int i = 0; i < hist.length() && i < 10; i++) {
                JSONObject o = hist.optJSONObject(i);
                if (o == null) continue;
                String path = o.optString("path", "");
                if (path.isEmpty()) continue;
                readPaths.add(path);
                Post p = byPath.get(path);
                if (p == null) continue;
                if (p.bookTitle != null && !p.bookTitle.isEmpty()) readBooks.add(p.bookTitle);
                for (String t : p.tags) readTags.add(t);
            }
        } catch (Exception ignored) {
        }

        final Map<String, Double> score = new HashMap<>();
        final Map<String, String> bookOf = new HashMap<>();
        for (Post p : all) {
            double views = Math.min(1.0, Math.log10(p.views + 1) / 3.0);
            double fresh = Math.max(0.0, 1.0 - days(p.date) / 120.0);
            double love = 0.0;
            if (!readBooks.isEmpty() && p.bookTitle != null && readBooks.contains(p.bookTitle)) love += 0.5;
            if (!readTags.isEmpty() && !p.tags.isEmpty()) {
                int hit = 0;
                for (String t : p.tags) if (readTags.contains(t)) hit++;
                love += 0.5 * Math.min(1.0, (double) hit / Math.max(1, p.tags.size()));
            }
            double s = 0.5 * views + 0.3 * fresh + 0.2 * love;
            if (readPaths.contains(p.path)) s *= 0.55;   // 读过的往后退，但别彻底消失
            score.put(p.path, s);
            bookOf.put(p.path, p.bookTitle == null ? "" : p.bookTitle);
        }

        List<Post> sorted = new ArrayList<>(all);
        Collections.sort(sorted, (a, b) -> {
            double x = score.containsKey(a.path) ? score.get(a.path) : 0;
            double y = score.containsKey(b.path) ? score.get(b.path) : 0;
            return Double.compare(y, x);
        });

        List<Post> out = new ArrayList<>();
        Map<String, Integer> perBook = new HashMap<>();
        for (Post p : sorted) {
            String book = bookOf.containsKey(p.path) ? bookOf.get(p.path) : "";
            int n = perBook.containsKey(book) ? perBook.get(book) : 0;
            if (n >= 2) continue;
            perBook.put(book, n + 1);
            out.add(p);
        }
        return out;
    }

    private static double days(String date) {
        if (date == null || date.length() < 10) return 3650;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
            Date d = f.parse(date.substring(0, 10));
            if (d == null) return 3650;
            long ms = System.currentTimeMillis() - d.getTime();
            return Math.max(0, ms / 86400000.0);
        } catch (Exception e) {
            return 3650;
        }
    }

    private static String now() {
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.CHINA).format(new Date());
    }

    private static JSONObject toJson(Item it, String at) {
        JSONObject one = new JSONObject();
        try {
            one.put("type", it.type);
            if (it.isMoment()) {
                one.put("id", it.id);
                one.put("text", it.text == null ? "" : it.text);
                if (it.avatar != null && !it.avatar.isEmpty() && !it.avatar.startsWith("data:")) {
                    one.put("avatar", it.avatar);
                }
                if (!it.images.isEmpty()) {
                    JSONArray arr = new JSONArray();
                    for (int k = 0; k < it.images.size() && k < 3; k++) arr.put(it.images.get(k));
                    one.put("images", arr);
                }
            } else {
                one.put("path", it.path);
                one.put("title", it.title == null ? "" : it.title);
            }
            if (it.by != null && !it.by.isEmpty()) one.put("by", it.by);
            if (it.role != null && !it.role.isEmpty() && !"user".equals(it.role)) one.put("role", it.role);
            one.put("at", it.at == null || it.at.isEmpty() ? at : it.at);
        } catch (Exception ignored) {
        }
        return one;
    }

    // ---------------- 写入：只有博主和编辑能调 ----------------

    /** 推荐文章。后台线程调用。 */
    public static void pin(Context ctx, Post post, String by, Done done) {
        Item it = Item.ofPost(post);
        it.by = by;
        pinItem(ctx, it, done, "推荐：" + post.title);
    }

    /** 推荐一条说说，存正文前 120 字当快照，读者端不用再向后端要这条数据。 */
    public static void pinMoment(Context ctx, Comments.Moment m, String by, Done done) {
        Item it = new Item();
        it.type = "moment";
        it.id = m.id == null ? "" : m.id;
        it.text = m.text == null ? "" : m.text;
        if (it.text.length() > 120) it.text = it.text.substring(0, 120) + "…";
        it.by = by;
        it.role = m.role == null || m.role.isEmpty() ? "user" : m.role;
        // 头像本身可能是几十 KB 的 base64，写进清单会把文件撑大；这种就留给详情页联网补
        it.avatar = m.avatar == null || m.avatar.startsWith("data:") ? "" : m.avatar;
        for (int i = 0; i < m.images.size() && i < 3; i++) {
            String u = m.images.get(i);
            if (u != null && !u.isEmpty()) it.images.add(u);
        }
        pinItem(ctx, it, done, "推荐说说");
    }

    private static void pinItem(Context ctx, Item add, Done done, String message) {
        try {
            Api api = new Api(Prefs.get(ctx));
            String sha = "";
            JSONObject root = new JSONObject();
            List<Item> items = new ArrayList<>();
            try {
                Api.Content c = api.content(FILE);
                sha = c.sha;
                if (c.text != null && !c.text.trim().isEmpty()) {
                    root = new JSONObject(c.text);
                    items = parse(root);
                }
            } catch (Api.ApiException e) {
                if (e.code != 404) throw e;
            }
            String at = now();
            List<Item> next = new ArrayList<>();
            boolean replaced = false;
            for (Item it : items) {
                if (sameKey(it, add)) {
                    next.add(add);
                    replaced = true;
                } else {
                    next.add(it);
                }
            }
            if (!replaced) next.add(0, add);   // 新推的排最前

            JSONArray arr = new JSONArray();
            for (Item it : next) arr.put(toJson(it, at));
            root.put("items", arr);
            root.put("updatedAt", at);
            api.putText(FILE, root.toString(2), message, sha);
            done.ok(parse(root));
        } catch (Exception e) {
            done.fail(e.getMessage() == null ? "写入失败" : e.getMessage());
        }
    }

    /** 撤下一项，key 传文章 path 或说说 id。后台线程调用。 */
    public static void unpin(Context ctx, String key, Done done) {
        try {
            Api api = new Api(Prefs.get(ctx));
            Api.Content c = api.content(FILE);
            JSONObject root = c.text == null || c.text.trim().isEmpty()
                    ? new JSONObject() : new JSONObject(c.text);
            List<Item> items = parse(root);
            List<Item> keep = new ArrayList<>();
            for (Item it : items) {
                if (key != null && key.equals(it.key())) continue;
                keep.add(it);
            }
            if (keep.size() == items.size()) {
                done.ok(items);
                return;
            }
            JSONArray arr = new JSONArray();
            String at = now();
            for (Item it : keep) arr.put(toJson(it, at));
            root.put("items", arr);
            root.put("updatedAt", at);
            api.putText(FILE, root.toString(2), "撤下推荐", c.sha);
            done.ok(parse(root));
        } catch (Exception e) {
            done.fail(e.getMessage() == null ? "写入失败" : e.getMessage());
        }
    }

    private static boolean sameKey(Item a, Item b) {
        if (a.isMoment() != b.isMoment()) return false;
        return a.isMoment() ? a.id.equals(b.id) : a.path.equals(b.path);
    }

    /** 这一项是不是已经推荐过。 */
    public static boolean has(List<Item> items, String key) {
        if (items == null || key == null) return false;
        for (Item it : items) if (key.equals(it.key())) return true;
        return false;
    }

    /** 手动清单里文章占了几篇（统计用）。 */
    public static int countPosts(List<Item> items) {
        int n = 0;
        if (items == null) return 0;
        for (Item it : items) if (!it.isMoment()) n++;
        return n;
    }

    /** 手动清单里说说占了几条（统计用）。 */
    public static int countMoments(List<Item> items) {
        int n = 0;
        if (items == null) return 0;
        for (Item it : items) if (it.isMoment()) n++;
        return n;
    }
}
