package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ConnectionRecoveryTest {
    @Test public void attemptBudgetAndBackoffAreBounded() throws Exception {
        ConnectionRecovery recovery = new ConnectionRecovery();
        long now = 100;
        for (int i = 1; i <= 4; i++) {
            assertTrue(recovery.begin(now));
            assertFalse(recovery.begin(now));
            recovery.failed("null_car", now);
            if (i < 4) {
                long delay = 1000L << (i - 1);
                assertEquals(delay, recovery.delay(now));
                assertFalse(recovery.begin(now + delay - 1));
                now += delay;
            }
        }
        assertFalse(recovery.begin(now + 60_000));
        assertEquals("terminal", recovery.evidence(now).getString("state"));
        assertEquals(3, recovery.evidence(now).getInt("retries"));
    }
    @Test public void permissionSignatureAndUnknownFailuresNeverRetry() {
        for (String reason : new String[] {"permission_denied", "service_permission_denied",
                "descriptor_mismatch", "api_not_visible", "method_not_available", "field_not_available",
                "api_dependency_error", "stopped", "service_not_exported_or_disabled", "unknown"}) {
            ConnectionRecovery recovery = new ConnectionRecovery();
            assertTrue(recovery.begin(100));
            recovery.failed(reason, 100);
            assertFalse(reason, recovery.ready(100_000));
        }
    }
    @Test public void successDoesNotResetTheTotalAttemptBudget() throws Exception {
        ConnectionRecovery recovery = new ConnectionRecovery();
        recovery.begin(100); recovery.connected();
        assertFalse(recovery.ready(100_000));
        recovery.failed("service_disconnected", 200);
        recovery.begin(1200); recovery.connected();
        assertEquals(2, recovery.attempts());
        assertFalse(recovery.evidence(1300).getBoolean("automatic_projection_restore"));
        recovery.failed("service_disconnected", 1300);
        recovery.stop(); recovery.stop();
        recovery.failed("null_car", 1400);
        recovery.connected();
        assertFalse(recovery.pending());
        assertFalse(recovery.ready(100_000));
        assertEquals("stopped", recovery.evidence(1400).getString("state"));
        assertEquals("retry_pending", recovery.evidence(1400).getString("state_before_stop"));
        assertTrue(recovery.evidence(1400).isNull("retry_in_ms"));
    }
    @Test public void traceSnapshotsAreBoundedAndIndependent() throws Exception {
        ConnectionTrace trace = new ConnectionTrace();
        for (int i = 0; i < 80; i++) trace.add("binding", i, "bind_rejected");
        var report = trace.evidence();
        assertEquals(48, report.getJSONArray("events").length());
        assertEquals(32, report.getInt("dropped_events"));
        report.getJSONArray("events").getJSONObject(0).put("reason", "changed");
        assertEquals("bind_rejected", trace.evidence().getJSONArray("events").getJSONObject(0).getString("reason"));
    }
}
