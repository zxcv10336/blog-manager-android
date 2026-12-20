package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 活跃度折线：面积渐变 + 折线 + 数据点，另画两条参考线——
 * 金色虚线是警戒线，朱红虚线是承载红线，过了红线就该限流了。
 */
public class TrendChartView extends View {

    private final List<Comments.TrendDay> days = new ArrayList<>();
    private int limit = 2000;
    private int warn = 1500;

    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint red = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint warm = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TrendChartView(Context c) { this(c, null); }

    public TrendChartView(Context c, AttributeSet a) {
        super(c, a);
        float d = getResources().getDisplayMetrics().density;
        grid.setColor(Skin.alpha(Skin.inkFaint(c), 0.28f));
        grid.setStrokeWidth(d);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(d * 2.1f);
        line.setStrokeJoin(Paint.Join.ROUND);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setColor(Skin.brandDeep(c));
        fill.setStyle(Paint.Style.FILL);
        dot.setStyle(Paint.Style.FILL);
        dot.setColor(Skin.brandDeep(c));
        red.setStyle(Paint.Style.STROKE);
        red.setStrokeWidth(d * 1.5f);
        red.setColor(Skin.bad(c));
        red.setPathEffect(new DashPathEffect(new float[]{d * 7, d * 5}, 0));
        warm.setStyle(Paint.Style.STROKE);
        warm.setStrokeWidth(d * 1.1f);
        warm.setColor(Skin.alpha(Skin.warn(c), 0.7f));
        warm.setPathEffect(new DashPathEffect(new float[]{d * 5, d * 4}, 0));
        text.setColor(Skin.inkFaint(c));
        text.setTextSize(d * 9.5f);
    }

    public void setData(List<Comments.TrendDay> data, int limit, int warn) {
        days.clear();
        if (data != null) days.addAll(data);
        this.limit = limit > 0 ? limit : 2000;
        this.warn = warn > 0 ? warn : 1500;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas cv) {
        super.onDraw(cv);
        if (days.isEmpty()) return;
        float d = getResources().getDisplayMetrics().density;
        float padL = d * 10, padR = d * 10, padT = d * 18, padB = d * 22;
        float w = getWidth() - padL - padR, h = getHeight() - padT - padB;
        if (w <= 0 || h <= 0) return;

        int max = Math.max((int) (limit * 1.12f), 1);
        for (Comments.TrendDay t : days) max = Math.max(max, t.events);

        float x0 = padL, y0 = padT + h;
        float step = days.size() <= 1 ? 0 : w / (days.size() - 1);

        // 三档横向网格
        for (int i = 0; i <= 2; i++) {
            float y = padT + h * i / 2f;
            cv.drawLine(padL, y, padL + w, y, grid);
        }

        float[] xs = new float[days.size()];
        float[] ys = new float[days.size()];
        for (int i = 0; i < days.size(); i++) {
            xs[i] = x0 + step * i;
            ys[i] = y0 - h * Math.min(1f, days.get(i).events / (float) max);
        }

        // 面积
        Path area = new Path();
        area.moveTo(xs[0], y0);
        for (int i = 0; i < xs.length; i++) area.lineTo(xs[i], ys[i]);
        area.lineTo(xs[xs.length - 1], y0);
        area.close();
        fill.setShader(new LinearGradient(0, padT, 0, y0,
                Skin.alpha(Skin.brand(getContext()), 0.26f),
                Skin.alpha(Skin.brand(getContext()), 0.02f), Shader.TileMode.CLAMP));
        cv.drawPath(area, fill);
        fill.setShader(null);

        // 参考线
        float yWarn = y0 - h * Math.min(1f, warn / (float) max);
        float yLimit = y0 - h * Math.min(1f, limit / (float) max);
        cv.drawLine(padL, yWarn, padL + w, yWarn, warm);
        cv.drawLine(padL, yLimit, padL + w, yLimit, red);
        text.setTextAlign(Paint.Align.RIGHT);
        text.setColor(Skin.bad(getContext()));
        cv.drawText("红线 " + limit, padL + w, yLimit - d * 4, text);
        text.setColor(Skin.alpha(Skin.warn(getContext()), 0.95f));
        cv.drawText("警戒 " + warn, padL + w, yWarn - d * 4, text);

        // 折线
        Path p = new Path();
        p.moveTo(xs[0], ys[0]);
        for (int i = 1; i < xs.length; i++) p.lineTo(xs[i], ys[i]);
        cv.drawPath(p, line);

        // 数据点 + 日期
        text.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < xs.length; i++) {
            boolean over = days.get(i).events >= limit;
            dot.setColor(over ? Skin.bad(getContext()) : Skin.brandDeep(getContext()));
            cv.drawCircle(xs[i], ys[i], (over ? 3.2f : 2.3f) * d, dot);
            if (i % 3 == 0 || i == xs.length - 1) {
                text.setColor(Skin.inkFaint(getContext()));
                cv.drawText(days.get(i).label, xs[i], y0 + d * 14, text);
            }
        }
    }
}
