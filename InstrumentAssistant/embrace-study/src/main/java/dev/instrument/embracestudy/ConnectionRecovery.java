package dev.instrument.embracestudy;

import org.json.JSONException;
import org.json.JSONObject;

/** Attempt budget belongs to one explicit session, never reset by a successful connection. */
final class ConnectionRecovery {
    static final int MAX_ATTEMPTS = 4;
    private int attempts;
    private long nextAt;
    private String reason = "", state = "not_started", stateBeforeStop = "";

    synchronized boolean ready(long now) {
        return attempts < MAX_ATTEMPTS
                && ("not_started".equals(state) || "retry_pending".equals(state))
                && now >= nextAt;
    }
    synchronized boolean begin(long now) {
        if (!ready(now)) return false;
        attempts++;
        nextAt = 0;
        state = "attempting";
        return true;
    }
    synchronized void connected() {
        if ("stopped".equals(state)) return;
        state = "connected"; nextAt = 0;
    }
    synchronized void stop() {
        if ("stopped".equals(state)) return;
        stateBeforeStop = state;
        state = "stopped";
        nextAt = 0;
    }
    synchronized void failed(String failure, long now) {
        if ("stopped".equals(state)) return;
        reason = failure;
        if (!retryable(failure) || attempts >= MAX_ATTEMPTS) {
            state = "terminal";
            nextAt = 0;
        } else {
            state = "retry_pending";
            nextAt = now + (1000L << Math.max(0, attempts - 1));
        }
    }
    synchronized int attempts() { return attempts; }
    synchronized long delay(long now) { return Math.max(0, nextAt - now); }
    synchronized boolean pending() { return "retry_pending".equals(state); }
    synchronized JSONObject evidence(long now) throws JSONException {
        return new JSONObject().put("attempts", attempts).put("max_attempts", MAX_ATTEMPTS)
                .put("retries", Math.max(0, attempts - 1)).put("state", state)
                .put("state_before_stop", stateBeforeStop)
                .put("last_failure", reason).put("retry_in_ms", pending() ? delay(now) : JSONObject.NULL)
                .put("automatic_projection_restore", false);
    }
    static boolean retryable(String reason) {
        return "null_car".equals(reason) || "null_sensor_manager".equals(reason)
                || "api_call_failed".equals(reason) || "connection_lost".equals(reason)
                || "service_missing".equals(reason) || "bind_rejected".equals(reason)
                || "binding_timeout".equals(reason) || "service_disconnected".equals(reason)
                || "binding_died".equals(reason) || "null_binding".equals(reason);
    }
}
