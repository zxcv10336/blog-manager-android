package io.github.zxcv10336.blogadmin;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * 按压与光感的微交互层。
 *
 * 手法取自 uiverse-io/galaxy（MIT，元素来自 Uiverse.io）里最通用的一类按钮/卡片反馈，
 * 但不用它的皮肤，只把「手感」摘出来，颜色一律走 Skin 的主题取色：
 *
 *  tap    —— 按下缩 3.6% 并下压 1.2dp，松手用 0.9 过冲的弹簧弹回，像按到实体键
 *  card   —— 卡片按下缩 1.6%，松手 0.7 过冲，轻、不飘、不跳布局
 *  shine  —— 按下瞬间一道斜高光从左扫到右，520ms 减速收尾
 *  glow   —— 主按钮上一条很淡的光带常驻缓行，让按钮「亮着」而不是死的
 *
 * 全部只改 scale / translationY / 半透明 overdraw，不动布局、不换 drawable，
 * 所以列表里滑动复用也不会跳位；同一个 View 只挂一次（press_tag 挡重复）。
 */
public final class Press {

    private Press() {
    }

    /** 列表行、文字按钮这类"轻"元素：按下即缩，松手回弹。 */
    public static void tap(View v) {
        press(v, 0.964f, 1.2f, 0.9f, false);
    }

    /** 卡片类：缩放更克制，避免整块内容抖。 */
    public static void card(View v) {
        press(v, 0.984f, 0f, 0.7f, false);
    }

    /** 主按钮：按压回弹 + 一次扫光。 */
    public static void tapShine(View v) {
        press(v, 0.964f, 1.2f, 0.9f, true);
    }

    /** 只挂扫光，不改回弹（用于本身已有 ripple 的按钮）。 */
    public static void shineOnTap(final View v) {
        if (v == null) return;
        if (Boolean.TRUE.equals(v.getTag(R.id.press_tag))) return;
        v.setTag(R.id.press_tag, Boolean.TRUE);
        v.setOnTouchListener((view, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) sheen(view, 0x4DFFFFFF, 520);
            return false;
        });
    }

    /**
     * 常驻流光：一条很淡的光带在按钮上慢慢走，每 3.4 秒一轮。
     * 只在 View 可见且挂载时跑，detach 自动停。
     */
    public static void glow(final View v) {
        if (v == null) return;
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                view.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (!view.isAttachedToWindow() || view.getVisibility() != View.VISIBLE) {
                            view.postDelayed(this, 900);
                            return;
                        }
                        sheen(view, 0x22FFFFFF, 1400, view.getHeight() / 2f);
                        view.postDelayed(this, 3400);
                    }
                }, 1200);
            }

            @Override public void onViewDetachedFromWindow(View view) {
            }
        });
    }

    // ---------------------------------------------------------------- 内部

    private static void press(final View v, final float to, final float dyDp,
                              final float overshoot, final boolean shine) {
        if (v == null) return;
        if (Boolean.TRUE.equals(v.getTag(R.id.press_tag))) return;
        v.setTag(R.id.press_tag, Boolean.TRUE);
        final float density = v.getResources().getDisplayMetrics().density;
        final int slop = android.view.ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
        final float[] down = new float[2];
        final boolean[] held = {false};
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawX();
                    down[1] = e.getRawY();
                    held[0] = true;
                    view.animate().cancel();
                    view.animate().scaleX(to).scaleY(to)
                            .translationY(dyDp * density)
                            .setDuration(110)
                            .setInterpolator(new DecelerateInterpolator(1.6f))
                            .start();
                    if (shine) sheen(view, 0x4DFFFFFF, 520);
                    break;
                case MotionEvent.ACTION_MOVE:
                    // 这是列表：手指一划就是滚动，不能让每张卡都被"按"一下
                    if (held[0] && (Math.abs(e.getRawX() - down[0]) > slop
                            || Math.abs(e.getRawY() - down[1]) > slop)) {
                        held[0] = false;
                        release(view, overshoot);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    held[0] = false;
                    release(view, overshoot);
                    break;
                default:
                    break;
            }
            return false;   // 不吃事件，点击/长按照旧
        });
    }

    private static void release(View view, float overshoot) {
        view.animate().cancel();
        view.animate().scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(300)
                .setInterpolator(new OvershootInterpolator(overshoot))
                .start();
    }

    private static void sheen(View v, int color, int duration) {
        sheen(v, color, duration, v.getHeight() / 2f);
    }

    /** 往 ViewOverlay 里塞一条临时高光，画完自己摘掉。 */
    private static void sheen(View v, int color, int duration, float radius) {
        if (v == null || v.getWidth() <= 0 || v.getHeight() <= 0) return;
        final Sheen d = new Sheen(color, radius);
        d.setBounds(0, 0, v.getWidth(), v.getHeight());
        final android.view.ViewOverlay overlay = v.getOverlay();
        overlay.add(d);
        d.start(duration, () -> {
            try {
                overlay.remove(d);
            } catch (Exception ignored) {
            }
        });
    }

    /** 一条 24° 斜的高光带，p 从 0 到 1 从左外侧走到右外侧。 */
    private static final class Sheen extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final RectF box = new RectF();
        private final int color;
        private final float radius;
        private float p;
        private ValueAnimator anim;

        Sheen(int color, float radius) {
            this.color = color;
            this.radius = radius;
            paint.setStyle(Paint.Style.FILL);
        }

        void start(int duration, final Runnable done) {
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(duration);
            anim.setInterpolator(new DecelerateInterpolator(1.4f));
            anim.addUpdateListener(a -> {
                p = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            anim.addListener(new android.animation.AnimatorListenerAdapter() {
                private boolean cancelled;

                @Override public void onAnimationCancel(android.animation.Animator a) {
                    cancelled = true;
                }

                @Override public void onAnimationEnd(android.animation.Animator a) {
                    if (!cancelled && done != null) done.run();
                }
            });
            anim.start();
        }

        @Override public void draw(Canvas c) {
            box.set(getBounds());
            if (box.isEmpty()) return;
            int save = c.save();
            if (radius > 0) {
                clip.reset();
                clip.addRoundRect(box, radius, radius, Path.Direction.CW);
                c.clipPath(clip);
            }
            final float w = box.width();
            final float h = box.height();
            final float band = Math.max(h * 1.15f, w * 0.16f);
            final float cx = -band + p * (w + band * 2f);
            paint.setShader(new LinearGradient(
                    cx - band * 0.5f, -h * 0.15f,
                    cx + band * 0.5f, h * 1.15f,
                    new int[]{0x00FFFFFF, color, 0x00FFFFFF},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP));
            c.drawRect(box, paint);
            c.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override public void setColorFilter(android.graphics.ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** 圆角裁剪用的小工具：给一个 View 的 overlay 画东西时统一圆角。 */
    static void clipRound(Canvas c, RectF box, float radius) {
        Path p = new Path();
        p.addRoundRect(box, radius, radius, Path.Direction.CW);
        c.clipPath(p);
    }
}
