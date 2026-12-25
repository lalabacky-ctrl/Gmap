package vn.cockpit.keyhook;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.os.Looper;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;

/** Tự cập nhật, với hai "GitHub" giả ngay trên máy. */
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28, shadows = UpdateTest.FakeSession.class)
public class UpdateTest {
    static final int NOW = 100;
    Application app;
    Server first, second;
    /** Đường dẫn -> nội dung, không có thì trả 404. */
    final Map<String, byte[]> files = new ConcurrentHashMap<>();
    final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    static final List<String> committed = Collections.synchronizedList(new ArrayList<>());
    static final Map<Integer, ByteArrayOutputStream> written = new ConcurrentHashMap<>();
    static volatile boolean commitThrows;

    /** Phiên cài giả: giữ lại những gì được ghi vào. */
    @Implements(PackageInstaller.Session.class)
    public static class FakeSession extends ShadowPackageInstaller.ShadowSession {
        ByteArrayOutputStream out;
        @Implementation protected OutputStream openWrite(String name, long offset, long size) { return out = new ByteArrayOutputStream(); }
        @Implementation protected void fsync(OutputStream o) { if (o != out) throw new IllegalArgumentException(); }
        @Implementation protected void commit(IntentSender s) {
            if (commitThrows) throw new IllegalStateException("Android không nhận");
            committed.add(sha(out.toByteArray()));
        }
        @Implementation protected void close() {}
    }

    static String sha(byte[] b) {
        try {
            StringBuilder s = new StringBuilder();
            for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x));
            return s.toString();
        } catch (Exception e) { throw new AssertionError(e); }
    }

    /** Máy chủ HTTP tí hon: mỗi kết nối trả lời một câu rồi đóng. */
    class Server extends Thread {
        final ServerSocket socket = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        final String prefix;
        Server(String prefix) throws IOException { this.prefix = prefix; setDaemon(true); start(); }
        int port() { return socket.getLocalPort(); }
        void stop(int ignored) throws Exception { socket.close(); join(5000); assertFalse(isAlive()); }
        @Override public void run() {
            while (true) {
                try (Socket s = socket.accept()) {
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
                    String path = prefix + in.readLine().split(" ")[1], agent = "", accept = "";
                    for (String h; !(h = in.readLine()).isEmpty(); ) {
                        if (h.startsWith("User-Agent: ")) agent = h.substring(12);
                        if (h.startsWith("Accept: ")) accept = h.substring(8);
                    }
                    asked.add(path + " " + agent + " " + accept);
                    byte[] b = files.get(path);
                    OutputStream out = s.getOutputStream();
                    out.write(((b == null ? "HTTP/1.1 404 Not Found" : "HTTP/1.1 200 OK") + "\r\nContent-Length: "
                            + (b == null ? 0 : b.length + cut) + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                    if (b != null) out.write(b);
                    out.flush();
                } catch (IOException e) {
                    if (socket.isClosed()) return;
                }
            }
        }
    }
    /** Khai dài hơn thật chừng này byte: như mạng đứt giữa chừng. */
    volatile int cut;

    @Before public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        first = new Server("1"); second = new Server("2");
        java.lang.reflect.Field f = Update.class.getDeclaredField("SOURCES"); f.setAccessible(true);
        String[] sources = (String[]) f.get(null);
        assertArrayEquals(new String[]{"https://raw.githubusercontent.com/lalabacky-ctrl/Gmap/main/apk/", "https://api.github.com/repos/lalabacky-ctrl/Gmap/contents/apk/"},
                real == null ? sources : real);
        if (real == null) real = sources.clone();
        sources[0] = "http://127.0.0.1:" + first.port() + "/";
        sources[1] = "http://127.0.0.1:" + second.port() + "/";
        installed(NOW);
        committed.clear(); commitThrows = false;
        Update.step = Update.Step.UNKNOWN; Update.release = null; Update.problem = null; Update.watcher = null;
        shadowOf(app).grantPermissions("android.permission.WRITE_SECURE_SETTINGS");
        settle();
    }
    static String[] real;

    @After public void tearDown() throws Exception {
        settle();
        first.stop(0); second.stop(0);
        for (File x : folder()) x.delete();
        app.getSharedPreferences("cap_nhat", 0).edit().clear().commit();
        Config.setAutoUpdate(app, true);
    }

    void installed(int version) { shadowOf(app.getPackageManager()).getInternalMutablePackageInfo(app.getPackageName()).versionCode = version; }

    File[] folder() { File[] f = new File(app.getFilesDir(), "cap-nhat").listFiles(); return f == null ? new File[0] : f; }
    List<String> names() { List<String> n = new ArrayList<>(); for (File f : folder()) n.add(f.getName()); Collections.sort(n); return n; }

    /** Chờ luồng phụ làm hết việc đang xếp hàng. */
    void settle() throws Exception {
        java.lang.reflect.Field f = Update.class.getDeclaredField("WORK"); f.setAccessible(true);
        for (int i = 0; i < 2; i++) {
            CountDownLatch l = new CountDownLatch(1);
            ((Executor) f.get(null)).execute(l::countDown);
            assertTrue(l.await(20, TimeUnit.SECONDS));
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    byte[] publish(String where, int version, String news) { return publish(where, version, news, null); }

    /** Đưa một bản lên "GitHub". @param apk nội dung file thật, null là đúng như khai */
    byte[] publish(String where, int version, String news, byte[] apk) {
        byte[] good = new byte[300_000]; new Random(version).nextBytes(good);
        files.put(where + "/phien-ban.json", ("{\"versionCode\": " + version + ", \"size\": " + good.length + ", \"sha256\": \"" + sha(good)
                + "\", \"news\": \"" + news + "\"}").getBytes(StandardCharsets.UTF_8));
        files.put(where + "/AutoKey.apk", apk == null ? good : apk);
        return good;
    }

    Boolean check() throws Exception {
        Boolean[] ok = new Boolean[1];
        Update.check(app, x -> ok[0] = x);
        settle();
        return ok[0];
    }

    void wake(String action) throws Exception { new WakeReceiver().onReceive(app, new Intent(action)); settle(); }
    void boot() throws Exception { restarted(); wake(Intent.ACTION_BOOT_COMPLETED); }
    /** Tiến trình chạy lại thì quên hết những gì chỉ nằm trong bộ nhớ. */
    void restarted() { Update.step = Update.Step.UNKNOWN; Update.release = null; Update.problem = null; }
    /** Cài đè xong: app bị tắt, chạy lại đã là bản mới. */
    void replacedBy(int version) throws Exception { restarted(); installed(version); wake(Intent.ACTION_MY_PACKAGE_REPLACED); }

    /** Màn hình được mở lại, hiện ra xong thì nó báo vừa lên bản mới, một lần thôi. */
    void screenComesBackSaying(String text) {
        Intent i = shadowOf(app).getNextStartedActivity();
        assertEquals(SettingsActivity.class.getName(), i.getComponent().getClassName());
        SettingsActivity a = org.robolectric.Robolectric.buildActivity(SettingsActivity.class, i).create().start().resume().get();
        a.onWindowFocusChanged(false);
        assertNull("màn hình đang mở thì chưa báo", ShadowToast.getLatestToast());
        a.onWindowFocusChanged(true);
        assertEquals(text, ShadowToast.getTextOfLatestToast());
        ShadowToast.reset();
        a.onWindowFocusChanged(true);
        assertNull(ShadowToast.getLatestToast());
    }

    @Test public void newVersionIsDownloadedThenInstalledAtTheNextStart() throws Exception {
        byte[] apk = publish("1", 200, "Có cái này hay");
        assertTrue(check());
        assertEquals(Update.Step.READY, Update.step);
        assertEquals(200, Update.release.version);
        assertEquals("Có cái này hay", Update.release.news);
        assertEquals(Arrays.asList("200.apk", "phien-ban.json"), names());
        assertTrue("tải xong chưa được cài liền", committed.isEmpty());
        assertEquals(Arrays.asList("1/phien-ban.json AutoKey application/vnd.github.raw+json", "1/AutoKey.apk AutoKey application/vnd.github.raw+json"), asked);
        assertTrue(check()); // hỏi lại không tải lại
        assertEquals(3, asked.size());
        boot();
        assertEquals(Arrays.asList(sha(apk)), committed);
        assertEquals(Update.Step.INSTALLING, Update.step);
        replacedBy(200);
        assertEquals("AutoKey vừa lên bản 200", ShadowToast.getTextOfLatestToast());
        assertNull("tự cài thì không được giành màn hình", shadowOf(app).getNextStartedActivity());
        assertTrue(names().toString(), names().isEmpty());
        boot();
        assertEquals(1, committed.size());
    }

    @Test public void theJobLeavesTheAnnouncementToTheEndOfTheInstall() throws Exception {
        publish("1", 200, "");
        check();
        Update.installNow(app); settle();
        restarted(); installed(200);
        UpdateJob job = org.robolectric.Robolectric.setupService(UpdateJob.class);
        assertTrue(job.onStartJob(null)); settle();
        assertEquals(Update.Step.NEWEST, Update.step);
        assertNull("chốc nữa Android còn tắt app lần nữa", ShadowToast.getLatestToast());
        assertNull(shadowOf(app).getNextStartedActivity());
        restarted();
        wake(Intent.ACTION_MY_PACKAGE_REPLACED);
        screenComesBackSaying("AutoKey vừa lên bản 200");
        new WakeReceiver().onReceive(app, new Intent(Update.RESULT).putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)); settle();
        assertNull("tin thứ hai thì không báo lại", ShadowToast.getLatestToast());
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void powerCutDuringTheInstallDoesNotOpenTheScreenAtTheNextStart() throws Exception {
        publish("1", 200, "");
        check();
        Update.installNow(app); settle();
        installed(200); boot();
        assertEquals("AutoKey vừa lên bản 200", ShadowToast.getTextOfLatestToast());
        assertNull(shadowOf(app).getNextStartedActivity());
        assertEquals(1, committed.size());
    }

    @Test public void anotherVersionWaitsForTheNextStartEvenRightAfterAnUpdate() throws Exception {
        publish("1", 200, "");
        check();
        replacedBy(150); // cài tay từ USB một bản khác trong lúc bản 200 đang chờ
        restarted();
        new WakeReceiver().onReceive(app, new Intent(Update.RESULT).putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS)); settle();
        assertTrue("vừa cài xong thì không cài tiếp giữa đường", committed.isEmpty());
        assertEquals(Update.Step.READY, Update.step);
        boot();
        assertEquals(1, committed.size());
    }

    @Test public void screenOpenWhileItUpdatesByItselfComesBack() throws Exception {
        publish("1", 200, "");
        check();
        SettingsActivity a = org.robolectric.Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settle();
        boot();
        assertEquals(1, committed.size());
        replacedBy(200);
        screenComesBackSaying("AutoKey vừa lên bản 200");
    }

    @Test public void downloadThatEndsLateWaitsForTheNextStart() throws Exception {
        publish("1", 200, "");
        check();
        for (int seconds : new int[]{61, 59}) {
            CountDownLatch loading = new CountDownLatch(1);
            java.lang.reflect.Field f = Update.class.getDeclaredField("WORK"); f.setAccessible(true);
            ((Executor) f.get(null)).execute(() -> { try { loading.await(); } catch (InterruptedException e) { throw new AssertionError(e); } });
            new WakeReceiver().onReceive(app, new Intent()); // máy vừa thức dậy, mà đang tải dở
            ShadowSystemClock.advanceBy(Duration.ofSeconds(seconds));
            loading.countDown(); settle();
            assertEquals(seconds < 60 ? 1 : 0, committed.size());
        }
    }

    @Test public void tappingTwiceInstallsOnce() throws Exception {
        publish("1", 200, "");
        check();
        Update.installNow(app); Update.installNow(app); settle();
        assertEquals(1, committed.size());
    }

    @Test public void sameOrOlderVersionMeansNothingToDo() throws Exception {
        publish("1", NOW, "");
        assertTrue(check());
        assertEquals(Update.Step.NEWEST, Update.step);
        assertNull(Update.release);
        publish("1", NOW - 1, "");
        assertTrue(check());
        assertEquals(Update.Step.NEWEST, Update.step);
        assertTrue(names().toString(), names().isEmpty());
        boot();
        assertTrue(committed.isEmpty());
    }

    @Test public void blockedFirstAddressFallsBackToTheSecond() throws Exception {
        first.stop(0);
        byte[] apk = publish("2", 200, "");
        assertTrue(check());
        assertEquals(Update.Step.READY, Update.step);
        boot();
        assertEquals(Arrays.asList(sha(apk)), committed);
    }

    @Test public void staleFileAtTheFirstAddressFallsBackToTheSecond() throws Exception {
        publish("1", 200, "", new byte[300_000]); // tờ khai mới mà file còn cũ
        byte[] apk = publish("2", 200, "");
        assertTrue(check());
        boot();
        assertEquals(Arrays.asList(sha(apk)), committed);
    }

    @Test public void brokenFilesAreNeverKept() throws Exception {
        for (byte[] bad : new byte[][]{new byte[300_000], new byte[10], new byte[300_001], new byte[0]}) {
            publish("1", 200, "", bad);
            assertFalse(check());
            assertEquals(Update.Step.FOUND, Update.step);
            assertTrue(Update.problem, Update.problem.startsWith("Chưa tải được"));
            assertEquals(Arrays.asList("phien-ban.json"), names());
            boot();
            assertTrue(committed.isEmpty());
        }
    }

    @Test public void connectionCutHalfwayIsNotKept() throws Exception {
        publish("1", 200, "");
        assertTrue(check()); // tờ khai và file đều trọn
        for (File x : folder()) x.delete();
        byte[] info = files.get("1/phien-ban.json");
        files.put("1/AutoKey.apk", Arrays.copyOf(files.get("1/AutoKey.apk"), 150_000));
        cut = 5;
        assertFalse(check()); // tờ khai đứt
        cut = 0;
        assertFalse(check()); // file đứt
        assertEquals(Update.Step.FOUND, Update.step);
        assertEquals(Arrays.asList("phien-ban.json"), names());
        assertArrayEquals(info, java.nio.file.Files.readAllBytes(new File(app.getFilesDir(), "cap-nhat/phien-ban.json").toPath()));
    }

    @Test public void noNetworkIsReportedAndTriedAgain() throws Exception {
        first.stop(0); second.stop(0);
        assertFalse(check());
        assertEquals(Update.Step.UNKNOWN, Update.step);
        assertTrue(Update.problem, Update.problem.startsWith("Không hỏi được GitHub"));
    }

    @Test public void garbageInfoIsReported() throws Exception {
        for (String bad : new String[]{"", "<html>đăng nhập wifi</html>", "{}", "{\"versionCode\": \"abc\"}", "{\"versionCode\": 200}"}) {
            files.put("1/phien-ban.json", bad.getBytes(StandardCharsets.UTF_8));
            assertFalse(bad, check());
            assertEquals(Update.Step.UNKNOWN, Update.step);
            assertNotNull(Update.problem);
        }
        files.put("1/phien-ban.json", new byte[65 * 1024]);
        assertFalse(check());
    }

    @Test public void losingTheNetworkKeepsWhatIsAlreadyDownloaded() throws Exception {
        byte[] apk = publish("1", 200, "");
        assertTrue(check());
        first.stop(0); second.stop(0);
        assertFalse(check());
        assertEquals(Update.Step.READY, Update.step);
        assertTrue(Update.problem.startsWith("Không hỏi được GitHub"));
        boot();
        assertEquals(Arrays.asList(sha(apk)), committed);
    }

    @Test public void newerReleaseReplacesTheOneWaiting() throws Exception {
        publish("1", 200, "");
        assertTrue(check());
        byte[] newer = publish("1", 201, "");
        assertTrue(check());
        assertEquals(Arrays.asList("201.apk", "phien-ban.json"), names());
        boot();
        assertEquals(Arrays.asList(sha(newer)), committed);
    }

    @Test public void turnedOffItOnlyLooks() throws Exception {
        Update.setAuto(app, false); settle();
        assertTrue(jobs().isEmpty());
        publish("1", 200, "");
        assertTrue(check());
        assertEquals(Update.Step.FOUND, Update.step);
        assertEquals(Arrays.asList("phien-ban.json"), names());
        boot();
        assertTrue(committed.isEmpty());
        assertTrue(jobs().isEmpty());
        Update.setAuto(app, true); settle();
        assertEquals(1, jobs().size());
        assertTrue(check());
        assertEquals(Update.Step.READY, Update.step);
        Update.setAuto(app, false); settle(); // tải rồi mới tắt: vẫn không tự cài
        boot();
        assertTrue(committed.isEmpty());
    }

    @Test public void installNowWorksEvenWhenTurnedOffAndComesBackToTheScreen() throws Exception {
        Update.setAuto(app, false); settle();
        byte[] apk = publish("1", 200, "");
        check();
        Update.installNow(app); settle();
        assertEquals(Arrays.asList(sha(apk)), committed);
        assertEquals("phải hẹn sẵn để phần phím sống lại sớm, dù đang tắt tự cập nhật", 1, jobs().size());
        replacedBy(200);
        assertTrue("đang tắt thì cài xong lại bỏ hẹn", jobs().isEmpty());
        screenComesBackSaying("AutoKey vừa lên bản 200");
        wake(Intent.ACTION_MY_PACKAGE_REPLACED); // lần sau cài tay từ USB: không tự mở
        assertNull(shadowOf(app).getNextStartedActivity());
    }

    @Test public void failingToInstallIsLoggedAndGivenUpAfterThreeStarts() throws Exception {
        publish("1", 200, "");
        check();
        for (int i = 0; i < 5; i++) {
            boot();
            if (committed.size() == i + 1) {
                Update.refused(app, new Intent(Update.RESULT).putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
                        .putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "INSTALL_FAILED_UPDATE_INCOMPATIBLE"));
                settle();
            }
        }
        assertEquals(3, committed.size());
        assertEquals(Update.Step.READY, Update.step);
        assertEquals("Không cài được bản 200: INSTALL_FAILED_UPDATE_INCOMPATIBLE", Update.problem);
        assertTrue(check()); // hỏi lại vẫn nhắc lý do cũ
        assertEquals("Không cài được bản 200: INSTALL_FAILED_UPDATE_INCOMPATIBLE", Update.problem);
        String log = Config.readLog(app);
        assertTrue(log, log.contains("Không cài được bản 200: INSTALL_FAILED_UPDATE_INCOMPATIBLE"));
        Update.installNow(app); settle(); // người bấm thì vẫn thử
        assertEquals(4, committed.size());
        assertNull("đang cài thì không hỏi, việc hẹn giờ cứ để dở", check());
        assertEquals(Update.Step.INSTALLING, Update.step);
        Update.refused(app, new Intent(Update.RESULT).putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE_STORAGE));
        settle();
        assertEquals("Không cài được bản 200: Android báo lỗi 6", Update.problem);
        byte[] fixed = publish("1", 201, ""); // có bản khác thì đếm lại từ đầu
        assertTrue(check());
        assertNull(Update.problem);
        boot();
        assertEquals(sha(fixed), committed.get(4));
    }

    @Test public void wrongDeclarationDoesNotReinstallForever() throws Exception {
        publish("1", 200, "");
        check();
        for (int i = 0; i < 6; i++) { boot(); replacedBy(NOW); } // cài xong vẫn là bản 100
        assertTrue("cài " + committed.size() + " lần", committed.size() <= 3);
        assertNull(ShadowToast.getLatestToast());
    }

    @Test public void fileDamagedWhileWaitingIsNotInstalled() throws Exception {
        byte[] apk = publish("1", 200, "");
        check();
        File f = new File(app.getFilesDir(), "cap-nhat/200.apk");
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) { r.seek(1000); r.write(~apk[1000]); }
        boot();
        assertTrue(committed.isEmpty());
        assertEquals("Không cài được bản 200: file đã tải bị hỏng", Update.problem);
        assertFalse(f.exists());
        assertTrue(check()); // lần sau tải lại
        boot();
        assertEquals(Arrays.asList(sha(apk)), committed);
    }

    @Test public void installerThatThrowsDoesNotCrash() throws Exception {
        publish("1", 200, "");
        check();
        commitThrows = true;
        boot();
        assertEquals(Update.Step.READY, Update.step);
        assertTrue(Update.problem, Update.problem.contains("Android không nhận"));
        assertTrue(app.getPackageManager().getPackageInstaller().getMySessions().isEmpty());
    }

    @Test public void confirmationIsShownOnlyWhenAPersonPressed() throws Exception {
        publish("1", 200, "");
        check(); boot();
        Intent ask = new Intent(Update.RESULT).putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(Intent.EXTRA_INTENT, new Intent("xac.nhan"));
        new WakeReceiver().onReceive(app, ask); settle();
        assertNull(shadowOf(app).getNextStartedActivity());
        assertTrue(Update.problem, Update.problem.endsWith("máy đòi bấm xác nhận"));
        Update.installNow(app); settle();
        new WakeReceiver().onReceive(app, ask); settle();
        assertEquals("xac.nhan", shadowOf(app).getNextStartedActivity().getAction());
    }

    List<JobInfo> jobs() { return app.getSystemService(JobScheduler.class).getAllPendingJobs(); }

    @Test public void everyStartSchedulesOneJob() throws Exception {
        boot(); boot(); wake(null);
        assertEquals(1, jobs().size());
        JobInfo j = jobs().get(0);
        assertEquals(UpdateJob.class.getName(), j.getService().getClassName());
        assertTrue(j.isPeriodic());
        assertEquals(6 * 3600_000L, j.getIntervalMillis());
        assertEquals("phải chạy được ngay", j.getIntervalMillis(), j.getFlexMillis());
        assertEquals("mạng xe có thể bị Android coi là không có internet", JobInfo.NETWORK_TYPE_NONE, j.getNetworkType());
        assertFalse(j.isPersisted());
    }

    @Test public void screenShowsWhatIsGoingOn() throws Exception {
        SettingsActivity a = org.robolectric.Robolectric.buildActivity(SettingsActivity.class).setup().get();
        android.view.View root = a.getWindow().getDecorView();
        settle();
        publish("1", NOW, "");
        FlowTest.tap(root, "Cài đặt");
        FlowTest.tap(FlowTest.dialog(), "Cập nhật"); settle();
        String text = FlowTest.texts(FlowTest.dialog()).toString();
        assertTrue(text, text.contains("Đang dùng bản mới nhất") && text.contains("Đang chạy bản 100, cài lúc ") && text.contains("Tự cập nhật, ✓")
                && text.contains("Có mạng là tự tải về, lần máy lên sau tự cài.") && text.contains("Kiểm tra lại, Đóng"));

        FlowTest.tap(FlowTest.dialog(), "Tự cập nhật"); settle();
        text = FlowTest.texts(FlowTest.dialog()).toString();
        assertTrue(text, text.contains("Tự cập nhật, Đang tắt") && text.contains("Bật lên thì có bản mới là tự tải, tự cài."));
        assertFalse(Config.autoUpdate(app));

        byte[] apk = publish("1", 200, "Có cái này hay");
        FlowTest.tap(FlowTest.dialog(), "Kiểm tra lại"); settle();
        text = FlowTest.texts(FlowTest.dialog()).toString();
        assertTrue(text, text.contains("Có bản mới 200, Có cái này hay\nCài thì nút vô lăng ngưng chừng 20 giây, nên bấm lúc đang đỗ.") && text.contains("Cập nhật ngay, Đóng"));
        assertTrue(FlowTest.texts(root).contains("Có bản mới"));

        FlowTest.tap(FlowTest.dialog(), "Cập nhật ngay"); settle();
        text = FlowTest.texts(FlowTest.dialog()).toString();
        assertTrue(text, text.contains("Đang cài bản mới…, Nút vô lăng ngưng chừng 20 giây. Màn hình này tắt đi, cài xong tự mở lại, máy chậm thì chừng một phút.,"));
        assertEquals(Arrays.asList(sha(apk)), committed);

        Update.refused(app, new Intent(Update.RESULT).putExtra(PackageInstaller.EXTRA_STATUS, 1).putExtra(PackageInstaller.EXTRA_STATUS_MESSAGE, "hết chỗ"));
        settle();
        text = FlowTest.texts(FlowTest.dialog()).toString();
        assertTrue(text, text.contains("Không cài được bản 200: hết chỗ") && text.contains("Cài ngay, Đóng"));

        first.stop(0); second.stop(0); installed(200); // như vừa lên bản mới, rồi mất mạng
        FlowTest.dialog();
        Update.check(app, null); settle();
        text = FlowTest.texts(FlowTest.dialog()).toString();
        assertTrue(text, text.contains("Không hỏi được GitHub, xem lại mạng, giờ và chỗ trống trên máy."));
    }

    /** Android hết chỗ nhận việc hẹn giờ. */
    @Implements(className = "android.app.JobSchedulerImpl")
    public static class FullScheduler extends ShadowJobScheduler.ShadowJobSchedulerImpl {
        @Override @Implementation public int schedule(JobInfo job) { throw new IllegalStateException("Apps may not schedule more than 100 distinct jobs"); }
    }

    @Test @org.robolectric.annotation.Config(shadows = FullScheduler.class)
    public void installsEvenWhenAndroidTakesNoMoreJobs() throws Exception {
        byte[] apk = publish("1", 200, "");
        assertTrue(check());
        boot();
        assertEquals(Arrays.asList(sha(apk)), committed);
    }

    @Test public void onlyTheMainUserUpdatesByItself() throws Exception {
        int me = android.os.Process.myUid();
        ShadowProcess.setUid(10 * 100_000 + 1000); // người dùng thứ hai
        try {
            byte[] apk = publish("1", 200, "");
            assertTrue(check());
            assertEquals("chỉ báo là có", Update.Step.FOUND, Update.step);
            boot();
            assertTrue(committed.isEmpty());
            assertTrue(jobs().isEmpty());
            Update.installNow(app); settle(); // người bấm thì vẫn cài
            assertEquals(Arrays.asList(sha(apk)), committed);
        } finally {
            ShadowProcess.setUid(me);
        }
    }

    @Test public void openingTheScreenRemembersTheLastAnswer() throws Exception {
        publish("1", 200, "Mới");
        check();
        restarted();
        SettingsActivity a = org.robolectric.Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settle();
        assertTrue(FlowTest.texts(a.getWindow().getDecorView()).contains("Có bản mới"));
        assertEquals(Update.Step.READY, Update.step);
    }
}
