package ru.maxweather;

final class RainOutlook {
    enum Kind { UNKNOWN, DRY, STARTS, STOPS, CONTINUES }
    final Kind kind;
    final int minutes;
    final int code;

    private RainOutlook(Kind kind, int minutes, int code) {
        this.kind = kind;
        this.minutes = minutes;
        this.code = code;
    }

    static RainOutlook of(Forecast forecast, long now) {
        // Почасовые осадки относятся к интервалу ДО метки времени, а не после неё.
        // Границу часа используем только как приблизительный ориентир.
        if (now - forecast.currentTime > 5400 || forecast.currentTime - now > 1800
                || !Double.isFinite(forecast.precipitation)) return result(Kind.UNKNOWN, 0, -1);
        boolean wet = forecast.precipitation >= 0.1;
        long previousEnd = 0;
        long coveredUntil = now;
        for (Forecast.Hour hour : forecast.hours) {
            if (hour.time <= now) continue;
            long start = hour.time - 3600;
            if (start >= now + 6 * 3600) break;
            if (!Double.isFinite(hour.precipitation)
                    || (previousEnd != 0 && start > previousEnd)
                    || (previousEnd == 0 && start > now)) return result(Kind.UNKNOWN, 0, -1);
            previousEnd = hour.time;
            coveredUntil = hour.time;
            boolean futureWet = hour.precipitation >= 0.1;
            if (wet != futureWet) {
                int minutes = (int) Math.max(0, (start - now + 59) / 60);
                // Не выводим ложную минутную точность для почасовой модели.
                minutes = ((minutes + 5) / 10) * 10;
                return result(wet ? Kind.STOPS : Kind.STARTS, minutes, hour.code);
            }
        }
        if (coveredUntil < now + 6 * 3600) return result(Kind.UNKNOWN, 0, -1);
        return result(wet ? Kind.CONTINUES : Kind.DRY, 0, forecast.code);
    }

    private static RainOutlook result(Kind kind, int minutes, int code) {
        return new RainOutlook(kind, minutes, code);
    }
}
