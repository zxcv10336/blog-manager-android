package io.github.zxcv10336.blogadmin;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 开机后把消息轮询重新排上，不用等用户打开 App。 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        Account.init(app);
        if (Account.loggedIn()) BgPoll.schedule(app);
    }
}
