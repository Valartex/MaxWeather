package ru.maxweather;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

public final class WeatherIconView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private int code = 2;
    private boolean day = true;

    public WeatherIconView(Context context, AttributeSet attrs) { super(context, attrs); }

    void setWeather(int code, boolean day) {
        this.code = code;
        this.day = day;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float size = Math.min(getWidth(), getHeight());
        canvas.save();
        canvas.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
        canvas.scale(size / 64, size / 64);
        paint.setStrokeWidth(2.5f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setAlpha(255);
        if (code < 0) {
            paint.setColor(getContext().getColor(R.color.muted));
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(36);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("?", 32, 44, paint);
        } else {
            if (code <= 2) drawSunOrMoon(canvas);
            if (code != 0) drawCloud(canvas);
        }
        canvas.restore();
    }

    private void drawSunOrMoon(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(day ? getContext().getColor(R.color.sky) : getContext().getColor(R.color.time));
        canvas.drawCircle(38, 23, 11, paint);
        if (day) {
            for (int index = 0; index < 8; index++) {
                double angle = index * Math.PI / 4;
                canvas.drawLine(38 + (float) Math.cos(angle) * 15, 23 + (float) Math.sin(angle) * 15,
                        38 + (float) Math.cos(angle) * 18, 23 + (float) Math.sin(angle) * 18, paint);
            }
        } else {
            paint.setColor(getContext().getColor(R.color.background));
            canvas.drawCircle(43, 18, 10, paint);
        }
    }

    private void drawCloud(Canvas canvas) {
        boolean snow = (code >= 71 && code <= 77) || code == 85 || code == 86;
        if (snow) drawSnow(canvas);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xffd9e8f7);
        path.reset();
        path.moveTo(14, 45);
        path.cubicTo(1, 45, 3, 29, 15, 29);
        path.cubicTo(18, 12, 42, 15, 45, 31);
        path.cubicTo(60, 28, 62, 45, 49, 45);
        path.close();
        canvas.drawPath(path, paint);
        if (code == 45 || code == 48) {
            paint.setColor(getContext().getColor(R.color.muted));
            canvas.drawLine(9, 51, 52, 51, paint);
            canvas.drawLine(15, 57, 46, 57, paint);
        } else if (code >= 51 && !snow) {
            paint.setColor(getContext().getColor(R.color.rain));
            for (int index = 0; index < 3; index++) {
                float x = 19 + index * 13;
                canvas.drawLine(x + 1, 53, x - 2, 58, paint);
            }
            if (code >= 95) {
                paint.setColor(getContext().getColor(R.color.sky));
                path.reset();
                path.moveTo(34, 36); path.lineTo(26, 49); path.lineTo(33, 49);
                path.lineTo(29, 61); path.lineTo(43, 44); path.lineTo(35, 44);
                path.close();
                canvas.drawPath(path, paint);
                paint.setAlpha(255);
            }
        }
    }

    private void drawSnow(Canvas canvas) {
        paint.setColor(getContext().getColor(R.color.cold));
        paint.setStrokeWidth(1.8f);
        for (int index = 0; index < 3; index++) {
            float x = 17 + index * 15;
            canvas.drawLine(x - 2, 53, x + 2, 53, paint);
            canvas.drawLine(x, 51, x, 55, paint);
        }
        paint.setAlpha(255);
        paint.setStrokeWidth(2.5f);
    }
}
