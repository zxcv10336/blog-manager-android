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
    public String token() { return Crypto.decrypt(sp.getString("token_enc", "")); }
    public String lastWorkflow() { return sp.getString("workflow", ""); }

    public String themeName() { return sp.getString("theme_name", ""); }

    /** 形如 http://127.0.0.1:7890 或 socks5://127.0.0.1:10808，空串表示直连。 */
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

    public void saveAccount(String token, String name, String email, String role) {
        sp.edit()
                .putString("acct_token_enc", Crypto.encrypt(token == null ? "" : token))
                .putString("acct_name", name == null ? "" : name)
                .putString("acct_email", email == null ? "" : email)
                .putString("acct_role", role == null || role.isEmpty() ? "user" : role)
                .apply();
    }

    public void clearAccount() {
        sp.edit().remove("acct_token_enc").remove("acct_name")
                .remove("acct_email").remove("acct_role").apply();
    }

    public boolean hasCommentIdentity() {
        return !commentName().isEmpty() && commentEmail().contains("@");
    }

    public boolean configured() {
        return !token().isEmpty() && !owner().isEmpty() && !repo().isEmpty();
    }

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
}
