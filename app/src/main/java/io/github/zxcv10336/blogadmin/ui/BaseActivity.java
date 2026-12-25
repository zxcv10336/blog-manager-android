package io.github.zxcv10336.blogadmin.ui;

import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.view.View;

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


    /** 留白主题要把每一层形状重写一遍，所以在 setContentView 之后统一过一道。 */
    @Override
    public void setContentView(int layoutResID) {
        super.setContentView(layoutResID);
        skin();
    }

    @Override
    public void setContentView(View view) {
        super.setContentView(view);
        skin();
    }

    /** 字体先统一（内置或系统），新语汇主题再按自己的族覆盖。 */
    private void skin() {
        View root = getWindow().getDecorView();
        int font = io.github.zxcv10336.blogadmin.Fonts.themeKind(this);
        io.github.zxcv10336.blogadmin.Fonts.apply(root, font);
        // 文章正文、说说、评论都是数据回来后才塞进布局的，得盯着容器，新子 View 一进来就换字
        io.github.zxcv10336.blogadmin.Fonts.watch(root, font);
        io.github.zxcv10336.blogadmin.Neue.install(this);
        // 数据是网络回来才填的，塞完可能比 setContentView 晚一两秒；
        // 补两次扫描兜底，已经加工过的会自己跳过，重复调没有副作用
        root.postDelayed(() -> io.github.zxcv10336.blogadmin.Neue.polish(root), 350L);
        root.postDelayed(() -> io.github.zxcv10336.blogadmin.Neue.polish(root), 1200L);
    }

    @Override
    protected void onResume() {
        super.onResume();
        io.github.zxcv10336.blogadmin.Neue.repaintHeader(this);
        io.github.zxcv10336.blogadmin.Notify.attach(this, this);
        askNotifyPermission();
    }

    @Override
    protected void onPause() {
        super.onPause();
        io.github.zxcv10336.blogadmin.Notify.detach();
    }

    /**
     * 顶部悬浮横幅已停用：提醒统一走首页胶囊，不再打断当前页面。
     * 方法保留只为满足 Notify.Banner 接口。
     */
    @Override
    public void show(String title, String text, Runnable onClick) {
        // 故意留空：横幅不再出现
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
