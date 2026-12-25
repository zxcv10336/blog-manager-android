package io.github.zxcv10336.blogadmin;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

public class App extends Application implements Application.ActivityLifecycleCallbacks {

    private static App I;
    /** 有几个界面还在前台：来电看守靠它决定轮询快慢，0 就是退到后台了。 */
    private int started;

    @Override
    public void onCreate() {
        super.onCreate();
        I = this;
        // 崩了要留下现场：装在最前面，之后任何线程的未捕获异常都能记一笔
        Crash.install();
        // 每次启动记一行版本和主题：日后看运行日志，能对上"哪个版本开始出问题"
        Soft.note("boot", "v" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE
                + ") · 主题 " + Skin.effective(this));
        // 日夜模式在建任何界面之前定下来，避免开屏先闪一下白底
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(
                Skin.nightModeFor(Skin.effective(this), Prefs.get(this).nightMode()));
        Account.init(this);
        registerActivityLifecycleCallbacks(this);
        // 归属地查询放到开屏 8 秒后：别和首屏那几个请求抢连接，冷启动能快一截
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(Comments::warmGeo, 8000);
        // 冷启动先把桌面角标对上：上次退出时还有几条未读，图标上就该显示几
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(() -> Badge.refresh(this), 2200);
        // 后台来电默认关着：先做一次性关停，再把上一版留下的那条常驻通知收掉
        Prefs.get(this).migrateCallRingOff();
        final boolean ring = Prefs.get(this).callRing();
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(() -> {
                    if (ring) {
                        CallService.start(this);
                    } else {
                        CallService.stop(this);
                        CallService.cancelFgNotice(this);
                    }
                }, 1200);
    }

    public static android.content.Context ctx() { return I; }

    /** 有界面可见 = 前台。 */
    public static boolean foreground() {
        return I != null && I.started > 0;
    }

    @Override public void onActivityCreated(Activity a, Bundle b) { }
    @Override public void onActivityStarted(Activity a) { started++; }
    @Override public void onActivityResumed(Activity a) { }
    @Override public void onActivityPaused(Activity a) { }
    @Override public void onActivityStopped(Activity a) { if (started > 0) started--; }
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
    @Override public void onActivityDestroyed(Activity a) { }

    public static String siteBase() {
        return Prefs.get(I).site();
    }
}
