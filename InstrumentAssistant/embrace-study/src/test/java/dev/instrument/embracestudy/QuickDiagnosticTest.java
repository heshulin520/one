package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class QuickDiagnosticTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void failureStageIsActionableWithoutReadingFullTrace() throws Exception {
        JSONObject evidence = new JSONObject()
                .put("result_success", false)
                .put("dim_menu_loaded", false)
                .put("navi_interaction_loaded", false)
                .put("connected_callback", false)
                .put("shared_trace", new JSONArray()
                        .put(new JSONObject().put("event", "class_lookup_started"))
                        .put(new JSONObject().put("event", "class_or_create_failed")));
        assertEquals("E01_OEM_CLASS_OR_CREATE",
                ParkedProjectionActivity.quickStageCode(evidence));
    }

    @Test public void callbackTimeoutHasDirectStageCode() throws Exception {
        JSONObject evidence = new JSONObject()
                .put("result_success", false)
                .put("dim_menu_loaded", true)
                .put("navi_interaction_loaded", true)
                .put("connected_callback", false)
                .put("shared_trace", new JSONArray());
        assertEquals("E08_CONNECT_TIMEOUT",
                ParkedProjectionActivity.quickStageCode(evidence));
    }

    @Test public void classLookupTraceDoesNotHideConnectionTimeout() throws Exception {
        JSONObject evidence = new JSONObject()
                .put("result_success", false)
                .put("class_loaded", true)
                .put("interaction_created", true)
                .put("dim_menu_loaded", true)
                .put("navi_interaction_loaded", true)
                .put("connected_callback", false)
                .put("shared_trace", new JSONArray()
                        .put(new JSONObject().put("event", "class_lookup_started"))
                        .put(new JSONObject().put("event", "connect_called")));
        assertEquals("E08_CONNECT_TIMEOUT",
                ParkedProjectionActivity.quickStageCode(evidence));
    }

    @Test public void alternateTransportVisibleHasActionableStageCode() throws Exception {
        JSONObject evidence = new JSONObject()
                .put("result_success", false)
                .put("dim_menu_loaded", true)
                .put("navi_interaction_loaded", true)
                .put("connected_callback", false)
                .put("shared_trace", new JSONArray())
                .put("oneos_bind_probe", new JSONObject().put("binder_connected", true));
        assertEquals("E10_ALT_CHANNEL_VISIBLE",
                ParkedProjectionActivity.quickStageCode(evidence));
    }

    @Test public void quickReportKeepsProjectionAndDimEvidenceInOneFile() throws Exception {
        JSONObject evidence = new JSONObject()
                .put("result_success", true)
                .put("connected_callback", true)
                .put("physical_dim_verified", false);
        JSONArray projection = new JSONArray()
                .put(new JSONObject().put("event", "dim_activation_started"));
        JSONObject report = ParkedProjectionActivity.buildQuickReport(
                context, evidence, projection, true);

        assertEquals(2, report.getInt("schema_version"));
        assertEquals(4, report.getInt("test_mode"));
        assertTrue(report.getBoolean("quick_flow"));
        assertEquals("OK_CONNECTED", report.getString("quick_stage_code"));
        assertEquals(1, report.getJSONArray("projection_observations").length());
        assertFalse(report.getBoolean("normal_instrument_output_verified"));
        assertTrue(report.has("analysis_checklist"));
    }

    @Test public void officialControlResultTakesPrecedenceWhenOptedIn() throws Exception {
        JSONObject evidence = new JSONObject()
                .put("protocol_control_opt_in", true)
                .put("dim_protocol_activation", new JSONObject()
                        .put("success", true)
                        .put("set_navi_mode", 3))
                .put("result_success", true);
        assertEquals("OK_OFFICIAL_CONTROL",
                ParkedProjectionActivity.quickStageCode(evidence));

        JSONObject failed = new JSONObject()
                .put("protocol_control_opt_in", true)
                .put("dim_protocol_activation", new JSONObject()
                        .put("success", false)
                        .put("error", "NoSuchMethodException"));
        assertEquals("E11_OFFICIAL_CONTROL_FAILED",
                ParkedProjectionActivity.quickStageCode(failed));

        JSONObject notOptedIn = new JSONObject()
                .put("protocol_control_opt_in", false)
                .put("dim_protocol_activation", new JSONObject().put("success", false))
                .put("result_success", true);
        assertEquals("OK_CONNECTED",
                ParkedProjectionActivity.quickStageCode(notOptedIn));
    }
}
