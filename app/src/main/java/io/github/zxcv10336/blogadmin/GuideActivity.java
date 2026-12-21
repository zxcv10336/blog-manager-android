package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 三份须知：告读者书 / 告编辑书 / 告博主书。
 * 首次以某个身份打开 App 时自动出现一次；之后从「我的」随时重看。
 */
public class GuideActivity extends BaseActivity {

    public static final String EXTRA_ROLE = "role";
    public static final String EXTRA_FIRST = "first";

    public static void open(Context ctx, String role, boolean first) {
        Intent i = new Intent(ctx, GuideActivity.class);
        i.putExtra(EXTRA_ROLE, role);
        i.putExtra(EXTRA_FIRST, first);
        ctx.startActivity(i);
    }

    /** 角色归一：admin/editor/user，其他一律当读者。 */
    public static String roleOf(String raw) {
        if ("admin".equals(raw)) return "admin";
        if ("editor".equals(raw)) return "editor";
        return "reader";
    }

    public static String titleOf(String role) {
        if ("admin".equals(role)) return "告博主书";
        if ("editor".equals(role)) return "告编辑书";
        return "告读者书";
    }

    public static String assetOf(String role) {
        if ("admin".equals(role)) return "guides/admin.md";
        if ("editor".equals(role)) return "guides/editor.md";
        return "guides/reader.md";
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_section);

        String role = roleOf(getIntent().getStringExtra(EXTRA_ROLE));
        boolean first = getIntent().getBooleanExtra(EXTRA_FIRST, false);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setTitle(titleOf(role));
        toolbar.setNavigationOnClickListener(v -> finish());

        LinearLayout box = findViewById(R.id.section_box);
        View scroll = findViewById(R.id.section_scroll);
        padBottom(scroll);

        // 开头一行小字：这是给谁看的、什么时候会出现
        TextView lead = new TextView(this);
        lead.setText(first
                ? "第一次以这个身份进来，先花三分钟看完。以后在「我的」里可以随时重看。"
                : "身份变了，这份须知也跟着变。文中写的是你现在能做的事和不能越的线。");
        lead.setTextSize(11.5f);
        lead.setTextColor(getColor(R.color.ink_faint));
        lead.setPadding(0, dp(6), 0, dp(10));
        box.addView(lead);

        String md = readAsset(assetOf(role));
        if (md == null || md.trim().isEmpty()) {
            TextView err = new TextView(this);
            err.setText("须知没有装进这个安装包，请更新到最新版本。");
            err.setTextColor(getColor(R.color.ink_soft));
            box.addView(err);
            return;
        }
        Md.render(this, box, md, App.siteBase());

        // 末尾：一个明确的「我知道了」，比直接返回更像个交代
        TextView done = new TextView(this);
        done.setText(first ? "我已知晓" : "看完了");
        done.setTextSize(13f);
        done.setTextColor(getColor(R.color.on_brand));
        done.setGravity(android.view.Gravity.CENTER);
        done.setBackgroundResource(R.drawable.bg_pill_brand);
        done.setPadding(0, dp(12), 0, dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(20);
        done.setLayoutParams(lp);
        done.setOnClickListener(v -> finish());
        box.addView(done);

        if (first && "admin".equals(role)) {
            // 博主第一次进来，顺手把另外两份也摆出来，方便转给编辑和读者
            TextView more = new TextView(this);
            more.setText("把《告编辑书》转给编辑，《告读者书》放在站里给读者看。");
            more.setTextSize(11f);
            more.setTextColor(getColor(R.color.ink_faint));
            more.setPadding(0, dp(10), 0, 0);
            box.addView(more);
        } else if (first && "editor".equals(role)) {
            TextView more = new TextView(this);
            more.setText("拿不准的稿子不要硬过，退回写清理由，或直接找博主。");
            more.setTextSize(11f);
            more.setTextColor(getColor(R.color.ink_faint));
            more.setPadding(0, dp(10), 0, 0);
            box.addView(more);
        }

        if (first) {
            android.widget.Toast.makeText(this, "已记录：以后可在「我的」里重看",
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            byte[] buf = new byte[in.available()];
            int n = in.read(buf);
            if (n <= 0) return "";
            return new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
