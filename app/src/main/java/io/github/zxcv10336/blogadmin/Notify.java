package io.github.zxcv10336.blogadmin;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * 消息提醒：登录后每 25 秒问一次服务端有没有新回复 / 新评论。
 * 有新的就在当前页面顶部弹横幅，同时发一条系统通知（App 在后台也能看到）。
 */
public final class Notify {

    public interface Banner {
        void show(String title, String text, Runnable onClick);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long INTERVAL = 25_000L;

    private static WeakReference<Banner> banner = new WeakReference<>(null);
    private static WeakReference<Runnable> onNew = new WeakReference<>(null);
    private static boolean running = false;
    private static boolean primed = false;

    private Notify() {
    }

    public static void attach(Context ctx, Banner b) {
        banner = new WeakReference<>(b);
        if (!Account.loggedIn()) return;
        if (!running) {
            running = true;
            MAIN.postDelayed(tick, 1500);
        }
    }

    /** 有新消息时顺便刷新底栏角标（只挂主界面）。 */
    public static void setOnNew(Runnable r) {
        onNew = new WeakReference<>(r);
    }

    private static void fireNew() {
        Runnable r = onNew.get();
        if (r != null) MAIN.post(r);
    }

    public static void detach() {
        banner = new WeakReference<>(null);
    }

    private static final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!Account.loggedIn()) {
                running = false;
                return;
            }
            Comments.notices(new Comments.NoticesCb() {
                @Override public void ok(final List<Comments.Notice> items, final int unread) {
                    if (items == null || items.isEmpty()) {
                        primed = true;
                        return;
                    }
                    final long last = Prefs.get(App.ctx()).lastNoticeAt();
                    final Comments.Notice top = items.get(0);
                    if (!primed && last <= 0) {
                        // 第一次不看历史消息，只从当前开始提醒
                        Prefs.get(App.ctx()).saveLastNoticeAt(top.createdAt);
                        primed = true;
                        return;
                    }
                    if (top.createdAt > last) {
                        Prefs.get(App.ctx()).saveLastNoticeAt(top.createdAt);
                        String what = top.label();
                        String text = top.excerpt == null || top.excerpt.isEmpty()
                                ? "点开消息看看" : top.excerpt;
                        Banner b = banner.get();
                        if (b != null) {
                            b.show(what, text, () -> {
                                Context c = App.ctx();
                                Intent i = new Intent(c, MainActivity.class).putExtra("tab", 1);
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                c.startActivity(i);
                            });
                        }
                        pushNotification(what, text);
                        fireNew();
                    }
                    primed = true;
                }

                @Override public void fail(String message) {
                    // 网络不好就等下一轮
                }
            });
            pollDm();
            MAIN.postDelayed(this, INTERVAL);
        }
    };

    /** 私信单独查一次：有新的就在顶部横幅提示，点开直接进对话。 */
    private static void pollDm() {
        Comments.dmCheck(new Comments.PingCb() {
            @Override public void ok(int unread, final Comments.DmPing latest) {
                if (latest == null) return;
                final long last = Prefs.get(App.ctx()).lastDmAt();
                if (last <= 0) {
                    Prefs.get(App.ctx()).saveLastDmAt(latest.createdAt);
                    return;
                }
                if (latest.createdAt <= last) return;
                Prefs.get(App.ctx()).saveLastDmAt(latest.createdAt);
                String who = latest.fromName.isEmpty() ? "有人" : latest.fromName;
                Banner b = banner.get();
                if (b != null) {
                    b.show(who + " 私信你", latest.excerpt, () ->
                            DmChatActivity.open(App.ctx(), latest.fromUid, latest.fromName));
                }
                pushNotification(who + " 私信你", latest.excerpt, "dm", "私信");
                fireNew();
            }

            @Override public void fail(String message) {
                // 网络不好就等下一轮
            }
        });
    }

    static void pushNotification(String title, String text) {
        pushNotification(title, text, "comments", "评论消息");
    }

    /** 给后台轮询（BgPoll）用的公开入口。 */
    public static void push(Context ctx, String title, String text, String channel, String channelName) {
        pushNotification(title, text, channel, channelName);
    }

    private static void pushNotification(String title, String text, String channel, String channelName) {
        try {
            Context ctx = App.ctx();
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                NotificationChannel ch = new NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_DEFAULT);
                ch.setDescription("有人回复你或在文章下留言");
                nm.createNotificationChannel(ch);
            }
            Intent intent = new Intent(ctx, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder b = new NotificationCompat.Builder(ctx, channel)
                    .setSmallIcon(R.drawable.ic_comment)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                    .setAutoCancel(true)
                    .setContentIntent(pi);
            nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
        } catch (Throwable ignored) {
        }
    }
}
