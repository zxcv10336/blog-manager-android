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
    /** 用户自己填过就用他的，没填过用打包时内置的令牌，装好即可用。 */
    public String token() {
        String saved = Crypto.decrypt(sp.getString("token_enc", ""));
        return saved.isEmpty() ? BuildConfig.GH_TOKEN : saved;
    }
    public String lastWorkflow() { return sp.getString("workflow", ""); }

    /** 云服务套餐的到期时间：默认按购买时（体验版 6 个月）写死，续费后在「站点设置」里校准。 */
    public static final long PLAN_START = 1797209087000L;   // 2026-12-14 08:44
    public static final long PLAN_EXPIRE = 1812988799000L;  // 2027-06-14 23:59:59

    public long planStart() { return sp.getLong("plan_start", PLAN_START); }
    public String planName() { return sp.getString("plan_name", "体验版"); }
    public long planExpire() { return sp.getLong("plan_expire", PLAN_EXPIRE); }
    public void setPlanExpire(long ms) { sp.edit().putLong("plan_expire", ms).apply(); }

    /** 站点上那份云服务用量 JSON 的本地缓存，读不到网络时拿它兜底。 */
    /** 下载管理里的记录（JSON 数组字符串）。 */
    public String downloads() { return sp.getString("dl_list", "[]"); }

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

    public String themeName() { return sp.getString("theme_name", ""); }

    /** 形如 http://127.0.0.1:7890 或 socks5://127.0.0.1:10808，空串表示直连。 */
    /** 上次跑通的更新下载线路，下次直接先试它，省掉一轮测速。 */
    public String updateSource() { return sp.getString("update_src", ""); }

    public void saveUpdateSource(String id) {
        sp.edit().putString("update_src", id == null ? "" : id).apply();
    }

    public String proxy() { return sp.getString("proxy", "").trim(); }

    public void saveProxy(String proxy) { sp.edit().putString("proxy", proxy == null ? "" : proxy.trim()).apply(); }

    public void saveThemeName(String name) { sp.edit().putString("theme_name", name == null ? "" : name).apply(); }

    public String commentName() { return sp.getString("comment_name", ""); }

    public String commentEmail() { return sp.getString("comment_email", ""); }

    public void saveCommentIdentity(String name, String email) {
        sp.edit().putString("comment_name", name == null ? "" : name.trim())
                .putString("comment_email", email == null ? "" : email.trim()).apply();
    }

    // ---------- 站点账号（与博客后台同一套账号） ----------
    public String accountToken() { return Crypto.decrypt(sp.getString("acct_token_enc", "")); }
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

    public float fontScale() { return sp.getFloat("font_scale", 1f); }

    public void setFontScale(float v) { sp.edit().putFloat("font_scale", v <= 0 ? 1f : v).apply(); }

    /** -1 跟随系统 / 1 日间 / 2 夜间，与 AppCompatDelegate 常量一致。 */
    public int nightMode() { return sp.getInt("night_mode", -1); }

    public void setNightMode(int v) { sp.edit().putInt("night_mode", v).apply(); }

    /** 首次打开的登录页是否已经放过（点「先看看」也算放过，之后从「我的」再进）。 */
    public boolean loginSeen() { return sp.getBoolean("login_seen", false); }

    public void setLoginSeen(boolean v) { sp.edit().putBoolean("login_seen", v).apply(); }

    /** 某个身份的须知是否已经放过一次；升了级（读者→编辑）会重新放。 */
    public boolean guideSeen(String role) { return sp.getBoolean("guide_seen_" + role, false); }

    public void setGuideSeen(String role, boolean v) {
        sp.edit().putBoolean("guide_seen_" + role, v).apply();
    }

    public boolean readerMode() { return sp.getBoolean("reader_mode", false); }
    public void setReaderMode(boolean v) { sp.edit().putBoolean("reader_mode", v).apply(); }

    public boolean commentAnon() { return sp.getBoolean("comment_anon", false); }
    public void setCommentAnon(boolean v) { sp.edit().putBoolean("comment_anon", v).apply(); }

    public boolean hasCommentIdentity() {
        return !commentName().isEmpty() && commentEmail().contains("@");
    }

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

    public void setSiteOnly(boolean v) { sp.edit().putBoolean("site_only", v).apply(); }

    public void save(String owner, String repo, String branch, String token, String site, String api) {
        SharedPreferences.Editor e = sp.edit()
                .putString("owner", owner.trim())
                .putString("repo", repo.trim())
                .putString("branch", branch.trim().isEmpty() ? "main" : branch.trim())
                .putString("site", trimSlash(site.trim()))
                .putString("api", trimSlash(api.trim().isEmpty() ? "https://api.github.com" : api.trim()));
        if (token != null && !token.trim().isEmpty()) {
            e.putString("token_enc", Crypto.encrypt(token.trim()));
        }
        e.apply();
    }

    public void saveToken(String token) {
        sp.edit().putString("token_enc", Crypto.encrypt(token.trim())).apply();
    }

    public void saveBranch(String branch) {
        sp.edit().putString("branch", branch.trim()).apply();
    }

    public void saveSite(String site) {
        sp.edit().putString("site", trimSlash(site.trim())).apply();
    }

    public boolean autoDone() { return sp.getBoolean("auto_done", false); }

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

    public void clearReadHistory() {
        sp.edit().putString("read_history", "[]").apply();
    }
}
