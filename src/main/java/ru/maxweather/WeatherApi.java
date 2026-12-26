package ru.maxweather;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

import javax.net.ssl.HttpsURLConnection;

final class WeatherApi {
    static String forecast(Forecast.Place place) throws IOException {
        String coordinates = String.format(Locale.ROOT, "latitude=%.5f&longitude=%.5f", place.latitude, place.longitude);
        return get("https://api.open-meteo.com/v1/forecast?" + coordinates
                + "&current=temperature_2m,apparent_temperature,precipitation,weather_code,is_day,wind_speed_10m,wind_direction_10m"
                + "&hourly=temperature_2m,apparent_temperature,precipitation,precipitation_probability,weather_code,wind_speed_10m,is_day"
                + "&daily=temperature_2m_min,temperature_2m_max,precipitation_sum,precipitation_probability_max,weather_code,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant,sunrise,sunset"
                + "&timezone=auto&timeformat=unixtime&forecast_days=6&wind_speed_unit=ms");
    }

    static final class City {
        final Forecast.Place place;
        final String description;
        City(Forecast.Place place, String description) { this.place = place; this.description = description; }
    }

    static List<City> cities(String query) throws IOException, JSONException {
        JSONObject json = new JSONObject(get("https://geocoding-api.open-meteo.com/v1/search?name="
                + URLEncoder.encode(query, "UTF-8") + "&count=12&language=ru&format=json"));
        JSONArray rows = json.optJSONArray("results");
        ArrayList<City> result = new ArrayList<>();
        if (rows == null) return result;
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String name = row.getString("name");
            String region = row.optString("admin1", "");
            String country = row.optString("country", "");
            String description = name + (region.isEmpty() || region.equals(name) ? "" : ", " + region)
                    + (country.isEmpty() ? "" : ", " + country);
            result.add(new City(new Forecast.Place(name, row.getDouble("latitude"), row.getDouble("longitude")), description));
        }
        // Российские города показываем первыми, сохраняя доступность остальных стран.
        result.sort((a, b) -> Boolean.compare(isRussian(b), isRussian(a)));
        return result;
    }

    private static boolean isRussian(City city) {
        return city.description.endsWith(", Россия") || city.description.endsWith(", Russia");
    }

    private static String get(String address) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(12000);
        connection.setReadTimeout(12000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Accept-Encoding", "gzip");
        connection.setRequestProperty("User-Agent", "MaxWeather/1.12 (Android)");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("HTTP " + connection.getResponseCode());
            try (InputStream stream = "gzip".equalsIgnoreCase(connection.getContentEncoding())
                    ? new GZIPInputStream(connection.getInputStream()) : connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) throw new IOException("cancelled");
                    if (output.size() + count > 1024 * 1024) throw new IOException("response too large");
                    output.write(buffer, 0, count);
                }
                return new String(output.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
