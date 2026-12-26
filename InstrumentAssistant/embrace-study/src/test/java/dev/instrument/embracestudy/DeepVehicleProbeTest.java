package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.os.Binder;
import android.os.IBinder;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Synthetic ServiceManager: verifies the relaxed hidden-Binder path stays READ ONLY, opt-in
 * gated, and never mistakes "interface visible" for a usable vehicle connection.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DeepVehicleProbeTest {

    public static final class FakeServiceManager {
        public static IBinder returned;
        public static int calls;
        public static IBinder getService(String name) {
            calls++;
            return returned;
        }
    }

    private static boolean classLoader(String name) {
        if ("android.os.ServiceManager".equals(name)) return true;
        throw new RuntimeException("unexpected load: " + name);
    }

    private static void reset() {
        FakeServiceManager.returned = null;
        FakeServiceManager.calls = 0;
    }

    @Test public void defaultIsOffAndDoesNotTouchServiceManager() throws Exception {
        reset();
        DeepVehicleProbe probe = new DeepVehicleProbe(
                org.robolectric.RuntimeEnvironment.getApplication(),
                name -> {
                    if (classLoader(name)) return FakeServiceManager.class;
                    throw new ClassNotFoundException(name);
                });
        assertFalse(probe.probeOnce());
        assertEquals(0, FakeServiceManager.calls);
        JSONObject ev = probe.evidence();
        assertFalse(ev.getBoolean("opted_in"));
        assertFalse(ev.getBoolean("hidden_service_manager_path_used"));
        assertTrue(ev.getJSONArray("stages").toString().contains("not_opted_in"));
    }

    @Test public void optInResolvesBinderButNeverClaimsUsable() throws Exception {
        reset();
        FakeServiceManager.returned = new Binder();
        DeepVehicleProbe probe = new DeepVehicleProbe(
                org.robolectric.RuntimeEnvironment.getApplication(),
                name -> {
                    if (classLoader(name)) return FakeServiceManager.class;
                    throw new ClassNotFoundException(name);
                });
        probe.optIn(true);
        assertTrue(probe.probeOnce());
        assertTrue(FakeServiceManager.calls >= 1);
        JSONObject ev = probe.evidence();
        assertTrue(ev.getBoolean("hidden_service_manager_path_used"));
        assertTrue(ev.getBoolean("read_only"));
        assertFalse(ev.getBoolean("vehicle_write_attempted"));
        assertFalse(ev.getBoolean("identity_borrowed"));
        assertTrue(ev.getBoolean("binder_resolved")); // interface visible, still not callable proof
        assertFalse(ev.getBoolean("callable_proof"));
        assertFalse(ev.getBoolean("display_correct_proof"));
        JSONArray candidates = ev.getJSONArray("candidates");
        boolean anyResolved = false;
        for (int i = 0; i < candidates.length(); i++)
            if (candidates.getJSONObject(i).getString("result").contains("resolved")) anyResolved = true;
        assertTrue(anyResolved);
    }

    @Test public void absentServiceManagerIsRecordedNotGuessed() throws Exception {
        DeepVehicleProbe probe = new DeepVehicleProbe(
                org.robolectric.RuntimeEnvironment.getApplication(),
                name -> { throw new ClassNotFoundException(name); });
        probe.optIn(true);
        assertFalse(probe.probeOnce());
        JSONObject ev = probe.evidence();
        assertTrue(ev.getJSONArray("stages").toString().contains("service_manager_class_unavailable"));
        assertFalse(ev.getBoolean("callable_proof"));
    }

    @Test public void closeDisablesOptInPermanently() throws Exception {
        reset();
        FakeServiceManager.returned = new Binder();
        DeepVehicleProbe probe = new DeepVehicleProbe(
                org.robolectric.RuntimeEnvironment.getApplication(),
                name -> {
                    if (classLoader(name)) return FakeServiceManager.class;
                    throw new ClassNotFoundException(name);
                });
        probe.optIn(true);
        probe.close();
        assertFalse(probe.isOptedIn());
        assertFalse(probe.probeOnce());
        assertEquals(0, FakeServiceManager.calls);
    }
}
