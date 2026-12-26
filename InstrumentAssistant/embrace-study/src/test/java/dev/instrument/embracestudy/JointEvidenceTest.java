package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import dev.instrument.diagnostics.DiagnosticFiles;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class JointEvidenceTest {
    @Test public void jointSessionRetainsNavigationWhenVehicleApiIsUnavailableAndSavesAllHistory() throws Exception {
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            start(page);
            await(() -> !page.isBusy() && page.sessionJson().contains("api_not_visible")
                    && page.sessionJson().contains("\"metadata_status\":\"collected\""));
            assertTrue(page.isActive());
            page.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0]).putExtra("redLightCountDownSeconds", 18));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            page.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0]).putExtra("redLightCountDownSeconds", 17));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            page.stop();
            await(() -> !page.isPersisting());
            JSONObject saved = new JSONObject(new DiagnosticFiles(page, "assistant-session.json").loadLatest());
            assertEquals(2, saved.getJSONArray("navigation_observations").length());
            assertEquals(1, saved.getJSONArray("vehicle_observations").length());
            assertTrue(saved.getBoolean("observations_are_historic"));
            assertFalse(saved.getBoolean("normal_instrument_output_verified"));
            assertTrue(saved.has("navigation_services"));
        }
    }

    @Test public void jointBackgroundStopsAndRecreationDoesNotStartAnotherProbe() throws Exception {
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            start(controller.get());
            controller.pause();
            assertFalse(controller.get().isActive());
            controller.get().stop();
            await(() -> !controller.get().isPersisting());
            controller.resume();
            controller.recreate();
            assertFalse(controller.get().isActive());
        }
    }

    @Test public void jsonLightArraysAndTmcSegmentsRetainOnlyBoundedKnownNumericFields() throws Exception {
        JSONObject report = NavigationMessageProbe.observe(new Intent(NavigationMessageProbe.ACTIONS[0]).putExtra("json",
                "{\"protocolId\":80194,\"data\":{\"data\":[{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":22,"
                        + "\"dir\":1,\"destination\":\"PRIVATE\"}],\"tmcInfoList\":[{\"status\":3,\"distance\":120,\"latitude\":30}]}}"));
        String text = report.toString();
        assertTrue(text.contains("22"));
        assertTrue(text.contains("120"));
        assertFalse(text.contains("PRIVATE"));
        assertFalse(text.contains("latitude"));
        assertFalse(report.getBoolean("live_traffic_connected"));
    }

    @Test public void retainedNavigationMessagesAreBoundedWithoutInventedCountdown() throws Exception {
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            start(page);
            for (int i = 0; i < 25; i++) {
                page.sendBroadcast(new Intent(NavigationMessageProbe.ACTIONS[0]).putExtra("trafficLightStatus", i));
                Shadows.shadowOf(Looper.getMainLooper()).idle();
            }
            JSONObject session = new JSONObject(page.sessionJson());
            assertEquals(16, session.getJSONArray("navigation_observations").length());
            assertEquals(25, session.getJSONArray("navigation_observations").getJSONObject(15).getInt("messages_observed"));
            assertEquals(25, session.getJSONObject("broadcast_action_counts").getInt(NavigationMessageProbe.ACTIONS[0]));
            assertTrue(session.getBoolean("broadcast_history_truncated"));
            page.stop();
        }
    }

    @Test public void projectionEvidenceCannotGrowUnboundedOrRestoreOutput() throws Exception {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        for (int i = 0; i < 40; i++) AssistantEvidence.projection(context, new JSONObject().put("x_px", i));
        assertEquals(12, AssistantEvidence.projections(context).length());
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            assertEquals(12, new JSONObject(controller.get().sessionJson()).getJSONArray("projection_observations").length());
            assertFalse(controller.get().isActive());
        }
    }
    @Test public void stoppedJointExportIncludesStageHistoryAndRecoveryWithoutStartingOutput() throws Exception {
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            start(page);
            await(() -> page.sessionJson().contains("api_not_visible") && !page.isBusy());
            page.stop();
            await(() -> !page.isPersisting());
            JSONObject saved = new JSONObject(new DiagnosticFiles(page, "assistant-session.json").loadLatest());
            assertEquals(2, saved.getInt("schema_version"));
            assertEquals(1, saved.getInt("connection_evidence_version"));
            assertTrue(saved.getBoolean("bounded_connection_recovery"));
            assertFalse(saved.getBoolean("automatic_projection_restore"));
            assertTrue(saved.getJSONObject("vehicle_subscription").getJSONObject("connection").getJSONObject("trace")
                    .getJSONArray("events").length() > 0);
            assertTrue(saved.getJSONObject("navigation_json_subscription").has("recovery"));
            assertEquals("stopped", saved.getJSONObject("vehicle_connection_summary")
                    .getJSONObject("recovery").getString("state"));
            assertTrue(saved.getJSONObject("vehicle_connection_summary")
                    .getJSONObject("recovery").isNull("retry_in_ms"));
            assertFalse(saved.getBoolean("normal_instrument_output_verified"));
        }
    }

    @Test public void dimDiagnosticRunsWithoutProjectionAndPersistsConnectionTrace() throws Exception {
        android.content.Context context = org.robolectric.RuntimeEnvironment.getApplication();
        Intent intent = new Intent(context, DataConnectionActivity.class)
                .putExtra(DataConnectionActivity.EXTRA_DIM_DIAGNOSTIC, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try (ActivityController<DataConnectionActivity> controller =
                Robolectric.buildActivity(DataConnectionActivity.class, intent).setup()) {
            DataConnectionActivity page = controller.get();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull("no parked confirmation dialog", page.confirmation());
            await(() -> page.sessionJson().contains("\"connection_only\":true"));
            assertFalse(page.isActive());
            await(() -> !page.isPersisting());
            JSONObject saved = new JSONObject(new DiagnosticFiles(page, "assistant-session.json").loadLatest());
            assertTrue(saved.getJSONObject("dim_diagnostic").getBoolean("result_success"));
            assertTrue(saved.getJSONArray("dim_diagnostics").length() > 0);
            assertEquals(3, saved.getInt("test_mode"));
            assertFalse(saved.getBoolean("normal_instrument_output_verified"));
        }
    }

    private static void start(DataConnectionActivity page) {
        assertNull("no parked confirmation dialog", page.confirmation());
        find(page.findViewById(android.R.id.content), page.getString(R.string.data_joint)).performClick();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void await(java.util.function.BooleanSupplier ready) throws Exception {
        long until = System.nanoTime() + 10_000_000_000L;
        do {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (ready.getAsBoolean()) return;
            Thread.sleep(10);
        } while (System.nanoTime() < until);
        fail("Background operation did not finish");
    }

    private static Button find(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = find(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
