package vn.cockpit.keyhook;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Cài đè xong thì Android tắt phần xử lý phím. Nhận tin "vừa cài đè" là gọi nó dậy, khỏi khởi động lại đầu máy. */
public class UpdateReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        KeyHook.wake(context);
    }
}
