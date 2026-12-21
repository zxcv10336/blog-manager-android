package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;


/**
 * 通知点击的落点：一条通知该弹窗还是该跳哪一页，全部集中在这里。
 * 消息页的通知卡和「全部通知」页共用同一份判定，避免两边行为跑偏。
 */
public final class NoticeRouter {

    private NoticeRouter() { }

    public static void open(Context ctx, Comments.Notice n) {
        if (ctx == null || n == null) return;
        String page = n.page == null ? "" : n.page;
        String kind = n.kind == null ? "" : n.kind;

        // 审核结果：先说清楚通过还是驳回，通过了能直接去看
        if ("review".equals(kind)) {
            boolean ok = "published".equals(n.status);
            androidx.appcompat.app.AlertDialog.Builder b =
                    new androidx.appcompat.app.AlertDialog.Builder(ctx)
                            .setTitle(ok ? "投稿已通过" : "投稿未通过")
                            .setMessage(n.excerpt == null || n.excerpt.isEmpty()
                                    ? (ok ? "已经上线了。" : "可以改一改再投。") : n.excerpt)
                            .setNegativeButton("知道了", null);
            if (ok && !page.isEmpty()) {
                b.setPositiveButton("去看看", (d, w) -> {
                    Intent i = new Intent(ctx, ReadActivity.class);
                    i.putExtra("path", page);
                    i.putExtra("title", "");
                    i.putExtra("date", "");
                    ctx.startActivity(i);
                });
            }
            b.show();
            return;
        }
        // 关注：直接去对方主页，顺手回关
        if ("follow".equals(kind)) {
            if (n.fromUid != null && !n.fromUid.isEmpty()) {
                UserPageActivity.open(ctx, n.fromUid, n.fromName);
            }
            return;
        }
        // 说说被评论、被点赞：直达那条说说的详情
        if ("momcomment".equals(kind) || "momreply".equals(kind)
                || "like".equals(kind) || "fav".equals(kind)) {
            String mid = n.mid == null ? "" : n.mid;
            if (!mid.isEmpty()) {
                Comments.findMoment(mid, new Comments.MomentOneCb() {
                    @Override public void ok(Comments.Moment m) {
                        MomentDetailActivity.open(ctx, m);
                    }

                    @Override public void fail(String message) {
                        UserPageActivity.openAt(ctx, Account.uid(), Account.name(), 1);
                    }
                });
            } else {
                UserPageActivity.openAt(ctx, Account.uid(), Account.name(), 1);
            }
            return;
        }
        // 有人投稿：博主直接去审稿页
        if ("submit".equals(kind)) {
            ctx.startActivity(new Intent(ctx, SubmissionsActivity.class));
            return;
        }
        if (page.isEmpty()) return;
        Intent i = new Intent(ctx, ReadActivity.class);
        i.putExtra("path", page);
        i.putExtra("title", "");
        i.putExtra("date", "");
        ctx.startActivity(i);
    }
}
