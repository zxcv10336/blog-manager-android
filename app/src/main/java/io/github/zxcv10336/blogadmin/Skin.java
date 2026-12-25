package io.github.zxcv10336.blogadmin;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.util.TypedValue;

import androidx.core.content.ContextCompat;

/**
 * 全局皮肤：预置主题（纸墨朱红 / 青瓷 / 靛蓝）+ 字号 + 日夜模式。
 * 主题只换「朱红」这一支，纸底与墨色仍由 values / values-night 决定。
 */
public final class Skin {

    public static final String THEME_ZHU = "zhu";
    public static final String THEME_JADE = "jade";
    public static final String THEME_INDIGO = "indigo";
    /** 磨砂：冷雾底 + 半透白玻璃 + 白亮描边。换的不只是主色，整层玻璃面都换。 */
    public static final String THEME_FROST = "frost";
    /** 纯白 / 纯黑：不带雾的极端两套。明暗由主题自己定（白固定日间、黑固定夜间），
     *  因为布局里还有一批写死的 @color/ink，只有让资源整体走对应那一套才不会黑底黑字。 */
    /** 暖沙 / 青瓷 / 日落：三套暖冷偏色，主色在夜间会提亮一档。 */
    public static final String THEME_SAND = "sand";
    public static final String THEME_CELADON = "celadon";
    public static final String THEME_SUNSET = "sunset";
    public static final String THEME_WHITE = "white";
    public static final String THEME_BLACK = "black";

    private Skin() {
    }

    public static int themeRes(String name) {
        if (THEME_JADE.equals(name)) return R.style.Theme_BlogAdmin_Jade;
        if (THEME_INDIGO.equals(name)) return R.style.Theme_BlogAdmin_Indigo;
        if (THEME_FROST.equals(name)) return R.style.Theme_BlogAdmin_Frosted;
        if (THEME_SAND.equals(name)) return R.style.Theme_BlogAdmin_Sand;
        if (THEME_CELADON.equals(name)) return R.style.Theme_BlogAdmin_Celadon;
        if (THEME_SUNSET.equals(name)) return R.style.Theme_BlogAdmin_Sunset;
        if (THEME_WHITE.equals(name)) return R.style.Theme_BlogAdmin_White;
        if (THEME_BLACK.equals(name)) return R.style.Theme_BlogAdmin_Black;
        return R.style.Theme_BlogAdmin;
    }

    /**
     * 当前实际该用的主题：开了自动换主题就按时段在白天/夜间两套里挑，
     * 否则就是用户手选的那套。所有取色入口都走这里，避免两处判断打架。
     */
    public static String effective(Context c) {
        Prefs p = Prefs.get(c);
        if (!p.autoTheme()) return p.uiTheme();
        java.util.Calendar cal = java.util.Calendar.getInstance();
        int h = cal.get(java.util.Calendar.HOUR_OF_DAY);
        int day = p.autoDayHour(), night = p.autoNightHour();
        // 白天区间跨零点也成立（比如 20 点算白天、6 点算夜晚）
        boolean isDay = day < night ? (h >= day && h < night) : (h >= day || h < night);
        return isDay ? p.autoDayTheme() : p.autoNightTheme();
    }

    /** 主题 key 转中文名：主题页、设置页、自动换皮提示都用这一处。 */
    public static String themeName(String key) {
        if (THEME_JADE.equals(key)) return "薄荷";
        if (THEME_INDIGO.equals(key)) return "暮紫";
        if (THEME_FROST.equals(key)) return "磨砂";
        if (THEME_SAND.equals(key)) return "暖沙";
        if (THEME_CELADON.equals(key)) return "青瓷";
        if (THEME_SUNSET.equals(key)) return "日落";
        if (THEME_WHITE.equals(key)) return "纯白";
        if (THEME_BLACK.equals(key)) return "纯黑";
        return "云蓝";
    }

    public static void apply(Activity a) {
        a.setTheme(themeRes(effective(a)));
    }

    /** 字号：把 fontScale 写进 Configuration，整个 App 的字跟着放大缩小。 */
    public static Context wrap(Context base) {
        float scale = Prefs.get(base).fontScale();
        if (Math.abs(scale - 1f) < 0.01f) return base;
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.fontScale = scale;
        return base.createConfigurationContext(c);
    }

    /** 这套主题是否自带明暗：自带就不许用户再手动改。 */
    public static boolean forcesNight(String theme) {
        return THEME_WHITE.equals(theme) || THEME_BLACK.equals(theme);
    }

    /** 实际生效的明暗：纯白固定日间、纯黑固定夜间，其余听用户的。 */
    public static int nightModeFor(String theme, int userMode) {
        if (THEME_WHITE.equals(theme)) return androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_NO;
        if (THEME_BLACK.equals(theme)) return androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES;
        return userMode;
    }

    /** 这套主题按深色画还是浅色画：纯黑永远深、纯白永远浅，自绘部件按它取色。 */
    public static boolean dark(Context c) {
        String t = effective(c);
        if (THEME_BLACK.equals(t)) return true;
        if (THEME_WHITE.equals(t)) return false;
        return night(c);
    }

    /** 顶/底玻璃要采样背面时铺的底色：纯黑取真黑、纯白取纯白，别让极端两套漏出灰。 */
    public static int backdrop(Context c) {
        String t = effective(c);
        if (THEME_BLACK.equals(t)) return 0xFF000000;
        if (THEME_WHITE.equals(t)) return 0xFFFFFFFF;
        return dark(c) ? 0xFF0B0F16 : 0xFFF4F6FB;
    }

    /** 是否夜间：全 App 只认这一处判断。 */
    public static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public static int brand(Context c) { return attr(c, R.attr.cBrand); }

    public static int onBrand(Context c) { return attr(c, R.attr.cOnBrand); }

    public static int brandDeep(Context c) { return attr(c, R.attr.cBrandDeep); }

    public static int brandSoft(Context c) { return attr(c, R.attr.cBrandSoft); }

    public static int ink(Context c) { return attr(c, R.attr.cInk); }

    public static int inkSoft(Context c) { return attr(c, R.attr.cInkSoft); }

    public static int inkFaint(Context c) { return attr(c, R.attr.cInkFaint); }

    public static int line(Context c) { return attr(c, R.attr.cLine); }

    public static int surface(Context c) { return attr(c, R.attr.cSurface); }

    public static int warn(Context c) { return ContextCompat.getColor(c, R.color.warn); }

    public static int ok(Context c) { return ContextCompat.getColor(c, R.color.ok); }

    public static int bad(Context c) { return ContextCompat.getColor(c, R.color.bad); }

    /** 给颜色加透明度，0~1。 */
    public static int alpha(int color, float a) {
        int al = Math.max(0, Math.min(255, Math.round(255 * a)));
        return (color & 0x00FFFFFF) | (al << 24);
    }

    private static int attr(Context c, int attrId) {
        if (c == null || c.getTheme() == null) return 0xFF000000;
        TypedValue tv = new TypedValue();
        if (!c.getTheme().resolveAttribute(attrId, tv, true)) return 0xFF000000;
        if (tv.resourceId != 0) return ContextCompat.getColor(c, tv.resourceId);
        return tv.data;
    }
}
