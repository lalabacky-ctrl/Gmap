package vn.cockpit.keyhook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;

/**
 * Tự gọi phần xử lý phím dậy, khỏi phải mở AutoKey:
 * lúc máy vừa lên (lỡ hệ thống xe không gọi), và lúc vừa cài đè (Android tắt nó khi cài).
 *
 * Cũng là lúc cài bản mới đã tải sẵn, và là chỗ Android báo cài được hay không.
 */
public class WakeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        Context app = context.getApplicationContext();
        boolean result = Update.RESULT.equals(intent.getAction());
        if (result && intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1) != PackageInstaller.STATUS_SUCCESS) {
            Update.refused(app, intent);
            return;
        }
        KeyHook.wake(context);
        boolean replaced = result || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction());
        Update.wake(app, !replaced);
    }
}
