package vn.cockpit.keyhook;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Process;
import android.os.UserHandle;
import android.util.Log;

import com.flyme.auto.keyserver.handler.HomeKeyHandler;
import com.flyme.auto.keyserver.handler.ModeKeyHandler;
import com.flyme.auto.keyserver.manager.AVMManager;
import com.flyme.auto.keyserver.utils.BinderUtil;

/**
 * Phần thêm vào AutoKeyServer: chuyển phím MODE / GELLY sang app GMaps và làm hộ app
 * những việc cần quyền hệ thống.
 *
 * Mọi hàm đều bắt lỗi: AutoKeyServer giữ toàn bộ phím vô lăng nên không được phép sập.
 */
public final class KeyHook {
    private static final String TAG = "KeyHook";
    private static final String ACTION_KEY = "vn.cockpit.gmaps.HARD_KEY";
    /** Bản hệ thống đứng trước: nếu cài cả hai thì phím gửi cho bản đó. */
    private static final String[] APPS = {"vn.cockpit.gmaps.hethong", "vn.cockpit.gmaps"};

    private KeyHook() {
    }

    /**
     * Gửi phím sang app. Không app nào nhận thì {@code fallback} (cầu nối có sẵn) chạy việc mặc định.
     */
    public static void forward(Context context, String key, int state, BroadcastReceiver fallback) {
        Intent i = new Intent(ACTION_KEY);
        i.putExtra("key", key);
        i.putExtra("state", state);
        i.addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        try {
            i.setPackage(target(context));
            context.sendOrderedBroadcastAsUser(i, currentUser(), null, fallback, null, 0, null, null);
        } catch (Throwable t) {
            Log.w(TAG, "gửi phím cho người dùng hiện tại lỗi", t);
            context.sendOrderedBroadcast(i, null, fallback, null, 0, null, null);
        }
    }

    /** Gọi một lần lúc AutoKeyServer khởi động: chờ lệnh từ app. */
    public static void init(Context context) {
        for (String pkg : APPS) {
            try {
                register(context, pkg);
            } catch (Throwable t) {
                Log.w(TAG, "không đăng ký được cho " + pkg, t);
            }
        }
    }

    private static String target(Context context) {
        try {
            context.getPackageManager().getPackageInfo(APPS[0], 0);
            return APPS[0];
        } catch (PackageManager.NameNotFoundException e) {
            return APPS[1];
        }
    }

    private static void register(Context context, String pkg) {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                try {
                    String cmd = intent.getStringExtra("cmd");
                    Log.i(TAG, "lệnh " + cmd);
                    if ("ping".equals(cmd)) {
                        if (isOrderedBroadcast()) setResultCode(1);
                    } else if ("default".equals(cmd)) {
                        replayDefault(c, intent.getStringExtra("key"));
                    } else if ("avm".equals(cmd)) {
                        AVMManager.INSTANCE.controlAVM();
                    } else if ("app".equals(cmd)) {
                        launch(c, intent.getStringExtra("component"));
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "lỗi khi làm lệnh", t);
                }
            }
        };
        IntentFilter filter = new IntentFilter(pkg + ".DO");
        // Chỉ app có quyền này (cùng chữ ký với app khai báo quyền) mới gửi lệnh được.
        String permission = pkg + ".permission.KEY_CMD";
        try {
            // Nhận lệnh từ mọi người dùng (hàm ẩn của Android, app ký khóa platform gọi được).
            UserHandle all = (UserHandle) UserHandle.class.getField("ALL").get(null);
            Context.class.getMethod("registerReceiverAsUser", BroadcastReceiver.class, UserHandle.class,
                    IntentFilter.class, String.class, Handler.class)
                    .invoke(context, receiver, all, filter, permission, null);
        } catch (Exception e) {
            Log.w(TAG, "registerReceiverAsUser không dùng được", e);
            context.registerReceiver(receiver, filter, permission, null);
        }
    }

    /** Chạy lại đúng việc mặc định của nút bằng mã gốc của AutoKeyServer. */
    private static void replayDefault(Context context, String key) {
        if ("mode".equals(key)) {
            ModeKeyHandler handler = new ModeKeyHandler();
            handler.onDisposeDefault(context, 1); // nhấn
            handler.onDisposeDefault(context, 2); // nhả ngay = bấm ngắn
        } else if ("home".equals(key)) {
            new HomeKeyHandler().onDisposeDefault(context, 1);
        }
    }

    private static void launch(Context context, String component) throws Exception {
        ComponentName name = component == null ? null : ComponentName.unflattenFromString(component);
        if (name == null || !canStartApp()) return;
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        i.setComponent(name);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        try {
            Context.class.getMethod("startActivityAsUser", Intent.class, UserHandle.class)
                    .invoke(context, i, currentUser());
        } catch (NoSuchMethodException e) {
            context.startActivity(i);
        }
    }

    /** Giống xe: đang số lùi mà camera 360 toàn màn hình thì không mở gì đè lên. */
    private static boolean canStartApp() {
        try {
            return BinderUtil.Companion.enableStartAPP();
        } catch (Throwable t) {
            Log.w(TAG, "không hỏi được trạng thái số lùi", t);
            return true;
        }
    }

    /** Người dùng đang ngồi trước màn hình (đầu máy ô tô có thể khác người dùng 0). */
    private static UserHandle currentUser() {
        try {
            int id = (Integer) ActivityManager.class.getMethod("getCurrentUser").invoke(null);
            return UserHandle.getUserHandleForUid(id * 100000);
        } catch (Exception e) {
            return Process.myUserHandle();
        }
    }
}
