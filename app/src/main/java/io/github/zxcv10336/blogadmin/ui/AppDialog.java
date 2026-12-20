package io.github.zxcv10336.blogadmin.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.zxcv10336.blogadmin.R;

/**
 * 全站统一的纸墨弹窗：圆角纸卡、朱红主按钮、同一套字号与留白。
 * 所有二次确认和长按菜单都走这里，避免各页面弹窗样式割裂。
 */
public final class AppDialog {

    public interface OnPick {
        void onPick(int index);
    }

    private AppDialog() {}

    /** 底部式操作菜单：标题 + 说明 + 若干选项 + 取消。 */
    public static Dialog sheet(Context ctx, String title, String subtitle,
                               String[] labels, int dangerIndex, OnPick cb) {
        final Dialog dialog = base(ctx);
        View root = View.inflate(ctx, R.layout.dialog_action_sheet, null);
        ((TextView) root.findViewById(R.id.dlg_title)).setText(title);

        TextView sub = root.findViewById(R.id.dlg_subtitle);
        if (subtitle == null || subtitle.isEmpty()) {
            sub.setVisibility(View.GONE);
        } else {
            sub.setText(subtitle);
        }

        LinearLayout options = root.findViewById(R.id.dlg_options);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView row = new TextView(ctx);
            row.setText(labels[i]);
            row.setTextSize(15f);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(ctx, 22), 0, dp(ctx, 22), 0);
            row.setMinHeight(dp(ctx, 54));
            row.setTextColor(ctx.getColor(i == dangerIndex ? R.color.brand : R.color.ink));
            row.setBackgroundResource(selectableBackground(ctx));
            row.setOnClickListener(v -> {
                dialog.dismiss();
                if (cb != null) cb.onPick(index);
            });
            options.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (i < labels.length - 1) {
                View line = new View(ctx);
                line.setBackgroundColor(ctx.getColor(R.color.line));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1));
                lp.leftMargin = dp(ctx, 22);
                lp.rightMargin = dp(ctx, 22);
                options.addView(line, lp);
            }
        }

        root.findViewById(R.id.dlg_cancel).setOnClickListener(v -> dialog.dismiss());
        dialog.setContentView(root);
        show(dialog);
        return dialog;
    }

    /** 二次确认：同一张纸卡 + 描边取消 + 朱红主按钮。 */
    public static Dialog confirm(Context ctx, String title, String message,
                                 String positive, boolean danger, Runnable onOk) {
        final Dialog dialog = base(ctx);
        View root = View.inflate(ctx, R.layout.dialog_confirm, null);
        ((TextView) root.findViewById(R.id.dlg_title)).setText(title);

        TextView msg = root.findViewById(R.id.dlg_message);
        if (message == null || message.isEmpty()) {
            msg.setVisibility(View.GONE);
        } else {
            msg.setText(message);
        }

        TextView neg = root.findViewById(R.id.dlg_negative);
        neg.setOnClickListener(v -> dialog.dismiss());

        TextView pos = root.findViewById(R.id.dlg_positive);
        pos.setText(positive);
        if (!danger) {
            pos.setTextColor(ctx.getColor(R.color.on_brand));
        }
        pos.setOnClickListener(v -> {
            dialog.dismiss();
            if (onOk != null) onOk.run();
        });

        dialog.setContentView(root);
        show(dialog);
        return dialog;
    }

    static Dialog base(Context ctx) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.45f;
            w.setAttributes(lp);
        }
        return d;
    }

    static void show(Dialog dialog) {
        dialog.show();
        Window w = dialog.getWindow();
        if (w == null) return;
        int width = dialog.getContext().getResources().getDisplayMetrics().widthPixels
                - dp(dialog.getContext(), 48);
        w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static int selectableBackground(Context ctx) {
        android.util.TypedValue tv = new android.util.TypedValue();
        ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        return tv.resourceId;
    }

    private static int dp(Context ctx, int v) {
        return Math.round(ctx.getResources().getDisplayMetrics().density * v);
    }

    /** 带输入框的弹窗：回复评论、写短文本用，和纸墨弹窗同一套样式。 */
    public static Dialog prompt(Context ctx, String title, String subtitle, String hint,
                                String initial, java.util.function.BiConsumer<Dialog, String> onSend) {
        final Dialog dialog = base(ctx);
        View root = View.inflate(ctx, R.layout.dialog_prompt, null);
        ((TextView) root.findViewById(R.id.dp_title)).setText(title);
        TextView sub = root.findViewById(R.id.dp_sub);
        sub.setText(subtitle == null ? "" : subtitle);
        sub.setVisibility(subtitle == null || subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        EditText input = root.findViewById(R.id.dp_input);
        input.setHint(hint == null ? "" : hint);
        if (initial != null) input.setText(initial);
        TextView error = root.findViewById(R.id.dp_error);
        root.findViewById(R.id.dp_cancel).setOnClickListener(v -> dialog.dismiss());
        root.findViewById(R.id.dp_send).setOnClickListener(v -> {
            String text = input.getText().toString().trim();
            if (text.isEmpty()) {
                error.setText("内容不能为空。");
                return;
            }
            error.setText("");
            onSend.accept(dialog, text);
        });
        dialog.setContentView(root);
        show(dialog);
        input.requestFocus();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        return dialog;
    }
}
