package dev.instrument.embracestudy;

import java.util.Locale;

/** Transient read-only samples. No OEM connection or demo-value generator. */
final class FuelConsumption {
    static final long INSTANT_MAX_AGE_MILLIS = 10_000;
    static final long AVERAGE_MAX_AGE_MILLIS = 60_000;

    enum Unit {
        LITERS_PER_100_KM("L/100km"), LITERS_PER_HOUR("L/h"),
        RAW_REFERENCE("原始值·未校准");
        final String label;
        Unit(String label) { this.label = label; }
    }

    static final class Reading {
        final float value;
        final Unit unit;
        final String source;
        final long sampledAt;

        private Reading(float value, Unit unit, String source, long sampledAt) {
            this.value = value;
            this.unit = unit;
            this.source = source;
            this.sampledAt = sampledAt;
        }

        // The future vehicle adapter must verify SDK status, scale and units first.
        // sampledAt uses elapsedRealtime, never wall time, media time or animation time.
        static Reading fromVerifiedSource(float value, Unit unit, String source, long sampledAt) {
            if (!Float.isFinite(value) || value < 0 || unit == null || unit == Unit.RAW_REFERENCE || source == null
                    || source.trim().isEmpty() || sampledAt < 0) return null;
            return new Reading(value == 0 ? 0 : value, unit, source.trim(), sampledAt);
        }

        static Reading fromReferenceCallback(float value, String field, long receivedAt) {
            if (!Float.isFinite(value) || value < 0 || value >= 1000 || value == Float.MIN_VALUE
                    || field == null || field.isEmpty() || receivedAt < 0) return null;
            return new Reading(value, Unit.RAW_REFERENCE, field, receivedAt);
        }

        boolean fresh(long now, long maxAge) {
            return now >= sampledAt && now - sampledAt < maxAge;
        }
        String number() { return String.format(Locale.US, "%.1f", value); }
    }

    final Reading instantaneous;
    final Reading average;

    private FuelConsumption(Reading instantaneous, Reading average) {
        this.instantaneous = instantaneous;
        // Average fuel economy is distance-based. L/h is not an average substitute.
        this.average = average != null && (average.unit == Unit.LITERS_PER_100_KM
                || average.unit == Unit.RAW_REFERENCE) ? average : null;
    }

    static FuelConsumption noData() { return new FuelConsumption(null, null); }
    static FuelConsumption readings(Reading instantaneous, Reading average) {
        return new FuelConsumption(instantaneous, average);
    }
    Reading current(boolean isAverage, long now) {
        Reading reading = isAverage ? average : instantaneous;
        long age = reading != null && reading.unit == Unit.RAW_REFERENCE ? VehicleReferenceFrame.MAX_AGE_MS
                : isAverage ? AVERAGE_MAX_AGE_MILLIS : INSTANT_MAX_AGE_MILLIS;
        return reading != null && reading.fresh(now, age) ? reading : null;
    }
    String status(boolean isAverage, long now) {
        Reading reading = isAverage ? average : instantaneous;
        if (reading == null) return "暂无数据";
        return current(isAverage, now) == null ? "数据已过期" : reading.unit.label;
    }
    boolean hasReadings() { return instantaneous != null || average != null; }
    String description(long now) {
        return describe(false, now) + "；" + describe(true, now) + "。";
    }
    private String describe(boolean isAverage, long now) {
        Reading reading = current(isAverage, now);
        return (isAverage ? "平均油耗：" : "瞬时油耗：")
                + (reading == null ? status(isAverage, now) : reading.number() + " " + reading.unit.label);
    }
}
