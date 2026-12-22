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
import android.util.Log;
import android.view.View;

import java.io.IOException;
import java.io.InputStream;

/** Hình vô lăng, đánh dấu chỗ hai nút gán được. Ảnh và vị trí nút lấy theo app Coon. */
public final class WheelView extends View {
    static final int GELLY_COLOR = 0xFF5B8CFF;
    static final int MODE_COLOR = 0xFF3CCFC0;
    /** Tỉ lệ cao / rộng của ảnh. */
    private static final float ASPECT = 752f / 900f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF area = new RectF();
    private Bitmap wheel;
    private Shader glow;

    public WheelView(Context context) {
        super(context);
        try (InputStream in = context.getAssets().open("autokey/wheel.webp")) {
            wheel = BitmapFactory.decodeStream(in);
        } catch (IOException e) {
            Log.w("AutoKey", "không mở được ảnh vô lăng", e);
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(heightSpec)
                : Math.round(260 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldW, int oldH) {
        float w = Math.min(width, height / ASPECT) * 0.96f;
        float h = w * ASPECT;
        area.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2);
        // Quầng sáng mờ phía sau để vô lăng nổi khỏi nền tối.
        glow = w <= 0 ? null : new RadialGradient(width / 2f, height / 2f, w * 0.66f,
                new int[]{0x4A3A5A8C, 0x1F2C4470, 0x00000000}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (glow != null) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(glow);
            canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, area.width() * 0.66f, paint);
            paint.setShader(null);
        }
        paint.setColor(0xFFFFFFFF);
        if (wheel != null) canvas.drawBitmap(wheel, null, area, paint);

        // Tọa độ tính theo phần của ảnh.
        mark(canvas, "GELLY", GELLY_COLOR, 0.765f, 0.345f, 0.765f, 0.443f);
        mark(canvas, "MODE", MODE_COLOR, 0.605f, 0.578f, 0.774f, 0.578f);
    }

    /** Một nhãn tên nút, nối bằng vạch mảnh tới chấm sáng nằm đúng trên nút. */
    private void mark(Canvas canvas, String name, int color, float labelX, float labelY, float pinX, float pinY) {
        float w = area.width();
        float lx = area.left + labelX * w;
        float ly = area.top + labelY * area.height();
        float px = area.left + pinX * w;
        float py = area.top + pinY * area.height();

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, w * 0.0032f));
        paint.setColor(color);
        canvas.drawLine(lx, ly, px, py, paint);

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
        RectF pill = new RectF(lx - halfW, ly - halfH, lx + halfW, ly + halfH);
        paint.setColor(0xEB0E1320);
        canvas.drawRoundRect(pill, halfH, halfH, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        canvas.drawRoundRect(pill, halfH, halfH, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFFF2F4F8);
        canvas.drawText(name, lx, ly - (paint.ascent() + paint.descent()) / 2, paint);
        paint.setLetterSpacing(0f);
    }
}
