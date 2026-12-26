package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.os.Looper;
import dev.instrument.diagnostics.DiagnosticFiles;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SessionAssessmentTest {
    @Test public void navigationOnlyReportRetainsSeparateProjectionCallbacksWithoutInventingMainReads() throws Exception {
        JSONObject sensors = VehicleReferenceTest.report(VehicleReferenceTest.sample("SENSOR_TYPE_RPM", 713, 100)
                .put("support", "active").put("callback", new JSONObject().put("count", 36141)));
        JSONObject entry = new JSONObject().put("observed_wall_ms", 200).put("reference_vehicle_report", sensors);
        JSONObject result = SessionAssessment.collect(new JSONObject().put("test_mode", 1)
                .put("started_wall_ms", 100).put("projection_observations", new JSONArray().put(entry).put(entry)));
        assertFalse(result.getBoolean("main_session_vehicle_requested"));
        assertEquals(0, result.getInt("slots_with_callback_observations"));
        assertEquals(1, result.getInt("projection_slots_with_callback_observations"));
        assertEquals(36141, result.getJSONArray("projection_signal_slots").getJSONObject(2)
                .getInt("maximum_callback_count_in_projection_snapshots"));
        assertFalse(result.getJSONArray("missing_or_limited").toString().contains("vehicle_read_pass_missing"));
        assertFalse(result.getBoolean("vehicle_integration_verified"));
    }
    @Test public void gettersAndBroadcastsAloneNeverProveLiveConnection() throws Exception {
        JSONObject report = new JSONObject().put("started_wall_ms", 100).put("started_elapsed_ms", 50)
                .put("stopped_elapsed_ms", 100).put("metadata_status", "collected")
                .put("navigation_messages_observed", 99)
                .put("vehicle_observations", new JSONArray().put(new JSONObject().put("signals",
                        new JSONArray().put(new JSONObject().put("field", VehicleSensorProbe.SIGNALS[0])
                                .put("status", "raw_returned_unverified").put("raw_value", 0)))));
        JSONObject result = SessionAssessment.collect(report);
        assertFalse(result.getBoolean("vehicle_integration_verified"));
        assertEquals(0, result.getInt("slots_with_callback_observations"));
        assertTrue(result.getJSONArray("missing_or_limited").toString().contains("no_authenticated_navigation"));
        assertEquals(10, result.getJSONArray("signal_slots").length());
        assertTrue(result.getJSONArray("missing_or_limited").toString().contains("vehicle_units_and_source_freshness_not_verified"));
        assertTrue(result.getJSONArray("missing_or_limited").toString().contains("oem_warning_coexistence_not_verified"));
        assertEquals(1, result.getJSONArray("signal_slots").getJSONObject(0).getInt("cached_reads_returned"));
    }

    @Test public void callbackMaxIsNotDoubleCountedAndOldPositionIsNotCurrent() throws Exception {
        JSONObject sample = new JSONObject().put("field", VehicleSensorProbe.SIGNALS[0])
                .put("status", "permission_denied").put("callback", new JSONObject().put("count", 4));
        JSONObject pass = new JSONObject().put("signals", new JSONArray().put(sample));
        JSONObject result = SessionAssessment.collect(new JSONObject().put("started_wall_ms", 500)
                .put("vehicle_observations", new JSONArray().put(pass).put(pass))
                .put("projection_observations", new JSONArray().put(new JSONObject().put("observed_wall_ms", 499))));
        assertEquals(4, result.getJSONArray("signal_slots").getJSONObject(0)
                .getInt("maximum_callback_count_in_retained_passes"));
        assertEquals(0, result.getInt("projection_records_after_session_start"));
        assertEquals("permission_denied", result.getJSONArray("signal_slots").getJSONObject(0).getString("status"));
    }

    @Test public void carSignalFallbackReflectsReadOnlyProbeWithoutClaimingConnection() throws Exception {
        assertEquals("not_implemented_metadata_only", SessionAssessment.carSignalFallback(null));
        JSONObject probe = new JSONObject().put("implemented", true).put("stage", "receiving_read_only")
                .put("callbacks_received", 0);
        assertEquals("read_only_probe_registered_no_callback", SessionAssessment.carSignalFallback(probe));
        probe.put("callbacks_received", 3);
        assertEquals("read_only_probe_callbacks_observed_unverified", SessionAssessment.carSignalFallback(probe));
        probe.put("stage", "permission_denied").put("callbacks_received", 0);
        assertEquals("read_only_probe_permission_denied", SessionAssessment.carSignalFallback(probe));
        JSONObject report = new JSONObject().put("started_wall_ms", 100).put("test_mode", 1)
                .put("car_signal_probe", new JSONObject().put("implemented", true)
                        .put("stage", "receiving_read_only").put("callbacks_received", 2));
        JSONObject result = SessionAssessment.collect(report);
        assertEquals("read_only_probe_callbacks_observed_unverified", result.getString("car_signal_fallback"));
        assertFalse(result.getBoolean("vehicle_integration_verified"));
    }

    @Test public void savingFreshPageMergesPositionIntoPreviousSessionWithoutEmptyOverwrite() throws Exception {
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            JSONObject previous = new JSONObject().put("schema_version", 2).put("scope_package", page.getPackageName())
                    .put("started_wall_ms", 100).put("vehicle_observations", new JSONArray().put(new JSONObject().put("stage", "test")))
                    .put("navigation_observations", new JSONArray().put(new JSONObject().put("messages", 3)));
            DiagnosticFiles files = new DiagnosticFiles(page, "assistant-session.json");
            files.saveLatest(previous.toString());
            AssistantEvidence.projection(page, new JSONObject().put("observed_wall_ms", 150).put("x_px", 20));
            JSONObject merged = new JSONObject(page.reportForWrite(page.sessionJson()));
            assertEquals(1, merged.getJSONArray("vehicle_observations").length());
            assertEquals(1, merged.getJSONArray("navigation_observations").length());
            assertEquals(1, merged.getJSONObject("analysis_checklist").getInt("projection_records_after_session_start"));
            assertEquals(previous.toString(), files.loadLatest());
            assertFalse(page.isActive());
        }
    }

    @Test public void emptySessionCannotBeSavedWithoutPriorJointReport() throws Exception {
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            assertThrows(java.io.IOException.class, () -> page.reportForWrite(page.sessionJson()));
        }
    }

    @Test public void earlySensorFailureStillPersistsMetadataAfterWorkerCompletion() throws Exception {
        try (ActivityController<DataConnectionActivity> controller = Robolectric.buildActivity(DataConnectionActivity.class).setup()) {
            DataConnectionActivity page = controller.get();
            DataConnectionTest.begin(page, R.string.data_vehicle);
            long until = System.nanoTime() + 10_000_000_000L;
            do {
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                if (!page.isActive() && !page.isPersisting()) break;
                Thread.sleep(10);
            } while (System.nanoTime() < until);
            JSONObject saved = new JSONObject(new DiagnosticFiles(page, "assistant-session.json").loadLatest());
            assertEquals("collected", saved.getString("metadata_status"));
            assertTrue(saved.has("assistant_compatibility"));
            assertTrue(saved.has("report_identity"));
            assertTrue(saved.has("analysis_checklist"));
        }
    }
}
