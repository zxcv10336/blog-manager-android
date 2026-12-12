package io.github.zxcv10336.blogadmin;

import android.app.Activity;

/** 全局只有一套主题：纸墨朱红，和博客 themes/dreamlandbook 对齐。 */
public final class Skin {

    private Skin() {
    }

    public static void apply(Activity a) {
        a.setTheme(R.style.Theme_BlogAdmin);
    }
}
