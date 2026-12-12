package io.github.zxcv10336.blogadmin;

import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * 主题管理：读当前主题、列出仓库里已装的主题、一键切换、从 GitHub 安装新主题。
 * 安装走 Git Data API：先把主题压缩包解开，再一次性建树提交，不会产生几百条提交记录。
 */
public final class ThemeManager {

    public static class Theme {
        public String name = "";
        public String title = "";
        public String version = "";
        public String desc = "";
        public int files;
        public boolean current;
    }

    public interface ListCb {
        void ok(List<Theme> themes, String current);

        void fail(String msg);
    }

    public interface ActionCb {
        void ok(String msg);

        void fail(String msg);
    }

    public interface Progress {
        void stage(String text);
    }

    private static final Pattern THEME_LINE = Pattern.compile("(?m)^theme:[ \\t]*([^\\s#]+)");

    private ThemeManager() {
    }

    // ---------- 读取 ----------

    public static void load(final android.content.Context ctx, final ListCb cb) {
        new Thread(() -> {
            try {
                Api api = new Api(Prefs.get(ctx));
                String current = currentTheme(api);

                JSONArray tree = api.tree();
                LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
                for (int i = 0; i < tree.length(); i++) {
                    JSONObject e = tree.getJSONObject(i);
                    String path = e.optString("path", "");
                    if (!path.startsWith("themes/") || !"blob".equals(e.optString("type"))) continue;
                    String[] seg = path.split("/");
                    if (seg.length < 3) continue;
                    counts.put(seg[1], counts.containsKey(seg[1]) ? counts.get(seg[1]) + 1 : 1);
                }

                List<Theme> list = new ArrayList<>();
                for (Map.Entry<String, Integer> en : counts.entrySet()) {
                    Theme t = new Theme();
                    t.name = en.getKey();
                    t.files = en.getValue();
                    t.title = pretty(t.name);
                    list.add(t);
                }

                for (Theme t : list) {
                    if (list.size() > 10 && !t.name.equals(current)) continue;
                    readMeta(api, t);
                }

                Collections.sort(list, (a, b) -> {
                    if (a.current != b.current) return a.current ? -1 : 1;
                    return a.name.compareToIgnoreCase(b.name);
                });
                final List<Theme> out = list;
                final String cur = current;
                U.ui(() -> {
                    for (Theme t : out) t.current = t.name.equals(cur);
                    Collections.sort(out, (a, b) -> {
                        if (a.current != b.current) return a.current ? -1 : 1;
                        return a.name.compareToIgnoreCase(b.name);
                    });
                    cb.ok(out, cur);
                });
            } catch (Exception e) {
                U.ui(() -> cb.fail(msg(e)));
            }
        }, "theme-load").start();
    }

    public static String currentTheme(Api api) throws Exception {
        String cfg = api.content("_config.yml").text;
        Matcher m = THEME_LINE.matcher(cfg);
        return m.find() ? m.group(1).trim().replace("\"", "").replace("'", "") : "";
    }

    private static void readMeta(Api api, Theme t) {
        try {
            Api.Content c = api.content("themes/" + t.name + "/package.json");
            JSONObject o = new JSONObject(c.text);
            String name = o.optString("name", "");
            String ver = o.optString("version", "");
            String desc = o.optString("description", "");
            if (!ver.isEmpty()) t.version = ver;
            if (!desc.isEmpty()) t.desc = desc;
            if (!name.isEmpty()) t.title = pretty(name);
        } catch (Exception ignored) {
        }
    }

    private static String pretty(String name) {
        String s = name;
        if (s.startsWith("hexo-theme-")) s = s.substring("hexo-theme-".length());
        if (s.isEmpty()) return name;
        StringBuilder sb = new StringBuilder();
        for (String part : s.split("[-_]")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) sb.append(part.substring(1));
        }
        return sb.length() == 0 ? name : sb.toString();
    }

    // ---------- 切换 ----------

    public static void switchTo(final android.content.Context ctx, final String name, final ActionCb cb) {
        new Thread(() -> {
            try {
                Api api = new Api(Prefs.get(ctx));
                Api.Content c = api.content("_config.yml");
                String text = c.text;
                if (!THEME_LINE.matcher(text).find()) {
                    throw new Exception("_config.yml 里没有找到 theme: 这一行");
                }
                String next = THEME_LINE.matcher(text).replaceFirst("theme: " + name);
                api.putText("_config.yml", next, "切换主题：" + name, c.sha);
                U.ui(() -> cb.ok("已切换到 " + pretty(name) + "，正在重新构建"));
            } catch (Exception e) {
                U.ui(() -> cb.fail(msg(e)));
            }
        }, "theme-switch").start();
    }

    // ---------- 安装 ----------

    public static void install(final android.content.Context ctx, final String input,
                               final Progress progress, final ActionCb cb) {
        new Thread(() -> {
            try {
                String slug = normalizeSlug(input);
                if (slug == null) throw new Exception("填 作者/仓库 或完整的 GitHub 链接");
                final String repoName = slug.substring(slug.indexOf('/') + 1).replace(".git", "");
                String folder = repoName.startsWith("hexo-theme-")
                        ? repoName.substring("hexo-theme-".length()) : repoName;

                stage(progress, "下载主题包…");
                Map<String, byte[]> files = download(slug);
                if (files.isEmpty()) throw new Exception("主题包里没有文件");

                Api api = new Api(Prefs.get(ctx));
                stage(progress, "读取仓库当前版本…");
                String head = api.refHead();
                if (head.isEmpty()) throw new Exception("读不到分支头，检查分支设置");
                String baseTree = api.commitTree(head);

                JSONArray entries = new JSONArray();
                int total = files.size();
                int done = 0;
                for (Map.Entry<String, byte[]> e : files.entrySet()) {
                    String base64 = Base64.encodeToString(e.getValue(), Base64.NO_WRAP);
                    String sha = api.createBlob(base64);
                    JSONObject item = new JSONObject();
                    item.put("path", "themes/" + folder + "/" + e.getKey());
                    item.put("mode", "100644");
                    item.put("type", "blob");
                    item.put("sha", sha);
                    entries.put(item);
                    done++;
                    if (done % 5 == 0 || done == total) {
                        stage(progress, "上传文件 " + done + "/" + total);
                    }
                }

                stage(progress, "生成提交…");
                String treeSha = api.createTree(baseTree, entries);
                String commitSha = api.createCommit("安装主题：" + folder, treeSha, head);
                api.updateRef(commitSha);

                U.ui(() -> cb.ok("已安装 themes/" + folder + "，可以切换过去了"));
            } catch (Exception e) {
                U.ui(() -> cb.fail(msg(e)));
            }
        }, "theme-install").start();
    }

    private static void stage(Progress p, String text) {
        if (p != null) U.ui(() -> p.stage(text));
    }

    private static String normalizeSlug(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.isEmpty()) return null;
        if (s.contains("github.com")) {
            int i = s.indexOf("github.com");
            s = s.substring(i + "github.com".length());
            while (s.startsWith("/")) s = s.substring(1);
            if (s.endsWith(".git")) s = s.substring(0, s.length() - 4);
            String[] seg = s.split("/");
            if (seg.length < 2) return null;
            return seg[0] + "/" + seg[1];
        }
        if (s.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) return s;
        return null;
    }

    private static Map<String, byte[]> download(String slug) throws Exception {
        OkHttpClient http = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .followRedirects(true)
                .build();
        String[] branches = {"main", "master"};
        Exception last = null;
        for (String br : branches) {
            String url = "https://codeload.github.com/" + slug + "/zip/refs/heads/" + br;
            try {
                Request req = new Request.Builder().url(url).header("User-Agent", "Yunshangyi-BlogAdmin").build();
                try (Response r = http.newCall(req).execute()) {
                    if (!r.isSuccessful() || r.body() == null) {
                        last = new Exception("下载失败 HTTP " + r.code());
                        continue;
                    }
                    return unzip(r.body().byteStream());
                }
            } catch (FileNotFoundException e) {
                last = e;
            } catch (IOException e) {
                last = e;
            }
        }
        throw last == null ? new Exception("下载失败") : last;
    }

    private static Map<String, byte[]> unzip(InputStream in) throws Exception {
        LinkedHashMap<String, byte[]> out = new LinkedHashMap<>();
        long totalBytes = 0;
        try (ZipInputStream zis = new ZipInputStream(new BufferedInputStream(in))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                if (e.isDirectory()) continue;
                if (name.startsWith("__MACOSX")) continue;
                int slash = name.indexOf('/');
                if (slash < 0) continue;
                String rel = name.substring(slash + 1);
                if (rel.isEmpty() || rel.startsWith(".")) continue;
                int idx = rel.lastIndexOf('/');
                String base = idx < 0 ? rel : rel.substring(idx + 1);
                if (base.startsWith(".")) continue;

                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                long entryBytes = 0;
                while ((n = zis.read(buf)) > 0) {
                    entryBytes += n;
                    if (entryBytes > 4 * 1024 * 1024L) break;
                    bos.write(buf, 0, n);
                }
                totalBytes += entryBytes;
                if (totalBytes > 60 * 1024 * 1024L) throw new Exception("主题包太大（超过 60MB）");
                if (out.size() > 1500) throw new Exception("主题文件太多（超过 1500 个）");
                out.put(rel, bos.toByteArray());
            }
        }
        return out;
    }

    private static String msg(Exception e) {
        String s = e.getMessage();
        return TextUtils.isEmpty(s) ? e.toString() : s;
    }
}
