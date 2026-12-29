package vn.cockpit.keyhook;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import com.flyme.auto.keyserver.handler.Calls;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowToast;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, shadows = {FlowTest.Recorder.class, FlowTest.FakeManager.class})
public class FlowTest {
    Application app;
    final List<Boolean> claims = new ArrayList<>();

    @Before public void setUp() throws Exception {
        java.lang.reflect.Field f = KeyHook.class.getDeclaredField("COUNTERS");
        f.setAccessible(true);
        ((java.util.Map<?, ?>) f.get(null)).clear();
        app = RuntimeEnvironment.getApplication();
        java.lang.reflect.Field notes = KeyHook.class.getDeclaredField("NOTES"); // dòng còn dở của test trước
        notes.setAccessible(true);
        ((List<?>) notes.get(null)).clear();
        java.lang.reflect.Field watched = KeyHook.class.getDeclaredField("watchedUntil");
        watched.setAccessible(true);
        watched.set(null, 0L);
        writerDone();
        Config.log(app, "\n");
        android.provider.Settings.Global.putString(app.getContentResolver(), "autokey_nhat_ky", null);
        Calls.LOG.clear();
        Calls.canStart = true;
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        com.flyme.auto.keyserver.manager.AVMManager.sdk = 0;
        reset(KeyHook.class, "lastApp", null);
        reset(KeyHook.class, "lastBack", null);
        reset(KeyHook.class, "settledAt", 0L);
        reset(Startup.class, "turn", null);
        Update.release = null; // UpdateTest chạy trước để lại
        unlocked(true);
        stacks = new ArrayList<>();
        moved.clear();
        shadowOf(app).grantPermissions("android.permission.INTERACT_ACROSS_USERS_FULL",
                "android.permission.WRITE_SECURE_SETTINGS");
        for (String name : new String[]{"com.example.maps/com.example.maps.Main", "phim/phim.A", "mot/mot.A", "hai/hai.A", "ba/ba.A", "giu/giu.A"}) {
            install(name);
        }
    }

    /** Có app này trong máy, nhưng không có icon ngoài màn hình chính. */
    android.content.pm.ActivityInfo install(String component) {
        android.content.ComponentName name = android.content.ComponentName.unflattenFromString(component);
        android.content.pm.ActivityInfo a = new android.content.pm.ActivityInfo();
        a.packageName = name.getPackageName();
        a.name = name.getClassName();
        a.exported = true;
        a.applicationInfo = new android.content.pm.ApplicationInfo();
        a.applicationInfo.packageName = a.packageName;
        a.applicationInfo.sourceDir = "/data/app/" + a.packageName;
        shadowOf(app.getPackageManager()).addOrUpdateActivity(a);
        return a;
    }

    void unlocked(boolean yes) {
        shadowOf(app.getSystemService(android.os.UserManager.class)).setUserState(android.os.Process.myUserHandle(), yes
                ? org.robolectric.shadows.ShadowUserManager.UserState.STATE_RUNNING_UNLOCKED
                : org.robolectric.shadows.ShadowUserManager.UserState.STATE_RUNNING_LOCKED);
    }

    static void reset(Class<?> type, String field, Object value) throws Exception {
        java.lang.reflect.Field f = type.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, value);
    }

    void idle(long ms) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)); }
    void event(String key, int state) { claims.add(KeyHook.claim(app, key, state)); idle(0); }
    void click(String key) { event(key, 1); idle(80); event(key, 2); idle(100); }

    @Test public void unmappedKeyIsLeftToTheCar() {
        click("mode"); click("home"); idle(2000);
        assertEquals(Arrays.asList(false, false, false, false), claims);
        assertTrue(Calls.LOG.isEmpty());
    }

    @Test public void voiceKeyIsLeftToTheCarUntilAssigned() {
        click("voice"); idle(2000);
        assertEquals(Arrays.asList(false, false), claims);
        set("mode", 1, MAPS); set("home", 2, "cam360"); // gán nút khác không đụng tới nút trò chuyện
        click("voice"); idle(2000);
        assertEquals(Arrays.asList(false, false, false, false), claims);
        assertTrue(Calls.LOG.isEmpty());
    }

    @Test public void voiceKeyOpensItsAppAtOnce() {
        set("voice", 1, MAPS);
        event("voice", 1);
        assertEquals("com.example.maps", shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        event("voice", 2); idle(3000);
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Calls.LOG.isEmpty());
        assertTrue(Config.apps(app).contains(MAPS)); // được nạp sẵn như app của nút khác
    }

    @Test public void voiceKeyStillCallsTheCarAssistant() {
        set("voice", 2, MAPS);
        click("voice"); idle(2000);
        assertEquals("bấm ngắn", Arrays.asList("voice:1", "voice:2"), Calls.LOG);
        Calls.LOG.clear();
        event("voice", 1); idle(1500); event("voice", 2); idle(2000);
        assertEquals("giữ lâu", Arrays.asList("voice:giu"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
        click("voice"); click("voice"); idle(2000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void voiceKeyHoldCanBeAssignedAlone() {
        set("voice", 0, MAPS);
        click("voice"); idle(2000);
        assertEquals(Arrays.asList("voice:1", "voice:2"), Calls.LOG);
        event("voice", 1); idle(700);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        idle(1000); event("voice", 2); idle(2000);
        assertEquals(2, Calls.LOG.size());
    }

    @Test public void holdCanKeepTheCarAssistant() {
        set("voice", 1, MAPS); set("voice", 0, "mac_dinh");
        event("voice", 1); idle(1500); event("voice", 2); idle(2000);
        assertEquals(Arrays.asList("voice:1", "voice:2"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
        click("voice"); idle(1000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void voiceKeyIsLeftToTheCarDuringACall() throws Exception {
        set("voice", 1, MAPS); set("mode", 1, "cam360"); watched();
        org.robolectric.shadows.ShadowTelecomManager phone = shadowOf(app.getSystemService(android.telecom.TelecomManager.class));
        phone.setIsInCall(true);
        event("voice", 1);
        phone.setIsInCall(false); // cúp máy lúc còn giữ nút: nhả cũng phải về xe
        event("voice", 2);
        assertEquals(Arrays.asList(false, false), claims);
        flushLog();
        assertTrue(Config.readLog(app), Config.readLog(app).contains("Nút trò chuyện nhấn — để xe xử lý (đang gọi điện)"));
        assertNull(shadowOf(app).getNextStartedActivity());
        event("voice", 1);
        phone.setIsInCall(true); // có cuộc gọi lúc còn giữ nút: nhả vẫn về mình
        event("voice", 2);
        event("mode", 1); // nút khác không bị cuộc gọi chặn
        assertEquals(Arrays.asList(false, false, true, true, true), claims);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void voiceKeyDoesNotOpenAppsWhileReversing() {
        Calls.canStart = false;
        set("voice", 1, MAPS);
        click("voice"); idle(2000);
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void doublePressOpensCameraOnlyOnce() {
        Config.set(app, "mode", 2, "cam360");
        click("mode"); click("mode"); idle(2000);
        assertEquals(Arrays.asList(true, true, true, true), claims);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void singlePressKeepsFactoryBehaviourAfterWaiting() {
        Config.set(app, "mode", 2, "cam360");
        click("mode");
        assertTrue(Calls.LOG.isEmpty());
        idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    @Test public void slowSecondPressCountsAsTwoSingles() {
        Config.set(app, "home", 2, "cam360");
        click("home"); idle(900); click("home"); idle(900);
        assertEquals(Arrays.asList("home:1", "home:1"), Calls.LOG);
    }

    @Test public void triplePressOpensApp() {
        Config.set(app, "home", 2, "cam360");
        Config.set(app, "home", 3, "app:com.example.maps/com.example.maps.Main");
        click("home"); click("home"); click("home"); idle(2000);
        Intent started = shadowOf(app).getNextStartedActivity();
        assertNotNull(started);
        assertEquals("com.example.maps", started.getComponent().getPackageName());
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Calls.LOG.isEmpty());
    }

    @Test public void extraPressesInTheSameBurstDoNothing() {
        set("mode", 1, MAPS); set("mode", 2, "cam360");
        for (int presses = 3; presses <= 5; presses++) {
            Calls.LOG.clear();
            for (int i = 0; i < presses; i++) click("mode");
            idle(2000);
            assertEquals(presses + " cái", Arrays.asList("avm"), Calls.LOG);
            assertNull(presses + " cái", shadowOf(app).getNextStartedActivity());
        }
        set("home", 2, "man_hinh_chinh"); set("home", 3, "cam360"); Calls.LOG.clear();
        for (int i = 0; i < 5; i++) click("home");
        idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void afterARestTheNextBurstCounts() {
        set("mode", 1, MAPS); set("mode", 2, "cam360");
        for (int i = 0; i < 2; i++) { event("mode", 1); idle(80); event("mode", 2); idle(100); }
        idle(199);
        event("mode", 1); event("mode", 2); // mới ngơi 0,299 giây: vẫn là bấm dư
        idle(300);
        assertNull(shadowOf(app).getNextStartedActivity());
        click("mode"); idle(1000); // ngơi đủ rồi
        assertNotNull(shadowOf(app).getNextStartedActivity());
        click("mode"); click("mode"); idle(300); click("mode"); click("mode"); idle(1000);
        assertEquals(Arrays.asList("avm", "avm", "avm"), Calls.LOG);
    }

    @Test public void burstOnACarThatNeverSaysReleaseDoesNotJamTheKey() {
        set("mode", 1, MAPS); set("mode", 2, "cam360");
        event("mode", 1); idle(150); event("mode", 1); idle(150); event("mode", 1); // cái thứ ba là bấm dư
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        idle(1200);
        assertNull(shadowOf(app).getNextStartedActivity());
        event("mode", 1); idle(3000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void onlyOnePressAssignedNeverSkipsAPress() {
        set("mode", 1, "cam360");
        for (int i = 0; i < 4; i++) click("mode");
        assertEquals(4, Calls.LOG.size());
    }

    @Test public void appIsNotOpenedOverReverseCamera() {
        Calls.canStart = false;
        Config.set(app, "mode", 1, "app:com.example.maps/com.example.maps.Main");
        click("mode"); idle(2000);
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void onlySinglePressMappedActsImmediately() {
        Config.set(app, "mode", 1, "cam360");
        event("mode", 1);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        event("mode", 2); idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void longHoldOfModeDoesNothingLikeTheCar() {
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(700); event("mode", 4); idle(900); event("mode", 2); idle(2000);
        assertTrue(Calls.LOG.isEmpty());
        click("mode"); idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    @Test public void slowishSingleClickStillCountsOnce() {
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(900); event("mode", 2); idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    @Test public void longHoldOfGellyStillGoesHome() {
        Config.set(app, "home", 2, "cam360");
        event("home", 1); idle(2000); event("home", 2); idle(2000);
        assertEquals(Arrays.asList("home:1"), Calls.LOG);
    }

    @Test public void missingReleaseDoesNotPoisonTheNextPress() {
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(3000);
        click("mode"); idle(2000);
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
    }

    /** Chờ tới lúc nhật ký được ghi xong, kể cả dòng đang hoãn. */
    void flushLog() throws Exception {
        idle(1000);
        writerDone();
    }

    /** Chờ luồng ghi nhật ký làm xong việc đã giao, không cho giờ trôi. */
    void writerDone() throws Exception {
        java.lang.reflect.Field f = KeyHook.class.getDeclaredField("LOG_WRITER");
        f.setAccessible(true);
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        ((java.util.concurrent.Executor) f.get(null)).execute(done::countDown);
        assertTrue(done.await(10, java.util.concurrent.TimeUnit.SECONDS));
    }

    /** Như lúc màn hình AutoKey đang mở. */
    void watched() throws Exception { reset(KeyHook.class, "watchedUntil", Long.MAX_VALUE); }

    @Test public void logKeepsOrderAndNamesTheAction() throws Exception {
        Config.set(app, "mode", 2, "cam360");
        watched();
        click("mode"); click("mode"); idle(2000); flushLog();
        String[] lines = Config.readLog(app).split("\n");
        assertEquals(String.join("|", lines), 5, lines.length);
        assertTrue(lines[0].endsWith("Nút MODE nhấn"));
        assertTrue(lines[3].endsWith("Nút MODE nhấn") || lines[2].endsWith("Nút MODE nhấn"));
        assertTrue(lines[4], lines[4].endsWith("Nút MODE bấm 2 lần → Mở / tắt camera 360")
                || lines[3].endsWith("Nút MODE bấm 2 lần → Mở / tắt camera 360"));
    }

    @Test public void onlyResultsAreLoggedWhenNobodyWatches() throws Exception {
        android.net.Uri log = Config.logUri();
        int[] writes = {0};
        app.getContentResolver().registerContentObserver(log, false, new android.database.ContentObserver(new android.os.Handler()) {
            @Override public void onChange(boolean self) { writes[0]++; }
        });
        click("home"); click("mode"); idle(2000); flushLog(); idle(10); // để xe xử lý hết
        assertEquals("", Config.readLog(app).trim());
        assertEquals(0, writes[0]);
        Config.set(app, "mode", 2, "cam360");
        click("mode"); click("mode"); idle(2000); flushLog(); idle(10);
        assertTrue(Config.readLog(app), Config.readLog(app).trim().matches("\\S+ Nút MODE bấm 2 lần → Mở / tắt camera 360"));
        assertEquals("một lần bấm, một lần ghi", 1, writes[0]);
    }

    @Test public void missingAppIsLoggedNotCrashing() throws Exception {
        Config.set(app, "mode", 1, "app:com.gone/com.gone.Main");
        click("mode"); idle(2000); flushLog();
        String log = Config.readLog(app);
        assertTrue(log, log.trim().endsWith("Nút MODE bấm 1 lần → App đã gỡ (com.gone)"));
        assertEquals("App gán cho Nút MODE đã gỡ. Mở AutoKey chọn app khác.", ShadowToast.getTextOfLatestToast());
        click("home"); idle(2000);
        assertEquals(false, claims.get(claims.size() - 1));
    }

    @Test public void otherTroubleIsLoggedAndSaid() throws Exception {
        set("mode", 1, MAPS);
        Context broken = new android.content.ContextWrapper(app) {
            @Override public Context getApplicationContext() { return this; }
            public void startActivityAsUser(Intent i, android.os.UserHandle user) { throw new SecurityException("không cho mở"); }
        };
        assertTrue(KeyHook.claim(broken, "mode", 1)); flushLog();
        assertTrue(Config.readLog(app), Config.readLog(app).trim().endsWith("lỗi: java.lang.SecurityException: không cho mở"));
        assertEquals("Nút MODE bị lỗi, xem Nhật ký trong AutoKey.", ShadowToast.getTextOfLatestToast());
    }

    @Test public void messageThatCannotBeShownDoesNotCrash() {
        KeyHook.say(null, "không có app nào để báo");
        assertNull(ShadowToast.getLatestToast());
    }

    @Test public void messageIsShownToWhoeverSitsAtTheScreen() throws Exception {
        KeyHook.say(app, "thử");
        Object window = android.widget.Toast.class.getMethod("getWindowParams").invoke(ShadowToast.getLatestToast());
        int flags = android.view.WindowManager.LayoutParams.class.getField("privateFlags").getInt(window);
        assertEquals("PRIVATE_FLAG_SHOW_FOR_ALL_USERS", 0x10, flags & 0x10);
    }

    static final String TUBE = "app.tube";

    /** Cài app giả có hai icon, như YouTube ReVanced: icon 1 đang dùng, icon 2 để dành. */
    void installTwoIconApp() {
        org.robolectric.shadows.ShadowPackageManager pm = shadowOf(app.getPackageManager());
        for (String icon : new String[]{"Icon1", "Icon2"}) {
            android.content.pm.ActivityInfo a = new android.content.pm.ActivityInfo();
            a.packageName = TUBE;
            a.name = TUBE + "." + icon;
            a.nonLocalizedLabel = "Tube " + icon;
            a.exported = true;
            pm.addOrUpdateActivity(a);
            android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_MAIN);
            f.addCategory(Intent.CATEGORY_LAUNCHER);
            pm.addIntentFilterForActivity(new android.content.ComponentName(TUBE, a.name), f);
        }
        useIcon(1);
    }

    /** Đổi icon: bật cửa vào này, tắt cửa vào kia (0 = tắt hết). */
    void useIcon(int n) {
        for (int i = 1; i <= 2; i++)
            app.getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(TUBE, TUBE + ".Icon" + i),
                    i == n ? android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                            : android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    android.content.pm.PackageManager.DONT_KILL_APP);
    }

    String openedByDoublePress() throws Exception {
        click("home"); click("home"); idle(2000); flushLog();
        Intent started = shadowOf(app).getNextStartedActivity();
        assertNull(shadowOf(app).getNextStartedActivity());
        return started == null ? null : started.getComponent().getShortClassName();
    }

    @Test public void changedIconStillOpensTheApp() throws Exception {
        installTwoIconApp();
        Config.set(app, "home", 2, "app:" + TUBE + "/" + TUBE + ".Icon1");
        assertEquals(".Icon1", openedByDoublePress());
        useIcon(2);
        assertEquals(".Icon2", openedByDoublePress());
        String log = Config.readLog(app);
        assertTrue(log, log.trim().contains("Nút GELLY bấm 2 lần → Mở Tube Icon2"));
        assertFalse(log, log.contains("App đã gỡ") || log.contains("lỗi"));
        useIcon(1); // đổi lại icon cũ
        assertEquals(".Icon1", openedByDoublePress());
    }

    @Test public void updatedAppWithoutTheOldEntryStillOpens() throws Exception {
        installTwoIconApp();
        Config.set(app, "home", 2, "app:" + TUBE + "/" + TUBE + ".OldMain"); // bản cũ có, bản mới bỏ
        assertEquals(".Icon1", openedByDoublePress());
        assertEquals("Mở Tube Icon1", Config.label(app, "app:" + TUBE + "/" + TUBE + ".OldMain"));
    }

    @Test public void savedIconIsKeptWhileItWorks() throws Exception {
        installTwoIconApp();
        app.getPackageManager().setComponentEnabledSetting(new android.content.ComponentName(TUBE, TUBE + ".Icon2"),
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED, android.content.pm.PackageManager.DONT_KILL_APP);
        Config.set(app, "home", 2, "app:" + TUBE + "/" + TUBE + ".Icon2"); // app có hai icon cùng bật
        assertEquals(".Icon2", openedByDoublePress());
        assertEquals("Mở Tube Icon2", Config.label(app, "app:" + TUBE + "/" + TUBE + ".Icon2"));
        assertEquals("Mở Tube Icon1", Config.label(app, "app:" + TUBE + "/" + TUBE + ".Icon1"));
    }

    @Test public void appWithoutAnyIconLeftSaysSo() {
        installTwoIconApp();
        useIcon(0);
        assertEquals("App đã gỡ (" + TUBE + ")", Config.label(app, "app:" + TUBE + "/" + TUBE + ".Icon1"));
        assertEquals("App đã gỡ (hong)", Config.label(app, "app:hong"));
    }

    @Test public void lastLineIsSafeOnOddLogs() {
        assertEquals("", Config.lastLine("\n"));
        assertEquals("", Config.lastLine(""));
        assertEquals("b", Config.lastLine("a\nb\n"));
        assertEquals("", Config.lastResult("\n"));
        assertEquals("", Config.lastResult(""));
    }

    @Test public void rawLinesAreToldApartFromResults() {
        for (String raw : new String[]{"11:20:59 Nút MODE nhấn", "11:20:59 Nút MODE nhả", "11:20:59 Nút MODE (4)",
                "1 Nút GELLY nhả — để xe xử lý", "1 Nút GELLY (4) — để xe xử lý"})
            assertTrue(raw, Config.isRaw(raw));
        for (String result : new String[]{"1 Nút GELLY nhấn — để xe xử lý", "1 Nút MODE bấm 1 lần → Mở App (2)",
                "1 Nút MODE giữ lâu → không làm gì (như xe)", "1 Nút bài kế → YouTube ReVanced",
                "1 Nút bài kế → để xe xử lý (app khác nhấn)", "1 lỗi: java.lang.X: nhả rồi", ""})
            assertFalse(result, Config.isRaw(result));
        assertEquals("2 Nút MODE bấm 1 lần → Như xe",
                Config.lastResult("1 Nút MODE nhấn\n2 Nút MODE bấm 1 lần → Như xe\n3 Nút MODE nhả\n"));
    }

    @Test public void everyRhythmHasItsName() {
        List<String> names = new ArrayList<>();
        for (int ms : new int[]{100, 200, 299, 300, 399, 400, 450, 500, 700, 900}) names.add(Config.windowName(ms));
        assertEquals(Arrays.asList("Rất nhanh", "Rất nhanh", "Rất nhanh", "Nhanh", "Nhanh", "Vừa", "Vừa", "Chậm", "Rất chậm", "Rất chậm"), names);
        assertEquals(300, Config.window(app));
        Config.setWindow(app, 700);
        assertEquals(700, Config.window(app));
    }

    @Test public void logKeepsOnlyRecentLines() throws Exception {
        Config.set(app, "mode", 1, "cam360");
        for (int i = 0; i < 60; i++) click("mode");
        flushLog();
        assertEquals(40, Config.readLog(app).split("\n").length);
    }

    @Test public void keyProcessAnswersPingAndCamera() {
        idle(35_000);
        long now = android.os.SystemClock.elapsedRealtime();
        assertFalse(KeyHook.init(app));
        idle(3_000);
        final int[] code = {0};
        final String[] data = {null};
        app.sendOrderedBroadcast(new Intent(KeyHook.COMMAND).setPackage(app.getPackageName()).putExtra("cmd", "ping"),
                null, new BroadcastReceiver() {
                    @Override public void onReceive(Context c, Intent i) { code[0] = getResultCode(); data[0] = getResultData(); }
                }, null, 0, null, null);
        app.sendBroadcast(new Intent(KeyHook.COMMAND).setPackage(app.getPackageName()).putExtra("cmd", "avm"));
        idle(10);
        assertEquals(1, code[0]);
        assertEquals("" + now, data[0]); // chạy từ lúc nào
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void settingsProcessDoesNotStartKeys() {
        ShadowApplication.setProcessName("com.flyme.auto.keyserver:autokey");
        assertTrue(KeyHook.init(app));
    }

    static final List<String> SCREEN_STARTED = new ArrayList<>();

    /** Màn hình thật, chỉ ghi lại lệnh khởi động dịch vụ (hàm ẩn của Android nên không ghi @Override được). */
    public static class Probe extends SettingsActivity {
        public android.content.ComponentName startServiceAsUser(Intent i, android.os.UserHandle user) {
            SCREEN_STARTED.add(i.getAction() + " " + i.getComponent().getClassName() + " u" + user.hashCode());
            return null;
        }
    }

    /** Mở màn hình, chờ luồng phụ đọc xong cho tới khi thấy chữ cần tìm. */
    SettingsActivity open(String waitFor) {
        SCREEN_STARTED.clear();
        SettingsActivity a = org.robolectric.Robolectric.buildActivity(Probe.class).setup().get();
        waitFor(a.getWindow().getDecorView(), waitFor);
        return a;
    }

    void waitFor(android.view.View root, String text) {
        for (int i = 0; i < 200 && !texts(root).contains(text); i++) {
            try { Thread.sleep(20); } catch (InterruptedException e) { throw new AssertionError(e); }
            idle(20);
        }
        assertTrue(texts(root).toString(), texts(root).contains(text));
    }

    static android.view.View find(android.view.View v, String text) {
        if (v.getVisibility() != android.view.View.VISIBLE) return null;
        if (v instanceof android.widget.TextView && ((android.widget.TextView) v).getText().toString().equals(text)) return v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.view.View f = find(g.getChildAt(i), text);
                if (f != null) return f;
            }
        }
        return null;
    }

    /** Bấm vào chữ: chạy việc của ô bấm được gần nhất bao quanh nó. */
    static void tap(android.view.View root, String text) {
        android.view.View v = find(root, text);
        assertTrue("không thấy " + text + " trong " + texts(root), v != null);
        while (!v.hasOnClickListeners()) v = (android.view.View) v.getParent();
        v.performClick();
    }

    static android.view.View dialog() {
        return org.robolectric.shadows.ShadowDialog.getLatestDialog().getWindow().getDecorView();
    }

    @Test public void screenOpensAndShowsSlots() {
        Config.set(app, "mode", 2, "cam360");
        List<String> shown = texts(open("Mở / tắt camera 360").getWindow().getDecorView());
        assertEquals(shown.toString(), 1, java.util.Collections.frequency(shown, "Đổi nguồn nhạc"));
        assertEquals(shown.toString(), 1, java.util.Collections.frequency(shown, "Về màn hình chính"));
        assertEquals(shown.toString(), 2, java.util.Collections.frequency(shown, "Bấm 1 lần  ·  như xe"));
        assertEquals(shown.toString(), 5, java.util.Collections.frequency(shown, "Chưa gán"));
        assertEquals(shown.toString(), 2, java.util.Collections.frequency(shown, "Giữ nút"));
        assertEquals(shown.toString(), 1, java.util.Collections.frequency(shown, "Không mở gì"));
        assertTrue(shown.toString(), shown.contains("Cài đặt"));
        assertFalse("chưa có bản mới thì không hiện", shown.contains("Có bản mới"));
    }

    @Test public void removedAppStandsOut() {
        set("mode", 1, "app:com.gone/com.gone.Main"); set("home", 2, "cam360");
        android.view.View root = open("App đã gỡ (com.gone)").getWindow().getDecorView();
        int gone = ((android.widget.TextView) find(root, "App đã gỡ (com.gone)")).getCurrentTextColor();
        int fine = ((android.widget.TextView) find(root, "Mở / tắt camera 360")).getCurrentTextColor();
        assertNotEquals(fine, gone);
    }

    @Test public void screenWakesTheKeyPartWhenItIsNotRunning() {
        SettingsActivity a = open("●  Đang khởi động…");
        List<String> once = Arrays.asList("com.geely.action.BOOT_KET_SERVICE_APP com.flyme.auto.keyserver.service.AutoKeyService u0");
        assertEquals(once, SCREEN_STARTED);
        idle(15_000); // không dậy nổi thì mới bảo khởi động lại, và không gọi thêm lần nào
        assertTrue(texts(a.getWindow().getDecorView()).contains("●  Chưa chạy — khởi động lại đầu máy"));
        assertEquals(once, SCREEN_STARTED);
        assertFalse(KeyHook.init(app)); // phần phím chạy rồi
        idle(3_000);
        assertTrue(texts(a.getWindow().getDecorView()).toString().matches(".*●  Đang chạy từ \\d\\d:\\d\\d,.*"));
    }

    @Test public void statusSaysSinceWhenItRuns() {
        assertFalse(KeyHook.init(app));
        long now = System.currentTimeMillis();
        long ago = 5 * 3600_000L + now % 60_000 - 30_000; // giữa phút, khỏi lệch khi test chạy qua phút mới
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMillis(ago));
        open("●  Đang chạy từ " + new java.text.SimpleDateFormat("HH:mm").format(new java.util.Date(now - ago)));
    }

    @Test public void statusSaysTheDayAfterALongSleep() { // xe ngủ chứ không tắt hẳn
        assertFalse(KeyHook.init(app));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofHours(77));
        String day = new java.text.SimpleDateFormat("dd/MM").format(new java.util.Date(System.currentTimeMillis() - 77 * 3600_000L));
        open("●  Đang chạy từ " + day);
    }

    @Test public void startIsLoggedButIsNotAResult() throws Exception {
        assertEquals("Bắt đầu chạy bản 7, 0 giây sau khi bật máy", Config.started(7, 999));
        assertEquals("Bắt đầu chạy bản 7, 35 giây sau khi bật máy", Config.started(7, 35_400));
        assertEquals("Bắt đầu chạy bản 7, 119 giây sau khi bật máy", Config.started(7, 119_999));
        assertEquals("Bắt đầu chạy bản 7, 2 phút sau khi bật máy", Config.started(7, 120_000));
        assertFalse(KeyHook.init(app));
        flushLog();
        String log = Config.readLog(app);
        assertTrue(log, log.trim().matches("\\d\\d:\\d\\d:\\d\\d Bắt đầu chạy bản \\d+, \\d+ (giây|phút) sau khi bật máy"));
        assertTrue(Config.isRaw(log.trim()));
        open("Bấm thử nút trên vô lăng để kiểm tra"); // lời nhắc vẫn còn, không bị dòng này che
        Config.set(app, "mode", 1, "cam360");
        click("mode"); flushLog();
        KeyHook.init(app); flushLog(); // sập rồi tự chạy lại: vẫn hiện lần bấm gần nhất
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.endsWith("Nút MODE bấm 1 lần → Mở / tắt camera 360"));
    }

    @Test public void bootWakesTheKeyPart() { receiverWakes(Intent.ACTION_BOOT_COMPLETED); }

    @Test public void updateWakesTheKeyPart() { receiverWakes(Intent.ACTION_MY_PACKAGE_REPLACED); }

    void receiverWakes(String action) {
        SCREEN_STARTED.clear();
        Context c = new android.content.ContextWrapper(app) {
            public android.content.ComponentName startServiceAsUser(Intent i, android.os.UserHandle user) {
                SCREEN_STARTED.add(i.getAction() + " " + i.getComponent().flattenToString() + " u" + user.hashCode());
                return null;
            }
        };
        new WakeReceiver().onReceive(c, new Intent(action));
        assertEquals(Arrays.asList("com.geely.action.BOOT_KET_SERVICE_APP " + app.getPackageName()
                + "/com.flyme.auto.keyserver.service.AutoKeyService u0"), SCREEN_STARTED);
    }

    @Test public void wakingThatFailsDoesNotCrash() {
        new WakeReceiver().onReceive(new android.content.ContextWrapper(app) {
            public android.content.ComponentName startServiceAsUser(Intent i, android.os.UserHandle user) {
                throw new SecurityException("không cho");
            }
        }, new Intent(Intent.ACTION_BOOT_COMPLETED));
    }

    @Test public void screenLeavesARunningKeyPartAlone() {
        assertFalse(KeyHook.init(app));
        SettingsActivity a = open("Cài đặt");
        idle(20_000);
        assertTrue(texts(a.getWindow().getDecorView()).toString().matches(".*●  Đang chạy từ \\d\\d:\\d\\d,.*"));
        assertTrue(SCREEN_STARTED.isEmpty());
    }

    @Test public void choicesSayWhatTheButtonDoes() throws Exception {
        android.view.View root = open("Đổi nguồn nhạc").getWindow().getDecorView();
        tap(root, "Đổi nguồn nhạc");
        List<String> mode = texts(dialog());
        assertEquals(Arrays.asList("Nút MODE  ·  bấm 1 lần", "Về app trước", "", "Mở / tắt camera 360", "",
                "Về màn hình chính", "", "Đổi nguồn nhạc (như xe)", "✓", "Không làm gì", ""), mode.subList(0, 11));
        tap(dialog(), "Mở / tắt camera 360");
        assertEquals("cam360", Config.get(app, "mode", 1));
        waitFor(root, "Mở / tắt camera 360");

        tap(root, "Về màn hình chính"); // thẻ GELLY bấm 1 lần
        List<String> gelly = texts(dialog());
        assertTrue(gelly.toString(), gelly.containsAll(Arrays.asList("Về màn hình chính (như xe)", "Về app trước")));
        assertFalse(gelly.toString(), gelly.contains("Về màn hình chính"));

        tap(root, "Chưa gán"); // thẻ GELLY bấm 2 lần
        List<String> twice = texts(dialog());
        assertTrue(twice.toString(), twice.contains("Không gán") && !twice.contains("Không làm gì"));
        assertFalse(twice.toString(), twice.toString().contains("như xe")); // xe không có việc riêng cho bấm 2 lần
        tap(dialog(), "Về màn hình chính");
        assertEquals("mac_dinh", Config.get(app, "home", 2));
        for (int i = 0; i < 100 && java.util.Collections.frequency(texts(root), "Về màn hình chính") < 2; i++) { Thread.sleep(20); idle(20); }
        assertEquals(2, java.util.Collections.frequency(texts(root), "Về màn hình chính"));
    }

    @Test public void oldGoHomeSettingOnGellyShowsAsTheCarsOwnJob() {
        Config.set(app, "home", 1, "man_hinh_chinh");
        android.view.View root = open("Về màn hình chính").getWindow().getDecorView();
        tap(root, "Về màn hình chính");
        assertEquals(1, java.util.Collections.frequency(texts(dialog()), "✓"));
    }

    /** Lưới chọn app trong hộp đang mở. */
    static android.widget.GridView grid(android.view.View v) {
        if (v instanceof android.widget.GridView) return (android.widget.GridView) v;
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                android.widget.GridView found = grid(g.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    /** Các app trong lưới. App đang gán (có nền màu) thì có dấu * ở cuối. */
    static List<String> cells() {
        android.widget.GridView grid = grid(dialog());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < grid.getCount(); i++) {
            android.widget.TextView cell = (android.widget.TextView) grid.getAdapter().getView(i, null, grid);
            out.add(cell.getText() + (cell.getBackground() == null ? "" : "*"));
        }
        return out;
    }

    void installLauncherApp(String name, String label) {
        android.content.pm.ActivityInfo a = install(name + "/" + name + ".Main");
        a.nonLocalizedLabel = label;
        shadowOf(app.getPackageManager()).addOrUpdateActivity(a);
        android.content.IntentFilter f = new android.content.IntentFilter(Intent.ACTION_MAIN);
        f.addCategory(Intent.CATEGORY_LAUNCHER);
        shadowOf(app.getPackageManager()).addIntentFilterForActivity(new android.content.ComponentName(name, a.name), f);
    }

    @Test public void appIsAssignedWithTwoTaps() throws Exception {
        installLauncherApp("ban.do", "Bản đồ"); installLauncherApp("am.nhac", "Âm nhạc"); installLauncherApp("zalo", "Zalo");
        SettingsActivity a = open("Chưa gán");
        a.onWindowFocusChanged(true); // màn hình hiện ra là đọc sẵn danh sách app
        for (int i = 0; i < 200 && ((List<?>) field(a, "apps")).isEmpty(); i++) { Thread.sleep(20); idle(20); }
        android.view.View root = a.getWindow().getDecorView();
        tap(root, "Chưa gán"); // GELLY bấm 2 lần
        assertEquals(Arrays.asList("Âm nhạc", "Bản đồ", "Zalo"), cells());
        assertFalse(texts(dialog()).toString(), texts(dialog()).contains("Đang đọc danh sách ứng dụng…"));
        grid(dialog()).performItemClick(null, 1, 1);
        assertEquals("app:ban.do/ban.do.Main", Config.get(app, "home", 2));
        assertFalse(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing());
        waitFor(root, "Mở Bản đồ");
        tap(root, "Mở Bản đồ"); // mở lại thì thấy app đang gán
        assertEquals(Arrays.asList("Âm nhạc", "Bản đồ*", "Zalo"), cells());
        assertFalse(texts(dialog()).contains("✓"));
        tap(dialog(), "Không gán");
        assertEquals("khong", Config.get(app, "home", 2));
        tap(root, "Giữ nút");
        assertEquals("ô khác thì không tô", Arrays.asList("Âm nhạc", "Bản đồ", "Zalo"), cells());
    }

    static Object field(Object of, String name) throws Exception {
        java.lang.reflect.Field f = SettingsActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    /** Ngón tay chạm vào giữa một chữ trên cửa sổ này. */
    void touch(android.view.Window.Callback window, android.view.View root, String text) {
        android.view.View v = find(root, text);
        assertNotNull("không thấy " + text + " trong " + texts(root), v);
        int[] at = new int[2];
        v.getLocationInWindow(at);
        long now = android.os.SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            window.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now + 40, action,
                    at[0] + v.getWidth() / 2f, at[1] + v.getHeight() / 2f, 0));
        }
        idle(0);
    }

    static android.app.Dialog box() { return org.robolectric.shadows.ShadowDialog.getLatestDialog(); }

    @Test public void secondTapOfADoubleTapIsIgnored() {
        SettingsActivity a = open("Chưa gán");
        android.view.View root = a.getWindow().getDecorView();
        idle(500);
        touch(a, root, "Chưa gán");
        android.app.Dialog first = box();
        assertTrue(first.isShowing());
        touch(a, root, "Chưa gán"); // hộp chưa kịp hiện: rơi trúng ô cũ
        idle(1000);
        touch(a, root, "Chưa gán"); // máy chậm, lâu rồi mà hộp vẫn chưa hiện
        assertSame("không mở chồng hai hộp", first, box());
        tap(dialog(), "Đóng"); idle(1000);

        touch(a, root, "Chưa gán");
        touch(box(), dialog(), "Về app trước"); // hộp hiện rồi: rơi trúng một việc
        assertEquals("khong", Config.get(app, "home", 2));
        assertTrue(box().isShowing());
        idle(400);
        touch(box(), dialog(), "Về app trước");
        assertEquals(PREV, Config.get(app, "home", 2));
        android.app.Dialog closed = box();
        assertFalse(closed.isShowing());
        touch(a, root, "Đổi nguồn nhạc"); // hộp vừa đóng: rơi trúng ô nằm dưới nó
        assertSame(closed, box());
        idle(400);
        touch(a, root, "Đổi nguồn nhạc");
        assertNotSame(closed, box());
        tap(dialog(), "Đóng"); idle(400);

        touch(a, root, "Cài đặt"); idle(400);
        touch(box(), dialog(), "Cập nhật");
        touch(box(), dialog(), "Tự cập nhật"); // hộp vừa đổi nội dung
        assertTrue(Config.autoUpdate(app));
        idle(400);
        touch(box(), dialog(), "Tự cập nhật");
        assertFalse(Config.autoUpdate(app));
    }

    @Test public void tappingBeforeTheAppsAreReadStillWorks() throws Exception {
        installLauncherApp("ban.do", "Bản đồ");
        SettingsActivity a = open("Chưa gán");
        tap(a.getWindow().getDecorView(), "Chưa gán");
        assertTrue(texts(dialog()).toString(), texts(dialog()).contains("Đang đọc danh sách ứng dụng…"));
        a.onWindowFocusChanged(true);
        for (int i = 0; i < 200 && grid(dialog()).getCount() == 0; i++) { Thread.sleep(20); idle(20); }
        assertEquals(Arrays.asList("Bản đồ"), cells());
        assertFalse(texts(dialog()).contains("Đang đọc danh sách ứng dụng…"));
    }

    @Test public void settingsBoxHoldsTheRareThings() throws Exception {
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        tap(root, "Cài đặt");
        List<String> all = texts(dialog());
        assertEquals(Arrays.asList("Cài đặt", "Nhịp bấm", "Nhanh  ›", "Cập nhật", "Bản " + Config.version(app) + "  ›",
                "Nhật ký", "›", "Thử mở / tắt camera 360", "", "Thông tin", "›", "Đóng"), all);
        tap(dialog(), "Thử mở / tắt camera 360"); // phần phím chưa chạy thì phải nói
        assertEquals("Phần xử lý phím chưa chạy", ShadowToast.getTextOfLatestToast());
        assertFalse(KeyHook.init(app));
        idle(3_000);
        ShadowToast.reset(); Calls.LOG.clear();
        tap(dialog(), "Thử mở / tắt camera 360"); idle(10);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertNull(ShadowToast.getLatestToast());
    }

    @Test public void aboutBoxNamesTheOwnersAndTheirGroup() {
        tap(open("Cài đặt").getWindow().getDecorView(), "Cài đặt");
        tap(dialog(), "Thông tin");
        assertEquals(Arrays.asList("Thông tin", "Chủ sở hữu và phát triển", "Tống Thanh Tâm + Lê Trung Lực",
                "Nhóm Zalo", "Hội chủ xe Coolray Geely Culy hội", "Phiên bản", "" + Config.version(app), "Đóng"), texts(dialog()));
    }

    @Test public void rhythmIsPickedFromAList() {
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        tap(root, "Cài đặt");
        tap(dialog(), "Nhịp bấm");
        assertEquals(1, java.util.Collections.frequency(texts(dialog()), "✓"));
        List<String> all = texts(dialog());
        assertTrue(all.toString(), all.containsAll(Arrays.asList("Rất nhanh  ·  chờ 0,2 giây", "Nhanh  ·  chờ 0,3 giây",
                "Vừa  ·  chờ 0,4 giây", "Chậm  ·  chờ 0,5 giây", "Rất chậm  ·  chờ 0,7 giây")));
        tap(dialog(), "Rất chậm  ·  chờ 0,7 giây");
        assertEquals(700, Config.window(app));
        assertTrue("quay lại hộp cài đặt, thấy ngay cái vừa chọn", texts(dialog()).contains("Rất chậm  ›"));
    }

    @Test public void logShowsNewestFirstAndFollowsNewPresses() throws Exception {
        Config.set(app, "mode", 1, "cam360");
        click("mode"); idle(1000); flushLog();
        android.view.View root = open("Cài đặt").getWindow().getDecorView();
        watched();
        tap(root, "Cài đặt");
        tap(dialog(), "Nhật ký");
        String before = String.join("|", texts(dialog()));
        assertTrue(before, before.contains("Nút MODE bấm 1 lần → Mở / tắt camera 360"));
        click("home"); idle(1000); flushLog(); idle(6000);
        String text = "";
        for (String t : texts(dialog())) if (t.contains("Nút MODE")) text = t;
        assertTrue(text, text.indexOf("Nút GELLY nhấn") >= 0 && text.indexOf("Nút GELLY nhấn") < text.indexOf("Nút MODE"));
        org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss(); idle(100);
        click("mode"); idle(1000); flushLog(); idle(6000); // hộp đã đóng: không được sập
        boolean found = false;
        for (String t : texts(root)) found |= t.startsWith("Gần nhất") && t.endsWith("Nút MODE bấm 1 lần → Mở / tắt camera 360");
        assertTrue(texts(root).toString(), found);
    }

    static final String MAPS = "app:com.example.maps/com.example.maps.Main";

    @Test public void appOpensWithoutTheSlide() {
        Config.set(app, "mode", 1, MAPS);
        event("mode", 1); // chưa nhả nút đã mở
        int flags = shadowOf(app).getNextStartedActivity().getFlags();
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                | Intent.FLAG_ACTIVITY_NO_ANIMATION, flags);
    }

    @Test public void singlePressWaitsOnlyThreeTenths() {
        Config.set(app, "mode", 1, MAPS);
        Config.set(app, "mode", 2, "cam360");
        event("mode", 1); idle(80); event("mode", 2);
        idle(299);
        assertNull(shadowOf(app).getNextStartedActivity());
        idle(1);
        assertNotNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void logWaitsUntilTheAppIsUp() throws Exception {
        Config.set(app, "mode", 1, MAPS);
        event("mode", 1); idle(80); event("mode", 2);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        idle(900); writerDone();
        assertEquals("", Config.readLog(app).trim());
        idle(100); writerDone();
        String log = Config.readLog(app).trim();
        assertTrue(log, log.matches("\\S+ Nút MODE bấm 1 lần → .*"));
    }

    @Test public void logIsWrittenAtOnceWhenNoAppOpens() throws Exception {
        Config.set(app, "mode", 1, "cam360");
        event("mode", 1); writerDone();
        String log = Config.readLog(app).trim();
        assertTrue(log, log.matches("\\S+ Nút MODE bấm 1 lần → Mở / tắt camera 360"));
    }

    @Test public void wheelPictureFollowsTheFingerWhileTheScreenIsOpen() throws Exception {
        assertFalse(KeyHook.init(app));
        writerDone();
        Config.set(app, "mode", 1, MAPS);
        Config.set(app, "mode", 2, "cam360");
        app.sendBroadcast(new Intent(KeyHook.COMMAND).setPackage(app.getPackageName()).putExtra("cmd", "ping"));
        idle(1);
        event("mode", 1); writerDone();
        assertTrue(Config.readLog(app).trim().endsWith("Nút MODE nhấn"));
        idle(20_000); // đóng màn hình AutoKey lâu rồi
        writerDone();
        String before = Config.readLog(app);
        event("mode", 1); idle(100); event("mode", 2); writerDone();
        assertEquals(before, Config.readLog(app));
        idle(3_000); flushLog();
        assertFalse(Config.readLog(app).substring(before.length()).contains("nhấn"));
    }

    @Test public void failedLogWriteIsNotTheEndOfTheLog() throws Exception {
        java.lang.reflect.Field f = KeyHook.class.getDeclaredField("NOTES");
        f.setAccessible(true);
        KeyHook.note(null, "dòng này không có app để ghi", null); // ghi hỏng
        idle(0); writerDone();
        assertTrue(((List<?>) f.get(null)).isEmpty());
        Config.set(app, "mode", 1, "cam360");
        event("mode", 1); writerDone();
        assertTrue(Config.readLog(app).contains("Nút MODE bấm 1 lần"));
    }

    // ---------------- nạp sẵn app ----------------

    /** Cài app giả có một màn hình và các ContentProvider: "địa chỉ" hoặc "địa chỉ@tiến trình". */
    void installWithProviders(String name, int flags, String... providers) {
        android.content.pm.PackageInfo p = new android.content.pm.PackageInfo();
        p.packageName = name;
        p.applicationInfo = new android.content.pm.ApplicationInfo();
        p.applicationInfo.packageName = p.applicationInfo.processName = name;
        p.applicationInfo.flags = flags;
        android.content.pm.ActivityInfo a = new android.content.pm.ActivityInfo();
        a.packageName = name;
        a.name = name + ".Main";
        a.processName = name;
        a.applicationInfo = p.applicationInfo;
        p.activities = new android.content.pm.ActivityInfo[]{a};
        p.providers = new android.content.pm.ProviderInfo[providers.length];
        for (int i = 0; i < providers.length; i++) {
            String[] at = providers[i].split("@");
            android.content.pm.ProviderInfo info = p.providers[i] = new android.content.pm.ProviderInfo();
            info.packageName = name;
            info.name = name + ".P" + i;
            info.authority = at[0];
            info.processName = at.length > 1 ? at[1] : name;
            info.applicationInfo = p.applicationInfo;
            info.multiprocess = at[0].startsWith("multi");
        }
        shadowOf(app.getPackageManager()).installPackage(p);
    }

    /** Ghi lại các địa chỉ được hỏi tới. */
    static final List<String> ASKED = java.util.Collections.synchronizedList(new ArrayList<>());

    /** Ghi lại lời hỏi thay vì đi hỏi thật. Hỏi kiểu thường là sai: app kia sập thì kéo phần phím sập theo. */
    @org.robolectric.annotation.Implements(android.content.ContentResolver.class)
    public static class Recorder extends org.robolectric.shadows.ShadowContentResolver {
        @org.robolectric.annotation.Implementation
        protected android.content.ContentProviderClient acquireUnstableContentProviderClient(String name) {
            ASKED.add(name);
            if (name.startsWith("sap")) throw new IllegalStateException("app sập lúc nạp");
            return null;
        }

        @org.robolectric.annotation.Implementation
        protected android.content.ContentProviderClient acquireContentProviderClient(String name) {
            ASKED.add("KIỂU THƯỜNG " + name);
            return null;
        }
    }

    List<String> preload(String... names) throws Exception {
        ASKED.clear();
        List<String> actions = new ArrayList<>();
        for (String n : names) actions.add("app:" + n + "/" + n + ".Main");
        Preloader.start(app, actions);
        joinPreloader();
        return new ArrayList<>(ASKED);
    }

    @Test public void preloadAsksOneProviderInTheScreensOwnProcess() throws Exception {
        installWithProviders("com.a", 0, "khac@com.a:push", "multi.a", "dung.a;dung.b", "thua.a");
        installWithProviders("com.b", 0, "b.kho");
        assertEquals(Arrays.asList("dung.a", "b.kho"), preload("com.a", "com.b"));
    }

    @Test public void preloadLeavesStoppedMissingAndProviderlessAppsAlone() throws Exception {
        installWithProviders("com.dung", android.content.pm.ApplicationInfo.FLAG_STOPPED, "dung.kho");
        installWithProviders("com.khongco", 0);
        installWithProviders("com.b", 0, "b.kho");
        assertEquals(Arrays.asList("b.kho"), preload("com.dung", "com.dago", "com.khongco", "com.b"));
    }

    @Test public void preloadGoesOnAfterAnAppCrashes() throws Exception {
        installWithProviders("com.sap", 0, "sap.kho");
        installWithProviders("com.b", 0, "b.kho");
        assertEquals(Arrays.asList("sap.kho", "b.kho"), preload("com.sap", "com.b"));
    }

    @Test public void preloadIsSkippedWhenMemoryIsLow() throws Exception {
        installWithProviders("com.b", 0, "b.kho");
        android.app.ActivityManager.MemoryInfo low = new android.app.ActivityManager.MemoryInfo();
        low.lowMemory = true;
        shadowOf(app.getSystemService(android.app.ActivityManager.class)).setMemoryInfo(low);
        assertEquals(Arrays.asList(), preload("com.b"));
    }

    @Test public void everyAssignedAppIsListedOnce() {
        Config.set(app, "home", 2, MAPS);
        Config.set(app, "home", 3, "cam360");
        Config.set(app, "mode", 1, "app:x/x.Y");
        Config.set(app, "mode", 3, MAPS);
        Config.set(app, "home", 0, "app:giu/giu.Y");
        Config.setStartApp(app, "app:luc.may.len/x.Y"); // lúc nạp sẵn thì nó đã mở rồi
        assertEquals(Arrays.asList("app:x/x.Y", MAPS, "app:giu/giu.Y"), new ArrayList<>(Config.apps(app)));
    }

    void joinPreloader() throws Exception {
        for (Thread t : Thread.getAllStackTraces().keySet()) if (t.getName().equals("autokey-nap-san")) t.join(10_000);
    }

    @Test public void keyPartPreloadsOnlyAfterTheMachineIsUp() throws Exception {
        installWithProviders("com.b", 0, "b.kho");
        Config.set(app, "home", 2, "app:com.b/com.b.Main");
        org.robolectric.shadows.ShadowSystemProperties.override("sys.boot_completed", "0");
        ASKED.clear();
        assertFalse(KeyHook.init(app));
        idle(50_000); joinPreloader();
        assertEquals(Arrays.asList(), ASKED);
        org.robolectric.shadows.ShadowSystemProperties.override("sys.boot_completed", "1");
        idle(20_000); joinPreloader();
        assertEquals(Arrays.asList("b.kho"), ASKED);
        idle(200_000); joinPreloader(); // chỉ một lần, không lặp
        assertEquals(Arrays.asList("b.kho"), ASKED);
    }

    // ---------------- giữ nút ----------------

    void set(String key, int clicks, String action) { Config.set(app, key, clicks, action); }
    static final int HOLD = 0;

    @Test public void holdActsWhileTheKeyIsStillDown() {
        set("home", HOLD, "cam360");
        event("home", 1); idle(699);
        assertTrue(Calls.LOG.isEmpty());
        idle(1);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        idle(3000); event("home", 2); idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertEquals(Arrays.asList(true, true), claims);
    }

    @Test public void shortPressWithHoldAssignedActsOnRelease() throws Exception {
        set("mode", HOLD, "cam360"); set("mode", 1, MAPS);
        event("mode", 1); idle(150);
        assertNull(shadowOf(app).getNextStartedActivity());
        event("mode", 2); // nhả tay là mở liền, không chờ thêm
        assertNotNull(shadowOf(app).getNextStartedActivity());
        idle(3000); flushLog();
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Calls.LOG.isEmpty());
        assertTrue(Config.readLog(app).contains("Nút MODE bấm 1 lần → "));
    }

    @Test public void holdLivesTogetherWithOneTwoAndThreePresses() throws Exception {
        set("mode", 1, "app:mot/mot.A"); set("mode", 2, "app:hai/hai.A"); set("mode", 3, "app:ba/ba.A"); set("mode", HOLD, "app:giu/giu.A");
        for (String[] t : new String[][]{{"1", "mot"}, {"2", "hai"}, {"3", "ba"}}) {
            for (int i = 0; i < Integer.parseInt(t[0]); i++) click("mode");
            idle(3000);
            assertEquals(t[1], shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
            assertNull(shadowOf(app).getNextStartedActivity());
        }
        event("mode", 1); idle(2000); event("mode", 2); idle(3000);
        assertEquals("giu", shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        assertNull(shadowOf(app).getNextStartedActivity());
        flushLog();
        assertTrue(Config.lastResult(Config.readLog(app)).contains("Nút MODE giữ → "));
    }

    @Test public void secondPressHeldDownIsStillTwoPresses() {
        set("mode", 2, "cam360"); set("mode", HOLD, MAPS);
        click("mode"); event("mode", 1);
        assertEquals(Arrays.asList("avm"), Calls.LOG); // đủ 2 lần là làm ngay
        idle(2000); event("mode", 2); idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void onlyHoldAssignedKeepsTheCarsJobForShortPresses() {
        set("mode", HOLD, "cam360");
        click("mode");
        assertEquals(Arrays.asList("mode:1", "mode:2"), Calls.LOG);
        event("mode", 1); idle(1500); event("mode", 2); idle(1000);
        assertEquals(Arrays.asList("mode:1", "mode:2", "avm"), Calls.LOG);
        set("mode", HOLD, "khong"); // bỏ gán: trả nút lại cho xe
        click("mode");
        assertEquals(false, claims.get(claims.size() - 1));
    }

    @Test public void carSayingClickInsteadOfReleaseIsNotAHold() {
        set("home", HOLD, MAPS); set("home", 1, "cam360");
        event("home", 1); idle(120); event("home", 3); idle(3000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        assertNull(shadowOf(app).getNextStartedActivity());
        event("home", 1); idle(120); event("home", 2); event("home", 3); idle(3000); // báo cả hai: tính một lần
        assertEquals(Arrays.asList("avm", "avm"), Calls.LOG);
        event("home", 3); idle(3000); // báo lẻ loi: bỏ qua
        assertEquals(Arrays.asList("avm", "avm"), Calls.LOG);
    }

    @Test public void clickAfterReleaseDoesNotCountTwice() {
        set("mode", 2, "cam360");
        for (int i = 0; i < 2; i++) { event("mode", 1); idle(60); event("mode", 2); idle(5); event("mode", 3); idle(80); }
        idle(2000);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    // ---------------- bấm lại để về app trước ----------------

    /** Các chồng app đang mở, như Android trả lời: trên cùng đứng đầu. null = hỏi là lỗi. */
    static List<Object> stacks = new ArrayList<>();
    static final List<Integer> moved = new ArrayList<>();
    static final int STANDARD = 1, HOME_TYPE = 2, RECENTS = 3, FULL = 1, PINNED = 2, SPLIT = 3;

    /** Android trả lời theo danh sách ở trên, và ghi lại app nào được gọi lên trước. */
    @org.robolectric.annotation.Implements(android.app.ActivityManager.class)
    public static class FakeManager extends org.robolectric.shadows.ShadowActivityManager {
        @org.robolectric.annotation.Implementation
        protected static android.app.IActivityManager getService() {
            try {
                Class<?> type = Class.forName("android.app.IActivityManager");
                return (android.app.IActivityManager) java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
                    if (method.getName().equals("getAllStackInfos")) {
                        if (stacks == null) throw new SecurityException("không cho hỏi");
                        return stacks;
                    }
                    if (method.getName().equals("moveTaskToFront")) moved.add((Integer) args[0]);
                    Class<?> r = method.getReturnType();
                    return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == long.class ? (Object) 0L : null;
                });
            } catch (ClassNotFoundException e) {
                throw new AssertionError(e);
            }
        }
    }

    static Object stack(int id, String app, int type, int mode, int display, int user, String top) throws Exception {
        Class<?> c = Class.forName("android.app.ActivityManager$StackInfo");
        Object s = c.getConstructor().newInstance();
        c.getField("taskIds").set(s, new int[]{id + 1000, id});
        c.getField("taskNames").set(s, new String[]{"duoi/duoi.A", app + "/" + app + ".Main"});
        c.getField("taskUserIds").set(s, new int[]{77, user});
        c.getField("topActivity").set(s, top == null ? null : android.content.ComponentName.unflattenFromString(top));
        c.getField("displayId").set(s, display);
        Object w = android.content.res.Configuration.class.getField("windowConfiguration").get(c.getField("configuration").get(s));
        w.getClass().getMethod("setWindowingMode", int.class).invoke(w, mode);
        w.getClass().getMethod("setActivityType", int.class).invoke(w, type);
        return s;
    }

    static Object full(int id, String app) throws Exception { return stack(id, app, STANDARD, FULL, 0, 0, app + "/" + app + ".Main"); }
    static Object home(int id) throws Exception { return stack(id, "nha", HOME_TYPE, FULL, 0, 0, "nha/nha.Launcher"); }
    void showing(Object... s) { stacks = new ArrayList<>(Arrays.asList(s)); }

    static final String M = "com.example.maps";

    /** Bấm MODE một cái, trả về việc nó làm. */
    String press() {
        moved.clear(); Calls.LOG.clear();
        event("mode", 1); idle(60); event("mode", 2); idle(10);
        Intent i = shadowOf(app).getNextStartedActivity();
        assertNull(shadowOf(app).getNextStartedActivity());
        String did = i != null ? "mở " + i.getComponent().getPackageName() : "";
        for (int id : moved) did += "về " + id;
        for (String call : Calls.LOG) did += call;
        return did;
    }

    @Test public void pressingAgainGoesBackToTheAppBeneath() throws Exception {
        installWithProviders("ban.do", 0);
        set("mode", 1, MAPS);
        showing(full(5, "ban.do"), home(1));
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(5000);
        assertEquals("về 5", press());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.contains("Nút MODE bấm 1 lần → Về ") && !last.contains("Mở"));
        showing(full(5, "ban.do"), full(9, M), home(1));
        idle(5000);
        assertEquals("mở " + M, press());
    }

    @Test public void pressingAgainGoesHomeWhenHomeIsBeneath() throws Exception {
        set("mode", 1, MAPS);
        showing(full(9, M), home(1), full(5, "ban.do"));
        assertEquals("home:1", press());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.endsWith("Nút MODE bấm 1 lần → Về màn hình chính"));
    }

    @Test public void onlyWhatIsReallyOnTheMainScreenCounts() throws Exception {
        set("mode", 1, MAPS);
        Object pip = stack(7, "phim", STANDARD, PINNED, 0, 0, "phim/phim.A");
        Object cluster = stack(8, "dong.ho", STANDARD, FULL, 2, 0, "dong.ho/dong.ho.A");
        Object other = stack(6, "nguoi.khac", STANDARD, FULL, 0, 10, "nguoi.khac/nguoi.khac.A");
        Object recents = stack(4, "he.thong", RECENTS, FULL, 0, 0, "he.thong/he.thong.A");
        Object empty = stack(3, "rong", STANDARD, FULL, 0, 0, null);
        showing(cluster, pip, empty, full(9, M), other, recents, full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
        idle(5000);
        showing(recents, full(9, M), full(5, "ban.do"), home(1)); // đang ở danh sách app gần đây
        assertEquals("mở " + M, press());
        idle(5000);
        showing(stack(9, M, STANDARD, PINNED, 0, 0, M + "/x.A"), full(5, "ban.do"), home(1)); // app đang thu nhỏ trên góc
        assertEquals("mở " + M, press());
        idle(5000);
        showing(stack(9, M, STANDARD, SPLIT, 0, 0, M + "/x.A"), full(5, "ban.do"), home(1)); // đang chia đôi màn hình
        assertEquals("mở " + M, press());
        idle(5000);
        showing(cluster, full(9, M)); // dưới không còn gì
        assertEquals("mở " + M, press());
    }

    @Test public void innerScreensAndSecondWindowsBelongToTheApp() throws Exception {
        set("mode", 1, MAPS);
        showing(stack(9, M, STANDARD, FULL, 0, 0, "dang.nhap/dang.nhap.A"), full(5, "ban.do"), home(1)); // hộp đăng nhập của app khác
        assertEquals("về 5", press());
        idle(5000);
        showing(full(9, M), full(11, M), full(5, "ban.do"), home(1)); // app mở hai cửa sổ
        assertEquals("về 5", press());
    }

    @Test public void hurriedPressesDoNotBounceBack() throws Exception {
        set("mode", 1, MAPS);
        showing(full(5, "ban.do"), home(1));
        assertEquals("mở " + M, press()); // app chưa mở sẵn: hiện lâu
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(2700);
        assertEquals("mở " + M, press()); // 2,8 giây, tưởng chưa ăn nên bấm nữa
        idle(200);
        assertEquals("về 5", press()); // quá 3 giây tính từ lần đầu
        showing(full(5, "ban.do"), full(9, M), home(1));
        idle(100);
        assertEquals("về 5", press()); // lỡ tay bấm đôi: không mở lại
        idle(900);
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(700);
        assertEquals("mở " + M, press());
        idle(170);
        assertEquals("về 5", press()); // app đã mở sẵn thì chỉ chờ 1 giây
    }

    @Test public void twoKeysTwoAppsEachGoBackToTheOther() throws Exception {
        set("mode", 1, MAPS); set("home", 1, "app:phim/phim.A");
        showing(full(5, "phim"), full(9, M), home(1));
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "phim"), home(1));
        idle(200);
        event("home", 1); event("home", 2);
        assertEquals("phim", shadowOf(app).getNextStartedActivity().getComponent().getPackageName());
        showing(full(5, "phim"), full(9, M), home(1));
        idle(200);
        assertEquals("mở " + M, press());
    }

    @Test public void goingHomeByKeyForgetsTheLastPress() throws Exception {
        set("mode", 1, MAPS); set("home", 1, "man_hinh_chinh");
        showing(full(9, M), full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
        event("home", 1); event("home", 2); idle(100);
        showing(home(1), full(5, "ban.do"), full(9, M));
        assertEquals("mở " + M, press());
    }

    @Test public void appUnderTheCameraIsShownNotLeft() throws Exception {
        set("mode", 1, MAPS);
        showing(full(9, M), full(5, "ban.do"), home(1));
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        assertEquals("mở " + M + "avm", press());
        idle(5000);
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        com.flyme.auto.keyserver.manager.AVMManager.sdk = 1;
        assertEquals("mở " + M, press());
        idle(5000);
        com.flyme.auto.keyserver.manager.AVMManager.sdk = 0;
        assertEquals("về 5", press());
    }

    @Test public void openingAnAppOrGoingHomeClosesTheCameraOnTop() throws Exception {
        set("mode", 1, MAPS); set("mode", 2, "man_hinh_chinh"); set("home", 2, "cam360");
        showing(home(1));
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        click("mode"); idle(5000);
        assertNotNull(shadowOf(app).getNextStartedActivity());
        assertEquals(Arrays.asList("avm"), Calls.LOG);
        Calls.LOG.clear();
        click("mode"); click("mode"); idle(5000);
        assertEquals(Arrays.asList("home:1", "avm"), Calls.LOG);
        Calls.LOG.clear();
        click("home"); idle(5000); // như xe, vì GELLY có gán ô khác
        assertEquals(Arrays.asList("home:1", "avm"), Calls.LOG);
        Calls.LOG.clear();
        Calls.canStart = false; // đang lùi: phải thấy camera
        click("home"); idle(5000);
        assertEquals(Arrays.asList("home:1"), Calls.LOG);
        Calls.LOG.clear();
        Calls.canStart = true;
        com.flyme.auto.keyserver.manager.AVMManager.shown = false; // camera tắt sẵn thì không được bật lên
        click("mode"); idle(5000); click("home"); idle(5000);
        assertEquals(Arrays.asList("home:1"), Calls.LOG);
    }

    @Test public void missingAppLeavesTheCameraOn() {
        set("mode", 1, "app:khong.co/khong.co.App");
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        click("mode"); idle(5000);
        assertTrue(Calls.LOG.toString(), Calls.LOG.isEmpty());
    }

    @Test public void reversingBlocksBothWaysAndSaysSo() throws Exception {
        set("mode", 1, MAPS);
        showing(full(9, M), full(5, "ban.do"), home(1));
        Calls.canStart = false;
        assertEquals("", press());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.endsWith("Nút MODE bấm 1 lần → đang lùi xe, không mở app"));
        assertNull("đang nhìn camera lùi, đừng hiện gì đè lên", ShadowToast.getLatestToast());
        Calls.canStart = true;
        assertEquals("về 5", press()); // hết lùi là bấm được ngay
    }

    @Test public void unknownScreenStillOpensTheApp() throws Exception {
        set("mode", 1, MAPS);
        stacks = null;
        assertEquals("mở " + M, press());
        idle(5000);
        stacks = new ArrayList<>();
        assertEquals("mở " + M, press());
    }

    @Test public void holdAndDoublePressGoBackToo() throws Exception {
        set("mode", HOLD, MAPS); set("home", 2, MAPS);
        showing(full(9, M), full(5, "ban.do"), home(1));
        event("mode", 1); idle(700); event("mode", 2);
        assertEquals(Arrays.asList(5), moved);
        idle(5000); moved.clear();
        click("home"); click("home"); idle(1000);
        assertEquals(Arrays.asList(5), moved);
    }

    // ---------------- việc "Về app trước" ----------------

    static final String PREV = "app_truoc";

    String lastLogged() throws Exception {
        flushLog();
        return Config.lastResult(Config.readLog(app));
    }

    @Test public void previousAppIsTheOneSeenBefore() throws Exception {
        installWithProviders("ban.do", 0);
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), full(3, "phim"), home(1));
        assertEquals("về 5", press());
        assertTrue(lastLogged(), lastLogged().contains("Nút MODE bấm 1 lần → Về "));
        showing(full(5, "ban.do"), full(9, M), full(3, "phim"), home(1));
        idle(1000);
        assertEquals("về 9", press()); // bấm nữa thì qua lại giữa hai app
    }

    @Test public void previousAppLooksPastTheHomeScreen() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), home(1), full(5, "ban.do"));
        assertEquals("về 5", press());
        idle(1000);
        showing(home(1), full(5, "ban.do"), full(9, M)); // đang ở màn hình chính: app xem gần nhất
        assertEquals("về 5", press());
    }

    @Test public void withoutAnotherAppItGoesHomeAndAtHomeItSaysSo() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), home(1));
        assertEquals("home:1", press());
        assertTrue(lastLogged(), lastLogged().endsWith("Nút MODE bấm 1 lần → Về màn hình chính"));
        idle(1000);
        showing(home(1));
        assertNull(ShadowToast.getLatestToast());
        assertEquals("", press());
        assertTrue(lastLogged(), lastLogged().endsWith("Nút MODE bấm 1 lần → chưa có app nào để về"));
        assertEquals("Chưa có app nào để về", ShadowToast.getTextOfLatestToast());
        idle(1000);
        showing(full(9, M)); // không thấy cả màn hình chính
        assertEquals("", press());
        idle(1000);
        stacks = null; // hỏi không được
        assertEquals("", press());
    }

    @Test public void previousAppSkipsWhatIsNotAnotherAppOnTheMainScreen() throws Exception {
        set("mode", 1, PREV);
        Object pip = stack(7, "phim", STANDARD, PINNED, 0, 0, "phim/phim.A");
        Object cluster = stack(8, "dong.ho", STANDARD, FULL, 2, 0, "dong.ho/dong.ho.A");
        Object other = stack(6, "nguoi.khac", STANDARD, FULL, 0, 10, "nguoi.khac/nguoi.khac.A");
        Object recents = stack(4, "he.thong", RECENTS, FULL, 0, 0, "he.thong/he.thong.A");
        showing(cluster, pip, full(9, M), full(11, M), other, recents, full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
    }

    @Test public void hurriedPreviousPressesDoNotBounceBack() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), home(1));
        assertEquals("về 5", press());
        showing(full(5, "ban.do"), full(9, M), home(1));
        idle(200);
        assertEquals("về 5", press()); // tưởng chưa ăn nên bấm nữa
        idle(700);
        assertEquals("về 9", press());
    }

    @Test public void previousAppOnHoldNextToAnAppOnOnePress() throws Exception {
        set("mode", 1, MAPS); set("mode", HOLD, PREV);
        showing(full(5, "ban.do"), home(1));
        assertEquals("mở " + M, press());
        showing(full(9, M), full(5, "ban.do"), home(1));
        idle(100); moved.clear();
        event("mode", 1); idle(700); event("mode", 2); // khác cử chỉ thì không phải bấm đôi, về liền
        assertEquals(Arrays.asList(5), moved);
        assertTrue(lastLogged(), lastLogged().contains("Nút MODE giữ → Về "));
    }

    @Test public void reversingBlocksPreviousAppToo() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), home(1));
        Calls.canStart = false;
        assertEquals("", press());
        assertTrue(lastLogged(), lastLogged().endsWith("đang lùi xe, không mở app"));
    }

    @Test public void previousAppClosesTheCameraThatCoversTheApp() throws Exception {
        set("mode", 1, PREV);
        showing(full(9, M), full(5, "ban.do"), home(1));
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        assertEquals("avm", press());
        assertTrue(lastLogged(), lastLogged().endsWith("Nút MODE bấm 1 lần → Mở / tắt camera 360"));
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        idle(1000);
        assertEquals("về 5", press());
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        Calls.canStart = false; // camera lùi thì không được tắt
        Calls.LOG.clear(); idle(1000);
        assertEquals("", press());
        assertTrue(Calls.LOG.toString(), Calls.LOG.isEmpty());
    }

    @Test public void keysWorkEvenWhenTheVersionCannotBeRead() throws Exception {
        shadowOf(app.getPackageManager()).getInternalMutablePackageInfo(app.getPackageName()); // có sẵn thì mới xóa được
        android.content.Context broken = new android.content.ContextWrapper(app) {
            @Override public android.content.pm.PackageManager getPackageManager() { throw new IllegalStateException("chưa sẵn sàng"); }
        };
        assertFalse(KeyHook.init(broken));
        set("mode", 1, "app:x.y/x.y.Main");
        app.sendBroadcast(new Intent(KeyHook.COMMAND).setPackage(app.getPackageName()).putExtra("cmd", "avm"));
        shadowOf(android.os.Looper.getMainLooper()).idle();
        assertTrue(Calls.LOG.toString(), Calls.LOG.contains("avm"));
    }

    @Test public void previousAppIsNotOfferedForStartUp() throws Exception {
        android.view.View root = open("Không mở gì").getWindow().getDecorView();
        tap(root, "Lúc máy lên");
        assertFalse(texts(dialog()).contains("Về app trước"));
        tap(root, "Đổi nguồn nhạc");
        tap(dialog(), "Về app trước");
        assertEquals(PREV, Config.get(app, "mode", 1));
        waitFor(root, "Về app trước");
    }

    // ---------------- tự mở app lúc máy lên ----------------

    static final String DONE = "sys.autokey.da_mo";

    static String done() throws Exception {
        return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, DONE);
    }

    void booted(boolean yes) { org.robolectric.shadows.ShadowSystemProperties.override("sys.boot_completed", yes ? "1" : "0"); }

    String opened() {
        Intent i = shadowOf(app).getNextStartedActivity();
        return i == null ? null : i.getComponent().getPackageName();
    }

    /** Phần phím bắt đầu chạy khi máy mới bật được 30 giây. */
    void startEarly() throws Exception {
        long up = android.os.SystemClock.elapsedRealtime();
        assertTrue("đồng hồ giả đã chạy " + up, up < 200_000);
        assertFalse(KeyHook.init(app));
    }

    @Test public void chosenAppOpensOnceAfterTheMachineIsUp() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(false); showing(home(1));
        startEarly();
        idle(40_000);
        assertNull(opened());
        booted(true);
        idle(2_000);
        assertNull(opened()); // máy vừa lên: chờ màn hình chính yên đã
        idle(3_000);
        assertEquals(M, opened());
        assertEquals("1", done());
        showing(full(9, M), home(1));
        idle(120_000); flushLog();
        assertNull(opened());
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.contains(" Máy lên → "));
        assertFalse(KeyHook.init(app)); // phần phím chạy lại giữa chừng
        idle(60_000);
        assertNull(opened());
    }

    @Test public void nothingChosenOpensNothingEvenIfChosenLater() throws Exception {
        booted(true); showing(home(1));
        startEarly(); idle(10_000);
        assertNull(opened());
        assertEquals("1", done());
        Config.setStartApp(app, MAPS); // vừa chọn xong thì để lần sau
        assertFalse(KeyHook.init(app));
        idle(60_000);
        assertNull(opened());
    }

    @Test public void waitsForUnlockAndForTheRealHomeScreen() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true);
        unlocked(false);
        showing(stack(1, "com.android.settings", HOME_TYPE, FULL, 0, 0, "com.android.settings/com.android.settings.FallbackHome"));
        startEarly(); idle(20_000);
        assertNull(opened());
        unlocked(true);
        idle(20_000);
        assertNull(opened());
        showing(home(1));
        idle(5_000);
        assertEquals(M, opened());
    }

    @Test public void reversingOrWatchingTheCameraComesFirst() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        Calls.canStart = false;
        startEarly(); idle(60_000);
        assertNull(opened());
        assertEquals("", done());
        Calls.canStart = true;
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        idle(60_000);
        assertNull(opened());
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        idle(2_000);
        assertEquals(M, opened());
        flushLog();
        String log = Config.readLog(app);
        assertEquals(log, 2, log.split("Máy lên → chờ lùi xe hoặc tắt camera xong mới mở app").length); // ghi một lần thôi
        assertTrue(log, log.trim().split("\n")[log.trim().split("\n").length - 1].contains("Máy lên → Mở "));
    }

    @Test public void pressingAKeyFirstCancelsIt() throws Exception {
        Config.setStartApp(app, MAPS);
        set("mode", 1, "app:phim/phim.A");
        booted(true); showing(home(1));
        startEarly(); idle(1_000);
        event("mode", 1); event("mode", 2);
        assertEquals("phim", opened());
        idle(120_000);
        assertNull(opened());
        assertEquals("1", done());
    }

    @Test public void theCarsOwnHomeKeyCancelsItToo() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        startEarly(); idle(4_000);
        assertEquals(M, opened());
        event("home", 1); // chưa gán: xe về màn hình chính
        assertEquals(false, claims.get(0));
        idle(120_000);
        assertNull(opened()); // không mở đè lên lần nữa
    }

    @Test public void cameraKeyDoesNotCancelIt() throws Exception {
        Config.setStartApp(app, MAPS);
        set("mode", 1, "cam360");
        booted(true); showing(home(1));
        startEarly(); idle(1_000);
        event("mode", 1); event("mode", 2);
        com.flyme.auto.keyserver.manager.AVMManager.shown = true;
        idle(30_000);
        assertNull(opened());
        com.flyme.auto.keyserver.manager.AVMManager.shown = false;
        idle(2_000);
        assertEquals(M, opened());
    }

    @Test public void lateHomeScreenIsCoveredAgainOnlyOnce() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        startEarly(); idle(4_000);
        assertEquals(M, opened());
        idle(5_000); // màn hình chính lên trễ, vẫn đang đè
        assertEquals(M, opened());
        idle(120_000);
        assertNull(opened());
    }

    @Test public void keyPartRestartingLaterOpensNothing() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        idle(10 * 60_000);
        assertFalse(KeyHook.init(app));
        idle(60_000);
        assertNull(opened());
    }

    /** Đã báo cho phần tự cập nhật mấy lần là máy vừa thức dậy. */
    int updateCalls() {
        int n = 0;
        for (Intent i : shadowOf(app).getBroadcastIntents()) {
            if (i.getComponent() != null && i.getComponent().getClassName().equals(WakeReceiver.class.getName())) n++;
        }
        return n;
    }

    @Test public void wakingFromRealSleepOpensIt() throws Exception {
        Config.setStartApp(app, MAPS);
        booted(true); showing(home(1));
        startEarly(); idle(4_000);
        assertEquals(M, opened());
        showing(full(9, M), home(1)); idle(60_000);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(10_000);
        assertNull(opened()); // chỉ tắt rồi bật màn hình
        // Đồng hồ giả quên khoảng ngủ mỗi khi cho giờ trôi, nên báo sáng màn hình ngay lúc vừa thức.
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(59));
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(0); idle(10_000);
        assertNull(opened());
        assertEquals("ngủ ngắn thì không cài bản mới", 0, updateCalls());
        reset(Startup.class, "slept", 0L);
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofHours(9));
        idle(0);
        assertNull(opened()); // chưa sáng màn hình
        showing(full(5, "ban.do"), full(9, M), home(1));
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(0);
        assertNull(opened()); // vừa sáng: chờ yên đã
        idle(3_000);
        assertEquals(M, opened());
        assertEquals("phải mở xong app đã", 0, updateCalls());
        idle(7_000);
        assertEquals(1, updateCalls());
        flushLog();
        String last = Config.lastResult(Config.readLog(app));
        assertTrue(last, last.contains(" Máy thức dậy → "));
        idle(60_000);
        reset(Startup.class, "slept", 0L);
        app.sendBroadcast(new Intent(Intent.ACTION_SCREEN_ON)); idle(10_000);
        assertNull(opened());
        assertEquals(1, updateCalls());
    }

    @Test public void removedStartAppDoesNotCrash() throws Exception {
        Config.setStartApp(app, "app:com.gone/com.gone.Main");
        booted(true); showing(home(1));
        startEarly(); idle(60_000); flushLog();
        assertTrue(Config.readLog(app).contains("Máy lên → App đã gỡ (com.gone)"));
        set("mode", 1, "cam360");
        event("mode", 1);
        assertEquals(Arrays.asList("avm"), Calls.LOG);
    }

    @Test public void startAppIsChosenOnTheScreen() throws Exception {
        installWithProviders("com.b", 0, "b.kho");
        android.view.View root = open("Không mở gì").getWindow().getDecorView();
        tap(root, "Lúc máy lên");
        List<String> shown = texts(dialog());
        assertEquals(Arrays.asList("Lúc máy lên", "Không mở gì", "✓",
                "Màn hình chính hiện vài giây là mở. Đang lùi thì lùi xong mới mở."), shown.subList(0, 4));
        Config.setStartApp(app, "app:com.b/com.b.Main");
        tap(root, "Lúc máy lên");
        tap(dialog(), "Không mở gì");
        assertEquals("khong", Config.startApp(app));
    }

    @Test public void holdIsChosenOnTheScreen() {
        android.view.View root = open("Giữ nút").getWindow().getDecorView();
        tap(root, "Giữ nút"); // thẻ đầu tiên là của GELLY
        List<String> shown = texts(dialog());
        assertTrue(shown.toString(), shown.containsAll(Arrays.asList("Nút GELLY  ·  giữ nút", "Không gán",
                "Giữ 0,7 giây. Gán ô này thì bấm 1 lần phải nhả tay ra mới làm.")));
        tap(dialog(), "Mở / tắt camera 360");
        assertEquals("cam360", Config.get(app, "home", HOLD));
        assertEquals("cam360", android.provider.Settings.Global.getString(app.getContentResolver(), "autokey_home_giu"));
        waitFor(root, "Mở / tắt camera 360");
    }

    /** Những chữ đang hiện trên màn hình, từ trên xuống. */
    static List<String> texts(android.view.View v) {
        List<String> out = new ArrayList<>();
        if (v.getVisibility() != android.view.View.VISIBLE) return out;
        if (v instanceof android.widget.TextView) out.add(((android.widget.TextView) v).getText().toString());
        if (v instanceof android.view.ViewGroup) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) out.addAll(texts(g.getChildAt(i)));
        }
        return out;
    }
}
