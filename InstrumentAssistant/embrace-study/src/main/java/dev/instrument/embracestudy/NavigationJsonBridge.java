package dev.instrument.embracestudy;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import com.autonavi.amapauto.aidl.IJsonProtocolInterface;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Passive owned registration; recovery never outlives the explicit parked session. */
final class NavigationJsonBridge {
    static final String ACTION = "com.autonavi.amapauto.aidl.json_protocol_service";
    static final String SERVICE_CLASS = "com.autonavi.amapauto.protocol.service.JsonProtocolService";
    /** Published Amap auto (9.5 head-unit builds): com.autonavi.amapauto exports the JSON service. */
    static final ComponentName AMAP_SERVICE = new ComponentName("com.autonavi.amapauto", SERVICE_CLASS);
    /**
     * Amap auto lite / co-existence builds (e.g. 7.5) repackage the same public JSON service under
     * com.autonavi.amapautolite. Binding it as a third source lets the diagnostic subscription see
     * cruise lights even when the full head-unit package is not installed (as on a bench device).
     */
    static final ComponentName AMAP_LITE_SERVICE = new ComponentName("com.autonavi.amapautolite", SERVICE_CLASS);
    /** Factory Geely map on LYNK OS N. Kept as the legacy primary constant used by diagnostics. */
    static final ComponentName SERVICE = new ComponentName("com.geely.map", SERVICE_CLASS);
    static final String DESCRIPTOR = "com.autonavi.amapauto.aidl.IJsonProtocolInterface";
    static final long BIND_TIMEOUT_MS = 2000;
    interface Listener {
        void changed(TrafficLightCountdown light, NavigationRoute route, JSONObject evidence);
        default void guidanceChanged(NavigationGuidance guidance) {}
        /** Explicit 30200 navigation-end: held junction snapshots must be released. */
        default void navigationEnded() {}
    }
    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final String client;
    private final long deadline;
    private final boolean fixedDeadline;
    private final BooleanSupplier sessionAllowed;
    /** The single map package this bridge instance owns; the router owns one bridge per map. */
    private final ComponentName service;
    private final ConnectionRecovery recovery = new ConnectionRecovery();
    private final ConnectionTrace trace = new ConnectionTrace();
    private final Object lifecycle = new Object();
    private volatile boolean active, closed;
    private volatile int generation, serviceUid = -1;
    private boolean bound;
    private int messages, disconnects, registrations, validLightUpdates, validRouteUpdates, validGuidanceUpdates;
    private JSONObject lastLightObservation;
    private JSONObject lastGuidanceObservation;
    private JSONObject lastGuidanceInput;
    private String stage = "not_started", parseStatus = "no_messages", lastFailure = "";
    /** Binder-reported interface token observed on the connected map service, for diagnostics. */
    private volatile String observedDescriptor = "";
    private String resolutionRoute = "not_attempted";
    private volatile String cleanup = "not_requested";
    private int protocol = -1;
    private long lastMessageAt = -1;
    private TrafficLightCountdown light = TrafficLightCountdown.waiting();
    /** Lane directions the map actually reported, reused only when a later message omits dir. */
    private final int[] rememberedDirections = new int[TrafficLightCountdown.MAX_SLOTS];
    { java.util.Arrays.fill(rememberedDirections, -1); }
    private NavigationRoute route = NavigationRoute.noData();
    private NavigationGuidance guidance = NavigationGuidance.waiting();
    private ServiceConnection connection;
    private Registration registered;
    private Runnable bindingTimeout;
    private final Runnable retry = this::attempt;
    private final Runnable expire = this::close;
    private final AtomicInteger pendingMessages = new AtomicInteger();
    private final AtomicInteger wrongUid = new AtomicInteger(), stale = new AtomicInteger();
    private final AtomicInteger invalidSize = new AtomicInteger(), queueFull = new AtomicInteger();
    private final JSONObject protocols = new JSONObject(), parseCounts = new JSONObject();
    /** protocol id -> observed field names; the red/green-light probe. Never holds values. */
    private final JSONObject keyShapes = new JSONObject();
    private int requestsSent, subscribeFailures;
    private final JSONArray subscribeLog = new JSONArray();
    /**
     * Protocol ids this build decodes. 80189/80194 are the light pair, 30407/30435 the turn-by-turn
     * and route segments. Left unchanged since 0.6.31.
     */
    private static final int[] SUBSCRIBE_PROTOCOLS = {80189, 80194, 30407, 30435};

    private static final class Registration {
        final IJsonProtocolInterface service;
        final IJsonProtocolReceiveInterface receiver;
        Registration(IJsonProtocolInterface service, IJsonProtocolReceiveInterface receiver) {
            this.service = service; this.receiver = receiver;
        }
    }
    NavigationJsonBridge(Context context, Listener listener) {
        this(context, listener, SystemClock.elapsedRealtime() + 30_000, () -> true, true, SERVICE);
    }
    NavigationJsonBridge(Context context, Listener listener, BooleanSupplier allowed) {
        this(context, listener, Long.MAX_VALUE, allowed, false, SERVICE);
    }
    NavigationJsonBridge(Context context, Listener listener, long deadline, BooleanSupplier allowed) {
        this(context, listener, deadline, allowed, true, SERVICE);
    }
    /** Package-private entry used by the multi-source router to target one map package. */
    NavigationJsonBridge(Context context, Listener listener, long deadline,
            BooleanSupplier allowed, boolean fixedDeadline, ComponentName service) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.deadline = deadline;
        this.fixedDeadline = fixedDeadline;
        sessionAllowed = allowed;
        this.service = service == null ? SERVICE : service;
        client = this.context.getPackageName() + ".parked." + java.util.UUID.randomUUID();
    }
    void connect() {
        if (closed || active || !sessionAllowed.getAsBoolean() || expired()) return;
        active = true;
        if (fixedDeadline)
            main.postDelayed(expire, Math.max(0, deadline - SystemClock.elapsedRealtime()));
        attempt();
    }
    private boolean inSession() {
        return active && !closed && sessionAllowed.getAsBoolean() && !expired();
    }
    private boolean expired() {
        return fixedDeadline && SystemClock.elapsedRealtime() >= deadline;
    }
    private boolean allowed(int token) { return inSession() && generation == token; }
    private void stage(String value) {
        stage = value;
        trace.add(value, recovery.attempts(), "");
        emit();
    }
    private void attempt() {
        if (!inSession() || !recovery.begin(SystemClock.elapsedRealtime())) return;
        int token = ++generation;
        try {
            stage("resolving_service");
            if (!allowed(token)) return;
            Intent intent = new Intent(ACTION).setComponent(service);
            ResolveInfo resolved = context.getPackageManager().resolveService(intent, 0);
            ServiceInfo info = resolved == null ? null : resolved.serviceInfo;
            resolutionRoute = "explicit_intent_resolution";
            if (info == null) {
                try {
                    // A known exported component can be visible even when an OEM
                    // resolver omits the action match. Never discover/bind other apps.
                    info = context.getPackageManager().getServiceInfo(service, 0);
                    resolutionRoute = "public_explicit_component_metadata";
                } catch (android.content.pm.PackageManager.NameNotFoundException missing) {
                    resolutionRoute = "not_resolved";
                }
            }
            if (info == null || !service.getPackageName().equals(info.packageName)
                    || !service.getClassName().equals(info.name)) { fail("service_missing"); return; }
            if (!info.exported || !info.enabled || info.applicationInfo == null || !info.applicationInfo.enabled) {
                fail("service_not_exported_or_disabled"); return;
            }
            if (info.permission != null && !info.permission.isEmpty()
                    && context.checkSelfPermission(info.permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                fail("service_permission_denied"); return;
            }
            serviceUid = info.applicationInfo.uid;
            connection = new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                    if (!allowed(token) || !service.equals(name)) return;
                    stage("checking_descriptor");
                    if (!allowed(token)) return;
                    worker.execute(() -> register(binder, token));
                }
                @Override public void onServiceDisconnected(ComponentName name) {
                    if (allowed(token)) { disconnects++; fail("service_disconnected"); }
                }
                @Override public void onBindingDied(ComponentName name) {
                    if (allowed(token)) { disconnects++; fail("binding_died"); }
                }
                @Override public void onNullBinding(ComponentName name) {
                    if (allowed(token)) fail("null_binding");
                }
            };
            // Set before bindService: synchronous facade callbacks must not be
            // overwritten by "binding" after registration or failure.
            stage("binding");
            if (!allowed(token)) return;
            ServiceConnection attemptedConnection = connection;
            boolean accepted = context.bindService(intent, attemptedConnection, Context.BIND_AUTO_CREATE);
            if (!allowed(token)) {
                if (accepted) try { context.unbindService(attemptedConnection); } catch (RuntimeException ignored) {}
                return;
            }
            bound = accepted;
            if (!bound) { fail("bind_rejected"); return; }
            bindingTimeout = () -> { if (allowed(token)) fail("binding_timeout"); };
            long timeout = fixedDeadline
                    ? Math.min(BIND_TIMEOUT_MS, Math.max(0, deadline - SystemClock.elapsedRealtime()))
                    : BIND_TIMEOUT_MS;
            main.postDelayed(bindingTimeout, timeout);
        } catch (RuntimeException failure) { fail(VehicleSensorProbe.errorCode(failure)); }
    }
    private void register(IBinder binder, int token) {
        Registration candidate = null;
        boolean attempted = false, installed = false;
        try {
            if (!allowed(token)) return;
            String observed;
            try { observed = binder == null ? "null_binder" : String.valueOf(binder.getInterfaceDescriptor()); }
            catch (Exception failure) { observed = "descriptor_error:" + VehicleSensorProbe.errorCode(failure); }
            observedDescriptor = observed;
            // Some head-unit Amap builds bind a Binder whose interface descriptor is empty
            // while still enforcing DESCRIPTOR in onTransact. Allow that empty token only;
            // any explicitly different interface name is still rejected.
            boolean descriptorUnreported = observed.isEmpty();
            if (!DESCRIPTOR.equals(observed) && !descriptorUnreported) {
                main.post(() -> { if (allowed(token)) fail("descriptor_mismatch"); });
                return;
            }
            IJsonProtocolInterface service = IJsonProtocolInterface.Stub.asInterface(binder);
            IJsonProtocolReceiveInterface receiver = new IJsonProtocolReceiveInterface.Stub() {
                @Override public void received(String json) { receive(json, token); }
                @Override public String receivedSync(String json) { receive(json, token); return null; }
            };
            candidate = new Registration(service, receiver);
            if (!allowed(token)) return;
            main.post(() -> { if (allowed(token)) stage("registering_callback"); });
            attempted = true;
            service.registerReceive(client, receiver);
            synchronized (lifecycle) {
                if (allowed(token)) { registered = candidate; installed = true; }
            }
            final IJsonProtocolInterface subscribed = installed && candidate != null
                    ? candidate.service : null;
            if (installed) main.post(() -> {
                if (!allowed(token)) return;
                if (bindingTimeout != null) main.removeCallbacks(bindingTimeout);
                registrations++;
                recovery.connected();
                stage("registered_waiting_data");
                if (subscribed != null) subscribe(subscribed, token);
            });
        } catch (Exception failure) {
            String reason = VehicleSensorProbe.errorCode(failure);
            main.post(() -> { if (allowed(token)) fail(reason); });
        } finally {
            // A registration returning after timeout/close is never handed to a new
            // generation. Clean it here even after executor.shutdown().
            if (attempted && !installed) unregister(candidate);
        }
    }
    /**
     * Actively asks Amap for the protocols this build decodes.
     *
     * <p>The passive callback had delivered nothing but {@code 30201} status heartbeats across
     * several real-car runs, so a subscription is the only lever left that can change the data
     * flow without guessing at payload contents. The request envelope is not documented, so two
     * wire shapes are tried in order — plain {@code {"protocolId":N}} first, then
     * {@code {"protocolId":N,"type":"subscribe"}} if nothing new arrived after 4.5 s. Every attempt
     * is recorded; failures never abort the passive path and never touch the projection.
     */
    private void subscribe(IJsonProtocolInterface service, int token) {
        sendSubscribeRound(service, token, 0, "protocol_id_only");
    }

    private void sendSubscribeRound(final IJsonProtocolInterface service, final int token,
            final int round, final String shape) {
        for (int i = 0; i < SUBSCRIBE_PROTOCOLS.length; i++) {
            final int protocolId = SUBSCRIBE_PROTOCOLS[i];
            main.postDelayed(() -> sendSubscribe(service, token, protocolId, shape), 400L * i);
        }
        if (round == 0) main.postDelayed(() -> {
            if (!allowed(token) || !inSession()) return;
            if (decodedProtocolMessages() > 0) return;
            sendSubscribeRound(service, token, 1, "protocol_id_and_type");
        }, 4500L);
    }

    /**
     * Source-reported updates worth decoding, not bare protocol acknowledgements.
     * Amap head-unit builds answer a subscribe request with a resultCode frame that
     * carries the same protocolId; counting those frames as decoded data suppressed
     * the second request envelope before any real traffic light could arrive.
     */
    private int decodedProtocolMessages() {
        return validLightUpdates + validGuidanceUpdates + validRouteUpdates;
    }

    private void sendSubscribe(IJsonProtocolInterface service, int token, int protocolId, String shape) {
        if (!allowed(token) || !inSession()) return;
        try {
            JSONObject request = new JSONObject().put("protocolId", protocolId);
            if ("protocol_id_and_type".equals(shape)) request.put("type", "subscribe");
            service.request(client, request.toString());
            requestsSent++;
            noteSubscribe(protocolId, shape, "sent");
        } catch (Exception failure) {
            subscribeFailures++;
            noteSubscribe(protocolId, shape, VehicleSensorProbe.errorCode(failure));
        }
    }

    private void noteSubscribe(int protocolId, String shape, String outcome) {
        if (subscribeLog.length() >= 24) return;
        try {
            subscribeLog.put(new JSONObject().put("protocol_id", protocolId).put("shape", shape)
                    .put("outcome", outcome));
        } catch (JSONException ignored) {}
    }

    private void receive(String json, int token) {
        if (!allowed(token)) { VehicleSensorProbe.increment(stale); return; }
        if (Binder.getCallingUid() != serviceUid) { VehicleSensorProbe.increment(wrongUid); return; }
        if (json == null || json.length() > NavigationProtocol.MAX_CHARS) {
            VehicleSensorProbe.increment(invalidSize); return;
        }
        if (pendingMessages.incrementAndGet() > 16) {
            pendingMessages.decrementAndGet(); VehicleSensorProbe.increment(queueFull); return;
        }
        main.post(() -> {
            pendingMessages.decrementAndGet();
            if (!allowed(token)) { VehicleSensorProbe.increment(stale); return; }
            NavigationProtocol.Update update = NavigationProtocol.decode(json, SystemClock.uptimeMillis());
            if ("navigation_ended".equals(update.status)) listener.navigationEnded();
            messages = Math.min(1_000_000, messages + 1);
            protocol = update.protocol;
            parseStatus = update.status;
            lastMessageAt = SystemClock.elapsedRealtime();
            // Keep bounded numeric IDs, not arbitrary JSON: previously all guide messages were "other".
            boolean knownProtocol = protocol == 80189 || protocol == 80194 || protocol == 30435
                    || protocol == 30407 || protocol == 30200;
            String protocolKey = protocol < 0 ? "invalid"
                    : knownProtocol || protocols.has(Integer.toString(protocol)) || protocols.length() < 16
                            ? Integer.toString(protocol) : "other";
            count(protocols, protocolKey);
            count(parseCounts, parseStatus);
            noteKeyShape(protocol, update.keyShape);
            if (update.lightChanged) {
                light = TrafficLightCountdown.withRememberedDirections(
                        update.light, rememberedDirections);
                TrafficLightCountdown.rememberDirections(light, rememberedDirections);
                if (light.mode == TrafficLightCountdown.Mode.LIVE) {
                    validLightUpdates = Math.min(1_000_000, validLightUpdates + 1);
                    try {
                        lastLightObservation = new JSONObject().put("phase", light.reportedPhase.name())
                                .put("source_reported_seconds", light.reportedSeconds).put("direction", light.direction)
                                .put("received_elapsed_ms", lastMessageAt).put("source_timestamp_verified", false)
                                .put("historical_only", true);
                    } catch (JSONException ignored) {}
                }
            }
            if (update.routeChanged) {
                route = update.route;
                if (route.mode == NavigationRoute.Mode.LIVE)
                    validRouteUpdates = Math.min(1_000_000, validRouteUpdates + 1);
            }
            if (update.guidanceChanged) {
                guidance = update.guidance;
                if (protocol == 30407) {
                    try {
                        lastGuidanceInput = new JSONObject().put("numeric_fields", update.guidanceFields)
                                .put("parse_status", update.status).put("received_elapsed_ms", lastMessageAt)
                                .put("historical_only", true);
                    } catch (JSONException ignored) {}
                }
                if (guidance.visible(SystemClock.uptimeMillis())) {
                    validGuidanceUpdates = Math.min(1_000_000, validGuidanceUpdates + 1);
                    try {
                        lastGuidanceObservation = new JSONObject().put("protocol_id", 30407)
                                .put("normalized_icon", guidance.icon).put("turn", guidance.turn.name())
                                .put("segment_remaining_meters", guidance.distanceMeters)
                                .put("car_direction_raw", guidance.headingDegrees).put("roundabout_exit", guidance.exitNumber)
                                .put("next_road_present", !guidance.nextRoad.isEmpty())
                                .put("received_elapsed_ms", lastMessageAt).put("historical_only", true)
                                .put("source_timestamp_verified", false);
                    } catch (JSONException ignored) {}
                }
            }
            emit();
        });
    }
    /**
     * Keeps one field-name sample per protocol id. Unknown protocols are sampled too, which is how
     * a red/green-light payload hidden in an unexpected id becomes visible without guessing.
     */
    private void noteKeyShape(int protocolId, JSONArray shape) {
        if (shape == null || shape.length() == 0) return;
        String key = protocolId < 0 ? "invalid" : Integer.toString(protocolId);
        JSONArray existing = keyShapes.optJSONArray(key);
        if (existing == null && keyShapes.length() >= 16) return;
        if (existing != null && existing.length() >= shape.length()) return;
        try { keyShapes.put(key, shape); }
        catch (JSONException ignored) { /* Evidence must never break the read path. */ }
    }

    /**
     * Turns the two protocol counters into a verdict readable on the head unit, so the two
     * real-car runs do not need a round trip through the developer. Evidence only: this never
     * sends a request, never changes parsing and never touches the projection.
     */
    static JSONObject lightProbeConclusion(int singleLight, int lightGroup) {
        return lightProbeConclusion(singleLight, lightGroup, 0);
    }

    static JSONObject lightProbeConclusion(int singleLight, int lightGroup, int requestsSent) {
        String conclusion;
        String action;
        boolean twoRounds;
        if (singleLight == 0 && lightGroup == 0) {
            conclusion = "not_delivered";
            action = "No 80189/80194 arrived. With the subscription enabled this now means the "
                    + "request envelope was rejected or the cluster is not navigating a lit "
                    + "junction; compare against subscribe_attempts before changing parsing.";
            twoRounds = true;
        } else if (singleLight > 0 && lightGroup > 0) {
            conclusion = "delivered_both";
            action = "Both protocols arrived. Decode using the real field names in "
                    + "protocol_key_shape; navigation and cruise can be wired together.";
            twoRounds = false;
        } else if (lightGroup > 0) {
            conclusion = "delivered_cruise_group_only";
            action = "80194 arrived. Decode from protocol_key_shape and check whether 80189 "
                    + "single-light is published at all.";
            twoRounds = true;
        } else {
            conclusion = "delivered_single_light_only";
            action = "80189 arrived but 80194 did not. Run the cruise round to decide whether "
                    + "cruise lights need a separate source.";
            twoRounds = true;
        }
        try {
            return new JSONObject().put("conclusion", conclusion)
                    .put("next_action", action)
                    .put("requires_two_rounds", twoRounds)
                    .put("requests_sent", requestsSent);
        } catch (JSONException impossible) {
            return new JSONObject();
        }
    }

    private static void count(JSONObject counters, String key) {
        try { counters.put(key, Math.min(1_000_000, counters.optInt(key) + 1)); }
        catch (JSONException ignored) {}
    }
    private void fail(String reason) {
        if (closed) return;
        lastFailure = reason;
        stage = reason;
        trace.add("connection_failed", recovery.attempts(), reason);
        detach();
        recovery.failed(reason, SystemClock.elapsedRealtime());
        emit();
        long delay = recovery.delay(SystemClock.elapsedRealtime());
        if (inSession() && recovery.pending()
                && (!fixedDeadline || SystemClock.elapsedRealtime() + delay < deadline))
            main.postDelayed(retry, delay);
    }
    private void emit() {
        listener.guidanceChanged(guidance);
        listener.changed(light, route, evidence());
    }
    JSONObject evidence() {
        try {
            return new JSONObject().put("probe", "exported_navigation_json_callback")
                    .put("service_package", service.getPackageName()).put("stage", stage)
                    .put("expected_descriptor", DESCRIPTOR)
                    .put("observed_descriptor", observedDescriptor)
                    .put("service_resolution_route", resolutionRoute)
                    .put("last_failure", lastFailure).put("recovery", recovery.evidence(SystemClock.elapsedRealtime()))
                    .put("trace", trace.evidence()).put("registrations_completed", registrations)
                    .put("disconnects", disconnects).put("messages", messages)
                    .put("valid_light_updates", validLightUpdates).put("valid_route_updates", validRouteUpdates)
                    .put("valid_guidance_updates", validGuidanceUpdates)
                    .put("last_guidance_observation", lastGuidanceObservation == null ? JSONObject.NULL
                            : new JSONObject(lastGuidanceObservation.toString()))
                    .put("last_guidance_input", lastGuidanceInput == null ? JSONObject.NULL
                            : new JSONObject(lastGuidanceInput.toString()))
                    .put("last_light_observation", lastLightObservation == null ? JSONObject.NULL
                            : new JSONObject(lastLightObservation.toString()))
                    .put("last_protocol_id", protocol).put("parse_status", parseStatus)
                    .put("protocol_counts", new JSONObject(protocols.toString()))
                    .put("parse_counts", new JSONObject(parseCounts.toString()))
                    .put("protocol_key_shape", new JSONObject(keyShapes.toString()))
                    .put("protocol_key_shape_scope", "field names only; no values, coordinates or road names")
                    .put("light_protocol_80189_messages", protocols.optInt("80189"))
                    .put("light_protocol_80194_messages", protocols.optInt("80194"))
                    .put("light_protocol_probe", lightProbeConclusion(
                            protocols.optInt("80189"), protocols.optInt("80194"), requestsSent))
                    .put("subscribe_attempts", new JSONObject().put("sent", requestsSent)
                            .put("failed", subscribeFailures).put("log", new JSONArray(subscribeLog.toString())))
                    .put("last_message_elapsed_ms", lastMessageAt < 0 ? JSONObject.NULL : lastMessageAt)
                    .put("rejected_uid", wrongUid.get()).put("rejected_stale_generation", stale.get())
                    .put("rejected_size", invalidSize.get()).put("rejected_queue_full", queueFull.get())
                    .put("light_recent", light.read(SystemClock.uptimeMillis()).seconds > 0)
                    .put("route_recent", route.mode == NavigationRoute.Mode.LIVE && route.visible(SystemClock.uptimeMillis()))
                    .put("guidance_recent", guidance.visible(SystemClock.uptimeMillis()))
                    .put("guidance_source", "passive_30407_callback").put("guidance_ttl_ms", NavigationGuidance.MAX_AGE_MS)
                    .put("fixed_session_deadline", fixedDeadline)
                    .put("sender_uid_validation_enabled", true).put("source_timestamp_verified", false)
                    .put("physical_navigation_verified", false).put("requests_sent", requestsSent)
                    .put("listener_cleanup", cleanup).put("raw_json_or_coordinates_retained", false);
        } catch (JSONException impossible) { return new JSONObject(); }
    }
    void close() {
        if (closed) return;
        closed = true;
        active = false;
        recovery.stop();
        main.removeCallbacks(expire);
        detach();
        stage("stopped");
        worker.shutdown();
    }
    private void detach() {
        Registration old;
        synchronized (lifecycle) { generation++; old = registered; registered = null; }
        main.removeCallbacks(retry);
        if (bindingTimeout != null) main.removeCallbacks(bindingTimeout);
        if (bound && connection != null) {
            try { context.unbindService(connection); } catch (RuntimeException ignored) {}
        }
        bound = false;
        connection = null;
        if (old != null) worker.execute(() -> unregister(old));
        light = TrafficLightCountdown.waiting();
        java.util.Arrays.fill(rememberedDirections, -1);
        route = NavigationRoute.noData();
        guidance = NavigationGuidance.waiting();
    }
    private void unregister(Registration registration) {
        cleanup = "unregister_attempted";
        try {
            registration.service.unregisterCallback(client, registration.receiver);
            cleanup = "unregister_returned";
        } catch (Exception failure) { cleanup = VehicleSensorProbe.errorCode(failure); }
    }
}
