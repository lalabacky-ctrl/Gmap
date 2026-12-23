package xegia;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

import com.geely.sdk.avm.api.AvmAPI;

import java.lang.reflect.Field;

/**
 * Camera 360 GIẢ, cắm vào AutoKeyServer thay cho cái thật: hiện một khung hình để thấy nút có ăn.
 * Đang mở mà AutoKeyServer gọi lần nữa thì tắt.
 */
public final class Camera360 extends AvmAPI {
    private static final float WIDTH = 620, HEIGHT = 380;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final View frame;
    private volatile boolean open;

    /** Gọi sau khi AutoKeyServer khởi động xong, kẻo nó gắn lại camera thật. */
    public static void install(Context app) throws ReflectiveOperationException {
        Field api = Class.forName("com.flyme.auto.keyserver.manager.AVMManager").getDeclaredField("mAvmAPI");
        api.setAccessible(true);
        api.set(null, new Camera360(app));
    }

    private Camera360(Context app) {
        WindowManager windows = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
        DisplayMetrics screen = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(screen);
        float unit = Math.min(Math.max(screen.widthPixels, screen.heightPixels) / 1280f,
                Math.min(screen.widthPixels, screen.heightPixels) / 720f);
        frame = new Frame(app, unit);
        frame.setVisibility(View.GONE);
        frame.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeAvm(); }
        });
        WindowManager.LayoutParams place = new WindowManager.LayoutParams(Math.round(WIDTH * unit),
                Math.round(HEIGHT * unit), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        place.setTitle("AutoKey camera gia");
        windows.addView(frame, place);
    }

    @Override public int getAvmCurrentStatus() { return open ? 1 : 0; }

    @Override public int openAvm() { return show(true); }

    @Override public int closeAvm() { return show(false); }

    private int show(boolean now) {
        open = now;
        Log.i("FakeCar", "camera 360 " + (now ? "mo" : "tat"));
        main.post(new Runnable() {
            @Override public void run() { frame.setVisibility(open ? View.VISIBLE : View.GONE); }
        });
        return 0;
    }

    /** Xe nhìn từ trên xuống, bốn phía là vùng camera quét. */
    private static final class Frame extends View {
        private static final int TEAL = 0x3CCFC0, BLUE = 0x5B8CFF;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final RectF box = new RectF();
        private final Path path = new Path();
        private final float unit;

        Frame(Context context, float unit) {
            super(context);
            this.unit = unit;
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.scale(unit, unit);
            round(canvas, WIDTH / 2, HEIGHT / 2, WIDTH - 2, HEIGHT - 2, 26, 0xFF0B0F18, 0x33FFFFFF);

            float x = WIDTH / 2, y = 200;
            for (int i = 4; i > 0; i--) { // vạch ước lượng khoảng cách quanh xe
                round(canvas, x, y, 78 + i * 34, 150 + i * 24, 24 + i * 7, 0, (0x99 - i * 0x1C) << 24 | TEAL);
            }
            for (int side = -1; side <= 1; side += 2) {
                wedge(canvas, x, y + side * 77, 0, side, 34, 58, 52, TEAL);
                wedge(canvas, x + side * 41, y, side, 0, 58, 84, 86, BLUE);
            }

            round(canvas, x, y, 76, 152, 26, 0xFF1C2435, 0xFFB9C3D6);
            glass(canvas, x, y - 40, 24, 19, 20);
            glass(canvas, x, y + 50, 18, 23, 14);
            round(canvas, x, y + 6, 44, 58, 10, 0xFF263047, 0x33FFFFFF);

            label(canvas, "Camera 360 đang mở", 36, 22, 0xFFF2F4F8, "sans-serif-light");
            label(canvas, "Hình giả để thử nút. Bấm nút lần nữa hoặc chạm vào đây để tắt.", HEIGHT - 20, 14,
                    0xFF8C96AB, "sans-serif");
        }

        private void round(Canvas canvas, float x, float y, float width, float height, float radius,
                           int fill, int line) {
            box.set(x - width / 2, y - height / 2, x + width / 2, y + height / 2);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(fill);
            canvas.drawRoundRect(box, radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.4f);
            paint.setColor(line);
            canvas.drawRoundRect(box, radius, radius, paint);
        }

        /** Hình quạt từ mép xe tỏa ra hướng (dx, dy), xa dần thì mờ dần. */
        private void wedge(Canvas canvas, float x, float y, int dx, int dy, float near, float far, float length,
                           int color) {
            float endX = x + dx * length, endY = y + dy * length;
            path.rewind();
            path.moveTo(x - dy * near, y - dx * near);
            path.lineTo(endX - dy * far, endY - dx * far);
            path.lineTo(endX + dy * far, endY + dx * far);
            path.lineTo(x + dy * near, y + dx * near);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(x, y, endX, endY, 0x66000000 | color, color, Shader.TileMode.CLAMP));
            canvas.drawPath(path, paint);
            paint.setShader(null);
        }

        /** Kính trước / sau: hình thang, nửa bề ngang trên và dưới. */
        private void glass(Canvas canvas, float x, float y, float top, float bottom, float height) {
            path.rewind();
            path.moveTo(x - top, y - height / 2);
            path.lineTo(x + top, y - height / 2);
            path.lineTo(x + bottom, y + height / 2);
            path.lineTo(x - bottom, y + height / 2);
            path.close();
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF0B0F18);
            canvas.drawPath(path, paint);
        }

        private void label(Canvas canvas, String s, float y, float size, int color, String font) {
            paint.setStyle(Paint.Style.FILL);
            paint.setTypeface(Typeface.create(font, Typeface.NORMAL));
            paint.setTextSize(size);
            paint.setColor(color);
            canvas.drawText(s, WIDTH / 2, y, paint);
        }
    }
}
