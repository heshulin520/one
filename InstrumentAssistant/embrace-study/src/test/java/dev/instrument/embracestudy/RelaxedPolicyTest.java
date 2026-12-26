package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Verifies relaxations are opt-in and the safety bottom lines cannot be switched off. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class RelaxedPolicyTest {

    @Test public void conservativeDefaultRelaxesNothing() throws Exception {
        RelaxedPolicy p = RelaxedPolicy.conservative();
        assertFalse(p.hiddenServiceManagerProbe);
        assertFalse(p.displayFallback);
        assertFalse(p.localCountdown);
        assertFalse(p.dimBinderProbe);
        assertFalse(p.oneOsBindProbe);
        assertFalse(p.anyRelaxation());
        JSONObject ev = p.evidence();
        assertFalse(ev.getBoolean("dim_binder_probe"));
        assertFalse(ev.getBoolean("oneos_bind_probe"));
        assertFalse(ev.getBoolean("any_relaxation"));
        assertFalse(ev.getBoolean("bottom_lines_relaxable"));
    }

    @Test public void relaxedEnablesAllThreeTechnicalRelaxations() throws Exception {
        RelaxedPolicy p = RelaxedPolicy.relaxed();
        assertTrue(p.hiddenServiceManagerProbe);
        assertTrue(p.displayFallback);
        assertTrue(p.localCountdown);
        assertTrue(p.dimBinderProbe);
        assertTrue(p.oneOsBindProbe);
        assertTrue(p.anyRelaxation());
        JSONObject ev = p.evidence();
        assertTrue(ev.getBoolean("hidden_service_manager_probe"));
        assertTrue(ev.getBoolean("display_fallback"));
        assertTrue(ev.getBoolean("local_countdown"));
        assertTrue(ev.getBoolean("dim_binder_probe"));
        assertTrue(ev.getBoolean("oneos_bind_probe"));
    }

    @Test public void bottomLinesAreAlwaysPresentAndNeverRelaxable() throws Exception {
        for (RelaxedPolicy p : new RelaxedPolicy[] {RelaxedPolicy.conservative(), RelaxedPolicy.relaxed()}) {
            JSONObject ev = p.evidence();
            String lines = ev.getString("kept_bottom_lines");
            assertTrue(lines.contains("p_parked_confirmation"));
            assertTrue(lines.contains("read_only_no_vehicle_write"));
            assertTrue(lines.contains("no_identity_borrowing"));
            assertTrue(lines.contains("no_static_claimed_as_vehicle_acceptance"));
            assertFalse(ev.getBoolean("bottom_lines_relaxable"));
        }
    }

    @Test public void mixedPolicyReportsPartialRelaxation() throws Exception {
        RelaxedPolicy p = RelaxedPolicy.of(false, true, false);
        assertTrue(p.anyRelaxation());
        assertFalse(p.hiddenServiceManagerProbe);
        assertTrue(p.displayFallback);
        assertFalse(p.localCountdown);
    }
}
