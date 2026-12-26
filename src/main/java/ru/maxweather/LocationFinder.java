package ru.maxweather;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

final class LocationFinder {
    interface Callback { void complete(Forecast.Place place); }
    private final Context context;
    private final LocationManager manager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LocationListener listener;
    private Callback callback;
    private final Runnable timeout = () -> finish(null);

    LocationFinder(Context context) {
        this.context = context;
        manager = context.getSystemService(LocationManager.class);
    }

    boolean allowed() {
        return precise() || context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean precise() {
        return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean usable(Location fix, long maxAgeMillis) {
        if (fix == null || !Double.isFinite(fix.getLatitude()) || !Double.isFinite(fix.getLongitude())) return false;
        long age = SystemClock.elapsedRealtime() - fix.getElapsedRealtimeNanos() / 1_000_000;
        return age >= -1000 && age <= maxAgeMillis && (!fix.hasAccuracy() || fix.getAccuracy() <= 20000);
    }

    @SuppressLint("MissingPermission")
    void find(Callback callback) {
        cancel();
        this.callback = callback;
        if (!allowed() || manager == null) { finish(null); return; }
        listener = new LocationListener() {
            @Override public void onLocationChanged(Location fix) {
                if (usable(fix, 60000)) finish(place(fix));
            }
            @Override public void onProviderEnabled(String provider) { }
            @Override public void onProviderDisabled(String provider) { }
            @Override public void onStatusChanged(String provider, int status, Bundle extras) { }
        };
        Location last = null;
        boolean subscribed = false;
        for (String provider : new String[]{LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER}) {
            if (LocationManager.GPS_PROVIDER.equals(provider) && !precise()) continue;
            try {
                if (!manager.isProviderEnabled(provider)) continue;
                Location fix = manager.getLastKnownLocation(provider);
                if (usable(fix, 5 * 60000) && (last == null
                        || fix.getElapsedRealtimeNanos() > last.getElapsedRealtimeNanos())) last = fix;
                manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper());
                subscribed = true;
            } catch (RuntimeException ignored) { }
        }
        if (last != null) finish(place(last));
        else if (subscribed) handler.postDelayed(timeout, 20000);
        else finish(null);
    }

    private Forecast.Place place(Location fix) {
        return new Forecast.Place(context.getString(R.string.area), fix.getLatitude(), fix.getLongitude());
    }

    private void finish(Forecast.Place place) {
        Callback result = callback;
        cancel();
        if (result != null) result.complete(place);
    }

    void cancel() {
        handler.removeCallbacks(timeout);
        if (listener != null && manager != null) {
            try { manager.removeUpdates(listener); } catch (RuntimeException ignored) { }
        }
        listener = null;
        callback = null;
    }
}
