package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ParkedReferenceSessionTest {
    @Before public void reset() { DataConnectionTest.Factory.error = null; }
    private VehicleSensorProbe probe(VehicleSubscriptionTest.Source source) {
        DataConnectionTest.Factory.car = () -> source;
        return new VehicleSensorProbe(RuntimeEnvironment.getApplication(), name -> {
            if (VehicleSensorProbe.CAR.equals(name)) return DataConnectionTest.Factory.class;
            if (VehicleSensorProbe.ICAR.equals(name)) return DataConnectionTest.ICar.class;
            if (VehicleSensorProbe.SENSOR.equals(name)) return VehicleSubscriptionTest.Sensor.class;
            if (VehicleSensorProbe.LISTENER.equals(name)) return VehicleSubscriptionTest.Listener.class;
            throw new ClassNotFoundException();
        });
    }
    private void await(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(10);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue(condition.getAsBoolean());
    }
    @Test public void subscribedCallbacksReachThemeAndStopPreventsQueuedOrLateUpdates() throws Exception {
        VehicleSubscriptionTest.Source source = new VehicleSubscriptionTest.Source();
        StudyView view = new StudyView(RuntimeEnvironment.getApplication());
        view.setParkedPreview();
        int[] updates = {0};
        ParkedReferenceSession session = new ParkedReferenceSession(RuntimeEnvironment.getApplication(),
                SystemClock.elapsedRealtime() + 15_000, (vehicle, light, route, sensors, navigation) -> {
                    updates[0]++;
                    view.setVehicleReference(vehicle);
                    view.setTrafficCountdown(light);
                    view.setNavigationRoute(route);
                }, probe(source));
        try {
            session.start();
            await(() -> view.vehicleReference().hasRpm(SystemClock.elapsedRealtime()));
            assertEquals(850, view.vehicleReference().rpm.value, 0);
            assertEquals(TrafficLightCountdown.Mode.WAITING, view.trafficCountdown().mode);
            session.close();
            int stoppedUpdates = updates[0];
            source.listener.onSensorValueChanged(13, 1400);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
            assertEquals(stoppedUpdates, updates[0]);
            await(() -> source.unregistrations == 1);
            view.setVehicleReference(VehicleReferenceFrame.empty());
            assertFalse(view.vehicleReference().hasRpm(SystemClock.elapsedRealtime()));
        } finally { session.close(); view.dispose(); }
    }
    @Test public void permissionRejectedCallbacksAndCachedValuesCannotReachTheme() throws Exception {
        VehicleSubscriptionTest.Source source = new VehicleSubscriptionTest.Source();
        source.reject = true;
        boolean[] observed = {false};
        VehicleReferenceFrame[] frame = {VehicleReferenceFrame.empty()};
        ParkedReferenceSession session = new ParkedReferenceSession(RuntimeEnvironment.getApplication(),
                SystemClock.elapsedRealtime() + 15_000, (vehicle, light, route, sensors, navigation) -> {
                    frame[0] = vehicle;
                    if (sensors.optBoolean("sensor_manager_created")) observed[0] = true;
                }, probe(source));
        try {
            session.start();
            await(() -> observed[0]);
            assertFalse(frame[0].hasSpeed(SystemClock.elapsedRealtime()));
            assertFalse(frame[0].hasRpm(SystemClock.elapsedRealtime()));
        } finally { session.close(); }
    }
    @Test public void expiredOrClosedSessionsCannotStartOrRestoreConnections() {
        VehicleSubscriptionTest.Source source = new VehicleSubscriptionTest.Source();
        ParkedReferenceSession session = new ParkedReferenceSession(RuntimeEnvironment.getApplication(),
                SystemClock.elapsedRealtime(), (vehicle, light, route, sensors, navigation) -> fail(),
                probe(source));
        session.start();
        session.close();
        session.start();
        assertEquals(0, source.registrations);
    }
    @Test public void lateVehicleManagerRecoversOnlyWhileParkedWindowIsOpen() throws Exception {
        VehicleSubscriptionTest.Source source = new VehicleSubscriptionTest.Source();
        VehicleSensorProbe probe = probe(source);
        DataConnectionTest.Factory.car = null;
        VehicleReferenceFrame[] last = {VehicleReferenceFrame.empty()};
        org.json.JSONObject[] report = {new org.json.JSONObject()};
        ParkedReferenceSession session = new ParkedReferenceSession(RuntimeEnvironment.getApplication(),
                SystemClock.elapsedRealtime() + 15_000, (vehicle, light, route, sensors, nav) -> {
                    last[0] = vehicle; report[0] = sensors;
                }, probe);
        try {
            session.start();
            await(() -> "null_car".equals(report[0].optString("failure")));
            DataConnectionTest.Factory.car = () -> source;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
            await(() -> last[0].hasRpm(SystemClock.elapsedRealtime()));
            assertEquals(2, report[0].getJSONObject("connection").getJSONObject("recovery").getInt("attempts"));
        } finally { session.close(); }
    }
    @Test public void deadlineClosesVehicleListenerWithoutRequiringAnotherUiCallback() throws Exception {
        VehicleSubscriptionTest.Source source = new VehicleSubscriptionTest.Source();
        ParkedReferenceSession session = new ParkedReferenceSession(RuntimeEnvironment.getApplication(),
                SystemClock.elapsedRealtime() + 900, (vehicle, light, route, sensors, nav) -> {}, probe(source));
        try {
            session.start();
            await(() -> source.registrations > 0);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
            await(() -> source.unregistrations == 1);
            session.start();
            assertEquals(1, source.unregistrations);
        } finally { session.close(); }
    }
    @Test public void authenticatedGuidePassesThroughParkedSessionToThemeAndStopsOnClose() throws Exception {
        NavigationBridgeTest.Service service = new NavigationBridgeTest.Service();
        NavigationBridgeTest.Fixture context = new NavigationBridgeTest.Fixture(service);
        new NavigationBridgeTest().resolve(context);
        StudyView view = new StudyView(context);
        view.setParkedPreview();
        int[] updates = {0};
        ParkedReferenceSession session = new ParkedReferenceSession(context, SystemClock.elapsedRealtime() + 15_000,
                new ParkedReferenceSession.Listener() {
                    @Override public void guidanceChanged(NavigationGuidance value) {
                        updates[0]++; view.setNavigationGuidance(value);
                    }
                    @Override public void changed(VehicleReferenceFrame vehicle, TrafficLightCountdown light,
                            NavigationRoute route, org.json.JSONObject sensors, org.json.JSONObject nav) {}
                }, probe(new VehicleSubscriptionTest.Source()));
        try {
            session.start();
            await(() -> service.callback != null);
            service.callback.received("{\"protocolId\":30407,\"data\":{\"icon\":3,\"segRemainDis\":120}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(NavigationGuidance.Turn.RIGHT, view.navigationGuidance().turn);
            assertEquals(120, view.navigationGuidance().distanceMeters);
            session.close();
            int stopped = updates[0];
            service.callback.received("{\"protocolId\":30407,\"data\":{\"icon\":2,\"segRemainDis\":50}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(stopped, updates[0]);
        } finally { session.close(); view.dispose(); }
    }
}
