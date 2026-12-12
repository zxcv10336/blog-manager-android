package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public final class U {
    public static final Handler MAIN = new Handler(Looper.getMainLooper());
    public static final SimpleDateFormat DATE = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);

    private U() {}

    public static void toast(Context c, String msg) {
        if (c == null) return;
        MAIN.post(() -> Toast.makeText(c.getApplicationContext(), msg, Toast.LENGTH_LONG).show());
    }

    public static void ui(Runnable r) {
        MAIN.post(r);
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static String now() {
        return DATE.format(new Date());
    }

    public static String ellipsis(String s, int max) {
        if (s == null) return "";
        s = s.replace("\n", " ").trim();
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
