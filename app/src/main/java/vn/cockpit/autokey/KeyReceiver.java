package vn.cockpit.autokey;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import java.util.HashMap;
import java.util.Map;

/**
 * Nhận phím vô lăng do AutoKeyServer chuyển sang.
 * Trả mã kết quả khác 0 = app nhận nút này, xe không làm việc mặc định nữa.
 */
public class KeyReceiver extends BroadcastReceiver {
    private static final String ACTION = "vn.cockpit.autokey.HARD_KEY";
    private static final int PRESS = 1;
    private static final int RELEASE = 2;

    /** Phím gần nhất nhận được, để hiện trên màn hình cài đặt. */
    static volatile String sLast = "";

    private static final Map<String, ClickCounter> COUNTERS = new HashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ClickCounter.Timer TIMER = new ClickCounter.Timer() {
        @Override public void post(Runnable r, long delayMs) {
            MAIN.postDelayed(r, delayMs);
        }

        @Override public void cancel(Runnable r) {
            MAIN.removeCallbacks(r);
        }
    };

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!ACTION.equals(intent.getAction())) return;
        String key = intent.getStringExtra("key");
        int state = intent.getIntExtra("state", 0);
        if (key == null || !KeyMap.isKnown(key)) return;

        boolean claimed = KeyMap.claims(context, key);
        sLast = KeyMap.keyName(key) + (state == PRESS ? " nhấn" : state == RELEASE ? " nhả" : " (" + state + ")")
                + (claimed ? "" : " — để xe xử lý");
        AppLog.i("PHÍM: " + key + " trạng thái " + state + (claimed ? "" : " (để xe xử lý)"));
        if (!claimed) return;
        if (isOrderedBroadcast()) setResultCode(1);

        ClickCounter counter = counter(context.getApplicationContext(), key);
        if (state == PRESS) counter.press(KeyMap.maxClicks(context, key), KeyMap.window(context));
        else if (state == RELEASE) counter.release(KeyMap.window(context));
    }

    private static ClickCounter counter(final Context app, final String key) {
        ClickCounter c = COUNTERS.get(key);
        if (c == null) {
            c = new ClickCounter(TIMER, new ClickCounter.Listener() {
                @Override public void onClicks(int count) {
                    String action = KeyMap.get(app, key, count);
                    AppLog.i("PHÍM: " + key + " bấm " + count + " lần → " + action);
                    KeyServer.run(app, key, action);
                }
            });
            COUNTERS.put(key, c);
        }
        return c;
    }
}
