package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.IBinder;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/** oneOS bind probe: metadata gate, descriptor only, never a method call, always opt-in. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OneOsBindProbeTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void disabledProbeNeverBinds() throws Exception {
        OneOsBindProbe p = new OneOsBindProbe(context);
        p.probeOnce();
        JSONObject ev = p.evidence();
        assertFalse(ev.getBoolean("opted_in"));
        assertFalse(ev.getBoolean("bind_accepted"));
        assertFalse(ev.getBoolean("binder_connected"));
        assertTrue(ev.getString("stages").contains("not_opted_in"));
    }

    @Test public void missingExportedServiceFailsMetadataGateWithoutBind() throws Exception {
        OneOsBindProbe p = new OneOsBindProbe(context);
        p.optIn(true);
        p.probeOnce();
        JSONObject ev = p.evidence();
        assertFalse(ev.getBoolean("bind_accepted"));
        assertFalse(ev.getBoolean("binder_connected"));
        assertEquals("service_missing", ev.getString("failure"));
    }

    @Test public void evidenceNeverClaimsControlOrVerifiedInstrument() throws Exception {
        OneOsBindProbe p = new OneOsBindProbe(context);
        p.optIn(true);
        JSONObject ev = p.evidence();
        assertFalse(ev.getBoolean("callable_proof"));
        assertFalse(ev.getBoolean("method_called"));
        assertFalse(ev.getBoolean("control_called"));
        assertFalse(ev.getBoolean("identity_borrowed"));
        assertFalse(ev.getBoolean("vehicle_write_attempted"));
        assertFalse(ev.getBoolean("physical_dim_verified"));
        assertEquals(OneOsBindProbe.DESCRIPTOR, ev.getString("descriptor_expected"));
    }

    @Test public void closeDisablesFurtherBinding() throws Exception {
        OneOsBindProbe p = new OneOsBindProbe(context);
        p.optIn(true);
        p.close();
        assertFalse(p.isOptedIn());
        p.probeOnce();
        assertFalse(p.evidence().getBoolean("opted_in"));
    }
}
