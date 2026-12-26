package dev.instrument.embracestudy;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Read-only binding probe for the oneOS API service discovered in OSN 2.0 collection
 * and in XiaoBa's installed controller: com.geely.service.oneosapi/.OneOSApiService.
 *
 * <p>Device evidence already shows exported=true, enabled=true, required_permission=null, but
 * no production code had attempted the bind. This class performs the metadata gate first, binds
 * the explicit component, records the Binder descriptor, then unbinds IMMEDIATELY. It never calls
 * a service method, never switches navigation mode, never borrows identity, and stays off until
 * opt-in. A successful bind only proves the interface is visible, not usable or verified.
 */
final class OneOsBindProbe {
    static final String PACKAGE = "com.geely.service.oneosapi";
    static final String CLASS = "com.geely.service.oneosapi.OneOSApiService";
    static final String DESCRIPTOR = "com.geely.lib.oneosapi.IServiceManager";
    static final long BIND_TIMEOUT_MS = 2_000;

    interface Listener { void onDone(JSONObject evidence); }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger();
    private final JSONArray stages = new JSONArray();
    private volatile boolean optedIn, closed, bound, connected;
    private volatile String resolutionRoute = "not_resolved";
    private volatile String failure = "";
    private volatile String descriptorObserved = "";
    private volatile int serviceUid = -1;
    private volatile ServiceConnection connection;
    private volatile Runnable timeout;
    private volatile Listener listener;

    OneOsBindProbe(Context context) { this.context = context.getApplicationContext(); }

    void optIn(boolean enable) { this.optedIn = enable && !closed; }

    boolean isOptedIn() { return optedIn && !closed; }

    void setListener(Listener listener) { this.listener = listener; }

    /** Bind once, read the descriptor, unbind. Callback is delivered on the main thread. */
    void probeOnce() throws JSONException {
        int token = generation.incrementAndGet();
        stage("not_opted_in");
        if (closed || !optedIn) { deliver(token); return; }

        stage("resolving_service");
        ComponentName target = new ComponentName(PACKAGE, CLASS);
        Intent intent = new Intent().setComponent(target);
        ServiceInfo info = null;
        try {
            ResolveInfo resolved = context.getPackageManager().resolveService(intent, 0);
            info = resolved == null ? null : resolved.serviceInfo;
            resolutionRoute = "explicit_intent_resolution";
            if (info == null) {
                try {
                    info = context.getPackageManager().getServiceInfo(target, 0);
                    resolutionRoute = "public_explicit_component_metadata";
                } catch (PackageManager.NameNotFoundException absent) {
                    resolutionRoute = "not_resolved";
                    info = null;
                }
            }
        } catch (RuntimeException missing) {
            resolutionRoute = "not_resolved";
            fail("service_missing");
            deliver(token);
            return;
        }
        if (info == null || !PACKAGE.equals(info.packageName) || !CLASS.equals(info.name)) {
            fail("service_missing");
            deliver(token);
            return;
        }
        stage("metadata_gate");
        if (!info.exported || !info.enabled || info.applicationInfo == null
                || !info.applicationInfo.enabled) {
            fail("service_not_exported_or_disabled");
            deliver(token);
            return;
        }
        if (info.permission != null && !info.permission.isEmpty()
                && context.checkSelfPermission(info.permission) != PackageManager.PERMISSION_GRANTED) {
            fail("service_permission_denied");
            deliver(token);
            return;
        }
        serviceUid = info.applicationInfo.uid;
        stage("binding");
        final ServiceConnection[] ref = new ServiceConnection[1];
        ref[0] = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                if (!allowed(token)) return;
                stage("on_service_connected");
                connected = true;
                descriptorObserved = binder == null ? "" : safeDescriptor(binder);
                stage("descriptor_read_only");
                release(ref[0]);
                deliver(token);
            }
            @Override public void onServiceDisconnected(ComponentName name) {
                if (allowed(token)) stage("service_disconnected");
            }
            @Override public void onBindingDied(ComponentName name) {
                if (allowed(token)) { stage("binding_died"); fail("binding_died"); deliver(token); }
            }
            @Override public void onNullBinding(ComponentName name) {
                if (allowed(token)) { stage("null_binding"); fail("null_binding"); deliver(token); }
            }
        };
        final ServiceConnection attempted = ref[0];
        connection = attempted;
        boolean accepted;
        try {
            accepted = context.bindService(intent, attempted, Context.BIND_AUTO_CREATE);
        } catch (SecurityException denied) {
            fail("bind_security_exception:" + VehicleSensorProbe.errorCode(denied));
            deliver(token);
            return;
        }
        bound = accepted;
        if (!accepted) {
            fail("bind_rejected");
            deliver(token);
            return;
        }
        timeout = () -> {
            if (!allowed(token)) return;
            stage("binding_timeout");
            fail("binding_timeout");
            release(attempted);
            deliver(token);
        };
        main.postDelayed(timeout, BIND_TIMEOUT_MS);
    }

    JSONObject evidence() throws JSONException {
        boolean matched = DESCRIPTOR.equals(descriptorObserved);
        return new JSONObject()
                .put("implemented", true)
                .put("opted_in", isOptedIn())
                .put("read_only", true)
                .put("component", PACKAGE + "/." + CLASS)
                .put("resolution_route", resolutionRoute)
                .put("service_uid", serviceUid)
                .put("bind_accepted", bound)
                .put("binder_connected", connected)
                .put("descriptor_expected", DESCRIPTOR)
                .put("descriptor_observed", descriptorObserved)
                .put("descriptor_matched", matched)
                .put("interface_visible_only", true)
                .put("callable_proof", false)
                .put("method_called", false)
                .put("control_called", false)
                .put("identity_borrowed", false)
                .put("vehicle_write_attempted", false)
                .put("physical_dim_verified", false)
                .put("failure", failure)
                .put("stages", stages);
    }

    void close() {
        closed = true;
        optedIn = false;
        int token = generation.incrementAndGet();
        ServiceConnection current = connection;
        if (current != null) release(current);
        connection = null;
        timeout = null;
        listener = null;
        stage("closed");
        if (token > 1) { /* generation bumped; no callback on close */ }
    }

    private boolean allowed(int token) {
        return token == generation.get() && !closed && optedIn;
    }

    private void release(ServiceConnection target) {
        if (timeout != null) main.removeCallbacks(timeout);
        try {
            context.unbindService(target);
            stage("unbound");
        } catch (RuntimeException ignored) {
            stage("unbind_failed");
        }
    }

    private void deliver(int token) {
        if (token != generation.get()) return;
        Listener current = listener;
        if (current == null) return;
        try {
            JSONObject evidence = evidence();
            main.post(() -> {
                if (token == generation.get() && listener == current) current.onDone(evidence);
            });
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void stage(String value) {
        if (!stages.toString().contains(value)) stages.put(value);
    }

    private void fail(String value) { failure = value; }

    private static String safeDescriptor(IBinder binder) {
        try {
            String value = binder.getInterfaceDescriptor();
            return value == null ? "" : value;
        } catch (Throwable failure) {
            return "descriptor_unavailable:" + failure.getClass().getSimpleName();
        }
    }
}
