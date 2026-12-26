package dev.instrument.embracestudy;

import android.os.SystemClock;
import java.util.ArrayDeque;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Bounded stage codes and local timestamps only; no exception text or message payloads. */
final class ConnectionTrace {
    static final int LIMIT = 48;
    private final ArrayDeque<JSONObject> events = new ArrayDeque<>();
    private int dropped;
    synchronized void add(String stage, int attempt, String reason) {
        try {
            if (events.size() == LIMIT) { events.removeFirst(); dropped++; }
            events.addLast(new JSONObject().put("stage", stage).put("attempt", attempt)
                    .put("elapsed_ms", SystemClock.elapsedRealtime()).put("reason", reason));
        } catch (JSONException ignored) {}
    }
    synchronized JSONObject evidence() throws JSONException {
        JSONArray snapshot = new JSONArray();
        for (JSONObject event : events) snapshot.put(new JSONObject(event.toString()));
        return new JSONObject().put("events", snapshot).put("dropped_events", dropped)
                .put("timestamps_are_local_only", true);
    }
}
