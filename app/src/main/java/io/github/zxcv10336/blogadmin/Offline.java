package io.github.zxcv10336.blogadmin;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 离线文章：自己挑着存下来的正文。
 *
 * 和 {@link Cache} 不是一回事——Cache 是「上次看过长什么样」的顺手缓存，系统清缓存、空间紧张都会拿走；
 * 这里是用户按了「离线保存」才进来的，放在 files 目录，清缓存不掉，没网照样能翻。
 * 全部存在一个 offline.json 里：篇目再多也就一个文件，读写简单，坏了也只坏这一份。
 */
public final class Offline {

    public static final class Item {
        public String path = "";
        public String title = "";
        public String date = "";
        public String body = "";
        public long savedAt;
        public final List<String> tags = new ArrayList<>();

        /** 正文去掉空白后的字数，列表上标一下心里有数。 */
        public int chars() {
            return body == null ? 0 : body.replaceAll("\\s", "").length();
        }
    }

    private static final Object LOCK = new Object();
    private static final String FILE = "offline.json";

    private Offline() {
    }

    private static File file(Context c) {
        File dir = new File(c.getFilesDir(), "offline");
        if (!dir.exists()) dir.mkdirs();
        return new File(dir, FILE);
    }

    private static JSONArray read(Context c) {
        File f = file(c);
        if (!f.exists()) return new JSONArray();
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            String s = new String(out.toByteArray(), StandardCharsets.UTF_8);
            if (s.trim().isEmpty()) return new JSONArray();
            return new JSONArray(s);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    private static boolean write(Context c, JSONArray arr) {
        try (FileOutputStream out = new FileOutputStream(file(c))) {
            out.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static Item parse(JSONObject o) {
        Item it = new Item();
        if (o == null) return it;
        it.path = o.optString("path", "");
        it.title = o.optString("title", "");
        it.date = o.optString("date", "");
        it.body = o.optString("body", "");
        it.savedAt = o.optLong("savedAt", 0L);
        JSONArray a = o.optJSONArray("tags");
        for (int i = 0; a != null && i < a.length(); i++) {
            String t = a.optString(i, "");
            if (!t.isEmpty()) it.tags.add(t);
        }
        return it;
    }

    public static boolean has(Context c, String path) {
        if (c == null || path == null || path.isEmpty()) return false;
        synchronized (LOCK) {
            JSONArray arr = read(c);
            for (int i = 0; i < arr.length(); i++) {
                if (path.equals(arr.optJSONObject(i) == null ? "" : arr.optJSONObject(i).optString("path", ""))) {
                    return true;
                }
            }
            return false;
        }
    }

    public static Item load(Context c, String path) {
        if (c == null || path == null || path.isEmpty()) return null;
        synchronized (LOCK) {
            JSONArray arr = read(c);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null && path.equals(o.optString("path", ""))) return parse(o);
            }
            return null;
        }
    }

    public static boolean save(Context c, String path, String title, String date,
                               List<String> tags, String body) {
        if (c == null || path == null || path.isEmpty() || body == null || body.isEmpty()) return false;
        synchronized (LOCK) {
            JSONArray arr = new JSONArray();
            JSONArray old = read(c);
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.optJSONObject(i);
                if (o != null && path.equals(o.optString("path", ""))) continue;
                arr.put(o);
            }
            try {
                JSONObject o = new JSONObject();
                o.put("path", path);
                o.put("title", title == null ? "" : title);
                o.put("date", date == null ? "" : date);
                o.put("body", body);
                o.put("savedAt", System.currentTimeMillis());
                JSONArray ta = new JSONArray();
                if (tags != null) for (String t : tags) if (t != null && !t.isEmpty()) ta.put(t);
                o.put("tags", ta);
                arr.put(o);
            } catch (Exception e) {
                return false;
            }
            return write(c, arr);
        }
    }

    public static boolean remove(Context c, String path) {
        if (c == null || path == null || path.isEmpty()) return false;
        synchronized (LOCK) {
            JSONArray arr = new JSONArray();
            JSONArray old = read(c);
            boolean hit = false;
            for (int i = 0; i < old.length(); i++) {
                JSONObject o = old.optJSONObject(i);
                if (o != null && path.equals(o.optString("path", ""))) {
                    hit = true;
                    continue;
                }
                arr.put(o);
            }
            if (!hit) return false;
            return write(c, arr);
        }
    }

    /** 最近存的排在前面。 */
    public static List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        if (c == null) return out;
        synchronized (LOCK) {
            JSONArray arr = read(c);
            for (int i = 0; i < arr.length(); i++) {
                Item it = parse(arr.optJSONObject(i));
                if (!it.path.isEmpty() && !it.body.isEmpty()) out.add(it);
            }
        }
        out.sort((a, b) -> Long.compare(b.savedAt, a.savedAt));
        return out;
    }
}
