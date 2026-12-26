package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.IBinder;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Synthetic ECarXCar fakes. These are local test doubles, never the real OEM classes.
 * They verify the read-only public path, failure degradation, cleanup and evidence boundaries.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class CarSignalProbeTest {

    public interface ICar {}
    public static final class Stub {
        public static ICar asInterface(IBinder binder) { return new ICar() {}; }
    }
    public interface Value {
        int getPropertyId();
        Number getValue();
    }
    public static final class FakeValue implements Value {
        final int id; final Number raw;
        FakeValue(int id, Number raw) { this.id = id; this.raw = raw; }
        public int getPropertyId() { return id; }
        public Number getValue() { return raw; }
    }
    public interface EventCallback {
        void onChangeEvent(Value value);
    }
    public static final class SignalFilter {
        public static SignalFilter newInstance() { return new SignalFilter(); }
    }
    public static final class Manager {
        public static int SignalId_VehSpdIndcdVehSpdIndcd = 101;
        public static int SignalId_SIVehSpdIndcd = 102;
        public static int SignalId_EngSpdDispd = 201;
        public static int SignalId_EngNSafeEngN = 202;
        public static int SignalId_GearLvrIndcn = 301;
        public static int SignalId_PtGearAct = 302;
        static EventCallback registered;
        static boolean accept = true;
        static boolean deny;
        static int unregistrations;
        public boolean registerCallback(EventCallback cb, SignalFilter filter) {
            if (deny) throw new SecurityException("denied");
            if (!accept) return false;
            registered = cb;
            return true;
        }
        public void unregisterCallback(EventCallback cb) { unregistrations++; registered = null; }
    }
    public static final class Car {
        final Manager manager;
        boolean disconnected;
        Car(Manager manager) { this.manager = manager; }
        public Object getCarManager(String name) {
            return "car_signal".equals(name) ? manager : null;
        }
        public void disconnect() { disconnected = true; }
    }
    public static final class ECarXCar {
        static Car car;
        static ServiceConnection connection;
        static boolean createFails;
        public static Car createCar(Context context, ServiceConnection conn) {
            connection = conn;
            if (createFails) throw new IllegalStateException("create failed");
            return null; // wait for ServiceConnection callback on the public path
        }
        public static Car createCar(Context context, ICar iCar) { return car; }
    }

    private static CarSignalProbe.ApiClasses fakes() {
        return name -> {
            if (CarSignalProbe.ECARX_CAR.equals(name)) return ECarXCar.class;
            if (CarSignalProbe.IECARX_CAR.equals(name)) return ICar.class;
            if (CarSignalProbe.STUB.equals(name)) return Stub.class;
            if (CarSignalProbe.MANAGER.equals(name)) return Manager.class;
            if (CarSignalProbe.CALLBACK.equals(name)) return EventCallback.class;
            if (CarSignalProbe.FILTER.equals(name)) return SignalFilter.class;
            if (CarSignalProbe.VALUE.equals(name)) return Value.class;
            throw new ClassNotFoundException(name);
        };
    }

    private static void reset() {
        ECarXCar.car = null; ECarXCar.connection = null; ECarXCar.createFails = false;
        Manager.registered = null; Manager.accept = true; Manager.deny = false; Manager.unregistrations = 0;
    }

    private static void connect(CarSignalProbe probe, Manager manager, Car car) {
        ECarXCar.car = car;
        ECarXCar.connection.onServiceConnected(new ComponentName("pkg", "svc"), new Binder());
    }

    @Test public void publicPathConnectsRegistersReceivesAndStaysUnverified() throws Exception {
        reset();
        Manager manager = new Manager();
        Car car = new Car(manager);
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(), fakes());
        try {
            assertTrue(probe.open(() -> true));
            connect(probe, manager, car);
            JSONObject ev = probe.evidence();
            assertTrue(ev.getBoolean("service_connected"));
            assertTrue(ev.getBoolean("manager_ready"));
            assertTrue(ev.getBoolean("callback_registered"));
            assertTrue(ev.getBoolean("accepting"));
            assertEquals("receiving_read_only", ev.getString("stage"));
            assertFalse(ev.getBoolean("hidden_binder_lookup"));
            assertFalse(ev.getBoolean("identity_or_signature_borrowed"));
            assertFalse(ev.getBoolean("vehicle_writes_attempted"));
            assertFalse(ev.getBoolean("mode_switches_attempted"));
            assertFalse(ev.getBoolean("used_for_instrument"));
            assertFalse(ev.getBoolean("vehicle_connection_verified"));

            Manager.registered.onChangeEvent(new FakeValue(101, 13.5f));
            JSONObject out = probe.evidence();
            assertEquals(1, out.getInt("callbacks_received"));
            JSONObject signal = out.getJSONArray("signals").getJSONObject(0);
            assertEquals(101, signal.getInt("property_id"));
            assertEquals(13.5, signal.getDouble("raw_value"), 0.001);
            assertEquals("callback_received_unverified", signal.getString("status"));
            assertFalse(signal.getBoolean("source_freshness_verified"));
            assertFalse(signal.getBoolean("unit_verified"));
            assertEquals(4, out.getJSONArray("signal_id_slots").length());
        } finally { probe.close(); }
        assertEquals(1, Manager.unregistrations);
        assertTrue(car.disconnected);
        assertFalse(probe.evidence().getBoolean("accepting"));
    }

    @Test public void unknownPropertyIdIsIgnoredNotStored() throws Exception {
        reset();
        Manager manager = new Manager();
        Car car = new Car(manager);
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(), fakes());
        try {
            assertTrue(probe.open(() -> true));
            connect(probe, manager, car);
            Manager.registered.onChangeEvent(new FakeValue(999, 42f));
            JSONObject out = probe.evidence();
            assertEquals(0, out.getInt("callbacks_received"));
            assertEquals(1, out.getInt("callbacks_ignored"));
            assertEquals(0, out.getJSONArray("signals").length());
        } finally { probe.close(); }
    }

    @Test public void registrationRejectionDegradesWithoutBypass() throws Exception {
        reset();
        Manager manager = new Manager();
        Manager.accept = false;
        Car car = new Car(manager);
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(), fakes());
        try {
            assertTrue(probe.open(() -> true));
            connect(probe, manager, car);
            JSONObject out = probe.evidence();
            assertEquals("registration_rejected", out.getString("stage"));
            assertFalse(out.getBoolean("callback_registered"));
            assertFalse(out.getBoolean("accepting"));
            assertFalse(out.getBoolean("vehicle_connection_verified"));
            // A denial must not trigger a second overload or a hidden path.
            assertNull(Manager.registered);
        } finally { probe.close(); }
    }

    @Test public void permissionDeniedIsRecordedAsFailureNotSuccess() throws Exception {
        reset();
        Manager manager = new Manager();
        Manager.deny = true;
        Car car = new Car(manager);
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(), fakes());
        try {
            assertTrue(probe.open(() -> true));
            connect(probe, manager, car);
            JSONObject out = probe.evidence();
            assertEquals("permission_denied", out.getString("failure"));
            assertFalse(out.getBoolean("accepting"));
            assertFalse(out.getBoolean("vehicle_connection_verified"));
        } finally { probe.close(); }
    }

    @Test public void missingOemClassFailsClosed() throws Exception {
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(),
                name -> { throw new ClassNotFoundException(name); });
        try {
            assertFalse(probe.open(() -> true));
            JSONObject out = probe.evidence();
            assertEquals("api_not_visible", out.getString("failure"));
            assertFalse(out.getBoolean("accepting"));
            assertFalse(out.getBoolean("manager_ready"));
            assertEquals(0, out.getJSONArray("signals").length());
            assertFalse(out.getBoolean("vehicle_connection_verified"));
        } finally { probe.close(); }
    }

    @Test public void createFailureNeverTouchesVehicle() throws Exception {
        reset();
        ECarXCar.createFails = true;
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(), fakes());
        try {
            assertFalse(probe.open(() -> true));
            JSONObject out = probe.evidence();
            assertFalse(out.getBoolean("service_connected"));
            assertFalse(out.getBoolean("vehicle_writes_attempted"));
            assertFalse(out.getBoolean("vehicle_connection_verified"));
        } finally { probe.close(); }
    }

    @Test public void closedProbeCannotReopen() throws Exception {
        reset();
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(), fakes());
        probe.close();
        assertFalse(probe.open(() -> true));
        assertEquals("stopped", probe.evidence().getString("stage"));
        assertNull(ECarXCar.connection);
    }

    @Test public void stopAcceptingBlocksLateCallbacks() throws Exception {
        reset();
        Manager manager = new Manager();
        Car car = new Car(manager);
        CarSignalProbe probe = new CarSignalProbe(RuntimeEnvironment.getApplication(), fakes());
        assertTrue(probe.open(() -> true));
        connect(probe, manager, car);
        probe.stopAccepting();
        // Late callback into the retained proxy must not be accepted as fresh data.
        if (Manager.registered != null) Manager.registered.onChangeEvent(new FakeValue(101, 88f));
        assertEquals(0, probe.evidence().getInt("callbacks_received"));
    }
}
