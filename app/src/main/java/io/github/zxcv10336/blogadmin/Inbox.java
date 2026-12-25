package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 站内通知栈：评论、回复、私信、群聊、投稿、审核结果全部汇总到这一处。
 * 首页顶部胶囊、消息面板、底栏角标读的都是这一份，点掉即消失。
 */
public final class Inbox {

    public static final class Ev {
        public String key = "";
        public String kind = "comment";
        public String title = "";
        public String text = "";
        public long at = 0L;
        public String page = "";
        public String uid = "";
        public String name = "";
        public String gid = "";
        /** 说说 id：说说被赞/被评论时点通知直达那条说说 */
        public String mid = "";
        public String submissionId = "";
        public String status = "";
        /** 进 App 时补进来的那批历史未读：只挂数字，不提醒、不出声。 */
        public boolean quiet;
    }

    private static final int MAX = 50;
    /** 已经点掉的键 -> 当时那条的时间。服务端未读没清干净时，靠它压住重复提醒。 */
    private static final java.util.HashMap<String, Long> SEEN = new java.util.HashMap<>();
    private static final ArrayList<Ev> LIST = new ArrayList<>();
    private static final ArrayList<Runnable> WATCH = new ArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean loaded;

    private Inbox() {
    }

    private static SharedPreferences sp() {
        return App.ctx().getSharedPreferences("inbox", Context.MODE_PRIVATE);
    }

    public static synchronized void ensure() {
        if (loaded) return;
        loaded = true;
        try {
            String raw = sp().getString("stack", "");
            if (raw == null || raw.isEmpty()) return;
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Ev e = new Ev();
                e.key = o.optString("k", "");
                e.kind = o.optString("kd", "comment");
                e.title = o.optString("t", "");
                e.text = o.optString("x", "");
                e.at = o.optLong("a", 0L);
                e.page = o.optString("p", "");
                e.uid = o.optString("u", "");
                e.name = o.optString("n", "");
                e.gid = o.optString("g", "");
                e.mid = o.optString("md", "");
                e.submissionId = o.optString("s", "");
                e.status = o.optString("st", "");
                if (!e.key.isEmpty()) LIST.add(e);
            }
        } catch (Exception ignored) {
        }
        try {
            String raw = sp().getString("seen", "");
            if (raw != null && !raw.isEmpty()) {
                JSONObject j = new JSONObject(raw);
                java.util.Iterator<String> it = j.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    SEEN.put(k, j.optLong(k, 0L));
                }
            }
        } catch (Exception ignored) {
        }
        sort();
    }

    private static synchronized void saveSeen() {
        try {
            JSONObject j = new JSONObject();
            for (java.util.Map.Entry<String, Long> en : SEEN.entrySet()) {
                j.put(en.getKey(), en.getValue());
            }
            sp().edit().putString("seen", j.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private static void sort() {
        Collections.sort(LIST, new Comparator<Ev>() {
            @Override public int compare(Ev a, Ev b) {
                return Long.compare(b.at, a.at);
            }
        });
    }

    private static synchronized void save() {
        try {
            JSONArray arr = new JSONArray();
            for (Ev e : LIST) {
                JSONObject o = new JSONObject();
                o.put("k", e.key).put("kd", e.kind).put("t", e.title).put("x", e.text)
                        .put("a", e.at).put("p", e.page).put("u", e.uid).put("n", e.name)
                        .put("g", e.gid).put("md", e.mid).put("s", e.submissionId).put("st", e.status);
                arr.put(o);
            }
            sp().edit().putString("stack", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** 入栈：同一个 key 只保留一条，新的覆盖旧的并顶到最前。 */
    public static void put(final Ev e) {
        if (e == null || e.key == null || e.key.isEmpty()) return;
        ensure();
        Long seenAt = SEEN.get(e.key);
        if (seenAt != null && e.at <= seenAt) return;   // 已经点掉过，又没有更新，就别再冒出来
        boolean changed = false;
        synchronized (Inbox.class) {
            Ev old = null;
            for (Ev x : LIST) {
                if (e.key.equals(x.key)) {
                    old = x;
                    break;
                }
            }
            if (old != null) {
                boolean same = e.at == old.at && e.title.equals(old.title) && e.text.equals(old.text);
                old.at = Math.max(old.at, e.at);
                old.title = e.title;
                old.text = e.text;
                old.page = e.page;
                old.name = e.name;
                old.status = e.status;
                old.quiet = e.quiet;
                changed = !same;
            } else {
                LIST.add(e);
                changed = true;
            }
            while (LIST.size() > MAX) LIST.remove(LIST.size() - 1);
            sort();
            save();
        }
        if (changed) notifyWatch();
    }

    public static List<Ev> list() {
        ensure();
        synchronized (Inbox.class) {
            return new ArrayList<>(LIST);
        }
    }

    public static int unread() {
        ensure();
        synchronized (Inbox.class) {
            return LIST.size();
        }
    }

    public static void drop(Ev e) {
        if (e == null) return;
        drop(e.key);
        SEEN.put(e.key, e.at);
        saveSeen();
        // 通知类在服务端也标掉，消息页的未读数才对得上；标不上的重试两次，别让网页端一直红着
        if (e.key.startsWith("notice:") && !e.key.equals("notice:")) {
            markRead(e.key.substring(7), 0);
        }
    }

    private static void markRead(final String id, final int attempt) {
        Comments.noticeRead(id, new Comments.DoneCb() {
            @Override public void ok() {
            }

            @Override public void fail(String message) {
                if (attempt >= 2) return;
                MAIN.postDelayed(() -> markRead(id, attempt + 1), 1500);
            }
        });
    }

    /**
     * 别处把一条通知看过了（通知页、消息页点开的那条）：本地栈里也摘掉并记账。
     *
     * 这两个页面只调了服务端标已读，没管首页胶囊这一栈，结果胶囊里点开过的通知
     * 还会挂着，看起来就是「看过的通知不消失」。记账用 now 和这条时间取大，
     * 同一条通知之后被重新推下来也不会再冒头。
     */
    public static void dropNoticeFromElsewhere(String noticeId, long at) {
        if (noticeId == null || noticeId.isEmpty()) return;
        String key = "notice:" + noticeId;
        ensure();
        drop(key);
        long seenAt = Math.max(at, System.currentTimeMillis());
        synchronized (Inbox.class) {
            SEEN.put(key, seenAt);
            saveSeen();
        }
    }

    /** 通知页点了「全部已读」：本地栈里的通知类一次摘干净，服务端那边由调用方统一标。 */
    public static void dropAllNoticesFromElsewhere() {
        ensure();
        java.util.List<Ev> all;
        synchronized (Inbox.class) {
            all = new ArrayList<>(LIST);
            long now = System.currentTimeMillis();
            for (Ev e : all) if (e.key.startsWith("notice:")) SEEN.put(e.key, Math.max(e.at, now));
            saveSeen();
        }
        boolean changed = false;
        synchronized (Inbox.class) {
            for (int i = LIST.size() - 1; i >= 0; i--) {
                if (LIST.get(i).key.startsWith("notice:")) {
                    LIST.remove(i);
                    changed = true;
                }
            }
            if (changed) save();
        }
        if (changed) notifyWatch();
    }

    /** 一次清空：本地全记已点掉，服务端未读一起标掉。 */
    public static void dismissAll() {
        ensure();
        java.util.List<Ev> all;
        synchronized (Inbox.class) {
            all = new ArrayList<>(LIST);
            for (Ev e : all) SEEN.put(e.key, e.at);
            saveSeen();
        }
        for (Ev e : all) drop(e);   // 逐条标服务端已读，顺便刷新
    }

    public static void drop(String key) {
        if (key == null || key.isEmpty()) return;
        ensure();
        boolean changed = false;
        synchronized (Inbox.class) {
            for (int i = 0; i < LIST.size(); i++) {
                if (key.equals(LIST.get(i).key)) {
                    LIST.remove(i);
                    changed = true;
                    break;
                }
            }
            if (changed) save();
        }
        if (changed) notifyWatch();
    }

    public static void clear() {
        ensure();
        boolean changed;
        synchronized (Inbox.class) {
            changed = !LIST.isEmpty();
            LIST.clear();
            save();
        }
        if (changed) notifyWatch();
    }

    /** 退出登录时连本地栈一起清掉，免得下个账号看到别人的提醒。 */
    public static void reset() {
        ensure();
        synchronized (Inbox.class) {
            LIST.clear();
            loaded = true;
            sp().edit().remove("stack").apply();
        }
        notifyWatch();
    }

    public static void watch(Runnable r) {
        if (r == null) return;
        synchronized (WATCH) {
            if (!WATCH.contains(r)) WATCH.add(r);
        }
    }

    public static void unwatch(Runnable r) {
        synchronized (WATCH) {
            WATCH.remove(r);
        }
    }

    private static void notifyWatch() {
        // 角标跟着数据走：没有界面在听的时候也要更新（退到后台时桌面图标同样该变）
        MAIN.post(() -> {
            try {
                Badge.sync(App.ctx(), unread());
            } catch (Throwable ignored) {
            }
        });
        final ArrayList<Runnable> copy;
        synchronized (WATCH) {
            copy = new ArrayList<>(WATCH);
        }
        if (copy.isEmpty()) return;
        MAIN.post(() -> {
            for (Runnable r : copy) {
                try {
                    r.run();
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /** 「3 分钟前」这类相对时间，胶囊与面板共用。 */
    public static String ago(long at) {
        if (at <= 0) return "";
        long min = Math.max(0, (System.currentTimeMillis() - at) / 60000L);
        if (min < 1) return "刚刚";
        if (min < 60) return min + " 分钟前";
        if (min < 1440) return (min / 60) + " 小时前";
        if (min < 2880) return "昨天";
        return (min / 1440) + " 天前";
    }
}
