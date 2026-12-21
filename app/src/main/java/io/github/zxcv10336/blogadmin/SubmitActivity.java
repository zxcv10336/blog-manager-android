package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;

import io.github.zxcv10336.blogadmin.ui.AppDialog;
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

    // ---- 长文写作：结构统计、实时高亮、草稿、自动编辑 ----
    private static final String DRAFT = "submit_draft";
    private TextView stat;
    private LinearLayout tools;
    private final List<Object> marks = new ArrayList<>();
    private final android.os.Handler hl = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable hlTask;
    private Runnable draftTask;
    private String lastTidy = null;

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
        if (getClass() == SubmitActivity.class) {
            setupEditor();
            load();
        }
    }

    // ---------------- 长文写作辅助 ----------------

    private void setupEditor() {
        stat = findViewById(R.id.sub_stat);
        tools = findViewById(R.id.sub_tools);

        addTool("H2", () -> insert("\n## "));
        addTool("B 粗", () -> insert("**粗体**", 2, 2));
        addTool("• 列表", () -> insert("\n- "));
        addTool("❝ 引用", () -> insert("\n> "));
        addTool("</> 代码", () -> insert("\n```\n\n```\n", 5, 5));
        addTool("— 分割", () -> insert("\n\n---\n\n"));

        contentInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override public void afterTextChanged(Editable s) {
                paintStat();
                scheduleHighlight();
                scheduleDraft();
            }
        });

        findViewById(R.id.sub_preview).setOnClickListener(v -> preview());
        findViewById(R.id.sub_tidy).setOnClickListener(v -> askTidy());
        findViewById(R.id.sub_outline).setOnClickListener(v -> makeOutline());
        findViewById(R.id.sub_template).setOnClickListener(v -> pickTemplate());

        status.setOnLongClickListener(v -> {
            if (lastTidy == null) return false;
            contentInput.setText(lastTidy);
            contentInput.setSelection(lastTidy.length());
            status.setText("已撤回上一次排版。");
            lastTidy = null;
            return true;
        });

        if (editingId.isEmpty()) restoreDraft();
        paintStat();
        scheduleHighlight();
    }

    private void addTool(String label, Runnable action) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(10.5f);
        chip.setTextColor(Skin.brand(this));
        chip.setGravity(Gravity.CENTER);
        chip.setBackgroundResource(R.drawable.bg_book_pill);
        chip.setPadding(dp(9), 0, dp(9), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(26));
        lp.rightMargin = dp(7);
        chip.setLayoutParams(lp);
        chip.setOnClickListener(v -> action.run());
        tools.addView(chip);
    }

    /** 在光标处插入片段；selFrom/selLen 用来把光标或选区落在片段中间。 */
    private void insert(String piece) {
        insert(piece, -1, -1);
    }

    private void insert(String piece, int selStart, int selLen) {
        Editable e = contentInput.getText();
        int st = Math.max(0, contentInput.getSelectionStart());
        int en = Math.max(0, contentInput.getSelectionEnd());
        if (st > en) {
            int t = st;
            st = en;
            en = t;
        }
        e.replace(st, en, piece);
        int base = st;
        if (selStart >= 0 && selLen > 0) {
            contentInput.setSelection(Math.min(base + selStart, e.length()),
                    Math.min(base + selStart + selLen, e.length()));
        } else if (selStart >= 0) {
            int at = Math.min(base + selStart, e.length());
            contentInput.setSelection(at);
        } else {
            int at = Math.min(base + piece.length(), e.length());
            contentInput.setSelection(at);
        }
    }

    private void paintStat() {
        if (stat == null) return;
        Markdown.Stats st = Markdown.stats(contentInput.getText().toString());
        stat.setText(st.line());
        stat.setTextColor(st.words == 0 ? Skin.inkFaint(this) : Skin.inkSoft(this));
    }

    /** 高亮跟着手停一下再画，免得每敲一个字都全篇重扫。 */
    private void scheduleHighlight() {
        if (hlTask != null) hl.removeCallbacks(hlTask);
        hlTask = () -> {
            Editable e = contentInput.getText();
            Markdown.highlight(e, this, marks);
        };
        hl.postDelayed(hlTask, 260);
    }

    private void scheduleDraft() {
        if (draftTask != null) hl.removeCallbacks(draftTask);
        draftTask = () -> saveDraft(false);
        hl.postDelayed(draftTask, 1200);
    }

    private void saveDraft(boolean force) {
        if (!editingId.isEmpty()) return;
        String title = titleInput.getText().toString();
        String intro = introInput.getText().toString();
        String body = contentInput.getText().toString();
        if (!force && title.trim().isEmpty() && body.trim().isEmpty()) return;
        try {
            org.json.JSONObject o = new org.json.JSONObject()
                    .put("title", title).put("intro", intro).put("content", body);
            Prefs.get(this).saveDraft(DRAFT, o.toString());
        } catch (Exception ignored) {
        }
    }

    private void restoreDraft() {
        String raw = Prefs.get(this).loadDraft(DRAFT);
        if (raw == null || raw.isEmpty()) return;
        if (!titleInput.getText().toString().trim().isEmpty()) return;
        if (!contentInput.getText().toString().trim().isEmpty()) return;
        try {
            org.json.JSONObject o = new org.json.JSONObject(raw);
            String body = o.optString("content", "");
            if (body.trim().isEmpty()) return;
            titleInput.setText(o.optString("title", ""));
            introInput.setText(o.optString("intro", ""));
            contentInput.setText(body);
            contentInput.setSelection(body.length());
            status.setText("接上了上次没写完的草稿，发表或清空后自动丢弃。");
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (getClass() == SubmitActivity.class && contentInput != null) saveDraft(true);
    }

    // ---------------- 自动编辑 ----------------

    private void askTidy() {
        String src = contentInput.getText().toString();
        if (src.trim().isEmpty()) {
            status.setText("正文还是空的，先写几句再排版。");
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("一键排版？")
                .setMessage("会统一标题层级、列表符号、中文标点，给中英文之间补空格，压掉多余空行。代码块原样不动。\n\n排完觉得不好，长按下方提示文字可以撤回。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始", (d, w) -> doTidy())
                .show();
    }

    private void doTidy() {
        String src = contentInput.getText().toString();
        String tidy = Markdown.tidy(src);
        if (tidy.equals(src)) {
            status.setText("已经是干净的排版，没有可改的地方。");
            return;
        }
        lastTidy = src;
        contentInput.setText(tidy);
        contentInput.setSelection(tidy.length());
        int changed = 0;
        String[] a = src.split("\n", -1);
        String[] b = tidy.split("\n", -1);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            String x = i < a.length ? a[i].trim() : "";
            String y = i < b.length ? b[i].trim() : "";
            if (!x.equals(y)) changed++;
        }
        status.setText("排版完成，调整了 " + changed + " 行 · 长按这行可撤回");
    }

    private void makeOutline() {
        String src = contentInput.getText().toString();
        String outline = Markdown.outline(src);
        if (outline.isEmpty()) {
            status.setText("还没识别到标题。用「H2」写几个 ## 小标题，再生成目录。");
            return;
        }
        final String block = "## 目录\n\n" + outline + "\n\n";
        new MaterialAlertDialogBuilder(this)
                .setTitle("生成目录？")
                .setMessage("会把 " + outline.split("\n").length + " 个标题抽成目录，插在正文最前面。")
                .setNegativeButton("取消", null)
                .setPositiveButton("插入", (d, w) -> {
                    Editable e = contentInput.getText();
                    String all = e.toString();
                    // 有大标题就排在它下面，没有就放最前面
                    int at = 0;
                    if (all.startsWith("#")) {
                        int nl = all.indexOf('\n');
                        at = nl < 0 ? all.length() : nl + 1;
                    }
                    e.insert(at, (at == 0 ? "" : "\n") + block);
                    contentInput.setSelection(at);
                    status.setText("目录已插入，回头改了标题记得再生成一次。");
                })
                .show();
    }

    private void pickTemplate() {
        AppDialog.sheet(this, "套一个模板", "骨架先撑起来，往里填字就行", Markdown.TEMPLATE_NAMES, -1, index -> {
            String tpl = Markdown.template(index);
            String now = contentInput.getText().toString();
            if (now.trim().isEmpty()) {
                applyTemplate(index, tpl);
                return;
            }
            new MaterialAlertDialogBuilder(this)
                    .setTitle("覆盖现在的正文？")
                    .setMessage("现在写的 " + Markdown.stats(now).words + " 个字会被替换掉，标题和简介不动。")
                    .setNegativeButton("再想想", null)
                    .setPositiveButton("覆盖", (d, w) -> applyTemplate(index, tpl))
                    .show();
        });
    }

    private void applyTemplate(int which, String tpl) {
        contentInput.setText(tpl);
        contentInput.setSelection(0);
        if (titleInput.getText().toString().trim().isEmpty()) {
            titleInput.setText(Markdown.templateTitle(which));
            titleInput.setSelection(titleInput.getText().length());
        }
        status.setText("模板已铺好，把占位的句子换成自己的。");
    }

    // ---------------- 预览 ----------------

    private void preview() {
        String src = contentInput.getText().toString();
        if (src.trim().isEmpty()) {
            status.setText("正文还是空的，没东西可预览。");
            return;
        }
        final androidx.appcompat.app.AlertDialog dialog =
                new androidx.appcompat.app.AlertDialog.Builder(this).create();
        View root = View.inflate(this, R.layout.dialog_md_preview, null);
        TextView meta = root.findViewById(R.id.mp_meta);
        TextView body = root.findViewById(R.id.mp_body);
        Markdown.Stats st = Markdown.stats(src);
        String title = titleInput.getText().toString().trim();
        meta.setText((title.isEmpty() ? "" : title + "  ·  ") + st.line());
        body.setText(Markdown.render(src, this));

        root.findViewById(R.id.mp_close_x).setOnClickListener(v -> dialog.dismiss());
        root.findViewById(R.id.mp_close).setOnClickListener(v -> dialog.dismiss());
        root.findViewById(R.id.mp_tidy).setOnClickListener(v -> {
            dialog.dismiss();
            askTidy();
        });

        dialog.setView(root);
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.92f),
                    (int) (getResources().getDisplayMetrics().heightPixels * 0.82f));
        }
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
                Prefs.get(SubmitActivity.this).removeDraft(DRAFT);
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
