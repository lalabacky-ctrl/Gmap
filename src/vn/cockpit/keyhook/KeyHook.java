package vn.cockpit.keyhook;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.telecom.TelecomManager;
import android.util.Log;
import android.util.TypedValue;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import com.flyme.auto.keyserver.handler.HomeKeyHandler;
import com.flyme.auto.keyserver.handler.ModeKeyHandler;
import com.flyme.auto.keyserver.handler.VoiceKeyHandler;
import com.flyme.auto.keyserver.manager.AVMManager;
import com.flyme.auto.keyserver.utils.BinderUtil;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Phần thêm vào AutoKeyServer: đếm số lần bấm MODE / GELLY / trò chuyện và làm việc đã gán.
 *
 * Mọi hàm được AutoKeyServer gọi đều bắt lỗi: nó giữ toàn bộ phím vô lăng nên không được phép sập.
 */
public final class KeyHook {
    private static final String TAG = "AutoKey";
    /** Lệnh từ màn hình cài đặt gửi sang tiến trình xử lý phím. */
    static final String COMMAND = "vn.cockpit.autokey.DO";
    /** Chỉ app hệ thống có quyền này, nên app khác không gửi lệnh được. */
    private static final String PERMISSION = "android.permission.INTERACT_ACROSS_USERS_FULL";
    private static final int PRESS = 1;
    private static final int RELEASE = 2;
    /** Vừa bấm xong một cái. Có đời xe báo số này thay cho "nhả". */
    private static final int CLICK = 3;
    /** Đang mở app thì chừng này sau mới ghi nhật ký: ghi ngay là tranh máy với app, app hiện chậm hơn hẳn. */
    private static final long LOG_DELAY_MS = 1000;
    /** Nhiều dòng chờ quá thì ghi luôn. */
    private static final int MAX_NOTES = 20;
    /** Màn hình AutoKey hỏi thăm 5 giây một lần. Còn hỏi trong chừng này là còn mở. */
    private static final long WATCHED_MS = 8_000;
    /** Máy vừa lên còn bận: chờ chừng này rồi mới nạp sẵn các app đã gán. */
    private static final long PRELOAD_DELAY_MS = 20_000;
    /** App vừa được gọi lên thì chừng này sau mới coi là đã hiện. App chưa mở sẵn thì lâu hơn. */
    private static final long SETTLE_MS = 1000, SETTLE_COLD_MS = 3000;

    /** App đang chạy phần phím, null ở tiến trình của màn hình cài đặt. */
    static volatile Context keyApp;
    /** Phần phím bắt đầu chạy khi máy đã mở được bao lâu (ms). Không ghi giờ: lúc mới nổ máy giờ có thể còn sai. */
    private static long startedAt;
    /** Trước lúc này là màn hình AutoKey đang mở: ghi cả lúc nhấn, lúc nhả để nút trên hình vô lăng nháy theo tay bấm. */
    private static volatile long watchedUntil;

    /** Lần nhấn nút trò chuyện gần nhất là lúc đang gọi điện. */
    private static volatile boolean voiceInCall;

    /** App của lần bấm vừa rồi (hay LAST_APP), app đã quay về (null là không có), và lúc nào thì coi như hiện xong. */
    private static String lastApp;
    private static Tasks.Task lastBack;
    private static long settledAt;

    private static final Map<String, ClickCounter> COUNTERS = new HashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Các dòng nhật ký chờ ghi chung một lần. */
    private static final List<Note> NOTES = new ArrayList<>();
    /** Một luồng ghi nhật ký, tự tắt khi rảnh. */
    private static final Executor LOG_WRITER = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>());
    private static final ClickCounter.Timer TIMER = new ClickCounter.Timer() {
        @Override public void post(Runnable r, long delayMs) {
            MAIN.postDelayed(r, delayMs);
        }

        @Override public void cancel(Runnable r) {
            MAIN.removeCallbacks(r);
        }
    };

    /** Một dòng nhật ký chờ ghi. */
    private static final class Note {
        final long at = System.currentTimeMillis();
        final String line, action;

        Note(String line, String action) {
            this.line = line;
            this.action = action;
        }
    }

    private KeyHook() {
    }

    /** Có thư viện của xe không. Máy tính giả lập thì không có, phần xử lý phím chạy lên là sập. */
    static boolean onCar() {
        try {
            Class.forName("android.car.Car", false, KeyHook.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * Gọi phần xử lý phím dậy, giống lúc xe khởi động. Đang chạy rồi thì gọi thêm cũng không sao.
     * Phải là người dùng 0 như xe, kẻo thành hai bản cùng xử lý phím.
     */
    static void wake(Context c) {
        if (!onCar()) return;
        Intent service = new Intent("com.geely.action.BOOT_KET_SERVICE_APP")
                .setClassName(c, "com.flyme.auto.keyserver.service.AutoKeyService");
        try {
            Context.class.getMethod("startServiceAsUser", Intent.class, UserHandle.class)
                    .invoke(c, service, UserHandle.getUserHandleForUid(0));
        } catch (Exception e) {
            Log.w(TAG, "không gọi được phần xử lý phím dậy", e);
        }
    }

    /**
     * Gọi ở đầu Application.onCreate.
     *
     * @return true nếu đây là tiến trình của màn hình cài đặt: KHÔNG được khởi động phần phím,
     *         nếu không mỗi phím sẽ bị xử lý hai lần.
     */
    public static boolean init(final Context context) {
        if (isSettingsProcess()) return true;
        keyApp = context;
        startedAt = SystemClock.elapsedRealtime();
        try {
            note(context, Config.started(Config.version(context), startedAt), null);
        } catch (Throwable t) {
            Log.w(TAG, "không ghi được lúc bắt đầu chạy", t);
        }
        try {
            register(context);
        } catch (Throwable t) {
            Log.w(TAG, "không đăng ký được bộ nhận lệnh", t);
        }
        try {
            Startup.watch(context);
        } catch (Throwable t) {
            Log.w(TAG, "không theo dõi được lúc máy lên", t);
        }
        MAIN.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    if (booted()) Preloader.start(asCurrentUser(context), Config.apps(context));
                    else MAIN.postDelayed(this, PRELOAD_DELAY_MS);
                } catch (Throwable t) {
                    Log.w(TAG, "không nạp sẵn được app", t);
                }
            }
        }, PRELOAD_DELAY_MS);
        return false;
    }

    /** Máy đã khởi động xong chưa. Xe gọi phần phím dậy từ khá sớm. */
    static boolean booted() throws ReflectiveOperationException {
        return "1".equals(Class.forName("android.os.SystemProperties").getMethod("get", String.class)
                .invoke(null, "sys.boot_completed"));
    }

    /**
     * Gọi cho mỗi sự kiện của nút MODE / GELLY / trò chuyện.
     *
     * @return false = chưa gán gì cho nút này, AutoKeyServer làm việc mặc định như cũ
     */
    public static boolean claim(Context context, final String key, final int state) {
        try {
            final Context app = context.getApplicationContext();
            boolean assigned = Config.claims(app, key);
            // Đang gọi điện thì nút trò chuyện là của xe. Xem một lần lúc nhấn, để cặp nhấn - nhả cùng về một chỗ.
            if (state == PRESS && Config.VOICE.equals(key)) voiceInCall = assigned && inCall(app);
            boolean call = assigned && voiceInCall && Config.VOICE.equals(key);
            final boolean claimed = assigned && !call;
            String line = Config.keyName(key)
                    + (state == PRESS ? " nhấn" : state == RELEASE ? " nhả" : " (" + state + ")")
                    + (claimed ? "" : " — để xe xử lý") + (call ? " (đang gọi điện)" : "");
            // Không ai xem thì khỏi ghi: mỗi lần ghi là máy chép lại cả file cài đặt chung.
            if (SystemClock.elapsedRealtime() < watchedUntil) note(app, line, null);
            else Log.i(TAG, line);
            if (!claimed) {
                if (Config.HOME.equals(key)) Startup.cancel(); // xe về màn hình chính
                return false;
            }
            MAIN.post(new Runnable() {
                @Override public void run() {
                    try {
                        onKey(app, key, state);
                    } catch (Throwable t) {
                        Log.w(TAG, "lỗi khi đếm phím", t);
                    }
                }
            });
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "lỗi khi nhận phím, để xe xử lý", t);
            return false;
        }
    }

    static boolean inCall(Context app) {
        TelecomManager phone = app.getSystemService(TelecomManager.class);
        return phone != null && phone.isInCall();
    }

    /**
     * Ghi một dòng nhật ký.
     *
     * @param action việc sắp làm, hoặc null
     */
    static void note(final Context app, String line, String action) {
        Log.i(TAG, action == null ? line : line + " → " + action);
        // App sắp hiện: gom dòng này lại, chờ nó hiện ra rồi mới ghi.
        boolean later = action != null
                && (action.startsWith(Config.APP_PREFIX) || action.startsWith(Config.BACK_PREFIX));
        synchronized (NOTES) {
            NOTES.add(new Note(line, action));
            later &= NOTES.size() < MAX_NOTES;
        }
        MAIN.removeCallbacksAndMessages(NOTES);
        MAIN.postAtTime(new Runnable() {
            @Override public void run() { writeNotes(app); }
        }, NOTES, SystemClock.uptimeMillis() + (later ? LOG_DELAY_MS : 0));
    }

    /** Ghi các dòng đang chờ ở luồng riêng: ghi Settings và đọc tên app đều chậm, không được bắt phím chờ. */
    private static void writeNotes(final Context app) {
        final List<Note> notes;
        synchronized (NOTES) {
            notes = new ArrayList<>(NOTES);
            NOTES.clear();
        }
        try {
            LOG_WRITER.execute(new Runnable() {
                @Override public void run() { write(app, notes); }
            });
        } catch (Throwable t) {
            Log.w(TAG, "không ghi được nhật ký", t);
        }
    }

    private static void write(Context app, List<Note> notes) {
        try {
            StringBuilder lines = new StringBuilder();
            for (Note n : notes) {
                lines.append(Config.logLine(n.at, n.action == null ? n.line
                        : n.line + " → " + Config.label(asCurrentUser(app), n.action)));
            }
            Config.log(app, lines.toString());
            Config.warm(app);
        } catch (Throwable t) {
            Log.w(TAG, "không ghi được nhật ký", t);
        }
    }

    private static void onKey(Context app, String key, int state) {
        ClickCounter counter = counter(app, key);
        if (state == PRESS) counter.press(Config.maxClicks(app, key), Config.holds(app, key));
        else if (state == RELEASE || state == CLICK) counter.release(Config.window(app));
    }

    private static ClickCounter counter(final Context app, final String key) {
        ClickCounter c = COUNTERS.get(key);
        if (c == null) {
            c = new ClickCounter(TIMER, new ClickCounter.Listener() {
                @Override public void onClicks(int count, boolean longHold) {
                    act(app, key, count, longHold);
                }

                @Override public void onHold() {
                    act(app, key, Config.HOLD, false);
                }
            });
            COUNTERS.put(key, c);
        }
        return c;
    }

    /** Làm việc đã gán cho ô này, ghi nhật ký đúng việc đã làm. */
    private static void act(Context app, String key, int slot, boolean longHold) {
        String line = Config.keyName(key)
                + (slot == Config.HOLD ? " giữ" : longHold ? " giữ lâu" : " bấm " + slot + " lần");
        try {
            String action = Config.get(app, key, slot);
            if (action.startsWith(Config.APP_PREFIX) || Config.LAST_APP.equals(action)) {
                switchApp(app, key, line, action);
                return;
            }
            lastApp = null;
            // Xe: giữ lâu MODE thì không đổi nguồn âm. GELLY thì về màn hình chính như thường.
            if (longHold && Config.DEFAULT.equals(action) && Config.MODE.equals(key)) {
                note(app, line + " → không làm gì (như xe)", null);
                return;
            }
            // Giữ lâu nút trò chuyện mà chưa gán ô "giữ": làm đúng việc xe làm lúc giữ, là gọi trợ lý của CarPlay / Android Auto.
            if (longHold && slot == 1 && Config.VOICE.equals(key) && Config.DEFAULT.equals(action)) {
                note(app, line, action);
                new VoiceKeyHandler().handleLongPress(app, true);
                return;
            }
            note(app, line, action);
            if (Config.DEFAULT.equals(action)) replayDefault(app, key);
            else if (Config.GO_HOME.equals(action)) replayDefault(app, Config.HOME);
            else if (Config.CAMERA_360.equals(action)) AVMManager.INSTANCE.controlAVM();
        } catch (Throwable t) {
            note(app, "lỗi: " + (t instanceof InvocationTargetException ? t.getCause() : t), null);
            say(app, Config.keyName(key) + " bị lỗi, xem Nhật ký trong AutoKey.");
        }
    }

    /** Báo một dòng lên màn hình, kẻo bấm nút mà im re thì người lái tưởng nút hư. */
    static void say(Context c, String message) {
        Log.i(TAG, "báo: " + message);
        try {
            Toast toast = Toast.makeText(c, message, Toast.LENGTH_LONG);
            try {
                makeReadable(toast, c.getResources().getDisplayMetrics().heightPixels / 36f);
            } catch (Throwable t) {
                Log.w(TAG, "không chỉnh được dòng báo, để nguyên", t);
            }
            toast.show();
        } catch (Throwable t) {
            Log.w(TAG, "không báo được: " + message, t);
        }
    }

    /** Chữ có sẵn nhỏ quá, đang lái liếc qua không đọc được. Máy có nhiều người dùng thì phải có cờ này ai cũng thấy. */
    private static void makeReadable(Toast toast, float textSize) throws ReflectiveOperationException {
        Object window = Toast.class.getMethod("getWindowParams").invoke(toast);
        Field flags = WindowManager.LayoutParams.class.getField("privateFlags");
        flags.setInt(window, flags.getInt(window) | 0x10); // PRIVATE_FLAG_SHOW_FOR_ALL_USERS
        TextView words = toast.getView().findViewById(android.R.id.message);
        words.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(textSize, words.getTextSize()));
    }

    /** Mở app đã gán, nó đang hiện sẵn thì quay về app nằm ngay dưới nó. Hoặc về app trước. */
    private static void switchApp(Context app, String key, String line, String action) throws Exception {
        if (!canStartApp()) {
            note(app, line + " → đang lùi xe, không mở app", null);
            return;
        }
        Startup.cancel();
        boolean previous = Config.LAST_APP.equals(action);
        if (previous && cameraShown()) { // camera 360 đang phủ lên app: tắt nó là về lại app
            note(app, line, Config.CAMERA_360);
            AVMManager.INSTANCE.controlAVM();
            return;
        }
        int user = currentUser(); // hỏi một lần rồi dùng lại: mỗi lần hỏi là app mở chậm đi một chút
        Tasks.Task back = back(previous ? action : Config.appOf(action), user);
        if (back == null && previous) {
            note(app, line + " → chưa có app nào để về", null);
            say(app, "Chưa có app nào để về");
        } else if (back == null) {
            note(app, line, action);
            if (open(app, action, user)) uncover();
            else say(app, "App gán cho " + Config.keyName(key) + " đã gỡ. Mở AutoKey chọn app khác.");
        } else if (back.home) {
            note(app, line, Config.GO_HOME);
            replayDefault(app, Config.HOME);
        } else {
            note(app, line, Config.BACK_PREFIX + back.app);
            app.getSystemService(ActivityManager.class).moveTaskToFront(back.id, 0,
                    ActivityOptions.makeCustomAnimation(app, 0, 0).toBundle());
        }
    }

    /**
     * App để quay về, null là không có: cứ mở app này.
     *
     * App hiện chậm hay lỡ tay thì người ta bấm thêm cái nữa: khi đó làm lại đúng việc vừa làm, kẻo nó bật qua bật lại.
     *
     * @param from gói của app đang bấm mở, hoặc LAST_APP là từ app nào cũng về
     */
    private static Tasks.Task back(String from, int user) {
        long now = SystemClock.uptimeMillis();
        if (!from.equals(lastApp) || now >= settledAt) {
            Tasks tasks = Tasks.now();
            boolean any = Config.LAST_APP.equals(from);
            lastBack = any ? tasks.previous(user) : tasks.under(from, user);
            // Camera 360 đang phủ lên thì người lái không thấy app nằm dưới: bấm là muốn thấy nó.
            if (lastBack != null && cameraShown()) lastBack = null;
            lastApp = from;
            settledAt = now + (any || tasks.has(from) ? SETTLE_MS : SETTLE_COLD_MS);
        }
        return lastBack;
    }

    /** Chạy lại đúng việc mặc định của nút bằng mã gốc của AutoKeyServer. */
    private static void replayDefault(Context context, String key) {
        if (Config.MODE.equals(key)) {
            ModeKeyHandler handler = new ModeKeyHandler();
            handler.onDisposeDefault(context, PRESS);
            handler.onDisposeDefault(context, RELEASE); // nhả ngay = bấm ngắn
        } else if (Config.VOICE.equals(key)) {
            VoiceKeyHandler handler = new VoiceKeyHandler();
            handler.onDisposeDefault(context, PRESS);
            handler.onDisposeDefault(context, RELEASE);
        } else {
            Startup.cancel();
            new HomeKeyHandler().onDisposeDefault(context, PRESS);
            uncover();
        }
    }

    /**
     * Tắt camera 360 đang phủ lên thứ vừa mở, kẻo bấm nút mà màn hình đứng im. Đang lùi thì để yên cho người lái nhìn.
     *
     * Xe chỉ có một lệnh vừa bật vừa tắt, nên phải hỏi thẳng camera đang mở mới gọi.
     */
    private static void uncover() {
        try {
            if (AVMManager.INSTANCE.isInAvmFullScreen() && canStartApp()) AVMManager.INSTANCE.controlAVM();
        } catch (Throwable t) {
            Log.w(TAG, "không tắt được camera 360", t);
        }
    }

    /** Mở app đã gán. Trả về false nếu app đã gỡ: startActivityAsUser không mở được cũng im re, phải tự xem trước. */
    static boolean open(Context context, String action, int user) throws ReflectiveOperationException {
        ActivityInfo entry = Config.entry(asUser(context, user).getPackageManager(), action);
        if (entry == null) return false;
        Intent i = Config.launcher();
        i.setClassName(entry.packageName, entry.name);
        // Không hiệu ứng: chuyển từ app này sang app khác, Android trượt mất hơn nửa giây mới hiện trọn.
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            Context.class.getMethod("startActivityAsUser", Intent.class, UserHandle.class)
                    .invoke(context, i, handle(user));
        } catch (NoSuchMethodException e) {
            context.startActivity(i);
        }
        return true;
    }

    /** Số hiệu người dùng đang ngồi trước màn hình: đầu máy ô tô có thể khác người dùng 0. */
    static int currentUser() throws ReflectiveOperationException {
        return (Integer) ActivityManager.class.getMethod("getCurrentUser").invoke(null);
    }

    static UserHandle handle(int user) {
        return UserHandle.getUserHandleForUid(user * 100000);
    }

    private static Context asCurrentUser(Context app) {
        try {
            return asUser(app, currentUser());
        } catch (Exception e) {
            Log.w(TAG, "không biết ai đang ngồi trước màn hình", e);
            return app;
        }
    }

    /** Để hỏi về app theo người dùng này: mỗi người cài app và đổi icon riêng. */
    private static Context asUser(Context app, int user) {
        if (handle(user).equals(Process.myUserHandle())) return app;
        try { // "android" thì khỏi nạp thêm gì, nên nhanh và lúc nào cũng có
            return (Context) Context.class.getMethod("createPackageContextAsUser", String.class, int.class, UserHandle.class)
                    .invoke(app, "android", 0, handle(user));
        } catch (Exception e) {
            Log.w(TAG, "không hỏi được về app theo người dùng " + user, e);
            return app;
        }
    }

    /** Giống xe: đang số lùi mà camera 360 toàn màn hình thì không mở gì đè lên. */
    static boolean canStartApp() {
        try {
            return BinderUtil.Companion.enableStartAPP();
        } catch (Throwable t) {
            Log.w(TAG, "không hỏi được trạng thái số lùi", t);
            return true;
        }
    }

    /** Camera 360 đang phủ kín màn hình không. Tùy đời xe mà trạng thái nằm ở một trong hai chỗ. */
    static boolean cameraShown() {
        try {
            return AVMManager.INSTANCE.isInAvmFullScreen() || AVMManager.INSTANCE.getAvmStatusSDK() == 1;
        } catch (Throwable t) {
            Log.w(TAG, "không hỏi được trạng thái camera 360", t);
            return false;
        }
    }

    private static boolean isSettingsProcess() {
        try {
            return Application.getProcessName().endsWith(":autokey");
        } catch (Throwable t) {
            Log.w(TAG, "không đọc được tên tiến trình (uid " + Process.myUid() + ")", t);
            return false;
        }
    }

    private static void register(Context context) {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                try {
                    String cmd = intent.getStringExtra("cmd");
                    if ("ping".equals(cmd)) {
                        watchedUntil = SystemClock.elapsedRealtime() + WATCHED_MS;
                        if (isOrderedBroadcast()) setResult(1, Long.toString(startedAt), null);
                    } else if ("avm".equals(cmd)) {
                        AVMManager.INSTANCE.controlAVM();
                    }
                } catch (Throwable t) {
                    Log.w(TAG, "lỗi khi làm lệnh", t);
                }
            }
        };
        IntentFilter filter = new IntentFilter(COMMAND);
        try {
            // Nhận lệnh từ mọi người dùng (hàm ẩn của Android, app hệ thống gọi được).
            UserHandle all = (UserHandle) UserHandle.class.getField("ALL").get(null);
            Context.class.getMethod("registerReceiverAsUser", BroadcastReceiver.class, UserHandle.class,
                    IntentFilter.class, String.class, Handler.class)
                    .invoke(context, receiver, all, filter, PERMISSION, null);
        } catch (Exception e) {
            Log.w(TAG, "registerReceiverAsUser không dùng được", e);
            context.registerReceiver(receiver, filter, PERMISSION, null);
        }
    }
}
