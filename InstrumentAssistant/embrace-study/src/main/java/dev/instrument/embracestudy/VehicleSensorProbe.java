package dev.instrument.embracestudy;

import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Explicit, short-lived reads through the public API observed in the user's report. */
final class VehicleSensorProbe {
    static final String CAR = "com.ecarx.xui.adaptapi.car.Car";
    static final String ICAR = "com.ecarx.xui.adaptapi.car.ICar";
    static final String SENSOR = "com.ecarx.xui.adaptapi.car.sensor.ISensor";
    static final String VIRTUAL = "com.ecarx.xui.adaptapi.car.sensor.IVirtualSensor";
    static final String EVENT = "com.ecarx.xui.adaptapi.car.sensor.ISensorEvent";
    static final String LISTENER = SENSOR + "$ISensorListener";
    static final String[] SIGNALS = {
        "SENSOR_TYPE_CAR_SPEED", "SENSOR_TYPE_CAR_SPEED_FROM_IPK", "SENSOR_TYPE_RPM",
        "SENSOR_TYPE_GEAR", "SENSOR_TYPE_IGNITION_STATE",
        "TYPE_INS_FUEL_CONSUMPTION", "TYPE_AVG_FUEL_CONSUMPTION",
        "TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION", "TYPE_FUEL_PERCENTAGE",
        "SENSOR_TYPE_ENDURANCE_MILEAGE_FUEL"
    };
    interface ApiClasses { Class<?> load(String name) throws ClassNotFoundException; }
    private final Context context;
    private final ApiClasses classes;
    private volatile Object manager;
    private Class<?> sensorApi;
    private Method latest, latestEvent, supported;
    private volatile String stage = "not_started";
    private volatile String failure = "";
    private final ConnectionRecovery recovery = new ConnectionRecovery();
    private final ConnectionTrace trace = new ConnectionTrace();
    private volatile int connectionGeneration, reads;
    private final java.util.concurrent.atomic.AtomicInteger callbacksReceived = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger callbacksIgnored = new java.util.concurrent.atomic.AtomicInteger();
    private Method unregister;
    private Object listener;
    private boolean registrationAttempted, closed;
    private volatile boolean receiving;
    private BooleanSupplier callbackAllowed = () -> false;
    private String subscriptionStage = "not_started";
    private volatile String cleanup = "not_requested";
    private final Map<Integer, JSONObject> subscriptions = new LinkedHashMap<>();
    private final Map<Integer, JSONObject> callbacks = new LinkedHashMap<>();
    private final Map<Integer, String> supportUpdates = new LinkedHashMap<>();
    private String registerSignature = "not_resolved";
    private final JSONObject rateConstants = new JSONObject();
    private final JSONObject eventConstants = new JSONObject();

    VehicleSensorProbe(Context context) {
        this(context, name -> Class.forName(name, false, context.getClassLoader()));
    }

    VehicleSensorProbe(Context context, ApiClasses classes) {
        this.context = context.getApplicationContext();
        this.classes = classes;
    }

    boolean open(BooleanSupplier allowed) {
        if (closed) { failure = "stopped"; return false; }
        if (manager != null) return true;
        if (!recovery.begin(SystemClock.elapsedRealtime())) return false;
        failure = "";
        connectionGeneration++;
        try {
            check(allowed);
            stage("load_public_api");
            Class<?> carApi = classes.load(CAR);
            Class<?> iCarApi = classes.load(ICAR);
            sensorApi = classes.load(SENSOR);
            Method create = carApi.getMethod("create", Context.class);
            Method getSensors = iCarApi.getMethod("getSensorManager");
            latest = sensorApi.getMethod("getSensorLatestValue", int.class);
            try {
                latestEvent = sensorApi.getMethod("getSensorEvent", int.class);
                if (latestEvent.getReturnType() != int.class) latestEvent = null;
            } catch (NoSuchMethodException absent) { latestEvent = null; }
            supported = sensorApi.getMethod("isSensorSupported", int.class);
            if (!Modifier.isStatic(create.getModifiers()) || latest.getReturnType() != float.class)
                throw new NoSuchMethodException("Unexpected public API signature");
            stage("Car.create");
            check(allowed);
            Object car = create.invoke(null, context);
            if (car == null) { failed("null_car"); return false; }
            stage("ICar.getSensorManager");
            check(allowed);
            manager = getSensors.invoke(car);
            if (manager == null) { failed("null_sensor_manager"); return false; }
            stage("sensor_manager_created");
            recovery.connected();
            readEventConstants();
            subscribe(allowed);
            return true;
        } catch (Exception | LinkageError problem) {
            failed(errorCode(problem));
            // Keep a partially registered manager reachable for public listener cleanup.
            if (!registrationAttempted) manager = null;
            return false;
        }
    }

    private void stage(String value) {
        stage = value;
        trace.add(value, recovery.attempts(), "");
    }
    private void failed(String reason) {
        failure = reason;
        recovery.failed(reason, SystemClock.elapsedRealtime());
        trace.add(stage, recovery.attempts(), reason);
    }

    JSONObject poll(BooleanSupplier allowed) throws JSONException {
        check(allowed);
        if (manager == null && recovery.ready(SystemClock.elapsedRealtime())) open(allowed);
        JSONObject report = read(allowed);
        JSONArray signals = report.optJSONArray("signals");
        int resolved = 0, lost = 0;
        if (signals != null) for (int i = 0; i < signals.length(); i++) {
            JSONObject sample = signals.optJSONObject(i);
            if (sample.optInt("sensor_id", -1) <= 0) continue;
            resolved++;
            if ("api_call_failed".equals(sample.optString("status"))) lost++;
        }
        // Only a whole-manager call failure permits reconnect; missing fields and denied
        // individual subscriptions are not reasons to try another API or identity.
        if (manager != null && resolved > 0 && lost == resolved) {
            releaseConnection();
            stage("connection_lost");
            failed("connection_lost");
            report.put("sensor_manager_created", false).put("stage", stage).put("failure", failure)
                    .put("samples_are_from_lost_connection", true);
        }
        return report.put("connection", connectionEvidence());
    }

    JSONObject connectionEvidence() {
        try {
            return new JSONObject().put("stage", stage).put("failure", failure)
                    .put("recovery", recovery.evidence(SystemClock.elapsedRealtime()))
                    .put("trace", trace.evidence()).put("read_passes", reads)
                    .put("callbacks_received", callbacksReceived.get()).put("callbacks_ignored", callbacksIgnored.get())
                    .put("listener_cleanup", cleanup).put("accepting_callbacks", receiving)
                    .put("connection_generation", connectionGeneration)
                    .put("vehicle_connection_verified", false);
        } catch (JSONException ignored) { return new JSONObject(); }
    }

    boolean retryPending() { return !closed && recovery.pending(); }

    private Field signalField(String name) throws ClassNotFoundException, NoSuchFieldException {
        return (name.startsWith("TYPE_") ? classes.load(VIRTUAL) : sensorApi).getField(name);
    }

    private void readEventConstants() {
        for (String name : new String[] {"IGNITION_STATE_LOCK", "IGNITION_STATE_OFF",
                "GEAR_PARK", "GEAR_REVERSE", "GEAR_NEUTRAL", "GEAR_DRIVE"}) {
            try {
                Field field = classes.load(EVENT).getField(name);
                if (field.getType() == int.class && Modifier.isStatic(field.getModifiers()))
                    eventConstants.put(name, field.getInt(null));
            } catch (Exception | LinkageError unavailable) { /* Missing enums remain unknown, never guessed. */ }
        }
    }

    private void subscribe(BooleanSupplier allowed) {
        try {
            Class<?> callback = classes.load(LISTENER);
            if (!callback.isInterface()
                    || callback.getMethod("onSensorValueChanged", int.class, float.class).getReturnType() != void.class)
                throw new NoSuchMethodException("Unexpected callback signature");
            Method register;
            boolean withRate;
            try {
                register = sensorApi.getMethod("registerListener", callback, int.class, int.class);
                withRate = true;
                registerSignature = "registerListener(listener,int,int)";
            } catch (NoSuchMethodException absent) {
                register = sensorApi.getMethod("registerListener", callback, int.class);
                withRate = false;
                registerSignature = "registerListener(listener,int)";
            }
            for (Field rate : sensorApi.getFields()) {
                if (rate.getName().startsWith("RATE_") && rate.getType() == int.class
                        && Modifier.isStatic(rate.getModifiers()))
                    rateConstants.put(rate.getName(), rate.getInt(null));
            }
            unregister = sensorApi.getMethod("unregisterListener", callback);
            if (register.getReturnType() != boolean.class || unregister.getReturnType() != void.class)
                throw new NoSuchMethodException("Unexpected subscription signature");
            int token = connectionGeneration;
            listener = Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[] {callback},
                    (proxy, method, args) -> {
                        if (method.getDeclaringClass() == Object.class) {
                            if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                            if ("equals".equals(method.getName())) return args != null && proxy == args[0];
                            if ("toString".equals(method.getName())) return "ParkedPublicSensorListener";
                        }
                        if (token != connectionGeneration) { increment(callbacksIgnored); return null; }
                        if ("onSensorValueChanged".equals(method.getName()) && args != null
                                && args.length == 2 && args[0] instanceof Integer && args[1] instanceof Float)
                            observeCallback(token, (Integer) args[0], (Float) args[1], false);
                        if ("onSensorEventChanged".equals(method.getName()) && args != null
                                && args.length == 2 && args[0] instanceof Integer && args[1] instanceof Integer)
                            observeCallback(token, (Integer) args[0], (Integer) args[1], true);
                        if ("onSensorSupportChanged".equals(method.getName()) && args != null
                                && args.length == 2 && args[0] instanceof Integer) {
                            synchronized (this) {
                                if (token == connectionGeneration && receiving && callbackAllowed.getAsBoolean()
                                        && subscriptions.containsKey(args[0])) {
                                    String status = args[1] instanceof Enum<?> ? ((Enum<?>) args[1]).name() : "unknown";
                                    supportUpdates.put((Integer) args[0], status);
                                    if (!SensorSupport.active(status)) callbacks.remove((Integer) args[0]);
                                }
                            }
                        }
                        return null;
                    });
            callbackAllowed = allowed;
            receiving = true;
            subscriptionStage = "registration_attempted";
            trace.add(subscriptionStage, recovery.attempts(), "");
            for (String name : SIGNALS) {
                check(allowed);
                try {
                    Field field = signalField(name);
                    if (field.getType() != int.class || !Modifier.isStatic(field.getModifiers())) continue;
                    int id = field.getInt(null);
                    if (id <= 0) continue;
                    synchronized (this) {
                        // Aliased public fields share one registration and one callback record.
                        if (subscriptions.containsKey(id)) continue;
                        subscriptions.put(id, new JSONObject().put("field", name).put("status", "attempting")
                                .put("owner", name.startsWith("TYPE_") ? VIRTUAL : SENSOR)
                                .put("register_signature", registerSignature)
                                .put("requested_rate", withRate ? 0 : JSONObject.NULL)
                                .put("rate_semantics_verified", false)
                                .put("rate_source", withRate ? "reference_public_call_literal_0" : "sdk_default"));
                    }
                    check(allowed);
                    // Unregister even if register throws after partial SDK registration.
                    registrationAttempted = true;
                    // Same public overload and literal as the observed reference; no hidden API.
                    // Permission denial/rejection does not trigger a second overload attempt.
                    boolean accepted = (Boolean) (withRate ? register.invoke(manager, listener, id, 0)
                            : register.invoke(manager, listener, id));
                    synchronized (this) {
                        subscriptions.get(id).put("status", accepted ? "accepted_waiting_callback" : "registration_rejected");
                        subscriptions.get(id).put("registered_elapsed_ms", SystemClock.elapsedRealtime());
                    }
                } catch (CancellationException stopped) { throw stopped; }
                catch (Exception | LinkageError problem) {
                    synchronized (this) {
                        for (JSONObject item : subscriptions.values())
                            if ("attempting".equals(item.optString("status"))) item.put("status", errorCode(problem));
                    }
                }
            }
            subscriptionStage = "registration_completed";
            trace.add(subscriptionStage, recovery.attempts(), "");
        } catch (Exception | LinkageError problem) {
            subscriptionStage = errorCode(problem);
            trace.add("registration_failed", recovery.attempts(), subscriptionStage);
        }
    }

    private synchronized void observeCallback(int token, int id, Number raw, boolean event) {
        if (token != connectionGeneration || !receiving || !callbackAllowed.getAsBoolean() || !subscriptions.containsKey(id)) {
            increment(callbacksIgnored); return;
        }
        String field = subscriptions.get(id).optString("field");
        if (event != (field.equals("SENSOR_TYPE_GEAR") || field.equals("SENSOR_TYPE_IGNITION_STATE"))) return;
        try {
            JSONObject previous = callbacks.get(id);
            increment(callbacksReceived);
            int count = previous == null ? 1 : Math.min(1_000_000, previous.optInt("count") + 1);
            callbacks.put(id, new JSONObject().put("count", count)
                    .put("received_elapsed_ms", SystemClock.elapsedRealtime())
                    .put("kind", event ? "event" : "value")
                    .put("status", valid(raw, event) ? "callback_received_unverified" : "invalid_callback_value")
                    .put("raw_value", valid(raw, event) ? raw : JSONObject.NULL));
        } catch (JSONException ignored) { /* Never throw into an OEM callback dispatcher. */ }
    }

    void stopAccepting() {
        receiving = false;
        recovery.stop();
    }

    static void increment(java.util.concurrent.atomic.AtomicInteger counter) {
        counter.updateAndGet(value -> Math.min(1_000_000, value + 1));
    }

    void close() {
        stopAccepting();
        if (closed) return;
        closed = true;
        recovery.stop();
        releaseConnection();
        stage("stopped");
    }

    private void releaseConnection() {
        receiving = false;
        connectionGeneration++;
        cleanup = registrationAttempted ? "unregister_attempted" : "no_registration_attempted";
        try {
            if (registrationAttempted) {
                unregister.invoke(manager, listener);
                cleanup = "unregister_returned";
            }
        } catch (Exception | LinkageError failure) { cleanup = errorCode(failure); }
        // No public Car object release method was confirmed. Do not invent one.
        manager = null;
        listener = null;
        registrationAttempted = false;
        synchronized (this) {
            subscriptions.clear();
            callbacks.clear();
            supportUpdates.clear();
        }
        trace.add("listener_cleanup", recovery.attempts(), cleanup);
    }

    String cleanupStatus() { return cleanup; }

    private static boolean valid(float value) {
        return Float.isFinite(value) && value != Float.MIN_VALUE && value >= 0;
    }

    private static boolean valid(Number value, boolean event) {
        // OEM event enums are integers; float conversion can merge adjacent enum IDs.
        return event ? value instanceof Integer && value.intValue() >= 0 : valid(value.floatValue());
    }

    JSONObject read(BooleanSupplier allowed) throws JSONException {
        reads = Math.min(1_000_000, reads + 1);
        JSONObject report = new JSONObject().put("schema_version", 1)
                .put("scope_package", context.getPackageName())
                .put("android_api", android.os.Build.VERSION.SDK_INT)
                .put("probe", "public_ecarx_sensor_reads")
                .put("stage", stage).put("failure", failure)
                .put("sensor_manager_created", manager != null)
                .put("vehicle_connection_verified", false)
                .put("source_freshness_verified", false).put("units_verified", false)
                .put("used_for_instrument", false).put("physical_output_attempted", false)
                .put("hidden_api_used", false).put("vehicle_write_attempted", false);
        report.put("subscription_stage", subscriptionStage).put("listener_cleanup", cleanup)
                .put("register_signature", registerSignature)
                .put("public_rate_constants", new JSONObject(rateConstants.toString()))
                .put("public_event_constants", new JSONObject(eventConstants.toString()))
                .put("requested_signal_slots", SIGNALS.length)
                .put("getter_readings_used_for_theme", false)
                .put("callback_timestamp_is_local_receipt_only", true)
                .put("connection", connectionEvidence());
        JSONArray signals = new JSONArray();
        report.put("signals", signals);
        if (manager == null) return report;
        for (String name : SIGNALS) {
            check(allowed);
            JSONObject sample = new JSONObject().put("field", name)
                    .put("owner", name.startsWith("TYPE_") ? VIRTUAL : SENSOR)
                    .put("unit_verified", false).put("source_freshness_verified", false);
            signals.put(sample);
            try {
                Field field = signalField(name);
                if (field.getType() != int.class || !Modifier.isStatic(field.getModifiers()))
                    throw new NoSuchFieldException("Unexpected sensor field");
                check(allowed);
                int id = field.getInt(null);
                sample.put("sensor_id", id);
                if (id <= 0) { sample.put("status", "invalid_sensor_id"); continue; }
                check(allowed);
                Object support = supported.invoke(manager, id);
                sample.put("support", support instanceof Enum<?> ? ((Enum<?>) support).name() : "unknown");
                // A cached getter has no source timestamp. Even a finite zero is
                // only an observation, not proof of a valid or fresh vehicle signal.
                check(allowed);
                boolean isEvent = name.equals("SENSOR_TYPE_GEAR") || name.equals("SENSOR_TYPE_IGNITION_STATE");
                if (isEvent && latestEvent == null) throw new NoSuchMethodException("No public event getter");
                Number value;
                if (isEvent) value = (Integer) latestEvent.invoke(manager, id);
                else value = (Float) latest.invoke(manager, id);
                sample.put("read_completed_elapsed_ms", SystemClock.elapsedRealtime());
                if (!valid(value, isEvent)) {
                    sample.put("status", "invalid_raw_value").put("raw_value", JSONObject.NULL);
                } else {
                    sample.put("status", "raw_returned_unverified").put("raw_value", value);
                }
            } catch (CancellationException stopped) {
                throw stopped;
            } catch (Exception | LinkageError problem) {
                sample.put("status", errorCode(problem)).put("raw_value", JSONObject.NULL);
            }
            synchronized (this) {
                int id = sample.optInt("sensor_id", -1);
                JSONObject registration = subscriptions.get(id);
                JSONObject event = callbacks.get(id);
                if (supportUpdates.containsKey(id)) sample.put("support", supportUpdates.get(id));
                sample.put("subscription_status", registration == null ? subscriptionStage : registration.optString("status"));
                if (registration != null) sample.put("registration", new JSONObject(registration.toString()));
                if (event != null) sample.put("callback", new JSONObject(event.toString())
                        .put("age_ms", Math.max(0, SystemClock.elapsedRealtime() - event.optLong("received_elapsed_ms")))
                        .put("source_freshness_verified", false));
            }
        }
        return report;
    }

    static void check(BooleanSupplier allowed) {
        if (!allowed.getAsBoolean() || Thread.currentThread().isInterrupted())
            throw new CancellationException("Probe stopped");
    }

    static String errorCode(Throwable problem) {
        Throwable cause = problem;
        for (int i = 0; i < 4 && cause instanceof InvocationTargetException
                && cause.getCause() != null; i++) cause = cause.getCause();
        if (cause instanceof SecurityException) return "permission_denied";
        if (cause instanceof ClassNotFoundException) return "api_not_visible";
        if (cause instanceof NoSuchMethodException) return "method_not_available";
        if (cause instanceof NoSuchFieldException) return "field_not_available";
        if (cause instanceof CancellationException || cause instanceof InterruptedException) return "stopped";
        if (cause instanceof LinkageError) return "api_dependency_error";
        return "api_call_failed";
    }
}
