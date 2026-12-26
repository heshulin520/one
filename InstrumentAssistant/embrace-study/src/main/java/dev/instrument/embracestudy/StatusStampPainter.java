package dev.instrument.embracestudy;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Top-corner date + weather stamp for the parked cluster (projection and its simulator preview).
 *
 * <p>Left corner: solar date + weekday + current wall clock (HH:mm:ss) on the first line, lunar
 * date + festival label on the second. Statutory holidays (法定节假日) are highlighted warm
 * amber; ordinary festivals are a calmer blue. Right corner: current weather condition +
 * temperature, with its age below.
 *
 * <p>Both blocks sit in the empty strip above the gauge ticks (untuned ticks start near
 * y=115, calibrated tuning raises them to about y=95), so they never move or cover the scale,
 * the cover stage, the header, the traffic-light capsule or the fuel readouts. Everything is
 * plain flat style; no card, no badge, no gradient. v0.6.180 adds a flat vector weather icon
 * beside the real condition summary ({@link WeatherIconPainter}) and holiday-matched flat decor
 * ({@link HolidayDecorPainter}) driven by the same ICU calendar, both confined to the top strip.
 *
 * <p>v0.6.176 (driver request 2026-12-25): raised 16 px so the first line (date + weekday +
 * clock, and the weather summary on the right) lines up with the factory P/R/N/D gear row and
 * outside-temperature readout at the top of the cluster (factory gear row band is y 0..55,
 * glyph centres near y 22-25). The first line's ink now spans y 11..38 (centre 24.5) and the
 * lunar / festival / weather-age second line spans y 45..67, leaving 17 px above the gauge arc
 * top (y=84 with the calibrated gauge) and 11 px to the top edge - no clipping of the corner.
 */
final class StatusStampPainter {
    static final int DATE_LEFT = 34;
    /** v0.6.176: raised 16 px from 52 to line up with the factory P gear / temperature row. */
    static final int SOLAR_BASELINE = 36;
    static final int LUNAR_BASELINE = 64;
    static final int WEATHER_RIGHT = 1886;
    static final int WEATHER_BASELINE = 36;
    static final int WEATHER_NOTE_BASELINE = 63;
    static final int SOLAR_SIZE = 27;
    /** Current wall clock (HH:mm:ss) sits right of the weekday, slightly larger for glanceability. */
    static final int CLOCK_SIZE = 34;
    static final float CLOCK_GAP = 22f;
    static final int LUNAR_SIZE = 22;
    static final int WEATHER_SIZE = 28;
    static final int NOTE_SIZE = 19;
    /**
     * Lowest design row the stamp may touch. The OUTSIDE gauge ticks start at about y=115
     * untuned and y=95 with the calibrated gauge_tuning_v2 (dy=-20); the stamped arc top sits
     * near y=84 and the two lines end at y=67 after the v0.6.176 raise, so the stamp can never
     * cover a tick or a scale label.
     */
    static final int SAFE_BOTTOM = 88;
    static final int COLOR_SOLAR = 0xfff2f5f8;
    static final int COLOR_LUNAR = 0xffc9d1d8;
    static final int COLOR_STATUTORY = 0xffffc04d;
    static final int COLOR_FESTIVAL = 0xff8ecbff;
    static final int COLOR_NOTE = 0xff8f979e;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
    private final WeatherIconPainter weatherIcon = new WeatherIconPainter();
    /** v0.6.193: calendar-driven festive decor only; all selectable theme skins removed. */
    private final HolidayDecorPainter holidayDecor = new HolidayDecorPainter();
    private long cachedDayKey = Long.MIN_VALUE;
    private Almanac cachedAlmanac;
    private long cachedSecondKey = Long.MIN_VALUE;
    private String cachedZoneId;
    private String cachedClock;

    /**
     * @param epochMillis wall-clock time for the calendar lines (system time on the cluster)
     * @param zone        local time zone; null uses the device default
     * @param weather     last known reading, {@link WeatherReport#NONE} before any lookup
     * @param reveal      0..1 entrance alpha, same curve family as the other parked elements
     */
    void draw(Canvas canvas, long epochMillis, TimeZone zone, WeatherReport weather, float reveal) {
        draw(canvas, epochMillis, zone, weather, reveal, 0, false);
    }

    void draw(Canvas canvas, long epochMillis, TimeZone zone, WeatherReport weather, float reveal,
              int coverAccent, boolean lyricsMode) {
        draw(canvas, epochMillis, zone, weather, reveal, coverAccent, lyricsMode,
                false, false, -1f);
    }

    void draw(Canvas canvas, long epochMillis, TimeZone zone, WeatherReport weather, float reveal,
              int coverAccent, boolean lyricsMode,
              boolean hasPlayer, boolean playing, float playbackRatio) {
        draw(canvas, epochMillis, zone, weather, reveal, coverAccent, lyricsMode,
                hasPlayer, playing, playbackRatio, false, false);
    }

    void draw(Canvas canvas, long epochMillis, TimeZone zone, WeatherReport weather, float reveal,
              int coverAccent, boolean lyricsMode,
              boolean hasPlayer, boolean playing, float playbackRatio,
              boolean hasNavigationLink, boolean hasVehicleProbe) {
        if (reveal <= 0f) return;
        TimeZone local = zone == null ? TimeZone.getDefault() : zone;
        Almanac almanac = almanacFor(epochMillis, local);
        int alpha = Math.max(0, Math.min(255, Math.round(255f * reveal)));
        int saved = canvas.save();
        try {
            // v0.6.193: all selectable theme skins and decorative plugin bands are gone.
            // Only real ICU-calendar festive decor (Christmas particle scatter, New Year /
            // Spring Festival ornaments) is drawn inside the top safe strip.
            holidayDecor.draw(canvas, almanac, reveal, epochMillis);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTypeface(bold);
            paint.setTextSize(SOLAR_SIZE);
            paint.setColor(withAlpha(COLOR_SOLAR, alpha));
            String solar = almanac.solarDate + " " + almanac.weekday;
            canvas.drawText(solar, DATE_LEFT, SOLAR_BASELINE, paint);
            float clockX = DATE_LEFT + paint.measureText(solar) + CLOCK_GAP;
            paint.setTextSize(CLOCK_SIZE);
            canvas.drawText(clockLabel(epochMillis, local), clockX, SOLAR_BASELINE, paint);

            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(LUNAR_SIZE);
            paint.setColor(withAlpha(COLOR_LUNAR, alpha));
            canvas.drawText(almanac.lunarDate, DATE_LEFT, LUNAR_BASELINE, paint);
            if (!almanac.festival.isEmpty()) {
                float x = DATE_LEFT + paint.measureText(almanac.lunarDate) + 10f;
                paint.setColor(withAlpha(COLOR_LUNAR, alpha));
                canvas.drawText("·", x, LUNAR_BASELINE, paint);
                x += paint.measureText("·") + 8f;
                paint.setColor(withAlpha(almanac.statutory ? COLOR_STATUTORY : COLOR_FESTIVAL, alpha));
                canvas.drawText(almanac.festival, x, LUNAR_BASELINE, paint);
            }

            boolean valid = weather != null && weather.valid();
            paint.setTextAlign(Paint.Align.RIGHT);
            paint.setTypeface(bold);
            paint.setTextSize(WEATHER_SIZE);
            paint.setColor(withAlpha(valid ? COLOR_SOLAR : COLOR_NOTE, alpha));
            String summary = valid ? weather.summary() : "天气 --";
            canvas.drawText(summary, WEATHER_RIGHT, WEATHER_BASELINE, paint);
            if (valid && WeatherIconPainter.kind(weather.condition) != WeatherIconPainter.NONE) {
                float textLeft = WEATHER_RIGHT - paint.measureText(summary);
                weatherIcon.draw(canvas, weather.condition,
                        textLeft - 29f, WEATHER_BASELINE - 12f, 26f, alpha);
            }

            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(NOTE_SIZE);
            paint.setColor(withAlpha(COLOR_NOTE, alpha));
            String note;
            if (!valid) note = "天气 · 等待联网";
            else if (weather.stale(epochMillis)) note = "天气 · 数据较旧";
            else note = "天气 · 更新于 " + clock(weather.fetchedAtMillis, local);
            canvas.drawText(note, WEATHER_RIGHT, WEATHER_NOTE_BASELINE, paint);
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private Almanac almanacFor(long epochMillis, TimeZone zone) {
        long dayKey = Math.floorDiv(epochMillis + zone.getOffset(epochMillis), 86400000L);
        if (dayKey != cachedDayKey || cachedAlmanac == null) {
            cachedDayKey = dayKey;
            cachedAlmanac = Almanac.of(epochMillis, zone);
        }
        return cachedAlmanac;
    }

    private String clockLabel(long epochMillis, TimeZone zone) {
        long secondKey = Math.floorDiv(epochMillis + zone.getOffset(epochMillis), 1000L);
        String zoneId = zone.getID();
        if (secondKey != cachedSecondKey || cachedClock == null || !zoneId.equals(cachedZoneId)) {
            cachedSecondKey = secondKey;
            cachedZoneId = zoneId;
            cachedClock = clockWithSeconds(epochMillis, zone);
        }
        return cachedClock;
    }

    private static String clock(long epochMillis, TimeZone zone) {
        Calendar calendar = Calendar.getInstance(zone, Locale.CHINA);
        calendar.setTimeInMillis(epochMillis);
        return String.format(Locale.CHINA, "%02d:%02d",
                calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE));
    }

    private static String clockWithSeconds(long epochMillis, TimeZone zone) {
        Calendar calendar = Calendar.getInstance(zone, Locale.CHINA);
        calendar.setTimeInMillis(epochMillis);
        return String.format(Locale.CHINA, "%02d:%02d:%02d",
                calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE),
                calendar.get(Calendar.SECOND));
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00ffffff) | (alpha << 24);
    }
}
