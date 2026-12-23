package vn.cockpit.keyhook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Tự gọi phần xử lý phím dậy, khỏi phải mở AutoKey:
 * lúc máy vừa lên (lỡ hệ thống xe không gọi), và lúc vừa cài đè (Android tắt nó khi cài).
 */
public class WakeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        KeyHook.wake(context);
    }
}
