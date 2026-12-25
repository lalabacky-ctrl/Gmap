package vn.cockpit.keyhook;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Context;
import android.media.*;
import android.media.session.*;
import android.os.SystemClock;
import android.telecom.TelecomManager;
import android.view.KeyEvent;

import com.flyme.auto.keyserver.interf.IMediaCenterManager;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;

import java.lang.reflect.*;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk = 28)
public class MediaKeysTest {
    static final long YT = 0x136, NEXT = 0x20, PREV = 0x10;
    static final String YOUTUBE = "app.revanced.android.youtube", SPOTIFY = "com.spotify.music", CARAPP = "com.flyme.auto.music";
    static final Class<?> HIDDEN = hidden();
    static Class<?> hidden() { try { return Class.forName("android.media.session.ISessionController"); } catch (ClassNotFoundException e) { throw new AssertionError(e); } }
    Application app;
    AudioManager audio;
    ShadowMediaSessionManager sessions;
    final List<String> log = new ArrayList<>();
    Integer carState = 0;
    boolean carThrows;

    final IMediaCenterManager car = new IMediaCenterManager() {
        public void playNext() { log.add("xe ke"); }
        public void playPrevious() { log.add("xe truoc"); }
        public void playFastForward() { log.add("xe tua toi"); }
        public void playFastRewind() { log.add("xe tua lui"); }
        public Integer getPlayState() { if (carThrows) throw new IllegalStateException("trung tam nhac hong"); return carState; }
    };

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        audio = app.getSystemService(AudioManager.class);
        sessions = Shadow.extract(app.getSystemService(MediaSessionManager.class));
        sessions.clearControllers();
        KeyHook.keyApp = app;
        for (String f : new String[]{"carPlayedAt", "lastTargetAt", "lastHoldAt"}) ReflectionHelpers.setStaticField(MediaKeys.class, f, 0L);
        ReflectionHelpers.setStaticField(MediaKeys.class, "carPlaying", false);
        ReflectionHelpers.setStaticField(MediaKeys.class, "lastTarget", null);
        shadowOf(audio).setIsMusicActive(false);
        shadowOf(audio).clearDispatchedMediaKeyEvents();
        shadowOf(app.getSystemService(TelecomManager.class)).setIsInCall(false);
        wait(100_000);
        log.clear();
    }

    void wait(int ms) { SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + ms); }
    static PlaybackState st(int state, long actions) { return new PlaybackState.Builder().setActions(actions).setState(state, 0, 1).build(); }

    /** Phiên nhạc giả, ghi lại lệnh nhận được. */
    MediaController session(final String name, PlaybackState state) {
        Object b = Proxy.newProxyInstance(HIDDEN.getClassLoader(), new Class<?>[]{HIDDEN},
                new InvocationHandler() {
                    @Override public Object invoke(Object p, Method m, Object[] a) {
                        String n = m.getName();
                        if (n.equals("sendMediaButton")) {
                            KeyEvent e = (KeyEvent) a[3];
                            log.add(name + " phim " + e.getKeyCode() + (e.getAction() == 0 ? " xuong" : " len"));
                            return true;
                        }
                        if (n.matches("play|pause|next|previous|fastForward|rewind|stop|seekTo")) log.add(name + " " + n);
                        return m.getReturnType() == boolean.class ? false : m.getReturnType() == long.class ? (Object) 0L : m.getReturnType() == int.class ? (Object) 0 : null;
                    }
                });
        MediaController c = ReflectionHelpers.callConstructor(MediaController.class,
                ReflectionHelpers.ClassParameter.from(Context.class, app), ReflectionHelpers.ClassParameter.from((Class) HIDDEN, b));
        ShadowMediaController s = Shadow.extract(c);
        s.setPackageName(name);
        s.setPlaybackState(state);
        return c;
    }
    void list(MediaController... cs) { sessions.clearControllers(); for (MediaController c : cs) sessions.addController(c); }
    void carTells(final int state) {
        carState = state;
        MediaKeys.carState(new ecarx.xsf.mediacenter.session.PlaybackState() { @Override public int getState() { return state; } });
    }
    void sound(int usage, int uid, int state) {
        shadowOf(audio).setIsMusicActive(true);
        shadowOf(audio).setActivePlaybackConfigurationsFor(Collections.singletonList(new AudioAttributes.Builder().setUsage(usage).build()));
        AudioPlaybackConfiguration p = audio.getActivePlaybackConfigurations().get(0);
        ReflectionHelpers.setField(p, "mClientUid", uid);
        ReflectionHelpers.setField(p, "mPlayerState", state);
    }
    /** 0 kế, 1 trước, 2 dừng/phát, 3 giữ kế, 4 giữ trước. Trả về mọi lệnh đã phát ra cho lần bấm này. */
    List<String> press(int key) {
        log.clear(); shadowOf(audio).clearDispatchedMediaKeyEvents();
        switch (key) {
            case 0: MediaKeys.playNext(car); break;
            case 1: MediaKeys.playPrevious(car); break;
            case 2:
                carThrows2 = carThrows;
                Integer s;
                try { s = MediaKeys.getPlayState(car); } catch (IllegalStateException e) { log.add("loi goc"); break; }
                if (s != null && s == 0) log.add("xe phat"); else if (s != null && s == 1) log.add("xe dung");
                break;
            case 3: MediaKeys.playFastForward(car); break;
            default: MediaKeys.playFastRewind(car);
        }
        for (KeyEvent e : shadowOf(audio).getDispatchedMediaKeyEvents()) log.add("tai nghe " + e.getKeyCode() + (e.getAction() == 0 ? " xuong" : " len"));
        return new ArrayList<>(log);
    }
    boolean carThrows2;
    static List<String> l(String... s) { return Arrays.asList(s); }

    @Test public void playingAppGetsTheKeys() {
        list(session("yt", st(3, YT)));
        assertEquals(l("yt next"), press(0));
        assertEquals(l("yt previous"), press(1));
        assertEquals(l("yt pause"), press(2));
        assertEquals(l(), press(3));
        assertEquals(l(), press(4));
        for (int s : new int[]{4, 5, 6, 8, 9, 10}) { list(session("yt", st(s, YT))); assertEquals("trang thai " + s, l("yt pause"), press(2)); }
    }
    @Test public void noSessionMeansCar() {
        assertEquals(l("xe ke"), press(0)); assertEquals(l("xe truoc"), press(1)); assertEquals(l("xe phat"), press(2));
        assertEquals(l("xe tua toi"), press(3)); assertEquals(l("xe tua lui"), press(4));
        carState = 1; assertEquals(l("xe dung"), press(2));
        carState = null; assertEquals(l(), press(2)); // như bản gốc: không có trung tâm nhạc thì thôi
    }
    @Test public void pausedAppResumesEvenLongAfter() {
        list(session("yt", st(2, YT)));
        wait(3_600_000);
        assertEquals(l("yt play"), press(2));
        assertEquals(l("yt next"), press(0));
    }
    @Test public void carPlayingWinsOverPausedApp() {
        list(session("yt", st(2, YT))); wait(10_000);
        for (int s : new int[]{1, 3, 4, 5, 9, 10}) { carState = s; assertEquals(l("xe ke"), press(0)); }
        carState = 0; // vừa dừng xe
        assertEquals(l("xe phat"), press(2));
    }
    @Test public void carPausedByTouchIsRemembered() {
        list(session("yt", st(2, YT)));
        wait(10_000); carTells(1); wait(60_000); carTells(0); wait(60_000);
        assertEquals(l("xe phat"), press(2));
        // mở lại app: app thành cái phát sau cùng
        list(session("yt", st(3, YT)));
        assertEquals(l("yt pause"), press(2));
        list(session("yt", st(2, YT))); wait(60_000);
        assertEquals(l("yt play"), press(2));
    }
    @Test public void carStoppingWhenAppStartsDoesNotCountAsNewer() {
        carTells(1); wait(5_000);
        PlaybackState paused;
        list(session("yt", st(3, YT))); wait(500); carTells(0); // xe nhả tiếng cho app
        wait(1_000); paused = st(2, YT); list(session("yt", paused)); // dừng app ngay sau đó
        wait(40_000);
        assertEquals(l("yt play"), press(2));
    }
    @Test public void centreMirroringTheAppIsNotTheCar() { // trung tâm nhạc của xe báo theo app, chậm hơn một chút
        list(session("yt", st(3, YT))); carTells(1); wait(20_000);
        assertEquals(l("yt pause"), press(2));
        list(session("yt", st(2, YT))); wait(800); carTells(0); wait(60_000);
        assertEquals(l("yt play"), press(2));
    }
    @Test public void changingTrackKeepsTheApp() {
        list(session("yt", st(3, YT))); press(0);
        list(session("yt", st(0, 0)));
        wait(29_000); assertEquals(l("yt phim 87 xuong", "yt phim 87 len"), press(0));
        wait(31_000); assertEquals(l("xe ke"), press(0));
        list(session("yt", st(3, YT))); press(0);
        list(); wait(4_000); assertEquals(l("tai nghe 87 xuong", "tai nghe 87 len"), press(0));
        wait(2_000); assertEquals(l("xe ke"), press(0));
        list(session("yt", st(3, YT))); press(0);
        list(session(CARAPP, st(2, YT))); wait(1_000); assertEquals(l("tai nghe 87 xuong", "tai nghe 87 len"), press(0));
        list(session(CARAPP, st(3, YT))); assertEquals(l("xe ke"), press(0));
        list(session("yt", st(3, YT))); press(0);
        list(session(CARAPP, st(2, YT)), session("yt", st(2, YT))); assertEquals(l("xe ke"), press(0));
    }
    @Test public void carPlayingEndsStickiness() {
        list(session("yt", st(3, YT))); press(0);
        list(session("yt", st(0, YT))); wait(1_000); carTells(1); wait(1_000); carTells(0);
        assertEquals(l("xe ke"), press(0));
    }
    @Test public void endedOrErrorAppTakesOnlyWhatItSupports() {
        for (int s : new int[]{1, 7}) {
            list(session("yt", st(s, YT))); wait(60_000);
            assertEquals(l("yt next"), press(0));
            setUp(); list(session("yt", st(s, YT & ~NEXT))); wait(60_000);
            assertEquals(l("xe ke"), press(0));
            setUp();
        }
        list(session("yt", st(0, YT))); wait(60_000); assertEquals(l("xe ke"), press(0));
        list(session("yt", null)); assertEquals(l("xe ke"), press(0));
    }
    @Test public void unsupportedCommandGoesAsMediaButton() {
        list(session("yt", st(3, YT & ~PREV)));
        assertEquals(l("yt phim 88 xuong", "yt phim 88 len"), press(1));
        list(session("yt", st(3, 0)));
        assertEquals(l("yt phim 85 xuong", "yt phim 85 len"), press(2));
        list(session("yt", st(3, 0x140 | 0x8)));
        assertEquals(l("yt fastForward"), press(3)); assertEquals(l("yt rewind"), press(4));
        list(session("yt", st(3, 0x200)));
        assertEquals(l("yt pause"), press(2));
    }
    @Test public void phoneCallGoesToTheCar() {
        list(session("yt", st(3, YT)));
        shadowOf(app.getSystemService(TelecomManager.class)).setIsInCall(true);
        assertEquals(l("xe ke"), press(0)); assertEquals(l("xe phat"), press(2));
    }
    @Test public void otherSoundWhileAppIsPaused() {
        shadowOf(app.getPackageManager()).setPackagesForUid(10050, CARAPP);
        shadowOf(app.getPackageManager()).setPackagesForUid(10060, "com.google.android.apps.maps");
        shadowOf(app.getPackageManager()).setPackagesForUid(10070, "com.zhiliaoapp.musically");
        Object[][] table = { // loại tiếng, uid, trạng thái, kết quả
                {AudioAttributes.USAGE_MEDIA, 10050, 2, "xe phat"}, {AudioAttributes.USAGE_UNKNOWN, 10050, 2, "xe phat"},
                {AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, 10060, 2, "yt play"},
                {AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, 10050, 2, "yt play"},
                {AudioAttributes.USAGE_MEDIA, 10070, 2, "yt play"}, {AudioAttributes.USAGE_MEDIA, 99999, 2, "xe phat"},
                {AudioAttributes.USAGE_MEDIA, 10050, 3, "xe phat"}}; // player đang dừng mà vẫn có tiếng: không rõ ai
        for (Object[] r : table) {
            setUp(); list(session("yt", st(2, YT))); wait(60_000);
            sound((Integer) r[0], (Integer) r[1], (Integer) r[2]);
            assertEquals(Arrays.toString(r), l((String) r[3]), press(2));
        }
        setUp(); list(session("yt", st(2, YT))); wait(1_000); sound(AudioAttributes.USAGE_MEDIA, 10050, 3); // tiếng còn vang
        assertEquals(l("yt play"), press(2));
    }
    @Test public void carAppsByName() {
        for (String n : new String[]{"ecarx.x", "com.ecarx.x", "com.flyme.x", "com.meizu.x", "com.geely.x", "com.njda.x", "com.android.bluetooth", "com.android.server.telecom"}) {
            list(session(n, st(3, YT))); assertEquals(n, l("xe ke"), press(0));
        }
        for (String n : new String[]{"com.android.chrome", YOUTUBE, SPOTIFY, "com.zing.mp3", "com.google.android.youtube", "com.ecarxx"}) {
            list(session(n, st(3, YT))); assertEquals(n, l(n + " next"), press(0));
        }
    }
    @Test public void brokenPiecesFallBackToTheCar() {
        list(session("yt", st(3, YT)));
        KeyHook.keyApp = null; assertEquals(l("xe ke"), press(0)); KeyHook.keyApp = app;
        KeyHook.keyApp = new android.content.ContextWrapper(app) {
            @Override public Object getSystemService(String n) { throw new SecurityException("khong co quyen"); }
        };
        assertEquals(l("xe ke"), press(0)); assertEquals(l("xe phat"), press(2));
        KeyHook.keyApp = app;
        carThrows = true; assertEquals(l("xe ke"), press(0)); assertEquals(l("loi goc"), press(2)); // lỗi y như bản gốc
        carThrows = false; MediaKeys.carState(null);
        assertEquals(l("yt next"), press(0));
    }
    /** Trộn ngẫu nhiên 60.000 lần bấm: mỗi lần chỉ đi đúng một đường. */
    @Test public void everyPressTakesExactlyOneRoute() {
        Random r = new Random(20261222);
        shadowOf(app.getPackageManager()).setPackagesForUid(10050, CARAPP);
        shadowOf(app.getPackageManager()).setPackagesForUid(10070, SPOTIFY);
        String[] names = {"yt", SPOTIFY, CARAPP, "com.android.bluetooth"};
        int[] states = {0, 1, 2, 3, 6, 7, 8, 9, 10}, carStates = {-1, 0, 1, 2, 3, 7};
        long[] masks = {YT, YT & ~NEXT, 0, 0x6, 0x200 | YT, YT | 0x48};
        int direct = 0, toCar = 0, none = 0, headset = 0;
        for (int i = 0; i < 60_000; i++) {
            if (r.nextInt(3) == 0) {
                MediaController[] cs = new MediaController[r.nextInt(4)];
                for (int k = 0; k < cs.length; k++) cs[k] = session(names[r.nextInt(4)], r.nextInt(12) == 0 ? null : st(states[r.nextInt(9)], masks[r.nextInt(6)]));
                list(cs);
            }
            if (r.nextInt(4) == 0) { if (r.nextInt(8) == 0) carState = null; else carTells(carStates[r.nextInt(6)]); }
            boolean call = r.nextInt(20) == 0;
            shadowOf(app.getSystemService(TelecomManager.class)).setIsInCall(call);
            if (r.nextInt(3) == 0) sound(r.nextInt(2) == 0 ? 1 : 12, r.nextInt(2) == 0 ? 10050 : 10070, 2); else shadowOf(audio).setIsMusicActive(false);
            wait(new int[]{50, 600, 3_000, 6_000, 40_000}[r.nextInt(5)]);
            int key = r.nextInt(5);
            List<MediaController> now = app.getSystemService(MediaSessionManager.class).getActiveSessions(null);
            List<String> got = press(key);
            int commands = 0; boolean carGot = false, appGot = false, headsetGot = false;
            for (String s : got) {
                if (s.endsWith(" len")) continue;
                commands++; if (s.startsWith("xe ")) carGot = true; else if (s.startsWith("tai nghe")) headsetGot = true; else appGot = true;
            }
            String where = i + " nut " + key + " xe=" + carState + " goi=" + call + " " + got;
            assertTrue(where, commands <= 1);
            MediaController top = now.isEmpty() ? null : now.get(0);
            boolean topCar = top != null && (top.getPackageName().startsWith("com.flyme.") || top.getPackageName().startsWith("com.android."));
            int ts = top == null || top.getPlaybackState() == null ? 0 : top.getPlaybackState().getState();
            boolean topPlays = ts == 3 || ts == 6 || ts >= 8;
            boolean carPlays = carState != null && (carState == 1 || carState == 3);
            boolean carSilent = key == 2 && (carState == null || carState != 0 && carState != 1); // bản gốc cũng không làm gì
            if (commands == 0) { none++; assertTrue(where, key >= 3 || carSilent); }
            if (call || top == null && carPlays || topCar && topPlays || !topPlays && carPlays) assertTrue(where, carGot || carSilent);
            if (!call && top != null && !topCar && topPlays) assertTrue(where, !carGot && !headsetGot && (appGot || key >= 3));
            if (appGot) direct++; if (carGot) toCar++; if (headsetGot) headset++;
        }
        System.err.println("thang vao app " + direct + ", xe " + toCar + ", nhu tai nghe " + headset + ", khong ai " + none);
        assertTrue(direct > 5_000 && toCar > 5_000 && headset > 50);
    }
}
