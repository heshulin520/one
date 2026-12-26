package dev.instrument.embracestudy;

import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Whitelisted diagnostic observations, never a trusted navigation provider. */
final class NavigationMessageProbe {
    static final String[] ACTIONS = {
        "AUTONAVI_STANDARD_BROADCAST_SEND",
        "AUTO_GUIDE_INFO_FOR_INTERNAL_WIDGET", "AUTO_STATUS_FOR_INTERNAL_WIDGET"
    };
    private static final String[] KEYS = {
        "KEY_TYPE", "keyType", "trafficLightStatus", "TRAFFIC_LIGHT_STATUS",
        "traffic_light_status", "redLightCountDownSeconds", "redLightCountdownSeconds",
        "greenLightLastSecond", "greenLightCountDownSeconds", "traffic_light_countdown",
        "dir", "direction", "trafficLightDir", "trafficLightDirection",
        "ICON", "ICON_TYPE", "SEG_REMAIN_DIS", "newIcon", "icon", "turnId",
        "segRemainDistance", "segRemainDis", "carDirection"
    };
    private static final String[] JSON_KEYS = {
        "protocolId", "trafficLightStatus", "redLightCountDownSeconds",
        "redLightCountdownSeconds", "greenLightLastSecond", "greenLightCountDownSeconds",
        "dir", "direction", "trafficLightDir", "trafficLightDirection",
        "redSeconds", "redCountDown", "countdown", "countDown", "greenSeconds",
        "greenLightCountdownSeconds", "trafficLightState",
        "newIcon", "icon", "turnId", "segRemainDistance", "segRemainDis", "carDirection"
    };
    private static final String[] CHILDREN = {
        "data", "trafficLights", "trafficLight", "lights", "lightsData", "tmcInfoList"
    };

    static JSONObject observe(Intent intent) throws JSONException {
        if (intent == null || !allowedAction(intent.getAction())) return null;
        JSONObject report = new JSONObject().put("probe", "navigation_broadcast_observation")
                .put("action", intent.getAction()).put("received_elapsed_ms", SystemClock.elapsedRealtime())
                .put("sender_authenticated", false).put("live_traffic_connected", false)
                .put("used_for_instrument", false);
        JSONObject fields = new JSONObject();
        report.put("numeric_fields", fields);
        try {
            Bundle extras = intent.getExtras();
            if (extras != null) {
                for (String key : KEYS) numeric(fields, key, extras.get(key));
                // Do not reflect vendor objects or retain arbitrary payloads.
                // Android 9 may unparcel the bundle while a known key is read;
                // unreadable bundles are reported below rather than retried.
                JSONArray nested = new JSONArray();
                for (String key : new String[] {"data", "json", "JSON", "jsonData"}) {
                    Object value = extras.get(key);
                    if (!(value instanceof String)) continue;
                    if (((String) value).length() > 8192) {
                        report.put("json_size_rejected", true);
                        continue;
                    }
                    if (!boundedDepth((String) value)) {
                        report.put("json_depth_rejected", true);
                        continue;
                    }
                    try {
                        JSONObject json = new JSONObject((String) value);
                        JSONObject found = new JSONObject().put("container", key);
                        JSONObject values = new JSONObject();
                        for (String name : JSON_KEYS) numeric(values, name, json.opt(name));
                        JSONObject data = json.optJSONObject("data");
                        if (data != null)
                            for (String name : JSON_KEYS) numeric(values, name, data.opt(name));
                        found.put("numeric_fields", values);
                        JSONArray groups = new JSONArray();
                        collectGroups(json, groups, 0, "");
                        found.put("numeric_groups", groups);
                        found.put("group_limit_reached", groups.length() >= 24);
                        nested.put(found);
                    } catch (JSONException invalid) {
                        report.put("json_parse_error", true);
                    }
                }
                report.put("json_observations", nested);
            }
            return report.put("status", "message_received_unverified");
        } catch (RuntimeException badParcel) {
            return report.put("status", "payload_unreadable");
        }
    }

    private static void collectGroups(JSONObject object, JSONArray groups, int depth, String container)
            throws JSONException {
        if (depth > 8 || groups.length() >= 24) return;
        JSONObject values = new JSONObject();
        for (String key : JSON_KEYS) numeric(values, key, object.opt(key));
        // status/distance are retained only inside known light/TMC containers.
        if (!container.isEmpty()) {
            numeric(values, "status", object.opt("status"));
            if ("tmcInfoList".equals(container)) numeric(values, "distance", object.opt("distance"));
        }
        if (values.length() != 0) groups.put(new JSONObject().put("container", container).put("fields", values));
        for (String key : CHILDREN) {
            JSONObject child = object.optJSONObject(key);
            if (child != null) collectGroups(child, groups, depth + 1, key);
            JSONArray array = object.optJSONArray(key);
            if (array == null) continue;
            for (int i = 0; i < Math.min(array.length(), 24) && groups.length() < 24; i++) {
                JSONObject entry = array.optJSONObject(i);
                if (entry != null) collectGroups(entry, groups, depth + 1, key);
            }
        }
    }

    private static void numeric(JSONObject output, String key, Object value) throws JSONException {
        if (!(value instanceof Number)) return;
        double number = ((Number) value).doubleValue();
        if (Double.isFinite(number) && number >= -1 && number <= 1_000_000)
            output.put(key, number);
    }

    static boolean allowedAction(String action) {
        for (String candidate : ACTIONS) if (candidate.equals(action)) return true;
        return false;
    }

    private static boolean boundedDepth(String value) {
        int depth = 0;
        boolean quoted = false, escaped = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (quoted) {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '{' || c == '[') { if (++depth > 8) return false; }
            else if (c == '}' || c == ']') depth--;
        }
        return true;
    }
}
