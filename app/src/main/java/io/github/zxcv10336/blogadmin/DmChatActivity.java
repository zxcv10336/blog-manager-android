package io.github.zxcv10336.blogadmin;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.media.MediaRecorder;
import android.graphics.BitmapFactory;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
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
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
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
import io.github.zxcv10336.blogadmin.ui.AppDialog;
import io.github.zxcv10336.blogadmin.ui.DmMsgAdapter;

/** 和某一位读者的私信对话：文字、表情、图片、文件、位置都能发。 */
public class DmChatActivity extends BaseActivity {


    private static final int REQ_IMG = 11;
    private static final int REQ_FILE = 12;
    private static final int REQ_LOC = 21;
    private static final int REQ_REC = 22;
    /** 一条语音最长 60 秒，到点自动发出去 */
    private static final int MAX_VOICE_MS = 60 * 1000;
    /** 短于这个长度的录音按「按错了」处理，不发 */
    private static final int MIN_VOICE_MS = 900;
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
    private ImageView voiceBtn;
    private TextView holdBtn;
    private boolean voiceMode = false;
    private MediaRecorder recorder;
    private File recFile;
    private long recStart;
    private boolean recCancel;
    private View recOverlay;
    private TextView recTip;
    private final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
    private Runnable recTick;
    private boolean mutual = false;
    private boolean following = false;
    private boolean canSendNow = true;
    private boolean limited = false;
    /** 待发送的引用：选好文章或说说之后，点发送时一起带上 */
    private Comments.DmMsg pendingRef;
    /** 群聊模式：gid 非空时这页就是群会话，uid 用不上 */
    private String gid = "";
    private boolean isGroup = false;
    private Comments.GroupInfo groupInfo;
    private View refBar;
    private TextView refBarTitle;

    public static void open(Context ctx, String uid, String name) {
        Intent i = new Intent(ctx, DmChatActivity.class);
        i.putExtra("uid", uid);
        i.putExtra("name", name);
        ctx.startActivity(i);
    }

    /** 打开一个群：同一个界面，换成群模式的收发。 */
    public static void openGroup(Context ctx, String gid, String name) {
        Intent i = new Intent(ctx, DmChatActivity.class);
        i.putExtra("gid", gid);
        i.putExtra("name", name);
        ctx.startActivity(i);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dm_chat);

        uid = getIntent().getStringExtra("uid");
        peerName = getIntent().getStringExtra("name");
        gid = getIntent().getStringExtra("gid");
        if (uid == null) uid = "";
        if (peerName == null) peerName = "";
        if (gid == null) gid = "";
        isGroup = !gid.isEmpty();

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setTitle(peerName.isEmpty() ? (isGroup ? "群聊" : "私信") : peerName);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.inflateMenu(R.menu.menu_dm_chat);
        if (isGroup) {
            android.view.MenuItem call = toolbar.getMenu().findItem(R.id.action_voice_call);
            if (call != null) call.setVisible(false);
            // 群里点标题看成员和设置
            toolbar.setOnClickListener(v -> showGroupSheet());
        }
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
        Press.tapShine(send);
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
        adapter.setShowFrom(isGroup);
        list.setAdapter(adapter);

        if (!isGroup) appendPendingCall();
        // 上次聊过的内容立刻铺上，同时后台再拉一次最新的；第一次打开才需要等网络。
        List<Comments.DmMsg> cached = Comments.cachedThread(isGroup ? gid : uid);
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
        refBar = findViewById(R.id.dc_refbar);
        refBarTitle = findViewById(R.id.dc_refbar_title);
        findViewById(R.id.dc_refbar_x).setOnClickListener(v -> clearRef());
        bindVoiceBar();
        relationBar.setOnClickListener(v -> followPeer());
        if (isGroup) relationBar.setVisibility(View.GONE);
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
        View refTool = findViewById(R.id.dc_tool_ref);
        Press.tap(refTool);
        refTool.setOnClickListener(v -> pickRef());
    }

    /* ---------------- 语音消息：按住说话，松手发出去 ---------------- */

    private void bindVoiceBar() {
        voiceBtn = findViewById(R.id.dc_voice);
        holdBtn = findViewById(R.id.dc_hold);
        Press.tap(voiceBtn);

        voiceBtn.setOnClickListener(v -> {
            voiceMode = !voiceMode;
            input.setVisibility(voiceMode ? View.GONE : View.VISIBLE);
            holdBtn.setVisibility(voiceMode ? View.VISIBLE : View.GONE);
            send.setVisibility(voiceMode ? View.GONE : View.VISIBLE);
            voiceBtn.setBackgroundResource(voiceMode ? R.drawable.bg_pill_brand : R.drawable.bg_glass_outline);
            voiceBtn.setColorFilter(getColor(voiceMode ? R.color.on_brand : R.color.ink_soft));
            voiceBtn.setContentDescription(voiceMode ? "切回键盘" : "切换语音输入");
            if (voiceMode) hideKeyboard();
            scrollEnd();
        });

        holdBtn.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startRecord();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (recorder != null) {
                        // 手指往上滑出按钮范围就是取消，和微信一样
                        recCancel = e.getY() < -dp(56);
                        if (recTip != null) recTip.setAlpha(recCancel ? 0.6f : 1f);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    finishRecord(!recCancel);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    finishRecord(false);
                    return true;
                default:
                    return false;
            }
        });
    }

    private void hideKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }

    private void startRecord() {
        if (!Account.loggedIn()) {
            U.toast(this, "登录后才能发语音");
            return;
        }
        if (!canSendNow) {
            U.toast(this, "对方还没关注你，互关之后才能继续发消息");
            return;
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.RECORD_AUDIO}, REQ_REC);
            U.toast(this, "给一次麦克风权限，就能按住说话了");
            return;
        }
        try {
            File dir = getCacheDir();
            recFile = new File(dir, "dm_voice_" + System.currentTimeMillis() + ".m4a");
            recorder = android.os.Build.VERSION.SDK_INT >= 31
                    ? new MediaRecorder(this) : new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(32000);
            recorder.setAudioSamplingRate(22050);
            recorder.setOutputFile(recFile.getAbsolutePath());
            recorder.prepare();
            recorder.start();
            recStart = System.currentTimeMillis();
            recCancel = false;
            showRecTip();
            startRecTick();
            holdBtn.setText("正在说话…");
        } catch (Exception e) {
            releaseRecorder();
            if (recFile != null && recFile.exists()) recFile.delete();
            recFile = null;
            hideRecTip();
            holdBtn.setText("按住 说话");
            U.toast(this, "录音没开起来：" + e.getMessage());
        }
    }

    private void finishRecord(boolean send) {
        stopRecTick();
        hideRecTip();
        holdBtn.setText("按住 说话");
        if (recorder == null) return;
        long ms = System.currentTimeMillis() - recStart;
        boolean stopOk = true;
        try {
            recorder.stop();
        } catch (Exception e) {
            stopOk = false;
        }
        releaseRecorder();
        final File f = recFile;
        recFile = null;
        if (f == null || !f.exists()) return;

        if (!send || !stopOk || ms < MIN_VOICE_MS) {
            f.delete();
            if (send && ms < MIN_VOICE_MS) U.toast(this, "说话太短，按住久一点点");
            return;
        }
        int sec = (int) Math.max(1, Math.round(ms / 1000.0));
        byte[] bytes;
        try {
            bytes = readAllBytes(f);
        } catch (Exception e) {
            bytes = null;
        }
        f.delete();
        if (bytes == null || bytes.length == 0) {
            U.toast(this, "没录到声音，再试一次");
            return;
        }
        // 后端 kind 只认 image/file/location/call，语音复用文件通道，用文件名带时长区分
        uploadChunked("file", "voice-" + sec + "s.m4a", "audio/mp4", bytes);
    }

    private void releaseRecorder() {
        if (recorder == null) return;
        try { recorder.reset(); } catch (Exception ignored) {}
        try { recorder.release(); } catch (Exception ignored) {}
        recorder = null;
    }

    private byte[] readAllBytes(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        }
    }

    private void startRecTick() {
        stopRecTick();
        recTick = new Runnable() {
            @Override public void run() {
                if (recorder == null) return;
                long ms = System.currentTimeMillis() - recStart;
                if (recTip != null) {
                    recTip.setText((recCancel ? "松开手指取消" : "松手发送 · 上滑取消")
                            + "\n" + (ms / 1000) + "″ / " + (MAX_VOICE_MS / 1000) + "″");
                }
                if (ms >= MAX_VOICE_MS) {
                    finishRecord(true);
                    return;
                }
                ui.postDelayed(this, 250);
            }
        };
        ui.post(recTick);
    }

    private void stopRecTick() {
        if (recTick != null) {
            ui.removeCallbacks(recTick);
            recTick = null;
        }
    }

    private void showRecTip() {
        if (recOverlay != null) return;
        FrameLayout root = findViewById(android.R.id.content);
        TextView t = new TextView(this);
        t.setText("松手发送 · 上滑取消\n0″ / " + (MAX_VOICE_MS / 1000) + "″");
        t.setTextSize(13f);
        t.setTextColor(getColor(R.color.on_brand));
        t.setGravity(Gravity.CENTER);
        t.setLineSpacing(dp(2), 1f);
        t.setBackgroundResource(R.drawable.bg_glass_btn_filled);
        int ph = dp(16), pv = dp(10);
        t.setPadding(ph, pv, ph, pv);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        lp.topMargin = dp(96);
        root.addView(t, lp);
        recOverlay = t;
        recTip = t;
    }

    private void hideRecTip() {
        if (recOverlay == null) return;
        View v = recOverlay;
        recOverlay = null;
        recTip = null;
        if (v.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) v.getParent()).removeView(v);
        }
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
        // 切走时正在录就停掉，别让麦克风一直占着
        if (recorder != null) finishRecord(false);
        // 切走前把当前这一屏存下来，下次进来直接铺
        if (adapter != null) Comments.cacheThread(uid, adapter.snapshot());
    }

    @Override
    protected void onDestroy() {
        stopRecTick();
        releaseRecorder();
        hideRecTip();
        io.github.zxcv10336.blogadmin.ui.DmMsgAdapter.stopPlayback();
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 通话结束回到会话时立刻补上那条记录，不用退出重进
        if (firstResume) firstResume = false;
        else {
            appendPendingCall();
            load();
        }
    }

    /** 刚挂断的通话记录先在本地显示一条，等服务端那条回来再撤掉，不用干等。 */
    private void appendPendingCall() {
        try {
            if (adapter == null) return;
            if (!uid.equals(Comments.pendingCallUid)) return;
            if (Comments.pendingCallAt <= 0) return;
            if (System.currentTimeMillis() - Comments.pendingCallAt > 5 * 60_000L) return;
            List<Comments.DmMsg> cur = adapter.snapshot();
            for (Comments.DmMsg m : cur) {
                if ("call".equals(m.kind) && m.content != null
                        && m.content.equals(Comments.pendingCallText)
                        && Math.abs(m.createdAt - Comments.pendingCallAt) < 5 * 60_000L) return;
            }
            Comments.DmMsg m = new Comments.DmMsg();
            m.kind = "call";
            m.content = Comments.pendingCallText;
            m.createdAt = Comments.pendingCallAt;
            cur.add(m);
            adapter.set(cur);
            list.post(this::scrollEnd);
        } catch (Throwable ignored) {
        }
    }

    /** 服务端那条到了就清掉占位标记，避免下一轮重复插。 */
    private void dropPendingIfOnServer(List<Comments.DmMsg> items) {
        if (items == null || Comments.pendingCallAt <= 0) return;
        if (!uid.equals(Comments.pendingCallUid)) return;
        for (Comments.DmMsg m : items) {
            if ("call".equals(m.kind) && m.content != null
                    && m.content.equals(Comments.pendingCallText)
                    && Math.abs(m.createdAt - Comments.pendingCallAt) < 5 * 60_000L) {
                Comments.clearLocalCall();
                return;
            }
        }
    }

    private void load() {
        if (isGroup) {
            loadGroup();
            return;
        }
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
                dropPendingIfOnServer(items);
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

    // ---------------- 引用文章 / 引用说说 ----------------

    /** 工具栏那个「引用」：先问引什么，再去挑具体一条。 */
    private void pickRef() {
        if (!Account.loggedIn()) {
            Toast.makeText(this, "登录后才能发引用", Toast.LENGTH_SHORT).show();
            return;
        }
        AppDialog.sheet(this, "引用什么", "跟着下一条消息一起发过去",
                new String[]{"引用文章", "引用说说"}, -1, index -> {
                    if (index == 0) pickArticle();
                    else pickMoment();
                });
    }

    private void pickArticle() {
        status.setText("正在读文章列表…");
        SiteFeed.load(this, new SiteFeed.Cb() {
            @Override public void ok(List<Post> posts, boolean fromCache) {
                status.setText("");
                if (posts == null || posts.isEmpty()) {
                    status.setText("站点没有可引用的文章");
                    return;
                }
                List<Post> sorted = new ArrayList<>(posts);
                sorted.sort((a, b) -> {
                    String da = a.date == null ? "" : a.date;
                    String db = b.date == null ? "" : b.date;
                    return db.compareTo(da);
                });
                int n = Math.min(sorted.size(), 30);
                String[] labels = new String[n];
                for (int i = 0; i < n; i++) {
                    Post p0 = sorted.get(i);
                    String d = p0.date == null || p0.date.length() < 10 ? "" : p0.date.substring(0, 10);
                    labels[i] = (p0.title == null || p0.title.isEmpty() ? p0.slug() : p0.title)
                            + (d.isEmpty() ? "" : "  ·  " + d);
                }
                final List<Post> shown = sorted.subList(0, n);
                AppDialog.sheet(DmChatActivity.this, "引用哪一篇", "发出去是一张长方形小预览", labels, -1, idx -> {
                    Post post = shown.get(idx);
                    Comments.DmMsg ref = new Comments.DmMsg();
                    ref.kind = "ref";
                    ref.refKind = "post";
                    ref.refId = articlePath(post);
                    ref.refUrl = articleUrl(post);
                    ref.refTitle = post.title == null || post.title.isEmpty() ? post.slug() : post.title;
                    ref.refSummary = clip(post.desc, 100);
                    ref.refAuthor = "升卿";
                    ref.refAt = dateMs(post.date);
                    ref.refCover = coverOf(post);
                    setRef(ref);
                });
            }

            @Override public void fail(String msg) {
                status.setText("读不到文章列表（" + msg + "）");
            }
        });
    }

    private void pickMoment() {
        status.setText("正在读说说…");
        Comments.momentList(0, new Comments.MomentListCb() {
            @Override public void ok(Comments.MomentPage page) {
                status.setText("");
                List<Comments.Moment> items = page == null ? null : page.items;
                if (items == null || items.isEmpty()) {
                    status.setText("还没有可引用的说说");
                    return;
                }
                int n = Math.min(items.size(), 30);
                String[] labels = new String[n];
                for (int i = 0; i < n; i++) {
                    Comments.Moment mo = items.get(i);
                    String head = clip(oneLine(mo.text), 26);
                    labels[i] = (mo.name.isEmpty() ? "" : mo.name + "：") + (head.isEmpty() ? "（图片）" : head);
                }
                final List<Comments.Moment> shown = items.subList(0, n);
                AppDialog.sheet(DmChatActivity.this, "引用哪条说说", "发出去是一张长方形小预览", labels, -1, idx -> {
                    Comments.Moment mo = shown.get(idx);
                    Comments.DmMsg ref = new Comments.DmMsg();
                    ref.kind = "ref";
                    ref.refKind = "moment";
                    ref.refId = mo.id;
                    ref.refUrl = Prefs.get(DmChatActivity.this).site() + "/moments/#" + mo.id;
                    ref.refTitle = clip(oneLine(mo.text), 40);
                    if (ref.refTitle.isEmpty()) ref.refTitle = "一条带图的说说";
                    ref.refSummary = clip(oneLine(mo.text), 140);
                    if (ref.refSummary.equals(ref.refTitle)) ref.refSummary = "";
                    ref.refAuthor = mo.name;
                    ref.refAt = mo.createdAt;
                    if (!mo.images.isEmpty()) ref.refCover = mo.images.get(0);
                    setRef(ref);
                });
            }

            @Override public void fail(String msg) {
                status.setText("读不到说说（" + msg + "）");
            }
        });
    }

    /** 选好了：贴在输入框上面，等用户点发送（可以顺手写一句话）。 */
    private void setRef(Comments.DmMsg ref) {
        pendingRef = ref;
        refBarTitle.setText(("moment".equals(ref.refKind) ? "说说 · " : "文章 · ") + ref.refTitle);
        refBar.setVisibility(View.VISIBLE);
        status.setText("");
        input.requestFocus();
        showKeyboard();
    }

    private void clearRef() {
        pendingRef = null;
        refBar.setVisibility(View.GONE);
    }

    private void showKeyboard() {
        try {
            InputMethodManager im = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        } catch (Exception ignored) {
        }
    }

    private String oneLine(String s) {
        if (s == null) return "";
        return s.replace('\n', ' ').replace('\r', ' ').trim();
    }

    /** 摘要截断：按字算，中文一个字一格。 */
    private String clip(String s, int max) {
        String t = oneLine(s);
        return t.length() <= max ? t : t.substring(0, max) + "…";
    }

    private String articlePath(Post p) {
        // atom 里已经算好的站内路径最可靠，优先用它
        if (p.path != null && p.path.startsWith("/")) return p.path;
        try {
            String u = p.url;
            if (u != null && u.startsWith("http")) {
                String path = new URL(u).getPath();
                return path == null || path.isEmpty() ? "/blog/" + p.slug() + "/" : path;
            }
            if (u != null && !u.isEmpty()) return u;
        } catch (Exception ignored) {
        }
        return "/blog/" + p.slug() + "/";
    }

    /** 正文里第一张可当封面的图，跳过头像、图标和 data 内联小图。 */
    private String firstImage(String html) {
        if (html == null || html.isEmpty()) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<img[^>]+src=[\"']([^\"']+)[\"']", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(html);
        while (m.find()) {
            String src = m.group(1);
            if (src.startsWith("data:") || src.endsWith(".svg") || src.contains("avatar")) continue;
            return src;
        }
        return "";
    }

    private String articleUrl(Post p) {
        try {
            if (p.url != null && p.url.startsWith("http")) return p.url;
        } catch (Exception ignored) {
        }
        return Prefs.get(this).site() + articlePath(p);
    }

    /** 文章封面：先取 front-matter 的 cover/banner，没有就从正文里捞第一张图。 */
    private String coverOf(Post p) {
        try {
            String c = p.doc == null ? "" : p.doc.str("cover");
            if (c == null || c.isEmpty()) c = p.doc == null ? "" : p.doc.str("banner");
            if (c == null || c.isEmpty()) c = firstImage(p.html);
            if (c == null || c.isEmpty()) return "";
            if (c.startsWith("http")) return c;
            if (c.startsWith("//")) return "https:" + c;
            return Prefs.get(this).site() + (c.startsWith("/") ? c : "/" + c);
        } catch (Exception e) {
            return "";
        }
    }

    private long dateMs(String date) {
        if (date == null || date.trim().isEmpty()) return 0L;
        String d = date.trim();
        String[] patterns = new String[]{"yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd"};
        for (String pat : patterns) {
            try {
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat(pat, Locale.CHINA);
                f.setLenient(true);
                java.util.Date dt = f.parse(d);
                if (dt != null) return dt.getTime();
            } catch (Exception ignored) {
            }
        }
        return 0L;
    }

    /** 真正把引用发出去：正文后面缀一段标记，卡片由各端自己解。 */
    private void sendRefNow(String text) {
        final Comments.DmMsg ref = pendingRef;
        if (ref == null) return;
        final String body = RefCodec.compose(text, ref);
        send.setEnabled(false);

        final Comments.DmMsg mine = new Comments.DmMsg();
        mine.kind = "text";
        mine.content = body;
        mine.createdAt = System.currentTimeMillis();
        mine.mine = true;
        mine.pending = true;
        adapter.add(mine);
        list.scrollToPosition(adapter.getItemCount() - 1);
        input.setText("");
        clearRef();
        status.setText("");

        sendText(body, new Comments.DoneCb() {
            @Override public void ok() {
                Comments.DmMsg real = new Comments.DmMsg();
                real.kind = "text";
                real.content = body;
                real.createdAt = mine.createdAt;
                real.mine = true;
                adapter.replacePending(mine, real);
                Comments.cacheThread(isGroup ? gid : uid, adapter.snapshot());
                send.setEnabled(true);
            }

            @Override public void fail(String message) {
                mine.pending = false;
                mine.failed = true;
                adapter.failPending(mine);
                send.setEnabled(true);
                // 没送出去就把引用还回去，省得重新挑一遍
                setRef(ref);
                if (!isGroup && message != null && (message.contains("互关") || message.contains("need_follow"))) {
                    status.setText("");
                    askFollow(message);
                    return;
                }
                status.setText("没发出去：" + message);
            }
        });
    }

    /** 私信与群聊共用的发送入口：群走 groupsend，人走 dmsend。 */
    private void sendText(String body, Comments.DoneCb cb) {
        if (isGroup) Comments.groupSend(gid, body, cb);
        else Comments.sendDm(uid, body, cb);
    }

    private String target() {
        return isGroup ? gid : uid;
    }

    private String myName() {
        Account.init(this);
        return Account.name();
    }

    private void doSend() {
        String text = input.getText().toString().trim();
        if (text.isEmpty() && pendingRef == null) return;
        if (!Account.loggedIn()) {
            Toast.makeText(this, "请先登录", Toast.LENGTH_SHORT).show();
            return;
        }
        if (pendingRef != null) {
            sendRefNow(text);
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

        sendText(body, new Comments.DoneCb() {
            @Override public void ok() {
                Comments.DmMsg m = new Comments.DmMsg();
                m.content = body;
                m.createdAt = System.currentTimeMillis();
                m.mine = true;
                m.fromName = isGroup ? myName() : "";
                adapter.replacePending(mine, m);
                Comments.cacheThread(isGroup ? gid : uid, adapter.snapshot());
                send.setEnabled(true);
            }

            @Override public void fail(String message) {
                mine.pending = false;
                mine.failed = true;
                adapter.failPending(mine);
                send.setEnabled(true);
                if (!isGroup && message != null && (message.contains("互关") || message.contains("need_follow"))) {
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
        if (resultCode != RESULT_OK) return;
        if (requestCode == REQ_PICK_MEMBERS) {
            if (data == null) return;
            ArrayList<String> uids = data.getStringArrayListExtra("uids");
            if (uids == null || uids.isEmpty()) return;
            Comments.groupAdd(gid, uids, new Comments.DoneCb() {
                @Override public void ok() {
                    U.toast(DmChatActivity.this, "已拉进群");
                    loadGroup();
                }

                @Override public void fail(String message) { U.toast(DmChatActivity.this, message); }
            });
            return;
        }
        if (data == null || data.getData() == null) return;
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
                String fileId = Comments.dmFileBegin(target(), name, bytes.length, mime);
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
                runOnUiThread(() -> sendFileRef(kind,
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
        sendMedia(kind, name, size, dataUrl, new Comments.DoneCb() {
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
                sendLoc(lat, lng, place, new Comments.DoneCb() {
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
        if (requestCode == REQ_REC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                U.toast(this, "可以了，按住麦克风说话");
            } else {
                U.toast(this, "没有麦克风权限，发不了语音");
            }
            return;
        }
        if (requestCode == REQ_LOC) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                sendLocation();
            } else {
                Toast.makeText(this, "没有定位权限，发不了位置", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private Location lastLocation() {
        // 没给定位权限时直接空手而归，别去碰 LocationManager 触发异常
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return null;
        }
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

    // ---------------- 群聊：列表之外的群侧逻辑 ----------------

    private static final int REQ_PICK_MEMBERS = 31;

    private void loadGroup() {
        if (adapter.getItemCount() == 0) status.setText("正在读取群消息…");
        Comments.groupThread(gid, new Comments.GroupThreadCb() {
            @Override public void ok(Comments.GroupInfo info, List<Comments.DmMsg> items) {
                groupInfo = info;
                if (!info.group.name.isEmpty()) {
                    peerName = info.group.name;
                    MaterialToolbar bar = findViewById(R.id.toolbar);
                    bar.setTitle(peerName);
                }
                adapter.set(items);
                dropPendingIfOnServer(items);
                if (!items.isEmpty()) scrollEnd();
                status.setText(items.isEmpty() ? "群里还没有消息，先说一句。" : "");
            }

            @Override public void fail(String message) {
                status.setText("读取失败：" + message);
            }
        });
    }

    private void sendMedia(String kind, String name, long size, String dataUrl, Comments.DoneCb cb) {
        String label = kind.equals("image") ? "[图片]" : "[文件] " + name;
        if (isGroup) Comments.groupSendMedia(gid, kind, label, name, size, dataUrl, cb);
        else Comments.sendDmMedia(uid, kind, label, name, size, dataUrl, cb);
    }

    private void sendFileRef(String kind, String content, String name, long size, String fileId,
                             Comments.DoneCb cb) {
        if (isGroup) Comments.groupSendFileRef(gid, kind, content, name, size, fileId, cb);
        else Comments.sendDmFileRef(uid, kind, content, name, size, fileId, cb);
    }

    private void sendLoc(double lat, double lng, String place, Comments.DoneCb cb) {
        if (isGroup) Comments.groupSendLocation(gid, lat, lng, place, cb);
        else Comments.sendDmLocation(uid, lat, lng, place, cb);
    }

    /** 点群名：成员、改名、拉人、退出或解散。 */
    private void showGroupSheet() {
        Comments.groupInfo(gid, new Comments.GroupInfoCb() {
            @Override public void ok(Comments.GroupInfo info) {
                groupInfo = info;
                String[] labels = info.group.isOwner
                        ? new String[]{"群成员（" + info.members.size() + "）", "修改群名", "拉人进群", "解散群聊"}
                        : new String[]{"群成员（" + info.members.size() + "）", "退出群聊"};
                AppDialog.sheet(DmChatActivity.this, info.group.name,
                        info.group.isOwner ? "你是群主" : "群成员 " + info.members.size() + " 人",
                        labels, info.group.isOwner ? 3 : 1, i -> {
                            if (i == 0) showMembers(info);
                            else if (i == 1 && info.group.isOwner) renameGroup(info);
                            else if (i == 1) quitGroup();
                            else if (i == 2) pickMoreMembers(info);
                            else if (i == 3) dissolveGroup(info);
                        });
            }

            @Override public void fail(String message) {
                U.toast(DmChatActivity.this, "读取群信息失败：" + message);
            }
        });
    }

    private void showMembers(Comments.GroupInfo info) {
        String[] names = new String[info.members.size()];
        for (int i = 0; i < info.members.size(); i++) {
            Comments.GroupMember m = info.members.get(i);
            names[i] = (m.name.isEmpty() ? "读者" : m.name) + (m.owner ? " · 群主" : "");
        }
        AppDialog.sheet(this, "群成员", "共 " + info.members.size() + " 人",
                names, -1, i -> {
                    Comments.GroupMember m = info.members.get(i);
                    if (!info.group.isOwner || m.owner || m.uid.equals(Account.uid())) return;
                    AppDialog.confirm(this, "移出群聊",
                            "把「" + (m.name.isEmpty() ? "读者" : m.name) + "」移出这个群？",
                            "移出", true, () -> Comments.groupKick(gid, m.uid, new Comments.DoneCb() {
                                @Override public void ok() { U.toast(DmChatActivity.this, "已移出"); }
                                @Override public void fail(String message) { U.toast(DmChatActivity.this, message); }
                            }));
                });
    }

    private void renameGroup(Comments.GroupInfo info) {
        AppDialog.prompt(this, "修改群名", "改完群里所有人都能看到", "群名",
                info.group.name, (d, text) -> Comments.groupRename(gid, text, new Comments.DoneCb() {
                    @Override public void ok() {
                        d.dismiss();
                        peerName = text;
                        ((MaterialToolbar) findViewById(R.id.toolbar)).setTitle(text);
                        Comments.cacheThread(gid, adapter.snapshot());
                    }

                    @Override public void fail(String message) { U.toast(DmChatActivity.this, message); }
                }));
    }

    private void pickMoreMembers(Comments.GroupInfo info) {
        ArrayList<String> skip = new ArrayList<>();
        for (Comments.GroupMember m : info.members) skip.add(m.uid);
        Intent i = new Intent(this, PickUsersActivity.class);
        i.putStringArrayListExtra("skip", skip);
        i.putExtra("title", "拉人进群");
        startActivityForResult(i, REQ_PICK_MEMBERS);
    }

    private void quitGroup() {
        AppDialog.confirm(this, "退出群聊", "退出后不再收到这个群的消息。", "退出", true,
                () -> Comments.groupQuit(gid, new Comments.DoneCb() {
                    @Override public void ok() { finish(); }
                    @Override public void fail(String message) { U.toast(DmChatActivity.this, message); }
                }));
    }

    private void dissolveGroup(Comments.GroupInfo info) {
        AppDialog.confirm(this, "解散群聊", "群和里面的消息都会删掉，不能恢复。", "解散", true,
                () -> Comments.groupDel(gid, new Comments.DoneCb() {
                    @Override public void ok() { finish(); }
                    @Override public void fail(String message) { U.toast(DmChatActivity.this, message); }
                }));
    }
}
