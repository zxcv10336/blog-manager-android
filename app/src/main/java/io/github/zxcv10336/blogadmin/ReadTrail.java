package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

/**
 * 读过的文章：只记 path、标题、看到哪儿、什么时候，用来拼「继续读」。
 * 正文位置本身仍存在 ReadActivity 的 read_pos 里，这里只做索引，不重复存正文。
 */
public final class ReadTrail {

    private static final String SP = "read_trail";
    private static final String KEY = "list";
    private static final int MAX = 30;

    private ReadTrail() {
    }

    public static final class Item {
        public String path = "";
        public String title = "";
        public float pct = 0f;
        public long ts = 0L;

        public int percent() {
            return Math.round(Math.max(0f, Math.min(1f, pct)) * 100);
        }

        public boolean done() {
            return pct >= 0.97f;
        }
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(SP, Context.MODE_PRIVATE);
    }

    public static List<Item> list(Context c) {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString(KEY, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Item it = new Item();
                it.path = o.optString("path", "");
                it.title = o.optString("title", "");
                it.pct = (float) o.optDouble("pct", 0);
                it.ts = o.optLong("ts", 0);
                if (!it.path.isEmpty()) out.add(it);
            }
        } catch (Exception ignored) {
        }
        Collections.sort(out, (a, b) -> Long.compare(b.ts, a.ts));
        return out;
    }

    /**
     * 记一笔。刚点开就退（不到 2%）不占位，免得列表被"点了一下"塞满；
     * 但原来就在表里的那篇仍会刷新时间，位置保留。
     */
    public static void note(Context c, String path, String title, float pct) {
        if (path == null || path.isEmpty()) return;
        float p = Math.max(0f, Math.min(1f, pct));
        List<Item> all = list(c);
        Item old = null;
        for (Iterator<Item> i = all.iterator(); i.hasNext(); ) {
            Item x = i.next();
            if (path.equals(x.path)) {
                old = x;
                i.remove();
            }
        }
        if (p < 0.02f && old == null) return;
        Item it = new Item();
        it.path = path;
        it.title = title == null ? "" : title;
        it.pct = p < 0.02f && old != null ? old.pct : p;
        it.ts = System.currentTimeMillis();
        all.add(0, it);
        while (all.size() > MAX) all.remove(all.size() - 1);
        save(c, all);
    }

    public static void forget(Context c, String path) {
        List<Item> all = list(c);
        for (Iterator<Item> i = all.iterator(); i.hasNext(); ) {
            if (path.equals(i.next().path)) i.remove();
        }
        save(c, all);
    }

    public static void clear(Context c) {
        sp(c).edit().remove(KEY).apply();
    }

    private static void save(Context c, List<Item> all) {
        JSONArray arr = new JSONArray();
        for (Item it : all) {
            JSONObject o = new JSONObject();
            try {
                o.put("path", it.path);
                o.put("title", it.title);
                o.put("pct", Double.parseDouble(Float.toString(it.pct)));
                o.put("ts", it.ts);
                arr.put(o);
            } catch (Exception ignored) {
            }
        }
        sp(c).edit().putString(KEY, arr.toString()).apply();
    }
}
