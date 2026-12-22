package test.nhac;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.IBinder;
import android.util.Log;
import android.view.KeyEvent;

/**
 * App nhạc GIẢ để thử nút vô lăng: có phiên nhạc, phát tiếng (im lặng), giành quyền phát như app thật.
 * Ra lệnh bằng adb: am startservice -n (gói)/test.nhac.Player -a (việc)
 *   phat, dung, tai, het, khong: phiên nhạc báo đang phát, đã dừng, đang tải, hết bài, không phát gì
 *   an: tắt phiên nhạc.   tieng, giong: chỉ phát ra tiếng nhạc / giọng chỉ đường, không có phiên nhạc
 */
public class Player extends Service implements AudioManager.OnAudioFocusChangeListener {
    /** Các lệnh YouTube 20.14.43 khai báo khi phát: phát, dừng, bài trước, bài kế, tua tới chỗ bất kỳ. */
    private static final long YOUTUBE = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
            | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SEEK_TO;

    private MediaSession session;
    private AudioTrack sound;
    private long actions = YOUTUBE;

    @Override
    public void onCreate() {
        startForeground(1, new Notification.Builder(this).setSmallIcon(android.R.drawable.ic_media_play).build());
        sound = sound(AudioAttributes.USAGE_MEDIA);
        session = new MediaSession(this, "YouTube playerlib");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { nhan("phat"); phat(); }
            @Override public void onPause() { nhan("dung"); dung(PlaybackState.STATE_PAUSED); }
            @Override public void onSkipToNext() { nhan("bai ke"); }
            @Override public void onSkipToPrevious() { nhan("bai truoc"); }
            @Override public void onFastForward() { nhan("tua toi"); }
            @Override public void onRewind() { nhan("tua lui"); }

            @Override public boolean onMediaButtonEvent(Intent i) {
                KeyEvent e = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if (e.getAction() == KeyEvent.ACTION_DOWN) nhan("phim " + e.getKeyCode());
                return super.onMediaButtonEvent(i);
            }
        });
    }

    private static AudioTrack sound(int usage) {
        byte[] silence = new byte[16000];
        AudioTrack t = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(usage).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(8000)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(silence.length).setTransferMode(AudioTrack.MODE_STATIC).build();
        t.write(silence, 0, silence.length);
        t.setLoopPoints(0, silence.length / 2, -1);
        return t;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        actions = i.getLongExtra("lenh", YOUTUBE);
        String viec = i.getAction();
        if ("phat".equals(viec)) phat();
        else if ("dung".equals(viec)) dung(PlaybackState.STATE_PAUSED);
        else if ("tai".equals(viec)) bao(PlaybackState.STATE_BUFFERING);
        else if ("het".equals(viec)) dung(PlaybackState.STATE_STOPPED);
        else if ("khong".equals(viec)) dung(PlaybackState.STATE_NONE);
        else if ("an".equals(viec)) an();
        else tieng("giong".equals(viec) ? AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE : AudioAttributes.USAGE_MEDIA);
        return START_NOT_STICKY;
    }

    private void nhan(String lenh) {
        Log.i("AppNhac", getPackageName() + " nhan: " + lenh);
    }

    private void an() {
        session.setActive(false);
        Log.i("AppNhac", getPackageName() + " trang thai an");
    }

    private void tieng(int usage) {
        sound.release();
        sound = sound(usage);
        sound.play();
        Log.i("AppNhac", getPackageName() + " trang thai tieng " + usage);
    }

    private void phat() {
        ((AudioManager) getSystemService(AUDIO_SERVICE)).requestAudioFocus(this,
                AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        sound.play();
        bao(PlaybackState.STATE_PLAYING);
    }

    private void dung(int state) {
        sound.pause();
        bao(state);
    }

    private void bao(int state) {
        session.setActive(true);
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions).setState(state, 0, 1).build());
        Log.i("AppNhac", getPackageName() + " trang thai " + state);
    }

    @Override
    public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            dung(PlaybackState.STATE_PAUSED);
        }
    }

    @Override
    public void onDestroy() {
        sound.release();
        session.release();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }
}
