package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import android.hardware.display.DisplayManager;
import android.view.Display;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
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
 * The matrix exists so one vehicle trip answers the channel, cold-start and map-conflict questions.
 * These tests lock the two things that would silently invalidate that: which channels run in which
 * order, and how the artifacts are read back into a verdict.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ProjectionExperimentTest {
    @After public void clearSession() { ProjectionSession.resetForTest(); }

    @Test public void exportedLauncherForwardsTheMatrixAndDoesNotArmTheParkedDialog() {
        // ParkedProjectionActivity is not exported, so `am start` on it is denied by the system:
        // the matrix script used to target it directly and could never start. The exported
        // launcher has to forward the flags, and must not pass TARGET_DISPLAY, which would put the
        // parked confirmation dialog in front of the matrix.
        android.content.Intent direct = new android.content.Intent(
                RuntimeEnvironment.getApplication(), SceneAssistantActivity.class)
                .putExtra(SceneAssistantActivity.EXTRA_AUTO_DIRECT, true)
                .putExtra(ProjectionExperiment.EXTRA_EXPERIMENT, true)
                .putExtra(ProjectionExperiment.EXTRA_STAGE_MS, 7000);
        try (ActivityController<SceneAssistantActivity> controller =
                Robolectric.buildActivity(SceneAssistantActivity.class, direct).create()) {
            android.content.Intent next = Shadows.shadowOf(controller.get()).getNextStartedActivity();
            assertNotNull(next);
            assertEquals(ParkedProjectionActivity.class.getName(), next.getComponent().getClassName());
            assertTrue(next.getBooleanExtra(ProjectionExperiment.EXTRA_EXPERIMENT, false));
            assertEquals(7000, next.getIntExtra(ProjectionExperiment.EXTRA_STAGE_MS, 0));
            assertEquals(0, next.getIntExtra(ParkedProjectionActivity.EXTRA_TARGET_DISPLAY, 0));
        }
    }

    @Test public void remoteControlStillAsksForTheParkedConfirmation() {
        android.content.Intent direct = new android.content.Intent(
                RuntimeEnvironment.getApplication(), SceneAssistantActivity.class)
                .putExtra(SceneAssistantActivity.EXTRA_AUTO_DIRECT, true);
        try (ActivityController<SceneAssistantActivity> controller =
                Robolectric.buildActivity(SceneAssistantActivity.class, direct).create()) {
            android.content.Intent next = Shadows.shadowOf(controller.get()).getNextStartedActivity();
            assertNotNull(next);
            assertEquals(2, next.getIntExtra(ParkedProjectionActivity.EXTRA_TARGET_DISPLAY, 0));
            assertFalse(next.getBooleanExtra(ProjectionExperiment.EXTRA_EXPERIMENT, false));
        }
    }

    @Test public void planRunsTheLightChainColdThenWarmAndOnlyTheFullChainClaimsNavigation() {
        List<ProjectionExperiment.Stage> plan = ProjectionExperiment.plan();
        assertEquals(4, plan.size());
        assertEquals("dim_light_cold", plan.get(0).name);
        assertEquals(ParkedProjectionOutput.MODE_DIM_LIGHT, plan.get(0).mode);
        assertEquals("dim_light_warm", plan.get(1).name);
        assertEquals(ParkedProjectionOutput.MODE_DIM_LIGHT, plan.get(1).mode);
        assertEquals("dim_full", plan.get(2).name);
        assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, plan.get(2).mode);
        assertEquals("classic_direct", plan.get(3).name);
        assertEquals(ParkedProjectionOutput.MODE_CLASSIC_DIRECT, plan.get(3).mode);
        // The whole point of the light channel: it must never claim the map's navigation source.
        assertFalse(plan.get(0).navigationDomain());
        assertFalse(plan.get(1).navigationDomain());
        assertTrue(plan.get(2).navigationDomain());
        assertFalse(plan.get(3).navigationDomain());
        assertEquals("dim_light_presentation_only", plan.get(0).channel());
        assertEquals("official_dim_activation", plan.get(2).channel());
        assertEquals("classic_direct_no_dim", plan.get(3).channel());
    }

    @Test public void verdictSeparatesColdStartFromChannelAndFlagsNavigationClaims() throws Exception {
        JSONArray stages = new JSONArray()
                .put(stage("dim_light_cold", false, "dim_calls_complete", false))
                .put(stage("dim_light_warm", true, "dim_calls_complete", false))
                .put(stage("dim_full", true, "dim_calls_complete", true))
                .put(stage("classic_direct", true, "no_dim_call", false));
        JSONObject verdict = ProjectionExperiment.verdict(stages);

        assertTrue(verdict.getBoolean("dim_light_window_present_proxy"));
        // Cold failed while warm succeeded: the cold start is the suspect, not the channel.
        assertTrue(verdict.getBoolean("dim_light_cold_start_regression"));
        assertTrue(verdict.getBoolean("dim_full_window_present_proxy"));
        assertTrue(verdict.getBoolean("classic_window_present_in_app_only"));
        assertEquals(1, verdict.getJSONArray("stages_claiming_navigation_source").length());
        assertEquals("dim_full",
                verdict.getJSONArray("stages_claiming_navigation_source").getString(0));
        assertTrue(verdict.getBoolean("map_conflict_structural"));
        // A window inside the app is never a physical result.
        assertFalse(verdict.getBoolean("physical_cluster_verified"));
        JSONObject cold = verdict.getJSONObject("per_channel").getJSONObject("dim_light_cold");
        assertFalse(cold.getBoolean("window_showing_at_late_sample"));
        assertTrue(cold.getBoolean("dim_chain_completed"));
    }

    @Test public void stillActivatingIsReportedAsInconclusiveNotAsFailure() throws Exception {
        JSONArray stages = new JSONArray()
                .put(stage("dim_light_cold", false, "enabling_presentation_switch", false));
        JSONObject cold = ProjectionExperiment.verdict(stages)
                .getJSONObject("per_channel").getJSONObject("dim_light_cold");
        assertFalse(cold.getBoolean("window_showing_at_late_sample"));
        assertFalse(cold.getBoolean("dim_chain_completed"));
        // A short dwell that ends mid-activation must not be read as "the channel does not work".
        assertTrue(cold.getBoolean("dim_inconclusive_still_activating"));
    }

    @Test public void runningTheMatrixWritesEveryStageAndLeavesNoWindowBehind() throws Exception {
        int display = candidate();
        android.content.Intent intent = new android.content.Intent(
                RuntimeEnvironment.getApplication(), ParkedProjectionActivity.class)
                .putExtra(ProjectionExperiment.EXTRA_STAGE_MS, 700);
        try (ActivityController<ParkedProjectionActivity> controller =
                Robolectric.buildActivity(ParkedProjectionActivity.class, intent).setup()) {
            ParkedProjectionActivity activity = controller.get();
            // The matrix is about channels, not signals: keep the read-only vehicle session out of
            // it so the stage timings only measure DIM activation and the window.
            android.widget.CheckBox reference = activity.findViewById(R.id.projection_reference_toggle);
            if (reference != null) reference.setChecked(false);
            activity.startExperiment(display);
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(12_000));

            File directory = newestExperimentDirectory(activity);
            assertNotNull(directory);
            JSONObject report = new JSONObject(new String(
                    Files.readAllBytes(new File(directory, "experiment.json").toPath()),
                    StandardCharsets.UTF_8));
            assertEquals(4, report.getInt("stage_count"));
            JSONArray stages = report.getJSONArray("stages");
            assertEquals(4, stages.length());
            for (int i = 0; i < stages.length(); i++) {
                JSONObject stage = stages.getJSONObject(i);
                assertEquals(ProjectionExperiment.plan().get(i).name, stage.getString("name"));
                assertEquals(ProjectionExperiment.plan().get(i).mode, stage.getInt("activation_mode"));
                assertEquals(ProjectionExperiment.plan().get(i).navigationDomain(),
                        stage.getBoolean("requested_navigation_domain"));
                // Every stage leaves its own file, so a half-done run is still readable evidence.
                assertTrue(new File(directory, String.format("stage-%02d-%s.json",
                        i + 1, stage.getString("name"))).isFile());
            }
            String classicChannel = stages.getJSONObject(3).getString("channel");
            assertEquals("classic_direct_no_dim", classicChannel);
            assertNull(activity.experimentForTest());
            assertFalse(activity.output().isShowing());
        } finally { ProjectionSession.resetForTest(); ShadowDisplayManager.removeDisplay(display); }
    }

    private static JSONObject stage(String name, boolean showing, String dimStage, boolean navDomain)
            throws Exception {
        JSONObject window = new JSONObject().put("presentation_showing", showing)
                .put("decor_shown", showing);
        JSONObject sample = new JSONObject().put("window", window)
                .put("output_is_showing", showing)
                .put("display", new JSONObject().put("exists", true).put("state", Display.STATE_ON))
                .put("reference", new JSONObject().put("frames", 0));
        if (!"no_dim_call".equals(dimStage))
            sample.put("dim", new JSONObject().put("stage", dimStage));
        return new JSONObject().put("name", name)
                .put("channel", name.startsWith("dim_full") ? "official_dim_activation"
                        : name.startsWith("dim_light") ? "dim_light_presentation_only"
                        : "classic_direct_no_dim")
                .put("requested_navigation_domain", navDomain)
                .put("early", sample)
                .put("late", sample);
    }

    private static File newestExperimentDirectory(android.content.Context context) {
        File root = new File(context.getExternalFilesDir(null), "experiments");
        File[] directories = root.listFiles(File::isDirectory);
        if (directories == null || directories.length == 0) return null;
        java.util.Arrays.sort(directories, java.util.Comparator
                .comparingLong(File::lastModified).reversed());
        return directories[0];
    }

    private static int candidate() {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
        Display display = RuntimeEnvironment.getApplication()
                .getSystemService(DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
        return id;
    }
}
