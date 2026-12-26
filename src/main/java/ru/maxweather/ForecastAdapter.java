package ru.maxweather;

import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

final class ForecastAdapter extends RecyclerView.Adapter<ForecastAdapter.Page> {
    private final MainActivity activity;
    private Forecast forecast;
    private String status = "";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM", WeatherText.RUSSIAN);

    ForecastAdapter(MainActivity activity) { this.activity = activity; }

    void setStatus(String value) {
        if (status.equals(value)) return;
        status = value;
        notifyItemChanged(0, Boolean.TRUE);
    }

    void refreshHours() { if (forecast != null) notifyItemChanged(1, Boolean.FALSE); }

    void setForecast(Forecast value) {
        int previousCount = getItemCount();
        forecast = value;
        int count = getItemCount();
        if (count < previousCount) notifyItemRangeRemoved(count, previousCount - count);
        notifyItemRangeChanged(0, Math.min(count, previousCount));
        if (count > previousCount) notifyItemRangeInserted(previousCount, count - previousCount);
    }

    @Override public int getItemCount() { return forecast == null ? 1 : 7; }

    @Override public int getItemViewType(int position) { return forecast == null ? 0 : position == 0 ? 1 : position == 1 ? 3 : 2; }

    @Override public Page onCreateViewHolder(ViewGroup parent, int type) {
        int layout = type == 0 ? R.layout.page_empty : type == 1 ? R.layout.page_current
                : type == 3 ? R.layout.page_today : R.layout.page_day;
        return new Page(LayoutInflater.from(parent.getContext()).inflate(layout, parent, false));
    }

    @Override public void onBindViewHolder(Page holder, int position) {
        if (position == 0) bindStatus(holder.itemView);
        if (forecast == null) {
            holder.itemView.findViewById(R.id.use_location).setOnClickListener(v -> activity.chooseAutomatic());
            holder.itemView.findViewById(R.id.choose_city).setOnClickListener(v -> activity.searchCity());
        } else if (position == 0) bindCurrent(holder.itemView);
        else if (position == 1) bindHours(holder.itemView);
        else bindDay(holder.itemView, position - 1);
    }

    @Override public void onBindViewHolder(Page holder, int position, List<Object> payloads) {
        if (position == 0 && !payloads.isEmpty()) bindStatus(holder.itemView);
        else if (position == 1 && forecast != null && !payloads.isEmpty()) refreshHours(holder.itemView);
        else onBindViewHolder(holder, position);
    }

    private void bindStatus(View view) { text(view, R.id.status, status); }

    private void bindCurrent(View view) {
        long now = System.currentTimeMillis() / 1000;
        temperatureText(view, R.id.temperature, WeatherText.temperature(forecast.temperature));
        ((WeatherIconView) view.findViewById(R.id.icon)).setWeather(forecast.code, forecast.isDay);
        String condition = activity.getString(WeatherText.conditionResource(forecast.code));
        if (Math.abs(now - forecast.currentTime) > 5400) {
            condition = activity.getString(R.string.saved_current_short, WeatherText.time(forecast.currentTime, forecast.zone));
        }
        text(view, R.id.condition, condition);
        temperatureText(view, R.id.feels, activity.getString(R.string.feels_like, WeatherText.temperature(forecast.feelsLike)));
        view.findViewById(R.id.feels).setContentDescription(activity.getString(R.string.feels_like, WeatherText.temperature(forecast.feelsLike)));
        text(view, R.id.wind, WeatherText.wind(activity, forecast.wind, forecast.direction));
        text(view, R.id.precipitation, activity.getString(R.string.precip_value, WeatherText.number(forecast.precipitation)));
        text(view, R.id.announcement, WeatherText.outlook(activity, forecast, now));
        Forecast.Day day = forecast.day(forecast.date(now));
        temperatureText(view, R.id.day_summary, WeatherText.dailyNarrative(activity, forecast, day, true));
    }

    private void bindDay(View view, int offset) {
        LocalDate date = forecast.date(System.currentTimeMillis() / 1000).plusDays(offset);
        text(view, R.id.day_title, activity.getString(R.string.day_heading,
                date.format(DateTimeFormatter.ofPattern("EEEE", WeatherText.RUSSIAN)),
                date.format(DateTimeFormatter.ofPattern("dd.MM", WeatherText.RUSSIAN))));
        Forecast.Day day = forecast.day(date);
        String minimum = WeatherText.temperature(day == null ? Double.NaN : day.minimum);
        String maximum = WeatherText.temperature(day == null ? Double.NaN : day.maximum);
        SpannableString temperatures = WeatherText.styledTemperatures(activity, activity.getString(R.string.day_temperature_values, minimum, maximum));
        int separatorStart = minimum.length();
        int separatorEnd = temperatures.length() - maximum.length();
        temperatures.setSpan(new ForegroundColorSpan(activity.getColor(R.color.muted)), separatorStart, separatorEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView temperatureView = view.findViewById(R.id.day_temperatures);
        temperatureView.setText(temperatures);
        temperatureView.setContentDescription(activity.getString(R.string.day_temperature_description, minimum, maximum));
        ((WeatherIconView) view.findViewById(R.id.day_icon)).setWeather(day == null ? -1 : day.code, true);
        temperatureText(view, R.id.day_narrative, WeatherText.dailyNarrative(activity, forecast, day, false));
        view.setScrollY(0);
    }

    private void bindHours(View view) {
        long now = System.currentTimeMillis() / 1000;
        LinearLayout rows = view.findViewById(R.id.hour_rows);
        rows.removeAllViews();
        List<Forecast.Hour> hours = forecast.upcomingHours(now);
        view.setTag(hours);
        LocalDate previousDate = forecast.date(now);
        for (Forecast.Hour hour : hours) {
            LocalDate date = forecast.date(hour.time);
            if (!date.equals(previousDate)) {
                TextView heading = new TextView(activity);
                heading.setTextAppearance(R.style.BodyText);
                heading.setText(activity.getString(R.string.hour_next_date, activity.getString(R.string.tomorrow), DATE.format(date)));
                float density = activity.getResources().getDisplayMetrics().density;
                heading.setPadding(0, Math.round(10 * density), 0, Math.round(6 * density));
                heading.setTextColor(activity.getColor(R.color.accent));
                rows.addView(heading);
            }
            previousDate = date;
            View row = LayoutInflater.from(activity).inflate(R.layout.hour_row, rows, false);
            row.setTag(hour.time);
            String time = WeatherText.time(hour.time, forecast.zone);
            String descriptionTime = activity.getString(R.string.hour_next_date, DATE.format(date), time);
            String temperature = WeatherText.temperature(hour.temperature);
            text(row, R.id.hour_time, time);
            temperatureText(row, R.id.hour_temperature, temperature);
            text(row, R.id.hour_rain_amount, activity.getString(R.string.rain_amount, WeatherText.number(hour.precipitation)));
            text(row, R.id.hour_probability, activity.getString(R.string.probability_number, WeatherText.number(hour.probability)));
            boolean wet = hasPrecipitation(hour.precipitation);
            // Скрываем значения, сохраняя ширину колонки для выравнивания таблицы.
            row.findViewById(R.id.hour_rain).setVisibility(wet ? View.VISIBLE : View.INVISIBLE);
            text(row, R.id.hour_wind, WeatherText.number(hour.wind));
            ((WeatherIconView) row.findViewById(R.id.hour_icon)).setWeather(hour.code, hour.isDay);
            row.setContentDescription(wet ? activity.getString(R.string.hour_description, descriptionTime, temperature,
                    activity.getString(WeatherText.conditionResource(hour.code)), WeatherText.number(hour.precipitation),
                    WeatherText.number(hour.probability), WeatherText.number(hour.wind))
                    : activity.getString(R.string.hour_description_no_precipitation, descriptionTime, temperature,
                    activity.getString(WeatherText.conditionResource(hour.code)), WeatherText.number(hour.wind)));
            row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            rows.addView(row);
        }
        if (hours.isEmpty()) addEmptyHours(rows);
    }

    private void refreshHours(View view) {
        long now = System.currentTimeMillis() / 1000;
        if (forecast.upcomingHours(now).equals(view.getTag())) return;
        LinearLayout rows = view.findViewById(R.id.hour_rows);
        ScrollView scroll = view.findViewById(R.id.hour_scroll);
        Object anchor = null;
        int offset = 0;
        for (int index = 0; index < rows.getChildCount(); index++) {
            View row = rows.getChildAt(index);
            if (row.getTag() instanceof Long && row.getBottom() > scroll.getScrollY()) {
                anchor = row.getTag();
                offset = scroll.getScrollY() - row.getTop();
                break;
            }
        }
        // При сдвиге окна добавляем новый последний час и сохраняем читаемую строку.
        bindHours(view);
        View anchorRow = anchor == null ? null : rows.findViewWithTag(anchor);
        int anchorOffset = offset;
        scroll.post(() -> scroll.scrollTo(0, anchorRow == null ? 0 : Math.max(0, anchorRow.getTop() + anchorOffset)));
    }

    private void addEmptyHours(LinearLayout rows) {
        TextView empty = new TextView(activity);
        empty.setTextAppearance(R.style.BodyText);
        empty.setText(R.string.no_hours);
        empty.setTextColor(activity.getColor(R.color.muted));
        rows.addView(empty);
    }

    private static boolean hasPrecipitation(double amount) { return Double.isFinite(amount) && amount > 0; }

    private void temperatureText(View root, int id, String value) {
        ((TextView) root.findViewById(id)).setText(WeatherText.styledTemperatures(activity, value));
    }

    private static void text(View root, int id, String value) { ((TextView) root.findViewById(id)).setText(value); }

    static final class Page extends RecyclerView.ViewHolder { Page(View view) { super(view); } }
}
