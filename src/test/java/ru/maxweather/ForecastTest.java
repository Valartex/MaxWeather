package ru.maxweather;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.Assert.*;

public class ForecastTest {
    // Проверяем именно границы прогнозных интервалов и неполные ответы сервиса.
    private static final long HOUR = Instant.parse("2026-12-24T10:00:00Z").getEpochSecond();
    private static final long NOW = HOUR + 20 * 60;
    private final Forecast.Place place = new Forecast.Place("Тула", 54.19, 37.62);

    private JSONObject response(double currentRain, double... hourlyRain) throws JSONException {
        JSONArray times = new JSONArray(), rain = new JSONArray(), temperatures = new JSONArray(), codes = new JSONArray();
        for (int i = 0; i < hourlyRain.length; i++) {
            times.put(HOUR + (i + 1) * 3600);
            rain.put(Double.isNaN(hourlyRain[i]) ? JSONObject.NULL : hourlyRain[i]);
            temperatures.put(-2.0);
            codes.put(hourlyRain[i] > 0 ? 61 : 3);
        }
        return new JSONObject().put("timezone", "Europe/Moscow")
                .put("current", new JSONObject().put("time", NOW).put("interval", 900)
                        .put("temperature_2m", -2).put("precipitation", currentRain).put("weather_code", 3))
                .put("hourly", new JSONObject().put("time", times).put("precipitation", rain)
                        .put("temperature_2m", temperatures).put("weather_code", codes))
                .put("daily", new JSONObject().put("time", new JSONArray().put(HOUR - 13 * 3600)));
    }

    private RainOutlook outlook(double currentRain, double... hourlyRain) throws JSONException {
        return RainOutlook.of(Forecast.parse(place, NOW, response(currentRain, hourlyRain)), NOW);
    }

    @Test public void nextWetIntervalStartsAtItsBeginningNotItsEnd() throws Exception {
        RainOutlook result = outlook(0, 0, 1, 1, 0, 0, 0, 0);
        assertEquals(RainOutlook.Kind.STARTS, result.kind);
        assertEquals(40, result.minutes);
    }

    @Test public void wetCurrentIntervalIsNearTermNotPastOnset() throws Exception {
        RainOutlook result = outlook(0, 1, 1, 0, 0, 0, 0, 0);
        assertEquals(RainOutlook.Kind.STARTS, result.kind);
        assertEquals(0, result.minutes);
    }

    @Test public void rainEndsAtBeginningOfFirstDryInterval() throws Exception {
        RainOutlook result = outlook(0.2, 1, 0, 0, 0, 0, 0, 0);
        assertEquals(RainOutlook.Kind.STOPS, result.kind);
        assertEquals(40, result.minutes);
    }

    @Test public void drySixHourHorizonRequiresFullCoverage() throws Exception {
        assertEquals(RainOutlook.Kind.DRY, outlook(0, 0, 0, 0, 0, 0, 0, 0).kind);
        assertEquals(RainOutlook.Kind.UNKNOWN, outlook(0, 0, 0).kind);
    }

    @Test public void missingRainIsNotReportedAsDry() throws Exception {
        assertEquals(RainOutlook.Kind.UNKNOWN, outlook(0, 0, Double.NaN, 0, 0, 0, 0, 0).kind);
    }

    @Test public void continuingRainIsReported() throws Exception {
        assertEquals(RainOutlook.Kind.CONTINUES, outlook(0.3, 1, 1, 1, 1, 1, 1, 1).kind);
    }

    @Test public void staleCurrentConditionsCannotPredictStartOrEnd() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, 0, 1, 1, 0, 0, 0, 0));
        assertEquals(RainOutlook.Kind.UNKNOWN, RainOutlook.of(forecast, NOW + 5401).kind);
    }

    @Test public void timezoneDeterminesDayAcrossUtcMidnight() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, 0, 0, 0, 0, 0, 0, 0));
        assertEquals(LocalDate.of(2026, 12, 25), forecast.date(Instant.parse("2026-12-24T22:00:00Z").getEpochSecond()));
        assertEquals(LocalDate.of(2026, 12, 24), forecast.days.get(0).date);
    }

    @Test public void currentPrecipitationIsConvertedFromFifteenMinuteSumToRate() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0.2, 1, 1, 1, 1, 1, 1, 1));
        assertEquals(0.8, forecast.precipitation, 0.00001);
    }

    @Test public void missingOptionalFieldsRemainUnknown() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, 0, 0, 0));
        assertTrue(Double.isNaN(forecast.feelsLike));
        assertTrue(Double.isNaN(forecast.hours.get(0).probability));
        assertTrue(Double.isNaN(forecast.days.get(0).maximum));
    }

    @Test(expected = JSONException.class) public void nullCurrentTemperatureRejectsResponse() throws Exception {
        JSONObject json = response(0, 0, 0, 0);
        json.getJSONObject("current").put("temperature_2m", JSONObject.NULL);
        Forecast.parse(place, NOW, json);
    }

    @Test(expected = JSONException.class) public void unorderedTimesRejectResponse() throws Exception {
        JSONObject json = response(0, 0, 0, 0);
        json.getJSONObject("hourly").getJSONArray("time").put(1, HOUR);
        Forecast.parse(place, NOW, json);
    }

    @Test public void gapInHourlyCoverageDoesNotClaimDryWeather() throws Exception {
        JSONObject json = response(0, 0, 0, 0, 0, 0, 0, 0);
        JSONArray times = json.getJSONObject("hourly").getJSONArray("time");
        for (int i = 1; i < times.length(); i++) times.put(i, HOUR + (i + 2) * 3600);
        assertEquals(RainOutlook.Kind.UNKNOWN, RainOutlook.of(Forecast.parse(place, NOW, json), NOW).kind);
    }

    @Test public void upcomingHoursExcludePastEvents() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, 0, 0, 0, 0, 0, 0, 0));
        long now = HOUR + 2 * 3600 + 20 * 60;
        assertEquals(5, forecast.upcomingHours(now).size());
        assertEquals(HOUR + 3 * 3600, forecast.upcomingHours(now).get(0).time);
    }

    @Test public void upcomingHoursCoverTwentyFourHoursAcrossMidnight() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, new double[24]));
        java.util.List<Forecast.Hour> hours = forecast.upcomingHours(NOW);
        assertEquals(24, hours.size());
        assertEquals(HOUR + 24 * 3600, hours.get(hours.size() - 1).time);
    }

    @Test public void upcomingHoursIncludeExactCurrentBoundary() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, 0, 0, 0, 0, 0, 0, 0));
        assertEquals(HOUR + 2 * 3600, forecast.upcomingHours(HOUR + 2 * 3600).get(0).time);
    }

    @Test public void upcomingHoursAreEmptyWhenCachedDataEnds() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, 0, 0, 0, 0, 0, 0, 0));
        assertTrue(forecast.upcomingHours(HOUR + 10 * 3600 + 45 * 60).isEmpty());
    }

    @Test public void upcomingHoursExcludeExactEndOfWindow() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, new double[30]));
        java.util.List<Forecast.Hour> hours = forecast.upcomingHours(HOUR + 3600);
        assertEquals(24, hours.size());
        assertEquals(HOUR + 24 * 3600, hours.get(23).time);
    }

    @Test public void upcomingWindowAdvancesAtBothEnds() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, new double[30]));
        java.util.List<Forecast.Hour> hours = forecast.upcomingHours(HOUR + 2 * 3600 + 1);
        assertEquals(24, hours.size());
        assertEquals(HOUR + 3 * 3600, hours.get(0).time);
        assertEquals(HOUR + 26 * 3600, hours.get(23).time);
    }

    private JSONObject temperatures() throws JSONException {
        JSONObject json = response(0, new double[48]);
        JSONArray values = json.getJSONObject("hourly").getJSONArray("temperature_2m");
        for (int index = 0; index < values.length(); index++) values.put(index, index - 20);
        return json;
    }

    @Test public void nightAndDayUseSeparateLocalHourlyRanges() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, temperatures());
        LocalDate date = LocalDate.of(2026, 12, 25);
        Forecast.TemperatureRange night = forecast.temperaturesFor(date, 0, 6);
        Forecast.TemperatureRange day = forecast.temperaturesFor(date, 12, 18);
        assertNotNull(night);
        assertNotNull(day);
        assertEquals(-10, night.minimum, 0.00001);
        assertEquals(-5, night.maximum, 0.00001);
        assertEquals(2, day.minimum, 0.00001);
        assertEquals(7, day.maximum, 0.00001);
    }

    @Test public void temperaturePeriodsFollowForecastTimezone() throws Exception {
        JSONObject json = temperatures().put("timezone", "UTC");
        Forecast forecast = Forecast.parse(place, NOW, json);
        Forecast.TemperatureRange night = forecast.temperaturesFor(LocalDate.of(2026, 12, 25), 0, 6);
        assertNotNull(night);
        assertEquals(-7, night.minimum, 0.00001);
        assertEquals(-2, night.maximum, 0.00001);
    }

    @Test public void missingNightTemperatureDoesNotUseDailyMinimum() throws Exception {
        JSONObject json = temperatures();
        json.getJSONObject("hourly").getJSONArray("temperature_2m").put(12, JSONObject.NULL);
        json.getJSONObject("daily").put("temperature_2m_min", new JSONArray().put(-30));
        Forecast forecast = Forecast.parse(place, NOW, json);
        assertNull(forecast.temperaturesFor(LocalDate.of(2026, 12, 25), 0, 6));
        assertNotNull(forecast.temperaturesFor(LocalDate.of(2026, 12, 25), 12, 18));
    }

    @Test public void incompleteTemperaturePeriodRemainsUnknown() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, response(0, new double[13]));
        assertNull(forecast.temperaturesFor(LocalDate.of(2026, 12, 25), 0, 6));
    }

    @Test public void absentTemperaturePeriodRemainsUnknown() throws Exception {
        Forecast forecast = Forecast.parse(place, NOW, temperatures());
        assertNull(forecast.temperaturesFor(LocalDate.of(2026, 12, 28), 12, 18));
    }

    @Test(expected = IllegalArgumentException.class) public void invalidCoordinatesAreRejected() {
        new Forecast.Place("", 91, 0);
    }
}
