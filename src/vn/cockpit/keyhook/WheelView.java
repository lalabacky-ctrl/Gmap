package vn.cockpit.keyhook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.AsyncTask;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

import java.io.IOException;
import java.io.InputStream;

/** Hình vô lăng, đánh dấu chỗ các nút gán được, nháy nút vừa bấm. Ảnh và vị trí nút lấy theo app Coon. */
public final class WheelView extends FrameLayout {
    static final int GELLY_COLOR = 0xFF5B8CFF;
    static final int MODE_COLOR = 0xFF3CCFC0;
    static final int VOICE_COLOR = 0xFFB58CFF;
    private static final int MEDIA_COLOR = 0xFFFFB454;
    /** Tỉ lệ cao / rộng của ảnh. */
    private static final float ASPECT = 752f / 900f;
    // Vị trí các nút, tính theo phần của ảnh.
    private static final float GELLY_X = 0.765f, GELLY_Y = 0.443f;
    private static final float MODE_X = 0.774f, MODE_Y = 0.578f;
    private static final float VOICE_X = 0.136f, VOICE_Y = 0.561f;
    private static final float PREVIOUS_X = 0.751f, PLAY_X = 0.809f, NEXT_X = 0.873f, MEDIA_Y = 0.509f;
    private static final long FLASH_MS = 700;
    /** Bán kính quầng sáng so với bề ngang vô lăng: vừa đủ để tắt hẳn trước mép màn hình. */
    private static final float GLOW = 0.54f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF area = new RectF();
    private final RectF pill = new RectF();
    private final View gellyRing;
    private final View modeRing;
    private final View voiceRing;
    private final View mediaRing;
    private Bitmap wheel;
    private Shader glow;
    private long lastFlash;

    public WheelView(Context context) {
        super(context);
        setWillNotDraw(false);
        gellyRing = ring(GELLY_COLOR);
        modeRing = ring(MODE_COLOR);
        voiceRing = ring(VOICE_COLOR);
        mediaRing = ring(MEDIA_COLOR);
        // Giải nén ảnh ở luồng phụ để màn hình lên ngay, có ảnh thì hiện dần.
        setAlpha(0);
        final Handler main = new Handler(Looper.getMainLooper());
        AsyncTask.THREAD_POOL_EXECUTOR.execute(new Runnable() {
            @Override public void run() {
                final Bitmap image = readImage();
                main.post(new Runnable() {
                    @Override public void run() {
                        wheel = image;
                        invalidate();
                        animate().alpha(1).setDuration(250).withLayer();
                    }
                });
            }
        });
    }

    private Bitmap readImage() {
        try (InputStream in = getContext().getAssets().open("autokey/wheel.webp")) {
            return BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            Log.w("AutoKey", "không mở được ảnh vô lăng", e);
            return null;
        }
    }

    /** Vòng sáng tỏa ra từ nút khi nút thật được bấm. Bình thường thì ẩn. */
    private View ring(int color) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        View v = new View(getContext());
        v.setBackground(circle);
        v.setAlpha(0);
        addView(v);
        return v;
    }

    /** Nháy nút vừa bấm trên vô lăng thật. Một lần bấm có nhiều dòng nhật ký nên chỉ nháy một lần. */
    void flash(String key) {
        long now = SystemClock.uptimeMillis();
        if (now - lastFlash < FLASH_MS) return;
        lastFlash = now;
        View ring = Config.MODE.equals(key) ? modeRing : Config.HOME.equals(key) ? gellyRing
                : Config.VOICE.equals(key) ? voiceRing : mediaRing;
        if (ring == mediaRing) { // một vòng dùng chung cho cả cụm nút nhạc
            place(ring, Config.NEXT.equals(key) ? NEXT_X : Config.PREVIOUS.equals(key) ? PREVIOUS_X : PLAY_X, MEDIA_Y);
        }
        ring.setAlpha(0.85f);
        ring.setScaleX(0.25f);
        ring.setScaleY(0.25f);
        ring.animate().alpha(0).scaleX(1).scaleY(1).setDuration(FLASH_MS)
                .setInterpolator(new DecelerateInterpolator());
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldW, int oldH) {
        float w = Math.min(width, height / ASPECT) * 0.96f;
        float h = w * ASPECT;
        area.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2);
        // Quầng sáng mờ phía sau để vô lăng nổi khỏi nền tối.
        glow = w <= 0 ? null : new RadialGradient(width / 2f, height / 2f, w * GLOW,
                new int[]{0x4A3A5A8C, 0x1F2C4470, 0x00000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        place(gellyRing, GELLY_X, GELLY_Y);
        place(modeRing, MODE_X, MODE_Y);
        place(voiceRing, VOICE_X, VOICE_Y);
    }

    private void place(View ring, float x, float y) {
        int cx = Math.round(area.left + x * area.width());
        int cy = Math.round(area.top + y * area.height());
        int r = Math.round(area.width() * 0.085f);
        ring.layout(cx - r, cy - r, cx + r, cy + r);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (glow != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(glow);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, area.width() * GLOW, paint);
            paint.setShader(null);
        }
        paint.setColor(0xFFFFFFFF);
        if (wheel != null) canvas.drawBitmap(wheel, null, area, paint);

        // Nhãn GELLY ở trên nút, hai nhãn kia ở dưới nút, không che logo giữa vô lăng.
        mark(canvas, "GELLY", GELLY_COLOR, GELLY_X, GELLY_Y, GELLY_Y - 0.1f);
        mark(canvas, "MODE", MODE_COLOR, MODE_X, MODE_Y, MODE_Y + 0.1f);
        mark(canvas, "TRÒ CHUYỆN", VOICE_COLOR, VOICE_X, VOICE_Y, VOICE_Y + 0.1f);
    }

    /** Chấm sáng trên nút, nối bằng vạch mảnh tới nhãn tên nút. */
    private void mark(Canvas canvas, String name, int color, float x, float pinY, float labelY) {
        float w = area.width();
        float px = area.left + x * w;
        float py = area.top + pinY * area.height();
        float ly = area.top + labelY * area.height();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, w * 0.0032f));
        paint.setColor(color);
        canvas.drawLine(px, ly, px, py, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color & 0x00FFFFFF | 0x33000000);
        canvas.drawCircle(px, py, w * 0.034f, paint);
        paint.setColor(color & 0x00FFFFFF | 0x66000000);
        canvas.drawCircle(px, py, w * 0.022f, paint);
        paint.setColor(color);
        canvas.drawCircle(px, py, w * 0.012f, paint);

        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextSize(w * 0.028f);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setLetterSpacing(0.14f);
        float halfW = paint.measureText(name) / 2 + w * 0.026f;
        float halfH = w * 0.029f;
        pill.set(px - halfW, ly - halfH, px + halfW, ly + halfH);
        paint.setColor(0xEB0E1320);
        canvas.drawRoundRect(pill, halfH, halfH, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        canvas.drawRoundRect(pill, halfH, halfH, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF2F4F8);
        canvas.drawText(name, px, ly - (paint.ascent() + paint.descent()) / 2, paint);
        paint.setLetterSpacing(0f);
    }
}
