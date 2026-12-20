package io.github.zxcv10336.blogadmin;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.util.List;

/**
 * 后台收消息：App 退到后台或进程被杀后，靠系统闹钟每隔一段时间自己问一次服务端，
 * 有新的评论回复 / 私信就发系统通知。不用 WorkManager，免得加依赖。
 */
public final class BgPoll {

    public static final String ACTION = "io.github.zxcv10336.blogadmin.BG_POLL";
    private static final long EVERY = 10 * 60 * 1000L;
    private static final int REQ = 0x9a1;

    private BgPoll() {
    }

    /** App 活着、且登录了才排下一次；没登录就不排。 */
    public static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        if (!Account.loggedIn()) {
            cancel(ctx);
            return;
        }
        long at = System.currentTimeMillis() + EVERY;
        PendingIntent pi = pending(ctx);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(pending(ctx));
    }

    private static PendingIntent pending(Context ctx) {
        Intent i = new Intent(ctx, PollReceiver.class).setAction(ACTION);
        int flag = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) flag |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(ctx, REQ, i, flag);
    }

    /** 真正干活：查一次消息，比上次记录的新的就发通知。 */
    public static void runOnce(Context ctx) {
        if (!Account.loggedIn()) return;
        final Prefs p = Prefs.get(ctx);
        final long lastNotice = p.lastNoticeAt();
        final long lastDm = p.lastDmAt();

        Comments.notices(new Comments.NoticesCb() {
            @Override public void ok(List<Comments.Notice> items, int unread) {
                if (items == null || items.isEmpty()) return;
                Comments.Notice top = items.get(0);
                if (lastNotice <= 0) {
                    // 第一次只记时间点，不补发历史
                    p.saveLastNoticeAt(top.createdAt);
                    return;
                }
                if (top.createdAt <= lastNotice) return;
                p.saveLastNoticeAt(top.createdAt);
                String who = top.fromName == null || top.fromName.isEmpty() ? "有人" : top.fromName;
                String what = "reply".equals(top.kind) ? who + " 回复了你" : who + " 评论了文章";
                Notify.push(ctx, what, top.excerpt == null ? "" : top.excerpt, "comments", "评论消息");
            }

            @Override public void fail(String message) {
            }
        });

        Comments.dmCheck(new Comments.PingCb() {
            @Override public void ok(int unread, Comments.DmPing latest) {
                if (latest == null) return;
                if (lastDm <= 0) {
                    p.saveLastDmAt(latest.createdAt);
                    return;
                }
                if (latest.createdAt <= lastDm) return;
                p.saveLastDmAt(latest.createdAt);
                String who = latest.fromName == null || latest.fromName.isEmpty() ? "有人" : latest.fromName;
                Notify.push(ctx, who + " 私信你", latest.excerpt == null ? "" : latest.excerpt, "dm", "私信");
            }

            @Override public void fail(String message) {
            }
        });
    }
}
