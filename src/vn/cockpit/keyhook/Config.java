package vn.cockpit.keyhook;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.provider.Settings;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Cài đặt: mỗi nút vô lăng bấm 1 / 2 / 3 lần hoặc giữ thì làm gì, lúc máy lên thì mở app nào.
 *
 * Lưu trong Settings.Global vì màn hình cài đặt chạy ở tiến trình khác (có thể khác người dùng)
 * với phần xử lý phím, mà Settings.Global thì chung cho cả máy.
 */
final class Config {
    static final String MODE = "mode";
    /** Nút GELLY: AutoKeyServer gọi là "home". */
    static final String HOME = "home";
    /** Nút trò chuyện (hình người nói): xe dùng để gọi trợ lý. */
    static final String VOICE = "voice";
    /** Các nút gán được. */
    static final String[] ASSIGNABLE = {HOME, MODE, VOICE};
    /** Cụm nút nhạc: không gán được, chỉ để ghi nhật ký và nháy trên hình vô lăng. */
    static final String NEXT = "next", PREVIOUS = "previous", PLAY = "play";
    static final String[] KEYS = {MODE, HOME, VOICE, NEXT, PREVIOUS, PLAY};
    static final int MAX_CLICKS = 3;
    /** Ô "giữ nút", đứng chung hàng với các ô bấm 1, 2, 3 lần. */
    static final int HOLD = 0;
    static final int[] SLOTS = {1, 2, MAX_CLICKS, HOLD};

    static final String DEFAULT = "mac_dinh";
    static final String NONE = "khong";
    static final String CAMERA_360 = "cam360";
    static final String GO_HOME = "man_hinh_chinh";
    /** Về app xem ngay trước app đang hiện. */
    static final String LAST_APP = "app_truoc";
    static final String APP_PREFIX = "app:";
    /** Trong nhật ký: app nhận lệnh của nút nhạc. */
    static final String PLAYER_PREFIX = "phat:";
    /** Trong nhật ký: quay về app này. */
    static final String BACK_PREFIX = "ve:";

    /** Nhịp bấm: chờ lần bấm kế tiếp bao lâu (ms) và tên gọi. */
    static final int[] WINDOWS = {200, 300, 400, 500, 700};
    private static final String[] WINDOW_NAMES = {"Rất nhanh", "Nhanh", "Vừa", "Chậm", "Rất chậm"};
    /** Android cũng chờ chừng này khi đếm số lần bấm phím cứng. */
    private static final int DEFAULT_WINDOW = 300;
    private static final String WINDOW = "autokey_thoi_gian_cho";
    private static final String START_APP = "autokey_khoi_dong";
    private static final String AUTO_UPDATE = "autokey_tu_cap_nhat";
    private static final String LOG = "autokey_nhat_ky";
    private static final int LOG_LINES = 40;
    private static final String STARTED = "Bắt đầu chạy";
    /** Dòng thô: nút nhấn xuống, nhả ra, đang giữ, hay lúc bắt đầu chạy. Kết quả của lần bấm nằm ở dòng khác. */
    private static final Pattern RAW = Pattern.compile(
            "[^→]*( nhấn| nhả( — .*)?| \\(\\d+\\)( — .*)?| " + STARTED + ".*)");
    /** Lúc máy vừa lên, app chưa mở được cũng phải tìm ra, kẻo hiện tên gói thay cho tên app. */
    static final int ANY_APP = PackageManager.MATCH_DIRECT_BOOT_AWARE | PackageManager.MATCH_DIRECT_BOOT_UNAWARE;

    private Config() {}

    static String keyName(String key) {
        switch (key) {
            case MODE: return "Nút MODE";
            case HOME: return "Nút GELLY";
            case VOICE: return "Nút trò chuyện";
            case NEXT: return "Nút bài kế";
            case PREVIOUS: return "Nút bài trước";
            default: return "Nút dừng / phát";
        }
    }

    /** Việc xe vẫn làm khi bấm nút này. */
    static String factoryJob(String key) {
        return MODE.equals(key) ? "Đổi nguồn nhạc" : VOICE.equals(key) ? "Gọi trợ lý xe" : "Về màn hình chính";
    }

    static String get(Context c, String key, int clicks) {
        String v = Settings.Global.getString(c.getContentResolver(), name(key, clicks));
        if (v == null) return clicks == 1 ? DEFAULT : NONE;
        return v;
    }

    static void set(Context c, String key, int clicks, String action) {
        Settings.Global.putString(c.getContentResolver(), name(key, clicks), action);
    }

    private static String name(String key, int clicks) {
        return "autokey_" + key + "_" + (clicks == HOLD ? "giu" : clicks);
    }

    /**
     * Có giành nút này không. Chưa gán gì thì không, để xe xử lý y như bình thường.
     */
    static boolean claims(Context c, String key) {
        return !DEFAULT.equals(get(c, key, 1)) || maxClicks(c, key) > 1 || holds(c, key);
    }

    /** Số lần bấm lớn nhất có gán việc. */
    static int maxClicks(Context c, String key) {
        for (int n = MAX_CLICKS; n > 1; n--) {
            if (!NONE.equals(get(c, key, n))) return n;
        }
        return 1;
    }

    /** Có gán việc cho "giữ nút" không. */
    static boolean holds(Context c, String key) {
        return !NONE.equals(get(c, key, HOLD));
    }

    /** App tự mở lúc máy lên, hoặc NONE. */
    static String startApp(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), START_APP);
        return v == null ? NONE : v;
    }

    static void setStartApp(Context c, String action) {
        Settings.Global.putString(c.getContentResolver(), START_APP, action);
    }

    /** Có bản mới thì tự tải, tự cài. Mặc định là có. */
    static boolean autoUpdate(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), AUTO_UPDATE, 1) != 0;
    }

    static void setAutoUpdate(Context c, boolean on) {
        Settings.Global.putInt(c.getContentResolver(), AUTO_UPDATE, on ? 1 : 0);
    }

    /** Bản AutoKey đang cài trên máy. */
    static int version(Context c) {
        return installed(c).versionCode;
    }

    static PackageInfo installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e); // chính mình đang chạy đây
        }
    }

    static int window(Context c) {
        return Settings.Global.getInt(c.getContentResolver(), WINDOW, DEFAULT_WINDOW);
    }

    static void setWindow(Context c, int ms) {
        Settings.Global.putInt(c.getContentResolver(), WINDOW, ms);
    }

    static String windowName(int ms) {
        int i = WINDOWS.length - 1;
        while (i > 0 && ms < WINDOWS[i]) i--;
        return WINDOW_NAMES[i];
    }

    /**
     * Đọc sẵn các ô đã gán, gọi sau mỗi lần ghi nhật ký. Android nhớ giúp các giá trị đã đọc, nhưng có ai ghi vào cài đặt
     * chung của máy là nó quên hết, lần bấm sau lại phải chờ hỏi từng ô.
     */
    static void warm(Context c) {
        apps(c);
        window(c);
    }

    /** Các app đã gán cho nút, mỗi app một lần. */
    static Set<String> apps(Context c) {
        Set<String> apps = new LinkedHashSet<>();
        for (int n : SLOTS) {
            for (String key : ASSIGNABLE) {
                String action = get(c, key, n);
                if (action.startsWith(APP_PREFIX)) apps.add(action);
            }
        }
        return apps;
    }

    static String logLine(long at, String line) {
        return new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date(at)) + " " + line + "\n";
    }

    /** Ghi thêm các dòng vào nhật ký, giữ lại các dòng gần nhất. */
    static synchronized void log(Context c, String newLines) {
        String[] lines = (readLog(c) + newLines).split("\n");
        StringBuilder sb = new StringBuilder();
        for (int i = Math.max(0, lines.length - LOG_LINES); i < lines.length; i++) {
            sb.append(lines[i]).append('\n');
        }
        Settings.Global.putString(c.getContentResolver(), LOG, sb.toString());
    }

    static String readLog(Context c) {
        String v = Settings.Global.getString(c.getContentResolver(), LOG);
        return v == null ? "" : v;
    }

    /**
     * Dòng nhật ký lúc phần xử lý phím bắt đầu chạy: nhìn là biết nó tự chạy lúc máy lên hay chờ mở app mới chạy.
     *
     * @param uptime máy đã mở được bao lâu (ms)
     */
    static String started(int version, long uptime) {
        long seconds = uptime / 1000;
        return STARTED + " bản " + version + ", "
                + (seconds < 120 ? seconds + " giây" : seconds / 60 + " phút") + " sau khi bật máy";
    }

    static boolean isRaw(String line) {
        return RAW.matcher(line).matches();
    }

    /** Dòng mới nhất trong nhật ký, rỗng nếu chưa có. */
    static String lastLine(String log) {
        String all = log.trim();
        return all.substring(all.lastIndexOf('\n') + 1);
    }

    /** Dòng mới nhất báo kết quả một lần bấm, rỗng nếu chưa có. */
    static String lastResult(String log) {
        String[] lines = log.split("\n");
        for (int i = lines.length - 1; i >= 0; i--) if (!isRaw(lines[i])) return lines[i];
        return "";
    }

    /** Địa chỉ để theo dõi khi nhật ký có dòng mới. */
    static Uri logUri() {
        return Settings.Global.getUriFor(LOG);
    }

    /** Hỏi tìm các app có icon ngoài màn hình chính. */
    static Intent launcher() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
    }

    /** Tên gói của app đã gán. */
    static String appOf(String action) {
        return action.substring(APP_PREFIX.length()).split("/")[0];
    }

    /**
     * Cửa vào của app đã gán. Đổi icon (YouTube ReVanced có mục này) hay cập nhật thì app có thể tắt cửa cũ,
     * mở cửa khác. Khi đó lấy cửa đang có icon ngoài màn hình chính, khỏi phải gán lại.
     *
     * @param action việc đã gán, bắt đầu bằng APP_PREFIX
     * @return null nếu app đã gỡ
     */
    static ActivityInfo entry(PackageManager pm, String action) {
        ComponentName saved = ComponentName.unflattenFromString(action.substring(APP_PREFIX.length()));
        if (saved == null) return null;
        try {
            return pm.getActivityInfo(saved, ANY_APP);
        } catch (PackageManager.NameNotFoundException e) {
            List<ResolveInfo> icons = pm.queryIntentActivities(launcher().setPackage(saved.getPackageName()), ANY_APP);
            return icons.isEmpty() ? null : icons.get(0).activityInfo;
        }
    }

    /** Tên hiển thị của một việc đã gán. */
    static String label(Context c, String action) {
        if (DEFAULT.equals(action)) return "Như xe";
        if (NONE.equals(action)) return "Không làm gì";
        if (CAMERA_360.equals(action)) return "Mở / tắt camera 360";
        if (GO_HOME.equals(action)) return "Về màn hình chính";
        if (LAST_APP.equals(action)) return "Về app trước";
        if (action.startsWith(APP_PREFIX)) {
            PackageManager pm = c.getPackageManager();
            ActivityInfo entry = entry(pm, action);
            if (entry != null) return "Mở " + entry.loadLabel(pm);
            return "App đã gỡ (" + appOf(action) + ")";
        }
        if (action.startsWith(BACK_PREFIX)) return "Về " + appName(c, action.substring(BACK_PREFIX.length()));
        if (action.startsWith(PLAYER_PREFIX)) return appName(c, action.substring(PLAYER_PREFIX.length()));
        return action;
    }

    private static String appName(Context c, String packageName) {
        PackageManager pm = c.getPackageManager();
        try {
            return pm.getApplicationInfo(packageName, ANY_APP).loadLabel(pm).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }
}
