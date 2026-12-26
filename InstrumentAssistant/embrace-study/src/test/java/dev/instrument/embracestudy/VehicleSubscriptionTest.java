package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VehicleSubscriptionTest {
    public interface Listener {
        void onSensorValueChanged(int id, float value);
        void onSensorEventChanged(int id, int value);
        void onSensorSupportChanged(int id, DataConnectionTest.Support support);
    }
    public interface Sensor extends DataConnectionTest.Sensor {
        boolean registerListener(Listener listener, int id);
        void unregisterListener(Listener listener);
    }
    public static final class Source implements Sensor {
        Listener listener;
        int registrations, unregistrations;
        boolean reject, deny;
        AtomicBoolean allowed;
        public float getSensorLatestValue(int id) { return 0; }
        public DataConnectionTest.Support isSensorSupported(int id) { return DataConnectionTest.Support.ACTIVE; }
        public boolean registerListener(Listener callback, int id) {
            listener = callback;
            registrations++;
            if (deny) throw new SecurityException();
            callback.onSensorValueChanged(id, id == 13 ? 850 : 0);
            if (allowed != null) allowed.set(false);
            return !reject;
        }
        public void unregisterListener(Listener callback) {
            assertSame(listener, callback);
            unregistrations++;
        }
    }
    public interface RateSensor extends Sensor {
        int RATE_NORMAL = 1;
        boolean registerListener(Listener listener, int id, int rate);
    }
    public static final class RateSource implements RateSensor {
        int twoCalls, threeCalls, cleanup, rate = -1;
        boolean deny, reject;
        public float getSensorLatestValue(int id) { return 0; }
        public DataConnectionTest.Support isSensorSupported(int id) { return DataConnectionTest.Support.ACTIVE; }
        public boolean registerListener(Listener listener, int id) { twoCalls++; return true; }
        public boolean registerListener(Listener listener, int id, int rate) {
            threeCalls++;
            this.rate = rate;
            if (deny) throw new SecurityException();
            listener.onSensorValueChanged(id, 0);
            return !reject;
        }
        public void unregisterListener(Listener listener) { cleanup++; }
    }

    private VehicleSensorProbe rateReader(RateSource source) {
        DataConnectionTest.Factory.car = () -> source;
        return new VehicleSensorProbe(RuntimeEnvironment.getApplication(), name -> {
            if (VehicleSensorProbe.CAR.equals(name)) return DataConnectionTest.Factory.class;
            if (VehicleSensorProbe.ICAR.equals(name)) return DataConnectionTest.ICar.class;
            if (VehicleSensorProbe.SENSOR.equals(name)) return RateSensor.class;
            if (VehicleSensorProbe.LISTENER.equals(name)) return Listener.class;
            throw new ClassNotFoundException();
        });
    }

    @Test public void threeArgumentPublicOverloadIsPreferredAndRateIsRecordedNotAssumedVerified() throws Exception {
        RateSource source = new RateSource();
        VehicleSensorProbe probe = rateReader(source);
        try {
            assertTrue(probe.open(() -> true));
            assertEquals(3, source.threeCalls);
            assertEquals(0, source.twoCalls);
            assertEquals(0, source.rate);
            JSONObject report = probe.read(() -> true);
            assertEquals(1, report.getJSONObject("public_rate_constants").getInt("RATE_NORMAL"));
            JSONObject registration = report.getJSONArray("signals").getJSONObject(0).getJSONObject("registration");
            assertEquals(0, registration.getInt("requested_rate"));
            assertFalse(registration.getBoolean("rate_semantics_verified"));
            assertFalse(report.getBoolean("units_verified"));
        } finally { probe.close(); }
        assertEquals(1, source.cleanup);
    }

    @Test public void deniedThreeArgumentOverloadDoesNotTryToBypassWithTwoArgumentCall() throws Exception {
        RateSource source = new RateSource();
        source.deny = true;
        VehicleSensorProbe probe = rateReader(source);
        try {
            probe.open(() -> true);
            assertEquals(0, source.twoCalls);
            assertEquals("permission_denied", probe.read(() -> true).getJSONArray("signals")
                    .getJSONObject(0).getString("subscription_status"));
        } finally { probe.close(); }
        assertEquals(1, source.cleanup);
    }

    @Test public void closedProbeCannotOpenNewSensorConnections() {
        RateSource source = new RateSource();
        VehicleSensorProbe probe = rateReader(source);
        probe.close();
        assertFalse(probe.open(() -> true));
        assertEquals(0, source.threeCalls);
        assertEquals(0, source.twoCalls);
    }

    @Test public void rejectedThreeArgumentCallIsReportedWithoutASecondOverloadAttempt() throws Exception {
        RateSource source = new RateSource();
        source.reject = true;
        VehicleSensorProbe probe = rateReader(source);
        try {
            probe.open(() -> true);
            assertEquals(0, source.twoCalls);
            assertEquals("registration_rejected", probe.read(() -> true).getJSONArray("signals")
                    .getJSONObject(0).getString("subscription_status"));
        } finally { probe.close(); }
    }

    public interface AliasedSensor extends Sensor { int SENSOR_TYPE_CAR_SPEED_FROM_IPK = 11; }
    @Test public void aliasedSensorFieldsShareOneSubscriptionInsteadOfDoubleRegistration() throws Exception {
        Source source = new Source();
        DataConnectionTest.Factory.car = () -> source;
        VehicleSensorProbe probe = new VehicleSensorProbe(RuntimeEnvironment.getApplication(), name -> {
            if (VehicleSensorProbe.CAR.equals(name)) return DataConnectionTest.Factory.class;
            if (VehicleSensorProbe.ICAR.equals(name)) return DataConnectionTest.ICar.class;
            if (VehicleSensorProbe.SENSOR.equals(name)) return AliasedSensor.class;
            if (VehicleSensorProbe.LISTENER.equals(name)) return Listener.class;
            throw new ClassNotFoundException();
        });
        // Reflection invokes interface methods on an object implementing that interface.
        DataConnectionTest.Factory.car = () -> java.lang.reflect.Proxy.newProxyInstance(
                AliasedSensor.class.getClassLoader(), new Class<?>[] {AliasedSensor.class},
                (proxy, method, args) -> method.invoke(source, args));
        try {
            probe.open(() -> true);
            assertEquals(2, source.registrations);
            JSONObject report = probe.read(() -> true);
            assertEquals(11, report.getJSONArray("signals").getJSONObject(1).getInt("sensor_id"));
        } finally { probe.close(); }
        assertEquals(1, source.unregistrations);
    }

    @Before public void reset() { DataConnectionTest.Factory.error = null; }

    private VehicleSensorProbe reader(Source source) {
        DataConnectionTest.Factory.car = () -> source;
        return new VehicleSensorProbe(RuntimeEnvironment.getApplication(), name -> {
            if (VehicleSensorProbe.CAR.equals(name)) return DataConnectionTest.Factory.class;
            if (VehicleSensorProbe.ICAR.equals(name)) return DataConnectionTest.ICar.class;
            if (VehicleSensorProbe.SENSOR.equals(name)) return Sensor.class;
            if (VehicleSensorProbe.LISTENER.equals(name)) return Listener.class;
            throw new ClassNotFoundException();
        });
    }

    @Test public void publicSubscriptionsReceiveValuesWithoutClaimingVerifiedVehicleData() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = reader(source);
        try {
            assertTrue(probe.open(() -> true));
            JSONObject report = probe.read(() -> true);
            assertEquals(3, source.registrations);
            JSONObject rpm = report.getJSONArray("signals").getJSONObject(2);
            assertEquals("accepted_waiting_callback", rpm.getString("subscription_status"));
            assertEquals(850, rpm.getJSONObject("callback").getDouble("raw_value"), 0);
            assertFalse(report.getBoolean("source_freshness_verified"));
            assertFalse(report.getBoolean("used_for_instrument"));
        } finally { probe.close(); }
        assertEquals(1, source.unregistrations);
        probe.close();
        assertEquals(1, source.unregistrations);
    }
    @Test public void lowercaseActiveSupportEventRetainsCallbackAndInactiveClearsIt() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = reader(source);
        try {
            assertTrue(probe.open(() -> true));
            source.listener.onSensorSupportChanged(13, DataConnectionTest.Support.active);
            JSONObject active = probe.read(() -> true);
            assertEquals(850, active.getJSONArray("signals").getJSONObject(2)
                    .getJSONObject("callback").getDouble("raw_value"), 0);
            assertTrue(VehicleReferenceFrame.fromProbe(active, android.os.SystemClock.elapsedRealtime())
                    .hasRpm(android.os.SystemClock.elapsedRealtime()));
            source.listener.onSensorSupportChanged(13, DataConnectionTest.Support.inactive);
            JSONObject inactive = probe.read(() -> true);
            assertFalse(inactive.getJSONArray("signals").getJSONObject(2).has("callback"));
            assertFalse(VehicleReferenceFrame.fromProbe(inactive, android.os.SystemClock.elapsedRealtime())
                    .hasRpm(android.os.SystemClock.elapsedRealtime()));
        } finally { probe.close(); }
    }

    @Test public void stoppedOrExpiredCallbacksCannotReplacePreviouslyObservedValue() throws Exception {
        Source source = new Source();
        AtomicBoolean allowed = new AtomicBoolean(true);
        VehicleSensorProbe probe = reader(source);
        try {
            probe.open(allowed::get);
            source.listener.onSensorValueChanged(13, 900);
            allowed.set(false);
            source.listener.onSensorValueChanged(13, 1200);
            allowed.set(true);
            probe.stopAccepting();
            source.listener.onSensorValueChanged(13, 1500);
            assertEquals(900, probe.read(() -> true).getJSONArray("signals").getJSONObject(2)
                    .getJSONObject("callback").getDouble("raw_value"), 0);
        } finally { probe.close(); }
    }

    @Test public void permissionFailuresStillAttemptPublicListenerCleanup() throws Exception {
        Source source = new Source();
        source.deny = true;
        VehicleSensorProbe probe = reader(source);
        probe.open(() -> true);
        assertEquals("permission_denied", probe.read(() -> true).getJSONArray("signals")
                .getJSONObject(0).getString("subscription_status"));
        probe.close();
        assertEquals(1, source.unregistrations);
        assertEquals("unregister_returned", probe.cleanupStatus());
    }

    @Test public void rejectedRegistrationNeverCountsAsConfirmedConnection() throws Exception {
        Source source = new Source();
        source.reject = true;
        VehicleSensorProbe probe = reader(source);
        try {
            probe.open(() -> true);
            JSONObject report = probe.read(() -> true);
            assertEquals("registration_rejected", report.getJSONArray("signals")
                    .getJSONObject(0).getString("subscription_status"));
            assertFalse(report.getBoolean("vehicle_connection_verified"));
        } finally { probe.close(); }
    }

    @Test public void cancellationDuringRegistrationCanBeCleanedWithoutFurtherSubscriptions() {
        Source source = new Source();
        AtomicBoolean allowed = new AtomicBoolean(true);
        source.allowed = allowed;
        VehicleSensorProbe probe = reader(source);
        probe.open(allowed::get);
        probe.close();
        assertEquals(1, source.registrations);
        assertEquals(1, source.unregistrations);
    }

    @Test public void invalidCallbackAndUnknownSensorDoNotProduceVehicleNumbers() throws Exception {
        Source source = new Source();
        VehicleSensorProbe probe = reader(source);
        try {
            probe.open(() -> true);
            source.listener.onSensorValueChanged(9999, 123);
            source.listener.onSensorValueChanged(13, Float.NaN);
            JSONObject rpm = probe.read(() -> true).getJSONArray("signals").getJSONObject(2).getJSONObject("callback");
            assertEquals("invalid_callback_value", rpm.getString("status"));
            assertTrue(rpm.isNull("raw_value"));
            assertEquals(2, rpm.getInt("count"));
        } finally { probe.close(); }
    }
}
