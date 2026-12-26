package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.os.Binder;
import android.os.IBinder;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The DIM transport probe must stay read-only and never mistake visibility for usability. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DimBinderProbeTest {
    public static final class FakeServiceManager {
        public static IBinder returned;
        public static int calls;
        public static IBinder getService(String name) { calls++; return returned; }
    }

    private static DimBinderProbe probe() {
        return new DimBinderProbe(name -> {
            if ("android.os.ServiceManager".equals(name)) return FakeServiceManager.class;
            return Class.forName(name);
        });
    }

    @Test public void disabledProbeDoesNotQueryServiceManager() throws Exception {
        FakeServiceManager.calls = 0;
        FakeServiceManager.returned = new Binder();
        DimBinderProbe p = probe();
        assertFalse(p.probeOnce());
        assertEquals(0, FakeServiceManager.calls);
        JSONObject ev = p.evidence();
        assertFalse(ev.getBoolean("opted_in"));
        assertFalse(ev.getBoolean("service_resolved"));
        assertTrue(ev.getString("stages").contains("not_opted_in"));
    }

    @Test public void resolvedDimBinderIsOnlyInterfaceVisible() throws Exception {
        FakeServiceManager.calls = 0;
        FakeServiceManager.returned = new Binder() {
            @Override public String getInterfaceDescriptor() {
                return "ecarx.dimprotocol.IDIMProtocolService";
            }
        };
        DimBinderProbe p = probe();
        p.optIn(true);
        assertTrue(p.probeOnce());
        JSONObject ev = p.evidence();
        assertTrue(ev.getBoolean("service_resolved"));
        assertEquals("ecarx.dimprotocol.IDIMProtocolService", ev.getString("service_descriptor"));
        assertFalse(ev.getBoolean("callable_proof"));
        assertFalse(ev.getBoolean("control_called"));
        assertFalse(ev.getBoolean("identity_borrowed"));
        assertFalse(ev.getBoolean("physical_dim_verified"));
        assertEquals(2, FakeServiceManager.calls);
    }

    @Test public void absentBinderReportsNotPresentWithoutFailure() throws Exception {
        FakeServiceManager.calls = 0;
        FakeServiceManager.returned = null;
        DimBinderProbe p = probe();
        p.optIn(true);
        assertFalse(p.probeOnce());
        JSONObject ev = p.evidence();
        assertFalse(ev.getBoolean("service_resolved"));
        assertTrue(ev.getString("stages").contains("no_dim_binder"));
        assertTrue(ev.getJSONArray("candidates").toString().contains("not_present"));
    }

    @Test public void closeStopsOptInAndRecordsClosure() throws Exception {
        FakeServiceManager.returned = new Binder();
        DimBinderProbe p = probe();
        p.optIn(true);
        p.close();
        assertFalse(p.isOptedIn());
        assertFalse(p.probeOnce());
        assertTrue(p.evidence().getString("stages").contains("closed"));
    }
}
