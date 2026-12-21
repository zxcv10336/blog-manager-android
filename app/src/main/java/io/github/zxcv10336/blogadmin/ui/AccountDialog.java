package io.github.zxcv10336.blogadmin.ui;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import io.github.zxcv10336.blogadmin.R;

/** 账号弹窗：登录 / 注册 / 改密码，统一走纸墨弹窗样式。 */
public final class AccountDialog {

    public static final int LOGIN = 0;
    public static final int REGISTER = 1;
    public static final int PASSWORD = 2;

    public interface OnSubmit {
        void onSubmit(Dialog dialog, String name, String account, String password, String newPassword);
    }

    private AccountDialog() {}

    public static Dialog show(Context ctx, int mode, OnSubmit cb) {
        final Dialog dialog = AppDialog.base(ctx);
        View root = View.inflate(ctx, R.layout.dialog_account, null);

        TextView title = root.findViewById(R.id.acc_title);
        TextView sub = root.findViewById(R.id.acc_sub);
        final EditText name = root.findViewById(R.id.acc_name);
        final EditText account = root.findViewById(R.id.acc_account);
        final EditText pass = root.findViewById(R.id.acc_pass);
        final EditText fresh = root.findViewById(R.id.acc_new);
        final TextView msg = root.findViewById(R.id.acc_msg);
        TextView submit = root.findViewById(R.id.acc_submit);
        TextView cancel = root.findViewById(R.id.acc_cancel);

        if (mode == REGISTER) {
            title.setText("注册账号");
            sub.setText("注册后评论带身份；邮箱只用于认人，不公开。");
            submit.setText("注册并登录");
            account.setHint("邮箱");
        } else if (mode == PASSWORD) {
            title.setText("修改密码");
            sub.setText("站点与 App 同一账号，改完在其它设备重新登录即可。");
            submit.setText("保存");
            name.setVisibility(View.GONE);
            account.setVisibility(View.GONE);
            pass.setHint("当前密码");
            fresh.setVisibility(View.VISIBLE);
        } else {
            title.setText("登录");
            sub.setText("用博客后台同一个账号，博主账号可管理评论。");
            submit.setText("登录");
            name.setVisibility(View.GONE);
        }

        cancel.setOnClickListener(v -> dialog.dismiss());
        submit.setOnClickListener(v -> {
            msg.setText("");
            if (cb != null) {
                cb.onSubmit(dialog, name.getText().toString().trim(),
                        account.getText().toString().trim(),
                        pass.getText().toString(),
                        fresh.getText().toString());
            }
        });

        dialog.setContentView(root);
        AppDialog.show(dialog);
        return dialog;
    }

    public static void error(Dialog dialog, String message) {
        if (dialog == null || dialog.getWindow() == null) return;
        TextView msg = dialog.findViewById(R.id.acc_msg);
        if (msg != null) msg.setText(message == null ? "" : message);
    }

    public static void close(Dialog dialog) {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }
}
