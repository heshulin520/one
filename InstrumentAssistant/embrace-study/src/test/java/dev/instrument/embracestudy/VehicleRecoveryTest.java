package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.os.SystemClock;
import java.time.Duration;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VehicleRecoveryTest {
    public static class Source implements ReferenceOptimizationTest.FullSensor {
        VehicleSubscriptionTest.Listener listener;
        int registrations, unregistrations;
        boolean lost, deny, reject;
        public float getSensorLatestValue(int id) {
            if (deny) throw new SecurityException("PRIVATE");
            if (lost) throw new IllegalStateException("PRIVATE");
            return 999;
        }
        public int getSensorEvent(int id) {
            if (lost) throw new IllegalStateException("PRIVATE");
            return 123;
        }
        public DataConnectionTest.Support isSensorSupported(int id) { return DataConnectionTest.Support.ACTIVE; }
        public boolean registerListener(VehicleSubscriptionTest.Listener callback, int id) { throw new AssertionError(); }
        public boolean registerListener(VehicleSubscriptionTest.Listener callback, int id, int rate) {
            registrations++;
            listener = callback;
            if (id == 13) callback.onSensorValueChanged(id, 900);
            return !reject;
        }
        public void unregisterListener(VehicleSubscriptionTest.Listener callback) { unregistrations++; }
    }
    @Before public void reset() {
        DataConnectionTest.Factory.calls = 0;
        DataConnectionTest.Factory.error = null;
        DataConnectionTest.Factory.car = null;
    }
    private VehicleSensorProbe probe() {
        return probe(true);
    }
    private VehicleSensorProbe probe(boolean virtualAvailable) {
        return new VehicleSensorProbe(RuntimeEnvironment.getApplication(), name -> {
            if (name.equals(VehicleSensorProbe.CAR)) return DataConnectionTest.Factory.class;
            if (name.equals(VehicleSensorProbe.ICAR)) return DataConnectionTest.ICar.class;
            if (name.equals(VehicleSensorProbe.SENSOR)) return ReferenceOptimizationTest.FullSensor.class;
            if (name.equals(VehicleSensorProbe.VIRTUAL) && virtualAvailable) return ReferenceOptimizationTest.Virtual.class;
            if (name.equals(VehicleSensorProbe.EVENT)) return ReferenceOptimizationTest.Events.class;
            if (name.equals(VehicleSensorProbe.LISTENER)) return VehicleSubscriptionTest.Listener.class;
            throw new ClassNotFoundException();
        });
    }
    @Test public void nullCarRecoversWhenServiceBecomesReadyWithoutRepeatingTooSoon() throws Exception {
        VehicleSensorProbe probe = probe();
        try {
            assertEquals("null_car", probe.poll(() -> true).getString("failure"));
            probe.poll(() -> true);
            assertEquals(1, DataConnectionTest.Factory.calls);
            Source source = new Source();
            DataConnectionTest.Factory.car = () -> source;
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
            JSONObject report = probe.poll(() -> true);
            assertTrue(report.getBoolean("sensor_manager_created"));
            assertEquals("", report.getString("failure"));
            assertEquals(2, report.getJSONObject("connection").getJSONObject("recovery").getInt("attempts"));
            assertEquals(10, source.registrations);
        } finally { probe.close(); }
    }
    @Test public void nullManagerRetriesAndNullCarStopsAfterFourAttempts() throws Exception {
        VehicleSensorProbe probe = probe();
        DataConnectionTest.Factory.car = () -> null;
        try {
            assertEquals("null_sensor_manager", probe.poll(() -> true).getString("failure"));
            for (int i = 0; i < 5; i++) {
                ShadowSystemClock.advanceBy(Duration.ofSeconds(8));
                probe.poll(() -> true);
            }
            assertEquals(4, DataConnectionTest.Factory.calls);
            assertEquals("terminal", probe.connectionEvidence().getJSONObject("recovery").getString("state"));
        } finally { probe.close(); }
    }
    @Test public void deniedFactoryIsTerminalAndExceptionTextIsNeverRetained() throws Exception {
        DataConnectionTest.Factory.error = new SecurityException("PRIVATE");
        VehicleSensorProbe probe = probe();
        try {
            assertEquals("permission_denied", probe.poll(() -> true).getString("failure"));
            ShadowSystemClock.advanceBy(Duration.ofSeconds(5));
            assertFalse(probe.poll(() -> true).toString().contains("PRIVATE"));
            assertEquals(1, DataConnectionTest.Factory.calls);
        } finally { probe.close(); }
    }
    @Test public void wholeManagerFailureClearsCallbacksAndOldGenerationCannotFeedNewConnection() throws Exception {
        Source source = new Source();
        DataConnectionTest.Factory.car = () -> source;
        VehicleSensorProbe probe = probe();
        try {
            assertNotNull(VehicleReferenceFrame.fromProbe(probe.poll(() -> true), SystemClock.elapsedRealtime()).rpm);
            VehicleSubscriptionTest.Listener old = source.listener;
            source.lost = true;
            JSONObject lost = probe.poll(() -> true);
            assertFalse(lost.getBoolean("sensor_manager_created"));
            assertEquals(1, source.unregistrations);
            assertNull(VehicleReferenceFrame.fromProbe(lost, SystemClock.elapsedRealtime()).rpm);
            source.lost = false;
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
            probe.poll(() -> true);
            old.onSensorValueChanged(13, 7000);
            JSONObject restored = probe.poll(() -> true);
            assertEquals(900, VehicleReferenceFrame.fromProbe(restored, SystemClock.elapsedRealtime()).rpm.value, 0);
            assertTrue(restored.getJSONObject("connection").getInt("callbacks_ignored") > 0);
            assertEquals(20, source.registrations);
        } finally { probe.close(); }
        assertEquals(2, source.unregistrations);
    }
    @Test public void IndividualDeniedReadsAndRejectedSubscriptionsDoNotTriggerReconnect() throws Exception {
        Source source = new Source(); source.deny = true; source.reject = true;
        DataConnectionTest.Factory.car = () -> source;
        VehicleSensorProbe probe = probe();
        try {
            probe.poll(() -> true);
            ShadowSystemClock.advanceBy(Duration.ofSeconds(5));
            JSONObject report = probe.poll(() -> true);
            assertEquals(1, DataConnectionTest.Factory.calls);
            assertNull(VehicleReferenceFrame.fromProbe(report, SystemClock.elapsedRealtime()).rpm);
            assertEquals(10, source.registrations);
        } finally { probe.close(); }
    }
    @Test public void missingOptionalApiDoesNotPreventWholeResolvedManagerRecovery() throws Exception {
        Source source = new Source();
        DataConnectionTest.Factory.car = () -> source;
        VehicleSensorProbe probe = probe(false);
        try {
            probe.poll(() -> true);
            source.lost = true;
            JSONObject report = probe.poll(() -> true);
            assertEquals("connection_lost", report.getString("failure"));
            assertFalse(report.getBoolean("sensor_manager_created"));
            assertEquals(1, source.unregistrations);
            source.lost = false;
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
            assertTrue(probe.poll(() -> true).getBoolean("sensor_manager_created"));
            assertEquals(2, DataConnectionTest.Factory.calls);
        } finally { probe.close(); }
    }
    @Test public void gettersRemainDiagnosticAndDoNotRefreshOldReferenceCallbacks() throws Exception {
        Source source = new Source();
        DataConnectionTest.Factory.car = () -> source;
        VehicleSensorProbe probe = probe();
        try {
            probe.poll(() -> true);
            ShadowSystemClock.advanceBy(Duration.ofSeconds(3));
            JSONObject report = probe.poll(() -> true);
            assertFalse(report.getBoolean("getter_readings_used_for_theme"));
            assertNull(VehicleReferenceFrame.fromProbe(report, SystemClock.elapsedRealtime()).rpm);
            assertEquals(1, DataConnectionTest.Factory.calls);
        } finally { probe.close(); }
    }
    @Test public void cancelledOrClosedProbeCannotRetryAndCloseIsIdempotent() throws Exception {
        VehicleSensorProbe probe = probe();
        probe.poll(() -> true);
        ShadowSystemClock.advanceBy(Duration.ofSeconds(3));
        assertThrows(java.util.concurrent.CancellationException.class, () -> probe.poll(() -> false));
        probe.close(); probe.close();
        probe.poll(() -> true);
        assertEquals(1, DataConnectionTest.Factory.calls);
        assertEquals("stopped", probe.connectionEvidence().getString("stage"));
    }
    @Test public void stageTraceSeparatesFactoryManagerRegistrationAndReadEvidence() throws Exception {
        Source source = new Source();
        DataConnectionTest.Factory.car = () -> source;
        VehicleSensorProbe probe = probe();
        try {
            JSONObject report = probe.poll(() -> true);
            String events = report.getJSONObject("connection").getJSONObject("trace").toString();
            assertTrue(events.contains("load_public_api"));
            assertTrue(events.contains("Car.create"));
            assertTrue(events.contains("ICar.getSensorManager"));
            assertTrue(events.contains("registration_completed"));
            assertTrue(report.getJSONObject("connection").getInt("read_passes") > 0);
            assertEquals(1, report.getJSONObject("connection").getInt("callbacks_received"));
            assertFalse(report.getBoolean("vehicle_connection_verified"));
        } finally { probe.close(); }
    }
}
