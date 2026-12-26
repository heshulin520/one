package dev.instrument.embracestudy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Analysis completeness is separate from proving a signal or a physical output correct. */
final class SessionAssessment {
    private SessionAssessment() {}

    /** Reflect the read-only probe without ever claiming a live vehicle connection. */
    static String carSignalFallback(JSONObject probe) {
        if (probe == null || !probe.optBoolean("implemented")) return "not_implemented_metadata_only";
        int callbacks = probe.optInt("callbacks_received", 0);
        if (callbacks > 0) return "read_only_probe_callbacks_observed_unverified";
        String stage = probe.optString("stage", "");
        if ("receiving_read_only".equals(stage)) return "read_only_probe_registered_no_callback";
        return "read_only_probe_" + (stage.isEmpty() ? "attempted" : stage);
    }

    private static String dimModeSwitch(JSONObject report) {
        JSONObject dim = report.optJSONObject("dim_diagnostic");
        if (dim == null) return "not_attempted_read_only_metadata";
        if (dim.optBoolean("result_success")) return "dial_activation_callback_observed_not_verified";
        if (dim.has("dim_binder_probe") || dim.has("oneos_bind_probe"))
            return "read_only_transport_probe_only_no_mode_switch";
        return "not_attempted_read_only_metadata";
    }

    private static JSONObject dimTransport(JSONObject report) throws JSONException {
        JSONObject dim = report.optJSONObject("dim_diagnostic");
        JSONObject binder = dim == null ? null : dim.optJSONObject("dim_binder_probe");
        JSONObject oneOs = dim == null ? null : dim.optJSONObject("oneos_bind_probe");
        String binderState = binder == null ? "not_observed"
                : binder.optBoolean("service_resolved") ? "interface_visible_only" : "not_resolved";
        String oneOsState = oneOs == null ? "not_observed"
                : oneOs.optBoolean("binder_connected") ? "interface_visible_only"
                : "not_bound:" + oneOs.optString("failure");
        return new JSONObject()
                .put("dimprotocol_binder", binderState)
                .put("oneOS_api_binder", oneOsState)
                .put("call_method_attempted", false)
                .put("physical_dim_verified", false);
    }

    static JSONObject collect(JSONObject report) throws JSONException {
        JSONArray missing = new JSONArray(), slots = new JSONArray();
        if (!report.has("started_wall_ms")) missing.put("vehicle_navigation_session_not_run");
        if (!"collected".equals(report.optString("metadata_status"))) missing.put("assistant_metadata_missing");
        long duration = report.has("stopped_elapsed_ms")
                ? Math.max(0, report.optLong("stopped_elapsed_ms") - report.optLong("started_elapsed_ms")) : 0;
        if (report.has("started_wall_ms") && duration < 29_500) missing.put("session_shorter_than_30_seconds");
        JSONArray passes = report.optJSONArray("vehicle_observations");
        int passCount = passes == null ? 0 : passes.length();
        boolean vehicleRequested = report.optInt("test_mode", -1) != 1;
        if (vehicleRequested && passCount == 0) missing.put("vehicle_read_pass_missing");
        int observedCallbacks = 0;
        for (String field : VehicleSensorProbe.SIGNALS) {
            JSONObject last = null;
            int callbacks = 0, rawReads = 0;
            for (int p = 0; p < passCount; p++) {
                JSONObject pass = passes.optJSONObject(p);
                JSONArray samples = pass == null ? null : pass.optJSONArray("signals");
                if (samples == null) continue;
                for (int s = 0; s < samples.length(); s++) {
                    JSONObject sample = samples.optJSONObject(s);
                    if (sample == null || !field.equals(sample.optString("field"))) continue;
                    last = sample;
                    if ("raw_returned_unverified".equals(sample.optString("status"))) rawReads++;
                    JSONObject callback = sample.optJSONObject("callback");
                    if (callback != null) callbacks = Math.max(callbacks, callback.optInt("count"));
                }
            }
            if (callbacks > 0) observedCallbacks++;
            JSONObject slot = new JSONObject().put("field", field).put("cached_reads_returned", rawReads)
                    .put("maximum_callback_count_in_retained_passes", callbacks)
                    .put("status", last == null ? "no_slot_observation" : last.optString("status"))
                    .put("support", last == null ? JSONObject.NULL : last.opt("support"))
                    .put("subscription_status", last == null ? JSONObject.NULL : last.opt("subscription_status"))
                    .put("unit_verified", false).put("physical_signal_verified", false);
            if (last != null && last.has("sensor_id")) slot.put("sensor_id", last.opt("sensor_id"));
            slots.put(slot);
        }
        JSONObject vehicle = report.optJSONObject("vehicle_subscription");
        JSONObject nav = report.optJSONObject("navigation_json_subscription");
        JSONObject carSignal = report.optJSONObject("car_signal_probe");
        int messages = nav == null ? 0 : nav.optInt("messages");
        int lights = nav == null ? 0 : nav.optInt("valid_light_updates");
        int guides = nav == null ? 0 : nav.optInt("valid_guidance_updates");
        if (vehicleRequested && observedCallbacks == 0) missing.put("no_vehicle_callback_in_retained_passes");
        if (messages == 0) missing.put("no_authenticated_navigation_json_message");
        if (lights == 0) missing.put("no_decoded_traffic_light_update_not_proof_of_no_support");
        if (guides == 0) missing.put("no_decoded_turn_guidance_update_not_proof_of_no_support");
        int currentProjection = 0;
        JSONArray projections = report.optJSONArray("projection_observations");
        JSONArray projectionSlots = new JSONArray();
        int projectionCallbacks = 0;
        if (projections != null && report.has("started_wall_ms")) {
            for (int i = 0; i < projections.length(); i++) {
                JSONObject entry = projections.optJSONObject(i);
                if (entry != null && entry.optLong("observed_wall_ms", -1) >= report.optLong("started_wall_ms"))
                    currentProjection++;
            }
        }
        for (String field : VehicleSensorProbe.SIGNALS) {
            int maximum = 0;
            String support = "";
            if (projections != null) {
                for (int p = 0; p < projections.length(); p++) {
                    JSONObject entry = projections.optJSONObject(p);
                    JSONObject sensors = entry == null ? null : entry.optJSONObject("reference_vehicle_report");
                    JSONArray samples = sensors == null ? null : sensors.optJSONArray("signals");
                    if (samples == null) continue;
                    for (int s = 0; s < samples.length(); s++) {
                        JSONObject sample = samples.optJSONObject(s);
                        if (sample == null || !field.equals(sample.optString("field"))) continue;
                        support = sample.optString("support");
                        JSONObject callback = sample.optJSONObject("callback");
                        if (callback != null) maximum = Math.max(maximum, callback.optInt("count"));
                    }
                }
            }
            if (maximum > 0) projectionCallbacks++;
            projectionSlots.put(new JSONObject().put("field", field).put("support", support)
                    .put("maximum_callback_count_in_projection_snapshots", maximum)
                    .put("historical_observation_only", true).put("physical_signal_verified", false));
        }
        if (currentProjection == 0) missing.put("no_projection_record_after_this_session_started");
        missing.put("vehicle_units_and_source_freshness_not_verified");
        missing.put("traffic_source_timestamp_not_verified");
        missing.put("oem_warning_coexistence_not_verified");
        return new JSONObject().put("session_duration_ms", duration).put("retained_vehicle_passes", passCount)
                .put("signal_slots", slots).put("slots_with_callback_observations", observedCallbacks)
                .put("main_session_vehicle_requested", vehicleRequested)
                .put("projection_signal_slots", projectionSlots)
                .put("projection_slots_with_callback_observations", projectionCallbacks)
                .put("projection_callback_scope", "Separate historical projection sessions; not current main-session telemetry")
                .put("vehicle_stage", vehicle == null ? "not_observed" : vehicle.optString("stage"))
                .put("vehicle_failure", vehicle == null ? "" : vehicle.optString("failure"))
                .put("navigation_stage", nav == null ? "not_observed" : nav.optString("stage"))
                .put("navigation_last_failure", nav == null ? "" : nav.optString("last_failure"))
                .put("authenticated_navigation_messages", messages).put("decoded_light_updates", lights)
                .put("decoded_guidance_updates", guides)
                .put("untrusted_broadcast_messages", report.optInt("navigation_messages_observed"))
                .put("projection_records_after_session_start", currentProjection)
                .put("missing_or_limited", missing).put("vehicle_integration_verified", false)
                .put("traffic_source_verified", false).put("oem_warning_coexistence_verified", false)
                .put("car_signal_fallback", carSignalFallback(carSignal))
                .put("dim_mode_switch", dimModeSwitch(report))
                .put("dim_transport", dimTransport(report))
                .put("light_sdk_source", "not_implemented")
                .put("callback_counts_limit", "Maximum within retained passes, not total across reconnect generations");
    }
}
