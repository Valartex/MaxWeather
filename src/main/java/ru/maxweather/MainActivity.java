package ru.maxweather;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.viewpager2.widget.ViewPager2;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private ForecastStore store;
    private LocationFinder locations;
    private CityNameResolver cityNames;
    private Forecast.Place selected;
    private Forecast forecast;
    private ForecastAdapter adapter;
    private ViewPager2 pager;
    private TextView locationView, pagesView;
    private boolean automatic, loading, locating, readingCache, visible, failed;
    private volatile boolean destroyed;
    private volatile int requestGeneration;
    private int searchGeneration;
    private long lastLocationAttempt, lastWeatherAttempt;
    private int restoredPage;
    private AlertDialog cityDialog;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible) return;
            updateStatus();
            if (forecast != null && pager.getCurrentItem() == 0) adapter.notifyItemChanged(0);
            if (forecast != null && pager.getCurrentItem() == 1) adapter.refreshHours();
            refreshIfDue();
            ui.postDelayed(this, 60000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        store = new ForecastStore(this);
        locations = new LocationFinder(this);
        cityNames = new CityNameResolver(this);
        selected = store.selected();
        automatic = store.automatic();
        restoredPage = state == null ? 0 : state.getInt("page", 0);
        locationView = findViewById(R.id.location);
        pagesView = findViewById(R.id.pages);
        pager = findViewById(R.id.pager);
        adapter = new ForecastAdapter(this);
        pager.setAdapter(adapter);
        pager.setPageTransformer((page, position) -> page.setAlpha(1f - Math.min(.2f, Math.abs(position) * .2f)));
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int position) {
                updatePages();
                if (forecast != null && position == 1) adapter.refreshHours();
            }
        });
        findViewById(R.id.location_button).setOnClickListener(v -> showLocationMenu());
        findViewById(R.id.options).setOnClickListener(this::showOptions);
        updatePlace(); updateStatus(); updatePages();
        if (automatic && selected != null && selected.name.equals(getString(R.string.area))) resolveCityName(selected);
        if (selected != null) {
            readingCache = true;
            Forecast.Place initial = selected;
            int token = requestGeneration;
            worker.execute(() -> {
                Forecast cached;
                synchronized (store) { cached = store.cached(initial); }
                ui.post(() -> {
                    if (destroyed) return;
                    readingCache = false;
                    if (token == requestGeneration && initial.sameCoordinates(selected) && cached != null) {
                        showForecast(cached);
                        pager.setCurrentItem(Math.min(restoredPage, 6), false);
                    }
                    refreshIfDue();
                });
            });
        }
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        fullscreen();
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override protected void onStop() {
        visible = false;
        ui.removeCallbacks(tick);
        locations.cancel();
        locating = false;
        super.onStop();
    }

    @Override protected void onDestroy() {
        destroyed = true;
        requestGeneration++;
        searchGeneration++;
        locations.cancel();
        if (cityDialog != null) cityDialog.dismiss();
        cityNames.close();
        worker.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("page", pager.getCurrentItem());
        super.onSaveInstanceState(state);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) fullscreen();
    }

    @SuppressWarnings("deprecation")
    private void fullscreen() {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.systemBars());
                controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    private void refreshIfDue() {
        if (!visible || readingCache || selected == null || loading || locating) return;
        long now = System.currentTimeMillis();
        boolean due = forecast == null || now / 1000 - forecast.fetchedAt >= 30 * 60
                || forecast.fetchedAt - now / 1000 > 300;
        if (due && automatic && now - lastLocationAttempt >= 30 * 60000 && locations.allowed()) {
            findLocation(false);
        } else if (due && now - lastWeatherAttempt >= 5 * 60000) fetch();
    }

    private void fetch() {
        if (selected == null || destroyed) return;
        final Forecast.Place place = selected;
        final int token = ++requestGeneration;
        loading = true;
        failed = false;
        lastWeatherAttempt = System.currentTimeMillis();
        updateStatus();
        worker.execute(() -> {
            try {
                JSONObject json = new JSONObject(WeatherApi.forecast(place));
                long fetched = System.currentTimeMillis() / 1000;
                Forecast result = Forecast.parse(place, fetched, json);
                synchronized (store) {
                    if (token == requestGeneration && !destroyed) store.save(place, fetched, json);
                }
                ui.post(() -> {
                    if (destroyed || token != requestGeneration) return;
                    loading = false;
                    failed = false;
                    showForecast(result);
                });
            } catch (Exception error) {
                int message = error instanceof JSONException ? R.string.invalid_data : R.string.network_failed;
                ui.post(() -> {
                    if (destroyed || token != requestGeneration) return;
                    loading = false;
                    failed = true;
                    updateStatus();
                    if (forecast == null && visible) showError(message);
                });
            }
        });
    }

    private void showForecast(Forecast value) {
        forecast = value;
        adapter.setForecast(value);
        updateStatus(); updatePages();
    }

    private void select(Forecast.Place place, boolean useAutomatic) {
        if (!useAutomatic) cityNames.cancel();
        boolean changed = !place.sameCoordinates(selected);
        selected = place;
        automatic = useAutomatic;
        store.select(place, useAutomatic);
        updatePlace();
        if (changed) {
            requestGeneration++;
            forecast = null;
            adapter.setForecast(null);
            pager.setCurrentItem(0, false);
        }
        fetch();
    }

    private void resolveCityName(Forecast.Place place) {
        cityNames.resolve(place, name -> {
            if (destroyed || !automatic || !place.sameCoordinates(selected)) return;
            selected = new Forecast.Place(name, place.latitude, place.longitude);
            store.select(selected, true);
            updatePlace();
        });
    }

    private void updatePlace() {
        locationView.setText(selected == null ? getString(R.string.choose_location) : selected.name);
        if (selected != null) locationView.setContentDescription(selected.name + ", "
                + String.format(Locale.ROOT, "%.3f, %.3f", selected.latitude, selected.longitude));
    }

    private void updateStatus() {
        if (locating) { adapter.setStatus(getString(R.string.locating)); return; }
        if (loading || readingCache) { adapter.setStatus(getString(R.string.loading)); return; }
        if (forecast == null) {
            adapter.setStatus(getString(failed ? R.string.network_failed : R.string.now));
            return;
        }
        long age = System.currentTimeMillis() / 1000 - forecast.fetchedAt;
        String updated = WeatherText.time(forecast.fetchedAt, forecast.zone);
        if (age >= 86400) updated = java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm", WeatherText.RUSSIAN)
                .format(java.time.Instant.ofEpochSecond(forecast.fetchedAt).atZone(forecast.zone));
        String status = failed ? getString(R.string.cached_error, updated)
                : age > 5400 || age < -300 || Math.abs(System.currentTimeMillis() / 1000 - forecast.currentTime) > 5400
                ? getString(R.string.old_forecast, updated) : getString(R.string.updated, updated);
        adapter.setStatus(automatic ? getString(R.string.auto_status, status) : status);
    }

    private void updatePages() {
        if (forecast == null) { pagesView.setText(""); return; }
        int position = pager.getCurrentItem();
        StringBuilder dots = new StringBuilder();
        for (int i = 0; i < 7; i++) dots.append(i == position ? "●" : "·");
        pagesView.setText(dots.toString());
        pagesView.setContentDescription(getString(R.string.page_description, position + 1));
    }

    private void showOptions(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 1, 0, R.string.refresh);
        menu.getMenu().add(0, 2, 1, R.string.automatic);
        menu.getMenu().add(0, 3, 2, R.string.manual_city);
        menu.getMenu().add(0, 4, 3, R.string.about);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: if (!loading && !locating) { if (automatic) findLocation(true); else fetch(); } break;
                case 2: chooseAutomatic(); break;
                case 3: searchCity(); break;
                case 4: showAbout(); break;
                default: return false;
            }
            return true;
        });
        menu.show();
    }

    private void showLocationMenu() {
        new AlertDialog.Builder(this).setTitle(R.string.choose_location)
                .setItems(new String[]{getString(R.string.automatic), getString(R.string.manual_city)},
                        (dialog, which) -> { if (which == 0) chooseAutomatic(); else searchCity(); })
                .setNegativeButton(R.string.cancel, null).show();
    }

    void chooseAutomatic() {
        if (locations.allowed()) findLocation(true);
        else requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION}, 1);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != 1) return;
        if (locations.allowed()) findLocation(true);
        else showError(R.string.permission_failed);
    }

    private void findLocation(boolean explicit) {
        if (destroyed) return;
        lastLocationAttempt = System.currentTimeMillis();
        locating = true;
        updateStatus();
        locations.find(place -> {
            locating = false;
            if (destroyed) return;
            if (place != null) {
                Forecast.Place point = automatic && selected != null && place.sameCoordinates(selected)
                        ? new Forecast.Place(selected.name, place.latitude, place.longitude) : place;
                select(point, true);
                resolveCityName(point);
            }
            else {
                updateStatus();
                if (explicit && visible) {
                    new AlertDialog.Builder(this).setMessage(R.string.location_failed)
                            .setPositiveButton(R.string.manual_city, (dialog, which) -> searchCity())
                            .setNeutralButton(R.string.open_location_settings, (dialog, which) -> openLocationSettings())
                            .setNegativeButton(R.string.close, null).show();
                }
                if (selected != null && !loading) fetch();
            }
        });
    }

    private void openLocationSettings() {
        try { startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); }
        catch (android.content.ActivityNotFoundException ignored) { }
    }

    void searchCity() {
        if (cityDialog != null && cityDialog.isShowing()) return;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        content.setPadding(padding, 0, padding, 0);
        EditText input = new EditText(this);
        input.setHint(R.string.city_hint);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        content.addView(input, new LinearLayout.LayoutParams(-1, -2));
        TextView message = new TextView(this);
        message.setTextAppearance(R.style.MutedText);
        message.setTextColor(getColor(R.color.muted));
        content.addView(message, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.manual_city).setView(content)
                .setPositiveButton(R.string.search, null).setNegativeButton(R.string.cancel, null).create();
        cityDialog = dialog;
        dialog.setOnDismissListener(ignored -> { searchGeneration++; if (cityDialog == dialog) cityDialog = null; });
        dialog.setOnShowListener(ignored -> {
            Button search = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            Runnable runSearch = () -> {
                String query = input.getText().toString().trim();
                if (query.length() < 2) { message.setText(R.string.short_query); return; }
                final int token = ++searchGeneration;
                search.setEnabled(false);
                message.setText(R.string.searching);
                worker.execute(() -> {
                    try {
                        List<WeatherApi.City> cities = WeatherApi.cities(query);
                        ui.post(() -> {
                            if (destroyed || token != searchGeneration || !dialog.isShowing()) return;
                            search.setEnabled(true);
                            if (cities.isEmpty()) { message.setText(R.string.no_cities); return; }
                            dialog.dismiss();
                            String[] names = new String[cities.size()];
                            for (int i = 0; i < names.length; i++) names[i] = cities.get(i).description;
                            new AlertDialog.Builder(this).setTitle(R.string.manual_city).setItems(names, (picker, which) -> {
                                locations.cancel(); locating = false;
                                select(cities.get(which).place, false);
                            }).setNegativeButton(R.string.cancel, null).show();
                        });
                    } catch (Exception error) {
                        ui.post(() -> {
                            if (destroyed || token != searchGeneration || !dialog.isShowing()) return;
                            search.setEnabled(true);
                            message.setText(R.string.network_failed);
                        });
                    }
                });
            };
            search.setOnClickListener(view -> runSearch.run());
            input.setOnEditorActionListener((view, action, event) -> {
                if (action == EditorInfo.IME_ACTION_SEARCH && search.isEnabled()) { runSearch.run(); return true; }
                return false;
            });
        });
        dialog.show();
    }

    private void showError(int message) {
        new AlertDialog.Builder(this).setTitle(R.string.error_title).setMessage(message)
                .setPositiveButton(R.string.close, null).show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this).setTitle(R.string.app_name).setMessage(R.string.about_text)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.source_link, (dialog, which) -> {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://open-meteo.com/en/licence"))); }
                    catch (android.content.ActivityNotFoundException ignored) { }
                }).show();
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
            int direction = keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
            pager.setCurrentItem(Math.max(0, Math.min(adapter.getItemCount() - 1, pager.getCurrentItem() + direction)), true);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public void onBackPressed() {
        if (pager.getCurrentItem() > 0) pager.setCurrentItem(0, true);
        else super.onBackPressed();
    }
}
