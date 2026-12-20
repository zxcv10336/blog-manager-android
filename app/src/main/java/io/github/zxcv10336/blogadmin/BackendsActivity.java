package io.github.zxcv10336.blogadmin;

import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.SiteDash;

/**
 * 仪表盘：评论 / 私信 / 计数这几套后端，谁活着、谁在用、谁停服了，
 * 一张页面看完；点一下就能换，长按改地址。
 */
public class BackendsActivity extends BaseActivity {

    private LinearLayout list;
    private TextView state;
    private SiteDash dash;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_backends);

        // 后端地址和额度是站点命门，只有博主能进
        if (!Account.canManageSite()) {
            android.widget.Toast.makeText(this, "只有博主能改后端", android.widget.Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        list = findViewById(R.id.bk_list);
        state = findViewById(R.id.bk_state);
        dash = new SiteDash(this, new SiteDash.Actions() {
            @Override
            public void onTap(Backends.B b) {
                if (!b.configured()) {
                    edit(b, true);
                    return;
                }
                Backends.setActive(BackendsActivity.this, b.id);
                Comments.clearDown(b.id);
                U.toast(BackendsActivity.this, b.status == Backends.DOWN
                        ? "已设为在用；它现在连不上，请求会临时兜底，选择不会自己变"
                        : "已换用 " + b.name);
                paint();
            }

            @Override
            public void onEdit(Backends.B b) {
                edit(b, false);
            }

            @Override
            public void onReload() {
                paint();
            }
        });
        paint();
    }

    private void paint() {
        List<Backends.B> all = Backends.list(this);
        Backends.B act = Backends.active(this);
        list.removeAllViews();
        addTrendEntry();
        try {
            dash.render(list);
        } catch (Throwable ignored) {
            // 仪表盘画崩了也别把整页带走
        }
        if (act != null) {
            String fb = io.github.zxcv10336.blogadmin.Comments.fallbackNote();
            state.setText("共 " + all.size() + " 套 · 已选 " + act.name
                    + (fb == null || fb.isEmpty() ? " · 点一下换用，长按改地址" : " · " + fb));
        } else {
            state.setText("共 " + all.size() + " 套 · 都还没填地址，点一张填上就能用");
        }
    }

    /** 仪表盘最上面一条：本站活跃度与承载红线，点进去看折线。 */
    private void addTrendEntry() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackgroundResource(R.drawable.bg_glass_sheet);
        int p = dp(14);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        list.addView(card, lp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        card.addView(col, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("本站活跃度 · 承载红线");
        title.setTextSize(14.5f);
        title.setTextColor(Skin.ink(this));
        col.addView(title);

        TextView sub = new TextView(this);
        sub.setText("近 14 天互动折线，过了红线就该限流");
        sub.setTextSize(10.5f);
        sub.setTextColor(Skin.inkFaint(this));
        sub.setPadding(0, dp(3), 0, 0);
        col.addView(sub);

        TextView go = new TextView(this);
        go.setText("查看");
        go.setTextSize(11.5f);
        go.setTextColor(Skin.brand(this));
        card.addView(go);

        card.setOnClickListener(v ->
                startActivity(new android.content.Intent(this, TrendActivity.class)));
    }

    private void edit(Backends.B b, boolean autoFill) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://…/comments");
        input.setText(b.url == null ? "" : b.url);
        input.setTextSize(13f);
        input.setSingleLine(false);
        int p = dp(20);
        input.setPadding(p, dp(10), p, dp(10));

        String hint = "edge".equals(b.kind)
                ? "填 Supabase 边缘函数或 Cloudflare Worker 的地址，协议和 CloudBase 一样（POST {action:…}）。"
                : "CloudBase 云函数里 comments 的完整地址。";
        if (autoFill && "cloudbase".equals(b.kind)) hint = "这是编译进包的地址，可以换成你自己部署的。";
        if ("abacus".equals(b.kind)) hint = "无服务器计数器，一般不用改。";

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, dp(6), p, 0);
        TextView t = new TextView(this);
        t.setText(hint);
        t.setTextSize(11f);
        t.setTextColor(Skin.inkFaint(this));
        t.setPadding(0, 0, 0, dp(6));
        box.addView(t);
        box.addView(input);

        new MaterialAlertDialogBuilder(this)
                .setTitle(b.name)
                .setView(box)
                .setNegativeButton("取消", null)
                .setNeutralButton("清空", (d, w) -> {
                    b.url = "";
                    saveUrl(b, "");
                    paint();
                })
                .setPositiveButton("保存", (d, w) -> {
                    saveUrl(b, input.getText().toString().trim());
                    paint();
                })
                .show();
    }

    private void saveUrl(Backends.B b, String url) {
        List<Backends.B> all = Backends.list(this);
        for (Backends.B x : all) if (x.id.equals(b.id)) x.url = url;
        Backends.save(this, all);
    }

    private String shortUrl(String url) {
        String s = url.replace("https://", "").replace("http://", "");
        return s.length() > 46 ? s.substring(0, 44) + "…" : s;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
