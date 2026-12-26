package dev.instrument.embracestudy;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class AssistantEvidence {
    private AssistantEvidence() {}

    static JSONArray projections(Context context) {
        try {
            return new JSONArray(context.getSharedPreferences("parked-evidence", 0)
                    .getString("positions", "[]"));
        } catch (JSONException invalid) { return new JSONArray(); }
    }

    static void projection(Context context, JSONObject entry) {
        JSONArray entries = projections(context);
        JSONArray bounded = new JSONArray();
        for (int i = Math.max(0, entries.length() - 11); i < entries.length(); i++) bounded.put(entries.opt(i));
        bounded.put(entry);
        // Evidence only; never restored as output settings or an automatic display selection.
        context.getSharedPreferences("parked-evidence", 0).edit()
                .putString("positions", bounded.toString()).apply();
    }

    static JSONArray dimDiagnostics(Context context) {
        try {
            return new JSONArray(context.getSharedPreferences("dim-diagnostics", 0)
                    .getString("reports", "[]"));
        } catch (JSONException invalid) { return new JSONArray(); }
    }

    static void dimDiagnostic(Context context, JSONObject report) {
        JSONArray entries = dimDiagnostics(context);
        JSONArray bounded = new JSONArray();
        for (int i = Math.max(0, entries.length() - 3); i < entries.length(); i++)
            bounded.put(entries.opt(i));
        bounded.put(report);
        context.getSharedPreferences("dim-diagnostics", 0).edit()
                .putString("reports", bounded.toString()).apply();
    }
}
