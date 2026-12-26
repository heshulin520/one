package dev.instrument.embracestudy;

import android.content.Context;
import android.os.IBinder;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Optional DEEP read-only vehicle-interface probe.
 *
 * <p>Relaxed boundary (by explicit user decision on 2026-12-02): this class MAY use the hidden
 * {@code ServiceManager.getService("ecarxcar_service")} + {@code IECarXCar.Stub.asInterface}
 * path that the public {@link CarSignalProbe} deliberately avoids. It is enabled only when a
 * parked session explicitly opts in via {@code optIn}. It is off by default so existing
 * verified behaviour and the 273-test baseline are unchanged.
 *
 * <p>Still non-negotiable (user kept these on 2026-12-02):
 *  - READ ONLY. No vehicle write, no control command, no mode switch, no firmware/project-menu
 *    change, no ADB change, no system-service replacement.
 *  - No identity/signature borrowing: this app calls the OEM service as ITSELF. A permission
 *    denial is recorded as a failure, never worked around by impersonating another app.
 *  - No claim of a live vehicle connection: an interface that merely resolves is
 *    "接口可见", not "调用返回" and not "显示正确". Every value stays unverified.
 *  - Parked session only; close() leaves no executor/thread running.
 */
final class DeepVehicleProbe {
    interface ApiClasses { Class<?> load(String name) throws ClassNotFoundException; }

    static final String SERVICE = "ecarxcar_service";
    static final String[] CANDIDATE_SERVICES = {
            "ecarxcar_service", "car_service", "vehicle_service" };

    private final Context context;
    private final ApiClasses classes;
    private boolean optedIn, closed, binderResolved;
    private final JSONArray stages = new JSONArray();
    private final Map<String, String> resolved = new LinkedHashMap<>();

    DeepVehicleProbe(Context context) {
        this(context, name -> Class.forName(name, false, context.getClassLoader()));
    }

    DeepVehicleProbe(Context context, ApiClasses classes) {
        this.context = context.getApplicationContext();
        this.classes = classes;
    }

    /** Opt-in gate. Without this call the probe does nothing and reports "not_opted_in". */
    void optIn(boolean enable) { this.optedIn = enable && !closed; }

    boolean isOptedIn() { return optedIn && !closed; }

    /**
     * Attempts hidden read-only service resolution. Never binds a callback, never writes.
     * Returns true only if a Binder was resolved; that still does NOT mean usable.
     */
    boolean probeOnce() throws JSONException {
        binderResolved = false;
        stage("not_opted_in");
        if (closed || !optedIn) return false;
        stage("load_service_manager");
        Class<?> manager;
        try {
            manager = classes.load("android.os.ServiceManager");
        } catch (ClassNotFoundException absent) {
            stage("service_manager_class_unavailable");
            return false;
        }
        Method getService = publicStatic(manager, "getService", String.class);
        if (getService == null) {
            stage("get_service_method_unavailable");
            return false;
        }
        for (String name : CANDIDATE_SERVICES) {
            stage("query_" + name);
            Object binder;
            try {
                binder = getService.invoke(null, name);
            } catch (ReflectiveOperationException | RuntimeException denied) {
                resolved.put(name, "query_failed:" + rootCause(denied));
                continue;
            }
            if (binder instanceof IBinder) {
                resolved.put(name, "binder_resolved_interface_visible_only");
                binderResolved = true;
                stage("binder_resolved_not_callable_proof");
                return true;
            }
            resolved.put(name, binder == null ? "not_present" : "unexpected_type");
        }
        stage("no_candidate_binder");
        return false;
    }

    JSONObject evidence() throws JSONException {
        JSONObject out = new JSONObject()
                .put("implemented", true)
                .put("opted_in", isOptedIn())
                .put("hidden_service_manager_path_used", isOptedIn())
                .put("read_only", true)
                .put("vehicle_write_attempted", false)
                .put("identity_borrowed", false)
                .put("binder_resolved", binderResolved)
                .put("callable_proof", false)
                .put("display_correct_proof", false);
        JSONArray candidates = new JSONArray();
        for (String name : CANDIDATE_SERVICES)
            candidates.put(new JSONObject().put("service", name)
                    .put("result", resolved.getOrDefault(name, "not_queried")));
        out.put("candidates", candidates).put("stages", stages);
        return out;
    }

    void close() {
        closed = true;
        optedIn = false;
        resolved.clear();
        stage("closed");
    }

    private void stage(String value) {
        if (!stages.toString().contains(value)) stages.put(value);
    }

    private static Method publicStatic(Class<?> type, String name, Class<?>... params) {
        for (Method method : type.getMethods())
            if (name.equals(method.getName()) && java.util.Arrays.equals(method.getParameterTypes(), params)
                    && Modifier.isPublic(method.getModifiers())) return method;
        return null;
    }

    private static String rootCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null) cur = cur.getCause();
        return cur.getClass().getSimpleName();
    }
}
