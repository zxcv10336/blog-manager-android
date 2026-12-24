package io.github.zxcv10336.blogadmin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import java.util.List;

/**
 * 下载期间的前台服务。作用只有一个：让软件内下载在退到后台后继续跑。
 * 通知栏里显示的是本 App 自己的进度通知，不是系统下载器。
 */
public class DownloadService extends Service implements DownloadKit.Listener {

    private static final String CHANNEL = "dl_progress";
    private static final int ID = 7001;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private int idleRounds = 0;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            int running = DownloadKit.running();
            if (running <= 0) {
                idleRounds++;
                if (idleRounds >= 2) {
                    stopSelf();
                    return;
                }
            } else {
                idleRounds = 0;
            }
            refresh();
            ui.postDelayed(this, 800);
        }
    };

    /** 有下载任务时确保服务在跑；没有任务时什么也不做。 */
    public static void ensure(Context ctx) {
        if (ctx == null) return;
        if (DownloadKit.running() <= 0) return;
        try {
            Intent i = new Intent(ctx, DownloadService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                ctx.startForegroundService(i);
            } else {
                ctx.startService(i);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        channel();
        DownloadKit.watch(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = build();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(ID, n);
            }
        } catch (Exception ignored) {
        }
        ui.removeCallbacks(tick);
        ui.post(tick);
        return START_NOT_STICKY;
    }

    @Override
    public void onDownloadChanged() {
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override
    public void onDestroy() {
        DownloadKit.unwatch(this);
        ui.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void refresh() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(ID, build());
        } catch (Exception ignored) {
        }
    }

    private void channel() {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL, "下载进度",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("软件内下载的进度，完成后自动消失");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        } catch (Exception ignored) {
        }
    }

    private Notification build() {
        List<DownloadKit.Item> items = DownloadKit.list(this);
        int running = 0;
        long done = 0, total = 0;
        String current = "";
        for (DownloadKit.Item it : items) {
            if (it.state == DownloadKit.STATE_RUN || it.state == DownloadKit.STATE_WAIT) {
                running++;
                done += it.done;
                total += it.total;
                if (current.isEmpty()) current = it.name;
            }
        }
        String title = running > 0 ? "正在下载 " + running + " 项" : "下载结束";
        String text;
        if (running > 0) {
            text = current;
            if (total > 0) text += "　" + DownloadKit.sizeText(done) + " / " + DownloadKit.sizeText(total);
        } else {
            text = "点开查看下载管理";
        }

        Intent i = new Intent(this, DownloadsActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(pi)
                .setOngoing(running > 0)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        if (total > 0 && running > 0) {
            b.setProgress(100, (int) Math.min(100, done * 100 / total), false);
        } else if (running > 0) {
            b.setProgress(0, 0, true);
        }
        return b.build();
    }
}
