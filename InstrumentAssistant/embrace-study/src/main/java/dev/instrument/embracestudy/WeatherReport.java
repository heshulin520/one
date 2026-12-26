package dev.instrument.embracestudy;

/**
 * Last known weather reading for the parked date/weather stamp. A value only counts as valid when
 * it came from a successful lookup and carries the time it was fetched; nothing is invented when
 * the head unit is offline, the stamp then stays on its "waiting" placeholder.
 */
final class WeatherReport {
    /** A lookup older than this is shown with an explicit "数据较旧" note. */
    static final long STALE_MILLIS = 3 * 60 * 60 * 1000L;
    static final WeatherReport NONE = new WeatherReport("", 0, 0L);

    final String condition;
    final int temperatureC;
    final long fetchedAtMillis;

    WeatherReport(String condition, int temperatureC, long fetchedAtMillis) {
        this.condition = condition == null ? "" : condition;
        this.temperatureC = temperatureC;
        this.fetchedAtMillis = fetchedAtMillis;
    }

    boolean valid() {
        return fetchedAtMillis > 0L && !condition.isEmpty();
    }

    boolean stale(long nowMillis) {
        return !valid() || nowMillis - fetchedAtMillis > STALE_MILLIS;
    }

    String summary() {
        return valid() ? condition + " " + temperatureC + "°C" : "--";
    }
}
