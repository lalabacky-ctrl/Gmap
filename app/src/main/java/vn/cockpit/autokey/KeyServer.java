package vn.cockpit.autokey;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Gửi lệnh sang AutoKeyServer bản đã sửa (xem tools/autokeyserver). Việc đụng tới xe
 * (camera 360, chuyển nguồn nhạc, mở app) do AutoKeyServer làm bằng đúng mã có sẵn của nó.
 */
final class KeyServer {
    private static final String PACKAGE = "com.flyme.auto.keyserver";

    interface PingResult {
        void done(boolean connected);
    }

    private KeyServer() {}

    private static Intent command(Context c, String cmd) {
        Intent i = new Intent(c.getPackageName() + ".DO");
        i.setPackage(PACKAGE);
        i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        i.putExtra("cmd", cmd);
        return i;
    }

    /** Làm một việc đã gán cho nút {@code key}. */
    static void run(Context c, String key, String action) {
        Intent i;
        if (KeyMap.DEFAULT.equals(action)) {
            i = command(c, "default").putExtra("key", key);
        } else if (KeyMap.GO_HOME.equals(action)) {
            i = command(c, "default").putExtra("key", KeyMap.HOME);
        } else if (KeyMap.CAMERA_360.equals(action)) {
            i = command(c, "avm");
        } else if (action.startsWith(KeyMap.APP_PREFIX)) {
            i = command(c, "app").putExtra("component", action.substring(KeyMap.APP_PREFIX.length()));
        } else {
            return;
        }
        c.sendBroadcast(i);
    }

    /** Hỏi xem AutoKeyServer bản đã sửa có đang chạy không. */
    static void ping(Context c, final PingResult result) {
        c.sendOrderedBroadcast(command(c, "ping"), null, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                result.done(getResultCode() == 1);
            }
        }, null, Activity.RESULT_CANCELED, null, null);
    }
}
