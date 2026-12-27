package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String FILE = "config";
    private static final String DRAFTS = "drafts";
    private static final String CACHE = "cache_posts";
    private static Prefs I;

    private final SharedPreferences sp;
    private final SharedPreferences drafts;
    private final Context app;

    private Prefs(Context c) {
        app = c.getApplicationContext();
        sp = app.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        drafts = app.getSharedPreferences(DRAFTS, Context.MODE_PRIVATE);
    }

    public Context context() { return app; }

    public static synchronized Prefs get(Context c) {
        if (I == null) I = new Prefs(c);
        return I;
    }

    public String owner() { return sp.getString("owner", BuildConfig.DEFAULT_OWNER); }
    public String repo() { return sp.getString("repo", BuildConfig.DEFAULT_REPO); }
    public String branch() { return sp.getString("branch", BuildConfig.DEFAULT_BRANCH); }
    public String api() { return trimSlash(sp.getString("api", BuildConfig.DEFAULT_API)); }
    public String site() { return trimSlash(sp.getString("site", BuildConfig.DEFAULT_SITE)); }
    // 解密结果放内存：每个接口请求都会取一次 token，反复做 AES 解密没有意义
    private String tokenEncCache;
    private String tokenPlainCache;

    /** 用户自己填过就用他的，没填过用打包时内置的令牌，装好即可用。 */
    public String token() {
        String enc = sp.getString("token_enc", "");
        if (tokenEncCache != null && tokenEncCache.equals(enc)) return tokenPlainCache;
        String saved = Crypto.decrypt(enc);
        tokenPlainCache = saved.isEmpty() ? BuildConfig.GH_TOKEN : saved;
        tokenEncCache = enc;
        return tokenPlainCache;
    }
    public String lastWorkflow() { return sp.getString("workflow", ""); }

    /** 云服务套餐的到期时间：默认按购买时（体验版 6 个月）写死，续费后在「站点设置」里校准。 */
    public static final long PLAN_START = 1797209087000L;   // 2026-12-14 08:44
    public static final long PLAN_EXPIRE = 1812988799000L;  // 2027-06-14 23:59:59

    public long planStart() { return sp.getLong("plan_start", PLAN_START); }
    public long planExpire() { return sp.getLong("plan_expire", PLAN_EXPIRE); }
    public void setPlanExpire(long ms) { sp.edit().putLong("plan_expire", ms).apply(); }

    /** 站点上那份云服务用量 JSON 的本地缓存，读不到网络时拿它兜底。 */
    /** 下载管理里的记录（JSON 数组字符串）。 */
    /** 推荐清单的本地副本：进「精选」时先用它铺满，网络拉到新清单再覆盖。 */
    public String manualJson() { return sp.getString("rec_manual", ""); }
    public void setManualJson(String json) {
        sp.edit().putString("rec_manual", json == null ? "" : json).apply();
    }

    public String downloads() { return sp.getString("dl_list", "[]"); }

    /** 桌面图标角标：默认开，靠一条最低优先级的静默通知把未读数顶到图标上。 */
    public boolean badge() { return sp.getBoolean("icon_badge", true); }
    public void saveBadge(boolean on) { sp.edit().putBoolean("icon_badge", on).apply(); }

    public void saveDownloads(String json) {
        sp.edit().putString("dl_list", json == null ? "[]" : json).apply();
    }

    /** 评论 / 私信等后端清单（JSON 数组），可以在「后端与仪表盘」里改地址、换在用。 */
    public String backends() { return sp.getString("backends", "[]"); }

    public void saveBackends(String json) {
        sp.edit().putString("backends", json == null ? "[]" : json).apply();
    }

    public String activeBackend() { return sp.getString("backend_active", ""); }

    public void setActiveBackend(String id) {
        sp.edit().putString("backend_active", id == null ? "" : id).apply();
    }

    public String cloudJson() { return sp.getString("cloud_json", ""); }
    public void saveCloudJson(String raw) {
        sp.edit().putString("cloud_json", raw == null ? "" : raw).apply();
    }


    /** 形如 http://127.0.0.1:7890 或 socks5://127.0.0.1:10808，空串表示直连。 */
    /** 上次跑通的更新下载线路，下次直接先试它，省掉一轮测速。 */
    public String updateSource() { return sp.getString("update_src", ""); }

    public void saveUpdateSource(String id) {
        sp.edit().putString("update_src", id == null ? "" : id).apply();
    }

    public String proxy() { return sp.getString("proxy", "").trim(); }

    public void saveProxy(String proxy) { sp.edit().putString("proxy", proxy == null ? "" : proxy.trim()).apply(); }


    public String commentName() { return sp.getString("comment_name", ""); }

    public String commentEmail() { return sp.getString("comment_email", ""); }

    public void saveCommentIdentity(String name, String email) {
        sp.edit().putString("comment_name", name == null ? "" : name.trim())
                .putString("comment_email", email == null ? "" : email.trim()).apply();
    }

    // ---------- 站点账号（与博客后台同一套账号） ----------
    private String acctEncCache;
    private String acctPlainCache;

    public String accountToken() {
        String enc = sp.getString("acct_token_enc", "");
        if (acctEncCache != null && acctEncCache.equals(enc)) return acctPlainCache;
        acctPlainCache = Crypto.decrypt(enc);
        acctEncCache = enc;
        return acctPlainCache;
    }
    public String accountName() { return sp.getString("acct_name", ""); }
    public String accountEmail() { return sp.getString("acct_email", ""); }
    public String accountRole() { return sp.getString("acct_role", "user"); }
    public String accountAvatar() { return sp.getString("acct_avatar", ""); }
    public String accountBio() { return sp.getString("acct_bio", ""); }
    public String accountUid() { return sp.getString("acct_uid", ""); }
    public long lastNoticeAt() { return sp.getLong("last_notice_at", 0L); }
    public long lastDmAt() { return sp.getLong("last_dm_at", 0L); }
    public void saveLastDmAt(long t) { sp.edit().putLong("last_dm_at", t).apply(); }
    public void saveLastNoticeAt(long t) { sp.edit().putLong("last_notice_at", t).apply(); }

    public void saveAccount(String token, String name, String email, String role) {
        saveAccount(token, name, email, role, accountAvatar(), accountBio(), accountUid());
    }

    public void saveAccount(String token, String name, String email, String role,
                            String avatar, String bio) {
        saveAccount(token, name, email, role, avatar, bio, accountUid());
    }

    public void saveAccount(String token, String name, String email, String role,
                            String avatar, String bio, String uid) {
        sp.edit()
                .putString("acct_uid", uid == null ? "" : uid)
                .putString("acct_token_enc", Crypto.encrypt(token == null ? "" : token))
                .putString("acct_name", name == null ? "" : name)
                .putString("acct_email", email == null ? "" : email)
                .putString("acct_role", role == null || role.isEmpty() ? "user" : role)
                .putString("acct_avatar", avatar == null ? "" : avatar)
                .putString("acct_bio", bio == null ? "" : bio)
                .apply();
    }

    public void clearAccount() {
        sp.edit().remove("acct_token_enc").remove("acct_name")
                .remove("acct_email").remove("acct_role")
                .remove("acct_avatar").remove("acct_bio").remove("acct_uid").apply();
    }

    // ---------- 软件设置：预置主题 / 字号 / 日夜 ----------
    public String uiTheme() { return sp.getString("ui_theme", "zhu"); }

    public void setUiTheme(String v) { sp.edit().putString("ui_theme", v == null || v.isEmpty() ? "zhu" : v).apply(); }

    // ---------- 按时间自动换主题：白天一套、晚上一套 ----------
    public boolean autoTheme() { return sp.getBoolean("auto_theme", false); }

    public void setAutoTheme(boolean v) { sp.edit().putBoolean("auto_theme", v).apply(); }

    public String autoDayTheme() { return sp.getString("auto_day_theme", "zhu"); }

    public void setAutoDayTheme(String v) { sp.edit().putString("auto_day_theme", v == null ? "zhu" : v).apply(); }

    /** 默认夜间落纯黑：纯黑自带夜间，等于天黑自动转深色。 */
    public String autoNightTheme() { return sp.getString("auto_night_theme", "black"); }

    public void setAutoNightTheme(String v) { sp.edit().putString("auto_night_theme", v == null ? "black" : v).apply(); }

    /** 白天从几点开始（0-23），默认 7 点。 */
    public int autoDayHour() { return sp.getInt("auto_day_hour", 7); }

    /** 夜间从几点开始（0-23），默认 19 点。 */
    public int autoNightHour() { return sp.getInt("auto_night_hour", 19); }

    public void setAutoHours(int dayHour, int nightHour) {
        sp.edit().putInt("auto_day_hour", Math.max(0, Math.min(23, dayHour)))
                .putInt("auto_night_hour", Math.max(0, Math.min(23, nightHour))).apply();
    }

    /** 上一次实际生效的主题：主界面回到前台时比对，变了就重建一次。 */
    public String lastSkin() { return sp.getString("last_skin", ""); }

    public void setLastSkin(String v) { sp.edit().putString("last_skin", v == null ? "" : v).apply(); }

    public float fontScale() { return sp.getFloat("font_scale", 1f); }

    public void setFontScale(float v) { sp.edit().putFloat("font_scale", v <= 0 ? 1f : v).apply(); }

    /** builtin 用包里自带的三款中文字体，system 用手机自己的。 */
    public String fontMode() { return sp.getString("font_mode", "builtin"); }

    public void setFontMode(String v) {
        sp.edit().putString("font_mode", v == null || v.isEmpty() ? "builtin" : v).apply();
    }

    /** -1 跟随系统 / 1 日间 / 2 夜间，与 AppCompatDelegate 常量一致。 */
    public int nightMode() { return sp.getInt("night_mode", -1); }

    public void setNightMode(int v) { sp.edit().putInt("night_mode", v).apply(); }

    /** 首次打开的登录页是否已经放过（点「先看看」也算放过，之后从「我的」再进）。 */
    public boolean loginSeen() { return sp.getBoolean("login_seen", false); }

    public void setLoginSeen(boolean v) { sp.edit().putBoolean("login_seen", v).apply(); }

    /** 某个身份的须知是否已经放过一次；升了级（读者→编辑）会重新放。 */
    /** 使用手册只在第一次打开软件时自动弹一次，之后从「我的 → 须知」进。 */
    public boolean manualSeen() { return sp.getBoolean("manual_seen_v1", false); }

    public void setManualSeen(boolean v) { sp.edit().putBoolean("manual_seen_v1", v).apply(); }

    public boolean guideSeen(String role) { return sp.getBoolean("guide_seen_" + role, false); }

    public void setGuideSeen(String role, boolean v) {
        sp.edit().putBoolean("guide_seen_" + role, v).apply();
    }

    public boolean readerMode() { return sp.getBoolean("reader_mode", false); }
    public void setReaderMode(boolean v) { sp.edit().putBoolean("reader_mode", v).apply(); }

    /**
     * 后台来电提醒：默认关。开着才起常驻的来电看守，系统强制它挂一条通知栏常驻条目；
     * 关掉就退回「App 打开着才响」，通知栏一条不留。
     */
    public boolean callRing() { return sp.getBoolean("call_ring", false); }
    public void setCallRing(boolean v) { sp.edit().putBoolean("call_ring", v).apply(); }

    /**
     * 老版本里「后台来电」默认是开的，升级上来会接着挂一条常驻通知。
     * 这里做一次性关停：跑过一次就不再动用户后来手动打开的设置。
     */
    public void migrateCallRingOff() {
        if (sp.getBoolean("call_ring_off_once", false)) return;
        sp.edit().putBoolean("call_ring", false).putBoolean("call_ring_off_once", true).apply();
    }

    /** 胶囊来新通知时给一声轻响 + 振一下；关掉就只剩画面上的脉冲。 */
    public boolean ambientAlert() { return sp.getBoolean("ambient_alert", true); }
    public void setAmbientAlert(boolean v) { sp.edit().putBoolean("ambient_alert", v).apply(); }

    /** 分享卡上次选的配色，下次先把上次那套写在提示里。 */
    public int shareTheme() { return sp.getInt("share_theme", 0); }
    public void setShareTheme(int v) { sp.edit().putInt("share_theme", v).apply(); }

    public boolean commentAnon() { return sp.getBoolean("comment_anon", false); }
    public void setCommentAnon(boolean v) { sp.edit().putBoolean("comment_anon", v).apply(); }


    /** 能读站点就算配好了：GitHub Token 只在发布/改稿时才需要。 */
    public boolean configured() {
        return !site().isEmpty() && (!owner().isEmpty() && !repo().isEmpty() || siteOnly());
    }

    /**
     * 只读站点模式：不碰 GitHub，直接读站点 atom.xml 取文章。
     * 没填 Token 时默认走这条，打开就能看文章，也不用配仓库。
     */
    public boolean siteOnly() {
        return sp.getBoolean("site_only", token().isEmpty());
    }


    public void save(String owner, String repo, String branch, String token, String site, String api) {
        SharedPreferences.Editor e = sp.edit()
                .putString("owner", owner.trim())
                .putString("repo", repo.trim())
                .putString("branch", branch.trim().isEmpty() ? "main" : branch.trim())
                .putString("site", trimSlash(site.trim()))
                .putString("api", trimSlash(api.trim().isEmpty() ? "https://api.github.com" : api.trim()));
        if (token != null && !token.trim().isEmpty()) {
            tokenEncCache = null;
            tokenPlainCache = null;
            e.putString("token_enc", Crypto.encrypt(token.trim()));
        }
        e.apply();
    }

    public void saveToken(String token) {
        tokenEncCache = null;
        tokenPlainCache = null;
        sp.edit().putString("token_enc", Crypto.encrypt(token.trim())).apply();
    }

    public void saveBranch(String branch) {
        sp.edit().putString("branch", branch.trim()).apply();
    }



    public void setAutoDone(boolean v) { sp.edit().putBoolean("auto_done", v).apply(); }

    public void setWorkflow(String id) {
        sp.edit().putString("workflow", id).apply();
    }

    public void saveDraft(String key, String json) {
        drafts.edit().putString(key, json).apply();
    }

    public String loadDraft(String key) {
        return drafts.getString(key, null);
    }

    public void removeDraft(String key) {
        drafts.edit().remove(key).apply();
    }

    /** 有几篇在编辑器里存着、还没发出去的文章。只数 draft: 前缀，别把说说/投稿/链接卡的草稿算进来。 */
    public int draftCount() {
        int n = 0;
        for (String k : drafts.getAll().keySet()) {
            if (k.startsWith("draft:")) n++;
        }
        return n;
    }

    /**
     * 文章草稿清单：{key, 标题, 路径, 修改时间(毫秒字符串)}，按时间倒序。
     * 说明页只拿它列条目，不关心内部 JSON。
     */
    public java.util.List<String[]> draftList() {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, ?> e : drafts.getAll().entrySet()) {
            if (!e.getKey().startsWith("draft:")) continue;
            if (!(e.getValue() instanceof String)) continue;
            String raw = (String) e.getValue();
            if (raw == null || raw.isEmpty()) continue;
            String title = "";
            String path = "";
            long at = 0L;
            try {
                org.json.JSONObject o = new org.json.JSONObject(raw);
                title = o.optString("title");
                path = o.optString("path");
                at = o.optLong("at", 0L);
            } catch (Exception ignored) {
            }
            if (title.trim().isEmpty()) title = "(无标题)";
            if (e.getKey().equals("draft:new")) title = title + "（新稿）";
            out.add(new String[]{e.getKey(), title, path, String.valueOf(at)});
        }
        java.util.Collections.sort(out, (a, b) -> {
            try {
                return Long.compare(Long.parseLong(b[3]), Long.parseLong(a[3]));
            } catch (Exception e) {
                return 0;
            }
        });
        return out;
    }

    /** 把某个 path 的草稿去掉（发布成功后用）。 */
    public void dropDraft(String key) {
        removeDraft(key);
    }

    // ---------- 说说话题：自己攒的 + 最近用过的，都排在内置话题前面 ----------
    private static final String TOPICS = "moment_topics";

    public java.util.List<String> customTopics() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            String raw = sp.getString(TOPICS, "");
            if (!raw.isEmpty()) {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String t = arr.optString(i, "").trim();
                    if (!t.isEmpty() && !out.contains(t)) out.add(t);
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    /** 把话题挪到最前面；超过 40 个丢最旧的。 */
    public void touchTopic(String topic) {
        if (topic == null) return;
        String t = topic.trim().replace("#", "").trim();
        if (t.isEmpty()) return;
        java.util.List<String> now = customTopics();
        now.remove(t);
        now.add(0, t);
        while (now.size() > 40) now.remove(now.size() - 1);
        saveCustomTopics(now);
    }

    public void forgetTopic(String topic) {
        if (topic == null) return;
        java.util.List<String> now = customTopics();
        if (now.remove(topic.trim())) saveCustomTopics(now);
    }

    public void saveCustomTopics(java.util.List<String> topics) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            for (String t : topics) {
                if (t == null || t.trim().isEmpty()) continue;
                arr.put(t.trim());
            }
            sp.edit().putString(TOPICS, arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public void saveCache(String json) {
        sp.edit().putString(CACHE, json).apply();
    }

    public String loadCache() {
        return sp.getString(CACHE, null);
    }

    public static String trimSlash(String s) {
        if (s == null) return "";
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    // ---- 阅读足迹：本地记最近 30 篇，首页/我的里能接着读 ----
    public String readHistory() {
        return sp.getString("read_history", "[]");
    }

    public void pushRead(String path, String title, String date) {
        if (path == null) return;
        path = path.trim();
        if (path.isEmpty()) return;
        try {
            org.json.JSONArray old = new org.json.JSONArray(readHistory());
            org.json.JSONArray now = new org.json.JSONArray();
            org.json.JSONObject me = new org.json.JSONObject();
            me.put("path", path);
            me.put("title", title == null ? "" : title);
            me.put("date", date == null ? "" : date);
            me.put("ts", System.currentTimeMillis());
            now.put(me);
            for (int i = 0; i < old.length() && now.length() < 30; i++) {
                org.json.JSONObject o = old.optJSONObject(i);
                if (o == null) continue;
                if (path.equals(o.optString("path", ""))) continue;
                now.put(o);
            }
            sp.edit().putString("read_history", now.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    /** 「接着读」条被手动关掉的那篇：读到别的文章前不再冒出来。 */
    public String resumeDismissed() {
        return sp.getString("resume_dismissed", "");
    }

    public void setResumeDismissed(String path) {
        sp.edit().putString("resume_dismissed", path == null ? "" : path).apply();
    }

    public void clearReadHistory() {
        sp.edit().putString("read_history", "[]").apply();
    }

    // ---------- 已读通知（本地兜底） ----------
    // 服务端标已读可能慢、可能掉线；本地记住「点过哪些」，重启后也不会又冒出来。
    private static final int READ_NOTICES_CAP = 300;

    public java.util.Set<String> readNotices() {
        java.util.Set<String> out = new java.util.HashSet<>();
        try {
            String raw = sp.getString("read_notices", "");
            if (!raw.isEmpty()) {
                org.json.JSONArray arr = new org.json.JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) out.add(arr.optString(i, ""));
            }
        } catch (Exception ignored) {
        }
        out.remove("");
        return out;
    }

    public void addReadNotice(String id) {
        if (id == null || id.isEmpty()) return;
        java.util.Set<String> now = readNotices();
        if (!now.add(id)) return;
        saveReadNotices(now);
    }

    public void saveReadNotices(java.util.Collection<String> ids) {
        try {
            org.json.JSONArray arr = new org.json.JSONArray();
            int i = 0;
            for (String id : ids) {
                if (id == null || id.isEmpty()) continue;
                arr.put(id);
                if (++i >= READ_NOTICES_CAP) break;
            }
            sp.edit().putString("read_notices", arr.toString()).apply();
        } catch (Exception ignored) {
        }
    }
}
