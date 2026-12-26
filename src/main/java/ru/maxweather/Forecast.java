package ru.maxweather;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Forecast {
    static final class Place {
        final String name;
        final double latitude, longitude;

        Place(String name, double latitude, double longitude) {
            if (!Double.isFinite(latitude) || !Double.isFinite(longitude)
                    || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) {
                throw new IllegalArgumentException("coordinates");
            }
            this.name = name;
            this.latitude = latitude;
            this.longitude = longitude;
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("name", name).put("latitude", latitude).put("longitude", longitude);
        }

        static Place fromJson(JSONObject value) throws JSONException {
            return new Place(value.getString("name"), value.getDouble("latitude"), value.getDouble("longitude"));
        }

        boolean sameCoordinates(Place other) {
            return other != null && latitude == other.latitude && longitude == other.longitude;
        }
    }

    static final class Hour {
        final long time;
        final double temperature, feelsLike, precipitation, probability, wind;
        final int code;
        final boolean isDay;

        Hour(long time, double temperature, double feelsLike, double precipitation,
             double probability, double wind, int code, boolean isDay) {
            this.time = time;
            this.temperature = temperature;
            this.feelsLike = feelsLike;
            this.precipitation = precipitation;
            this.probability = probability;
            this.wind = wind;
            this.code = code;
            this.isDay = isDay;
        }
    }

    static final class Day {
        final LocalDate date;
        final double minimum, maximum, precipitation, probability, wind, gusts, direction;
        final long sunrise, sunset;
        final int code;

        Day(LocalDate date, double minimum, double maximum, double precipitation, double probability,
            double wind, double gusts, double direction, long sunrise, long sunset, int code) {
            this.date = date;
            this.minimum = minimum;
            this.maximum = maximum;
            this.precipitation = precipitation;
            this.probability = probability;
            this.wind = wind;
            this.gusts = gusts;
            this.direction = direction;
            this.sunrise = sunrise;
            this.sunset = sunset;
            this.code = code;
        }
    }

    static final class TemperatureRange {
        final double minimum, maximum;

        TemperatureRange(double minimum, double maximum) {
            this.minimum = minimum;
            this.maximum = maximum;
        }
    }

    final Place place;
    final long fetchedAt, currentTime;
    final ZoneId zone;
    final double temperature, feelsLike, precipitation, wind, direction;
    final int code;
    final boolean isDay;
    final List<Hour> hours;
    final List<Day> days;

    private Forecast(Place place, long fetchedAt, long currentTime, ZoneId zone, double temperature,
                     double feelsLike, double precipitation, double wind, double direction,
                     int code, boolean isDay, List<Hour> hours, List<Day> days) {
        this.place = place;
        this.fetchedAt = fetchedAt;
        this.currentTime = currentTime;
        this.zone = zone;
        this.temperature = temperature;
        this.feelsLike = feelsLike;
        this.precipitation = precipitation;
        this.wind = wind;
        this.direction = direction;
        this.code = code;
        this.isDay = isDay;
        this.hours = Collections.unmodifiableList(hours);
        this.days = Collections.unmodifiableList(days);
    }

    static Forecast parse(Place place, long fetchedAt, JSONObject json) throws JSONException {
        ZoneId zone;
        try {
            zone = ZoneId.of(json.getString("timezone"));
        } catch (RuntimeException e) {
            throw new JSONException("timezone");
        }
        JSONObject current = json.getJSONObject("current");
        long currentTime = current.getLong("time");
        double temperature = number(current, "temperature_2m");
        int interval = current.optInt("interval", 900);
        if (currentTime <= 0 || !Double.isFinite(temperature) || interval <= 0) throw new JSONException("current");
        JSONObject hourly = json.getJSONObject("hourly");
        JSONArray times = hourly.getJSONArray("time");
        ArrayList<Hour> hours = new ArrayList<>();
        long previous = 0;
        for (int i = 0; i < times.length(); i++) {
            long time = times.getLong(i);
            if (time <= previous) throw new JSONException("hour order");
            previous = time;
            hours.add(new Hour(time, number(hourly, "temperature_2m", i),
                    number(hourly, "apparent_temperature", i), number(hourly, "precipitation", i),
                    number(hourly, "precipitation_probability", i), number(hourly, "wind_speed_10m", i),
                    code(hourly, "weather_code", i), number(hourly, "is_day", i) == 1));
        }
        JSONObject daily = json.getJSONObject("daily");
        JSONArray dates = daily.getJSONArray("time");
        ArrayList<Day> days = new ArrayList<>();
        LocalDate previousDate = null;
        for (int i = 0; i < dates.length(); i++) {
            LocalDate date = Instant.ofEpochSecond(dates.getLong(i)).atZone(zone).toLocalDate();
            if (previousDate != null && !date.isAfter(previousDate)) throw new JSONException("day order");
            previousDate = date;
            days.add(new Day(date, number(daily, "temperature_2m_min", i), number(daily, "temperature_2m_max", i),
                    number(daily, "precipitation_sum", i), number(daily, "precipitation_probability_max", i),
                    number(daily, "wind_speed_10m_max", i), number(daily, "wind_gusts_10m_max", i),
                    number(daily, "wind_direction_10m_dominant", i), seconds(daily, "sunrise", i),
                    seconds(daily, "sunset", i), code(daily, "weather_code", i)));
        }
        if (hours.isEmpty() || days.isEmpty()) throw new JSONException("empty forecast");
        // Текущая сумма обычно дана за 15 минут; для экрана приводим её к мм/ч.
        return new Forecast(place, fetchedAt, currentTime, zone, temperature,
                number(current, "apparent_temperature"), number(current, "precipitation") * 3600 / interval,
                number(current, "wind_speed_10m"), number(current, "wind_direction_10m"),
                current.isNull("weather_code") ? -1 : current.optInt("weather_code", -1),
                current.optInt("is_day", 1) == 1, hours, days);
    }

    private static double number(JSONObject object, String key) {
        return object.isNull(key) ? Double.NaN : object.optDouble(key, Double.NaN);
    }

    private static double number(JSONObject object, String key, int index) {
        JSONArray values = object.optJSONArray(key);
        return values == null || values.isNull(index) ? Double.NaN : values.optDouble(index, Double.NaN);
    }

    private static int code(JSONObject object, String key, int index) {
        double value = number(object, key, index);
        return Double.isFinite(value) ? (int) value : -1;
    }

    private static long seconds(JSONObject object, String key, int index) {
        double value = number(object, key, index);
        return Double.isFinite(value) && value > 0 ? (long) value : 0;
    }

    LocalDate date(long now) { return Instant.ofEpochSecond(now).atZone(zone).toLocalDate(); }

    Day day(LocalDate date) {
        for (Day day : days) if (day.date.equals(date)) return day;
        return null;
    }

    List<Hour> hoursFor(LocalDate date) {
        ArrayList<Hour> result = new ArrayList<>();
        for (Hour hour : hours) if (date(hour.time).equals(date)) result.add(hour);
        return result;
    }

    List<Hour> upcomingHours(long now) {
        ArrayList<Hour> result = new ArrayList<>();
        for (Hour hour : hours) if (hour.time >= now && hour.time < now + 24 * 3600) result.add(hour);
        return result;
    }

    TemperatureRange temperaturesFor(LocalDate date, int startHour, int endHour) {
        long start = date.atTime(startHour, 0).atZone(zone).toEpochSecond();
        long end = date.atTime(endHour, 0).atZone(zone).toEpochSecond();
        long expected = start;
        double minimum = Double.POSITIVE_INFINITY, maximum = Double.NEGATIVE_INFINITY;
        for (Hour hour : hours) {
            if (hour.time < start || hour.time >= end) continue;
            // Неполный период не выдаём за диапазон температуры всей ночи или дня.
            if (hour.time != expected || !Double.isFinite(hour.temperature)) return null;
            minimum = Math.min(minimum, hour.temperature);
            maximum = Math.max(maximum, hour.temperature);
            expected += 3600;
        }
        return expected == end && Double.isFinite(minimum) ? new TemperatureRange(minimum, maximum) : null;
    }
}
