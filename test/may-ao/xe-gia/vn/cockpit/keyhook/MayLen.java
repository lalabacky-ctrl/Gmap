package vn.cockpit.keyhook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Xe thật tự chạy AutoKeyServer lúc máy vừa lên. Giả lập thì không, nên bản giả lập tự gọi. */
public final class MayLen extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) KeyHook.wake(context);
    }
}
