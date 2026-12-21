package io.github.zxcv10336.blogadmin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Vibrator;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

/**
 * 来电看守：App 退到后台以后，仍然每 4 秒问一次服务端「有没有人打给我」。
 * 有就直接响铃 + 振动 + 弹一条来电通知（能全屏就全屏），点通知进通话页接听，通知上也能直接拒绝。
 * 响满 45 秒没人接，替用户把这通拒掉，并留一条「未接来电」，别在后端挂一通幽灵电话。
 *
 * 为什么要常驻：语音通话必须马上响，10 分钟一次的后台闹钟来不及，FCM 这种推送通道这套免费后端也没有。
 */
public class CallService extends Service {

    public static final String ACTION_DECLINE = "io.github.zxcv10336.blogadmin.CALL_DECLINE";
    public static final String EXTRA_ID = "call_id";

    private static final String CH_FG = "callwatch";
    private static final String CH_CALL = "call";
    private static final int ID_FG = 0x7711;
    private static final int ID_CALL = 0x7712;
    private static final long TIMEOUT = 45_000L;

    private static CallService live;

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private int noCallApi;
    private String ringingId = "";
    private Comments.CallInfo ringing;
    private Ringtone ringtone;
    private Vibrator vib;

    /** 只在登录了、且用户开着「来电提醒」时才拉起来。 */
    public static void start(Context ctx) {
        if (ctx == null) return;
        if (!Account.loggedIn()) return;
        if (!Prefs.get(ctx).callRing()) return;
        try {
            ContextCompat.startForegroundService(ctx, new Intent(ctx, CallService.class));
        } catch (Throwable ignored) {
            // Android 12 起后台不许起前台服务；等下次进前台再试
        }
    }

    public static void stop(Context ctx) {
        if (ctx == null) return;
        try {
            ctx.stopService(new Intent(ctx, CallService.class));
        } catch (Throwable ignored) {
        }
    }

    /** 把那条「来电提醒已开启」从通知栏撤掉（服务没起也会清一次，防呆）。 */
    public static void cancelFgNotice(Context ctx) {
        if (ctx == null) return;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.cancel(ID_FG);
                nm.cancel(ID_CALL);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean alive() {
        return live != null;
    }

    /** 通话页接管了以后，把这里的铃声、振动和通知都收掉。 */
    public static void silence() {
        final CallService s = live;
        if (s == null) return;
        s.main.post(s::quiet);
    }

    /** 通话已经结束或被拒，连「正在响的那通」一起忘掉。 */
    public static void reset() {
        final CallService s = live;
        if (s == null) return;
        s.main.post(() -> {
            s.quiet();
            s.ringingId = "";
            s.ringing = null;
        });
    }

    @Override
    public void onCreate() {
        super.onCreate();
        live = this;
        startForeground(ID_FG, fg());
        running = true;
        new Thread(this::loop, "call-watch-bg").start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_DECLINE.equals(intent.getAction())) {
            declineNow(intent.getStringExtra(EXTRA_ID));
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = false;
        quiet();
        live = null;
        try {
            stopForeground(true);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    // ---------------- 轮询 ----------------

    private void loop() {
        while (running) {
            try {
                // App 在前台有更勤的 CallWatch 顶着，这里放慢一点省电
                Thread.sleep(App.foreground() ? 6000 : 4000);
            } catch (InterruptedException e) {
                return;
            }
            if (!running) return;
            if (!Account.loggedIn()) {
                main.post(this::stopSelf);
                return;
            }
            if (App.foreground()) {
                // 有界面在眼前：CallWatch（2 秒一跳）会直接把通话页拉起来，这里不重复请求
                continue;
            }
            Comments.CallInfo c = null;
            if (!VoiceCall.busy()) {
                try {
                    c = Comments.callIncoming();
                    noCallApi = 0;
                } catch (Throwable e) {
                    if (e.getMessage() != null && e.getMessage().contains("backend_no_call")) {
                        // 这套后端还没部署通话接口：响不了就别常驻耗电，先退下
                        if (++noCallApi >= 3) {
                            main.post(this::stopSelf);
                            return;
                        }
                    }
                }
            }
            final Comments.CallInfo f = c;
            main.post(() -> arrive(f));
        }
    }

    private void arrive(Comments.CallInfo c) {
        if (!running) return;
        if (c != null) {
            // 已经接通、已经挂断的通话一律不响，免得通话中又被自己的铃声打断
            if (c.ended() || c.answeredAt > 0 || !"ringing".equals(c.state)) return;
            if (c.id.equals(ringingId) || VoiceCall.busy()) return;
            ringingId = c.id;
            ringing = c;
            ring(c);
            return;
        }
        // 没人打来：可能是对方撤了，也可能是自己刚拒掉、刚接完
        if (!ringingId.isEmpty() && !VoiceCall.busy()) {
            quiet();
            ringingId = "";
            ringing = null;
        }
    }

    // ---------------- 响铃 ----------------

    private void ring(Comments.CallInfo c) {
        String who = c.fromName == null || c.fromName.isEmpty() ? "好友" : c.fromName;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CH_CALL, "语音来电",
                    NotificationManager.IMPORTANCE_HIGH);
            // 声音和振动都由这里自己控制，渠道里不再叠一份，免得两次响
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        }

        Intent open = CallActivity.intentOf(this, c);
        PendingIntent pi = PendingIntent.getActivity(this, 0x7713, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent dec = new Intent(this, CallService.class)
                .setAction(ACTION_DECLINE).putExtra(EXTRA_ID, c.id);
        PendingIntent dp = PendingIntent.getService(this, 0x7714, dec,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CH_CALL)
                .setSmallIcon(R.drawable.ic_phone)
                .setContentTitle(who + " 邀请你语音通话")
                .setContentText("点开接听，或直接拒绝")
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setTimeoutAfter(TIMEOUT)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .addAction(R.drawable.ic_phone, "接听", pi)
                .addAction(android.R.drawable.ic_delete, "拒绝", dp);
        if (nm != null) {
            try {
                nm.notify(ID_CALL, b.build());
            } catch (Throwable ignored) {
            }
        }

        startSound();
        main.removeCallbacks(timeout);
        main.postDelayed(timeout, TIMEOUT);
    }

    private void startSound() {
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            ringtone = RingtoneManager.getRingtone(this, u);
            if (ringtone != null) {
                if (Build.VERSION.SDK_INT >= 28) ringtone.setLooping(true);
                ringtone.play();
                if (Build.VERSION.SDK_INT < 28) main.postDelayed(loopRing, 1500);
            }
        } catch (Throwable ignored) {
        }
        try {
            vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null) vib.vibrate(new long[]{0, 700, 500}, 0);
        } catch (Throwable ignored) {
        }
    }

    private final Runnable loopRing = new Runnable() {
        @Override
        public void run() {
            if (ringingId.isEmpty()) return;
            try {
                if (ringtone != null && !ringtone.isPlaying()) ringtone.play();
            } catch (Throwable ignored) {
            }
            main.postDelayed(this, 1500);
        }
    };

    private final Runnable timeout = this::miss;

    /** 45 秒没人接：替用户拒掉，留一条未接来电。 */
    private void miss() {
        if (ringingId.isEmpty()) return;
        final String id = ringingId;
        final String uid = ringing == null ? "" : ringing.from;
        ringingId = "";
        quiet();
        new Thread(() -> Comments.callDecline(id), "call-miss").start();
        Comments.markLocalCall(uid, "语音通话 · 未接来电");
        Notify.push(this, "未接来电", "有语音通话打进来，你没接到", "call", "语音来电");
    }

    /** 通知上点了「拒绝」。 */
    private void declineNow(String id) {
        String theId = id == null || id.isEmpty() ? ringingId : id;
        final String uid = ringing == null ? "" : ringing.from;
        ringingId = "";
        quiet();
        if (!theId.isEmpty()) {
            new Thread(() -> Comments.callDecline(theId), "call-decline").start();
            Comments.markLocalCall(uid, "语音通话 · 已拒绝");
        }
    }

    private void quiet() {
        main.removeCallbacks(loopRing);
        main.removeCallbacks(timeout);
        try {
            if (ringtone != null && ringtone.isPlaying()) ringtone.stop();
        } catch (Throwable ignored) {
        }
        try {
            if (vib != null) vib.cancel();
        } catch (Throwable ignored) {
        }
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(ID_CALL);
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 常驻通知 ----------------

    private Notification fg() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CH_FG, "来电待命",
                    NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("后台待命，用来接语音通话；这行通知不出声、不打扰");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pi = PendingIntent.getActivity(this, 0x7715, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new NotificationCompat.Builder(this, CH_FG)
                .setSmallIcon(R.drawable.ic_phone)
                .setContentTitle("语音来电待命中")
                .setContentText("系统要求挂着这条，退到后台才能接到电话；可在设置里关")
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .setContentIntent(pi)
                .build();
    }
}
