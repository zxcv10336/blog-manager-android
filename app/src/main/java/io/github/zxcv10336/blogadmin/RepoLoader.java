package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class RepoLoader {
    public interface Cb {
        void ok(List<Post> posts, LinkedHashMap<String, String> books);

        void fail(String msg);
    }

    /** 目录名带序号（01-guqin…），按目录名排序，书架顺序才稳定 */
    /**
     * 目录名兜底：文集少了 index.md 时别把「20-cixiu」当标题摆出来，
     * 序号去掉、拼音换成中文，列表和分组标题都读得懂。
     */
    private static String bookName(String dir) {
        if (dir == null) return "";
        String slug = dir.replaceAll("^\\d+[-_ ]*", "").toLowerCase(java.util.Locale.ROOT);
        String cn = BOOK_CN.get(slug);
        return cn != null ? cn : slug;
    }

    /** 书单在后台加载时写入、列表在主线读取：用并发表，避免读到半张表。 */
    private static final java.util.concurrent.ConcurrentHashMap<String, String> BOOK_CN =
            new java.util.concurrent.ConcurrentHashMap<>();

    static {
        String[][] m = {
                {"ruanjian", "软件"}, {"guqin", "古琴"}, {"fazi", "法资"}, {"kaogong", "考公"},
                {"bizhi", "壁纸"}, {"redian", "热点"}, {"xinwen", "新闻"}, {"hangye", "行业"},
                {"jishu", "技术"}, {"renwu", "人物"}, {"caijing", "财经"},
                {"yanjiusheng", "研究生"}, {"kaogu", "考古"}, {"shufa", "书法"},
                {"sheying", "摄影"}, {"guohua", "国画"}, {"zhuanke", "篆刻"},
                {"jianzhi", "剪纸"}, {"nisu", "泥塑"}, {"cixiu", "刺绣"}, {"taoyi", "陶艺"}
        };
        for (String[] e : m) BOOK_CN.put(e[0], e[1]);
    }

    private static void sortBooks(LinkedHashMap<String, String> books) {
        if (books.size() < 2) return;
        java.util.List<String> keys = new ArrayList<>(books.keySet());
        java.util.Collections.sort(keys);
        LinkedHashMap<String, String> copy = new LinkedHashMap<>();
        for (String k : keys) copy.put(k, books.get(k));
        books.clear();
        books.putAll(copy);
    }

    // 8 条并发：72 个文件全量拉时，5 条要排十几轮，8 条能少一半时间
    private static final ExecutorService POOL = Executors.newFixedThreadPool(8);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private RepoLoader() {
    }

    public static List<Post> loadCache(Context c, LinkedHashMap<String, String> books) {
        List<Post> posts = new ArrayList<>();
        String json = Prefs.get(c).loadCache();
        if (json == null) return posts;
        try {
            JSONObject o = new JSONObject(json);
            JSONObject b = o.optJSONObject("books");
            if (b != null) {
                for (java.util.Iterator<String> it = b.keys(); it.hasNext(); ) {
                    String k = it.next();
                    books.put(k, b.optString(k));
                }
            }
            sortBooks(books);
            JSONArray arr = o.optJSONArray("posts");
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject p = arr.getJSONObject(i);
                String dir = p.optString("book_dir");
                String book = books.containsKey(dir) ? books.get(dir)
                        : (p.optString("book").isEmpty() ? bookName(dir) : bookName(p.optString("book")));
                Post post = Post.from(p.optString("path"), p.optString("raw"), p.optString("sha"), book);
                posts.add(post);
            }
        } catch (Exception ignored) {
        }
        sort(posts);
        return posts;
    }

    public static void load(final Context ctx, final Cb cb) {
        new Thread(() -> {
            try {
                Api api = new Api(Prefs.get(ctx));

                // 上一次的结果：sha 没变的文章直接复用正文，不再一个一个重新下载。
                // 这是「刷新十几秒」的主因——72 个文件每次都全拉一遍。
                java.util.HashMap<String, Post> oldByPath = new java.util.HashMap<>();
                java.util.HashMap<String, String> oldBooks = new java.util.HashMap<>();
                parseCache(Prefs.get(ctx).loadCache(), oldByPath, oldBooks);

                JSONArray tree = api.tree();
                List<String> indexPaths = new ArrayList<>();
                List<String> postPaths = new ArrayList<>();
                java.util.HashMap<String, String> shaOf = new java.util.HashMap<>();
                for (int i = 0; tree != null && i < tree.length(); i++) {
                    JSONObject node = tree.getJSONObject(i);
                    if (!"blob".equals(node.optString("type"))) continue;
                    String path = node.optString("path");
                    if (!path.startsWith("source/_posts/") || !path.endsWith(".md")) continue;
                    shaOf.put(path, node.optString("sha", ""));
                    if (path.substring(path.lastIndexOf('/') + 1).equals("index.md")) indexPaths.add(path);
                    else postPaths.add(path);
                }

                final LinkedHashMap<String, String> books = new LinkedHashMap<>();
                List<Callable<Post>> idxTasks = new ArrayList<>();
                for (final String p : indexPaths) {
                    final String dir = p.substring("source/_posts/".length(), p.lastIndexOf('/'));
                    String known = oldBooks.get(dir);
                    if (known != null && !known.isEmpty()) {
                        // 文集标题没变就不必再读一次 index.md
                        books.put(dir, known);
                        continue;
                    }
                    // 目录名本身就能翻成中文（01-guqin → 古琴），已知文集不再为标题多跑一次接口
                    String cn = BOOK_CN.get(dir.replaceAll("^\\d+[-_ ]*", "")
                            .toLowerCase(java.util.Locale.ROOT));
                    if (cn != null) {
                        books.put(dir, cn);
                        continue;
                    }
                    idxTasks.add(() -> {
                        Api.Content c = api.content(p);
                        Doc d = Doc.parse(c.text);
                        String t = d.str("title");
                        if (!t.isEmpty()) {
                            synchronized (books) {
                                books.put(dir, t);
                            }
                        }
                        return null;
                    });
                }
                runAll(idxTasks);

                final List<Post> posts = new ArrayList<>();
                List<Callable<Post>> tasks = new ArrayList<>();
                for (final String p : postPaths) {
                    final String sha = shaOf.get(p);
                    Post cached = oldByPath.get(p);
                    if (cached != null && sha != null && !sha.isEmpty() && sha.equals(cached.sha)) {
                        posts.add(cached);
                        continue;
                    }
                    tasks.add(() -> {
                        Api.Content c = api.content(p);
                        String dir = p.substring("source/_posts/".length(), p.lastIndexOf('/'));
                        String t;
                        synchronized (books) {
                            t = books.get(dir);
                        }
                        return Post.from(p, c.text, c.sha, t == null ? bookName(dir) : t);
                    });
                }
                for (Future<Post> f : POOL.invokeAll(tasks)) {
                    try {
                        Post p = f.get();
                        if (p != null) posts.add(p);
                    } catch (Exception ignored) {
                    }
                }

                // 补全书目录（有些书还没有文章）
                for (String dir : books.keySet()) {
                    for (Post p : posts) {
                        if (p.bookDir.equals(dir)) p.bookTitle = books.get(dir);
                    }
                }
                sort(posts);
                sortBooks(books);
                cache(ctx, posts, books);
                MAIN.post(() -> cb.ok(posts, books));
            } catch (Exception e) {
                String msg = e.getMessage() == null ? "加载失败" : e.getMessage();
                MAIN.post(() -> cb.fail(msg));
            }
        }).start();
    }

    /** 把上次缓存拆成「路径→文章」和「目录→文集名」两份索引。 */
    private static void parseCache(String json, Map<String, Post> byPath, Map<String, String> books) {
        if (json == null || json.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            JSONObject b = o.optJSONObject("books");
            if (b != null) {
                for (java.util.Iterator<String> it = b.keys(); it.hasNext(); ) {
                    String k = it.next();
                    books.put(k, b.optString(k));
                }
            }
            JSONArray arr = o.optJSONArray("posts");
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject p = arr.getJSONObject(i);
                String path = p.optString("path");
                if (path.isEmpty()) continue;
                byPath.put(path, Post.from(path, p.optString("raw"), p.optString("sha"),
                        p.optString("book")));
            }
        } catch (Exception ignored) {
        }
    }

    private static void runAll(List<Callable<Post>> tasks) {
        try {
            for (Future<Post> f : POOL.invokeAll(tasks)) {
                try {
                    f.get();
                } catch (Exception ignored) {
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static void sort(List<Post> posts) {
        Collections.sort(posts, (a, b) -> b.date.compareTo(a.date));
    }

    private static void cache(Context ctx, List<Post> posts, Map<String, String> books) {
        try {
            JSONObject o = new JSONObject();
            JSONObject b = new JSONObject();
            for (Map.Entry<String, String> e : books.entrySet()) b.put(e.getKey(), e.getValue());
            o.put("books", b);
            JSONArray arr = new JSONArray();
            for (Post p : posts) {
                JSONObject j = p.toJson();
                j.put("book_dir", p.bookDir);
                arr.put(j);
            }
            o.put("posts", arr);
            Prefs.get(ctx).saveCache(o.toString());
        } catch (Exception ignored) {
        }
    }
}
