package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.os.Looper;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OneOsHudModeBridgeTest {
    @Test public void withoutOptInNothingIsBoundMappedOrWritten() throws Exception {
        OneOsHudModeBridge bridge =
                new OneOsHudModeBridge(RuntimeEnvironment.getApplication());
        try {
            bridge.run(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            JSONObject evidence = bridge.evidence();
            assertFalse(evidence.getBoolean("opted_in"));
            assertFalse(evidence.getBoolean("control_called"));
            assertFalse(evidence.getBoolean("vehicle_write_attempted"));
            assertTrue(evidence.getJSONArray("stages").toString().contains("not_opted_in"));
            assertEquals(0, evidence.getJSONArray("write_attempts").length());
        } finally {
            bridge.close();
        }
    }

    @Test public void missingServiceFailsSafelyAndNeverClaimsAWrite() throws Exception {
        OneOsHudModeBridge bridge =
                new OneOsHudModeBridge(RuntimeEnvironment.getApplication());
        try {
            bridge.optIn(true);
            bridge.run(true);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            JSONObject evidence = bridge.evidence();
            assertTrue(evidence.getBoolean("opted_in"));
            assertEquals("service_missing", evidence.getString("failure"));
            assertFalse(evidence.getBoolean("bind_accepted"));
            assertFalse(evidence.getBoolean("control_called"));
            assertFalse(evidence.getBoolean("vehicle_write_attempted"));
            assertEquals(0, evidence.getJSONArray("write_attempts").length());
            assertFalse(evidence.getBoolean("physical_dim_verified"));
            assertEquals(-1, evidence.getInt("hud_service_id"));
        } finally {
            bridge.close();
        }
    }

    @Test public void evidenceDeclaresProtocolPositionAndHonestLimits() throws Exception {
        OneOsHudModeBridge bridge =
                new OneOsHudModeBridge(RuntimeEnvironment.getApplication());
        try {
            JSONObject evidence = bridge.evidence();
            assertEquals(OneOsHudModeBridge.DESCRIPTOR, evidence.getString("descriptor_token"));
            assertEquals(3, evidence.getInt("get_service_transaction"));
            assertTrue(evidence.getBoolean("effect_unverified"));
            assertFalse(evidence.getBoolean("identity_borrowed"));
            assertFalse(evidence.getBoolean("read_only"));
            assertFalse(evidence.getBoolean("write_requested"));
        } finally {
            bridge.close();
        }
    }

    @Test public void onlyHudLikeDescriptorsBecomeWriteTargets() {
        assertTrue(OneOsHudModeBridge.isHudDescriptor("com.geely.lib.oneosapi.hud.IHudService"));
        assertTrue(OneOsHudModeBridge.isHudDescriptor("vendor.xma.IVfhudManager"));
        assertTrue(OneOsHudModeBridge.isHudDescriptor("com.ecarx.dimdisplay.IDimDisplay"));
        assertTrue(OneOsHudModeBridge.isHudDescriptor("com.geely.navi.IExtScreen"));
        assertFalse(OneOsHudModeBridge.isHudDescriptor(
                "com.geely.lib.oneosapi.mediacenter.IMediaCenter"));
        assertFalse(OneOsHudModeBridge.isHudDescriptor(""));
        assertFalse(OneOsHudModeBridge.isHudDescriptor(null));
    }

    // ---- Reflective discovery of the real OEM NaviAPI (Banana Dock pattern) ----

    @Test public void reflectiveDiscoveryInvokesRealSignatureAndRecordsEvidence() throws Exception {
        OneOsHudModeBridge bridge = bridgeWith(FakeNaviApi.class, FakeDimMode.class);
        try {
            OneOsHudModeBridge.ReflectionPath path = bridge.invokeRealNaviApi(3);
            assertTrue(path.invoked);
            assertFalse(path.tripped);
            JSONObject evidence = bridge.evidence();
            assertTrue(evidence.getBoolean("reflection_invoked"));
            assertFalse(evidence.getBoolean("reflection_circuit_open"));
            String detail = evidence.getJSONArray("reflection_evidence").toString();
            assertTrue(detail.contains("navi_api_class_visible"));
            assertTrue(detail.contains(FakeDimMode.class.getName()));
            assertTrue(detail.contains("switchDimNaviMode"));
            assertTrue(detail.contains("callback_proxy"));
            assertEquals(3, FakeNaviApi.lastMode);
        } finally {
            bridge.close();
        }
    }

    @Test public void missingOemClassIsUnreachableForSafeFallback() throws Exception {
        OneOsHudModeBridge.ApiClasses none = name -> {
            throw new ClassNotFoundException(name);
        };
        OneOsHudModeBridge bridge = new OneOsHudModeBridge(
                RuntimeEnvironment.getApplication(), none);
        try {
            OneOsHudModeBridge.ReflectionPath path = bridge.invokeRealNaviApi(3);
            assertFalse(path.invoked);
            assertFalse(path.tripped);
            assertFalse(bridge.evidence().getBoolean("reflection_invoked"));
        } finally {
            bridge.close();
        }
    }

    @Test public void signatureMismatchIsUnreachableNotATrippedCircuit() throws Exception {
        OneOsHudModeBridge bridge = bridgeWith(NoSwitchNaviApi.class, FakeDimMode.class);
        try {
            OneOsHudModeBridge.ReflectionPath path = bridge.invokeRealNaviApi(3);
            assertFalse(path.invoked);
            assertFalse(path.tripped);
            String detail = bridge.evidence().getJSONArray("reflection_evidence").toString();
            assertTrue(detail.contains("not_found"));
        } finally {
            bridge.close();
        }
    }

    @Test public void realApiRejectionTripsCircuitWithoutBlindWrite() throws Exception {
        OneOsHudModeBridge bridge = bridgeWith(RejectingNaviApi.class, FakeDimMode.class);
        try {
            OneOsHudModeBridge.ReflectionPath path = bridge.invokeRealNaviApi(3);
            assertFalse(path.invoked);
            assertTrue(path.tripped);
            JSONObject evidence = bridge.evidence();
            assertTrue(evidence.getBoolean("reflection_circuit_open"));
            assertFalse(evidence.getBoolean("reflection_invoked"));
        } finally {
            bridge.close();
        }
    }

    private static OneOsHudModeBridge bridgeWith(final Class<?> navi, final Class<?> dimMode) {
        OneOsHudModeBridge.ApiClasses classes = name -> {
            if (OneOsHudModeBridge.NAVI_API_CLASS.equals(name)) return navi;
            if (name.equals(dimMode.getName())) return dimMode;
            throw new ClassNotFoundException(name);
        };
        return new OneOsHudModeBridge(RuntimeEnvironment.getApplication(), classes);
    }

    public interface FakeCallback { void onResult(int code); }

    public static class FakeDimMode {
        private int mode;
        public void setDimDisplayMode(int mode) { this.mode = mode; }
        public int getDimDisplayMode() { return mode; }
    }

    public static class FakeNaviApi {
        static int lastMode = -1;
        public FakeNaviApi() { }
        public int switchDimNaviMode(FakeDimMode mode, FakeCallback callback) {
            lastMode = mode.getDimDisplayMode();
            callback.onResult(0);
            return 0;
        }
        public int getDimDisplayMode(FakeDimMode mode, FakeCallback callback) { return 1; }
    }

    public static class NoSwitchNaviApi {
        public NoSwitchNaviApi() { }
        public int otherMethod(FakeDimMode mode, FakeCallback callback) { return 0; }
    }

    public static class RejectingNaviApi {
        public RejectingNaviApi() { }
        public int switchDimNaviMode(FakeDimMode mode, FakeCallback callback) {
            throw new IllegalStateException("oem_rejected");
        }
        public int getDimDisplayMode(FakeDimMode mode, FakeCallback callback) { return 1; }
    }
}
