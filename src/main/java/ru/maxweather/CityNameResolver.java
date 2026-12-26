package ru.maxweather;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;
import android.os.Handler;
import android.os.Looper;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class CityNameResolver {
    private final Context context;
    private final Handler ui = new Handler(Looper.getMainLooper());
    // При медленной системной службе не накапливаем запросы и не создаём новые потоки.
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1), new ThreadPoolExecutor.DiscardOldestPolicy());
    private volatile int generation;
    private volatile boolean closed;
    private Consumer<String> callback;

    CityNameResolver(Context context) { this.context = context.getApplicationContext(); }

    void resolve(Forecast.Place place, Consumer<String> callback) {
        if (closed) return;
        this.callback = callback;
        int token = ++generation;
        worker.execute(() -> lookup(place, token));
    }

    @SuppressWarnings("deprecation")
    private void lookup(Forecast.Place place, int token) {
        if (closed || token != generation) return;
        String local = null;
        try (InputStream input = context.getAssets().open("cities.bin")) {
            local = CityCatalog.nearest(input, place.latitude, place.longitude);
            deliver(token, local);
        } catch (IOException ignored) { }
        if (closed || token != generation) return;
        try {
            if (!Geocoder.isPresent()) return;
            List<Address> addresses = new Geocoder(context, WeatherText.RUSSIAN)
                    .getFromLocation(place.latitude, place.longitude, 1);
            if (addresses == null || addresses.isEmpty()) return;
            String name = addresses.get(0).getLocality();
            if (name != null && !name.trim().isEmpty() && !name.trim().equals(local)) deliver(token, name.trim());
        } catch (IOException | RuntimeException ignored) { }
    }

    private void deliver(int token, String name) {
        if (name == null || name.isEmpty() || closed || token != generation) return;
        ui.post(() -> {
            if (!closed && token == generation && callback != null) callback.accept(name);
        });
    }

    void cancel() {
        generation++;
        callback = null;
        worker.getQueue().clear();
        ui.removeCallbacksAndMessages(null);
    }

    void close() {
        closed = true;
        cancel();
        worker.shutdownNow();
    }
}
