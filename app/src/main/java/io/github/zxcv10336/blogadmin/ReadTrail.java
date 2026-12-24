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

    // ---------------- 阅读账本：今天读了多久、连着读了多少天 ----------------

    private static final String K_SESSIONS = "sessions";

    private static String dayKey(long ms) {
        return "sec_" + new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                .format(new java.util.Date(ms));
    }

    /** 这次在文章页待了多少秒：单次超过 2 小时按 2 小时算，防止挂在后台虚增。 */
    public static void addSeconds(Context c, long seconds) {
        if (seconds < 3) return;
        long s = Math.min(seconds, 7200);
        SharedPreferences sp = sp(c);
        String k = dayKey(System.currentTimeMillis());
        sp.edit().putLong(k, sp.getLong(k, 0) + s).apply();
    }

    public static void countSession(Context c) {
        SharedPreferences sp = sp(c);
        sp.edit().putInt(K_SESSIONS, sp.getInt(K_SESSIONS, 0) + 1).apply();
    }

    public static int sessions(Context c) {
        return sp(c).getInt(K_SESSIONS, 0);
    }

    /** 某一天（按毫秒时间戳落到的自然日）读了多少秒。 */
    public static long secondsOn(Context c, long ms) {
        return sp(c).getLong(dayKey(ms), 0);
    }

    public static long todaySeconds(Context c) {
        return sp(c).getLong(dayKey(System.currentTimeMillis()), 0);
    }

    /** 近 7 天（含今天）的阅读秒数。 */
    public static long weekSeconds(Context c) {
        SharedPreferences sp = sp(c);
        long sum = 0;
        long now = System.currentTimeMillis();
        for (int i = 0; i < 7; i++) sum += sp.getLong(dayKey(now - i * 86_400_000L), 0);
        return sum;
    }

    public static long totalSeconds(Context c) {
        long sum = 0;
        for (java.util.Map.Entry<String, ?> e : sp(c).getAll().entrySet()) {
            if (e.getKey().startsWith("sec_") && e.getValue() instanceof Long) sum += (Long) e.getValue();
        }
        return sum;
    }

    /** 连续阅读天数：从今天往回数，一天读过 1 分钟以上就算。今天还没读则从昨天起算。 */
    public static int streak(Context c) {
        SharedPreferences sp = sp(c);
        long now = System.currentTimeMillis();
        int days = 0;
        boolean first = true;
        for (int i = 0; i < 400; i++) {
            long sec = sp.getLong(dayKey(now - i * 86_400_000L), 0);
            if (sec >= 60) {
                days++;
            } else if (first) {
                // 今天还没读也不算断：继续看昨天
            } else {
                break;
            }
            first = false;
        }
        return days;
    }

    /** 顺手清掉 120 天前的日账，别让偏好文件无限长。 */
    public static void prune(Context c) {
        SharedPreferences sp = sp(c);
        long cut = System.currentTimeMillis() - 120 * 86_400_000L;
        SharedPreferences.Editor ed = null;
        for (String k : new java.util.ArrayList<>(sp.getAll().keySet())) {
            if (!k.startsWith("sec_")) continue;
            try {
                java.util.Date d = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
                        .parse(k.substring(4));
                if (d != null && d.getTime() < cut) {
                    if (ed == null) ed = sp.edit();
                    ed.remove(k);
                }
            } catch (Exception ignored) {
            }
        }
        if (ed != null) ed.apply();
    }
}
