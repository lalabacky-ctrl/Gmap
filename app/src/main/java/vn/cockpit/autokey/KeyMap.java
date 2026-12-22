package vn.cockpit.autokey;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

/** Cài đặt: mỗi nút vô lăng bấm 1 / 2 / 3 lần thì làm gì. */
final class KeyMap {
    static final String MODE = "mode";
    /** Nút GELLY: AutoKeyServer gọi là "home". */
    static final String HOME = "home";
    static final String[] KEYS = {MODE, HOME};
    static final int MAX_CLICKS = 3;

    static final String DEFAULT = "mac_dinh";
    static final String NONE = "khong";
    static final String CAMERA_360 = "cam360";
    static final String GO_HOME = "man_hinh_chinh";
    static final String APP_PREFIX = "app:";

    static final int[] WINDOWS = {300, 400, 500, 700};
    private static final String WINDOW = "phim_thoi_gian_cho";

    private KeyMap() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("cai_dat", Context.MODE_PRIVATE);
    }

    static boolean isKnown(String key) {
        return MODE.equals(key) || HOME.equals(key);
    }

    static String keyName(String key) {
        return MODE.equals(key) ? "Nút MODE" : "Nút GELLY";
    }

    static String get(Context c, String key, int clicks) {
        return sp(c).getString(pref(key, clicks), clicks == 1 ? DEFAULT : NONE);
    }

    static void set(Context c, String key, int clicks, String action) {
        sp(c).edit().putString(pref(key, clicks), action).apply();
    }

    private static String pref(String key, int clicks) {
        return "phim_" + key + "_" + clicks;
    }

    /**
     * App có giành nút này không. Chưa gán gì thì không, để xe xử lý y như bình thường.
     */
    static boolean claims(Context c, String key) {
        return !(DEFAULT.equals(get(c, key, 1)) && maxClicks(c, key) == 1);
    }

    /** Số lần bấm lớn nhất có gán việc. */
    static int maxClicks(Context c, String key) {
        for (int n = MAX_CLICKS; n > 1; n--) {
            if (!NONE.equals(get(c, key, n))) return n;
        }
        return 1;
    }

    static int window(Context c) {
        return sp(c).getInt(WINDOW, 400);
    }

    static void cycleWindow(Context c) {
        int cur = window(c);
        int idx = 0;
        for (int i = 0; i < WINDOWS.length; i++) if (WINDOWS[i] == cur) idx = i;
        sp(c).edit().putInt(WINDOW, WINDOWS[(idx + 1) % WINDOWS.length]).apply();
    }

    /** Tên hiển thị của một việc đã gán. */
    static String label(Context c, String action) {
        if (DEFAULT.equals(action)) return "Như xe (mặc định)";
        if (NONE.equals(action)) return "Không làm gì";
        if (CAMERA_360.equals(action)) return "Mở / tắt camera 360";
        if (GO_HOME.equals(action)) return "Về màn hình chính";
        if (action.startsWith(APP_PREFIX)) {
            ComponentName cn = ComponentName.unflattenFromString(action.substring(APP_PREFIX.length()));
            if (cn != null) {
                PackageManager pm = c.getPackageManager();
                try {
                    return "Mở " + pm.getActivityInfo(cn, 0).loadLabel(pm);
                } catch (PackageManager.NameNotFoundException e) {
                    return "Mở " + cn.getPackageName() + " (chưa cài)";
                }
            }
        }
        return action;
    }
}
