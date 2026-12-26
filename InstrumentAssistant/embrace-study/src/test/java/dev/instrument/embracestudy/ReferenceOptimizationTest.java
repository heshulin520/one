package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.WindowManager;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDisplayManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ReferenceOptimizationTest {
    public interface FullSensor extends VehicleSubscriptionTest.RateSensor {
        int SENSOR_TYPE_GEAR = 14, SENSOR_TYPE_IGNITION_STATE = 15, SENSOR_TYPE_ENDURANCE_MILEAGE_FUEL = 25;
        int getSensorEvent(int id);
    }
    public interface Virtual {
        int TYPE_INS_FUEL_CONSUMPTION = 21, TYPE_AVG_FUEL_CONSUMPTION = 22;
        int TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION = 23, TYPE_FUEL_PERCENTAGE = 24;
    }
    public interface Events {
        int IGNITION_STATE_LOCK = 76, IGNITION_STATE_OFF = 77;
        int GEAR_PARK = 123, GEAR_REVERSE = 124, GEAR_NEUTRAL = 125, GEAR_DRIVE = 126;
    }
    public static final class Source implements FullSensor {
        VehicleSubscriptionTest.Listener listener;
        int registrations, cleanup, floats, events, ignition = 55;
        boolean rejectFuel;
        public float getSensorLatestValue(int id) { floats++; return 999; }
        public int getSensorEvent(int id) { events++; return id == 14 ? 123 : ignition; }
        public DataConnectionTest.Support isSensorSupported(int id) { return DataConnectionTest.Support.ACTIVE; }
        public boolean registerListener(VehicleSubscriptionTest.Listener callback, int id) {
            throw new AssertionError("Do not fall back from the supported three-argument signature");
        }
        public boolean registerListener(VehicleSubscriptionTest.Listener callback, int id, int rate) {
            assertEquals(0, rate);
            registrations++;
            listener = callback;
            if (id == 14 || id == 15) callback.onSensorEventChanged(id, id == 14 ? 123 : ignition);
            else callback.onSensorValueChanged(id, id == 13 ? 900 : id == 21 ? 7.3f : id == 22 ? 8.4f : id == 23 ? 6.2f : 0);
            return !(rejectFuel && id == 21);
        }
        public void unregisterListener(VehicleSubscriptionTest.Listener callback) { cleanup++; }
    }
    private final Context context = RuntimeEnvironment.getApplication();
    @Before public void resetFactory() { DataConnectionTest.Factory.error = null; }
    private VehicleSensorProbe probe(Source source, boolean virtual) {
        DataConnectionTest.Factory.car = () -> source;
        return new VehicleSensorProbe(context, name -> {
            if (name.equals(VehicleSensorProbe.CAR)) return DataConnectionTest.Factory.class;
            if (name.equals(VehicleSensorProbe.ICAR)) return DataConnectionTest.ICar.class;
            if (name.equals(VehicleSensorProbe.SENSOR)) return FullSensor.class;
            if (name.equals(VehicleSensorProbe.LISTENER)) return VehicleSubscriptionTest.Listener.class;
            if (name.equals(VehicleSensorProbe.VIRTUAL) && virtual) return Virtual.class;
            if (name.equals(VehicleSensorProbe.EVENT)) return Events.class;
            throw new ClassNotFoundException();
        });
    }
    private JSONObject sample(JSONObject report, String field) throws Exception {
        for (int i = 0; i < report.getJSONArray("signals").length(); i++) {
            JSONObject row = report.getJSONArray("signals").getJSONObject(i);
            if (row.optString("field").equals(field)) return row;
        }
        throw new AssertionError(field);
    }
    @Test public void fullThemeUsesPhysicalOriginNotDensityScaledOrCenteredCoordinates() {
        ProjectionPlacement p = ProjectionPlacement.referenceTheme(1920, 1080);
        assertEquals(1920, p.width); assertEquals(720, p.height);
        assertEquals(0, p.x); assertEquals(0, p.y); assertTrue(p.referenceOrigin);
        assertEquals(40, p.move(0, 40).y);
        assertEquals(0, p.move(0, 40).atTop().y);
        assertEquals(1920, ProjectionPlacement.referenceTheme(2560, 1440).width);
    }
    @Test public void fullThemeFitsSmallScreensAndBoundsExtremeMoves() {
        for (int[] size : new int[][] {{1024, 274}, {1, 1}, {1920, 1080}}) {
            ProjectionPlacement p = ProjectionPlacement.referenceTheme(size[0], size[1]);
            p = p.move(Integer.MAX_VALUE, Integer.MAX_VALUE);
            assertTrue(p.x + p.width <= size[0]);
            assertTrue(p.y + p.height <= size[1]);
        }
        assertThrows(IllegalArgumentException.class, () -> ProjectionPlacement.referenceTheme(0, 720));
    }
    @Test public void fullPresentationRemainsStandardNonInteractiveAndDoesNotChangeDimMode() {
        int id = ShadowDisplayManager.addDisplay("w960dp-h540dp-xhdpi", 2);
        Display display = context.getSystemService(DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.start(id, true, true, true, false, false, false, true));
            WindowManager.LayoutParams attrs = output.attributes();
            // Opaque fill spans the display so no strip of the car's own cluster survives.
            assertEquals(1920, attrs.width); assertEquals(1080, attrs.height);
            assertEquals(0, attrs.x); assertEquals(0, attrs.y); assertEquals(2037, attrs.type);
            assertNotEquals(0, attrs.flags & WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
            assertFalse(output.themeView().vehicleReference().hasRpm(SystemClock.elapsedRealtime()));
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }
    @Test public void parkingPageDefaultsToFullCoverWithoutStartingOrOptingIntoData() {
        try (var controller = Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            assertFalse(controller.get().output().isShowing());
            assertEquals(9, context.getResources().getStringArray(R.array.projection_content_modes).length);
            assertNull(controller.get().output().themeView());
        }
    }
    @Test public void publicVirtualFieldsAndIntegerEventsAreIndependentlySubscribed() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            assertTrue(probe.open(() -> true));
            JSONObject report = probe.read(() -> true);
            assertEquals(10, source.registrations); assertEquals(8, source.floats); assertEquals(2, source.events);
            assertEquals(VehicleSensorProbe.VIRTUAL, sample(report, "TYPE_INS_FUEL_CONSUMPTION").getString("owner"));
            assertEquals("event", sample(report, "SENSOR_TYPE_GEAR").getJSONObject("callback").getString("kind"));
            assertFalse(report.getBoolean("units_verified")); assertFalse(report.getBoolean("vehicle_write_attempted"));
        } finally { probe.close(); }
        assertEquals(1, source.cleanup);
    }
    @Test public void missingVirtualApiDoesNotBlockSpeedRpmOrGuessFuelIds() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, false);
        try {
            probe.open(() -> true);
            JSONObject report = probe.read(() -> true);
            assertEquals(6, source.registrations);
            assertFalse(sample(report, "TYPE_INS_FUEL_CONSUMPTION").has("sensor_id"));
            assertNotNull(VehicleReferenceFrame.fromProbe(report, SystemClock.elapsedRealtime()).rpm);
        } finally { probe.close(); }
    }
    @Test public void fuelUsesOnlyAcceptedRecentCallbacksAndPrefersIgnitionAverageWithoutInventingUnits() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            long now = SystemClock.elapsedRealtime();
            VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(probe.read(() -> true), now);
            assertEquals(7.3f, frame.fuel.current(false, now).value, .01);
            assertEquals(6.2f, frame.fuel.current(true, now).value, .01);
            assertEquals(FuelConsumption.Unit.RAW_REFERENCE, frame.fuel.current(true, now).unit);
            assertTrue(frame.fuel.status(true, now).contains("未校准"));
            assertNull(frame.fuel.current(false, now + 2000));
            assertNull(VehicleReferenceFrame.fromProbe(probe.read(() -> true), now + 2000).fuel.current(true, now + 2000));
        } finally { probe.close(); }
    }
    @Test public void rejectedFuelAndSupportLossClearValuesDespiteCachedActiveGetter() throws Exception {
        Source source = new Source(); source.rejectFuel = true;
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            assertNull(VehicleReferenceFrame.fromProbe(probe.read(() -> true), SystemClock.elapsedRealtime()).fuel.instantaneous);
            source.listener.onSensorSupportChanged(13, DataConnectionTest.Support.NOT_AVAILABLE);
            source.listener.onSensorValueChanged(13, 1500);
            assertNull(VehicleReferenceFrame.fromProbe(probe.read(() -> true), SystemClock.elapsedRealtime()).rpm);
        } finally { probe.close(); }
    }
    @Test public void rpmUsesKnownIgnitionEnumsNotAssumedNumericIds() throws Exception {
        Source source = new Source(); source.ignition = 77;
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            JSONObject report = probe.read(() -> true);
            assertEquals(0, VehicleReferenceFrame.fromProbe(report, SystemClock.elapsedRealtime()).rpm.value, 0);
            report.remove("public_event_constants");
            assertEquals(900, VehicleReferenceFrame.fromProbe(report, SystemClock.elapsedRealtime()).rpm.value, 0);
        } finally { probe.close(); }
    }
    @Test public void invalidIgnitionCannotTurnOffRpmAndNearZeroRpmIsFiltered() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            source.listener.onSensorValueChanged(15, 77);
            assertEquals(900, VehicleReferenceFrame.fromProbe(probe.read(() -> true), SystemClock.elapsedRealtime()).rpm.value, 0);
            source.listener.onSensorValueChanged(13, 49);
            assertEquals(0, VehicleReferenceFrame.fromProbe(probe.read(() -> true), SystemClock.elapsedRealtime()).rpm.value, 0);
        } finally { probe.close(); }
    }
    @Test public void referenceFuelCannotBeRelabelledAsVerifiedAndFallsBackFromStaleIgnitionAverage() throws Exception {
        long now = 3000;
        JSONObject report = VehicleReferenceTest.report(
                VehicleReferenceTest.sample("TYPE_AVG_FUEL_CONSUMPTION", 8.4, now),
                VehicleReferenceTest.sample("TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION", 6.2, 0));
        FuelConsumption fuel = VehicleReferenceFrame.fromProbe(report, now).fuel;
        assertEquals(8.4, fuel.current(true, now).value, .01);
        assertNull(FuelConsumption.Reading.fromVerifiedSource(8, FuelConsumption.Unit.RAW_REFERENCE, "fixture", now));
        for (float bad : new float[] {Float.MIN_VALUE, -1, Float.NaN, 1000})
            assertNull(FuelConsumption.Reading.fromReferenceCallback(bad, "TYPE_INS_FUEL_CONSUMPTION", now));
    }
    @Test public void greenZeroFallsBackToLastSecondButContradictoryPhaseStaysUnknown() {
        var update = NavigationProtocol.decode("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":5,"
                + "\"greenLightCountDownSeconds\":0,\"greenLightLastSecond\":9}}", 100);
        assertEquals(9, update.light.read(100).seconds);
        update = NavigationProtocol.decode("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":5,"
                + "\"redLightCountDownSeconds\":9}}", 100);
        assertEquals(TrafficLightCountdown.Mode.WAITING, update.light.mode);
    }
    @Test public void invalidRouteSegmentsAreFilteredAndAllInvalidRoutesRemainEmpty() {
        var update = NavigationProtocol.decode("{\"protocolId\":30435,\"data\":{\"totalDistance\":1000,"
                + "\"remainDistance\":600,\"tmcInfoList\":[null,{\"status\":99,\"distance\":1},"
                + "{\"status\":3,\"distance\":400}]}}", 100);
        assertEquals(NavigationRoute.Mode.LIVE, update.route.mode); assertEquals(1, update.route.count());
        assertTrue(update.status.contains("filtered"));
        update = NavigationProtocol.decode("{\"protocolId\":30435,\"data\":{\"totalDistance\":1000,"
                + "\"remainDistance\":600,\"tmcInfoList\":[null]}}", 100);
        assertEquals(NavigationRoute.Mode.NO_DATA, update.route.mode);
    }
    @Test public void integerEventIdsRemainExactInBothGettersAndCallbacks() throws Exception {
        Source source = new Source(); source.ignition = 16_777_217;
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            JSONObject report = probe.read(() -> true);
            JSONObject ignition = sample(report, "SENSOR_TYPE_IGNITION_STATE");
            assertEquals(16_777_217, ignition.getInt("raw_value"));
            assertEquals(16_777_217, ignition.getJSONObject("callback").getInt("raw_value"));
            report.getJSONObject("public_event_constants").put("IGNITION_STATE_OFF", 16_777_217);
            VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(report, SystemClock.elapsedRealtime());
            assertEquals(16_777_217, frame.ignition.value);
            assertEquals(0, frame.rpm.value, 0);
        } finally { probe.close(); }
    }
    @Test public void staleOrUnknownGearCannotInventParkedConfirmationOrStopSignal() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            long now = SystemClock.elapsedRealtime();
            JSONObject report = probe.read(() -> true);
            VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(report, now);
            assertEquals("P", frame.gearLabel(now));
            assertFalse(frame.contradictsParking(now));
            assertEquals("", frame.gearLabel(now + 2000));
            report.remove("public_event_constants");
            frame = VehicleReferenceFrame.fromProbe(report, now);
            assertEquals("", frame.gearLabel(now));
            assertFalse(frame.contradictsParking(now));
        } finally { probe.close(); }
    }
    @Test public void freshMotionOrKnownNonparkGearContradictsParking() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            for (int gear : new int[] {124, 125, 126}) {
                source.listener.onSensorEventChanged(14, gear);
                long now = SystemClock.elapsedRealtime();
                VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(probe.read(() -> true), now);
                assertTrue(frame.contradictsParking(now));
                assertFalse(frame.contradictsParking(now + 2000));
            }
            source.listener.onSensorEventChanged(14, 123);
            source.listener.onSensorValueChanged(12, 1);
            long now = SystemClock.elapsedRealtime();
            assertTrue(VehicleReferenceFrame.fromProbe(probe.read(() -> true), now).contradictsParking(now));
            source.listener.onSensorValueChanged(12, 0);
            source.listener.onSensorValueChanged(11, 1);
            now = SystemClock.elapsedRealtime();
            VehicleReferenceFrame conflicting = VehicleReferenceFrame.fromProbe(probe.read(() -> true), now);
            assertEquals(0, conflicting.speed.value, 0);
            assertTrue(conflicting.contradictsParking(now));
            assertFalse(conflicting.contradictsParking(now + 2000));
        } finally { probe.close(); }
    }
    @Test public void ambiguousGearEnumsRemainUnknownRatherThanChoosingPark() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            JSONObject report = probe.read(() -> true);
            report.getJSONObject("public_event_constants").put("GEAR_DRIVE", 123);
            VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(report, SystemClock.elapsedRealtime());
            assertEquals("", frame.gearLabel(SystemClock.elapsedRealtime()));
        } finally { probe.close(); }
    }
    @Test public void wrongCallbackKindsCannotReplaceEventsOrFuelValues() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            source.listener.onSensorEventChanged(21, 99);
            source.listener.onSensorValueChanged(14, 126);
            JSONObject report = probe.read(() -> true);
            assertEquals(7.3, sample(report, "TYPE_INS_FUEL_CONSUMPTION")
                    .getJSONObject("callback").getDouble("raw_value"), .01);
            assertEquals(123, sample(report, "SENSOR_TYPE_GEAR").getJSONObject("callback").getInt("raw_value"));
        } finally { probe.close(); }
    }
    @Test public void negativeAndExpiredFuelCallbacksClearInsteadOfKeepingGoodCachedValues() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = probe(source, true);
        try {
            probe.open(() -> true);
            source.listener.onSensorValueChanged(21, -1);
            source.listener.onSensorValueChanged(23, Float.MIN_VALUE);
            long now = SystemClock.elapsedRealtime();
            VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(probe.read(() -> true), now);
            assertNull(frame.fuel.instantaneous);
            assertEquals(8.4, frame.fuel.current(true, now).value, .01);
            assertFalse(frame.fuel.description(now + 2000).contains("8.4"));
        } finally { probe.close(); }
    }
    @Test public void observedMotionKeepsProjectingBecauseTheDashboardIsWatchedWhileDriving() throws Exception {
        int id = ShadowDisplayManager.addDisplay("w960dp-h540dp-xhdpi", 2);
        Shadows.shadowOf(context.getSystemService(DisplayManager.class).getDisplay(id)).setFlags(Display.FLAG_PRESENTATION);
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.start(id, true, true, true, false, false, true, true));
            long now = SystemClock.elapsedRealtime();
            VehicleReferenceFrame moving = VehicleReferenceFrame.fromProbe(
                    VehicleReferenceTest.report(VehicleReferenceTest.sample("SENSOR_TYPE_CAR_SPEED", 1, now)), now);
            output.acceptReference(moving, TrafficLightCountdown.waiting(), NavigationRoute.noData(),
                    new JSONObject(), new JSONObject());
            // 2026-12-14 real car: leaving P used to close the window. The projection now survives
            // motion, so the window must still be up and the reference must have been accepted.
            assertTrue(output.isShowing());
            assertNotNull(output.themeView());
            assertFalse(output.message().contains("非 P 挡"));
            assertTrue(output.themeView().vehicleReference().hasSpeed(SystemClock.elapsedRealtime()));
            var entries = AssistantEvidence.projections(context);
            assertFalse(entries.getJSONObject(entries.length() - 1).optString("outcome")
                    .equals("stopped_parking_contradicted_by_reference"));
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }
    @Test public void unrequestedReferenceInputCannotDriveOrStopTestWindow() throws Exception {
        int id = ShadowDisplayManager.addDisplay("w960dp-h540dp-xhdpi", 2);
        Shadows.shadowOf(context.getSystemService(DisplayManager.class).getDisplay(id)).setFlags(Display.FLAG_PRESENTATION);
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.start(id, true, true, true, false, false, false, true));
            long now = SystemClock.elapsedRealtime();
            VehicleReferenceFrame moving = VehicleReferenceFrame.fromProbe(
                    VehicleReferenceTest.report(VehicleReferenceTest.sample("SENSOR_TYPE_CAR_SPEED", 1, now)), now);
            output.acceptReference(moving, TrafficLightCountdown.waiting(), NavigationRoute.noData(),
                    new JSONObject(), new JSONObject());
            assertTrue(output.isShowing());
            assertFalse(output.themeView().vehicleReference().hasSpeed(now));
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }
}
