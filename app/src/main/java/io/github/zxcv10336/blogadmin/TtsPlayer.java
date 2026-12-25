package io.github.zxcv10336.blogadmin;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 系统 TTS 的一层薄封装：长文按段排队朗读、可停可续、语速可调。
 * 只依赖系统语音引擎，不联网、不占包体，没装中文语音时自己退场。
 */
public final class TtsPlayer {

    public static final int IDLE = 0;
    public static final int SPEAKING = 1;

    public interface Cb {
        /** idx 是正在读第几段（从 0 开始），total 是总段数。 */
        void onProgress(int idx, int total);

        void onFinish();

        void onUnavailable(String why);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int MAX_CHUNK = 320;

    private TextToSpeech tts;
    private boolean ready;
    private boolean chinese;
    private float rate = 1f;
    private List<String> queue = new ArrayList<>();
    private int idx;
    private Cb cb;
    private boolean wantPlay;

    /** 初始化引擎；可用时回调里直接开读。 */
    public void start(Context ctx, Cb cb, List<String> chunks, float rate) {
        this.cb = cb;
        this.queue = chunks == null ? new ArrayList<>() : new ArrayList<>(chunks);
        this.rate = rate <= 0 ? 1f : rate;
        this.idx = 0;
        this.wantPlay = true;
        if (queue.isEmpty()) {
            if (cb != null) cb.onUnavailable("这篇没有可朗读的正文");
            return;
        }
        if (tts != null && ready) {
            begin();
            return;
        }
        tts = new TextToSpeech(ctx.getApplicationContext(), status -> MAIN.post(() -> {
            if (status != TextToSpeech.SUCCESS || tts == null) {
                if (cb != null) cb.onUnavailable("系统没有可用的语音引擎");
                release();
                return;
            }
            int r = tts.setLanguage(Locale.CHINA);
            chinese = r != TextToSpeech.LANG_MISSING_DATA
                    && r != TextToSpeech.LANG_NOT_SUPPORTED;
            if (!chinese) {
                if (cb != null) cb.onUnavailable("系统语音引擎不支持中文，去系统设置装一个中文语音包");
                release();
                return;
            }
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { }

                @Override public void onDone(String utteranceId) {
                    MAIN.post(() -> {
                        if (!wantPlay) return;
                        idx++;
                        if (idx >= queue.size()) {
                            idx = queue.size() - 1;
                            wantPlay = false;
                            if (cb != null) cb.onFinish();
                            return;
                        }
                        if (cb != null) cb.onProgress(idx, queue.size());
                        speakOne();
                    });
                }

                @Override public void onError(String utteranceId) {
                    MAIN.post(() -> {
                        if (cb != null) cb.onUnavailable("朗读中断，可能是语音引擎被系统回收");
                    });
                }
            });
            ready = true;
            if (wantPlay) begin();
        }), "tts-init");
    }

    private void begin() {
        if (tts == null) return;
        tts.setSpeechRate(rate);
        if (cb != null) cb.onProgress(idx, queue.size());
        speakOne();
    }

    private void speakOne() {
        if (tts == null || idx >= queue.size()) return;
        Bundle p = new Bundle();
        tts.speak(queue.get(idx), TextToSpeech.QUEUE_FLUSH, p, "c" + idx);
    }

    public void setRate(float rate) {
        this.rate = rate <= 0 ? 1f : rate;
        if (tts != null && ready) tts.setSpeechRate(this.rate);
    }

    public float rate() {
        return rate;
    }

    /** 停：连同队列一起清掉。 */
    public void stop() {
        wantPlay = false;
        if (tts != null) {
            try {
                tts.stop();
            } catch (Throwable ignored) {
            }
        }
    }

    public void release() {
        wantPlay = false;
        ready = false;
        if (tts != null) {
            try {
                tts.stop();
                tts.shutdown();
            } catch (Throwable ignored) {
            }
            tts = null;
        }
    }

    /**
     * 把 Markdown 正文切成适合 TTS 的段落：去标记、去代码块、按句号断，单段不超过 320 字。
     * 朗读只需要「人话」，标题符号、链接地址、表格线这些念出来都是噪音。
     */
    public static List<String> chunks(String md) {
        List<String> out = new ArrayList<>();
        if (md == null || md.isEmpty()) return out;
        String text = md
                .replaceAll("(?s)```[\\s\\S]*?```", " ")
                .replaceAll("(?s)<!--[\\s\\S]*?-->", " ")
                .replaceAll("!\\[[^\\]]*]\\([^)]*\\)", " ")
                .replaceAll("\\[([^\\]]*)]\\([^)]*\\)", "$1")
                .replaceAll("(?m)^\\s{0,3}#{1,6}\\s*", "")
                .replaceAll("(?m)^\\s*>\\s?", "")
                .replaceAll("(?m)^\\s*[-*+]\\s+", "")
                .replaceAll("(?m)^\\s*\\d+[.)]\\s+", "")
                .replaceAll("(?m)^\\s*\\|.*\\|\\s*$", " ")
                .replaceAll("(?m)^\\s*[-: ]{3,}\\s*$", " ")
                .replaceAll("[*_`~]{1,3}", "")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{2,}", "\n");
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty()) continue;
            // 一整行太长就按句号/问号/感叹号再切，避免单次合成卡住
            while (line.length() > MAX_CHUNK) {
                int cut = -1;
                for (int i = MAX_CHUNK; i > MAX_CHUNK / 2; i--) {
                    char c = line.charAt(i - 1);
                    if (c == '。' || c == '！' || c == '？' || c == '；' || c == '.' || c == '!' || c == '?') {
                        cut = i;
                        break;
                    }
                }
                if (cut < 0) cut = MAX_CHUNK;
                out.add(line.substring(0, cut).trim());
                line = line.substring(cut).trim();
            }
            if (!line.isEmpty()) out.add(line);
        }
        return out;
    }
}
