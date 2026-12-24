package vn.cockpit.keyhook;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.util.Log;

/**
 * Tự mở app đã chọn lúc máy vừa lên, hoặc vừa thức dậy: xe đỗ một lúc thì đầu máy có thể chỉ ngủ chứ không tắt hẳn.
 *
 * Mỗi lần máy lên chỉ mở một lần. Người lái bấm nút trước thì thôi, khỏi giành màn hình.
 */
final class Startup {
    private static final String TAG = "AutoKey";
    /** Dấu "máy lên lần này đã mở app rồi": phần phím có chạy lại vẫn thấy, tắt máy thì tự mất. */
    private static final String DONE = "sys.autokey.da_mo";
    /** Phần phím bắt đầu chạy trễ hơn mức này là chạy lại giữa chừng (vừa cài đè chẳng hạn), không phải máy vừa lên. */
    private static final long BOOT_MS = 10 * 60_000;
    /** Ngủ ít hơn mức này thì coi như màn hình chỉ tắt rồi bật. */
    private static final long SLEEP_MS = 60_000;
    /** Chưa mở được (máy chưa lên hẳn, đang lùi, đang xem camera) thì chừng này sau xem lại. */
    private static final long CHECK_MS = 2_000;
    /** Màn hình chính vừa lên còn đang dựng: chờ thêm chừng này, mở sớm quá là bị nó đè. */
    private static final long CALM_MS = 3_000;
    /** Có bản mới tải sẵn thì chừng này sau mới cài: cài là phần phím tắt mất, phải mở xong app đã. */
    private static final long UPDATE_DELAY_MS = 10_000;
    /** Mở rồi thì chừng này sau nhìn lại, màn hình chính lên trễ đè mất thì mở lại một lần. */
    private static final long LOOK_BACK_MS = 5_000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Lượt đang chờ mở, null là không có. */
    private static volatile Turn turn;
    /** Từ lúc bật tới giờ máy đã ngủ tổng cộng bao lâu (ms), tính tới lần màn hình sáng gần nhất. */
    private static long slept;

    private Startup() {
    }

    /** Gọi một lần, lúc phần phím bắt đầu chạy. */
    static void watch(final Context app) {
        slept = sleptSoFar();
        app.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                long before = slept;
                slept = sleptSoFar();
                if (slept - before < SLEEP_MS) return;
                begin(app, "Máy thức dậy");
                MAIN.postDelayed(new Runnable() {
                    @Override public void run() { app.sendBroadcast(new Intent(app, WakeReceiver.class)); }
                }, UPDATE_DELAY_MS);
            }
        }, new IntentFilter(Intent.ACTION_SCREEN_ON));
        if (SystemClock.elapsedRealtime() < BOOT_MS && !done()) begin(app, "Máy lên");
    }

    /** Người lái vừa tự chọn thứ khác để xem. */
    static void cancel() {
        if (turn == null) return;
        turn = null;
        markDone();
    }

    private static long sleptSoFar() {
        return SystemClock.elapsedRealtime() - SystemClock.uptimeMillis();
    }

    private static void begin(Context app, String reason) {
        turn = new Turn(app, reason);
        MAIN.post(turn);
    }

    private static final class Turn implements Runnable {
        private final Context app;
        private final String reason;
        private boolean calm, waiting, opened;

        Turn(Context app, String reason) {
            this.app = app;
            this.reason = reason;
        }

        @Override public void run() {
            if (turn != this) return;
            long next = 0;
            try {
                next = step();
            } catch (Throwable t) {
                Log.w(TAG, "không tự mở được app", t);
            }
            if (next > 0) MAIN.postDelayed(this, next);
            else turn = null;
        }

        /** @return bao lâu nữa làm tiếp, 0 là xong */
        private long step() throws Exception {
            int user = KeyHook.currentUser();
            if (!KeyHook.booted() || !app.getSystemService(UserManager.class).isUserUnlocked(KeyHook.handle(user))
                    || Tasks.now().waitsForHome()) {
                return CHECK_MS;
            }
            if (!calm) {
                calm = true;
                return CALM_MS;
            }
            String action = Config.startApp(app);
            ComponentName name = action.startsWith(Config.APP_PREFIX) ? KeyHook.component(app, action, user) : null;
            if (name == null) {
                markDone();
                return 0;
            }
            if (!KeyHook.canStartApp() || KeyHook.cameraShown()) {
                if (!waiting) KeyHook.note(app, reason + " → chờ lùi xe hoặc tắt camera xong mới mở app", null);
                waiting = true;
                return CHECK_MS;
            }
            if (opened) {
                if (Tasks.now().showsHome()) KeyHook.open(app, name, user);
                return 0;
            }
            opened = true;
            markDone();
            KeyHook.note(app, reason, action);
            KeyHook.open(app, name, user);
            return LOOK_BACK_MS;
        }
    }

    private static boolean done() {
        try {
            return !"".equals(Class.forName("android.os.SystemProperties").getMethod("get", String.class)
                    .invoke(null, DONE));
        } catch (Exception e) {
            Log.w(TAG, "không đọc được dấu đã mở app", e);
            return false;
        }
    }

    private static void markDone() {
        try {
            Class.forName("android.os.SystemProperties").getMethod("set", String.class, String.class)
                    .invoke(null, DONE, "1");
        } catch (Exception e) {
            Log.w(TAG, "không ghi được dấu đã mở app", e);
        }
    }
}
