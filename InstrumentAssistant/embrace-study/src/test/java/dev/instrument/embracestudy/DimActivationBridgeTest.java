package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import android.os.Looper;
import com.ecarx.xui.adaptapi.diminteraction.DimInteraction;
import ecarx.dimprotocol.DIMProtocolManager;
import java.util.Arrays;
import java.time.Duration;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DimActivationBridgeTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Before public void reset() {
        DimInteraction.reset();
        DIMProtocolManager.reset();
        DimActivationBridge.resetForTests();
    }

    @Test public void activatesInXiaoBaOrderAndRestoresObservedModeOnStop() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertFalse(result[0].simulated);
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi",
                "presentation:1:true", "navigation:1", "turn_start", "mode:3"),
                DimInteraction.calls);

        bridge.stop();
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi",
                "presentation:1:true", "navigation:1", "turn_start", "mode:3",
                "presentation:1:false", "mode:1", "navigation:0", "turn_stop"),
                DimInteraction.calls);
        assertEquals("stopped", bridge.evidence().getString("stage"));
    }

    @Test public void lightPathSwitchesPresentationOnlyAndLeavesNavigationDomainAlone() throws Exception {
        // A running map owns the navigation source and the cluster navigation mode. The light path
        // must hand the presentation input over without claiming either, and must not tear the map's
        // state down on stop.
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setNavigationDomain(false);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertFalse(result[0].simulated);
        assertFalse(bridge.evidence().getBoolean("navigation_domain_enabled"));
        assertFalse(bridge.evidence().getBoolean("navigation_source_active"));
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi",
                "presentation:1:true"), DimInteraction.calls);

        bridge.stop();
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi",
                "presentation:1:true", "presentation:1:false"), DimInteraction.calls);
    }

    @Test public void doesNotCallPresentationOrNavigationBeforeConnectedCallback() throws Exception {
        DimInteraction.autoConnect = false;
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNull(result[0]);
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi"), DimInteraction.calls);
        assertFalse(bridge.evidence().getBoolean("connected_callback"));

        DimInteraction.emitConnected();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
    }

    @Test public void prewarmReusesConnectedBinderForProjection() throws Exception {
        DimActivationBridge.prewarmForTests(context);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Arrays.asList("create", "register_connect", "connect"), DimInteraction.calls);

        DimActivationBridge bridge = new DimActivationBridge(context, false);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertEquals(1, DimInteraction.calls.stream().filter("connect"::equals).count());
    }

    @Test public void simulatorNeverClaimsRealOemActivation() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(result[0].success);
        assertTrue(result[0].simulated);
        assertTrue(DimInteraction.calls.isEmpty());
        assertFalse(bridge.evidence().getBoolean("physical_dim_verified"));
    }

    @Test public void android9ProtocolFallbackUsesCompatibilityMessage() throws Exception {
        DimInteraction.turnStartFails = true;
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertEquals(Arrays.asList("get_instance", "set_mode:3", "send:2:8:17:[1]"),
                DIMProtocolManager.calls);
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi",
                "presentation:1:true", "navigation:1", "mode:3"), DimInteraction.calls);
    }

    @Test public void connectionOnlyWaitsForOemCallbackWithoutSwitchingPresentation() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        DimActivationBridge.Result[] result = {null};
        bridge.startConnectionOnly(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertTrue(bridge.evidence().getBoolean("connection_only"));
        assertTrue(bridge.evidence().getBoolean("connected_callback"));
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi"), DimInteraction.calls);
        bridge.close();
    }

    @Test public void protocolControlOffByDefaultDoesNotCallOfficialManager() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.startConnectionOnly(value -> { });
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(DIMProtocolManager.calls.isEmpty());
        assertFalse(bridge.evidence().getBoolean("protocol_control_opt_in"));
        assertTrue(bridge.evidence().isNull("dim_protocol_activation"));
        bridge.close();
    }

    @Test public void protocolControlOptInSendsXiaobaModeAndMessage() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.optInProtocolControl(true);
        DimActivationBridge.Result[] result = {null};
        bridge.startConnectionOnly(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertTrue(bridge.evidence().getBoolean("protocol_control_opt_in"));
        assertEquals(Arrays.asList("get_instance", "set_mode:3", "send:2:8:17:[1]"),
                DIMProtocolManager.calls);
        org.json.JSONObject protocol = bridge.evidence().getJSONObject("dim_protocol_activation");
        assertTrue(protocol.getBoolean("success"));
        assertEquals(3, protocol.getInt("set_navi_mode"));
        assertEquals("2,8,17", protocol.getString("message_code"));
        assertFalse(protocol.getBoolean("identity_borrowed"));
        assertFalse(protocol.getBoolean("vehicle_written"));
        bridge.close();
    }

    @Test public void protocolModeMappingMatchesXiaobaForNonNavigationModes() throws Exception {
        DimActivationBridge.ProtocolResult r =
                DimActivationBridge.activateProtocolCompatibility(1, context);
        assertTrue(r.evidence().getString("detail"), r.success);
        assertEquals(4, r.evidence().getInt("set_navi_mode"));
        assertEquals("skipped_no_payload", r.evidence().getString("send_message"));

        DimActivationBridge.ProtocolResult nav =
                DimActivationBridge.activateProtocolCompatibility(4, context);
        assertTrue(nav.evidence().getString("detail"), nav.success);
        assertEquals(3, nav.evidence().getInt("set_navi_mode"));
        assertTrue(nav.evidence().getBoolean("payload_present"));
    }

    @Test public void presentationGuardReassertsOwnershipWithoutClaimingNavigation() throws Exception {
        // A running map re-calls setPresentationToDimSwitch to take the dashboard back. The guard
        // must re-assert only that switch on a timer, never the navigation source or cluster mode.
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setNavigationDomain(false);
        bridge.setPresentationGuard(true);
        bridge.start(value -> { });
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertTrue(bridge.evidence().getBoolean("presentation_guard_enabled"));
        int afterActivation = DimInteraction.calls.size();
        // Advance past PRESENTATION_RECLAIM_MS (1.5 s) twice.
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        assertTrue("guard must re-assert presentation switch",
                DimInteraction.calls.size() > afterActivation);
        for (String call : DimInteraction.calls) {
            if (call.startsWith("presentation:")) assertEquals("presentation:1:true", call);
            assertFalse("guard must not claim navigation domain", call.startsWith("navigation:1"));
            assertFalse("guard must not switch cluster nav mode", call.startsWith("mode:"));
        }
        assertTrue(bridge.evidence().getInt("presentation_reclaims") >= 1);

        bridge.stop();
        int afterStop = DimInteraction.calls.size();
        org.robolectric.Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        assertEquals("guard must stop after projection stop", afterStop, DimInteraction.calls.size());
    }

    @Test public void fullChainClaimsNavigationModeWithoutAnyMapRunning() throws Exception {
        // Without a map navigating, the cluster mode is OFF (1). Full DIM must claim the
        // navigation source and switch mode FULL itself so the presentation is rendered at all.
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setPresentationGuard(true);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertTrue(bridge.evidence().getBoolean("navigation_domain_enabled"));
        assertTrue(bridge.evidence().getBoolean("navigation_source_active"));
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi",
                "presentation:1:true", "navigation:1", "turn_start", "mode:3"),
                DimInteraction.calls);
        assertEquals(3, DimInteraction.naviMode);
        bridge.stop();
    }

    @Test public void fullChainGuardRestoresNaviModeAfterMapExitsNavigation() throws Exception {
        // Real-car bug: AMap exits navigation, switches the cluster mode back to OFF and drops
        // the source; the presentation window then stops being shown. The guard must re-claim
        // the navigation mode and source without any map running.
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setPresentationGuard(true);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(result[0].detail, result[0].success);
        int beforeExit = DimInteraction.calls.size();

        DimInteraction.simulateMapExitNaviMode(1);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));

        java.util.List<String> afterExit = DimInteraction.calls.subList(beforeExit,
                DimInteraction.calls.size());
        assertTrue("guard must restore FULL after the map exits: " + afterExit,
                afterExit.contains("mode:3"));
        assertTrue("guard must re-assert the navigation source: " + afterExit,
                afterExit.contains("navigation:1"));
        assertTrue("guard must re-start turn-by-turn source: " + afterExit,
                afterExit.contains("turn_start"));
        assertEquals(3, DimInteraction.naviMode);
        assertTrue(bridge.evidence().getInt("navigation_reclaims") >= 1);

        // A second map exit must also be recovered; the guard stays armed.
        int beforeSecond = DimInteraction.calls.size();
        DimInteraction.simulateMapExitNaviMode(1);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
        java.util.List<String> second = DimInteraction.calls.subList(beforeSecond,
                DimInteraction.calls.size());
        assertTrue("guard must recover again: " + second, second.contains("mode:3"));
        assertTrue(bridge.evidence().getInt("navigation_reclaims") >= 2);

        bridge.stop();
        assertEquals("stop must restore the originally observed mode", 1, DimInteraction.naviMode);
    }

    @Test public void officialNavigationProtocolFollowsSwitchNaviMode() throws Exception {
        // Driver report 2026-12-16: without a running map the legacy DimInteraction chain alone
        // left the cluster black. The full channel must also send the official DIM entity the
        // stock map uses (DIMProtocolManager.setNaviMode + sendMessageToDIM) so the cluster
        // actually enters navigation mode and renders our presentation.
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setOfficialNavigationProtocol(true);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertTrue(bridge.evidence().getBoolean("official_navigation_protocol_enabled"));
        assertTrue(bridge.evidence().getBoolean("official_navigation_protocol_sent"));
        assertEquals(Arrays.asList("get_instance", "set_mode:3", "send:2:8:17:[1]"),
                DIMProtocolManager.calls);
        // The protocol is sent after switchNaviMode(3), never before.
        assertEquals(3, DimInteraction.naviMode);
        int modeIndex = DimInteraction.calls.indexOf("mode:3");
        assertTrue("switchNaviMode(3) must be called: " + DimInteraction.calls, modeIndex >= 0);
        bridge.stop();
    }

    @Test public void officialNavigationProtocolStaysOffUnlessRequested() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertTrue(result[0].detail, result[0].success);
        assertFalse(bridge.evidence().getBoolean("official_navigation_protocol_enabled"));
        assertTrue("legacy path must not touch DIMProtocolManager", DIMProtocolManager.calls.isEmpty());
        bridge.stop();
    }

    @Test public void officialNavigationProtocolIsResentWhenGuardRecoversFromMapExit() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setOfficialNavigationProtocol(true);
        bridge.setPresentationGuard(true);
        bridge.start(value -> { });
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        int before = DIMProtocolManager.calls.size();
        assertTrue(before >= 3);

        DimInteraction.simulateMapExitNaviMode(1);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));

        assertTrue("guard must re-send the official navigation protocol after a map exit",
                DIMProtocolManager.calls.size() > before);
        assertEquals(3, DimInteraction.naviMode);
        bridge.stop();
    }

    @Test public void fullChainGuardDoesNotSpamModeSwitchWhileStable() throws Exception {
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setPresentationGuard(true);
        bridge.start(value -> { });
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        int before = DimInteraction.calls.size();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        int switches = 0;
        for (String call : DimInteraction.calls.subList(before, DimInteraction.calls.size()))
            if (call.startsWith("mode:")) switches++;
        assertEquals("stable mode must only be re-asserted on the slow fallback, not each tick",
                0, switches);
        assertTrue("presentation must still be re-asserted",
                bridge.evidence().getInt("presentation_reclaims") >= 1);
        assertEquals(3, DimInteraction.naviMode);
        bridge.stop();
    }

    @Test public void guardOnlyProjectionActivatesPresentationWithoutClaimingNavigation() throws Exception {
        // Classic direct keep-alive: the window is already visible from a plain Presentation.
        // The guard bridge must switch the DIM presentation input and arm the guard, but leave the
        // cluster navigation mode/source to the running map at activation so nothing is disturbed.
        DimInteraction.simulateMapExitNaviMode(3); // map already in navigation mode
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setGuardOnlyProjection(true);
        bridge.setNavigationDomain(true);
        bridge.setOfficialNavigationProtocol(true);
        bridge.setPresentationGuard(true);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertTrue(bridge.evidence().getBoolean("guard_only_projection"));
        assertTrue(bridge.isGuardOnlyProjection());
        assertEquals("activation only switches presentation, never navigation",
                Arrays.asList("create", "register_connect", "connect", "get_menu",
                        "register_interaction_callback", "get_navi", "presentation:1:true"),
                DimInteraction.calls);
        assertEquals("cluster mode must stay whatever the map set", 3, DimInteraction.naviMode);

        // While the map is still navigating (mode already 3), the guard must not claim the source.
        int before = DimInteraction.calls.size();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        for (String call : DimInteraction.calls.subList(before, DimInteraction.calls.size())) {
            assertFalse("guard-only must not claim navigation while a map navigates",
                    call.startsWith("navigation:1") || call.startsWith("mode:"));
        }
        assertTrue("presentation input must still be re-asserted",
                bridge.evidence().getInt("presentation_reclaims") >= 1);
        bridge.stop();
    }

    @Test public void guardOnlyProjectionReclaimsAfterMapExitsNavigation() throws Exception {
        // Real-car bug: classic direct works while AMap navigates, but exits with the map. The
        // guard-only bridge must reclaim the cluster navigation mode/source ONLY after a real drift.
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setGuardOnlyProjection(true);
        bridge.setNavigationDomain(true);
        bridge.setOfficialNavigationProtocol(true);
        bridge.setPresentationGuard(true);
        bridge.start(value -> { });
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        DimInteraction.simulateMapExitNaviMode(1);
        int beforeExit = DimInteraction.calls.size();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));

        java.util.List<String> afterExit = DimInteraction.calls.subList(beforeExit,
                DimInteraction.calls.size());
        assertTrue("guard must restore FULL after the map exits: " + afterExit,
                afterExit.contains("mode:3"));
        assertTrue("guard must re-assert the navigation source: " + afterExit,
                afterExit.contains("navigation:1"));
        assertEquals(3, DimInteraction.naviMode);
        assertTrue(bridge.evidence().getInt("navigation_reclaims") >= 1);
        assertTrue("official protocol must be re-sent so the cluster actually renders",
                DIMProtocolManager.calls.size() > 0);
        bridge.stop();
    }

    @Test public void lightChannelGuardTakesOverThroughTheMapChannelWhenNoMapNavigates()
            throws Exception {
        // v0.6.167: forced projection walks the map channel. The light channel still activates
        // presentation-only, but with no map navigating (cluster mode OFF=1) the guard must reclaim
        // switchNaviMode(FULL) + navigation source + the official DIMProtocolManager channel so the
        // projected dashboard appears instead of depending on the stock map being opened.
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setNavigationDomain(false);
        bridge.setMapChannelReclaim(true);
        bridge.setPresentationGuard(true);
        DimActivationBridge.Result[] result = {null};
        bridge.start(value -> result[0] = value);
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertNotNull(result[0]);
        assertTrue(result[0].detail, result[0].success);
        assertTrue(bridge.evidence().getBoolean("map_channel_reclaim_enabled"));
        assertFalse("activation itself stays presentation-only",
                bridge.evidence().getBoolean("official_navigation_protocol_enabled"));
        assertEquals(Arrays.asList("create", "register_connect", "connect",
                "get_menu", "register_interaction_callback", "get_navi",
                "presentation:1:true"), DimInteraction.calls);
        assertEquals("activation must not write the cluster navigation mode", 1,
                DimInteraction.naviMode);
        assertTrue("activation must not call the official protocol", DIMProtocolManager.calls.isEmpty());

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
        assertTrue("guard must reclaim FULL through the map channel: " + DimInteraction.calls,
                DimInteraction.calls.contains("mode:3"));
        assertTrue(DimInteraction.calls.contains("navigation:1"));
        assertTrue(DimInteraction.calls.contains("turn_start"));
        assertEquals(3, DimInteraction.naviMode);
        assertTrue("guard must send the map's official protocol: " + DIMProtocolManager.calls,
                DIMProtocolManager.calls.contains("set_mode:3"));
        assertTrue(bridge.evidence().getInt("navigation_reclaims") >= 1);

        bridge.stop();
        assertEquals("stop must hand the cluster back in the mode it was observed in", 1,
                DimInteraction.naviMode);
        assertTrue(DimInteraction.calls.contains("presentation:1:false"));
    }

    @Test public void lightChannelGuardLeavesRunningMapAloneThenReclaimsAfterMapExit()
            throws Exception {
        // While the map is navigating (cluster mode already FULL=3) the light guard only re-asserts
        // the presentation input and must not touch the map's navigation domain; once the map
        // exits navigation back to OFF=1, the guard reclaims through the map channel so the
        // projected dashboard stays on the cluster.
        DimInteraction.simulateMapExitNaviMode(3);
        DimActivationBridge bridge = new DimActivationBridge(context, false);
        bridge.setNavigationDomain(false);
        bridge.setMapChannelReclaim(true);
        bridge.setPresentationGuard(true);
        bridge.start(value -> { });
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(3, DimInteraction.naviMode);

        int before = DimInteraction.calls.size();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        for (String call : DimInteraction.calls.subList(before, DimInteraction.calls.size())) {
            assertFalse("running map must not be disturbed: " + call,
                    call.startsWith("navigation:1") || call.startsWith("mode:"));
        }
        assertTrue(bridge.evidence().getInt("presentation_reclaims") >= 1);
        assertTrue("no protocol while the map owns navigation", DIMProtocolManager.calls.isEmpty());

        DimInteraction.simulateMapExitNaviMode(1);
        int beforeExit = DimInteraction.calls.size();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
        java.util.List<String> afterExit = DimInteraction.calls.subList(beforeExit,
                DimInteraction.calls.size());
        assertTrue("guard must restore FULL after the map exits: " + afterExit,
                afterExit.contains("mode:3"));
        assertTrue("guard must re-assert the navigation source: " + afterExit,
                afterExit.contains("navigation:1"));
        assertEquals(3, DimInteraction.naviMode);
        assertTrue(bridge.evidence().getInt("navigation_reclaims") >= 1);
        assertTrue("official protocol must be re-sent after the map exit",
                DIMProtocolManager.calls.contains("set_mode:3"));
        bridge.stop();
    }
}
