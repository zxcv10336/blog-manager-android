package io.github.zxcv10336.blogadmin;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.view.View;
import android.widget.TextView;

import androidx.core.app.ActivityCompat;

import io.github.zxcv10336.blogadmin.ui.Av;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 语音通话页：来电时全屏弹出来，接听才开麦克风。
 * 振铃阶段只轮询后端，接通之后声音走 WebRTC 直连。
 */
public class CallActivity extends BaseActivity implements VoiceCall.Listener {

    private static final int REQ_MIC = 31;

    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_UID = "uid";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_AVATAR = "avatar";
    public static final String EXTRA_OFFER = "offer";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private boolean incoming;
    private String callId, uid, name, avatar, offer;

    private TextView status, timer, answer, hangup, mute, speaker;
    private Ringtone ringtone;
    private Vibrator vibrator;
    private boolean ended;
    private boolean recordSent;
    private int pendingAction = 0; // 1=接听 2=拨出

    /** 从私信页拨出去。 */
    public static void dial(Context ctx, String uid, String name, String avatar) {
        Intent i = new Intent(ctx, CallActivity.class);
        i.putExtra(EXTRA_MODE, "outgoing");
        i.putExtra(EXTRA_UID, uid);
        i.putExtra(EXTRA_NAME, name);
        i.putExtra(EXTRA_AVATAR, avatar);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    /** 来电：有人在拨给我。 */
    public static void incoming(Context ctx, Comments.CallInfo c) {
        ctx.startActivity(intentOf(ctx, c));
    }

    /** 来电页面要用到的 Intent：来电看守（CallService）发通知时也照这份拼。 */
    public static Intent intentOf(Context ctx, Comments.CallInfo c) {
        Intent i = new Intent(ctx, CallActivity.class);
        i.putExtra(EXTRA_MODE, "incoming");
        i.putExtra(EXTRA_ID, c.id);
        i.putExtra(EXTRA_UID, c.from);
        i.putExtra(EXTRA_NAME, c.fromName);
        i.putExtra(EXTRA_AVATAR, c.fromAvatar);
        i.putExtra(EXTRA_OFFER, c.offer);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent it = getIntent();
        incoming = !"outgoing".equals(it.getStringExtra(EXTRA_MODE));
        callId = it.getStringExtra(EXTRA_ID);
        uid = it.getStringExtra(EXTRA_UID);
        name = it.getStringExtra(EXTRA_NAME);
        avatar = it.getStringExtra(EXTRA_AVATAR);
        offer = it.getStringExtra(EXTRA_OFFER);

        if (!Account.loggedIn()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_call);

        TextView av = findViewById(R.id.call_avatar);
        Av.bindLarge(av, name == null ? "" : name, avatar == null ? "" : avatar);
        ((TextView) findViewById(R.id.call_name)).setText(
                name == null || name.isEmpty() ? "读者" : name);
        status = findViewById(R.id.call_status);
        timer = findViewById(R.id.call_timer);
        answer = findViewById(R.id.call_answer);
        hangup = findViewById(R.id.call_hangup);
        mute = findViewById(R.id.call_mute);
        speaker = findViewById(R.id.call_speaker);

        answer.setVisibility(incoming ? View.VISIBLE : View.GONE);
        hangup.setText(incoming ? "拒绝" : "挂断");
        mute.setVisibility(incoming ? View.GONE : View.VISIBLE);
        speaker.setVisibility(incoming ? View.GONE : View.VISIBLE);
        status.setText(incoming ? "邀请你语音通话" : "正在呼叫…");

        hangup.setOnClickListener(v -> {
            if (VoiceCall.busy()) {
                VoiceCall.get(this).hangup();
            } else if (incoming) {
                Comments.callDecline(callId);
                finishQuietly("已拒绝");
            } else {
                finish();
            }
        });

        answer.setOnClickListener(v -> {
            stopRing();
            CallService.reset();
            if (!micAllowed()) {
                pendingAction = 1;
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
                return;
            }
            acceptNow();
        });

        mute.setOnClickListener(v -> {
            VoiceCall vc = VoiceCall.get(this);
            vc.toggleMute();
            mute.setText(vc.muted() ? "取消静音" : "静音");
            mute.setTextColor(vc.muted() ? Skin.brand(this) : Skin.inkSoft(this));
        });

        speaker.setOnClickListener(v -> {
            VoiceCall vc = VoiceCall.get(this);
            vc.toggleSpeaker();
            speaker.setText(vc.speaker() ? "听筒" : "免提");
            speaker.setTextColor(vc.speaker() ? Skin.brand(this) : Skin.inkSoft(this));
        });

        if (incoming) {
            // 后台看守可能已经先响了，这里接手，别两边一起响
            CallService.silence();
            startRing();
            watchCallerHangup();
        } else {
            if (!micAllowed()) {
                pendingAction = 2;
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            } else {
                dialNow();
            }
        }
    }

    private boolean micAllowed() {
        return ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] grants) {
        super.onRequestPermissionsResult(code, perms, grants);
        if (code != REQ_MIC) return;
        boolean ok = grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED;
        if (!ok) {
            U.toast(this, "没有麦克风权限，打不了电话");
            finish();
            return;
        }
        if (pendingAction == 1) acceptNow();
        else if (pendingAction == 2) dialNow();
        pendingAction = 0;
    }

    private void dialNow() {
        VoiceCall.get(this).dial(this, uid, name, avatar, this);
    }

    private void acceptNow() {
        Comments.CallInfo in = new Comments.CallInfo();
        in.id = callId;
        in.from = uid;
        in.fromName = name;
        in.fromAvatar = avatar;
        in.offer = offer;
        VoiceCall.get(this).accept(this, in, this);
    }

    /** 我还在响铃，对方先挂了：别让铃声一直响到超时。 */
    private void watchCallerHangup() {
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (ended || !incoming || VoiceCall.busy() || isFinishing()) return;
                new Thread(() -> {
                    Comments.CallInfo st = null;
                    try {
                        st = Comments.callState(callId);
                    } catch (Exception ignored) {
                    }
                    final Comments.CallInfo f = st;
                    MAIN.post(() -> {
                        if (ended) return;
                        if (f == null || f.ended()) {
                            finishQuietly("对方已取消");
                        } else {
                            MAIN.postDelayed(this, 3000);
                        }
                    });
                }, "call-ring-check").start();
            }
        }, 3000);
    }

    private void startRing() {
        try {
            Uri u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            ringtone = RingtoneManager.getRingtone(this, u);
            if (ringtone != null) {
                if (android.os.Build.VERSION.SDK_INT >= 28) {
                    ringtone.setLooping(true);
                }
                ringtone.play();
                // Android 9 以下没有 setLooping：铃声响完一遍就静了，这里每 1.5 秒补一次，
                // 直到接听/挂断/45 秒超时把铃声停掉。
                if (android.os.Build.VERSION.SDK_INT < 28) loopRing();
            }
        } catch (Throwable ignored) {
        }
        try {
            vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vibrator != null) {
                vibrator.vibrate(new long[]{0, 700, 500}, 0);
            }
        } catch (Throwable ignored) {
        }
        // 铃声响 45 秒没人接就自动拒掉，别在后端留一通幽灵电话
        MAIN.postDelayed(() -> {
            if (!ended && incoming && !VoiceCall.busy()) {
                Comments.callDecline(callId);
                finishQuietly("无人接听");
            }
        }, 45000);
    }

    private final Runnable ringLoop = new Runnable() {
        @Override
        public void run() {
            if (ended || !incoming) return;
            try {
                if (ringtone != null && !ringtone.isPlaying()) ringtone.play();
            } catch (Throwable ignored) {
            }
            MAIN.postDelayed(this, 1500);
        }
    };

    private void loopRing() {
        MAIN.removeCallbacks(ringLoop);
        MAIN.postDelayed(ringLoop, 1500);
    }

    private void stopRing() {
        MAIN.removeCallbacks(ringLoop);
        try {
            if (ringtone != null && ringtone.isPlaying()) ringtone.stop();
        } catch (Throwable ignored) {
        }
        try {
            if (vibrator != null) vibrator.cancel();
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onStatus(String text) {
        if (ended) return;
        status.setText(text);
        if ("已接通".equals(text)) {
            stopRing();
            answer.setVisibility(View.GONE);
            hangup.setText("挂断");
            mute.setVisibility(View.VISIBLE);
            speaker.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onConnected(long at) {
        stopRing();
        final long start = at > 0 ? at : System.currentTimeMillis();
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (ended) return;
                long sec = Math.max(0, (System.currentTimeMillis() - start) / 1000);
                VoiceCall vc = VoiceCall.active();
                int[] c = vc == null ? new int[]{0, 0} : vc.audioCounts();
                String tail = (c[0] + c[1]) > 0
                        ? String.format(java.util.Locale.CHINA, "  ↑%d ↓%d", c[0], c[1]) : "";
                timer.setText(String.format(java.util.Locale.CHINA, "%02d:%02d", sec / 60, sec % 60) + tail);
                MAIN.postDelayed(this, 1000);
            }
        });
    }

    @Override
    public void onEnded(String reason) {
        finishQuietly(reason);
    }

    /** 通话结束留一条记录：只有主叫写，双方看到同一条，不至于重两遍。 */
    private void leaveCallRecord(String reason) {
        if (recordSent) return;
        recordSent = true;
        // 被叫不往服务端写（主叫写一条，双方看到同一条），但本地也要立刻显示
        VoiceCall vc = VoiceCall.active();
        // 以「这通 callId 曾经 live 过」为准：即便 cleanup/release 已经跑过，也不会把通了的记成未接通
        boolean wasConnected = VoiceCall.everLive(callId)
                || (vc != null && (vc.wasConnected() || vc.connected()));
        long at = VoiceCall.everLive(callId) ? VoiceCall.liveAt(callId)
                : (vc == null ? 0 : vc.connectedSince());
        if (at <= 0) at = System.currentTimeMillis();
        String text;
        if (wasConnected) {
            long sec = Math.max(0, (System.currentTimeMillis() - at) / 1000);
            text = String.format(java.util.Locale.CHINA, "语音通话 · %02d:%02d", sec / 60, sec % 60);
        } else if (reason != null && reason.contains("拒绝")) {
            text = "语音通话 · 已拒绝";
        } else if (reason != null && (reason.contains("未接") || reason.contains("取消"))) {
            text = "语音通话 · 未接通";
        } else {
            text = "语音通话 · 未接通";
        }
        if (!incoming) Comments.sendDmCall(uid, text);
        Comments.markLocalCall(uid, text);
    }

    private void finishQuietly(String reason) {
        if (ended) return;
        ended = true;
        CallService.reset();
        leaveCallRecord(reason);
        stopRing();
        status.setText(reason);
        MAIN.postDelayed(() -> {
            if (!isFinishing()) finish();
        }, 700);
    }

    @Override
    public void onBackPressed() {
        if (VoiceCall.busy()) {
            VoiceCall.get(this).hangup();
        } else if (incoming && !ended) {
            Comments.callDecline(callId);
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        stopRing();
        // 页面退出一定要把麦克风和播放收干净，否则状态栏一直显示麦克风在用
        VoiceCall vc = VoiceCall.active();
        if (vc != null) {
            if (VoiceCall.busy()) vc.hangup();
            else vc.release();
        }
        super.onDestroy();
    }
}
