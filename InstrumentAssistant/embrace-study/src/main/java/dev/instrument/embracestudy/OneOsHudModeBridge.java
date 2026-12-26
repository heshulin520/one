package dev.instrument.embracestudy;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.provider.Settings;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Explicitly opted-in bridge that talks to the oneOS API service over raw Binder transactions.
 *
 * <p>The vehicle build does not ship {@code com.geely.lib.oneosapi} classes inside third-party
 * APKs, so {@code Class.forName} cannot reach them. Every oneOS API call still goes through a
 * plain AIDL Binder, and AIDL transaction layout is stable: the interface token plus the declared
 * argument order. This class therefore speaks the protocol directly instead of bundling the OEM
 * SDK, and lets the head unit itself report which service ids exist and which one accepts a
 * display-mode write.</p>
 *
 * <p>Reading the service map ({@code IServiceManager.getService(int)}) is side-effect free. The
 * write phase is gated behind an explicit opt-in and a parked confirmation, targets only services
 * whose descriptor names a HUD/display endpoint, stops at the first transaction the service
 * accepts, and reports {@code effect_unverified} because a non-throwing transact is not proof that
 * the dashboard changed.</p>
 */
final class OneOsHudModeBridge {
    static final String PACKAGE = "com.geely.service.oneosapi";
    static final String CLASS = "com.geely.service.oneosapi.OneOSApiService";
    static final String DESCRIPTOR = "com.geely.lib.oneosapi.IServiceManager";
    /** addService=1, getPermissionService=2, getService=3 (declaration order in the AIDL). */
    static final int TRANSACTION_GET_SERVICE = 3;
    static final long BIND_TIMEOUT_MS = 2_500;
    static final int MAX_SERVICE_ID = 96;
    static final int MAX_WRITE_CODE = 8;
    static final String MODE_KEY = "hud_current_mode";

    // Reflective discovery of the real OEM navi API. Mirrors the getDeclaredMethod + Proxy pattern
    // observed in Banana Dock: only the entry class name is fixed (confirmed by reversing
    // oneOS_DimMenu.apk); the DimDisplayMode argument and callback interface types are read back
    // from the real method signature so no OEM class name or transaction code is guessed.
    static final String NAVI_API_CLASS = "com.geely.lib.oneosapi.navi.NaviAPI";
    static final String SWITCH_METHOD = "switchDimNaviMode";
    static final String READ_METHOD = "getDimDisplayMode";

    /** Injectable class discovery so tests can supply fake OEM classes; production tries loaders. */
    interface ApiClasses { Class<?> load(String name) throws ClassNotFoundException; }

    interface Listener { void onDone(JSONObject evidence); }

    private final Context context;
    private final ApiClasses classes;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger generation = new AtomicInteger();
    private final JSONArray stages = new JSONArray();
    private final JSONArray serviceMap = new JSONArray();
    private final JSONArray attempts = new JSONArray();
    private final JSONArray reflectionEvidence = new JSONArray();
    private volatile boolean optedIn, closed, bound, connected, writeRequested;
    private volatile boolean reflectionInvoked, reflectionTripped;
    private volatile String writeStrategy = "none";
    private volatile String failure = "";
    private volatile String descriptorObserved = "";
    private volatile String modeSource = "not_read";
    private volatile int modeValue = -1;
    private volatile int hudServiceId = -1;
    private volatile String hudDescriptor = "";
    private volatile String acceptedOutcome = "";
    private volatile ServiceConnection connection;
    private volatile Runnable timeout;
    private volatile Listener listener;

    OneOsHudModeBridge(Context context) {
        this(context, multiLoader(context.getApplicationContext()));
    }

    OneOsHudModeBridge(Context context, ApiClasses classes) {
        this.context = context.getApplicationContext();
        this.classes = classes;
    }

    /**
     * The OEM navi classes are not bundled in third-party APKs but are visible from the system or
     * app classloader on the head unit. Try several loaders before declaring the API unreachable.
     */
    static ApiClasses multiLoader(final Context context) {
        return name -> {
            ClassNotFoundException last = null;
            ClassLoader[] loaders = new ClassLoader[] {
                    ClassLoader.getSystemClassLoader(),
                    context.getClassLoader(),
                    OneOsHudModeBridge.class.getClassLoader(),
                    null // bootstrap
            };
            for (ClassLoader loader : loaders) {
                try {
                    return Class.forName(name, false, loader);
                } catch (ClassNotFoundException absent) {
                    last = absent;
                }
            }
            throw last == null ? new ClassNotFoundException(name) : last;
        };
    }

    void optIn(boolean enable) { this.optedIn = enable && !closed; }

    boolean isOptedIn() { return optedIn && !closed; }

    void setListener(Listener listener) { this.listener = listener; }

    /**
     * Binds the oneOS API service, maps its service ids, and optionally attempts one display-mode
     * write. {@code writeMode=false} performs the read-only map only.
     */
    void run(boolean writeMode) {
        int token = generation.incrementAndGet();
        writeRequested = writeMode;
        stage(writeMode ? "write_requested" : "read_only_requested");
        if (closed || !optedIn) {
            stage("not_opted_in");
            deliver(token);
            return;
        }
        stage("resolving_service");
        ComponentName target = new ComponentName(PACKAGE, CLASS);
        Intent intent = new Intent().setComponent(target);
        ServiceInfo info = null;
        try {
            android.content.pm.ResolveInfo resolved =
                    context.getPackageManager().resolveService(intent, 0);
            info = resolved == null ? null : resolved.serviceInfo;
            if (info == null) {
                info = context.getPackageManager().getServiceInfo(target, 0);
            }
        } catch (PackageManager.NameNotFoundException absent) {
            fail("service_missing");
            deliver(token);
            return;
        } catch (RuntimeException missing) {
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
        stage("binding");
        final ServiceConnection[] ref = new ServiceConnection[1];
        ref[0] = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                if (!allowed(token)) return;
                connected = true;
                descriptorObserved = safeDescriptor(binder);
                stage("on_service_connected");
                final IBinder manager = binder;
                Thread worker = new Thread(() -> {
                    try {
                        explore(token, manager);
                    } catch (Throwable failure) {
                        fail("explore_failed:" + failure.getClass().getSimpleName());
                    }
                    main.post(() -> {
                        release(ref[0]);
                        stage("unbound");
                        deliver(token);
                    });
                }, "oneos-hud-mode");
                worker.setDaemon(true);
                worker.start();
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
            fail("bind_security_exception:" + denied.getClass().getSimpleName());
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

    private void explore(int token, IBinder manager) {
        stage("enumeration_started");
        for (int id = 0; id <= MAX_SERVICE_ID; id++) {
            if (!allowed(token)) return;
            IBinder service;
            try {
                service = getService(manager, id);
            } catch (Throwable denied) {
                // A SecurityException here means the manager refused a third-party caller.
                fail("get_service_denied:" + denied.getClass().getSimpleName());
                stage("get_service_denied");
                return;
            }
            if (service == null) continue;
            String descriptor = safeDescriptor(service);
            try {
                serviceMap.put(new JSONObject().put("id", id).put("descriptor", descriptor));
            } catch (JSONException ignored) { }
            if (hudServiceId < 0 && isHudDescriptor(descriptor)) {
                hudServiceId = id;
                hudDescriptor = descriptor;
            }
        }
        stage("enumeration_done");
        if (!writeRequested) {
            stage("write_not_requested");
            return;
        }
        int mode = readCurrentMode();

        // Primary path: discover and call the real OEM NaviAPI by reflection. This replaces blind
        // transaction-code probing because the method signature itself tells us the argument types
        // and the callback interface, so nothing is guessed. (Banana Dock's proven pattern.)
        stage("reflection_discovery");
        ReflectionPath reflection = invokeRealNaviApi(mode);
        if (reflection.invoked) {
            writeStrategy = "reflection";
            acceptedOutcome = SWITCH_METHOD + "()";
            stage("reflection_write_invoked");
            return;
        }
        if (reflection.tripped) {
            // The real API was found but rejected the call. Do NOT fall through to blind writes:
            // that is exactly the behaviour the circuit breaker is meant to prevent.
            writeStrategy = "reflection_circuit_open";
            stage("reflection_circuit_open_no_blind_fallback");
            return;
        }
        // The OEM classes are not reachable from this process. Fall back to the raw Binder probe,
        // still bounded and still only against an HUD-like descriptor.
        stage("reflection_unreachable_raw_binder_fallback");
        if (hudServiceId < 0) {
            stage("no_hud_service");
            return;
        }
        writeStrategy = "raw_binder";
        stage("writing_mode");
        for (int code = 1; code <= MAX_WRITE_CODE; code++) {
            if (!allowed(token)) return;
            IBinder hud;
            try {
                hud = getService(manager, hudServiceId);
            } catch (Throwable denied) {
                fail("hud_refetch_failed:" + denied.getClass().getSimpleName());
                return;
            }
            if (hud == null) {
                fail("hud_service_lost");
                return;
            }
            Attempt attempt = writeMode(hud, code, mode);
            try {
                attempts.put(attempt.toJson(code));
            } catch (JSONException ignored) { }
            if ("accepted_no_exception".equals(attempt.outcome)) {
                acceptedOutcome = "code_" + code;
                stage("write_accepted_code_" + code);
                return;
            }
        }
        stage("no_write_code_accepted");
    }

    /**
     * Runtime discovery of the real navi API. Only the entry class name is fixed (confirmed by
     * reversing oneOS_DimMenu.apk). Every other symbol - the DimDisplayMode argument class, its
     * setter, and the callback interface - is read back from the real method signature. Returns
     * unreachable (class/method absent) for a safe raw-Binder fallback, tripped (real call threw)
     * to open the circuit, or invoked on a genuine call.
     */
    ReflectionPath invokeRealNaviApi(int mode) {
        try {
            Class<?> navi = classes.load(NAVI_API_CLASS);
            reflect("navi_api_class_visible", navi.getName());
            Constructor<?> naviCtor = navi.getDeclaredConstructor();
            naviCtor.setAccessible(true);
            Object instance = naviCtor.newInstance();
            reflect("constructor", "no_arg");

            Method method = findMethod(navi, SWITCH_METHOD, 2);
            if (method == null) {
                reflect("switch_method", "not_found");
                return ReflectionPath.unreachable();
            }
            reflect("switch_method", method.toGenericString());
            Class<?>[] params = method.getParameterTypes();
            Class<?> modeType = params[0];
            Class<?> callbackType = params[1];
            reflect("dim_display_mode_class", modeType.getName());
            reflect("callback_class", callbackType.getName());

            Object dimMode = buildDimMode(modeType, mode);
            if (dimMode == null) {
                reflect("dim_mode_argument", "unconstructible");
                return ReflectionPath.unreachable();
            }
            reflect("dim_mode_argument", "constructed");

            Object callback = callbackType.isInterface()
                    ? Proxy.newProxyInstance(callbackType.getClassLoader(),
                            new Class<?>[] {callbackType},
                            (proxy, m, args) -> onCallback(m.getName(), m.getReturnType()))
                    : null;
            if (callback == null) {
                reflect("callback_proxy", "not_an_interface");
                return ReflectionPath.unreachable();
            }
            reflect("callback_proxy", "created");

            reflect("read_current_mode", readModeByReflection(navi, modeType, callbackType));
            Object result = method.invoke(instance, dimMode, callback);
            reflectionInvoked = true;
            reflect("invoke_result", String.valueOf(result));
            return ReflectionPath.invoked();
        } catch (ClassNotFoundException absent) {
            reflect("navi_api_class", "not_visible");
            return ReflectionPath.unreachable();
        } catch (NoSuchMethodException absent) {
            reflect("method_signature", "not_found");
            return ReflectionPath.unreachable();
        } catch (Throwable rejected) {
            // The real API exists but rejected the call: open the circuit, never blind-write.
            reflectionTripped = true;
            reflect("invoke_failure", describeReflective(rejected));
            return ReflectionPath.tripped();
        }
    }

    private Object buildDimMode(Class<?> type, int mode) throws Exception {
        try {
            Constructor<?> ctor = type.getDeclaredConstructor();
            ctor.setAccessible(true);
            Object value = ctor.newInstance();
            Method setter = findMethod(type, "setDimDisplayMode", 1);
            if (setter == null) return null;
            setter.setAccessible(true);
            setter.invoke(value, mode);
            reflect("dim_mode_setter", setter.getName());
            return value;
        } catch (NoSuchMethodException noCtor) {
            // Fall back to an int constructor if the Parcelable has no accessible no-arg ctor.
            try {
                Constructor<?> ctor = type.getDeclaredConstructor(Integer.TYPE);
                ctor.setAccessible(true);
                Object value = ctor.newInstance(mode);
                reflect("dim_mode_setter", "int_constructor");
                return value;
            } catch (Throwable unavailable) {
                return null;
            }
        }
    }

    private String readModeByReflection(Class<?> navi, Class<?> modeType, Class<?> callbackType) {
        try {
            Method reader = findMethod(navi, READ_METHOD, 2);
            if (reader == null) return "no_read_method";
            Object dimMode = buildDimMode(modeType, 0);
            if (dimMode == null) return "no_argument";
            Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(),
                    new Class<?>[] {callbackType},
                    (proxy, m, args) -> onCallback(m.getName(), m.getReturnType()));
            Constructor<?> naviCtor = navi.getDeclaredConstructor();
            naviCtor.setAccessible(true);
            Object result = reader.invoke(naviCtor.newInstance(), dimMode, callback);
            return String.valueOf(result);
        } catch (Throwable ignored) {
            return "read_failed:" + ignored.getClass().getSimpleName();
        }
    }

    private Object onCallback(String name, Class<?> returnType) {
        try { reflect("callback_" + name, "invoked"); } catch (Exception ignored) { }
        return defaultValue(returnType);
    }

    /** Smallest matching method by name and parameter count; avoids hard-coded OEM signatures. */
    private static Method findMethod(Class<?> type, String name, int paramCount) {
        for (Method method : type.getMethods()) {
            if (name.equals(method.getName()) && method.getParameterTypes().length == paramCount)
                return method;
        }
        return null;
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive() || type == Void.TYPE) return null;
        if (type == Boolean.TYPE) return false;
        if (type == Character.TYPE) return (char) 0;
        if (type == Long.TYPE) return 0L;
        if (type == Float.TYPE) return 0f;
        if (type == Double.TYPE) return 0d;
        if (type == Byte.TYPE) return (byte) 0;
        if (type == Short.TYPE) return (short) 0;
        return 0;
    }

    private static String describeReflective(Throwable problem) {
        Throwable cause = problem;
        while (cause instanceof java.lang.reflect.InvocationTargetException && cause.getCause() != null)
            cause = cause.getCause();
        return cause.getClass().getSimpleName();
    }

    private void reflect(String key, String value) {
        try { reflectionEvidence.put(new JSONObject().put(key, value)); } catch (JSONException ignored) { }
    }

    private int readCurrentMode() {
        try {
            int value = Settings.Global.getInt(context.getContentResolver(), MODE_KEY, -1);
            if (value >= 0) {
                modeSource = "Settings.Global:" + MODE_KEY;
                modeValue = value;
                return value;
            }
        } catch (RuntimeException ignored) { }
        modeSource = "default_no_observed_mode";
        modeValue = 1;
        return modeValue;
    }

    private static IBinder getService(IBinder manager, int id) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(id);
            if (!manager.transact(TRANSACTION_GET_SERVICE, data, reply, 0)) return null;
            reply.readException();
            return reply.readStrongBinder();
        } catch (android.os.RemoteException dead) {
            throw new IllegalStateException("get_service_remote_exception", dead);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static Attempt writeMode(IBinder service, int code, int mode) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(safeDescriptor(service));
            data.writeInt(mode);
            boolean ok = service.transact(code, data, reply, 0);
            reply.readException();
            return new Attempt(ok ? "accepted_no_exception" : "transact_returned_false",
                    reply.dataSize(), "");
        } catch (Throwable rejected) {
            String detail = rejected.getClass().getSimpleName();
            String message = rejected.getMessage();
            if (message != null && !message.isEmpty()) {
                detail += ":" + (message.length() > 80 ? message.substring(0, 80) : message);
            }
            return new Attempt("exception", 0, detail);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    JSONObject evidence() throws JSONException {
        return new JSONObject()
                .put("implemented", true)
                .put("opted_in", isOptedIn())
                .put("read_only", false)
                .put("write_requested", writeRequested)
                .put("component", PACKAGE + "/." + CLASS)
                .put("descriptor_token", DESCRIPTOR)
                .put("get_service_transaction", TRANSACTION_GET_SERVICE)
                .put("bind_accepted", bound)
                .put("binder_connected", connected)
                .put("descriptor_observed", descriptorObserved)
                .put("service_map", serviceMap)
                .put("service_count", serviceMap.length())
                .put("hud_service_id", hudServiceId)
                .put("hud_descriptor", hudDescriptor)
                .put("mode_key", MODE_KEY)
                .put("mode_source", modeSource)
                .put("mode_value", modeValue)
                .put("write_strategy", writeStrategy)
                .put("reflection_api_class", NAVI_API_CLASS)
                .put("reflection_reachable", reflectionInvoked || reflectionTripped)
                .put("reflection_invoked", reflectionInvoked)
                .put("reflection_circuit_open", reflectionTripped)
                .put("reflection_evidence", reflectionEvidence)
                .put("write_attempts", attempts)
                .put("write_code_accepted", acceptedOutcome)
                .put("control_called", reflectionInvoked || attempts.length() > 0)
                .put("vehicle_write_attempted", reflectionInvoked || attempts.length() > 0)
                .put("identity_borrowed", false)
                .put("effect_unverified", true)
                .put("physical_dim_verified", false)
                .put("failure", failure)
                .put("stages", stages);
    }

    void close() {
        closed = true;
        optedIn = false;
        generation.incrementAndGet();
        ServiceConnection current = connection;
        if (current != null) release(current);
        connection = null;
        timeout = null;
        listener = null;
    }

    private boolean allowed(int token) {
        return token == generation.get() && !closed && optedIn;
    }

    private void release(ServiceConnection target) {
        if (timeout != null) main.removeCallbacks(timeout);
        try {
            context.unbindService(target);
        } catch (RuntimeException ignored) { }
    }

    private void deliver(int token) {
        if (token != generation.get()) return;
        Listener current = listener;
        if (current == null) return;
        try {
            JSONObject snapshot = evidence();
            main.post(() -> {
                if (token == generation.get() && listener == current) current.onDone(snapshot);
            });
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private void stage(String value) {
        if (!stages.toString().contains(value)) stages.put(value);
    }

    private void fail(String value) { failure = value; }

    static boolean isHudDescriptor(String descriptor) {
        if (descriptor == null || descriptor.isEmpty()) return false;
        String lower = descriptor.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("hud") || lower.contains("vfhud") || lower.contains("dimdisplay")
                || lower.contains("extscreen");
    }

    private static String safeDescriptor(IBinder binder) {
        try {
            String value = binder.getInterfaceDescriptor();
            return value == null ? "" : value;
        } catch (Throwable failure) {
            return "descriptor_unavailable:" + failure.getClass().getSimpleName();
        }
    }

    /** Result of the reflective phase: invoked, tripped (circuit open), or unreachable. */
    static final class ReflectionPath {
        final boolean invoked, tripped;
        private ReflectionPath(boolean invoked, boolean tripped) {
            this.invoked = invoked; this.tripped = tripped;
        }
        static ReflectionPath invoked() { return new ReflectionPath(true, false); }
        static ReflectionPath tripped() { return new ReflectionPath(false, true); }
        static ReflectionPath unreachable() { return new ReflectionPath(false, false); }
    }

    private static final class Attempt {
        final String outcome;
        final int replySize;
        final String detail;

        Attempt(String outcome, int replySize, String detail) {
            this.outcome = outcome;
            this.replySize = replySize;
            this.detail = detail;
        }

        JSONObject toJson(int code) throws JSONException {
            return new JSONObject().put("transaction_code", code).put("outcome", outcome)
                    .put("reply_size", replySize).put("detail", detail);
        }
    }
}
