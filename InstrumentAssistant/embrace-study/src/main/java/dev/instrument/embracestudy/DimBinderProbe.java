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
 * Read-only probe for the on-device DIM transport discovered in OSN 2.0 collection:
 * ServiceManager "dimprotocol" -> ecarx.dimprotocol.IDIMProtocolService -> HIDL -> QNX DIM.
 *
 * <p>Only resolves the Binder and records its interface descriptor. It never calls sendMessageToDIM,
 * never switches navigation mode, never borrows another app's identity, and is OFF until opt-in.
 * A resolved Binder is "接口可见", NOT a usable/verified dashboard connection.
 */
final class DimBinderProbe {
    interface ApiClasses { Class<?> load(String name) throws ClassNotFoundException; }

    static final String SERVICE = "dimprotocol";
    static final String MANAGER_CLASS = "ecarx.dimprotocol.DIMProtocolManager";
    static final String[] CANDIDATES = {"dimprotocol", "car_service"};

    private final ApiClasses classes;
    private boolean optedIn, closed, resolved, managerClassVisible, getInstanceVisible;
    private String descriptor = "";
    private final JSONArray stages = new JSONArray();
    private final Map<String, String> results = new LinkedHashMap<>();

    DimBinderProbe(Context context) {
        this(name -> Class.forName(name, false, context.getClassLoader()));
    }

    DimBinderProbe(ApiClasses classes) { this.classes = classes; }

    void optIn(boolean enable) { this.optedIn = enable && !closed; }

    boolean isOptedIn() { return optedIn && !closed; }

    /** Resolve the transport Binder only. Returns true only when a Binder was obtained. */
    boolean probeOnce() throws JSONException {
        resolved = false;
        descriptor = "";
        results.clear();
        stage("not_opted_in");
        if (closed || !optedIn) return false;

        stage("inspect_manager_class");
        managerClassVisible = false;
        getInstanceVisible = false;
        try {
            Class<?> type = classes.load(MANAGER_CLASS);
            managerClassVisible = true;
            for (Method method : type.getMethods()) {
                if ("getInstance".equals(method.getName())
                        && Modifier.isPublic(method.getModifiers())
                        && method.getParameterTypes().length == 1) {
                    getInstanceVisible = true;
                    break;
                }
            }
            stage("manager_class_visible_no_method_called");
        } catch (ClassNotFoundException absent) {
            stage("manager_class_unavailable");
        }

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
        for (String name : CANDIDATES) {
            stage("query_" + name);
            Object binder;
            try {
                binder = getService.invoke(null, name);
            } catch (ReflectiveOperationException | RuntimeException denied) {
                results.put(name, "query_failed:" + rootCause(denied));
                continue;
            }
            if (binder instanceof IBinder) {
                results.put(name, "binder_resolved_interface_visible_only");
                if (SERVICE.equals(name)) {
                    resolved = true;
                    descriptor = descriptorOf((IBinder) binder);
                }
            } else {
                results.put(name, binder == null ? "not_present" : "unexpected_type");
            }
        }
        if (resolved) stage("dim_binder_descriptor_read_only");
        else stage("no_dim_binder");
        return resolved;
    }

    JSONObject evidence() throws JSONException {
        JSONObject out = new JSONObject()
                .put("implemented", true)
                .put("opted_in", isOptedIn())
                .put("read_only", true)
                .put("manager_class_visible", managerClassVisible)
                .put("get_instance_visible", getInstanceVisible)
                .put("manager_method_called", false)
                .put("service", SERVICE)
                .put("service_resolved", resolved)
                .put("service_descriptor", descriptor)
                .put("callable_proof", false)
                .put("control_called", false)
                .put("identity_borrowed", false)
                .put("vehicle_write_attempted", false)
                .put("physical_dim_verified", false);
        JSONArray candidates = new JSONArray();
        for (String name : CANDIDATES) {
            candidates.put(new JSONObject().put("service", name)
                    .put("result", results.getOrDefault(name, "not_queried")));
        }
        out.put("candidates", candidates).put("stages", stages);
        return out;
    }

    void close() {
        closed = true;
        optedIn = false;
        results.clear();
        stage("closed");
    }

    private static String descriptorOf(IBinder binder) {
        try {
            String value = binder.getInterfaceDescriptor();
            return value == null ? "" : value;
        } catch (Throwable failure) {
            return "descriptor_unavailable:" + rootCause(failure);
        }
    }

    private void stage(String value) {
        if (!stages.toString().contains(value)) stages.put(value);
    }

    private static Method publicStatic(Class<?> type, String name, Class<?>... params) {
        for (Method method : type.getMethods())
            if (name.equals(method.getName())
                    && java.util.Arrays.equals(method.getParameterTypes(), params)
                    && Modifier.isPublic(method.getModifiers())) return method;
        return null;
    }

    private static String rootCause(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null) cur = cur.getCause();
        return cur.getClass().getSimpleName();
    }
}
