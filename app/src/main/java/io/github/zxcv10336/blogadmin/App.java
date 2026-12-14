package io.github.zxcv10336.blogadmin;

import android.app.Application;

public class App extends Application {
    private static App I;

    @Override
    public void onCreate() {
        super.onCreate();
        I = this;
        Account.init(this);
    }

    public static android.content.Context ctx() { return I; }

    public static String siteBase() {
        return Prefs.get(I).site();
    }
}
