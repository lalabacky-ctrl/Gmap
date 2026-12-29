package vn.cockpit.keyhook;

import android.car.hardware.property.CarPropertyManager;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * Nút vô lăng GIẢ, chỉ có ở bản giả lập: bảng nhỏ nổi trên mọi app.
 *
 * Nhấn chuột xuống là xe báo nhấn, nhả chuột là xe báo nhả, nên bấm 1 / 2 / 3 lần hay giữ lâu đều như nút thật.
 * Kéo bảng để dời chỗ, bấm dấu trừ để thu gọn.
 */
public final class NutGia extends View {
    /** Tín hiệu xe gửi cho mỗi lần bấm. */
    private static final int PRESS = 1, RELEASE = 2, LONG_HOLD = 4;
    private static final int LONG_HOLD_MS = 600;

    private static final int PANEL = 0xFA141A27, LINE = 0x2EFFFFFF, TEXT = 0xFFF2F4F8, MUTED = 0xFF8C96AB;
    private static final String HINT = "Bản giả lập  ·  bấm như nút thật trên vô lăng";

    // Kích thước theo đơn vị thiết kế, màn hình ngang 1280 x 720.
    private static final float WIDTH = 420, HEIGHT = 86, TOP = 12, BOTTOM = 56, STATUS_Y = 74;
    private static final float SMALL_WIDTH = 102, SMALL_HEIGHT = 40;
    private static final float MINUS_X = 401, TOUCH_SLOP = 8;

    private enum Key {
        GELLY(0x41030e00, WheelView.GELLY_COLOR, 36, 112),
        MODE(0x41031000, WheelView.MODE_COLOR, 116, 186),
        VOICE(0x41020500, WheelView.VOICE_COLOR, 190, 230),
        PREVIOUS(0x41020400, 0xFFFFFFFF, 246, 288),
        PLAY(0x41020800, 0xFFFFFFFF, 292, 334),
        NEXT(0x41020200, 0xFFFFFFFF, 338, 382);

        final int property, color;
        final float left, right;

        Key(int property, int color, float left, float right) {
            this.property = property;
            this.color = color;
            this.left = left;
            this.right = right;
        }

        /** Vẽ bằng hình, không bằng chữ. */
        boolean isIcon() { return left > MODE.right; }
    }

    private final CarPropertyManager car;
    private final WindowManager windows;
    private final WindowManager.LayoutParams place;
    private final float unit;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    private String status = HINT;
    private boolean small;
    private Key pressed;
    /** Chỗ chuột nắm vào bảng, và đã kéo đi chưa. */
    private float grabX, grabY;
    private boolean dragged;

    private final Runnable longHold = new Runnable() {
        @Override public void run() { if (pressed != null) car.fire(pressed.property, LONG_HOLD); }
    };

    public static void show(Context app, CarPropertyManager car) {
        NutGia panel = new NutGia(app, car);
        panel.windows.addView(panel, panel.place);
    }

    /** Ghi lỗi thành một dòng trong nhật ký của AutoKey. */
    public static void logError(Context app, Throwable e) {
        StringBuilder line = new StringBuilder("LỖI: ").append(e);
        Throwable cause = e;
        while (cause.getCause() != null) cause = cause.getCause();
        if (cause != e) line.append(" ← ").append(cause);
        StackTraceElement[] calls = cause.getStackTrace();
        for (int i = 0; i < Math.min(calls.length, 8); i++) line.append(" ← ").append(calls[i]);
        Config.log(app, Config.logLine(System.currentTimeMillis(), line.toString().replace('\n', ' ')));
    }

    private NutGia(Context app, CarPropertyManager car) {
        super(app);
        this.car = car;
        windows = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics screen = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(screen);
        unit = Math.min(Math.max(screen.widthPixels, screen.heightPixels) / 1280f,
                Math.min(screen.widthPixels, screen.heightPixels) / 720f);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));

        place = new WindowManager.LayoutParams(px(WIDTH), px(HEIGHT),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        place.setTitle("AutoKey nut gia");
        place.gravity = Gravity.TOP | Gravity.LEFT;
        // Góc dưới bên trái: ở màn hình AutoKey thì chỗ đó trống, không che ô nào hay hộp chọn nào.
        place.x = px(32);
        place.y = screen.heightPixels - place.height - px(37);

        app.getContentResolver().registerContentObserver(Config.logUri(), false, new ContentObserver(new Handler()) {
            @Override public void onChange(boolean self) { showResult(); }
        });
    }

    private int px(float units) { return Math.round(units * unit); }

    /** Hiện kết quả lần bấm vừa rồi, bỏ phần giờ ở đầu dòng nhật ký. */
    private void showResult() {
        String result = Config.lastResult(Config.readLog(getContext()));
        status = result.isEmpty() ? HINT : result.substring(result.indexOf(' ') + 1);
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = keyAt(e.getX() / unit, e.getY() / unit);
                if (pressed != null) {
                    car.fire(pressed.property, PRESS);
                    postDelayed(longHold, LONG_HOLD_MS);
                } else {
                    int[] at = position();
                    grabX = e.getRawX() - at[0];
                    grabY = e.getRawY() - at[1];
                    dragged = false;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (pressed == null) drag(e.getRawX() - grabX, e.getRawY() - grabY);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (pressed != null) {
                    removeCallbacks(longHold);
                    car.fire(pressed.property, RELEASE);
                    pressed = null;
                } else if (!dragged && (small || e.getX() / unit > Key.NEXT.right)) {
                    resize();
                }
                break;
            default:
                return true;
        }
        invalidate();
        return true;
    }

    private Key keyAt(float x, float y) {
        if (small || y > BOTTOM + 4) return null;
        for (Key key : Key.values()) if (x >= key.left - 3 && x <= key.right + 3) return key;
        return null;
    }

    private int[] position() {
        int[] at = new int[2];
        getLocationOnScreen(at);
        return at;
    }

    private void drag(float x, float y) {
        int[] at = position();
        if (!dragged && Math.hypot(x - at[0], y - at[1]) < TOUCH_SLOP * unit) return;
        dragged = true;
        place.x = Math.round(x);
        place.y = Math.round(y);
        windows.updateViewLayout(this, place);
    }

    /** Thu gọn về giữa cạnh dưới của bảng, mở ra cũng từ đó. */
    private void resize() {
        int[] at = position();
        int width = place.width, height = place.height;
        small = !small;
        place.width = px(small ? SMALL_WIDTH : WIDTH);
        place.height = px(small ? SMALL_HEIGHT : HEIGHT);
        place.x = at[0] + (width - place.width) / 2;
        place.y = at[1] + height - place.height;
        windows.updateViewLayout(this, place);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.scale(unit, unit);
        if (small) {
            box(canvas, 0, 0, SMALL_WIDTH, SMALL_HEIGHT, 20, PANEL, LINE);
            grip(canvas, 18, SMALL_HEIGHT / 2);
            text(canvas, "Nút giả", 32, SMALL_HEIGHT / 2, 15, TEXT, Paint.Align.LEFT, 0);
            return;
        }
        box(canvas, 0, 0, WIDTH, HEIGHT, 22, PANEL, LINE);
        float middle = (TOP + BOTTOM) / 2;
        grip(canvas, 20, middle);
        for (Key key : Key.values()) {
            canvas.save();
            float x = (key.left + key.right) / 2;
            if (key == pressed) canvas.scale(0.95f, 0.95f, x, middle);
            int tint = key.color & 0x00FFFFFF;
            if (key.isIcon()) {
                box(canvas, key.left, TOP, key.right, BOTTOM, 14,
                        tint | (key == pressed ? 0x4D000000 : 0x14000000), tint | 0x1F000000);
                icon(canvas, key, x, middle);
            } else {
                box(canvas, key.left, TOP, key.right, BOTTOM, 22,
                        tint | (key == pressed ? 0x99000000 : 0x26000000), key.color);
                text(canvas, key.name(), x, middle, 16, TEXT, Paint.Align.CENTER, 0.12f);
            }
            canvas.restore();
        }
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(LINE);
        canvas.drawRect(237.5f, TOP + 8, 238.5f, BOTTOM - 8, paint);
        paint.setColor(MUTED);
        canvas.drawRect(MINUS_X - 7, middle - 1, MINUS_X + 7, middle + 1, paint);
        text.setTextSize(13);
        text.setLetterSpacing(0);
        float left = Key.GELLY.left;
        text(canvas, TextUtils.ellipsize(status, text, WIDTH - left - 16, TextUtils.TruncateAt.END).toString(),
                left, STATUS_Y - 4, 13, status.equals(HINT) ? MUTED : TEXT, Paint.Align.LEFT, 0);
    }

    private void box(Canvas canvas, float left, float top, float right, float bottom, float radius,
                     int fill, int line) {
        box.set(left + 0.75f, top + 0.75f, right - 0.75f, bottom - 0.75f);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawRoundRect(box, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f);
        paint.setColor(line);
        canvas.drawRoundRect(box, radius, radius, paint);
    }

    /** Chữ căn giữa theo chiều cao tại y. */
    private void text(Canvas canvas, String s, float x, float y, float size, int color, Paint.Align align,
                      float spacing) {
        text.setTextSize(size);
        text.setColor(color);
        text.setTextAlign(align);
        text.setLetterSpacing(spacing);
        canvas.drawText(s, x, y - (text.ascent() + text.descent()) / 2, text);
    }

    /** Sáu chấm: nắm vào đây mà kéo. */
    private void grip(Canvas canvas, float x, float y) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(MUTED);
        for (int row = -1; row <= 1; row++) {
            canvas.drawCircle(x - 3.5f, y + row * 7, 1.6f, paint);
            canvas.drawCircle(x + 3.5f, y + row * 7, 1.6f, paint);
        }
    }

    private void icon(Canvas canvas, Key key, float x, float y) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(TEXT);
        if (key == Key.VOICE) { // bóng nói
            box.set(x - 10, y - 9, x + 10, y + 5);
            paint.setColor(key.color);
            canvas.drawRoundRect(box, 5, 5, paint);
            path.rewind();
            path.moveTo(x - 5, y + 4);
            path.lineTo(x - 5, y + 11);
            path.lineTo(x + 2, y + 4);
            path.close();
            canvas.drawPath(path, paint);
        } else if (key == Key.PLAY) {
            triangle(canvas, x - 5, y, 1);
            canvas.drawRect(x + 4, y - 7, x + 6.5f, y + 7, paint);
            canvas.drawRect(x + 9, y - 7, x + 11.5f, y + 7, paint);
        } else {
            float forward = key == Key.NEXT ? 1 : -1;
            triangle(canvas, x - forward * 1.5f, y, forward);
            float bar = x + forward * 7;
            canvas.drawRect(bar - 1.25f, y - 7, bar + 1.25f, y + 7, paint);
        }
    }

    /** Tam giác chỉ sang phải (1) hoặc sang trái (-1). */
    private void triangle(Canvas canvas, float x, float y, float forward) {
        path.rewind();
        path.moveTo(x - forward * 6, y - 7.5f);
        path.lineTo(x + forward * 6, y);
        path.lineTo(x - forward * 6, y + 7.5f);
        path.close();
        canvas.drawPath(path, paint);
    }
}
