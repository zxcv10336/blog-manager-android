package io.github.zxcv10336.blogadmin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

/**
 * 桌面图标角标。
 *
 * Android 没有统一的「设置角标数字」接口，各家桌面（MIUI / HyperOS、EMUI、ColorOS、OriginOS…）
 * 认的都是「挂着 number 的通知」：通知在，就画那个数字；通知撤了，数字消失。
 * 所以这里走一条最低优先级的静默通知——不响、不震、不占通知栏位置（IMPORTANCE_MIN 在 8.0+ 不显示图标），
 * 只在支持角标的桌面上把未读数顶出来。
 *
 * 不支持角标的桌面（原生 Pixel Launcher 之类）什么也看不到，也不会打扰。
 */
public final class Badge {

    private static final String CHANNEL = "badge";
    private static final int ID = 9101;

    /** 上一次推出去的数字：一样就不重复发通知，省得桌面反复闪。 */
    private static int last = -1;

    private Badge() {
    }

    /** 数据一变就调一次；0 表示全部读完，把角标撤掉。 */
    public static void sync(final Context ctx, final int count) {
        if (ctx == null) return;
        if (!Prefs.get(ctx).badge()) {
            cancel(ctx);
            return;
        }
        if (count == last) return;
        last = count;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (count <= 0) {
                nm.cancel(ID);
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "未读角标",
                        NotificationManager.IMPORTANCE_MIN);
                ch.setDescription("只用来在桌面图标上显示未读数，不出声、不占通知栏");
                ch.setShowBadge(true);
                ch.setSound(null, null);
                ch.enableVibration(false);
                nm.createNotificationChannel(ch);
            }
            Intent i = new Intent(ctx, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, i,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            // 角标一般只画得下两位数，超了就显示 99+
            final String shown = count > 99 ? "99+" : String.valueOf(count);
            Notification n = new NotificationCompat.Builder(ctx, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_chat)
                    .setContentTitle("升卿")
                    .setContentText(shown + " 条未读")
                    .setNumber(Math.min(count, 99))
                    .setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
                    .setPriority(NotificationCompat.PRIORITY_MIN)
                    .setSilent(true)
                    .setOnlyAlertOnce(true)
                    .setOngoing(false)
                    .setAutoCancel(false)
                    .setContentIntent(pi)
                    .build();
            nm.notify(ID, n);
        } catch (Throwable ignored) {
        }
    }

    public static void cancel(Context ctx) {
        last = 0;
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(ID);
        } catch (Throwable ignored) {
        }
    }

    /** 开关一关，立刻把已经挂上去的角标撤掉。 */
    public static void refresh(Context ctx) {
        last = -1;
        sync(ctx, Account.loggedIn() ? Inbox.unread() : 0);
    }
}
