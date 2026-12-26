package ru.maxweather;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;

public final class RainChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArrayList<Forecast.Hour> hours = new ArrayList<>(6);
    private final ArrayList<String> labels = new ArrayList<>(6);
    private final ArrayList<String> amounts = new ArrayList<>(6);
    private double maximum = 0.1;

    public RainChartView(Context context, AttributeSet attrs) { super(context, attrs); }

    void setForecast(Forecast forecast, long now) {
        hours.clear(); labels.clear(); amounts.clear();
        maximum = 0.1;
        StringBuilder description = new StringBuilder();
        for (Forecast.Hour hour : forecast.hours) {
            if (hour.time <= now) continue;
            if (hours.size() == 6) break;
            hours.add(hour);
            String label = WeatherText.time(hour.time - 3600, forecast.zone);
            labels.add(label);
            String amount = WeatherText.number(hour.precipitation);
            amounts.add(amount);
            if (Double.isFinite(hour.precipitation)) maximum = Math.max(maximum, hour.precipitation);
            description.append(label).append(": ").append(getContext().getString(R.string.precip_value, amount)).append(". ");
        }
        setContentDescription(description.toString());
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float textSize = 16 * getResources().getDisplayMetrics().scaledDensity;
        float step = getWidth() / 6f;
        paint.setTextSize(textSize);
        paint.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < hours.size(); i++) {
            Forecast.Hour hour = hours.get(i);
            float x = step * (i + 0.5f);
            float baseline = getHeight() - textSize - 5 * density;
            float available = Math.max(2 * density, baseline - textSize - 8 * density);
            float height = Double.isFinite(hour.precipitation)
                    ? (float) Math.max(2 * density, available * hour.precipitation / maximum) : 2 * density;
            paint.setColor(Double.isFinite(hour.precipitation) && hour.precipitation >= 0.1 ? 0xff77b6ff : 0xff334862);
            canvas.drawRoundRect(x - step * .28f, baseline - height, x + step * .28f, baseline, 2 * density, 2 * density, paint);
            paint.setColor(0xffb8c8df);
            String label = labels.get(i);
            if (paint.measureText(label) > step - 4 * density) label = label.substring(0, 2);
            canvas.drawText(label, x, getHeight() - density, paint);
            paint.setColor(0xffd6e6fa);
            canvas.drawText(amounts.get(i), x, Math.max(textSize, baseline - height - 3 * density), paint);
        }
    }
}
