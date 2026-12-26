package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDisplayManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ParkedProjectionTest {
    @After public void clearSession() { ProjectionSession.resetForTest(); }

    @Test public void noAutomaticOutputAndDefaultScreenOrUnconfirmedParkingAreRejected() {
        Context context = RuntimeEnvironment.getApplication();
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        int id = candidate();
        try {
            assertFalse(output.isShowing());
            assertEquals(-1, output.displayId());
            assertFalse(output.start(id, false));
            assertTrue(output.message().contains("未确认停车"));
            assertFalse(output.start(Display.DEFAULT_DISPLAY, true));
            assertEquals(-1, output.displayId());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void ordinaryDisplayAndMissingTargetsAreRejected() {
        int id = ShadowDisplayManager.addDisplay("w1024dp-h274dp-mdpi", 0);
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            assertFalse(output.start(id, true));
            assertFalse(output.start(9999, true));
            assertFalse(output.isShowing());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void testWindowIsBoundedStandardPresentationWithoutVehicleNumbers() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            start(output, id);
            assertEquals(id, output.displayId());
            WindowManager.LayoutParams attributes = output.presentation().getWindow().getAttributes();
            // Framework TYPE_PRESENTATION is not exposed in the public SDK.
            assertEquals(2037, attributes.type);
            assertTrue(attributes.width > 0 && attributes.width < 1920);
            assertTrue(attributes.height > 0 && attributes.height < 1080);
            assertEquals(0, attributes.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            ViewGroup content = output.presentation().findViewById(android.R.id.content);
            String text = ((TextView) content.getChildAt(0)).getText().toString();
            assertTrue(text.contains("无车辆数据"));
            assertFalse(text.contains("96"));
            assertFalse(text.contains("3400"));
            assertTrue(output.message().contains("不能证明实车可独立投屏"));
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void windowRemainsUntilManualStop() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            start(output, id);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(60));
            assertTrue(output.isShowing());
            output.stop();
            assertFalse(output.isShowing());
            assertEquals(-1, output.displayId());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void displayRemovalKeepsSessionWaitingInsteadOfStopping() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            start(output, id);
            ShadowDisplayManager.removeDisplay(id);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(output.isShowing());
            assertTrue("removal must schedule recovery, not stop the session", output.isActive());
            assertTrue(output.isRecovering());
        } finally { output.close(); }
    }

    @Test public void closedSessionCannotRestartAndNormalStopIsIdempotent() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.start(id, true);
            output.stop();
            output.stop();
            output.close();
            assertFalse(output.start(id, true));
            assertFalse(output.isShowing());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void manualConfirmationCancellationAndBackgroundCleanupWork() {
        int id = candidate();
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ParkedProjectionActivity activity = controller.get();
            Button target = findButton(activity.findViewById(android.R.id.content),
                    activity.getString(R.string.projection_target, id, 1920, 1080));
            assertNotNull(target);
            assertNull("no parked confirmation dialog", activity.confirmation());
            target.performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(activity.output().message(), activity.output().isShowing());
            // Backgrounding the control page must keep the dashboard window showing.
            controller.pause();
            assertTrue("projection must persist across Activity pause", activity.output().isShowing());
            // Only an explicit stop ends the session.
            activity.output().stop();
            assertFalse(activity.output().isShowing());
        } finally { ProjectionSession.resetForTest(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void emptyCandidatePageDoesNotClaimVehicleUnsupportedOrAutostart() {
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            assertFalse(controller.get().output().isShowing());
            assertEquals(-1, controller.get().output().displayId());
            assertTrue(controller.get().statusText().contains("没有自动"));
            assertTrue(controller.get().getString(R.string.projection_no_display).contains("不能证明"));
        }
    }

    @Test public void classicDirectModePresentsWithoutDimActivation() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            assertEquals(ParkedProjectionOutput.MODE_CLASSIC_DIRECT, output.activationMode());
            boolean started = output.start(id, true);
            assertTrue(output.message(), started);
            assertTrue(output.isShowing());
            assertTrue(output.message().contains("经典直投"));
            assertEquals(id, output.displayId());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void classicDirectArmsGuardOnlyKeepAliveWithoutDisturbingTheVisibleWindow() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            // Guard is desired by default: classic direct must arm the guard-only bridge so an
            // AMap navigation exit cannot take the dashboard back, while the plain Presentation
            // stays visible from the very first frame (no activation gating).
            assertTrue(output.guardDesired());
            boolean started = output.start(id, true);
            assertTrue(output.message(), started);
            assertTrue(output.isShowing());
            assertTrue("classic direct must arm the guard-only keep-alive bridge",
                    output.classicGuardArmed());
            assertEquals(id, output.displayId());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void classicDirectWithoutGuardDoesNotArmTheBridge() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            output.setGuardLive(false);
            assertTrue(output.start(id, true));
            assertTrue(output.isShowing());
            assertFalse("released guard must not arm the keep-alive bridge",
                    output.classicGuardArmed());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void windowIsShownBeforeDimActivationStartsWithIt() throws Exception {
        // Driver report 2026-12-16: directly projecting without a stock map navigating showed a
        // black cluster because DIM was switched onto a presentation that did not exist yet (or
        // without the official cluster navigation mode). The window must already be showing when
        // activation begins, and the full channel must arm the official navigation protocol.
        int id = candidate();
        final ParkedProjectionOutput[] holder = new ParkedProjectionOutput[1];
        final boolean[] shownAtActivation = {false};
        final String activating = RuntimeEnvironment.getApplication()
                .getString(R.string.projection_activating_dim, id);
        ParkedProjectionOutput output = new ParkedProjectionOutput(
                RuntimeEnvironment.getApplication(), () -> {
                    ParkedProjectionOutput current = holder[0];
                    if (current != null && activating.equals(current.message()))
                        shownAtActivation[0] = current.isShowing();
                });
        holder[0] = output;
        try {
            assertTrue(output.start(id, true));
            assertTrue("window must exist before the DIM switch is requested", shownAtActivation[0]);
            assertTrue(output.isShowing());
            assertNotNull(output.presentation());
            assertTrue("full channel must enable the official navigation protocol",
                    output.activationEvidence().getBoolean("official_navigation_protocol_enabled"));
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void lightChannelKeepsOfficialProtocolOff() throws Exception {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(
                RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_DIM_LIGHT);
            assertTrue(output.start(id, true));
            assertTrue(output.isShowing());
            assertFalse("light channel must not claim navigation mode",
                    output.activationEvidence().getBoolean("official_navigation_protocol_enabled"));
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void lightChannelArmsMapChannelReclaimWithoutClaimingAtActivation() throws Exception {
        // v0.6.167 (driver: forced projection must walk the map channel and survive car map
        // usage): light activation stays presentation-only — no navigation domain, no official
        // protocol up front — but it arms the guard's map-channel reclaim so a map exit or a
        // never-running map cannot take the projected dashboard away. The full DIM channel keeps
        // claiming at activation and does not need the drift-reclaim flag.
        int id = candidate();
        ParkedProjectionOutput light = new ParkedProjectionOutput(
                RuntimeEnvironment.getApplication(), () -> {});
        try {
            light.setActivationMode(ParkedProjectionOutput.MODE_DIM_LIGHT);
            assertTrue(light.start(id, true));
            assertTrue(light.isShowing());
            assertTrue("light guard must reclaim through the map channel",
                    light.activationEvidence().getBoolean("map_channel_reclaim_enabled"));
            assertFalse("light activation must not claim the navigation domain",
                    light.activationEvidence().getBoolean("navigation_domain_enabled"));
            assertFalse(light.activationEvidence().getBoolean("official_navigation_protocol_enabled"));
        } finally { light.close(); ShadowDisplayManager.removeDisplay(id); }

        int fullId = candidate();
        ParkedProjectionOutput full = new ParkedProjectionOutput(
                RuntimeEnvironment.getApplication(), () -> {});
        try {
            full.setActivationMode(ParkedProjectionOutput.MODE_OFFICIAL_DIM);
            assertTrue(full.start(fullId, true));
            assertFalse(full.activationEvidence().getBoolean("map_channel_reclaim_enabled"));
            assertTrue(full.activationEvidence().getBoolean("navigation_domain_enabled"));
        } finally { full.close(); ShadowDisplayManager.removeDisplay(fullId); }
    }

    @Test public void defaultChannelIsFullDimSoProjectionDoesNotBorrowTheMap() {
        // The cluster only renders a presentation while its navigation mode is active. The full
        // DIM chain claims the navigation source and switches the mode itself, so projection is
        // independent of the stock map; the light path remains an explicit opt-in.
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ParkedProjectionActivity activity = controller.get();
            assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, activity.selectedActivationMode());
            assertEquals(activity.getString(R.string.projection_mode_official_short),
                    activity.selectedChannelName());
        }
    }

    @Test public void coldStartDirectEntryProjectsThroughFullDim() {
        // First cold start: AUTO_DIRECT / home button -> target display 2 -> parked confirmation
        // already asserted -> start. It must pick the full DIM chain so the cluster shows the
        // window without any map navigating.
        int id = candidate();
        android.content.Intent direct = new android.content.Intent(
                RuntimeEnvironment.getApplication(), ParkedProjectionActivity.class)
                .putExtra(ParkedProjectionActivity.EXTRA_TARGET_DISPLAY, id)
                .putExtra(ParkedProjectionActivity.EXTRA_AUTO_CONFIRM, true);
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class, direct).setup()) {
            ParkedProjectionActivity activity = controller.get();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, activity.selectedActivationMode());
            assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, activity.output().activationMode());
            assertTrue(activity.output().message(), activity.output().isShowing());
        } finally { ProjectionSession.resetForTest(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void explicitClassicChoiceIsRememberedAcrossRecreation() {
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ParkedProjectionActivity activity = controller.get();
            android.widget.RadioButton classic = activity.findViewById(R.id.projection_mode_classic);
            classic.setChecked(true);
            assertEquals(ParkedProjectionOutput.MODE_CLASSIC_DIRECT, activity.selectedActivationMode());
        }
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            assertEquals(ParkedProjectionOutput.MODE_CLASSIC_DIRECT,
                    controller.get().selectedActivationMode());
        }
    }

    @Test public void activationModeNormalizationKeepsOnlyKnownChannels() {
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, output.activationMode());
            output.setActivationMode(99);
            assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, output.activationMode());
            output.setActivationMode(ParkedProjectionOutput.MODE_OFFICIAL_DIM);
            assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, output.activationMode());
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            assertEquals(ParkedProjectionOutput.MODE_CLASSIC_DIRECT, output.activationMode());
            assertEquals("classic_direct_no_dim",
                    ParkedProjectionOutput.activationModeName(output.activationMode()));
            assertEquals("dim_light_presentation_only",
                    ParkedProjectionOutput.activationModeName(ParkedProjectionOutput.MODE_DIM_LIGHT));
        } finally { output.close(); }
    }

    @Test public void verifiedDashboardGeometryIsFullWidthAtY40WithoutInset() {
        ProjectionPlacement p = ProjectionPlacement.dashboardVerified(1920, 1080);
        assertEquals(1920, p.width);
        assertEquals(720, p.height);
        assertEquals(0, p.x);
        assertEquals(40, p.y);
        assertEquals(1080, p.viewportHeight);
        assertTrue(p.referenceOrigin);
        // Narrow displays must clamp instead of overflowing.
        ProjectionPlacement small = ProjectionPlacement.dashboardVerified(1280, 720);
        assertEquals(1280, small.width);
        assertEquals(480, small.height);
        assertEquals(0, small.x);
        assertEquals(40, small.y);
    }

    @Test public void classicFullWidthThemeUsesVerifiedRecipeInsteadOfInsetFit() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            boolean started = output.start(id, true, true, true, false, false, false, true, false);
            assertTrue(output.message(), started);
            ProjectionPlacement p = output.placement();
            assertEquals(0, p.x);
            assertEquals("Opaque fill starts at the top edge", 0, p.y);
            assertEquals("Opaque fill reaches the bottom edge", 1080, p.height);
            assertFalse(output.themeView().isParkedFit());
            assertEquals(2037, output.presentation().getWindow().getAttributes().type);
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void defaultContentModeIsTheVerifiedFullWidthRecipe() {
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED_LYRICS,
                    controller.get().selectedContentMode());
        }
    }

    @Test public void defaultGaugeModeDrawsOutsideScaleInsteadOfHidingEverything() {
        // A fresh install must show ticks and a tachometer. The centre-band mode silently hides
        // every reconstructed scale and digit, which read as "the gauges disappeared" on the car.
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            assertEquals(StudyScene.GAUGE_OUTSIDE, controller.get().selectedGaugeMode());
        }
    }

    @Test public void centredNarrowKeepsVerifiedWindowAndOnlyShrinksContent() {
        // The window stays 1920x720 at x=0/y=40 regardless of the content inset.
        ProjectionPlacement p = ProjectionPlacement.dashboardVerified(1920, 1080);
        assertEquals(1920, p.width);
        assertEquals(720, p.height);
        assertEquals(0, p.x);
        assertEquals(40, p.y);
        // Default content inset is 1 -> full scale, unchanged legacy behaviour.
        ThemeViewport full = ThemeViewport.of(1920, 720, false, 1f);
        assertEquals(1f, full.scale, 0);
        assertEquals(0f, full.x, .001);
        // Narrowed mode scales the drawn theme toward the centre without vertical shift.
        ThemeViewport narrow = ThemeViewport.of(1920, 720, false, .88f);
        assertEquals(.88f, narrow.scale, .001);
        assertEquals(1920 * .12f / 2, narrow.x, .001);
        assertEquals(720 * .12f / 2, narrow.y, .001);
        assertTrue(narrow.x > full.x);
        // Input is clamped to a safe range.
        assertEquals(1f, ThemeViewport.of(1920, 720, false, 5f).scale, .001);
    }

    @Test public void outputAppliesContentInsetWithoutTouchingWindowPlacement() {
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> { });
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            output.setContentInset(.88f);
            assertEquals(.88f, output.contentInset(), .001);
            boolean started = output.start(id, true, true, true, false, false, false, true, false);
            assertTrue(output.message(), started);
            ProjectionPlacement p = output.placement();
            // 2026-12-14: an opaque backdrop spans the whole display (the old y=40 left the top
            // strip of the car's own cluster visible). Widening the window must not touch the
            // content inset, which is what this test is really about.
            assertEquals(0, p.x);
            assertEquals(0, p.y);
            assertEquals(1920, p.width);
            assertEquals(1080, p.height);
            assertFalse(output.themeView().isParkedFit());
            assertEquals(.88f, output.themeView().parkedContentInset(), .001);
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void projectionSessionSurvivesActivityDetachUntilExplicitStop() {
        int id = candidate();
        try (ActivityController<ParkedProjectionActivity> controller =
                     Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ParkedProjectionActivity activity = controller.get();
            Button target = findButton(activity.findViewById(android.R.id.content),
                    activity.getString(R.string.projection_target, id, 1920, 1080));
            assertNotNull(target);
            assertNull("no parked confirmation dialog", activity.confirmation());
            target.performClick();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(activity.output().isShowing());
            ProjectionSession session = ProjectionSession.get(activity);
            assertSame(activity.output(), session.output);
            // Detach the control page: the session (and its window) must remain.
            controller.pause();
            controller.destroy();
            assertTrue("window must outlive the control Activity", session.isShowing());
            // Explicit stop is the only teardown in this path.
            session.output.stop();
            assertFalse(session.isShowing());
        } finally { ProjectionSession.resetForTest(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void coverAndLyricsSwitchOnTheRunningWindowWithoutReprojecting() {
        // The complaint was "only lyrics, never switchable": the content mode used to be read once
        // in start() and there was no live path, so changing it meant stopping the projection. The
        // theme view already supports a transition, so the switch must reuse the same window and
        // must not touch the DIM hand-over.
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> { });
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            boolean started = output.start(id, true, true, true, false, false, false, true, false);
            assertTrue(output.message(), started);
            assertFalse(output.isLyricsLive());
            Object window = output.presentation();
            assertTrue(output.setLyricsLive(true));
            assertTrue(output.isLyricsLive());
            assertSame("live switch must reuse the same window", window, output.presentation());
            assertTrue(output.isShowing());
            assertTrue(output.setLyricsLive(false));
            assertFalse(output.isLyricsLive());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void liveLyricsChoiceSurvivesWindowRecovery() {
        // A window rebuilt after the system/map tore it down must keep the cover/lyric mode the
        // driver last chose, not the initial start() flag (which would snap back to cover).
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            assertTrue(output.start(id, true, true, true, false, false, false, true, false));
            assertFalse(output.isLyricsLive());
            assertTrue(output.setLyricsLive(true));
            assertTrue(output.isLyricsLive());
            assertTrue(output.themeView().isLyricsVisible());
            output.presentation().dismiss();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900));
            assertTrue("window must be rebuilt", output.isShowing());
            assertTrue("recovered window must keep the live lyric choice", output.isLyricsLive());
            assertTrue("recovered centre must draw the lyric stage", output.themeView().isLyricsVisible());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void contentToggleMovesTheSelectorAndIsRememberedAcrossPages() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("projection_content_mode_v1", 0).edit().clear().commit();
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ParkedProjectionActivity activity = controller.get();
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED_LYRICS,
                    activity.selectedContentMode());
            Button toggle = activity.findViewById(R.id.projection_lyrics_toggle);
            assertNotNull(toggle);
            // Nothing is projected: the toggle only moves the selector forward, never starts output.
            assertFalse(activity.output().isShowing());
            toggle.performClick();
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED, activity.selectedContentMode());
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED,
                    context.getSharedPreferences("projection_content_mode_v1", 0)
                            .getInt("content_mode", -1));
            assertFalse("toggling must not project by itself", activity.output().isShowing());
            toggle.performClick();
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED_LYRICS,
                    activity.selectedContentMode());
        }
        // A fresh page restores the choice instead of snapping back to the lyric default.
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED_LYRICS,
                    controller.get().selectedContentMode());
        }
    }

    @Test public void lyricsToggleExtraSwitchesTheSelectorAfterResume() {
        // The on-screen tap is not scriptable on the head unit (a tap that lands between two rows
        // in the long ScrollView is absorbed), so the same toggle is reachable from a shell. This
        // locks that the extra is consumed once and really moves the content mode.
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("projection_content_mode_v1", 0).edit().clear().commit();
        android.content.Intent intent = new android.content.Intent(context,
                ParkedProjectionActivity.class)
                .putExtra(ParkedProjectionActivity.EXTRA_LYRICS_TOGGLE, true);
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class, intent).setup()) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2));
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED,
                    controller.get().selectedContentMode());
            assertEquals(ParkedProjectionActivity.CONTENT_MODE_VERIFIED,
                    context.getSharedPreferences("projection_content_mode_v1", 0)
                            .getInt("content_mode", -1));
        }
    }

    @Test public void systemDismissalRebuildsWindowInsteadOfEndingProjection() {
        // When the map exits, the system may dismiss our Presentation. The session must survive
        // and rebuild the same window, not flip to "stopped" and leave the cluster empty.
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            start(output, id);
            android.app.Presentation first = output.presentation();
            assertNotNull(first);
            first.dismiss();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue("session must be recovering, not stopped", output.isActive());

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(900));
            assertTrue("window must be rebuilt after system dismissal", output.isShowing());
            assertNotSame(first, output.presentation());
            assertEquals(id, output.displayId());
            assertTrue(output.isActive());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void displayRemovalAndReturnRebuildsProjection() {
        // A map exit can remove Display 2 briefly. The session stays wanted, waits, then projects
        // again once the cluster display returns.
        int id = candidate();
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        int replacement = -1;
        try {
            output.setActivationMode(ParkedProjectionOutput.MODE_CLASSIC_DIRECT);
            start(output, id);
            ShadowDisplayManager.removeDisplay(id);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(output.isShowing());
            assertTrue("session must wait for the display", output.isActive());
            assertTrue(output.isRecovering());

            // Re-add a presentation display; it may get a new id after the original was removed.
            replacement = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
            Display display = RuntimeEnvironment.getApplication()
                    .getSystemService(DisplayManager.class).getDisplay(replacement);
            Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5));
            assertTrue(output.message(), output.isShowing());
            assertFalse(output.isRecovering());
            assertEquals(replacement, output.displayId());
        } finally {
            output.close();
            if (replacement >= 0) ShadowDisplayManager.removeDisplay(replacement);
        }
    }

    private static int candidate() {
        // addDisplay's integer is the display TYPE, not flags; 2 is framework TYPE_HDMI.
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
        Display display = RuntimeEnvironment.getApplication().getSystemService(DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        return id;
    }

    private static void start(ParkedProjectionOutput output, int id) {
        boolean started = output.start(id, true);
        assertTrue(output.message(), started);
    }

    private static Button findButton(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = findButton(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
