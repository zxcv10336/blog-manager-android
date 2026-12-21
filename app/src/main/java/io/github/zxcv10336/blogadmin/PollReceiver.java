package io.github.zxcv10336.blogadmin;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 系统闹钟叫醒：查一次消息，然后排下一次。 */
public class PollReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        final PendingResult result = goAsync();
        new Thread(() -> {
            try {
                Account.init(app);
                BgPoll.runOnce(app);
            } catch (Throwable ignored) {
            } finally {
                try {
                    BgPoll.schedule(app);
                } catch (Throwable ignored) {
                }
                result.finish();
            }
        }, "bg-poll").start();
    }
}
