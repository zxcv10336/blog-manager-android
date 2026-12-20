package io.github.zxcv10336.blogadmin.ui;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

/** 统一处理沉浸式状态栏/导航栏：内容可以画到系统栏下面，但文字不会被压住。 */
public abstract class BaseActivity extends AppCompatActivity implements
        io.github.zxcv10336.blogadmin.Notify.Banner {

    @Override
    protected void attachBaseContext(Context base) {
        // 字号在 BaseContext 上定：布局解析出来的 sp 会按这个 scale 放大
        super.attachBaseContext(io.github.zxcv10336.blogadmin.Skin.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        io.github.zxcv10336.blogadmin.Skin.apply(this);
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
    }

    private View banner;
    private Runnable bannerAction;

    @Override
    protected void onResume() {
        super.onResume();
        io.github.zxcv10336.blogadmin.Notify.attach(this, this);
        askNotifyPermission();
    }

    @Override
    protected void onPause() {
        super.onPause();
        io.github.zxcv10336.blogadmin.Notify.detach();
    }

    /** 顶部悬浮横幅：有新回复/新评论时从上方滑下来。 */
    @Override
    public void show(String title, String text, Runnable onClick) {
        ViewGroup root = findViewById(android.R.id.content);
        if (root == null) return;
        if (banner != null && banner.getParent() != null) ((ViewGroup) banner.getParent()).removeView(banner);

        banner = View.inflate(this, io.github.zxcv10336.blogadmin.R.layout.view_banner, null);
        ((TextView) banner.findViewById(io.github.zxcv10336.blogadmin.R.id.bn_title)).setText(title);
        ((TextView) banner.findViewById(io.github.zxcv10336.blogadmin.R.id.bn_text)).setText(text);
        bannerAction = onClick;

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP;
        int top = (int) (getResources().getDisplayMetrics().density * 8);
        lp.topMargin = top + statusBarHeight();
        lp.leftMargin = lp.rightMargin = (int) (getResources().getDisplayMetrics().density * 10);
        root.addView(banner, lp);

        banner.setTranslationY(-banner.getHeight() - 40);
        banner.animate().translationY(0).setDuration(220).start();

        banner.findViewById(io.github.zxcv10336.blogadmin.R.id.bn_close).setOnClickListener(v -> hideBanner());
        banner.setOnClickListener(v -> {
            hideBanner();
            if (bannerAction != null) bannerAction.run();
        });

        banner.postDelayed(this::hideBanner, 6000);
    }

    private void hideBanner() {
        if (banner == null) return;
        View v = banner;
        banner = null;
        v.animate().translationY(-v.getHeight() - 40).setDuration(180)
                .withEndAction(() -> {
                    if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
                }).start();
    }

    private int statusBarHeight() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }

    private void askNotifyPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS")
                == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1001);
    }

    protected void padTop(View v) {
        final int l = v.getPaddingLeft();
        final int t = v.getPaddingTop();
        final int r = v.getPaddingRight();
        final int b = v.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(l, t + bars.top, r, b);
            return insets;
        });
        ViewCompat.requestApplyInsets(v);
    }

    protected void padSystemBars(View v) {
        final int l = v.getPaddingLeft();
        final int t = v.getPaddingTop();
        final int r = v.getPaddingRight();
        final int b = v.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(l, t + bars.top, r, b + bars.bottom);
            return insets;
        });
        ViewCompat.requestApplyInsets(v);
    }

    protected void padBottom(View v) {
        final int l = v.getPaddingLeft();
        final int t = v.getPaddingTop();
        final int r = v.getPaddingRight();
        final int b = v.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(v, (view, insets) -> {
            // 三键导航的机器上 navigationBars 有时报 0，取三者最大值才压得住
            Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
            Insets tap = insets.getInsets(WindowInsetsCompat.Type.tappableElement());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            int extra = Math.max(nav.bottom, Math.max(tap.bottom, ime.bottom));
            view.setPadding(l, t, r, b + extra);
            return insets;
        });
        ViewCompat.requestApplyInsets(v);
    }
}
