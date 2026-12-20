package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 本站活跃度：近 14 天互动折线 + 承载红线。
 * 红线以上就该限流——不是审美问题，是免费额度真的会到顶。
 */
public class TrendActivity extends BaseActivity {

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private TextView state, tip;
    private TrendChartView chart;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!Account.canManageSite()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_trend);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        state = findViewById(R.id.tr_state);
        tip = findViewById(R.id.tr_tip);
        chart = findViewById(R.id.tr_chart);
        findViewById(R.id.tr_reload).setOnClickListener(v -> load());
        load();
    }

    private void load() {
        state.setText("正在统计近 14 天互动…");
        new Thread(() -> {
            try {
                Comments.Trend t = Comments.activity();
                MAIN.post(() -> paint(t));
            } catch (Exception e) {
                MAIN.post(() -> {
                    String m = e.getMessage();
                    state.setText("读取失败：" + (m == null || m.isEmpty() ? "后端无响应" : m));
                });
            }
        }, "trend-load").start();
    }

    private void paint(Comments.Trend t) {
        state.setText("近 " + t.days.size() + " 天互动量 · 红线 " + t.limit + " 条/日");
        chart.setData(t.days, t.limit, t.warn);
        ((TextView) findViewById(R.id.tr_today)).setText(String.valueOf(t.today));
        ((TextView) findViewById(R.id.tr_peak)).setText(String.valueOf(t.peak));
        ((TextView) findViewById(R.id.tr_avg)).setText(String.valueOf(t.avg));
        ((TextView) findViewById(R.id.tr_limit)).setText(String.valueOf(t.limit));
        if (t.over) {
            tip.setText("今日 " + t.today + " 条已过承载红线（" + t.limit + "）。"
                    + "这个量再持续下去，免费额度的调用数会先打满，接着就是接口变慢、超时。"
                    + "该动手限流了：新读者进入延迟放行、高频点赞与评论拦截、说说发布加冷却。");
        } else if (t.near) {
            tip.setText("今日 " + t.today + " 条已进警戒区（" + t.warn + "/" + t.limit + "），"
                    + "再往上就该限制读者活跃度，别等打满才处理。");
        } else {
            tip.setText(t.note + "\n\n今日 " + t.today + " 条，离红线还有 "
                    + Math.max(0, t.limit - t.today) + " 条；日均 " + t.avg
                    + " 条，峰值 " + t.peak + " 条。红线按免费档 50 万次调用/月 ÷ 30 天折算，"
                    + "一次互动平均约 8 次请求。");
        }
    }
}
