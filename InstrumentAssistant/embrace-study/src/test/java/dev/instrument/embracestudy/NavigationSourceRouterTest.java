package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.IBinder;
import android.os.Looper;
import com.autonavi.amapauto.aidl.IJsonProtocolInterface;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * The router binds both map packages that export the public JSON protocol service (Amap auto 9.5
 * under com.autonavi.amapauto and the factory com.geely.map) and merges their reports, so the
 * traffic-light link works whichever map is navigating.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NavigationSourceRouterTest {
    static final class Service extends IJsonProtocolInterface.Stub {
        volatile IJsonProtocolReceiveInterface callback;
        volatile String client;
        volatile int registrations, unregistrations, requests;
        @Override public void request(String client, String json) { requests++; }
        @Override public void registerReceive(String client, IJsonProtocolReceiveInterface callback) {
            registrations++;
            this.client = client;
            this.callback = callback;
        }
        @Override public void unregisterCallback(String client, IJsonProtocolReceiveInterface callback) {
            unregistrations++;
        }
    }

    static final class Fixture extends ContextWrapper {
        final Map<ComponentName, IBinder> binders = new LinkedHashMap<>();
        final Map<ComponentName, ServiceConnection> connections = new LinkedHashMap<>();
        final Map<ComponentName, Integer> binds = new LinkedHashMap<>();
        Fixture(IBinder amap, IBinder map) {
            this(amap, null, map);
        }
        Fixture(IBinder amap, IBinder lite, IBinder map) {
            super(RuntimeEnvironment.getApplication());
            if (amap != null) binders.put(NavigationJsonBridge.AMAP_SERVICE, amap);
            if (lite != null) binders.put(NavigationJsonBridge.AMAP_LITE_SERVICE, lite);
            if (map != null) binders.put(NavigationJsonBridge.SERVICE, map);
        }
        @Override public Context getApplicationContext() { return this; }
        @Override public boolean bindService(Intent intent, ServiceConnection connection, int flags) {
            ComponentName component = intent.getComponent();
            IBinder binder = binders.get(component);
            if (binder == null) return false;
            binds.merge(component, 1, Integer::sum);
            connections.put(component, connection);
            connection.onServiceConnected(component, binder);
            return true;
        }
        @Override public void unbindService(ServiceConnection connection) {
            connections.values().remove(connection);
        }
    }

    private static void resolve(Fixture fixture, ComponentName component) {
        ApplicationInfo app = new ApplicationInfo();
        app.enabled = true;
        app.uid = Binder.getCallingUid();
        app.packageName = component.getPackageName();
        ServiceInfo service = new ServiceInfo();
        service.packageName = component.getPackageName();
        service.name = component.getClassName();
        service.exported = service.enabled = true;
        service.applicationInfo = app;
        ResolveInfo resolved = new ResolveInfo();
        resolved.serviceInfo = service;
        Shadows.shadowOf(fixture.getPackageManager()).addResolveInfoForIntent(
                new Intent(NavigationJsonBridge.ACTION).setComponent(component), resolved);
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(10);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue("Asynchronous router did not finish", condition.getAsBoolean());
    }

    private static String light(int status, int dir, int red, int green) {
        return "{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":" + status
                + ",\"dir\":" + dir + ",\"redLightCountDownSeconds\":" + red
                + ",\"greenLightLastSecond\":" + green + "}}";
    }

    /**
     * 80194 cruise lights arrive far more often than 30407 turn guidance. The router must not
     * replace the last decoded junction with waiting() on every light emit, otherwise the display's
     * bounded 30s junction hold is wiped within five seconds and the driver sees no junction info.
     */
    @Test public void heldJunctionSurvivesCruiseLightEmitsUntilNavigationEnds() throws Exception {
        Service amap = new Service(), map = new Service();
        Fixture fixture = new Fixture(amap, map);
        resolve(fixture, NavigationJsonBridge.AMAP_SERVICE);
        resolve(fixture, NavigationJsonBridge.SERVICE);
        NavigationGuidance[] guidance = {NavigationGuidance.waiting()};
        NavigationSourceRouter router = new NavigationSourceRouter(fixture,
                new NavigationJsonBridge.Listener() {
                    @Override public void changed(TrafficLightCountdown light, NavigationRoute route,
                            JSONObject report) { }
                    @Override public void guidanceChanged(NavigationGuidance value) { guidance[0] = value; }
                });
        try {
            router.connect();
            await(() -> amap.registrations == 1 && map.registrations == 1);
            amap.callback.received("{\"protocolId\":30407,\"data\":{\"newIcon\":3,"
                    + "\"segRemainDistance\":386,\"nextRoadName\":\"文一西路\"}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(NavigationGuidance.Turn.RIGHT, guidance[0].turn);

            // Well past 30407's 5s visibility, but within the display's bounded junction hold.
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(6000));
            amap.callback.received("{\"protocolId\":80194,\"data\":{\"cruiseTrafficLights\":["
                    + "{\"trafficLightStatus\":2,\"dir\":1,\"redLightCountDownSeconds\":24}]}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("a light emit must not blank the held junction",
                    NavigationGuidance.Turn.RIGHT, guidance[0].turn);
            assertEquals(386, guidance[0].distanceMeters);
            assertEquals("文一西路", guidance[0].nextRoad);

            amap.callback.received("{\"protocolId\":30200,\"data\":{\"autoStatus\":9}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("explicit navigation end must release the held junction",
                    -1, guidance[0].receivedAt);
        } finally { router.close(); }
        await(() -> amap.unregistrations == 1 && map.unregistrations == 1);
    }

    @Test public void bindsBothMapPackagesAndRoutesEitherSource() throws Exception {
        Service amap = new Service(), map = new Service();
        Fixture fixture = new Fixture(amap, map);
        resolve(fixture, NavigationJsonBridge.AMAP_SERVICE);
        resolve(fixture, NavigationJsonBridge.SERVICE);
        TrafficLightCountdown[] latest = {TrafficLightCountdown.waiting()};
        NavigationGuidance[] guidance = {NavigationGuidance.waiting()};
        NavigationSourceRouter router = new NavigationSourceRouter(fixture,
                new NavigationJsonBridge.Listener() {
                    @Override public void changed(TrafficLightCountdown light, NavigationRoute route,
                            JSONObject report) { latest[0] = light; }
                    @Override public void guidanceChanged(NavigationGuidance value) { guidance[0] = value; }
                });
        try {
            router.connect();
            await(() -> amap.registrations == 1 && map.registrations == 1
                    && "registered_waiting_data".equals(router.evidence().optString("stage")));
            assertEquals(1, fixture.binds.get(NavigationJsonBridge.AMAP_SERVICE).intValue());
            assertEquals(1, fixture.binds.get(NavigationJsonBridge.SERVICE).intValue());
            JSONObject evidence = router.evidence();
            assertTrue(evidence.getBoolean("multi_source_binding"));
            assertEquals(3, evidence.getJSONArray("sources").length());
            assertEquals("com.autonavi.amapauto", evidence.getJSONArray("source_packages").getString(0));
            assertEquals("com.autonavi.amapautolite", evidence.getJSONArray("source_packages").getString(1));
            assertEquals("com.geely.map", evidence.getJSONArray("source_packages").getString(2));
            assertEquals("registered_waiting_data", evidence.getString("stage"));

            // Factory map reports first; published Amap reports later -> newest live light wins.
            map.callback.received(light(2, 2, 20, -1));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
            assertEquals(20, latest[0].read(android.os.SystemClock.uptimeMillis()).seconds);

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50));
            amap.callback.received(light(5, 1, -1, 15));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
            assertEquals(TrafficLightCountdown.Phase.GREEN, latest[0].reportedPhase);
            assertEquals(1, latest[0].direction);

            // Turn guidance from the Amap map reaches the listener too.
            amap.callback.received("{\"protocolId\":30407,\"data\":{\"newIcon\":3,\"segRemainDis\":120}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(NavigationGuidance.Turn.RIGHT, guidance[0].turn);
            assertEquals(120, guidance[0].distanceMeters);

            JSONObject report = router.evidence();
            assertEquals(3, report.getInt("messages"));
            assertEquals(2, report.getInt("valid_light_updates"));
            assertEquals(1, report.getInt("valid_guidance_updates"));
        } finally { router.close(); }
        await(() -> amap.unregistrations == 1 && map.unregistrations == 1);
    }

    @Test public void waitingReportFromOneMapNeverClearsTheOthersLiveLight() throws Exception {
        Service amap = new Service(), map = new Service();
        Fixture fixture = new Fixture(amap, map);
        resolve(fixture, NavigationJsonBridge.AMAP_SERVICE);
        resolve(fixture, NavigationJsonBridge.SERVICE);
        TrafficLightCountdown[] latest = {TrafficLightCountdown.waiting()};
        NavigationSourceRouter router = new NavigationSourceRouter(fixture, (light, route, report) ->
                latest[0] = light);
        try {
            router.connect();
            await(() -> amap.registrations == 1 && map.registrations == 1);
            map.callback.received(light(2, 2, 18, -1));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
            // Amap reports a waiting/cleared state; the factory map's live light must survive.
            amap.callback.received(light(7, 2, -1, -1));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
            assertEquals(TrafficLightCountdown.Phase.RED, latest[0].reportedPhase);
        } finally { router.close(); }
    }

    /** Cruise mode: only 80194 arrives, with no route or turn guidance, and still lights up. */
    @Test public void cruiseGroupFromThePublishedAmapEmitsLightWithoutGuidance() throws Exception {
        Service amap = new Service(), map = new Service();
        Fixture fixture = new Fixture(amap, map);
        resolve(fixture, NavigationJsonBridge.AMAP_SERVICE);
        resolve(fixture, NavigationJsonBridge.SERVICE);
        TrafficLightCountdown[] latest = {TrafficLightCountdown.waiting()};
        boolean[] guidanceSeen = {false};
        NavigationSourceRouter router = new NavigationSourceRouter(fixture,
                new NavigationJsonBridge.Listener() {
                    @Override public void changed(TrafficLightCountdown light, NavigationRoute route,
                            JSONObject report) { latest[0] = light; }
                    @Override public void guidanceChanged(NavigationGuidance value) {
                        if (value.visible(android.os.SystemClock.uptimeMillis())) guidanceSeen[0] = true;
                    }
                });
        try {
            router.connect();
            await(() -> amap.registrations == 1 && map.registrations == 1);
            amap.callback.received("{\"protocolId\":80194,\"data\":{\"cruiseTrafficLights\":["
                    + "{\"trafficLightStatus\":2,\"dir\":1,\"redLightCountDownSeconds\":24},"
                    + "{\"trafficLightStatus\":5,\"dir\":3,\"greenLightLastSecond\":11}]}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
            assertEquals(2, latest[0].slots.size());
            assertEquals(TrafficLightCountdown.Phase.RED, latest[0].slots.get(0).phase);
            assertEquals(TrafficLightCountdown.Phase.GREEN, latest[0].slots.get(1).phase);
            assertFalse("cruise light must not depend on turn guidance", guidanceSeen[0]);
            JSONObject report = router.evidence();
            assertEquals(1, report.getInt("light_protocol_80194_messages"));
            assertEquals(0, report.getInt("light_protocol_80189_messages"));
            assertEquals(1, report.getInt("valid_light_updates"));
            assertEquals(0, report.getInt("valid_guidance_updates"));
            assertEquals("com.autonavi.amapauto",
                    report.getJSONArray("sources").getJSONObject(0).getString("service_package"));
        } finally { router.close(); }
    }

    /** Bench devices run Amap lite (com.autonavi.amapautolite); its cruise lights must still route. */
    @Test public void amapLiteSourceRoutesItsCruiseLights() throws Exception {
        Service lite = new Service();
        Fixture fixture = new Fixture(null, lite, null);
        resolve(fixture, NavigationJsonBridge.AMAP_LITE_SERVICE);
        TrafficLightCountdown[] latest = {TrafficLightCountdown.waiting()};
        NavigationSourceRouter router = new NavigationSourceRouter(fixture, (light, route, report) ->
                latest[0] = light);
        try {
            router.connect();
            await(() -> lite.registrations == 1);
            assertEquals(1, fixture.binds.get(NavigationJsonBridge.AMAP_LITE_SERVICE).intValue());
            lite.callback.received("{\"protocolId\":80194,\"data\":{\"cruiseTrafficLights\":["
                    + "{\"trafficLightStatus\":2,\"dir\":1,\"redLightCountDownSeconds\":22},"
                    + "{\"trafficLightStatus\":5,\"dir\":3,\"greenLightLastSecond\":9}]}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
            assertEquals(2, latest[0].slots.size());
            assertEquals(1, latest[0].slots.get(0).direction);
            assertEquals(3, latest[0].slots.get(1).direction);
            JSONObject report = router.evidence();
            assertEquals("com.autonavi.amapautolite", report.getString("service_package"));
            assertEquals(1, report.getInt("light_protocol_80194_messages"));
        } finally { router.close(); }
    }

    @Test public void onlyTheInstalledMapIsBoundWhenTheOtherIsMissing() throws Exception {
        Service map = new Service();
        Fixture fixture = new Fixture(null, map);
        resolve(fixture, NavigationJsonBridge.SERVICE);
        NavigationSourceRouter router = new NavigationSourceRouter(fixture, (light, route, report) -> {});
        try {
            router.connect();
            // Registration completes before the bridge publishes its waiting-data stage; the
            // aggregated evidence must have picked the registered source as the base report.
            await(() -> map.registrations == 1
                    && "registered_waiting_data".equals(router.evidence().optString("stage")));
            assertFalse(fixture.binds.containsKey(NavigationJsonBridge.AMAP_SERVICE));
            assertEquals(1, fixture.binds.get(NavigationJsonBridge.SERVICE).intValue());
            JSONObject evidence = router.evidence();
            assertEquals("registered_waiting_data", evidence.getString("stage"));
            assertEquals("com.geely.map", evidence.getString("service_package"));
            JSONObject amap = evidence.getJSONArray("sources").getJSONObject(0);
            assertEquals("com.autonavi.amapauto", amap.getString("service_package"));
            assertEquals("service_missing", amap.getString("last_failure"));
        } finally { router.close(); }
    }
}
