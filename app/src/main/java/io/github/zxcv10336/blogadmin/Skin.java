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

    private Skin() {
    }

    public static int themeRes(String name) {
        if (THEME_JADE.equals(name)) return R.style.Theme_BlogAdmin_Jade;
        if (THEME_INDIGO.equals(name)) return R.style.Theme_BlogAdmin_Indigo;
        if (THEME_FROST.equals(name)) return R.style.Theme_BlogAdmin_Frosted;
        return R.style.Theme_BlogAdmin;
    }

    public static void apply(Activity a) {
        a.setTheme(themeRes(Prefs.get(a).uiTheme()));
    }

    /** 字号：把 fontScale 写进 Configuration，整个 App 的字跟着放大缩小。 */
    public static Context wrap(Context base) {
        float scale = Prefs.get(base).fontScale();
        if (Math.abs(scale - 1f) < 0.01f) return base;
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.fontScale = scale;
        return base.createConfigurationContext(c);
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
