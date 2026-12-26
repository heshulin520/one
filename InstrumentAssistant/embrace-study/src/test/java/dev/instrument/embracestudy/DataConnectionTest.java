package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DataConnectionTest {
    enum Support { ACTIVE, NOT_AVAILABLE, active, inactive }
    public interface Sensor {
        int SENSOR_TYPE_CAR_SPEED = 11;
        int SENSOR_TYPE_CAR_SPEED_FROM_IPK = 12;
        int SENSOR_TYPE_RPM = 13;
        float getSensorLatestValue(int id);
        Support isSensorSupported(int id);
    }
    public interface WithoutRpm {
        int SENSOR_TYPE_CAR_SPEED = 11;
        int SENSOR_TYPE_CAR_SPEED_FROM_IPK = 12;
        float getSensorLatestValue(int id);
        Support isSensorSupported(int id);
    }
    public interface ICar { Object getSensorManager(); }
    public static final class Factory {
        static int calls;
        static RuntimeException error;
        static ICar car;
        public static ICar create(Context context) {
            calls++;
            if (error != null) throw error;
            return car;
        }
    }
    public static final class Samples implements Sensor, WithoutRpm {
        int reads;
        boolean denySpeed;
        float raw = 0;
        AtomicBoolean cancel;
        public float getSensorLatestValue(int id) {
            reads++;
            if (denySpeed && id == 11) throw new SecurityException("Do not persist exception text");
            return raw;
        }
        public Support isSensorSupported(int id) {
            if (cancel != null) cancel.set(false);
            return Support.ACTIVE;
        }
    }

    @Before public void reset() {
        Factory.calls = 0;
        Factory.error = null;
        Factory.car = null;
    }

    private VehicleSensorProbe probe(Samples sample, boolean rpm) {
        Factory.car = () -> sample;
        return new VehicleSensorProbe(RuntimeEnvironment.getApplication(), name -> {
            if (VehicleSensorProbe.CAR.equals(name)) return Factory.class;
            if (VehicleSensorProbe.ICAR.equals(name)) return ICar.class;
            if (VehicleSensorProbe.SENSOR.equals(name)) return rpm ? Sensor.class : WithoutRpm.class;
            throw new ClassNotFoundException(name);
        });
    }

    @Test public void constructionAndCancelledStartDoNotCreateCar() {
        VehicleSensorProbe reader = probe(new Samples(), true);
        assertEquals(0, Factory.calls);
        assertFalse(reader.open(() -> false));
        assertEquals(0, Factory.calls);
    }

    @Test public void unavailableExtendedSlotsDoNotInventRuntimeIdsOrUnits() throws Exception {
        Samples samples = new Samples();
        VehicleSensorProbe reader = probe(samples, true);
        assertTrue(reader.open(() -> true));
        JSONObject report = reader.read(() -> true);
        JSONArray signals = report.getJSONArray("signals");
        assertEquals(10, signals.length());
        assertEquals(3, samples.reads);
        for (int i = 0; i < 3; i++) {
            assertEquals(11 + i, signals.getJSONObject(i).getInt("sensor_id"));
            assertEquals(0, signals.getJSONObject(i).getDouble("raw_value"), 0);
            assertEquals("raw_returned_unverified", signals.getJSONObject(i).getString("status"));
            assertFalse(signals.getJSONObject(i).getBoolean("unit_verified"));
        }
        for (int i = 3; i < signals.length(); i++) assertFalse(signals.getJSONObject(i).has("sensor_id"));
        assertFalse(report.getBoolean("vehicle_connection_verified"));
        assertFalse(report.getBoolean("source_freshness_verified"));
        assertFalse(report.getBoolean("used_for_instrument"));
        assertFalse(report.getBoolean("vehicle_write_attempted"));
        assertFalse(report.getBoolean("hidden_api_used"));
    }

    @Test public void missingRpmDoesNotEraseSpeedOrReadAnInventedId() throws Exception {
        Samples samples = new Samples();
        VehicleSensorProbe reader = probe(samples, false);
        assertTrue(reader.open(() -> true));
        JSONArray signals = reader.read(() -> true).getJSONArray("signals");
        assertEquals("field_not_available", signals.getJSONObject(2).getString("status"));
        assertFalse(signals.getJSONObject(2).has("sensor_id"));
        assertEquals(2, samples.reads);
    }

    @Test public void permissionFailureIsUnwrappedAndOtherSignalsRemainIndependent() throws Exception {
        Samples samples = new Samples();
        samples.denySpeed = true;
        VehicleSensorProbe reader = probe(samples, true);
        assertTrue(reader.open(() -> true));
        JSONObject report = reader.read(() -> true);
        assertEquals("permission_denied", report.getJSONArray("signals").getJSONObject(0).getString("status"));
        assertEquals("raw_returned_unverified", report.getJSONArray("signals").getJSONObject(2).getString("status"));
        assertFalse(report.toString().contains("Do not persist"));
    }

    @Test public void factoryPermissionFailureDoesNotAttemptSensorReads() throws Exception {
        Samples samples = new Samples();
        VehicleSensorProbe reader = probe(samples, true);
        Factory.error = new SecurityException();
        assertFalse(reader.open(() -> true));
        JSONObject report = reader.read(() -> true);
        assertEquals("permission_denied", report.getString("failure"));
        assertEquals("Car.create", report.getString("stage"));
        assertEquals(0, samples.reads);
    }

    @Test public void missingApiAndDependencyFailureAreDistinguished() throws Exception {
        VehicleSensorProbe missing = new VehicleSensorProbe(RuntimeEnvironment.getApplication(),
                name -> { throw new ClassNotFoundException(); });
        assertFalse(missing.open(() -> true));
        assertEquals("api_not_visible", missing.read(() -> true).getString("failure"));
        VehicleSensorProbe broken = new VehicleSensorProbe(RuntimeEnvironment.getApplication(),
                name -> { throw new NoClassDefFoundError(); });
        assertFalse(broken.open(() -> true));
        assertEquals("api_dependency_error", broken.read(() -> true).getString("failure"));
    }

    @Test public void cancellationBetweenSupportAndGetterPreventsFurtherReads() throws Exception {
        Samples samples = new Samples();
        AtomicBoolean allowed = new AtomicBoolean(true);
        samples.cancel = allowed;
        VehicleSensorProbe reader = probe(samples, true);
        assertTrue(reader.open(allowed::get));
        assertThrows(java.util.concurrent.CancellationException.class, () -> reader.read(allowed::get));
        assertEquals(0, samples.reads);
    }

    @Test public void invalidSentinelsNeverBecomeNumericSamples() throws Exception {
        Samples samples = new Samples();
        VehicleSensorProbe reader = probe(samples, true);
        assertTrue(reader.open(() -> true));
        for (float raw : new float[] {Float.NaN, Float.POSITIVE_INFINITY, Float.MIN_VALUE, -1}) {
            samples.raw = raw;
            JSONObject signal = reader.read(() -> true).getJSONArray("signals").getJSONObject(0);
            assertEquals("invalid_raw_value", signal.getString("status"));
            assertTrue(signal.isNull("raw_value"));
        }
    }

    @Test public void navigationWhitelistsActionsAndNumbersWithoutAuthenticatingSender() throws Exception {
        assertNull(NavigationMessageProbe.observe(new Intent("unrelated.action")));
        JSONObject report = NavigationMessageProbe.observe(new Intent(NavigationMessageProbe.ACTIONS[0])
                .putExtra("trafficLightStatus", 1).putExtra("redLightCountDownSeconds", 25)
                .putExtra("destination", "private-address").putExtra("latitude", 35.2));
        assertEquals(25, report.getJSONObject("numeric_fields").getInt("redLightCountDownSeconds"));
        assertFalse(report.toString().contains("private-address"));
        assertFalse(report.toString().contains("latitude"));
        assertFalse(report.getBoolean("sender_authenticated"));
        assertFalse(report.getBoolean("live_traffic_connected"));
    }

    @Test public void navigationRejectsWrongTypesNaNAndUnboundedValues() throws Exception {
        JSONObject fields = NavigationMessageProbe.observe(new Intent(NavigationMessageProbe.ACTIONS[1])
                .putExtra("trafficLightStatus", "red").putExtra("dir", Double.NaN)
                .putExtra("redLightCountDownSeconds", Integer.MAX_VALUE)).getJSONObject("numeric_fields");
        assertEquals(0, fields.length());
    }

    @Test public void nestedNavigationJsonCopiesOnlyKnownNumbers() throws Exception {
        JSONObject report = NavigationMessageProbe.observe(new Intent(NavigationMessageProbe.ACTIONS[0])
                .putExtra("json", "{\"protocolId\":30435,\"data\":{\"trafficLightStatus\":1,"
                        + "\"redLightCountDownSeconds\":18,\"destination\":\"private-address\"}}"));
        assertEquals(18, report.getJSONArray("json_observations").getJSONObject(0)
                .getJSONObject("numeric_fields").getInt("redLightCountDownSeconds"));
        assertFalse(report.toString().contains("private-address"));
    }

    @Test public void invalidAndOversizedNavigationJsonAreContained() throws Exception {
        JSONObject invalid = NavigationMessageProbe.observe(new Intent(NavigationMessageProbe.ACTIONS[0])
                .putExtra("json", "{"));
        assertTrue(invalid.getBoolean("json_parse_error"));
        JSONObject large = NavigationMessageProbe.observe(new Intent(NavigationMessageProbe.ACTIONS[0])
                .putExtra("json", "x".repeat(8193)));
        assertEquals(0, large.getJSONArray("json_observations").length());
        assertTrue(large.getBoolean("json_size_rejected"));
        JSONObject deep = NavigationMessageProbe.observe(new Intent(NavigationMessageProbe.ACTIONS[0])
                .putExtra("json", "[".repeat(30) + "0" + "]".repeat(30)));
        assertTrue(deep.getBoolean("json_depth_rejected"));
    }

    @Test public void directStartBeginsDiagnosticWithoutConfirmation() {
        try (ActivityController<DataConnectionActivity> controller =
                Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            assertFalse(page.isActive());
            assertEquals("", page.reportJson());
            assertNull("no parked confirmation dialog", page.confirmation());
            button(page, R.string.data_vehicle).performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse("diagnostic session must be created directly",
                    page.sessionJson().isEmpty());
        }
    }

    @Test public void navMessagesAreHistoricAfterStopAndReceiverIsRemoved() throws Exception {
        try (ActivityController<DataConnectionActivity> controller =
                Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            begin(page, R.string.data_navigation);
            page.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0]).putExtra("trafficLightStatus", 1));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            JSONObject report = new JSONObject(page.reportJson());
            assertEquals(1, report.getInt("messages_observed"));
            page.stop();
            String before = page.reportJson();
            page.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0]).putExtra("trafficLightStatus", 2));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(before, page.reportJson());
            assertFalse(page.isActive());
        }
    }

    @Test public void navigationTimesOutAndMessagesDoNotExtendDeadline() {
        try (ActivityController<DataConnectionActivity> controller =
                Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            begin(page, R.string.data_navigation);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(29));
            page.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0]).putExtra("trafficLightStatus", 1));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(page.isActive());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            assertFalse(page.isActive());
        }
    }

    @Test public void pauseAndRecreationNeverRestoreListenerOrConnection() {
        try (ActivityController<DataConnectionActivity> controller =
                Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            begin(controller.get(), R.string.data_navigation);
            controller.pause();
            assertFalse(controller.get().isActive());
            controller.resume();
            controller.recreate();
            assertFalse(controller.get().isActive());
            assertEquals("", controller.get().reportJson());
        }
    }

    @Test public void vehiclePageContainsMissingApiFailureWithoutFakeReadings() throws Exception {
        try (ActivityController<DataConnectionActivity> controller =
                Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            begin(page, R.string.data_vehicle);
            long until = System.nanoTime() + 10_000_000_000L;
            while (page.reportJson().isEmpty() && System.nanoTime() < until) {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                Thread.sleep(10);
            }
            assertFalse(page.isActive());
            assertTrue(page.resultText().contains("api_not_visible"));
            assertFalse(page.resultText().contains("3400"));
            assertFalse(page.resultText().contains("96 km/h"));
        }
    }

    static void begin(DataConnectionActivity page, int entry) {
        assertNull("no parked confirmation dialog", page.confirmation());
        button(page, entry).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static Button button(DataConnectionActivity page, int resource) {
        return find(page.findViewById(android.R.id.content), page.getString(resource));
    }

    private static Button find(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = find(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
