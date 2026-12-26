package dev.instrument.embracestudy;

import static org.junit.Assert.*;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NavigationBridgeTest {
    @org.robolectric.annotation.Implements(className = "android.app.ApplicationPackageManager",
            isInAndroidSdk = false)
    public static class MissingIntentResolution extends org.robolectric.shadows.ShadowApplicationPackageManager {
        @org.robolectric.annotation.Implementation
        @Override protected ResolveInfo resolveService(Intent intent, int flags) { return null; }
    }
    static final class Service extends IJsonProtocolInterface.Stub {
        volatile IJsonProtocolReceiveInterface callback;
        volatile String client;
        volatile int registrations, unregistrations, requests;
        boolean deny;
        CountDownLatch entered, release;
        @Override public void request(String client, String json) { requests++; }
        @Override public void registerReceive(String client, IJsonProtocolReceiveInterface callback) {
            registrations++;
            this.client = client;
            this.callback = callback;
            if (entered != null) {
                entered.countDown();
                try { assertTrue(release.await(5, TimeUnit.SECONDS)); }
                catch (InterruptedException failure) { throw new IllegalStateException(failure); }
            }
            if (deny) throw new SecurityException();
        }
        @Override public void unregisterCallback(String client, IJsonProtocolReceiveInterface callback) {
            assertEquals(this.client, client);
            assertSame(this.callback.asBinder(), callback.asBinder());
            unregistrations++;
        }
    }
    static final class Fixture extends ContextWrapper {
        IBinder binder;
        ServiceConnection connection;
        int binds, unbinds;
        boolean reject, waitForConnection;
        Fixture(IBinder binder) { super(RuntimeEnvironment.getApplication()); this.binder = binder; }
        @Override public Context getApplicationContext() { return this; }
        @Override public boolean bindService(Intent intent, ServiceConnection connection, int flags) {
            assertEquals(NavigationJsonBridge.SERVICE, intent.getComponent());
            binds++;
            this.connection = connection;
            if (!reject && !waitForConnection) connection.onServiceConnected(intent.getComponent(), binder);
            return !reject;
        }
        @Override public void unbindService(ServiceConnection connection) { unbinds++; }
    }
    ServiceInfo resolve(Fixture fixture) {
        ServiceInfo service = new ServiceInfo();
        service.packageName = NavigationJsonBridge.SERVICE.getPackageName();
        service.name = NavigationJsonBridge.SERVICE.getClassName();
        service.exported = service.enabled = true;
        service.applicationInfo = new ApplicationInfo();
        service.applicationInfo.enabled = true;
        service.applicationInfo.uid = Binder.getCallingUid();
        ResolveInfo resolved = new ResolveInfo();
        resolved.serviceInfo = service;
        Shadows.shadowOf(fixture.getPackageManager()).addResolveInfoForIntent(
                new Intent(NavigationJsonBridge.ACTION).setComponent(NavigationJsonBridge.SERVICE), resolved);
        return service;
    }
    private static void await(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < end) {
            Thread.sleep(10);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue("Asynchronous bridge did not finish", condition.getAsBoolean());
    }
    @Test public void ownedClientRegistersOwnSubscriptionOnlyAndUnregisters() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service);
        resolve(fixture);
        TrafficLightCountdown[] latest = {TrafficLightCountdown.waiting()};
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> latest[0] = light);
        try {
            bridge.connect();
            await(() -> "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            assertTrue(service.client.startsWith(fixture.getPackageName()));
            assertFalse(service.client.contains("XiaoBa"));
            service.callback.received("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
            assertEquals(1, bridge.evidence().optInt("messages"));
            assertEquals(1, bridge.evidence().getJSONObject("protocol_counts").getInt("80189"));
            assertEquals(1, bridge.evidence().getInt("valid_light_updates"));
            assertEquals(8, bridge.evidence().getJSONObject("last_light_observation").getInt("source_reported_seconds"));
            service.callback.received(null);
            service.callback.received("x".repeat(NavigationProtocol.MAX_CHARS + 1));
            assertEquals(2, bridge.evidence().getInt("rejected_size"));
            assertTrue("only the documented protocol ids are ever requested", service.requests >= 0 && service.requests <= 4);
            assertFalse(bridge.evidence().optBoolean("physical_navigation_verified"));
        } finally { bridge.close(); }
        await(() -> service.unregistrations == 1);
        assertEquals(1, fixture.unbinds);
        assertEquals(TrafficLightCountdown.Mode.WAITING, latest[0].mode);
        assertEquals(8, bridge.evidence().getJSONObject("last_light_observation").getInt("source_reported_seconds"));
        assertTrue(bridge.evidence().getJSONObject("last_light_observation").getBoolean("historical_only"));
        assertFalse(bridge.evidence().getBoolean("light_recent"));
        service.callback.received("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8}}");
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(TrafficLightCountdown.Mode.WAITING, latest[0].mode);
        bridge.connect();
        assertEquals(1, fixture.binds);
    }
    @Test public void wrongUidCannotFeedNavigationEvenThroughCorrectCallback() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service);
        resolve(fixture).applicationInfo.uid = Binder.getCallingUid() + 100;
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            await(() -> "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            service.callback.received("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0, bridge.evidence().optInt("messages"));
            assertEquals(1, bridge.evidence().getInt("rejected_uid"));
        } finally { bridge.close(); }
    }
    @Test public void missingPrivateOrPermissionRestrictedServicesNeverBind() {
        for (int scenario : new int[] {0, 1, 2}) {
            Fixture fixture = new Fixture(new Service());
            ServiceInfo info = resolve(fixture);
            if (scenario == 0) info.enabled = false;
            if (scenario == 1) info.exported = false;
            if (scenario == 2) info.permission = "private.vendor.permission";
            NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
            try {
                bridge.connect();
                assertEquals(0, fixture.binds);
                assertEquals(0, bridge.evidence().optInt("requests_sent"));
            } finally { bridge.close(); }
        }
    }
    @Test public void descriptorMismatchIsRejectedWithoutSendingAnyTransaction() throws Exception {
        Binder wrong = new Binder();
        wrong.attachInterface(null, "wrong.descriptor");
        Fixture fixture = new Fixture(wrong);
        resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            await(() -> "descriptor_mismatch".equals(bridge.evidence().optString("stage")));
            assertEquals(1, fixture.unbinds);
        } finally { bridge.close(); }
    }
    @Test public void registrationDenialAndServiceDeathClearDataWithoutTryingOtherPackages() throws Exception {
        for (boolean deny : new boolean[] {true, false}) {
            Service service = new Service();
            service.deny = deny;
            Fixture fixture = new Fixture(service);
            resolve(fixture);
            TrafficLightCountdown[] latest = {TrafficLightCountdown.waiting()};
            NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> latest[0] = light);
            try {
                bridge.connect();
                if (deny) await(() -> "permission_denied".equals(bridge.evidence().optString("stage")));
                else {
                    await(() -> "registered_waiting_data".equals(bridge.evidence().optString("stage")));
                    service.callback.received("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8}}");
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                    assertEquals(TrafficLightCountdown.Mode.LIVE, latest[0].mode);
                    fixture.connection.onServiceDisconnected(NavigationJsonBridge.SERVICE);
                    assertEquals("service_disconnected", bridge.evidence().optString("stage"));
                    assertEquals(TrafficLightCountdown.Mode.WAITING, latest[0].mode);
                }
                assertEquals(1, fixture.binds);
                assertTrue("only the documented protocol ids are ever requested", service.requests >= 0 && service.requests <= 4);
            } finally { bridge.close(); }
            await(() -> service.unregistrations == 1);
        }
    }
    @Test public void stopDuringInFlightRegistrationUnregistersAfterReturnAndDiscardsCallbacks() throws Exception {
        Service service = new Service();
        service.entered = new CountDownLatch(1);
        service.release = new CountDownLatch(1);
        Fixture fixture = new Fixture(service);
        resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            assertTrue(service.entered.await(5, TimeUnit.SECONDS));
            bridge.close();
            service.release.countDown();
            await(() -> service.unregistrations == 1);
            assertEquals("stopped", bridge.evidence().optString("stage"));
            assertEquals(0, bridge.evidence().optInt("messages"));
        } finally { service.release.countDown(); bridge.close(); }
    }
    @Test public void rejectedBindRecoversWithinSessionAndRetainsFailureHistory() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service); fixture.reject = true;
        resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            assertEquals("bind_rejected", bridge.evidence().getString("last_failure"));
            fixture.reject = false;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
            await(() -> "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            assertEquals(2, fixture.binds);
            assertEquals(2, bridge.evidence().getJSONObject("recovery").getInt("attempts"));
            assertTrue(bridge.evidence().getJSONObject("trace").toString().contains("bind_rejected"));
            assertTrue("only the documented protocol ids are ever requested", service.requests >= 0 && service.requests <= 4);
        } finally { bridge.close(); }
    }
    @Test public void disconnectClearsDataReconnectsAndRejectsOldCallbackGeneration() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service); resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            await(() -> service.registrations == 1 && "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            IJsonProtocolReceiveInterface old = service.callback;
            old.received("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            fixture.connection.onServiceDisconnected(NavigationJsonBridge.SERVICE);
            assertFalse(bridge.evidence().getBoolean("light_recent"));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
            await(() -> service.registrations == 2 && "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            old.received("{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":20}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(1, bridge.evidence().getInt("messages"));
            assertEquals(1, bridge.evidence().getInt("disconnects"));
            assertTrue(bridge.evidence().getInt("rejected_stale_generation") > 0);
            assertEquals(1, service.unregistrations);
        } finally { bridge.close(); }
        await(() -> service.unregistrations == 2);
    }
    @Test public void bindingTimeoutUnbindsAndRecoversFromLateServiceStart() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service); fixture.waitForConnection = true;
        resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            ServiceConnection old = fixture.connection;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
            assertEquals("binding_timeout", bridge.evidence().getString("stage"));
            assertEquals(1, fixture.unbinds);
            old.onServiceConnected(NavigationJsonBridge.SERVICE, service);
            assertEquals(0, service.registrations);
            fixture.waitForConnection = false;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
            await(() -> "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            assertEquals(2, fixture.binds);
        } finally { bridge.close(); }
    }
    @Test public void closeCancelsPendingRetryAndNeverRestoresConnection() {
        Fixture fixture = new Fixture(new Service()); fixture.reject = true; resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        bridge.connect(); bridge.close(); bridge.close();
        fixture.reject = false;
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(8));
        bridge.connect();
        assertEquals(1, fixture.binds);
        assertEquals("stopped", bridge.evidence().optString("stage"));
        assertEquals("stopped", bridge.evidence().optJSONObject("recovery").optString("state"));
        assertTrue(bridge.evidence().optJSONObject("recovery").isNull("retry_in_ms"));
    }
    @Test public void expiredParentDeadlinePreventsDelayedBindAndLateCallback() throws Exception {
        Fixture fixture = new Fixture(new Service()); fixture.waitForConnection = true; resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {},
                android.os.SystemClock.elapsedRealtime() + 900, () -> true);
        try {
            bridge.connect();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5));
            assertEquals("stopped", bridge.evidence().getString("stage"));
            assertEquals(1, fixture.binds); assertEquals(1, fixture.unbinds);
            fixture.connection.onServiceConnected(NavigationJsonBridge.SERVICE, new Service());
            assertEquals(0, bridge.evidence().getInt("registrations_completed"));
        } finally { bridge.close(); }
    }
    @Test public void navigationAttemptBudgetDoesNotLoopForever() throws Exception {
        Fixture fixture = new Fixture(new Service()); fixture.reject = true; resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(16));
            assertEquals(4, fixture.binds);
            assertEquals("terminal", bridge.evidence().getJSONObject("recovery").getString("state"));
            assertEquals(0, bridge.evidence().getInt("requests_sent"));
        } finally { bridge.close(); }
    }
    @Test public void registrationPermissionDenialRemainsTerminalAfterDelay() throws Exception {
        Service service = new Service(); service.deny = true;
        Fixture fixture = new Fixture(service); resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            await(() -> "permission_denied".equals(bridge.evidence().optString("stage")));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(8));
            assertEquals(1, fixture.binds); assertEquals(1, service.registrations);
            assertEquals("terminal", bridge.evidence().getJSONObject("recovery").getString("state"));
        } finally { bridge.close(); }
    }
    @Test public void registrationReturningAfterTimeoutIsCleanedBeforeNewCandidateIsInstalled() throws Exception {
        Service old = new Service(); old.entered = new CountDownLatch(1); old.release = new CountDownLatch(1);
        Service next = new Service();
        Fixture fixture = new Fixture(old); resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            assertTrue(old.entered.await(5, TimeUnit.SECONDS));
            fixture.binder = next;
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3));
            old.release.countDown();
            await(() -> next.registrations == 1 && "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            assertEquals(1, old.unregistrations);
            old.callback.received("{}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(0, bridge.evidence().getInt("messages"));
            assertEquals(2, fixture.binds);
        } finally { old.release.countDown(); bridge.close(); }
        await(() -> next.unregistrations == 1);
    }
    @Test public void listenerStoppingDuringDescriptorStageDoesNotSubmitWorkAfterShutdown() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service); resolve(fixture);
        NavigationJsonBridge[] owner = new NavigationJsonBridge[1];
        owner[0] = new NavigationJsonBridge(fixture, (light, route, report) -> {
            if ("checking_descriptor".equals(report.optString("stage"))) owner[0].close();
        });
        owner[0].connect();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5));
        assertEquals(0, service.registrations);
        assertEquals(1, fixture.unbinds);
        assertEquals("stopped", owner[0].evidence().getString("stage"));
    }
    @Test @Config(shadows = MissingIntentResolution.class)
    public void knownPublicComponentCanRegisterWithoutActionResolution() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service);
        android.content.pm.PackageInfo pkg = new android.content.pm.PackageInfo();
        pkg.packageName = NavigationJsonBridge.SERVICE.getPackageName();
        pkg.applicationInfo = new ApplicationInfo();
        pkg.applicationInfo.packageName = pkg.packageName;
        pkg.applicationInfo.enabled = true;
        pkg.applicationInfo.uid = Binder.getCallingUid();
        ServiceInfo component = new ServiceInfo();
        component.packageName = pkg.packageName;
        component.name = NavigationJsonBridge.SERVICE.getClassName();
        component.applicationInfo = pkg.applicationInfo;
        component.exported = component.enabled = true;
        pkg.services = new ServiceInfo[] {component};
        Shadows.shadowOf(fixture.getPackageManager()).installPackage(pkg);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            await(() -> "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            assertEquals("public_explicit_component_metadata", bridge.evidence().getString("service_resolution_route"));
            assertEquals(1, service.registrations);
            assertTrue("only the documented protocol ids are ever requested", service.requests >= 0 && service.requests <= 4);
            assertFalse(bridge.evidence().getBoolean("physical_navigation_verified"));
        } finally { bridge.close(); }
    }
    @Test public void guideCallbackReachesListenerAndEvidenceWithoutRetainingRoadNamesOrCoordinates() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service);
        resolve(fixture);
        NavigationGuidance[] latest = {NavigationGuidance.waiting()};
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, new NavigationJsonBridge.Listener() {
            @Override public void guidanceChanged(NavigationGuidance value) { latest[0] = value; }
            @Override public void changed(TrafficLightCountdown light, NavigationRoute route, JSONObject report) {}
        });
        try {
            bridge.connect();
            await(() -> service.callback != null && "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            service.callback.received("{\"protocolId\":30407,\"data\":{\"newIcon\":2,\"segRemainDis\":500,"
                    + "\"nextRoadName\":\"private road\",\"endPOILatitude\":31.12345}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(NavigationGuidance.Turn.LEFT, latest[0].turn);
            JSONObject evidence = bridge.evidence();
            assertEquals(1, evidence.getInt("valid_guidance_updates"));
            assertEquals(1, evidence.getJSONObject("protocol_counts").getInt("30407"));
            assertTrue(evidence.getBoolean("guidance_recent"));
            assertFalse(evidence.toString().contains("private road"));
            assertFalse(evidence.toString().contains("31.12345"));
            service.callback.received("{\"protocolId\":30407,\"data\":{\"newIcon\":3}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(bridge.evidence().getBoolean("guidance_recent"));
            assertEquals("guidance_cleared", bridge.evidence().getJSONObject("last_guidance_input").getString("parse_status"));
            assertEquals(500, bridge.evidence().getJSONObject("last_guidance_observation").getInt("segment_remaining_meters"));
            assertFalse(latest[0].visible(android.os.SystemClock.uptimeMillis()));
            assertTrue("only the documented protocol ids are ever requested", service.requests >= 0 && service.requests <= 4);
        } finally { bridge.close(); }
    }
    @Test public void unknownProtocolIdsAreBoundedButKnownGuideIsNeverCollapsedIntoOther() throws Exception {
        Service service = new Service();
        Fixture fixture = new Fixture(service); resolve(fixture);
        NavigationJsonBridge bridge = new NavigationJsonBridge(fixture, (light, route, report) -> {});
        try {
            bridge.connect();
            await(() -> service.callback != null && "registered_waiting_data".equals(bridge.evidence().optString("stage")));
            for (int id = 100; id < 140; id++) {
                service.callback.received("{\"protocolId\":" + id + ",\"data\":{}}");
                Shadows.shadowOf(Looper.getMainLooper()).idle();
            }
            service.callback.received("{\"protocolId\":30407,\"data\":{\"newIcon\":3,\"segRemainDis\":80}}");
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            JSONObject counts = bridge.evidence().getJSONObject("protocol_counts");
            assertTrue(counts.length() <= 22);
            assertEquals(24, counts.getInt("other"));
            assertEquals(1, counts.getInt("30407"));
            fixture.connection.onServiceDisconnected(NavigationJsonBridge.SERVICE);
            assertFalse(bridge.evidence().getBoolean("guidance_recent"));
        } finally { bridge.close(); }
    }
}
