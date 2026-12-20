package io.github.zxcv10336.blogadmin.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.Account;
import io.github.zxcv10336.blogadmin.Comments;
import io.github.zxcv10336.blogadmin.Prefs;
import io.github.zxcv10336.blogadmin.R;
import io.github.zxcv10336.blogadmin.Skin;

/** 说说的三个弹层：看评论、转发、可见范围文案。App 里所有入口共用一份，样式不会各写各的。 */
public final class MomentActions {

    private MomentActions() {}

    public static String visLabel(String vis) {
        if ("friends".equals(vis)) return "仅好友";
        if ("self".equals(vis)) return "仅自己";
        return "";
    }

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** 评论弹层：上面是已有评论，下面一行输入框；发完就地追加，不需要刷新整条流。 */
    public static void comments(Context ctx, Comments.Moment m, Runnable onCount) {
        BottomSheetDialog dlg = new BottomSheetDialog(ctx);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(ctx, 18), dp(ctx, 14), dp(ctx, 18), dp(ctx, 14));

        TextView title = new TextView(ctx);
        title.setText("评论 · " + (m.commentCount > 0 ? m.commentCount : 0));
        title.setTextSize(13.5f);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Skin.ink(ctx));
        root.addView(title);

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout list = new LinearLayout(ctx);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 300));
        slp.topMargin = dp(ctx, 8);
        scroll.setLayoutParams(slp);
        root.addView(scroll);

        TextView state = new TextView(ctx);
        state.setText("读取中…");
        state.setTextSize(11f);
        state.setTextColor(Skin.inkFaint(ctx));
        state.setGravity(Gravity.CENTER);
        state.setPadding(0, dp(ctx, 24), 0, dp(ctx, 24));
        list.addView(state);

        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams irp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        irp.topMargin = dp(ctx, 10);
        inputRow.setLayoutParams(irp);

        EditText input = new EditText(ctx);
        input.setHint(Account.loggedIn() ? "说点什么…" : "登录后才能评论");
        input.setTextSize(12.5f);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setTextColor(Skin.ink(ctx));
        input.setHintTextColor(Skin.inkFaint(ctx));
        input.setBackgroundResource(R.drawable.bg_glass_field);
        input.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        inputRow.addView(input, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView send = new TextView(ctx);
        send.setText("发送");
        send.setTextSize(12f);
        send.setTypeface(null, Typeface.BOLD);
        send.setGravity(Gravity.CENTER);
        send.setTextColor(ctx.getColor(R.color.on_brand));
        send.setBackgroundResource(R.drawable.bg_pill_brand);
        LinearLayout.LayoutParams sendLp = new LinearLayout.LayoutParams(dp(ctx, 64), dp(ctx, 34));
        sendLp.leftMargin = dp(ctx, 8);
        send.setLayoutParams(sendLp);
        inputRow.addView(send);
        root.addView(inputRow);

        dlg.setContentView(root);

        final boolean[] loaded = {false};
        Runnable reload = () -> Comments.momentComments(m.id, new Comments.CommentsCb() {
            @Override public void ok(List<Comments.MomentComment> items) {
                loaded[0] = true;
                list.removeAllViews();
                if (items.isEmpty()) {
                    TextView none = new TextView(ctx);
                    none.setText("还没有评论，说第一句");
                    none.setTextSize(11.5f);
                    none.setTextColor(Skin.inkFaint(ctx));
                    none.setGravity(Gravity.CENTER);
                    none.setPadding(0, dp(ctx, 26), 0, dp(ctx, 26));
                    list.addView(none);
                    return;
                }
                for (Comments.MomentComment c : items) list.addView(row(ctx, c, m, list, onCount));
                scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
            }

            @Override public void fail(String message) {
                list.removeAllViews();
                TextView none = new TextView(ctx);
                none.setText("读取失败：" + message);
                none.setTextSize(11.5f);
                none.setTextColor(Skin.inkFaint(ctx));
                none.setGravity(Gravity.CENTER);
                none.setPadding(0, dp(ctx, 26), 0, dp(ctx, 26));
                list.addView(none);
            }
        });
        reload.run();

        send.setOnClickListener(v -> {
            String text = input.getText() == null ? "" : input.getText().toString().trim();
            if (text.isEmpty()) return;
            if (!Account.loggedIn()) {
                Toast.makeText(ctx, "登录后才能评论", Toast.LENGTH_SHORT).show();
                return;
            }
            send.setEnabled(false);
            send.setText("…");
            Comments.momentCommentAdd(m.id, text, new Comments.CommentCb() {
                @Override public void ok(Comments.MomentComment c) {
                    input.setText("");
                    send.setEnabled(true);
                    send.setText("发送");
                    m.commentCount++;
                    title.setText("评论 · " + m.commentCount);
                    if (!loaded[0]) { reload.run(); return; }
                    if (list.getChildCount() == 1) list.removeAllViews();
                    list.addView(row(ctx, c, m, list, onCount));
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                    if (onCount != null) onCount.run();
                }

                @Override public void fail(String message) {
                    send.setEnabled(true);
                    send.setText("发送");
                    Toast.makeText(ctx, "评论失败：" + message, Toast.LENGTH_SHORT).show();
                }
            });
        });

        dlg.show();
    }

    private static View row(Context ctx, Comments.MomentComment c, Comments.Moment m,
                            LinearLayout list, Runnable onCount) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 12);
        box.setLayoutParams(lp);

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView who = new TextView(ctx);
        who.setText(c.name.isEmpty() ? "读者" : c.name);
        who.setTextSize(11.5f);
        who.setTypeface(null, Typeface.BOLD);
        who.setTextColor(Skin.ink(ctx));
        head.addView(who);

        TextView at = new TextView(ctx);
        at.setText(" · " + new SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)
                .format(new Date(c.createdAt)));
        at.setTextSize(9.5f);
        at.setTextColor(Skin.inkFaint(ctx));
        head.addView(at);

        head.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));

        boolean mine = c.uid != null && c.uid.equals(Account.uid());
        boolean canDel = Account.loggedIn() && !Prefs.get(ctx).readerMode()
                && (Account.canModerate() || mine);
        if (canDel) {
            TextView del = new TextView(ctx);
            del.setText("删除");
            del.setTextSize(10f);
            del.setTextColor(Skin.inkFaint(ctx));
            del.setPadding(dp(ctx, 8), dp(ctx, 2), 0, dp(ctx, 2));
            del.setOnClickListener(v -> Comments.momentCommentDel(c.id, new Comments.DoneCb() {
                @Override public void ok() {
                    list.removeView(box);
                    m.commentCount = Math.max(0, m.commentCount - 1);
                    if (onCount != null) onCount.run();
                }

                @Override public void fail(String message) {
                    Toast.makeText(ctx, "删除失败：" + message, Toast.LENGTH_SHORT).show();
                }
            }));
            head.addView(del);
        }
        box.addView(head);

        TextView body = new TextView(ctx);
        body.setText(c.text);
        body.setTextSize(12.5f);
        body.setTextColor(Skin.inkSoft(ctx));
        body.setLineSpacing(dp(ctx, 3), 1f);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(ctx, 4);
        body.setLayoutParams(blp);
        box.addView(body);

        View line = new View(ctx);
        line.setBackgroundColor(Skin.line(ctx));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 0.6f)));
        llp.topMargin = dp(ctx, 8);
        box.addView(line, llp);
        return box;
    }

    /** 转发：可以加一句话，再选这条转发给谁看。 */
    public static void forward(Context ctx, Comments.Moment m, Runnable onDone) {
        if (!Account.loggedIn()) {
            Toast.makeText(ctx, "登录后才能转发", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 18);
        root.setPadding(pad, dp(ctx, 6), pad, 0);

        EditText input = new EditText(ctx);
        input.setHint("说一句再转发（可以不写）");
        input.setTextSize(12.5f);
        input.setMinLines(2);
        input.setTextColor(Skin.ink(ctx));
        input.setHintTextColor(Skin.inkFaint(ctx));
        input.setBackgroundResource(R.drawable.bg_glass_field);
        input.setPadding(pad, dp(ctx, 10), pad, dp(ctx, 10));
        root.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String[] vis = {"public", "friends", "self"};
        String[] labels = {"公开", "仅好友", "仅自己"};
        final String[] picked = {"public"};
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = dp(ctx, 12);
        chips.setLayoutParams(clp);
        TextView[] chipViews = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView chip = new TextView(ctx);
            chip.setText(labels[i]);
            chip.setTextSize(11.5f);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(ctx, 32), 1f);
            if (i > 0) lp.leftMargin = dp(ctx, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                picked[0] = vis[idx];
                for (int k = 0; k < 3; k++) paintChip(ctx, chipViews[k], vis[k].equals(picked[0]));
            });
            chipViews[i] = chip;
            chips.addView(chip);
        }
        root.addView(chips);
        paintChip(ctx, chipViews[0], true);

        new androidx.appcompat.app.AlertDialog.Builder(ctx)
                .setTitle("转发这条说说")
                .setView(root)
                .setNegativeButton("取消", null)
                .setPositiveButton("转发", (d, w) -> {
                    String text = input.getText() == null ? "" : input.getText().toString().trim();
                    Comments.momentForward(m.id, text, picked[0], new Comments.DoneCb() {
                        @Override public void ok() {
                            Toast.makeText(ctx, "已转发，去「我的主页 · 转发」能看到", Toast.LENGTH_SHORT).show();
                            if (onDone != null) onDone.run();
                        }

                        @Override public void fail(String message) {
                            Toast.makeText(ctx, "转发失败：" + message, Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .show();
    }

    private static void paintChip(Context ctx, TextView chip, boolean on) {
        if (chip == null) return;
        if (on) {
            chip.setBackgroundResource(R.drawable.bg_pill_brand);
            chip.setTextColor(ctx.getColor(R.color.on_brand));
            chip.setTypeface(null, Typeface.BOLD);
        } else {
            chip.setBackgroundResource(R.drawable.bg_glass_pill);
            chip.setTextColor(Skin.inkFaint(ctx));
            chip.setTypeface(null, Typeface.NORMAL);
        }
    }

    /** 发布时的可见范围选择器，发说说页和转发弹层共用同一套文案。 */
    public static LinearLayout visPicker(Context ctx, String initial, String[] out) {
        String[] vis = {"public", "friends", "self"};
        String[] labels = {"公开", "仅好友", "仅自己"};
        out[0] = initial == null || initial.isEmpty() ? "public" : initial;
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] views = new TextView[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView chip = new TextView(ctx);
            chip.setText(labels[i]);
            chip.setTextSize(11.5f);
            chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(ctx, 34), 1f);
            if (i > 0) lp.leftMargin = dp(ctx, 8);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                out[0] = vis[idx];
                for (int k = 0; k < 3; k++) paintChip(ctx, views[k], vis[k].equals(out[0]));
            });
            views[i] = chip;
            chips.addView(chip);
        }
        for (int k = 0; k < 3; k++) paintChip(ctx, views[k], vis[k].equals(out[0]));
        return chips;
    }
}
