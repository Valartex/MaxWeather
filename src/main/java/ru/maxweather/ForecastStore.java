package ru.maxweather;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

final class ForecastStore {
    private final SharedPreferences preferences;
    private final AtomicFile cache;

    ForecastStore(Context context) {
        preferences = context.getSharedPreferences("weather", Context.MODE_PRIVATE);
        cache = new AtomicFile(new File(context.getFilesDir(), "forecast.json"));
    }

    Forecast.Place selected() {
        try { return Forecast.Place.fromJson(new JSONObject(preferences.getString("place", ""))); }
        catch (Exception e) { return null; }
    }

    boolean automatic() { return preferences.getBoolean("automatic", false); }

    void select(Forecast.Place place, boolean automatic) {
        try {
            preferences.edit().putString("place", place.toJson().toString())
                    .putBoolean("automatic", automatic).apply();
        } catch (Exception ignored) { }
    }

    Forecast cached(Forecast.Place expected) {
        try {
            if (cache.getBaseFile().length() > 2 * 1024 * 1024) return null;
            JSONObject root = new JSONObject(new String(cache.readFully(), StandardCharsets.UTF_8));
            Forecast.Place place = Forecast.Place.fromJson(root.getJSONObject("place"));
            if (expected == null || !expected.sameCoordinates(place)) return null;
            return Forecast.parse(expected, root.getLong("fetched"), root.getJSONObject("forecast"));
        } catch (Exception e) { return null; }
    }

    void save(Forecast.Place place, long fetched, JSONObject json) {
        FileOutputStream stream = null;
        try {
            byte[] bytes = new JSONObject().put("place", place.toJson()).put("fetched", fetched)
                    .put("forecast", json).toString().getBytes(StandardCharsets.UTF_8);
            stream = cache.startWrite();
            stream.write(bytes);
            cache.finishWrite(stream);
        } catch (Exception e) {
            if (stream != null) cache.failWrite(stream);
        }
    }
}
