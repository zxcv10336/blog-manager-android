package io.github.zxcv10336.blogadmin;

import android.content.Context;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * 弹窗走这条路：内容和普通页面一样吃主题字体。
 *
 * Dialog 不经过 BaseActivity.setContentView，字体统一那一套扫不到它，
 * 所以在这里重写 show()，等弹窗真正建出来再换一次字。
 */
public class Dialogs extends MaterialAlertDialogBuilder {

    private final Context ctx;

    public Dialogs(Context c) {
        super(c);
        this.ctx = c;
    }

    public Dialogs(Context c, int themeResId) {
        super(c, themeResId);
        this.ctx = c;
    }

    @Override
    public AlertDialog show() {
        AlertDialog d = super.show();
        try {
            if (d != null && d.getWindow() != null) {
                Fonts.apply(d.getWindow().getDecorView(), Fonts.themeKind(ctx));
            }
        } catch (Throwable ignored) {
        }
        return d;
    }
}
