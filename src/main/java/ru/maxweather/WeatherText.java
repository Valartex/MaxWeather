package ru.maxweather;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WeatherText {
    static final Locale RUSSIAN = new Locale("ru", "RU");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", RUSSIAN);
    private static final Pattern TEMPERATURE = Pattern.compile("[+−]?\\d+°|—°");

    static SpannableString styledTemperatures(Context context, String text) {
        SpannableString result = new SpannableString(text);
        Matcher matcher = TEMPERATURE.matcher(text);
        while (matcher.find()) {
            char sign = text.charAt(matcher.start());
            int color = sign == '−' ? R.color.cold : sign == '+' ? R.color.warm
                    : sign == '—' ? R.color.muted : R.color.text;
            result.setSpan(new ForegroundColorSpan(context.getColor(color)), matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return result;
    }

    static String number(double value) {
        if (!Double.isFinite(value)) return "—";
        return String.format(RUSSIAN, "%.1f", value).replace(",0", "");
    }

    static String temperature(double value) {
        if (!Double.isFinite(value)) return "—°";
        long rounded = Math.round(value);
        return (rounded > 0 ? "+" : rounded < 0 ? "−" : "") + Math.abs(rounded) + "°";
    }

    static String time(long time, ZoneId zone) {
        return time <= 0 ? "—" : CLOCK.format(Instant.ofEpochSecond(time).atZone(zone));
    }

    static String wind(Context context, double value, double direction) {
        String suffix = "";
        if (Double.isFinite(direction)) {
            String[] directions = context.getResources().getStringArray(R.array.wind_directions);
            int index = ((int) Math.round(direction / 45) % 8 + 8) % 8;
            suffix = " " + directions[index];
        }
        return context.getString(R.string.wind_value, number(value)) + suffix;
    }

    static int conditionResource(int code) {
        if (code == 0) return R.string.weather_clear;
        if (code == 1 || code == 2) return R.string.weather_partly;
        if (code == 3) return R.string.weather_cloudy;
        if (code == 45 || code == 48) return R.string.weather_fog;
        if (code == 56 || code == 57 || code == 66 || code == 67) return R.string.weather_ice;
        if (code >= 51 && code <= 55) return R.string.weather_drizzle;
        if (code >= 61 && code <= 65) return R.string.weather_rain;
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.string.weather_snow;
        if (code >= 80 && code <= 82) return R.string.weather_showers;
        if (code >= 95 && code <= 99) return R.string.weather_storm;
        return R.string.unknown;
    }

    static int dayConditionResource(int code) {
        switch (code) {
            case 1: return R.string.weather_mostly_clear;
            case 2: return R.string.weather_variable_clouds;
            case 3: return R.string.weather_overcast;
            case 48: return R.string.weather_rime_fog;
            case 51: return R.string.weather_light_drizzle;
            case 55: return R.string.weather_dense_drizzle;
            case 61: return R.string.weather_light_rain;
            case 65: return R.string.weather_heavy_rain;
            case 71: return R.string.weather_light_snow;
            case 75: return R.string.weather_heavy_snow;
            case 77: return R.string.weather_snow_grains;
            case 80: return R.string.weather_light_showers;
            case 82: return R.string.weather_heavy_showers;
            case 85: return R.string.weather_snow_showers;
            case 86: return R.string.weather_heavy_snow_showers;
            case 96: case 99: return R.string.weather_storm_hail;
            case 97: return R.string.weather_heavy_storm;
            default: return conditionResource(code);
        }
    }

    static String dailyNarrative(Context context, Forecast forecast, Forecast.Day day, boolean today) {
        if (day == null) return context.getString(today ? R.string.narrative_today_unavailable : R.string.narrative_unavailable);
        ArrayList<String> sentences = new ArrayList<>();
        String weather;
        switch (day.code) {
            case 0: weather = context.getString(R.string.narrative_clear); break;
            case 1: weather = context.getString(R.string.narrative_mostly_clear); break;
            case 3: weather = context.getString(R.string.narrative_overcast); break;
            default:
                int resource = dayConditionResource(day.code);
                boolean plural = day.code == 80 || day.code == 82 || day.code == 85 || day.code == 86;
                weather = resource == R.string.unknown ? null : context.getString(plural ? R.string.narrative_expected_plural : R.string.narrative_expected,
                        context.getString(resource).toLowerCase(RUSSIAN));
        }
        if (weather == null) sentences.add(context.getString(R.string.narrative_conditions_unavailable));
        else sentences.add(context.getString(today ? R.string.narrative_today_weather : R.string.narrative_weather,
                today ? weather : weather.substring(0, 1).toUpperCase(RUSSIAN) + weather.substring(1)));

        if (!today) {
            sentences.add(periodTemperature(context, forecast.temperaturesFor(day.date, 0, 6), true));
            sentences.add(periodTemperature(context, forecast.temperaturesFor(day.date, 12, 18), false));
        } else if (Double.isFinite(day.minimum) && Double.isFinite(day.maximum)) {
            if (Math.round(day.minimum) == Math.round(day.maximum)) {
                sentences.add(context.getString(R.string.narrative_temperature_near,
                        temperature((day.minimum + day.maximum) / 2)));
            } else {
                sentences.add(context.getString(R.string.narrative_temperature_range,
                        temperature(day.minimum), temperature(day.maximum)));
            }
        } else if (Double.isFinite(day.maximum)) {
            sentences.add(context.getString(R.string.narrative_temperature_max, temperature(day.maximum)));
        } else if (Double.isFinite(day.minimum)) {
            sentences.add(context.getString(R.string.narrative_temperature_min, temperature(day.minimum)));
        }

        // На главной оставляем короткое описание; текущий ветер и осадки уже показаны отдельно.
        if (!today) {
            boolean amount = Double.isFinite(day.precipitation) && day.precipitation > 0;
            boolean chance = Double.isFinite(day.probability) && day.probability > 0;
            if (amount && chance) sentences.add(context.getString(R.string.narrative_precipitation_chance,
                    number(day.probability), number(day.precipitation)));
            else if (amount) sentences.add(context.getString(R.string.narrative_precipitation, number(day.precipitation)));
            else if (chance) sentences.add(context.getString(R.string.narrative_chance, number(day.probability)));
            else if (day.precipitation == 0 && day.probability == 0 && day.code >= 0 && day.code <= 3) {
                sentences.add(context.getString(R.string.narrative_dry));
            }

            if (day.wind == 0) sentences.add(context.getString(R.string.narrative_calm));
            else if (Double.isFinite(day.wind)) {
                if (Double.isFinite(day.direction)) {
                    String[] names = context.getResources().getStringArray(R.array.wind_direction_origin);
                    int index = ((int) Math.round(day.direction / 45) % 8 + 8) % 8;
                    sentences.add(context.getString(R.string.narrative_wind_direction, number(day.wind), names[index]));
                } else sentences.add(context.getString(R.string.narrative_wind, number(day.wind)));
            }
        }
        return String.join(" ", sentences);
    }

    private static String periodTemperature(Context context, Forecast.TemperatureRange range, boolean night) {
        if (range == null) return context.getString(night ? R.string.narrative_night_unavailable : R.string.narrative_day_unavailable);
        if (Math.round(range.minimum) == Math.round(range.maximum)) {
            return context.getString(night ? R.string.narrative_night_near : R.string.narrative_day_near,
                    temperature((range.minimum + range.maximum) / 2));
        }
        return context.getString(night ? R.string.narrative_night_range : R.string.narrative_day_range,
                temperature(range.minimum), temperature(range.maximum));
    }

    static String outlook(Context context, Forecast forecast, long now) {
        RainOutlook outlook = RainOutlook.of(forecast, now);
        switch (outlook.kind) {
            case DRY: return context.getString(R.string.no_rain);
            case CONTINUES: return context.getString(R.string.rain_continues);
            case STARTS:
                String type = context.getString(precipitationType(outlook.code));
                return outlook.minutes == 0 ? context.getString(R.string.rain_soon, type)
                        : context.getString(R.string.rain_starts, type, duration(context, outlook.minutes));
            case STOPS:
                return outlook.minutes == 0 ? context.getString(R.string.rain_stops_soon)
                        : context.getString(R.string.rain_stops, duration(context, outlook.minutes));
            default: return context.getString(R.string.unknown);
        }
    }

    private static int precipitationType(int code) {
        if ((code >= 71 && code <= 77) || code == 85 || code == 86) return R.string.weather_snow;
        if (code == 56 || code == 57 || code == 66 || code == 67) return R.string.weather_ice;
        if (code >= 95 && code <= 99) return R.string.weather_storm;
        return R.string.weather_rain;
    }

    private static String duration(Context context, int minutes) {
        if (minutes < 60) return context.getString(R.string.minutes, minutes);
        if (minutes % 60 == 0) return context.getString(R.string.hours, minutes / 60);
        return context.getString(R.string.hours_minutes, minutes / 60, minutes % 60);
    }
}
