package io.github.zxcv10336.blogadmin.ui;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.Account;
import io.github.zxcv10336.blogadmin.Comments;
import io.github.zxcv10336.blogadmin.DmChatActivity;
import io.github.zxcv10336.blogadmin.R;

/**
 * 读者名片：头像、昵称、注册天数、简介、评论数，底部一键私信。
 * 站点评论区、App 评论区与评论管理点名字都走这里，样子保持一套。
 */
public final class UserCard {

    private UserCard() {}

    /** 直接给名片数据。 */
    public static Dialog show(Context ctx, Comments.Card card) {
        final Dialog dialog = AppDialog.base(ctx);
        View root = View.inflate(ctx, R.layout.dialog_user_card, null);
        TextView av = root.findViewById(R.id.uc_av);
        TextView name = root.findViewById(R.id.uc_name);
        TextView meta = root.findViewById(R.id.uc_meta);
        TextView bio = root.findViewById(R.id.uc_bio);
        TextView dm = root.findViewById(R.id.uc_dm);

        root.findViewById(R.id.uc_close).setOnClickListener(v -> dialog.dismiss());

        if (card == null) {
            Av.bind(av, "读", "", 20f);
            name.setText("读者");
            meta.setText("游客留言 · 未注册账号");
            bio.setText("这位访客还没注册，注册后才能收到私信。");
            dm.setVisibility(View.GONE);
        } else {
            Av.bindLarge(av, card.name, card.avatar);
            Av.role(av, card.role);
            name.setText(card.name.isEmpty() ? "读者" : card.name);
            StringBuilder sb = new StringBuilder();
            long days = card.createdAt > 0
                    ? Math.max(1, (System.currentTimeMillis() - card.createdAt) / 86400000L + 1) : 0;
            if (card.isAdmin()) sb.append("博主 · ");
            else if (card.isEditor()) sb.append("编辑 · ");
            if (days > 0) sb.append("加入第 ").append(days).append(" 天 · ");
            if (card.createdAt > 0) sb.append(fmt(card.createdAt)).append(" 注册 · ");
            sb.append("评论 ").append(card.comments).append(" 条");
            meta.setText(sb.toString());
            bio.setText(card.bio == null || card.bio.isEmpty() ? "还没有写自我介绍。" : card.bio);

            boolean me = Account.loggedIn() && card.name.equals(Account.name());
            if (me || card.uid.isEmpty()) {
                dm.setVisibility(View.GONE);
            } else {
                dm.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (!Account.loggedIn()) {
                        Toast.makeText(ctx, "登录后才能私信", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    DmChatActivity.open(ctx, card.uid, card.name);
                });
            }
        }

        dialog.setContentView(root);
        AppDialog.show(dialog);
        return dialog;
    }

    /** 只有 uid 或昵称时先拉名片再弹。 */
    public static void open(Context ctx, String uid, String name) {
        Comments.card(uid, name, new Comments.CardCb() {
            @Override public void ok(Comments.Card card) {
                if (card == null && (uid == null || uid.isEmpty())) {
                    show(ctx, null);
                    return;
                }
                show(ctx, card);
            }

            @Override public void fail(String message) {
                Toast.makeText(ctx, "名片读取失败：" + message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private static String fmt(long at) {
        if (at <= 0) return "—";
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
        return f.format(new Date(at));
    }
}
