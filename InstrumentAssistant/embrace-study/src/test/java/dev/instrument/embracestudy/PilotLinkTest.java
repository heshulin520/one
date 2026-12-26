package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.hardware.display.DisplayManager;
import android.os.Looper;
import android.view.Display;
import android.widget.Button;
import android.widget.TextView;
import java.time.Duration;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDisplayManager;

/**
 * v0.6.168: one-entry linkage with the separately installed closed-source 红绿灯领航 app.
 * The traffic-light data itself stays private to 领航; these tests only cover install detection,
 * the launcher intent, the persisted auto-start switch and the projection-start hook.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PilotLinkTest {
    @After public void clearSession() { ProjectionSession.resetForTest(); }

    private static Application app() { return RuntimeEnvironment.getApplication(); }

    private static void installPilot(String version) {
        PackageInfo info = new PackageInfo();
        info.packageName = PilotLink.PACKAGE;
        info.versionName = version;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = PilotLink.PACKAGE;
        info.applicationInfo.enabled = true;
        Shadows.shadowOf(app().getPackageManager()).installPackage(info);
    }

    @Test public void missingPilotIsNotInstalledAndCannotBeOpened() {
        assertFalse(PilotLink.installed(app()));
        assertEquals("", PilotLink.versionName(app()));
        assertFalse(PilotLink.open(app()));
        assertNull(shadowOf(app()).getNextStartedActivity());
    }

    @Test public void installedPilotReportsVersionAndOpensItsLauncherPage() {
        installPilot("3.1.2");
        assertTrue(PilotLink.installed(app()));
        assertEquals("3.1.2", PilotLink.versionName(app()));
        assertTrue(PilotLink.open(app()));
        Intent started = shadowOf(app()).getNextStartedActivity();
        assertNotNull(started);
        assertEquals(PilotLink.PACKAGE, started.getComponent().getPackageName());
        assertEquals("com.xlsyn.nav.feature.main.StartActivity",
                started.getComponent().getClassName());
        assertTrue("linking must launch from outside any activity",
                (started.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    @Test public void autoStartDefaultsOnAndPersistsOff() {
        assertTrue(PilotLink.autoStartEnabled(app()));
        PilotLink.setAutoStartEnabled(app(), false);
        assertFalse(PilotLink.autoStartEnabled(app()));
        PilotLink.setAutoStartEnabled(app(), true);
        assertTrue(PilotLink.autoStartEnabled(app()));
    }

    @Test public void linkTabShowsPilotCardAndPersistsTheAutoStartToggle() {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            SceneAssistantActivity activity = page.get();
            activity.show(2);
            TextView status = activity.findViewById(R.id.scene_pilot_status);
            Button open = activity.findViewById(R.id.scene_pilot_open);
            Button auto = activity.findViewById(R.id.scene_pilot_auto);
            assertNotNull("link tab must own the 领航 status line", status);
            assertNotNull("link tab must own the 领航 open/WeChat-login chip", open);
            assertNotNull("link tab must own the 领航 auto-start switch", auto);
            assertTrue("absent 领航 must be reported, not hidden",
                    status.getText().toString().contains("未检测到"));
            assertEquals(activity.getString(R.string.scene_pilot_auto_on),
                    auto.getText().toString());
            auto.performClick();
            assertFalse(PilotLink.autoStartEnabled(activity));
            assertEquals(activity.getString(R.string.scene_pilot_auto_off),
                    auto.getText().toString());
            auto.performClick();
            assertTrue(PilotLink.autoStartEnabled(activity));
            assertEquals(activity.getString(R.string.scene_pilot_auto_on),
                    auto.getText().toString());
            // Without 领航 installed the open chip must not invent an activity.
            open.performClick();
            assertNull(shadowOf(activity).getNextStartedActivity());
        }
    }

    private static int[] addProjectionDisplay() {
        // Robolectric hands out display ids from 1; the fixed projection target is display 2, so
        // consume the first id with a filler display and mark the second one as a presentation.
        int filler = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
        Display display = app().getSystemService(DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        return new int[] {filler, id};
    }

    private static void removeProjectionDisplay(int[] ids) {
        ShadowDisplayManager.removeDisplay(ids[1]);
        ShadowDisplayManager.removeDisplay(ids[0]);
    }

    @Test public void projectionStartLaunchesInstalledPilotThenReturnsToProjectionPage() {
        installPilot("3.1.2");
        int[] displays = addProjectionDisplay();
        assertEquals("fixture must land on the fixed projection display",
                OneTapProjectionActivity.TARGET_DISPLAY, displays[1]);
        try (ActivityController<OneTapProjectionActivity> page =
                Robolectric.buildActivity(OneTapProjectionActivity.class).setup()) {
            OneTapProjectionActivity activity = page.get();
            if (activity.confirmation() != null) activity.confirmation().dismiss();
            activity.startProjection();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(activity.output().message(), activity.output().isActive());
            Intent pilot = shadowOf(activity).getNextStartedActivity();
            assertNotNull("projection start must launch the installed 领航 app", pilot);
            assertEquals(PilotLink.PACKAGE, pilot.getComponent().getPackageName());
            assertEquals(PilotLink.LAUNCH_ACTIVITY, pilot.getComponent().getClassName());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1200));
            Intent back = shadowOf(activity).getNextStartedActivity();
            assertNotNull("the projection page must come back after 领航 launched", back);
            assertEquals(OneTapProjectionActivity.class.getName(),
                    back.getComponent().getClassName());
            assertTrue((back.getFlags() & Intent.FLAG_ACTIVITY_REORDER_TO_FRONT) != 0);
        } finally {
            removeProjectionDisplay(displays);
        }
    }

    @Test public void projectionStartSkipsPilotWhenAutoLinkIsOff() {
        installPilot("3.1.2");
        PilotLink.setAutoStartEnabled(app(), false);
        int[] displays = addProjectionDisplay();
        try (ActivityController<OneTapProjectionActivity> page =
                Robolectric.buildActivity(OneTapProjectionActivity.class).setup()) {
            OneTapProjectionActivity activity = page.get();
            if (activity.confirmation() != null) activity.confirmation().dismiss();
            activity.startProjection();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(activity.output().message(), activity.output().isActive());
            assertNull("switching auto-link off must not launch 领航",
                    shadowOf(activity).getNextStartedActivity());
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1200));
            assertNull("no return intent is needed when nothing was launched",
                    shadowOf(activity).getNextStartedActivity());
        } finally {
            removeProjectionDisplay(displays);
        }
    }
}
