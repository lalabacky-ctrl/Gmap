package vn.cockpit.keyhook;

import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Tự cập nhật: hỏi GitHub có bản mới không, tải về, đối chiếu rồi cài đè.
 *
 * Chạy ở tiến trình của màn hình cài đặt, có lỗi gì cũng không đụng tới phần xử lý phím. Lúc cài đè thì nút vô lăng ngưng
 * chừng 20 giây, nên tải xong chỉ để đó, lần máy lên sau mới cài: lúc ấy ít ai cần tới nút.
 */
final class Update {
    private static final String TAG = "AutoKey";
    /** Thư mục apk/ trên nhánh main. Có nhà mạng chặn chỗ đầu thì hỏi chỗ sau. */
    private static final String[] SOURCES = {
            "https://raw.githubusercontent.com/lalabacky-ctrl/Gmap/main/apk/",
            "https://api.github.com/repos/lalabacky-ctrl/Gmap/contents/apk/"};
    private static final String APK = "AutoKey.apk", INFO = "phien-ban.json";
    private static final int TIMEOUT_MS = 20_000, MAX_INFO_BYTES = 64 * 1024;

    /** Số của việc hẹn giờ. Mọi app hệ thống dùng chung một dãy số, nên lấy số lạ kẻo đè mất việc của app khác. */
    private static final int JOB = 1_263_827_491;
    private static final long PERIOD_MS = 6 * 3600_000L, RETRY_MS = 10_000;
    /** Máy lên quá chừng này thì xe đã chạy rồi, bản đang chờ để lần sau hãy cài. */
    private static final long START_MS = 60_000;
    /** Tự cài hỏng chừng này lần thì thôi, chờ người bấm hoặc chờ bản khác. */
    private static final int MAX_TRIES = 3;
    /** Tin Android báo cài được hay không. */
    static final String RESULT = "vn.cockpit.autokey.CAI_XONG";

    enum Step { UNKNOWN, ASKING, NEWEST, FOUND, LOADING, READY, INSTALLING }

    /** Đang tới đâu, và lần làm gần nhất hỏng vì gì (null là không hỏng). */
    static volatile Step step = Step.UNKNOWN;
    static volatile String problem;
    /** Bản mới hơn bản đang chạy, null là chưa thấy. */
    static volatile Release release;
    static volatile int percent;
    /** Màn hình đang mở, được gọi ở luồng chính mỗi khi có gì đổi. */
    static volatile Runnable watcher;

    /** Vừa lên bản mới mà chưa báo. Chỉ đụng tới ở luồng chính. */
    private static boolean updated;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable TELL = new Runnable() {
        @Override public void run() {
            Runnable w = watcher;
            if (w != null) w.run();
        }
    };
    /** Một luồng làm lần lượt từng việc, tự tắt khi rảnh. */
    private static final Executor WORK = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new LinkedBlockingQueue<Runnable>());

    /** Một bản trên GitHub, tả trong file phien-ban.json. */
    static final class Release {
        final int version;
        final long size;
        final String sha256, news;

        Release(String json) throws JSONException {
            JSONObject o = new JSONObject(json);
            version = o.getInt("versionCode");
            size = o.getLong("size");
            sha256 = o.getString("sha256");
            news = o.optString("news");
        }
    }

    interface Done {
        void done(boolean ok);
    }

    private Update() {
    }

    /** Làm ở luồng phụ, nhường máy cho app đang hiện. */
    private static void work(final Runnable job) {
        WORK.execute(new Runnable() {
            @Override public void run() {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                try {
                    job.run();
                } catch (Throwable t) {
                    Log.w(TAG, "lỗi khi cập nhật", t);
                    set(Step.UNKNOWN, t.toString());
                }
            }
        });
    }

    /** Bản giả lập có kèm xe giả trong file: lấy bản của xe đè lên thì hết chạy, nên chỉ xem chứ không tự cài. */
    static boolean possible() {
        try {
            Class.forName("vn.cockpit.keyhook.NutGia", false, Update.class.getClassLoader());
            return false;
        } catch (ClassNotFoundException e) {
            return true;
        }
    }

    static void setAuto(final Context c, boolean on) {
        Config.setAutoUpdate(c, on);
        work(new Runnable() {
            @Override public void run() { schedule(c, auto(c)); }
        });
    }

    /**
     * Hẹn Android gọi UpdateJob: ngay bây giờ, rồi vài giờ một lần. Việc hỏng, hay app bị tắt giữa chừng, thì nó tự gọi lại
     * sau 10 giây, 20 giây, 40 giây… Mỗi lần máy lên hẹn lại từ đầu, kẻo lần chạy trước hỏng nhiều thì lần này phải chờ lâu.
     */
    private static void schedule(Context c, boolean on) {
        JobScheduler jobs = c.getSystemService(JobScheduler.class);
        if (!on) {
            jobs.cancel(JOB);
            return;
        }
        try {
            jobs.schedule(new JobInfo.Builder(JOB, new ComponentName(c, UpdateJob.class)).setPeriodic(PERIOD_MS)
                    .setBackoffCriteria(RETRY_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL).build());
        } catch (IllegalStateException e) { // các app hệ thống dùng chung một mức, app khác hẹn quá nhiều là hết chỗ
            Log.w(TAG, "không hẹn giờ được, chờ máy lên lần sau", e);
        }
    }

    /** Máy có nhiều người dùng thì chỉ người dùng 0 lo việc này, kẻo tải và cài hai lần. */
    private static boolean auto(Context c) {
        return possible() && Config.autoUpdate(c) && KeyHook.handle(0).equals(Process.myUserHandle());
    }

    /**
     * Máy vừa lên, vừa thức dậy, hoặc vừa cài đè xong.
     *
     * @param canInstall máy vừa lên hoặc vừa thức dậy: có bản đang chờ thì cài luôn
     */
    static void wake(final Context c, final boolean canInstall) {
        final long since = SystemClock.elapsedRealtime();
        work(new Runnable() {
            @Override public void run() {
                announce(c, !canInstall);
                recall(c);
                boolean early = SystemClock.elapsedRealtime() - since < START_MS; // có khi phải chờ tải xong mới tới lượt
                if (canInstall && early && step == Step.READY && auto(c) && tries(c) < MAX_TRIES) {
                    install(c, watcher != null);
                } else {
                    schedule(c, auto(c));
                }
            }
        });
    }

    /**
     * Vừa tự cập nhật xong thì báo một tiếng. Không gọi từ UpdateJob: có khi chưa cài xong hẳn, chốc nữa Android còn tắt app
     * thêm lần nữa, mở màn hình ra cũng mất.
     *
     * @param reopen lúc nãy có người đang xem màn hình này thì mở lại cho họ. Máy vừa lên thì thôi
     */
    private static void announce(final Context c, boolean reopen) {
        SharedPreferences memo = memo(c);
        final int version = Config.version(c), wanted = memo.getInt("ban", 0);
        final boolean watched = reopen && memo.getBoolean("dang_xem", false);
        // Cài xong mà vẫn cũ hơn bản đã khai thì là khai sai: giữ sổ để đếm, kẻo lần nào máy lên cũng cài lại.
        if (wanted <= version) memo.edit().clear().commit();
        if (wanted == version) {
            MAIN.post(new Runnable() {
                @Override public void run() {
                    updated = true;
                    if (watched) c.startActivity(new Intent(c, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    else sayUpdated(c);
                }
            });
        }
    }

    /** Màn hình đang mở lại thì chờ nó hiện ra xong hãy gọi: gọi sớm, máy chậm, thì dòng báo hết giờ trước khi kịp hiện. */
    static void sayUpdated(Context c) {
        if (updated) KeyHook.say(c, "AutoKey vừa lên bản " + Config.version(c));
        updated = false;
    }

    /** Đọc lại lần hỏi trước, để mở màn hình là biết ngay có bản mới hay không. */
    static void look(final Context c) {
        work(new Runnable() {
            @Override public void run() { recall(c); }
        });
    }

    private static void recall(Context c) {
        if (step != Step.UNKNOWN) return;
        Release known = null;
        try {
            known = new Release(new String(Files.readAllBytes(file(c, INFO).toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            Log.i(TAG, "chưa hỏi bản mới lần nào");
        }
        know(c, known);
        rest(c, Step.UNKNOWN, null);
    }

    /** Làm xong một việc: đặt lại trạng thái theo những gì đang có trong máy. */
    private static void rest(Context c, Step nothingNew, String why) {
        boolean ready = release != null && downloaded(c);
        // Đã thử cài bản này mà hỏng thì nhắc lại lý do.
        if (why == null && ready && memo(c).getInt("ban", 0) == release.version) why = memo(c).getString("loi", null);
        set(release == null ? nothingNew : ready ? Step.READY : Step.FOUND, why);
    }

    /** Nhớ bản mới nhất trên GitHub. Không mới hơn bản đang chạy thì coi như không có, dọn file cũ. */
    private static void know(Context c, Release latest) {
        release = latest != null && latest.version > Config.version(c) ? latest : null;
        File[] files = folder(c).listFiles();
        if (files == null) return;
        for (File f : files) {
            boolean keep = release != null && (f.getName().equals(INFO) || f.equals(apk(c)));
            if (!keep && !f.delete()) Log.w(TAG, "không xóa được " + f);
        }
    }

    /** Hỏi GitHub, có bản mới mà đang bật tự cập nhật thì tải về luôn. */
    static void check(final Context c, final Done done) {
        work(new Runnable() {
            @Override public void run() {
                if (step == Step.INSTALLING) return; // app sắp bị tắt, xem install()
                boolean ok = false;
                try {
                    ok = ask(c) && (step != Step.FOUND || !auto(c) || load(c));
                } finally {
                    if (done != null) done.done(ok);
                }
            }
        });
    }

    /** Người dùng bấm: chưa tải thì tải, rồi cài luôn. */
    static void installNow(final Context c) {
        work(new Runnable() {
            @Override public void run() {
                if (step == Step.INSTALLING || release == null || !possible()) return;
                if (downloaded(c) || load(c)) install(c, true);
            }
        });
    }

    private static boolean ask(Context c) {
        set(Step.ASKING, null);
        File fresh = file(c, INFO + ".moi");
        try {
            get(INFO, fresh, null);
            Release latest = new Release(new String(Files.readAllBytes(fresh.toPath()), StandardCharsets.UTF_8));
            if (!fresh.renameTo(file(c, INFO))) throw new IOException("không ghi được " + INFO);
            know(c, latest);
            rest(c, Step.NEWEST, null);
            return true;
        } catch (IOException | JSONException e) {
            rest(c, Step.UNKNOWN, "Không hỏi được GitHub, xem lại mạng, giờ và chỗ trống trên máy.\n" + reason(e));
            return false;
        }
    }

    private static boolean load(Context c) {
        percent = 0;
        set(Step.LOADING, null);
        File part = file(c, "dang-tai");
        try {
            get(APK, part, release);
            if (!part.renameTo(apk(c))) throw new IOException("không ghi được file");
            set(Step.READY, null);
            return true;
        } catch (IOException e) {
            if (!part.delete()) Log.w(TAG, "không xóa được " + part);
            rest(c, Step.UNKNOWN, "Chưa tải được, xem lại mạng và chỗ trống trên máy.\n" + reason(e));
            return false;
        }
    }

    /**
     * Tải một file từ chỗ đầu tiên lấy được.
     *
     * @param expected file APK phải đúng cỡ và đúng mã SHA-256 của bản này. null là đang tải tờ khai
     */
    private static void get(String name, File out, Release expected) throws IOException {
        IOException failed = null;
        for (String source : SOURCES) {
            HttpURLConnection http = (HttpURLConnection) new URL(source + name).openConnection();
            try {
                http.setConnectTimeout(TIMEOUT_MS);
                http.setReadTimeout(TIMEOUT_MS);
                http.setUseCaches(false);
                http.setRequestProperty("User-Agent", "AutoKey"); // để mặc định thì Android khai cả tên đầu máy
                http.setRequestProperty("Accept", "application/vnd.github.raw+json"); // chỗ sau: đưa thẳng nội dung file
                http.setRequestProperty("Accept-Encoding", "identity");
                if (http.getResponseCode() != 200) throw new IOException("GitHub trả lời " + http.getResponseCode());
                String sha256;
                try (InputStream in = http.getInputStream(); FileOutputStream to = new FileOutputStream(out)) {
                    sha256 = copy(in, to, expected == null ? MAX_INFO_BYTES : expected.size, expected != null);
                    to.getFD().sync(); // xe tắt máy lúc nào cũng được: có tên file là file đã nằm trọn trong máy
                }
                if (expected != null && !sha256.equals(expected.sha256)) throw new IOException("file tải về không đúng");
                return;
            } catch (IOException e) {
                Log.w(TAG, "không tải được " + source + name, e);
                failed = e;
            } finally {
                http.disconnect();
            }
        }
        throw failed;
    }

    /** @return mã SHA-256 của những gì đã chép */
    private static String copy(InputStream in, OutputStream out, long max, boolean showPercent) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        byte[] buffer = new byte[64 * 1024];
        long total = 0;
        for (int n; (n = in.read(buffer)) > 0; ) {
            total += n;
            if (total > max) throw new IOException("file tải về dài hơn khai báo");
            digest.update(buffer, 0, n);
            out.write(buffer, 0, n);
            int now = (int) (total * 100 / max);
            if (showPercent && now != percent) {
                percent = now;
                changed();
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) hex.append(String.format("%02x", b));
        return hex.toString();
    }

    /**
     * Cài đè. Android chỉ nhận file cùng tên gói, cùng chữ ký và không cũ hơn bản đang chạy.
     *
     * Cài được thì nó tắt app này, thay file, biên dịch lại mã (máy yếu thì lâu), tắt app lần nữa rồi mới báo tin. Muốn phần
     * phím sống lại sớm thì trước khi cài hẹn UpdateJob chạy ngay mà không báo xong: thấy việc đang dở bị tắt, Android tự
     * gọi lại nó sau 10 giây, không chờ biên dịch.
     *
     * @param watched có người đang xem màn hình này
     */
    private static void install(Context c, boolean watched) {
        Release r = release;
        // Ghi trước khi cài: đang cài mà mất điện cũng tính là một lần.
        memo(c).edit().putInt("lan", tries(c) + 1).putInt("ban", r.version).putBoolean("dang_xem", watched)
                .remove("loi").commit();
        set(Step.INSTALLING, null);
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        int id = 0;
        try {
            schedule(c, true);
            for (PackageInstaller.SessionInfo old : installer.getMySessions()) installer.abandonSession(old.getSessionId());
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(c.getPackageName());
            params.setSize(r.size);
            id = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(id)) {
                String sha256;
                try (InputStream in = new FileInputStream(apk(c)); OutputStream out = session.openWrite(APK, 0, r.size)) {
                    sha256 = copy(in, out, r.size, false);
                    session.fsync(out);
                }
                if (!sha256.equals(r.sha256)) {
                    if (!apk(c).delete()) Log.w(TAG, "không xóa được file hỏng");
                    throw new IOException("file đã tải bị hỏng");
                }
                // Tin gấp: lúc máy vừa lên, tin thường phải xếp hàng sau tin "máy đã lên" gửi cho mọi app.
                Intent report = new Intent(RESULT).setClass(c, WakeReceiver.class).addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
                session.commit(PendingIntent.getBroadcast(c, 0, report, PendingIntent.FLAG_UPDATE_CURRENT).getIntentSender());
            }
        } catch (Exception e) {
            Log.w(TAG, "không cài được bản mới", e);
            if (id != 0) installer.abandonSession(id);
            failed(c, reason(e));
        }
    }

    /** Bản đang chờ này đã thử cài mấy lần. */
    private static int tries(Context c) {
        return memo(c).getInt("ban", 0) == release.version ? memo(c).getInt("lan", 0) : 0;
    }

    /** Android báo là không cài được, hoặc đòi người dùng xác nhận. */
    static void refused(final Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION && memo(c).getBoolean("dang_xem", false)) {
            c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        String message = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        final String why = status == PackageInstaller.STATUS_PENDING_USER_ACTION ? "máy đòi bấm xác nhận"
                : message == null ? "Android báo lỗi " + status : message;
        work(new Runnable() {
            @Override public void run() { failed(c, why); }
        });
    }

    private static void failed(Context c, String why) {
        String line = "Không cài được bản " + memo(c).getInt("ban", 0) + ": " + why;
        memo(c).edit().putString("loi", line).commit();
        Config.log(c, Config.logLine(System.currentTimeMillis(), line));
        rest(c, Step.UNKNOWN, line);
        schedule(c, auto(c)); // hẹn lại, thay cho cái đang chờ cài
    }

    private static void set(Step now, String why) {
        step = now;
        problem = why;
        changed();
    }

    private static void changed() {
        MAIN.removeCallbacks(TELL);
        MAIN.post(TELL);
    }

    private static String reason(Throwable t) {
        return t.getClass() == IOException.class ? t.getMessage() : t.toString();
    }

    private static boolean downloaded(Context c) {
        return apk(c).length() == release.size;
    }

    /** File đã tải trọn và đúng mã mới được mang tên này. */
    private static File apk(Context c) {
        return file(c, release.version + ".apk");
    }

    private static File file(Context c, String name) {
        return new File(folder(c), name);
    }

    private static File folder(Context c) {
        File folder = new File(c.getFilesDir(), "cap-nhat");
        if (!folder.isDirectory() && !folder.mkdirs()) Log.w(TAG, "không tạo được " + folder);
        return folder;
    }

    /** Sổ ghi lần cài gần nhất: bản nào, lần thứ mấy, có ai đang xem không, hỏng vì gì. */
    private static SharedPreferences memo(Context c) {
        return c.getSharedPreferences("cap_nhat", Context.MODE_PRIVATE);
    }
}
