package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.PostsFragment;

/** 投稿：读者用博客账号把稿子送进站内投稿箱，博主审核后才发布，全程不需要 GitHub。 */
public class SubmitActivity extends BaseActivity {

    protected String editingId = "";
    private EditText titleInput;
    private EditText introInput;
    private EditText contentInput;
    private TextView send;
    private TextView status;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_submit);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        padBottom(findViewById(R.id.scroll));
        toolbar.setNavigationOnClickListener(v -> finish());

        Account.init(this);
        if (!Account.loggedIn()) {
            Toast.makeText(this, "先到「我的」用博客账号登录", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        titleInput = findViewById(R.id.sub_title);
        introInput = findViewById(R.id.sub_intro);
        contentInput = findViewById(R.id.sub_content);
        send = findViewById(R.id.sub_send);
        status = findViewById(R.id.sub_status);
        list = findViewById(R.id.sub_list);

        // 撤回后编辑：从列表带 id 进来，表单预填原稿，按钮改成「重新提交」
        editingId = getIntent().getStringExtra("edit_id") == null ? "" : getIntent().getStringExtra("edit_id");
        if (!editingId.isEmpty()) {
            titleInput.setText(getIntent().getStringExtra("edit_title"));
            introInput.setText(getIntent().getStringExtra("edit_intro"));
            contentInput.setText(getIntent().getStringExtra("edit_content"));
            toolbar.setTitle("编辑投稿");
            send.setText("重新提交审核");
            status.setText("改完点「重新提交审核」，会重新回到待审队列。");
        }

        send.setOnClickListener(v -> submit());
        // 子类审稿台会覆写 load()，字段在它自己的 onCreate 里才就绪，这里不能抢先调用
        if (getClass() == SubmitActivity.class) load();
    }

    private void submit() {
        String title = titleInput.getText().toString().trim();
        String intro = introInput.getText().toString().trim();
        String content = contentInput.getText().toString().trim();
        if (title.isEmpty()) {
            status.setText("标题不能为空。");
            return;
        }
        if (content.length() < 20) {
            status.setText("正文至少写 20 个字。");
            return;
        }
        send.setEnabled(false);
        status.setText("正在提交…");
        if (!editingId.isEmpty()) {
            Comments.submitUpdate(editingId, title, intro, content, new Comments.DoneCb() {
                @Override public void ok() {
                    send.setEnabled(true);
                    U.ui(() -> {
                        Toast.makeText(SubmitActivity.this, "已重新提交，等博主再看一遍", Toast.LENGTH_SHORT).show();
                        finish();
                    });
                }

                @Override public void fail(String message) {
                    send.setEnabled(true);
                    status.setText(hintOf(message));
                }
            });
            return;
        }
        Comments.submitSend(title, content, intro, new Comments.DoneCb() {
            @Override public void ok() {
                send.setEnabled(true);
                titleInput.setText("");
                introInput.setText("");
                contentInput.setText("");
                status.setText("已投进投稿箱，等博主审核。");
                load();
            }

            @Override public void fail(String message) {
                send.setEnabled(true);
                status.setText(hintOf(message));
            }
        });
    }

    private String hintOf(String code) {
        if ("too_many_pending".equals(code)) return "你还有 5 篇待审的稿子，等博主处理完再投。";
        if ("too_short".equals(code)) return "正文太短了，至少 20 个字。";
        if ("missing_title".equals(code)) return "标题不能为空。";
        if ("session_expired".equals(code) || "no_token".equals(code)) return "登录状态失效，请重新登录。";
        return "提交失败：" + code;
    }

    protected void load() {
        status.setText("读取中…");
        Comments.submitList(new Comments.SubmitListCb() {
            @Override public void ok(List<Comments.Submit> items) {
                status.setText(items.isEmpty() ? "" : "共 " + items.size() + " 篇投稿");
                render(items);
            }

            @Override public void fail(String message) {
                status.setText("读取失败：" + message);
            }
        });
    }

    protected void render(List<Comments.Submit> items) {
        list.removeAllViews();
        if (items.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("还没有投过稿。");
            empty.setTextSize(11.5f);
            empty.setTextColor(Skin.inkSoft(this));
            empty.setPadding(0, dp(8), 0, 0);
            list.addView(empty);
            return;
        }
        for (Comments.Submit s : items) {
            list.addView(row(s));
        }
    }

    private View row(final Comments.Submit s) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_glass_sheet);
        int pad = dp(14);
        box.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView t = new TextView(this);
        t.setText(titleOf(s));
        t.setTextSize(13.5f);
        t.setTextColor(Skin.ink(this));
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        head.addView(t, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView state = new TextView(this);
        state.setText(stateText(s));
        state.setTextSize(10f);
        state.setTextColor(stateColor(s));
        state.setBackgroundResource(R.drawable.bg_chip_line);
        state.setPadding(dp(8), dp(2), dp(8), dp(2));
        head.addView(state);
        box.addView(head);

        TextView meta = new TextView(this);
        meta.setText(metaOf(s));
        meta.setTextSize(10f);
        meta.setTextColor(Skin.inkSoft(this));
        meta.setPadding(0, dp(4), 0, 0);
        box.addView(meta);

        if ("rejected".equals(s.status) && !s.reason.isEmpty()) {
            TextView why = new TextView(this);
            why.setText("退回理由：" + s.reason);
            why.setTextSize(10.5f);
            why.setTextColor(Skin.brand(this));
            why.setPadding(0, dp(4), 0, 0);
            box.addView(why);
        }

        // 自己投的稿子：待审能撤回，被退回或撤回了能接着改
        if (!"published".equals(s.status)) {
            boolean pending = "pending".equals(s.status);
            TextView act = new TextView(this);
            act.setText(pending ? "撤回并编辑" : "继续编辑");
            act.setTextSize(11f);
            act.setTextColor(Skin.brand(this));
            act.setGravity(Gravity.END);
            act.setPadding(0, dp(8), 0, 0);
            act.setOnClickListener(v -> {
                act.setEnabled(false);
                act.setText("正在撤回…");
                if (pending) {
                    Comments.submitWithdraw(s.id, new Comments.DoneCb() {
                        @Override public void ok() { openEditor(s); }

                        @Override public void fail(String message) {
                            act.setEnabled(true);
                            act.setText(pending ? "撤回并编辑" : "继续编辑");
                            Toast.makeText(SubmitActivity.this, "撤回失败：" + message, Toast.LENGTH_SHORT).show();
                        }
                    });
                } else {
                    act.setEnabled(true);
                    act.setText(pending ? "撤回并编辑" : "继续编辑");
                    openEditor(s);
                }
            });
            box.addView(act);
        }

        box.setOnClickListener(v -> showDetail(s, false));
        return box;
    }

    /** 撤回成功后打开编辑：说说进发说说页，文章进投稿页。 */
    protected void openEditor(Comments.Submit s) {
        android.content.Intent i;
        if (isMomentOf(s)) {
            i = new android.content.Intent(this, MomentEditActivity.class);
            i.putExtra("edit_id", s.id);
            i.putExtra("edit_text", s.text == null ? "" : s.text);
            i.putStringArrayListExtra("edit_images", new java.util.ArrayList<>(s.images));
        } else {
            i = new android.content.Intent(this, SubmitActivity.class);
            i.putExtra("edit_id", s.id);
            i.putExtra("edit_title", s.title == null ? "" : s.title);
            i.putExtra("edit_intro", s.intro == null ? "" : s.intro);
            i.putExtra("edit_content", s.content == null ? "" : s.content);
        }
        startActivity(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (getClass() == SubmitActivity.class && list != null) load();
    }

    protected String stateText(Comments.Submit s) {
        if ("published".equals(s.status)) return "已上线";
        if ("rejected".equals(s.status)) return "已退回";
        if ("withdrawn".equals(s.status)) return "已撤回";
        return "待审核";
    }

    protected int stateColor(Comments.Submit s) {
        if ("published".equals(s.status)) return Skin.ok(this);
        if ("rejected".equals(s.status)) return Skin.brand(this);
        return Skin.warn(this);
    }

    protected int count(String s) {
        return s == null ? 0 : s.replaceAll("\\s", "").length();
    }

    protected boolean isMomentOf(Comments.Submit s) {
        if (s == null) return false;
        if (s.isMoment()) return true;
        // 老记录没有 kind，但标题空、正文空、text 有东西的，就是说说
        return (s.title == null || s.title.trim().isEmpty())
                && (s.content == null || s.content.trim().isEmpty())
                && s.text != null && !s.text.trim().isEmpty();
    }

    protected String titleOf(Comments.Submit s) {
        if (s == null) return "";
        if (isMomentOf(s)) {
            String t = s.text == null ? "" : s.text.replaceAll("\\s+", " ").trim();
            return t.isEmpty() ? "说说" : U.ellipsis(t, 22);
        }
        String t = s.title == null ? "" : s.title.trim();
        if (!t.isEmpty()) return t;
        String body = s.content == null ? "" : s.content.replaceAll("\\s+", " ").trim();
        return body.isEmpty() ? "（无标题）" : U.ellipsis(body, 22);
    }

    protected String bodyOf(Comments.Submit s) {
        if (s == null) return "";
        if (isMomentOf(s)) return s.text == null ? "" : s.text;
        String body = s.content == null ? "" : s.content.trim();
        if (!body.isEmpty()) return body;
        return "（这条投稿没有正文，可能是发送时没填内容，可以直接退回或删除。）";
    }

    protected String metaOf(Comments.Submit s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("投稿人 ").append(s.name == null || s.name.isEmpty() ? "匿名读者" : s.name);
        sb.append("  ·  ").append(U.DATE.format(new java.util.Date(s.createdAt)));
        if (isMomentOf(s)) {
            sb.append("  ·  说说");
            if (!s.images.isEmpty()) sb.append("  ·  配图 ").append(s.images.size()).append(" 张");
        } else {
            sb.append("  ·  文章  ·  ").append(count(s.content)).append(" 字");
        }
        sb.append("  ·  ").append(stateText(s));
        return sb.toString();
    }

    /** 审稿详情：自成一块玻璃面板，正文一定可见，说说连图一起看。 */
    protected void showDetail(Comments.Submit s, boolean review) {
        final androidx.appcompat.app.AlertDialog dialog =
                new androidx.appcompat.app.AlertDialog.Builder(this).create();
        View root = View.inflate(this, R.layout.dialog_review, null);
        TextView kind = root.findViewById(R.id.rv_kind);
        TextView title = root.findViewById(R.id.rv_title);
        TextView meta = root.findViewById(R.id.rv_meta);
        TextView body = root.findViewById(R.id.rv_body);
        TextView reason = root.findViewById(R.id.rv_reason);
        LinearLayout images = root.findViewById(R.id.rv_images);
        TextView okBtn = root.findViewById(R.id.rv_ok);
        TextView rejectBtn = root.findViewById(R.id.rv_reject);

        boolean moment = isMomentOf(s);
        kind.setText(moment ? "说说" : "文章");
        title.setText(titleOf(s));
        meta.setText(metaOf(s));
        body.setText(bodyOf(s));
        body.setTextColor(Skin.ink(this));

        if (!s.images.isEmpty()) {
            float d = getResources().getDisplayMetrics().density;
            for (String url : s.images) {
                android.widget.ImageView iv = new android.widget.ImageView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, (int) (200 * d));
                lp.topMargin = (int) (10 * d);
                iv.setLayoutParams(lp);
                iv.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundResource(R.drawable.bg_dm_img);
                io.github.zxcv10336.blogadmin.ui.Pics.load(iv, url, 10);
                iv.setOnClickListener(v -> {
                    try {
                        startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(url)));
                    } catch (Exception ignored) {
                    }
                });
                images.addView(iv);
            }
        }

        if ("rejected".equals(s.status) && s.reason != null && !s.reason.isEmpty()) {
            reason.setVisibility(View.VISIBLE);
            reason.setText("退回理由：" + s.reason);
        }

        if (review) {
            okBtn.setText(moment ? "通过上线" : "发布上线");
            okBtn.setOnClickListener(v -> {
                dialog.dismiss();
                confirmPublish(s);
            });
            rejectBtn.setOnClickListener(v -> {
                dialog.dismiss();
                askReject(s);
            });
        } else {
            okBtn.setVisibility(View.GONE);
            rejectBtn.setText("关闭");
            rejectBtn.setOnClickListener(v -> dialog.dismiss());
        }
        root.findViewById(R.id.rv_close_x).setOnClickListener(v -> dialog.dismiss());

        dialog.setView(root);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.8f));
        }
    }

    protected void askReject(Comments.Submit s) {
        final EditText input = new EditText(this);
        input.setHint("退回理由，会显示给作者");
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        int pad = dp(18);
        input.setPadding(pad, dp(8), pad, 0);
        new MaterialAlertDialogBuilder(this)
                .setTitle("退回《" + titleOf(s) + "》")
                .setView(input)
                .setNegativeButton("取消", null)
                .setPositiveButton("退回", (d, w) -> review(s, false, input.getText().toString().trim()))
                .show();
    }

    protected void confirmPublish(Comments.Submit s) {
        if (s.isMoment()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("这条说说过审上线？")
                    .setMessage("说说不进仓库，通过后立刻出现在官网「动态」和作者个人主页。")
                    .setNegativeButton("再想想", null)
                    .setPositiveButton("通过", (d, w) -> review(s, true, ""))
                    .show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("发布《" + s.title + "》？")
                .setMessage("会用你的 GitHub 令牌把它提交到仓库并自动部署。")
                .setNegativeButton("再想想", null)
                .setPositiveButton("发布", (d, w) -> publish(s))
                .show();
    }

    /** 把投稿写成 source/_posts/tougao/&lt;slug&gt;.md，再回写审核状态。 */
    protected void publish(final Comments.Submit s) {
        Toast.makeText(this, "正在提交到仓库…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                String date = U.now();
                String slug = Slug.valid(Slug.make(s.title));
                if (slug.isEmpty()) slug = Slug.make(s.title);
                String path = "source/_posts/tougao/" + slug + ".md";
                Doc d = new Doc();
                java.util.List<String> tags = new java.util.ArrayList<>();
                d.ordered(s.title, date, "blog/" + slug + "/", tags, s.intro);
                d.body = s.content;
                new Api(Prefs.get(this)).putText(path, d.render(),
                        "投稿上线：" + s.title + (s.name.isEmpty() ? "" : "（" + s.name + "）"), null);
                final String page = "/blog/" + slug + "/";
                Comments.submitReview(s.id, true, "", page, new Comments.DoneCb() {
                    @Override public void ok() { }
                    @Override public void fail(String message) { }
                });
                U.ui(() -> {
                    PostsFragment.markDirty();
                    Toast.makeText(this, "已发布，正在自动部署", Toast.LENGTH_SHORT).show();
                    startActivity(new android.content.Intent(this, DeployActivity.class));
                    finish();
                });
            } catch (Exception e) {
                U.ui(() -> Toast.makeText(this, "发布失败：" + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }, "submit-publish").start();
    }

    protected void review(final Comments.Submit s, boolean approve, String reason) {
        Comments.submitReview(s.id, approve, reason, "", new Comments.DoneCb() {
            @Override public void ok() {
                Toast.makeText(SubmitActivity.this, approve ? "已发布" : "已退回", Toast.LENGTH_SHORT).show();
                load();
            }

            @Override public void fail(String message) {
                Toast.makeText(SubmitActivity.this, "操作失败：" + message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    protected int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
