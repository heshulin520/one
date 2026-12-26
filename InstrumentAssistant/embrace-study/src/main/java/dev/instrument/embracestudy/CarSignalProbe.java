package dev.instrument.embracestudy;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Read-only probe of the ECarXCar "car_signal" fallback through its PUBLIC
 * createCar(Context, ServiceConnection) entry point.
 *
 * Boundary (do not relax):
 *  - No ServiceManager.getService, no private constructor, no hidden Binder grab.
 *  - No identity/signature borrowing, no vehicle writes, no mode switches.
 *  - A missing class, a denied permission or a signature mismatch is a recorded
 *    failure, never success. Values stay unverified until a real callback arrives.
 *  - Everything is scoped to one explicit parked session; close() never restores
 *    any physical output.
 */
final class CarSignalProbe {
    interface ApiClasses { Class<?> load(String name) throws ClassNotFoundException; }

    static final String ECARX_CAR = "ecarx.car.ECarXCar";
    static final String IECARX_CAR = "ecarx.car.IECarXCar";
    static final String STUB = IECARX_CAR + "$Stub";
    static final String MANAGER = "ecarx.car.hardware.signal.CarSignalManager";
    static final String CALLBACK = MANAGER + "$CarSignalEventCallback";
    static final String FILTER = "ecarx.car.hardware.signal.SignalFilter";
    static final String VALUE = "ecarx.car.hardware.ECarXCarPropertyValue";

    /** Logical slot -> candidate public static signal-id field names (metadata only). */
    static final String[][] SIGNAL_FIELDS = {
        {"speed", "SignalId_VehSpdIndcdVehSpdIndcd", "SignalId_SIVehSpdIndcd"},
        {"rpm", "SignalId_EngSpdDispd", "SignalId_EngNSafeEngN"},
        {"gear_lever", "SignalId_GearLvrIndcn"},
        {"gear_actual", "SignalId_PtGearAct"}
    };

    private static final long BIND_TIMEOUT_MS = 2_000;
    private static final long CONNECT_RETRY_MS = 1_500;
    private static final int MAX_ATTEMPTS = 4;
    private static final long MAX_AGE_MS = 2_000;
    private static final int LIMIT = 64;

    private final Context context;
    private final ApiClasses classes;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ConnectionRecovery recovery = new ConnectionRecovery();
    private final ConnectionTrace trace = new ConnectionTrace();
    private final AtomicInteger callbacksReceived = new AtomicInteger();
    private final AtomicInteger callbacksIgnored = new AtomicInteger();
    private final Map<Integer, JSONObject> observed = new LinkedHashMap<>();
    private final Map<String, Integer> signalIds = new LinkedHashMap<>();
    private final JSONArray stageTrace = new JSONArray();

    private volatile boolean sessionActive, accepting, closed, serviceConnected, managerReady, callbackRegistered;
    private volatile String stage = "not_started", failure = "";
    private volatile int generation, attempts;
    private long startedAt;
    private Object car, manager, filter, callback;
    private Method asInterface, getCarManager, registerCallback, unregisterCallback;
    private Method propertyId, propertyValue;
    private BooleanSupplier allowed = () -> false;
    private ServiceConnection connection;

    CarSignalProbe(Context context) {
        this(context, name -> Class.forName(name, false, context.getClassLoader()));
    }

    CarSignalProbe(Context context, ApiClasses classes) {
        this.context = context.getApplicationContext();
        this.classes = classes;
    }

    /** Starts one bounded attempt. Public entry point only; never touches hidden Binder lookup. */
    boolean open(BooleanSupplier permission) {
        if (closed) { stage("stopped"); return false; }
        if (accepting || car != null || connection != null) return true;
        if (!recovery.begin(SystemClock.elapsedRealtime())) return false;
        allowed = permission;
        failure = "";
        sessionActive = true;
        generation++;
        attempts = recovery.attempts();
        startedAt = SystemClock.elapsedRealtime();
        try {
            check();
            stage("load_public_ecarx_car");
            Class<?> carType = classes.load(ECARX_CAR);
            Method create = publicStatic(carType, "createCar", Context.class, ServiceConnection.class);
            if (create == null || create.getReturnType() == Void.TYPE) {
                failed("method_not_available"); return false;
            }
            stage("create_car_public_service_connection");
            check();
            connection = newConnection(generation);
            Object result = create.invoke(null, context, connection);
            if (result != null) adoptCar(result);
            // ServiceConnection callback may arrive later; bound timeout covers the silent case.
            main.removeCallbacks(bindTimeout);
            main.postDelayed(bindTimeout, BIND_TIMEOUT_MS);
            return true;
        } catch (CancellationException stopped) {
            failed("stopped"); return false;
        } catch (Throwable problem) {
            failed(errorCode(problem)); return false;
        }
    }

    private final Runnable bindTimeout = () -> {
        if (!sessionActive || serviceConnected || managerReady) return;
        failed("binding_timeout");
        scheduleRetry();
    };

    private ServiceConnection newConnection(int token) {
        return new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                if (!sessionActive || token != generation) return;
                serviceConnected = true;
                try {
                    stage("service_connected");
                    Class<?> stub = classes.load(STUB);
                    asInterface = publicStatic(stub, "asInterface", IBinder.class);
                    if (asInterface == null) { failed("method_not_available"); return; }
                    Object iCar = asInterface.invoke(null, binder);
                    if (iCar == null) { failed("null_binding"); return; }
                    Class<?> carType = classes.load(ECARX_CAR);
                    Method createBound = publicStatic(carType, "createCar", Context.class, classes.load(IECARX_CAR));
                    if (createBound != null) {
                        Object bound = createBound.invoke(null, context, iCar);
                        if (bound != null) adoptCar(bound);
                    }
                    if (car == null) { failed("null_car"); return; }
                    connectAndBind();
                } catch (Throwable problem) {
                    failed(errorCode(problem));
                }
            }
            @Override public void onServiceDisconnected(ComponentName name) {
                if (!sessionActive || token != generation) return;
                failure("connection_lost");
                releaseConnection();
                if (sessionActive) scheduleRetry();
            }
            @Override public void onBindingDied(ComponentName name) {
                if (!sessionActive || token != generation) return;
                failure("binding_died");
                releaseConnection();
                if (sessionActive) scheduleRetry();
            }
            @Override public void onNullBinding(ComponentName name) {
                if (!sessionActive || token != generation) return;
                failure("null_binding");
                releaseConnection();
                if (sessionActive) scheduleRetry();
            }
        };
    }

    private void adoptCar(Object value) {
        car = value;
        recovery.connected();
        stage("car_created_via_public_api");
    }

    private void connectAndBind() throws Throwable {
        check();
        getCarManager = findMethod(car.getClass(), "getCarManager", String.class);
        if (getCarManager == null) { failed("method_not_available"); return; }
        stage("get_car_manager_car_signal");
        Object value = getCarManager.invoke(car, "car_signal");
        if (value == null) { failed("null_manager"); return; }
        manager = value;
        managerReady = true;
        stage("car_signal_manager_ready");
        readSignalIds();
        register();
    }

    /** Field NAMES only; values stay unknown unless a public static int field is readable. */
    private void readSignalIds() {
        JSONArray slots = new JSONArray();
        try {
            Class<?> managerType = classes.load(MANAGER);
            for (String[] slot : SIGNAL_FIELDS) {
                JSONObject info = new JSONObject().put("slot", slot[0]).put("candidates", new JSONArray());
                for (int i = 1; i < slot.length; i++) {
                    String name = slot[i];
                    JSONObject candidate = new JSONObject().put("field", name).put("value_read", false);
                    try {
                        Field field = managerType.getField(name);
                        boolean usable = field.getType() == int.class
                                && Modifier.isStatic(field.getModifiers());
                        candidate.put("status", usable ? "visible_metadata_only" : "unexpected_type");
                        if (usable) {
                            int id = field.getInt(null);
                            if (id > 0) { signalIds.put(name, id); candidate.put("field_value_visible", true); }
                        }
                    } catch (NoSuchFieldException absent) {
                        candidate.put("status", "not_found_in_visible_class");
                    } catch (IllegalAccessException denied) {
                        candidate.put("status", "field_access_denied");
                    }
                    info.getJSONArray("candidates").put(candidate);
                }
                slots.put(info);
            }
        } catch (Throwable unavailable) {
            stageTrace.put(event("signal_id_metadata_unavailable", errorCode(unavailable)));
        }
        signalIdSlots = slots;
    }
    private JSONArray signalIdSlots = new JSONArray();

    private void register() throws Throwable {
        check();
        Class<?> callbackType = classes.load(CALLBACK);
        Class<?> filterType = classes.load(FILTER);
        Class<?> valueType = classes.load(VALUE);
        propertyId = publicInstance(valueType, "getPropertyId");
        propertyValue = publicInstance(valueType, "getValue");
        if (propertyId == null || propertyValue == null) { failed("method_not_available"); return; }
        Object handler = Proxy.newProxyInstance(callbackType.getClassLoader(), new Class<?>[] {callbackType},
            (InvocationHandler) (proxy, method, args) -> onCallback(method.getName(), args, method.getReturnType()));

        // SignalFilter is optional evidence: failure to tune it never triggers an overload bypass.
        try {
            Method filterCtor = filterType.getMethod("newInstance");
            filter = filterCtor.invoke(null);
        } catch (Throwable ignored) {
            try { filter = filterType.getConstructor().newInstance(); }
            catch (Throwable unavailable) { filter = null; }
        }
        stage("filter_ready");
        stageTrace.put(event("filter_ready", filter == null ? "no_public_filter_constructed" : "constructed"));

        // Public overload order mirrors the observed reference; a denial is not retried with a
        // different identity or a hidden API.
        registerCallback = findOverload(manager.getClass(), "registerCallback", callbackType);
        if (registerCallback == null) { failed("method_not_available"); return; }
        unregisterCallback = findUnregister(manager.getClass(), callbackType);
        boolean registered = false;
        if (registerCallback.getParameterTypes().length == 2) {
            registered = bool(invoke(registerCallback, manager, handler, filter));
        } else if (registerCallback.getParameterTypes().length == 3) {
            Class<?> third = registerCallback.getParameterTypes()[2];
            Object extra = null;
            if (third == Looper.class || Looper.class.isAssignableFrom(third)) {
                extra = Looper.getMainLooper();
            } else if (third == Handler.class || third.isAssignableFrom(Handler.class)) {
                extra = new Handler(Looper.getMainLooper());
            } else if (java.util.concurrent.Executor.class.isAssignableFrom(third)) {
                final java.util.concurrent.Executor mainExecutor = command -> main.post(command);
                extra = mainExecutor;
            }
            if (extra != null) registered = bool(invoke(registerCallback, manager, handler, filter, extra));
        }
        if (!registered) { failed("registration_rejected"); return; }
        callback = handler;
        callbackRegistered = true;
        accepting = true;
        recovery.connected();
        stage("receiving_read_only");
    }

    private Object onCallback(String name, Object[] args, Class<?> returnType) {
        if ("getPropertyId".equals(name)) return -1;
        if ("getValue".equals(name)) return null;
        boolean change = "onChangeEvent".equals(name) || "onPropertyChanged".equals(name);
        if (!sessionActive || !accepting) { increment(callbacksIgnored); return defaultValue(returnType); }
        if (!change || args == null || args.length == 0) return defaultValue(returnType);
        try {
            Object value = args[0];
            if (value == null) return defaultValue(returnType);
            Object id = propertyId.invoke(value);
            Object raw = propertyValue.invoke(value);
            if (!(id instanceof Integer) || !(raw instanceof Number)) { increment(callbacksIgnored); return defaultValue(returnType); }
            int key = (Integer) id;
            if (!signalIds.containsValue(key)) { increment(callbacksIgnored); return defaultValue(returnType); }
            long now = SystemClock.elapsedRealtime();
            synchronized (this) {
                increment(callbacksReceived);
                JSONObject previous = observed.get(key);
                int count = previous == null ? 1 : Math.min(LIMIT, previous.optInt("count") + 1);
                observed.put(key, new JSONObject().put("property_id", key)
                        .put("count", count).put("received_elapsed_ms", now)
                        .put("raw_value", ((Number) raw).doubleValue())
                        .put("status", "callback_received_unverified")
                        .put("source_freshness_verified", false).put("unit_verified", false));
            }
        } catch (Throwable ignored) { increment(callbacksIgnored); }
        return defaultValue(returnType);
    }

    synchronized JSONObject evidence() {
        try {
            JSONArray signals = new JSONArray();
            long now = SystemClock.elapsedRealtime();
            synchronized (this) {
                for (Map.Entry<Integer, JSONObject> entry : observed.entrySet()) {
                    JSONObject item = new JSONObject(entry.getValue().toString());
                    item.put("age_ms", Math.max(0, now - entry.getValue().optLong("received_elapsed_ms")));
                    item.put("fresh", now >= entry.getValue().optLong("received_elapsed_ms")
                            && now - entry.getValue().optLong("received_elapsed_ms") < MAX_AGE_MS);
                    signals.put(item);
                }
            }
            return new JSONObject()
                    .put("implemented", true)
                    .put("public_entry", "ECarXCar.createCar(Context,ServiceConnection)")
                    .put("stage", stage).put("failure", failure)
                    .put("service_connected", serviceConnected).put("manager_ready", managerReady)
                    .put("callback_registered", callbackRegistered).put("accepting", accepting)
                    .put("receiving", accepting).put("attempts", recovery.attempts())
                    .put("recovery", recovery.evidence(now)).put("trace", trace.evidence())
                    .put("stage_trace", new JSONArray(stageTrace.toString()))
                    .put("signal_id_slots", new JSONArray(signalIdSlots.toString()))
                    .put("callbacks_received", callbacksReceived.get()).put("callbacks_ignored", callbacksIgnored.get())
                    .put("signals", signals)
                    .put("hidden_binder_lookup", false).put("identity_or_signature_borrowed", false)
                    .put("vehicle_writes_attempted", false).put("mode_switches_attempted", false)
                    .put("vehicle_connection_verified", false).put("units_verified", false)
                    .put("source_freshness_verified", false).put("used_for_instrument", false);
        } catch (JSONException impossible) { return new JSONObject(); }
    }

    boolean retryPending() { return !closed && recovery.pending(); }

    private void scheduleRetry() {
        if (!sessionActive || !recovery.pending()) return;
        long delay = recovery.delay(SystemClock.elapsedRealtime());
        main.removeCallbacks(retry);
        main.postDelayed(retry, Math.max(0, delay));
    }
    private final Runnable retry = () -> {
        if (closed || !sessionActive) return;
        releaseConnection();
        open(allowed);
    };

    void stopAccepting() {
        sessionActive = false;
        accepting = false;
        recovery.stop();
        main.removeCallbacks(bindTimeout);
        main.removeCallbacks(retry);
    }

    void close() {
        stopAccepting();
        if (closed) return;
        closed = true;
        releaseConnection();
        stage("stopped");
    }

    private void releaseConnection() {
        accepting = false;
        serviceConnected = false;
        managerReady = false;
        callbackRegistered = false;
        generation++;
        try {
            if (callback != null && manager != null && unregisterCallback != null)
                unregisterCallback.invoke(manager, callback);
        } catch (Throwable ignored) { /* Cleanup is best effort; never write to the vehicle. */ }
        if (connection != null && car != null) {
            Method disconnect = publicInstance(car.getClass(), "disconnect");
            if (disconnect != null) {
                try { disconnect.invoke(car); } catch (Throwable ignored) {}
            }
        }
        car = null; manager = null; callback = null; filter = null; connection = null;
        unregisterCallback = null;
        synchronized (this) { observed.clear(); }
    }

    private void check() {
        if (!allowed.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new CancellationException("Probe stopped");
    }
    private void stage(String value) {
        stage = value;
        trace.add(value, recovery.attempts(), "");
        stageTrace.put(event(value, ""));
    }
    private void failed(String reason) {
        failure = reason;
        stage = reason;
        recovery.failed(reason, SystemClock.elapsedRealtime());
        trace.add(stage, recovery.attempts(), reason);
        stageTrace.put(event("failed", reason));
    }
    private void failure(String reason) {
        failure = reason;
        stageTrace.put(event("connection_lost", reason));
    }
    private JSONObject event(String name, String detail) {
        try {
            return new JSONObject().put("event", name)
                    .put("elapsed_ms", Math.max(0, SystemClock.elapsedRealtime() - startedAt))
                    .put("detail", bounded(detail));
        } catch (JSONException impossible) { return new JSONObject(); }
    }

    static Method publicStatic(Class<?> type, String name, Class<?>... params) {
        try {
            Method m = type.getMethod(name, params);
            return Modifier.isStatic(m.getModifiers()) ? m : null;
        } catch (NoSuchMethodException absent) { return null; }
    }
    static Method publicInstance(Class<?> type, String name) {
        try {
            Method m = type.getMethod(name);
            return Modifier.isStatic(m.getModifiers()) ? null : m;
        } catch (NoSuchMethodException absent) { return null; }
    }
    private static Method findMethod(Class<?> type, String name, Class<?>... params) {
        try { return type.getMethod(name, params); } catch (NoSuchMethodException absent) { return null; }
    }
    private static Method findOverload(Class<?> type, String name, Class<?> callbackType) {
        Method best = null;
        for (Method m : type.getMethods()) {
            if (!name.equals(m.getName()) || m.getParameterTypes().length < 2) continue;
            if (!m.getParameterTypes()[0].isAssignableFrom(callbackType)) continue;
            if (best == null || m.getParameterTypes().length > best.getParameterTypes().length) best = m;
        }
        return best;
    }
    private static Method findUnregister(Class<?> type, Class<?> callbackType) {
        for (Method m : type.getMethods()) {
            if (m.getName().startsWith("unregister") && m.getParameterTypes().length == 1
                    && m.getParameterTypes()[0].isAssignableFrom(callbackType)) return m;
        }
        return null;
    }
    private static Object invoke(Method m, Object target, Object... args) throws Throwable {
        try { return m.invoke(target, args); }
        catch (InvocationTargetException cause) { throw cause.getCause() == null ? cause : cause.getCause(); }
    }
    private static boolean bool(Object value) { return value instanceof Boolean && (Boolean) value; }
    private static void increment(AtomicInteger counter) {
        counter.updateAndGet(v -> Math.min(1_000_000, v + 1));
    }
    static String errorCode(Throwable problem) {
        Throwable cause = problem;
        for (int i = 0; i < 4 && cause instanceof InvocationTargetException && cause.getCause() != null; i++)
            cause = cause.getCause();
        if (cause instanceof SecurityException) return "permission_denied";
        if (cause instanceof ClassNotFoundException) return "api_not_visible";
        if (cause instanceof NoSuchMethodException) return "method_not_available";
        if (cause instanceof NoSuchFieldException) return "field_not_available";
        if (cause instanceof CancellationException || cause instanceof InterruptedException) return "stopped";
        if (cause instanceof LinkageError) return "api_dependency_error";
        return "api_call_failed";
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
    private static String bounded(String value) {
        return value == null ? "" : value.length() <= 240 ? value : value.substring(0, 240);
    }
}
