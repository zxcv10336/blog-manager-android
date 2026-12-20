package io.github.zxcv10336.blogadmin;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import java.util.Locale;

import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.DmMsgAdapter;

/** 和某一位读者的私信对话：文字、表情、图片、文件、位置都能发。 */
public class DmChatActivity extends BaseActivity {


    private static final int REQ_IMG = 11;
    private static final int REQ_FILE = 12;
    private static final int REQ_LOC = 21;
    /** 单条消息里直接塞 data URL 的上限（一个数据库文档放得下的大小） */
    private static final int MAX_BYTES = 600 * 1024;
    /** 走分片通道的文件上限 */
    private static final long MAX_FILE = 8 * 1024 * 1024;
    /** 每片原始字节数，base64 后约 400KB */
    private static final int CHUNK_BYTES = 300 * 1024;
    /** 图片先压到这个尺寸以内再发 */
    private static final int IMG_MAX_SIDE = 1600;
    private static final String[] EMOJIS = new String[]{
            "😀", "😄", "😁", "😊", "🙂", "😉", "😍", "😘", "😜", "🤔",
            "😅", "😂", "🥲", "😭", "😡", "🥺", "😴", "🤗", "👍", "👏",
            "🙏", "💪", "✌️", "🤝", "❤️", "🔥", "✨", "🎉", "🌙", "☕",
            "🍚", "🌿", "📚", "✍️", "🎧", "🌻"
    };

    private String uid = "";
    private String peerName = "";
    private String peerAvatar = "";
    private DmMsgAdapter adapter;
    private RecyclerView list;
    private EditText input;
    private TextView send;
    private TextView status;
    private TextView relationBar;
    private View emojiPanel;
    private boolean mutual = false;
    private boolean following = false;
    private boolean canSendNow = true;
    private boolean limited = false;

    public static void open(Context ctx, String uid, String name) {
        Intent i = new Intent(ctx, DmChatActivity.class);
        i.putExtra("uid", uid);
        i.putExtra("name", name);
        ctx.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dm_chat);

        uid = getIntent().getStringExtra("uid");
        peerName = getIntent().getStringExtra("name");
        if (uid == null) uid = "";
        if (peerName == null) peerName = "";

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setTitle(peerName.isEmpty() ? "私信" : peerName);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.inflateMenu(R.menu.menu_dm_chat);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_voice_call) {
                startVoiceCall();
                return true;
            }
            return false;
        });

        list = findViewById(R.id.dc_list);
        input = findViewById(R.id.dc_input);
        send = findViewById(R.id.dc_send);
        status = findViewById(R.id.dc_status);
        relationBar = findViewById(R.id.dc_relation);
        emojiPanel = findViewById(R.id.dc_emoji_panel);
        // 底部停靠面板自己吞掉系统导航栏的高度，列表就不再垫一层，避免两段底色

        // 空白时消息贴着底部堆，键盘一弹不会把最后一条甩到屏幕外
        LinearLayoutManager llm = new LinearLayoutManager(this);
        llm.setStackFromEnd(true);
        list.setLayoutManager(llm);
        list.setItemAnimator(null);
        adapter = new DmMsgAdapter();
        list.setAdapter(adapter);

        // 上次聊过的内容立刻铺上，同时后台再拉一次最新的；第一次打开才需要等网络。
        List<Comments.DmMsg> cached = Comments.cachedThread(uid);
        if (!cached.isEmpty()) {
            adapter.set(cached);
            list.post(this::scrollEnd);
        } else {
            // 没有本地记录也别留一片白，给一句「正在读」让人知道在干活
            status.setText("正在读取聊天记录…");
        }

        padBottom(findViewById(R.id.dc_dock));
        // 键盘一弹、停靠区一变高，列表就跟着把最后一条顶到停靠区上面，
        // 不然气泡会被「表情/图片/文件/位置」那排压住半截。
        final View dock = findViewById(R.id.dc_dock);
        dock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((b - t) != (ob - ot) || t != ot) scrollEnd();
        });
        input.setOnFocusChangeListener((v, has) -> {
            if (has) scrollEnd();
        });
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(
                findViewById(android.R.id.content), (v, insets) -> {
                    if (insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())) scrollEnd();
                    return insets;
                });
        send.setOnClickListener(v -> doSend());
        relationBar.setOnClickListener(v -> followPeer());
        bindTools();
        Account.init(this);
        load();
    }

    /** 只有互关好友可以拨：陌生人连振铃都不该收到。 */
    private void startVoiceCall() {
        if (!Account.loggedIn()) {
            U.toast(this, "登录后才能打电话");
            return;
        }
        if (!mutual) {
            U.toast(this, "互关成为好友后才能语音通话");
            return;
        }
        if (VoiceCall.busy()) {
            U.toast(this, "正在通话中");
            return;
        }
        CallActivity.dial(this, uid, peerName, peerAvatar);
    }


    private void bindTools() {
        LinearLayout strip = findViewById(R.id.dc_emoji_list);
        int size = dp(38);
        for (String e : EMOJIS) {
            TextView t = new TextView(this);
            t.setText(e);
            t.setTextSize(19f);
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            lp.rightMargin = dp(4);
            strip.addView(t, lp);
            t.setOnClickListener(v -> insert(e));
        }
        findViewById(R.id.dc_tool_emoji).setOnClickListener(v ->
                emojiPanel.setVisibility(emojiPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        findViewById(R.id.dc_tool_image).setOnClickListener(v -> pick("image/*", REQ_IMG));
        findViewById(R.id.dc_tool_file).setOnClickListener(v -> pick("*/*", REQ_FILE));
        findViewById(R.id.dc_tool_loc).setOnClickListener(v -> sendLocation());
    }

    private void pick(String type, int code) {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType(type);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(i, code);
        } catch (Exception e) {
            Toast.makeText(this, "没有可用的文件选择器", Toast.LENGTH_SHORT).show();
        }
    }

    private void insert(String emoji) {
        int start = Math.max(input.getSelectionStart(), 0);
        input.getText().insert(start, emoji);
    }

    /**
     * 把最后一条消息的底边顶到输入区上方。键盘弹出有动画，一次滚不准，
     * 所以在动画的起、中、末各补一次，滚到底用 scrollBy 钳位，比 scrollToPosition 稳。
     */
    private void scrollEnd() {
        if (list == null || adapter == null) return;
        final int n = adapter.getItemCount();
        if (n <= 0) return;
        Runnable once = () -> {
            if (list == null || adapter.getItemCount() <= 0) return;
            list.scrollToPosition(adapter.getItemCount() - 1);
            list.scrollBy(0, list.computeVerticalScrollRange() + list.getHeight());
        };
        list.post(once);
        list.postDelayed(once, 140);
        list.postDelayed(once, 300);
    }

    private boolean firstResume = true;

    @Override
    protected void onPause() {
        super.onPause();
        // 切走前把当前这一屏存下来，下次进来直接铺
        if (adapter != null) Comments.cacheThread(uid, adapter.snapshot());
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 通话结束回到会话时立刻补上那条记录，不用退出重进
        if (firstResume) firstResume = false;
        else load();
    }

    private void load() {
        if (adapter.getItemCount() == 0) status.setText("正在读取聊天记录…");
        Comments.thread(uid, new Comments.ThreadCb() {
            @Override public void ok(String name, String avatar, List<Comments.DmMsg> items) {
                if (!name.isEmpty() && peerName.isEmpty()) {
                    ((MaterialToolbar) findViewById(R.id.toolbar)).setTitle(name);
                    peerName = name;
                }
                if (!avatar.isEmpty() && peerAvatar.isEmpty()) {
                    peerAvatar = avatar;
                    paintAvatar();
                }
                adapter.set(items);
                Comments.cacheThread(uid, items);
                if (!items.isEmpty()) scrollEnd();
                status.setText(items.isEmpty() ? "还没有消息，先说点什么。" : "");
            }

            @Override public void fail(String message) {
                status.setText("读取失败：" + message);
            }

            @Override public void relation(boolean isFollowing, boolean followedBy, boolean isMutual,
                                           boolean isLimited, boolean canSend) {
                following = isFollowing;
                mutual = isMutual;
                limited = isLimited;
                canSendNow = canSend;
                paintRelation(canSend);
            }
        });
    }

    /** 顶部那条「互关才能继续」的提示：陌生人还有一条额度，或者已经用完。 */
    private void paintRelation(boolean canSend) {
        if (relationBar == null) return;
        if (mutual || !limited) {
            relationBar.setVisibility(View.GONE);
            setInputEnabled(true);
            return;
        }
        relationBar.setVisibility(View.VISIBLE);
        if (canSend) {
            relationBar.setText(following
                    ? "已关注 TA，但对方还没回关 · 陌生人间只能发一条消息"
                    : "你们还没互关 · 陌生人之间只能发一条消息，点这里关注 TA");
        } else {
            relationBar.setText(following
                    ? "已关注，等对方回关就能继续聊 · 点这里再看一眼"
                    : "陌生人额度已用完 · 点这里关注 TA，互关后不限条数");
        }
        setInputEnabled(canSend);
    }

    private void setInputEnabled(boolean on) {
        if (input != null) input.setEnabled(on);
        if (send != null) {
            send.setEnabled(on);
            send.setAlpha(on ? 1f : 0.45f);
        }
        if (input != null) input.setHint(on ? "说点什么…" : "互关后才能继续发消息");
    }

    /** 点提示条就关注对方；已关注则刷新关系。 */
    private void followPeer() {
        if (!Account.loggedIn()) {
            Toast.makeText(this, "请先登录", Toast.LENGTH_SHORT).show();
            return;
        }
        if (following) {
            load();
            Toast.makeText(this, "已关注，等对方回关", Toast.LENGTH_SHORT).show();
            return;
        }
        // 提示条立刻改成「已关注」，后台再确认；失败退回「点这里关注 TA」
        following = true;
        paintRelation(canSendNow);
        Comments.follow(uid, true, new Comments.DoneCb() {
            @Override public void ok() {
                following = true;
                paintRelation(canSendNow);
                Toast.makeText(DmChatActivity.this,
                        "已关注，对方回关后就能继续聊", Toast.LENGTH_SHORT).show();
            }

            @Override public void fail(String message) {
                following = false;
                paintRelation(canSendNow);
                Toast.makeText(DmChatActivity.this, "关注失败：" + message, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 顶栏左上的圆形头像，和评论区、会话列表保持一致。 */
    private void paintAvatar() {
        Bitmap bmp = Av.decode(peerAvatar);
        if (bmp == null) return;
        RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(getResources(), bmp);
        d.setCircular(true);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setLogo(d);
        if (toolbar.getLogo() != null) toolbar.getLogo().setBounds(0, 0, dp(30), dp(30));
    }

    private void doSend() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        if (!Account.loggedIn()) {
            Toast.makeText(this, "请先登录", Toast.LENGTH_SHORT).show();
            return;
        }
        send.setEnabled(false);
        final String body = text;
        // 先把气泡画上去，再等服务器回话：点发送就有反应，不用盯着输入框干等
        final Comments.DmMsg mine = new Comments.DmMsg();
        mine.content = body;
        mine.createdAt = System.currentTimeMillis();
        mine.mine = true;
        mine.pending = true;
        adapter.add(mine);
        list.scrollToPosition(adapter.getItemCount() - 1);
        input.setText("");
        status.setText("");

        Comments.sendDm(uid, body, new Comments.DoneCb() {
            @Override public void ok() {
                Comments.DmMsg m = new Comments.DmMsg();
                m.content = body;
                m.createdAt = System.currentTimeMillis();
                m.mine = true;
                adapter.replacePending(mine, m);
                Comments.cacheThread(uid, adapter.snapshot());
                send.setEnabled(true);
            }

            @Override public void fail(String message) {
                mine.pending = false;
                mine.failed = true;
                adapter.failPending(mine);
                send.setEnabled(true);
                if (message != null && (message.contains("互关") || message.contains("need_follow"))) {
                    status.setText("");
                    askFollow(message);
                    return;
                }
                status.setText("没发出去：" + message);
            }
        });
    }

    /** 陌生人只能发一条：第二条被后端拦下时，直接给一个关注入口。 */
    private void askFollow(String message) {
        setInputEnabled(false);
        relationBar.setVisibility(View.VISIBLE);
        relationBar.setText("点这里关注 TA · 互关之后不限条数");
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("还差一步")
                .setMessage(message + "\n\n关注 TA，等对方回关，就能一直聊下去。")
                .setPositiveButton("关注 TA", (d, w) -> followPeer())
                .setNegativeButton("知道了", null)
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode != REQ_IMG && requestCode != REQ_FILE) return;
        if (!Account.loggedIn()) {
            Toast.makeText(this, "请先登录", Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_IMG) {
            sendImage(uri);
        } else {
            sendFile(uri);
        }
    }

    /** 图片先等比缩到 1600px 内、再压 JPEG，手机拍的照片一般能进 600KB。 */
    private void sendImage(Uri uri) {
        status.setText("正在处理图片…");
        new Thread(() -> {
            try {
                String mime = getContentResolver().getType(uri);
                if (mime != null && mime.startsWith("image/gif")) {
                    byte[] gif = readAll(uri, MAX_BYTES);
                    if (gif.length > MAX_BYTES) {
                        runOnUiThread(() -> {
                            status.setText("");
                            Toast.makeText(this, "这张 GIF 太大了，换一张小的", Toast.LENGTH_LONG).show();
                        });
                        return;
                    }
                    String name = displayName(uri);
                    runOnUiThread(() -> sendMedia("image", name, gif.length,
                            "data:image/gif;base64," + android.util.Base64.encodeToString(gif, android.util.Base64.NO_WRAP)));
                    return;
                }
                byte[] out = compressImage(uri);
                if (out == null) {
                    runOnUiThread(() -> {
                        status.setText("");
                        Toast.makeText(this, "这张图片读不出来", Toast.LENGTH_SHORT).show();
                    });
                    return;
                }
                if (out.length > MAX_BYTES) {
                    // 压不下来就改走分片，别再拦着用户
                    String name = displayName(uri);
                    final byte[] payload = out;
                    runOnUiThread(() -> {
                        status.setText("");
                        uploadChunked("image", name, "image/jpeg", payload);
                    });
                    return;
                }
                String name = displayName(uri);
                runOnUiThread(() -> sendMedia("image", name, out.length,
                        "data:image/jpeg;base64," + android.util.Base64.encodeToString(out, android.util.Base64.NO_WRAP)));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("");
                    Toast.makeText(this, "读取失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }, "dm-image").start();
    }

    private void sendFile(Uri uri) {
        status.setText("正在读取文件…");
        new Thread(() -> {
            try {
                byte[] bytes = readAll(uri, MAX_FILE);
                if (bytes.length > MAX_FILE) {
                    runOnUiThread(() -> {
                        status.setText("");
                        Toast.makeText(this, "文件最大 8MB，再大就先压一压", Toast.LENGTH_LONG).show();
                    });
                    return;
                }
                String mime = getContentResolver().getType(uri);
                if (mime == null) mime = "application/octet-stream";
                String name = displayName(uri);
                final String fname = name;
                final String fmime = mime;
                final byte[] payload = bytes;
                runOnUiThread(() -> uploadChunked("file", fname, fmime, payload));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    status.setText("");
                    Toast.makeText(this, "读取失败：" + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }, "dm-read-file").start();
    }

    /** 分片上传：登记 → 逐片写 → 发一条带 fileId 的私信。 */
    private void uploadChunked(String kind, String name, String mime, byte[] bytes) {
        status.setText("正在发送…");
        new Thread(() -> {
            try {
                String fileId = Comments.dmFileBegin(uid, name, bytes.length, mime);
                int total = (bytes.length + CHUNK_BYTES - 1) / CHUNK_BYTES;
                for (int i = 0; i < total; i++) {
                    int off = i * CHUNK_BYTES;
                    int len = Math.min(CHUNK_BYTES, bytes.length - off);
                    String b64 = android.util.Base64.encodeToString(
                            java.util.Arrays.copyOfRange(bytes, off, off + len), android.util.Base64.NO_WRAP);
                    final int done = i + 1;
                    runOnUiThread(() -> status.setText("正在发送 " + done + "/" + total + "…"));
                    Comments.dmFileChunk(fileId, i, b64);
                }
                final String fid = fileId;
                final int size = bytes.length;
                runOnUiThread(() -> Comments.sendDmFileRef(uid, kind,
                        kind.equals("image") ? "[图片]" : "[文件] " + name,
                        name, size, fid, new Comments.DoneCb() {
                            @Override public void ok() {
                                status.setText("");
                                Comments.DmMsg m = new Comments.DmMsg();
                                m.kind = kind;
                                m.fileName = name;
                                m.fileSize = size;
                                m.fileId = fid;
                                m.mine = true;
                                m.createdAt = System.currentTimeMillis();
                                adapter.add(m);
                                list.scrollToPosition(adapter.getItemCount() - 1);
                            }

                            @Override public void fail(String message) {
                                status.setText("发送失败：" + message);
                            }
                        }));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("发送失败：" + e.getMessage()));
            }
        }, "dm-upload").start();
    }

    /** 等比缩放 + 逐档降清晰度，直到塞进单条消息的容量。 */
    private byte[] compressImage(Uri uri) throws Exception {
        BitmapFactory.Options probe = new BitmapFactory.Options();
        probe.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, probe);
        }
        int side = Math.max(probe.outWidth, probe.outHeight);
        if (side <= 0) return null;
        int sample = 1;
        while (side / sample > 2400) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            bmp = BitmapFactory.decodeStream(in, null, opts);
        }
        if (bmp == null) return null;
        int maxSide = Math.min(IMG_MAX_SIDE, Math.max(bmp.getWidth(), bmp.getHeight()));
        int[] tries = new int[]{maxSide, Math.min(1280, maxSide), Math.min(1024, maxSide), 800};
        int[] quality = new int[]{82, 78, 72, 64, 56};
        byte[] best = null;
        for (int target : tries) {
            Bitmap scaled = scaleTo(bmp, target);
            for (int q : quality) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, q, bo);
                byte[] data = bo.toByteArray();
                if (best == null || data.length < best.length) best = data;
                if (data.length <= MAX_BYTES - 20 * 1024) {
                    if (scaled != bmp) scaled.recycle();
                    bmp.recycle();
                    return data;
                }
            }
            if (scaled != bmp) scaled.recycle();
        }
        bmp.recycle();
        return best;
    }

    private Bitmap scaleTo(Bitmap src, int maxSide) {
        int w = src.getWidth(), h = src.getHeight();
        int longSide = Math.max(w, h);
        if (longSide <= maxSide) return src;
        float ratio = (float) maxSide / longSide;
        return Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * ratio)),
                Math.max(1, Math.round(h * ratio)), true);
    }

    /** 整份读进内存，超过 limit 就多读一个字节让调用方判断。 */
    private byte[] readAll(Uri uri, long limit) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new Exception("打不开这个文件");
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[32 * 1024];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > limit) return new byte[(int) limit + 1];
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        }
    }

    private byte[] readBytes(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            long total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > MAX_BYTES) return new byte[(int) (MAX_BYTES + 1)];
                bo.write(buf, 0, n);
            }
            return bo.toByteArray();
        }
    }

    private String displayName(Uri uri) {
        String name = "";
        try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception e) { /* 取不到就用默认名 */ }
        if (name == null || name.isEmpty()) name = "file";
        return name;
    }

    private void sendMedia(final String kind, final String name, final long size, final String dataUrl) {
        if (!Account.loggedIn()) {
            Toast.makeText(this, "请先登录", Toast.LENGTH_SHORT).show();
            return;
        }
        status.setText("正在发送…");
        Comments.sendDmMedia(uid, kind, kind.equals("image") ? "[图片]" : "[文件] " + name,
                name, size, dataUrl, new Comments.DoneCb() {
                    @Override public void ok() {
                        status.setText("");
                        Comments.DmMsg m = new Comments.DmMsg();
                        m.kind = kind;
                        m.fileName = name;
                        m.fileSize = size;
                        m.local = dataUrl;
                        m.mine = true;
                        m.createdAt = System.currentTimeMillis();
                        adapter.add(m);
                        list.scrollToPosition(adapter.getItemCount() - 1);
                    }

                    @Override public void fail(String message) {
                        status.setText("发送失败：" + message);
                    }
                });
    }

    private void sendLocation() {
        if (!Account.loggedIn()) {
            Toast.makeText(this, "请先登录", Toast.LENGTH_SHORT).show();
            return;
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOC);
            return;
        }
        Location loc = lastLocation();
        if (loc == null) {
            Toast.makeText(this, "还没拿到定位，到空旷处或打开 GPS 再试", Toast.LENGTH_LONG).show();
            return;
        }
        final double lat = loc.getLatitude();
        final double lng = loc.getLongitude();
        status.setText("正在获取地点名…");
        new Thread(() -> {
            String place = describePlace(lat, lng);
            runOnUiThread(() -> {
                status.setText("正在发送位置…");
                Comments.sendDmLocation(uid, lat, lng, place, new Comments.DoneCb() {
                    @Override public void ok() {
                        status.setText("");
                        Comments.DmMsg m = new Comments.DmMsg();
                        m.kind = "location";
                        m.content = "📍 " + place;
                        m.place = place;
                        m.lat = lat;
                        m.lng = lng;
                        m.mine = true;
                        m.createdAt = System.currentTimeMillis();
                        adapter.add(m);
                        list.scrollToPosition(adapter.getItemCount() - 1);
                    }

                    @Override public void fail(String message) {
                        status.setText("发送失败：" + message);
                    }
                });
            });
        }, "dm-geocode").start();
    }

    /** 反查中文地名：先用系统 Geocoder，不行再走一次在线逆地理。 */
    private String describePlace(double lat, double lng) {
        try {
            if (Geocoder.isPresent()) {
                Geocoder g = new Geocoder(this, Locale.CHINA);
                List<Address> list = g.getFromLocation(lat, lng, 1);
                if (list != null && !list.isEmpty()) {
                    Address a = list.get(0);
                    String text = buildAddress(a);
                    if (text != null && !text.isEmpty()) return text;
                }
            }
        } catch (Exception ignored) { /* 没有地理编码服务就换在线接口 */ }
        String online = reverseOnline(lat, lng);
        if (online != null && !online.isEmpty()) return online;
        return "我的位置";
    }

    private String buildAddress(Address a) {
        ArrayList<String> parts = new ArrayList<>();
        String[] fields = new String[]{
                a.getAdminArea(), a.getLocality(), a.getSubLocality(),
                a.getThoroughfare(), a.getSubThoroughfare()
        };
        for (String f : fields) {
            if (f != null && !f.trim().isEmpty() && !parts.contains(f.trim())) parts.add(f.trim());
        }
        if (parts.isEmpty()) {
            String fn = a.getFeatureName();
            if (fn != null && !fn.trim().isEmpty() && !"null".equals(fn)) return fn.trim();
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        return sb.toString();
    }

    private String reverseOnline(double lat, double lng) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL("https://nominatim.openstreetmap.org/reverse?format=jsonv2&accept-language=zh-CN&zoom=16&lat="
                    + lat + "&lon=" + lng);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestProperty("User-Agent", "ShengQingBlogApp/1.0");
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject j = new JSONObject(sb.toString());
            String name = j.optString("display_name", "");
            if (name.isEmpty()) return "";
            // 去掉末尾的国家和邮编，留下省市区街道
            String[] seg = name.split(",[ ]*");
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < Math.min(seg.length, 4); i++) {
                String t = seg[i].trim();
                if (t.equals("中国") || t.matches("\\d{5,6}")) continue;
                if (out.length() > 0) out.append(' ');
                out.append(t);
            }
            if (out.length() == 0) return name.length() > 40 ? name.substring(0, 40) : name;
            return out.length() > 60 ? out.substring(0, 60).toString() : out.toString();
        } catch (Exception e) {
            return "";
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_LOC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                sendLocation();
            } else {
                Toast.makeText(this, "没有定位权限，发不了位置", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private Location lastLocation() {
        try {
            LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm == null) return null;
            Location best = null;
            for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER}) {
                if (!lm.isProviderEnabled(p)) continue;
                Location l = lm.getLastKnownLocation(p);
                if (l == null) continue;
                if (best == null || l.getTime() > best.getTime()) best = l;
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }
}
