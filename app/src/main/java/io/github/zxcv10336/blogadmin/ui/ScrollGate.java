package io.github.zxcv10336.blogadmin.ui;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

/**
 * 滚动闸门：列表在滑（尤其是惯性滑行）时不发新的图片请求，停下来再补。
 *
 * 滑过去的那些图用户根本看不清，发了只是抢带宽、抢解码线程，表现就是「越滑越沉」。
 * 多个列表可能同时在屏幕上（首页四个 Tab），所以用一个计数，最后一个停下来的负责恢复。
 */
public final class ScrollGate {

    /** 正在滑的列表个数。0 才放开图片请求。 */
    private static int active = 0;

    private ScrollGate() {}

    public static void attach(RecyclerView rv) {
        if (rv == null) return;
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private boolean mine = false;

            @Override public void onScrollStateChanged(@NonNull RecyclerView v, int state) {
                boolean now = state != RecyclerView.SCROLL_STATE_IDLE;
                if (now == mine) return;
                mine = now;
                synchronized (ScrollGate.class) {
                    active += now ? 1 : -1;
                    if (active < 0) active = 0;
                    Pics.setScrolling(active > 0);
                }
            }
        });
    }
}
