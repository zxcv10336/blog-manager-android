package io.github.zxcv10336.blogadmin;

import android.app.Application;

public class App extends Application {
    private static App I;

    @Override
    public void onCreate() {
        super.onCreate();
        I = this;
        // 日夜模式在建任何界面之前定下来，避免开屏先闪一下白底
        androidx.appcompat.app.AppCompatDelegate.setDefaultNightMode(Prefs.get(this).nightMode());
        Account.init(this);
        // 归属地查询放到开屏 8 秒后：别和首屏那几个请求抢连接，冷启动能快一截
        new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(Comments::warmGeo, 8000);
    }

    public static android.content.Context ctx() { return I; }

    public static String siteBase() {
        return Prefs.get(I).site();
    }
}
