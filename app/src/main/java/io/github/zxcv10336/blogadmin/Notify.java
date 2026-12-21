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
                    feed(items);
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
            pollGroup();
            MAIN.postDelayed(this, INTERVAL);
        }
    };

    /** 服务端推来的每一条未读都进通知栈：胶囊、面板、角标读同一份。 */
    public static void feed(List<Comments.Notice> items) {
        if (items == null) return;
        for (Comments.Notice n : items) {
            if (n == null) continue;
            Inbox.Ev e = new Inbox.Ev();
            e.key = "notice:" + (n.id.isEmpty() ? n.kind + n.createdAt : n.id);
            e.kind = n.kind;
            e.title = n.label();
            e.text = n.excerpt == null ? "" : n.excerpt;
            e.at = n.createdAt;
            e.page = n.page;
            e.uid = n.fromUid;
            e.name = n.fromName;
            e.submissionId = n.submissionId;
            e.status = n.status;
            e.mid = n.mid;
            Inbox.put(e);
        }
    }

    /** 群聊未读：服务端按群给未读数，这里每个群只留一条，新的盖旧的。 */
    /** 私信入栈：同一个人只留一条，新的盖旧的。 */
    public static void feedDm(Comments.DmPing latest) {
        if (latest == null) return;
        String who = latest.fromName == null || latest.fromName.isEmpty() ? "有人" : latest.fromName;
        Inbox.Ev ev = new Inbox.Ev();
        ev.key = "dm:" + (latest.fromUid == null || latest.fromUid.isEmpty() ? who : latest.fromUid);
        ev.kind = "dm";
        ev.title = who + " 私信你";
        ev.text = latest.excerpt == null ? "" : latest.excerpt;
        ev.at = latest.createdAt;
        ev.uid = latest.fromUid;
        ev.name = latest.fromName;
        Inbox.put(ev);
    }

    public static void pollGroup() {
        Comments.groupList(new Comments.GroupListCb() {
            @Override public void ok(List<Comments.Group> groups, int unread) {
                if (groups == null) return;
                for (Comments.Group g : groups) {
                    if (g == null || g.unread <= 0) continue;
                    Inbox.Ev e = new Inbox.Ev();
                    e.key = "group:" + g.gid;
                    e.kind = "group";
                    e.title = (g.name.isEmpty() ? "群聊" : g.name) + " · "
                            + (g.unread > 99 ? "99+" : g.unread) + " 条新消息";
                    e.text = g.lastFrom == null || g.lastFrom.isEmpty()
                            ? (g.last == null ? "" : g.last)
                            : (g.lastFrom + "：" + (g.last == null ? "" : g.last));
                    e.at = g.at > 0 ? g.at : System.currentTimeMillis();
                    e.gid = g.gid;
                    e.name = g.name;
                    Inbox.put(e);
                }
            }

            @Override public void fail(String message) {
                // 网络不好就等下一轮
            }
        });
    }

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
                feedDm(latest);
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
