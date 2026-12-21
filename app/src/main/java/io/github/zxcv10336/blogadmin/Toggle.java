package io.github.zxcv10336.blogadmin;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.CompoundButton;

/**
 * 自绘开关，替掉系统 SwitchCompat 那套「灰条 + 蓝色小圆」。
 *
 * 做法取自 uiverse-io/galaxy 的 toggle-switches（MIT）：轨道从淡墨渐变到主题色，
 * 拇指跟手滑动带 1.28 过冲，按下去拇指横向被「捏」宽一点 —— 手感像实体拨杆。
 * 颜色全走 Skin，深浅色和朱红/青瓷/靛蓝三套皮肤都不用再改。
 */
public class Toggle extends CompoundButton {

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** 拇指位置：0 = 关，1 = 开，动画中介值。 */
    private float pos;
    /** 按压时拇指横向拉伸倍数。 */
    private float squeeze = 1f;
    private ValueAnimator anim;
    private ValueAnimator press;

    public Toggle(Context context) {
        this(context, null);
    }

    public Toggle(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public Toggle(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setClickable(true);
        setFocusable(true);
        thumbPaint.setColor(Color.WHITE);
        shade.setColor(0x24000000);
        pos = isChecked() ? 1f : 0f;
    }

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = (int) dp(46);
        int h = (int) dp(26);
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        final float h = getHeight();
        final float w = getWidth();
        final float pad = dp(2.5f);
        final float radius = (h - pad * 2f) / 2f;
        if (radius <= 0 || w <= 0) return;
        final float cx = pad + radius + pos * (w - pad * 2f - radius * 2f);

        track.setColor(blend(Skin.line(getContext()), Skin.brand(getContext()), pos));
        c.drawRoundRect(pad, pad, w - pad, h - pad, radius, radius, track);

        // 拇指下沿一道很淡的影，开关才有厚度，不像贴纸
        c.drawCircle(cx, h / 2f + dp(0.8f), radius * 0.98f, shade);
        int save = c.save();
        c.scale(squeeze, 1f, cx, h / 2f);
        c.drawCircle(cx, h / 2f, radius * 0.9f, thumbPaint);
        c.restoreToCount(save);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                squeezeTo(1.2f);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                squeezeTo(1f);
                break;
            default:
                break;
        }
        return super.onTouchEvent(e);
    }

    @Override
    public void setChecked(boolean checked) {
        boolean old = isChecked();
        super.setChecked(checked);
        if (old != checked) glideTo(checked ? 1f : 0f);
    }

    private void glideTo(float target) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(pos, target);
        anim.setDuration(260);
        anim.setInterpolator(new OvershootInterpolator(1.28f));
        anim.addUpdateListener(a -> {
            pos = (float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    private void squeezeTo(float target) {
        if (press != null) press.cancel();
        press = ValueAnimator.ofFloat(squeeze, target);
        press.setDuration(target > 1f ? 90 : 180);
        press.addUpdateListener(a -> {
            squeeze = (float) a.getAnimatedValue();
            invalidate();
        });
        press.start();
    }

    private static int blend(int from, int to, float t) {
        t = Math.max(0f, Math.min(1f, t));
        return Color.argb(
                (int) (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t),
                (int) (Color.red(from) + (Color.red(to) - Color.red(from)) * t),
                (int) (Color.green(from) + (Color.green(to) - Color.green(from)) * t),
                (int) (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t));
    }
}
