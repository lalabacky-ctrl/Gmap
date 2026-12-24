package vn.cockpit.keyhook;

import android.app.ActivityManager;
import android.content.ContentProviderClient;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.os.Process;
import android.util.Log;

import java.util.Collection;

/**
 * Nạp sẵn app đã gán ở phía sau, để lần đầu bấm nút khỏi phải chờ app nạp từ đầu.
 *
 * Chỉ hỏi tới một ContentProvider của app là Android tự cho app chạy, không mở màn hình nào.
 * Không giữ app lại: máy cần bộ nhớ thì vẫn dọn nó như các app khác.
 */
final class Preloader {
    private static final String TAG = "AutoKey";

    private Preloader() {
    }

    /** @param user các app này hiện ra cho người dùng nào */
    static void start(final Context user, final Collection<String> actions) {
        if (actions.isEmpty()) return;
        new Thread("autokey-nap-san") {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                for (String action : actions) {
                    try {
                        load(user, action);
                    } catch (Throwable t) {
                        Log.w(TAG, "không nạp sẵn được " + action, t);
                    }
                }
            }
        }.start();
    }

    private static void load(Context user, String action) throws PackageManager.NameNotFoundException {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        user.getSystemService(ActivityManager.class).getMemoryInfo(memory);
        if (memory.lowMemory) return;
        PackageManager pm = user.getPackageManager();
        ActivityInfo entry = Config.entry(pm, action);
        // Đã gỡ, chưa mở lần nào hoặc bị buộc dừng thì để yên.
        if (entry == null || (entry.applicationInfo.flags & ApplicationInfo.FLAG_STOPPED) != 0) return;
        ProviderInfo[] providers = pm.getPackageInfo(entry.packageName,
                PackageManager.GET_PROVIDERS | Config.ANY_APP).providers;
        if (providers == null) return;
        for (ProviderInfo p : providers) {
            if (p.authority == null || p.multiprocess || !entry.processName.equals(p.processName)) continue;
            // Phải là loại "unstable": loại thường thì app kia sập là Android tắt luôn phần xử lý phím.
            ContentProviderClient client = user.getContentResolver()
                    .acquireUnstableContentProviderClient(p.authority.split(";")[0]);
            if (client != null) client.close();
            Log.i(TAG, "nạp sẵn " + entry.packageName + (client == null ? ": không được" : ""));
            return;
        }
    }
}
