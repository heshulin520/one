package dev.instrument.embracestudy;

import org.json.JSONArray;
import org.json.JSONObject;

/** Uncalibrated normal-ISensor reference profile, not authoritative vehicle telemetry. */
final class VehicleReferenceFrame {
    static final long MAX_AGE_MS = 2000;
    static final class Value {
        final float value;
        final long receivedAt;
        final String field;
        Value(float value, long receivedAt, String field) {
            this.value = value; this.receivedAt = receivedAt; this.field = field;
        }
        boolean fresh(long now) { return now >= receivedAt && now - receivedAt < MAX_AGE_MS; }
    }
    static final class Event {
        final int value;
        final long receivedAt;
        final String field;
        Event(int value, long receivedAt, String field) {
            this.value = value; this.receivedAt = receivedAt; this.field = field;
        }
        boolean fresh(long now) { return now >= receivedAt && now - receivedAt < MAX_AGE_MS; }
    }
    final Value speed, rpm;
    final Event gear, ignition;
    final FuelConsumption fuel;
    private final String gearName;
    private final Value ordinarySpeed;
    private VehicleReferenceFrame(Value speed, Value ordinarySpeed, Value rpm, Event gear, Event ignition,
            String gearName, FuelConsumption fuel) {
        this.speed = speed; this.rpm = rpm; this.gear = gear; this.ignition = ignition;
        this.ordinarySpeed = ordinarySpeed; this.gearName = gearName; this.fuel = fuel;
    }
    static VehicleReferenceFrame empty() {
        return new VehicleReferenceFrame(null, null, null, null, null, "", FuelConsumption.noData());
    }
    boolean hasSpeed(long now) { return speed != null && speed.fresh(now); }
    boolean hasRpm(long now) { return rpm != null && rpm.fresh(now); }
    String gearLabel(long now) { return gear != null && gear.fresh(now) ? gearName : ""; }
    boolean contradictsParking(long now) {
        String gear = gearLabel(now);
        return hasSpeed(now) && speed.value > 0
                || ordinarySpeed != null && ordinarySpeed.fresh(now) && ordinarySpeed.value > 0
                || "R".equals(gear) || "N".equals(gear) || "D".equals(gear);
    }

    static VehicleReferenceFrame fromProbe(JSONObject report, long now) {
        if (report == null || !report.optBoolean("sensor_manager_created")) return empty();
        JSONArray samples = report.optJSONArray("signals");
        if (samples == null) return empty();
        Value carSpeed = null, ipk = null, rpm = null;
        Event gear = null, ignition = null;
        FuelConsumption.Reading instant = null, average = null, ignitionAverage = null;
        for (int i = 0; i < samples.length(); i++) {
            JSONObject sample = samples.optJSONObject(i);
            if (sample == null || !"accepted_waiting_callback".equals(sample.optString("subscription_status"))
                    || !SensorSupport.active(sample.optString("support"))) continue;
            JSONObject event = sample.optJSONObject("callback");
            if (event == null || !"callback_received_unverified".equals(event.optString("status"))
                    || !(event.opt("raw_value") instanceof Number)) continue;
            long received = event.optLong("received_elapsed_ms", -1);
            if (received < 0 || now < received || now - received >= MAX_AGE_MS) continue;
            double raw = ((Number) event.opt("raw_value")).doubleValue();
            if (!Double.isFinite(raw) || raw < 0 || raw == Float.MIN_VALUE) continue;
            String field = sample.optString("field");
            boolean speedField = field.equals("SENSOR_TYPE_CAR_SPEED") || field.equals("SENSOR_TYPE_CAR_SPEED_FROM_IPK");
            float value = (float) (speedField ? raw * 3.6 : raw);
            if (!Float.isFinite(value)) continue;
            if (speedField && value <= 260) {
                Value reading = new Value(value, received, field);
                if (field.equals("SENSOR_TYPE_CAR_SPEED_FROM_IPK")) ipk = reading;
                else carSpeed = reading;
            } else if (field.equals("SENSOR_TYPE_RPM") && value < 10000) {
                rpm = new Value(value, received, field);
            } else if ((field.equals("SENSOR_TYPE_GEAR") || field.equals("SENSOR_TYPE_IGNITION_STATE"))
                    && "event".equals(event.optString("kind")) && raw == Math.rint(raw) && raw <= Integer.MAX_VALUE) {
                Event reading = new Event((int) raw, received, field);
                if (field.equals("SENSOR_TYPE_GEAR")) gear = reading;
                else ignition = reading;
            } else if (field.startsWith("TYPE_")) {
                FuelConsumption.Reading reading = FuelConsumption.Reading.fromReferenceCallback(value, field, received);
                if (field.equals("TYPE_INS_FUEL_CONSUMPTION")) instant = reading;
                if (field.equals("TYPE_AVG_FUEL_CONSUMPTION")) average = reading;
                if (field.equals("TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION")) ignitionAverage = reading;
            }
        }
        JSONObject enums = report.optJSONObject("public_event_constants");
        String gearName = "";
        if (gear != null && enums != null) {
            String[] names = {"GEAR_PARK", "GEAR_REVERSE", "GEAR_NEUTRAL", "GEAR_DRIVE"};
            String[] labels = {"P", "R", "N", "D"};
            for (int i = 0; i < names.length; i++) {
                Object raw = enums.opt(names[i]);
                if (raw instanceof Number && ((Number) raw).doubleValue() == gear.value) {
                    // Ambiguous enum aliases are not a verified gear mapping.
                    if (!gearName.isEmpty()) { gearName = ""; break; }
                    gearName = labels[i];
                }
            }
        }
        boolean off = false;
        if (ignition != null && enums != null) {
            for (String key : new String[] {"IGNITION_STATE_LOCK", "IGNITION_STATE_OFF"}) {
                Object raw = enums.opt(key);
                if (raw instanceof Number && ((Number) raw).doubleValue() == ignition.value) off = true;
            }
        }
        if (rpm != null && (off || rpm.value <= 50)) rpm = new Value(0, rpm.receivedAt, rpm.field);
        return new VehicleReferenceFrame(ipk != null ? ipk : carSpeed, carSpeed, rpm, gear, ignition, gearName,
                FuelConsumption.readings(instant, ignitionAverage != null ? ignitionAverage : average));
    }
}
