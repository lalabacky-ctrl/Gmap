package vn.cockpit.keyhook;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.SystemClock;
import android.telecom.TelecomManager;
import android.util.Log;
import android.view.KeyEvent;

import com.flyme.auto.keyserver.interf.IMediaCenterManager;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Nút nhạc trên vô lăng: bài kế, bài trước, dừng / phát.
 *
 * Theo xe thì nút chỉ gửi lệnh tới trung tâm nhạc của xe, app cài thêm như YouTube không chắc nhận được.
 * Ở đây app cài thêm phát sau cùng thì nhận lệnh thẳng, còn lại để xe xử lý như cũ.
 * Mỗi lần bấm chỉ đi một đường, nếu không sẽ nhảy hai bài.
 *
 * Các hàm public thay cho đúng lời gọi cùng tên trong AutoKeyServer (xem patch.py),
 * nên phần gọi điện, CarPlay, chỉnh HUD phía trước vẫn chạy như cũ.
 */
public final class MediaKeys {
    private static final String TAG = "AutoKey";
    /** Đầu tên gói của các app theo xe: trung tâm nhạc của xe điều khiển chúng. */
    private static final String[] CAR_APPS = {
            "ecarx.", "com.ecarx.", "com.flyme.", "com.meizu.", "com.geely.", "com.njda.", "com.android."};
    /** Trùng đầu tên ở trên nhưng là app cài thêm. */
    private static final String CHROME = "com.android.chrome";
    /** Đang chuyển bài thì app có lúc báo "không phát gì": trong chừng này vẫn coi là app đang dùng. */
    private static final long STICKY_MS = 30_000;
    /** ...hoặc tắt phiên nhạc một thoáng. Lâu hơn chừng này là đã đóng app, trả nút về cho xe. */
    private static final long GONE_MS = 5_000;
    /** Xe phải còn phát sau khi app dừng quá chừng này mới tính là xe phát sau cùng. */
    private static final long CAR_NEWER_MS = 3_000;
    /** App vừa dừng thì tiếng còn vang một chút, đừng tưởng là chỗ khác đang phát. */
    private static final long FADE_MS = 2_000;
    private static final int PLAYER_STARTED = 2; // AudioPlaybackConfiguration.PLAYER_STATE_STARTED

    private static volatile boolean carPlaying;
    private static volatile long carPlayedAt;
    private static volatile String lastTarget;
    private static volatile long lastTargetAt;
    private static volatile long lastHoldAt;

    private MediaKeys() {
    }

    public static void playNext(IMediaCenterManager car) {
        if (!send(car, KeyEvent.KEYCODE_MEDIA_NEXT)) car.playNext();
    }

    public static void playPrevious(IMediaCenterManager car) {
        if (!send(car, KeyEvent.KEYCODE_MEDIA_PREVIOUS)) car.playPrevious();
    }

    /** Giữ nút bài kế: AutoKeyServer gọi lại mỗi nửa giây cho tới khi nhả. */
    public static void playFastForward(IMediaCenterManager car) {
        if (!send(car, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)) car.playFastForward();
    }

    public static void playFastRewind(IMediaCenterManager car) {
        if (!send(car, KeyEvent.KEYCODE_MEDIA_REWIND)) car.playFastRewind();
    }

    /** Nút dừng / phát hỏi trạng thái rồi mới ra lệnh. Đã gửi cho app thì trả null, AutoKeyServer sẽ thôi. */
    public static Integer getPlayState(IMediaCenterManager car) {
        return send(car, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) ? null : car.getPlayState();
    }

    /** Trung tâm nhạc của xe đổi trạng thái. Nhớ lúc xe còn phát, để biết xe hay app phát sau cùng. */
    public static void carState(ecarx.xsf.mediacenter.session.PlaybackState state) {
        boolean playing = state != null && isCarPlaying(state.getState());
        if (playing || carPlaying) carPlayedAt = SystemClock.elapsedRealtime();
        carPlaying = playing;
    }

    /** @return true = đã gửi cho app, xe không phải làm gì nữa */
    private static boolean send(IMediaCenterManager car, int key) {
        try {
            Context app = KeyHook.keyApp;
            return app != null && route(app, car, key);
        } catch (Throwable t) {
            Log.w(TAG, "lỗi nút nhạc, để xe xử lý", t);
            return false;
        }
    }

    private static boolean route(Context app, IMediaCenterManager car, int key) {
        long now = SystemClock.elapsedRealtime();
        boolean carPlays = isCarPlaying(car.getPlayState());
        if (carPlays) carPlayedAt = now;

        TelecomManager phone = app.getSystemService(TelecomManager.class);
        if (phone != null && phone.isInCall()) return leave(app, now, key, "đang gọi điện");

        // Vừa điều khiển một app và từ đó tới giờ xe không phát gì.
        boolean recent = !carPlays && lastTargetAt > carPlayedAt && now - lastTargetAt < STICKY_MS;
        // Android xếp app bắt đầu phát sau cùng lên đầu.
        List<MediaController> sessions = app.getSystemService(MediaSessionManager.class).getActiveSessions(null);
        MediaController top = sessions.isEmpty() ? null : sessions.get(0);
        PlaybackState state = top == null ? null : top.getPlaybackState();
        boolean playing = state != null && isPlaying(state.getState());
        if (top == null || isCarApp(top.getPackageName())) {
            boolean changing = recent && now - lastTargetAt < GONE_MS && !playing && !contains(sessions, lastTarget);
            if (changing) return pressLikeHeadset(app, now, key);
            return leave(app, now, key, top == null ? "không có app nào phát" : "app theo xe: " + top.getPackageName());
        }

        String name = top.getPackageName();
        boolean supported = state != null && (state.getActions() & action(key, playing)) != 0;
        if (!playing && !(recent && name.equals(lastTarget))) {
            String reason = whyCar(app, name, state, supported, carPlays, now);
            if (reason != null) return leave(app, now, key, reason);
        }
        command(top, key, playing, supported);
        lastTarget = name;
        lastTargetAt = now;
        note(app, now, key, playing, supported ? "" : " (app không báo có lệnh này)", Config.PLAYER_PREFIX + name);
        return true;
    }

    /** App đứng đầu đang không phát. @return null = vẫn gửi cho app, khác null = lý do để xe xử lý */
    private static String whyCar(Context app, String name, PlaybackState state, boolean supported, boolean carPlays, long now) {
        if (carPlays) return "xe đang phát";
        int playback = state == null ? PlaybackState.STATE_NONE : state.getState();
        // Hết video hay lỗi mạng thì app vẫn mở, còn nhận được lệnh nào thì đưa lệnh đó.
        boolean resting = playback == PlaybackState.STATE_PAUSED
                || supported && (playback == PlaybackState.STATE_STOPPED || playback == PlaybackState.STATE_ERROR);
        if (!resting) return name + " đang tắt";
        long since = state.getLastPositionUpdateTime();
        if (name.equals(lastTarget)) since = Math.max(since, lastTargetAt);
        if (carPlayedAt > since + CAR_NEWER_MS) return "xe phát sau cùng";
        return now - since > FADE_MS && carSounds(app) ? "app theo xe đang phát" : null;
    }

    /**
     * App theo xe có đang phát ra tiếng mà trung tâm nhạc không báo không. Giọng chỉ đường và app cài thêm khác
     * thì không tính, kẻo bấm phát tiếp đúng lúc đang chỉ đường lại thành bật nhạc của xe.
     */
    private static boolean carSounds(Context app) {
        AudioManager audio = app.getSystemService(AudioManager.class);
        if (!audio.isMusicActive()) return false;
        try {
            // Hai hàm này chỉ app hệ thống gọi được nên SDK không có.
            Method playerState = AudioPlaybackConfiguration.class.getMethod("getPlayerState");
            Method clientUid = AudioPlaybackConfiguration.class.getMethod("getClientUid");
            boolean known = false;
            for (AudioPlaybackConfiguration player : audio.getActivePlaybackConfigurations()) {
                if ((Integer) playerState.invoke(player) != PLAYER_STARTED) continue;
                known = true;
                int usage = player.getAudioAttributes().getUsage();
                if (usage != AudioAttributes.USAGE_MEDIA && usage != AudioAttributes.USAGE_UNKNOWN) continue;
                String[] names = app.getPackageManager().getPackagesForUid((Integer) clientUid.invoke(player));
                if (names == null) return true;
                for (String name : names) if (isCarApp(name)) return true;
            }
            return !known;
        } catch (ReflectiveOperationException e) {
            return true; // không rõ ai phát: coi như là xe
        }
    }

    private static long action(int key, boolean playing) {
        switch (key) {
            case KeyEvent.KEYCODE_MEDIA_NEXT: return PlaybackState.ACTION_SKIP_TO_NEXT;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: return PlaybackState.ACTION_SKIP_TO_PREVIOUS;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: return PlaybackState.ACTION_FAST_FORWARD;
            case KeyEvent.KEYCODE_MEDIA_REWIND: return PlaybackState.ACTION_REWIND;
            default: return PlaybackState.ACTION_PLAY_PAUSE
                    | (playing ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY);
        }
    }

    /** Gửi lệnh chuẩn của Android cho đúng app đó. */
    private static void command(MediaController target, int key, boolean playing, boolean supported) {
        if (!supported) {
            if (isHold(key)) return; // app không có tua
            // Có app không khai báo nhưng vẫn nghe phím tai nghe. App không cần thì tự bỏ qua.
            target.dispatchMediaButtonEvent(event(KeyEvent.ACTION_DOWN, key));
            target.dispatchMediaButtonEvent(event(KeyEvent.ACTION_UP, key));
            return;
        }
        MediaController.TransportControls controls = target.getTransportControls();
        switch (key) {
            case KeyEvent.KEYCODE_MEDIA_NEXT: controls.skipToNext(); break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: controls.skipToPrevious(); break;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: controls.fastForward(); break;
            case KeyEvent.KEYCODE_MEDIA_REWIND: controls.rewind(); break;
            default:
                if (playing) controls.pause();
                else controls.play();
        }
    }

    /** App vừa điều khiển tạm thời không có phiên nhạc: bấm như tai nghe, Android tự đưa tới app phát gần nhất. */
    private static boolean pressLikeHeadset(Context app, long now, int key) {
        AudioManager audio = app.getSystemService(AudioManager.class);
        audio.dispatchMediaKeyEvent(event(KeyEvent.ACTION_DOWN, key));
        audio.dispatchMediaKeyEvent(event(KeyEvent.ACTION_UP, key));
        note(app, now, key, false, " (app đang đổi bài)", Config.PLAYER_PREFIX + lastTarget);
        return true;
    }

    private static KeyEvent event(int action, int key) {
        long now = SystemClock.uptimeMillis();
        return new KeyEvent(now, now, action, key, 0);
    }

    private static boolean leave(Context app, long now, int key, String reason) {
        note(app, now, key, false, " → để xe xử lý (" + reason + ")", null);
        return false;
    }

    private static void note(Context app, long now, int key, boolean playing, String more, String target) {
        String button;
        switch (key) {
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: button = Config.NEXT; break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND: button = Config.PREVIOUS; break;
            default: button = Config.PLAY;
        }
        String line = Config.keyName(button);
        if (isHold(key)) {
            boolean repeat = now - lastHoldAt < 1_000;
            lastHoldAt = now;
            if (repeat) return; // vẫn đang giữ, đã ghi rồi
            line += " giữ lâu";
        } else if (button.equals(Config.PLAY) && target != null) {
            line += playing ? " (dừng)" : " (phát)";
        }
        KeyHook.note(app, line + more, target);
    }

    private static boolean isHold(int key) {
        return key == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD || key == KeyEvent.KEYCODE_MEDIA_REWIND;
    }

    private static boolean contains(List<MediaController> sessions, String name) {
        for (MediaController c : sessions) if (c.getPackageName().equals(name)) return true;
        return false;
    }

    private static boolean isCarApp(String name) {
        if (CHROME.equals(name)) return false;
        for (String prefix : CAR_APPS) if (name.startsWith(prefix)) return true;
        return false;
    }

    private static boolean isPlaying(int state) {
        switch (state) {
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:
            case PlaybackState.STATE_SKIPPING_TO_NEXT:
                return true;
            default:
                return false;
        }
    }

    /** Mã trạng thái của trung tâm nhạc trên xe: 1 phát, 3 đang tải, 4 / 5 tua, 9 / 10 chuyển bài. */
    private static boolean isCarPlaying(Integer state) {
        return state != null && (state == 1 || state == 3 || state == 4 || state == 5 || state == 9 || state == 10);
    }
}
