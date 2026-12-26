package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import org.json.JSONArray;
import org.json.JSONObject;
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
public class CarCompatibilityTest {
    public static final class InitState { static boolean initialized; }
    public static final class PublicVehicleApi {
        static { InitState.initialized = true; }
        public void connect() { throw new AssertionError("Never invoke"); }
    }

    @Test public void runtimeReportIsScopedToAssistantAndDoesNotClaimIntegration() throws Exception {
        JSONObject report = CarCompatibility.collect(RuntimeEnvironment.getApplication());
        assertEquals("dev.instrument.embracestudy", report.getString("scope_package"));
        assertEquals(28, report.getInt("android_api"));
        assertFalse(report.getBoolean("vehicle_methods_invoked"));
        assertFalse(report.getBoolean("physical_output_attempted"));
        assertFalse(report.getBoolean("display_roles_verified"));
        assertFalse(report.getBoolean("live_vehicle_data_connected"));
        assertEquals(6, report.getJSONArray("apis").length());
    }

    @Test public void permissionsAreCheckedForOwnApplicationOnly() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        JSONArray states = CarCompatibility.collect(context).getJSONArray("permissions");
        assertEquals(7, states.length());
        for (int i = 0; i < states.length(); i++) {
            JSONObject state = states.getJSONObject(i);
            assertEquals(context.getPackageName(), state.getString("scope_package"));
            assertEquals(CarCompatibility.permissionState(context, state.getString("name")), state.getString("state"));
        }
    }

    @Test public void secondaryDisplayIsEnumeratedWithoutAssigningClusterRole() throws Exception {
        int id = ShadowDisplayManager.addDisplay("w1536dp-h640dp-mdpi");
        try {
            JSONArray displays = CarCompatibility.collect(RuntimeEnvironment.getApplication()).getJSONArray("displays");
            JSONObject added = null;
            for (int i = 0; i < displays.length(); i++) {
                assertEquals("unknown", displays.getJSONObject(i).getString("physical_role"));
                if (displays.getJSONObject(i).getInt("id") == id) added = displays.getJSONObject(i);
            }
            assertNotNull(added);
            assertEquals(1536, added.getInt("width"));
            assertEquals(640, added.getInt("height"));
        } finally { ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void visibleClassProbeDoesNotInitializeOrInvokeVehicleApi() {
        InitState.initialized = false;
        assertEquals("visible_metadata_only", CarCompatibility.classStatus(
                getClass().getName() + "$PublicVehicleApi", getClass().getClassLoader()));
        assertFalse(InitState.initialized);
    }

    @Test public void missingClassDoesNotImplyUnsupportedVehicle() {
        assertEquals("not_visible_in_app_classloader",
                CarCompatibility.classStatus("dev.missing.CarApi", getClass().getClassLoader()));
    }

    @Test public void brokenClassDependencyIsContained() {
        ClassLoader loader = new ClassLoader() {
            @Override public Class<?> loadClass(String name) {
                throw new NoClassDefFoundError("Missing optional dependency");
            }
        };
        assertEquals("metadata_unavailable", CarCompatibility.classStatus("optional.Car", loader));
    }

    @Test public void formattedReportSeparatesCarReferenceFromRuntimeAndKeepsWarnings() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        String text = CarCompatibility.format(context, CarCompatibility.collect(context));
        assertTrue(text.contains("当前设备"));
        assertTrue(text.contains("dev.instrument.embracestudy"));
        assertTrue(text.contains("不继承诊断助手"));
        assertTrue(text.contains("角色未确认"));
        assertTrue(text.contains("正式行车输出未启用"));
        assertTrue(text.contains("停车测试"));
        assertTrue(text.contains("当前检查结果以本设备为准"));
        assertTrue(text.contains("尚未接入"));
    }

    @Test public void activityCollectsAsynchronouslyAndRecollectsAfterRecreation() throws Exception {
        try (ActivityController<CarCompatibilityActivity> controller =
                Robolectric.buildActivity(CarCompatibilityActivity.class).setup()) {
            await(controller.get());
            assertTrue(controller.get().reportText().contains("当前设备"));
            controller.get().reload();
            await(controller.get());
            controller.recreate();
            await(controller.get());
            assertTrue(controller.get().reportText().contains("正式行车输出未启用"));
        }
    }

    @Test public void informationEntryDoesNotAlterThemeOrEnableOutput() {
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class).setup()) {
            StudyActivity screen = controller.get();
            screen.preview().setLyrics(true);
            screen.preview().setPlaying(false);
            Button info = findButton(screen.findViewById(android.R.id.content), "车机信息");
            assertNotNull(info);
            info.performClick();
            Intent intent = Shadows.shadowOf(screen).getNextStartedActivity();
            assertEquals(CarCompatibilityActivity.class.getName(), intent.getComponent().getClassName());
            assertTrue(screen.preview().isLyrics());
            assertTrue(screen.preview().isInset());
            assertFalse(screen.preview().isPlaying());
            assertFalse(screen.preview().fuelConsumption().hasReadings());
        }
    }

    private static void await(CarCompatibilityActivity screen) throws Exception {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (!screen.isLoaded() && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            Thread.sleep(10);
        }
        assertTrue("Compatibility page did not finish loading", screen.isLoaded());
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
