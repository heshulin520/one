package dev.instrument.embracestudy;

import android.content.Context;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Owns one passive JSON-protocol bridge per installed map package and merges their reports.
 *
 * <p>Two packages export the same public AIDL service ({@code
 * com.autonavi.amapauto.protocol.service.JsonProtocolService} under the action {@code
 * com.autonavi.amapauto.aidl.json_protocol_service}):
 * <ul>
 *   <li>{@code com.autonavi.amapauto} — the published Amap auto 9.5 head-unit build the user
 *       navigates with (traffic lights, lane guidance);</li>
 *   <li>{@code com.geely.map} — the factory LyNK OS N map.</li>
 * </ul>
 * The earlier build only bound the factory package, so whenever navigation ran in the 9.5 build
 * nothing was received. Each bridge keeps its own sender-UID validation, registration and
 * bounded recovery; this router simply forwards whichever map currently reports fresh data:
 * the live light with the newest receipt time, the live route/guidance with the newest receipt.
 * The evidence report keeps the single-source fields at top level (aggregated) and lists every
 * package under {@code sources}.
 */
final class NavigationSourceRouter {
    static final android.content.ComponentName[] SOURCES = {
            NavigationJsonBridge.AMAP_SERVICE, NavigationJsonBridge.AMAP_LITE_SERVICE,
            NavigationJsonBridge.SERVICE};
    private final List<NavigationJsonBridge> bridges = new ArrayList<>();
    private final NavigationJsonBridge.Listener listener;
    private final Object lock = new Object();
    private final TrafficLightCountdown[] lights;
    private final NavigationRoute[] routes;
    private final NavigationGuidance[] guidances;
    /**
     * Last source-reported 30407 junction, forwarded across sparse guidance gaps so every 80194
     * light emit does not reset the display's bounded {@link StudyScene#JUNCTION_HOLD_MS} hold.
     */
    private NavigationGuidance heldJunction = NavigationGuidance.waiting();

    NavigationSourceRouter(Context context, NavigationJsonBridge.Listener listener) {
        this(context, listener, SystemClock.elapsedRealtime() + 30_000, () -> true, true);
    }

    NavigationSourceRouter(Context context, NavigationJsonBridge.Listener listener, BooleanSupplier allowed) {
        this(context, listener, Long.MAX_VALUE, allowed, false);
    }

    NavigationSourceRouter(Context context, NavigationJsonBridge.Listener listener, long deadline,
            BooleanSupplier allowed) {
        this(context, listener, deadline, allowed, true);
    }

    private NavigationSourceRouter(Context context, NavigationJsonBridge.Listener listener, long deadline,
            BooleanSupplier allowed, boolean fixedDeadline) {
        this.listener = listener;
        int count = SOURCES.length;
        lights = new TrafficLightCountdown[count];
        routes = new NavigationRoute[count];
        guidances = new NavigationGuidance[count];
        for (int i = 0; i < count; i++) {
            lights[i] = TrafficLightCountdown.waiting();
            routes[i] = NavigationRoute.noData();
            guidances[i] = NavigationGuidance.waiting();
            final int index = i;
            NavigationJsonBridge.Listener child = new NavigationJsonBridge.Listener() {
                @Override public void guidanceChanged(NavigationGuidance value) {
                    synchronized (lock) {
                        guidances[index] = value == null ? NavigationGuidance.waiting() : value;
                        if (guidances[index].receivedAt >= 0 && guidances[index].distanceMeters >= 0
                                && (heldJunction.receivedAt < 0
                                        || guidances[index].receivedAt >= heldJunction.receivedAt)) {
                            heldJunction = guidances[index];
                        }
                    }
                }
                @Override public void navigationEnded() {
                    synchronized (lock) {
                        guidances[index] = NavigationGuidance.waiting();
                        heldJunction = NavigationGuidance.waiting();
                    }
                    emit();
                }
                @Override public void changed(TrafficLightCountdown light, NavigationRoute route,
                        JSONObject report) {
                    synchronized (lock) {
                        lights[index] = light == null ? TrafficLightCountdown.waiting() : light;
                        routes[index] = route == null ? NavigationRoute.noData() : route;
                    }
                    emit();
                }
            };
            bridges.add(new NavigationJsonBridge(context, child, deadline, allowed, fixedDeadline, SOURCES[i]));
        }
    }

    void connect() {
        for (NavigationJsonBridge bridge : bridges) bridge.connect();
    }

    void close() {
        for (NavigationJsonBridge bridge : bridges) bridge.close();
    }

    private void emit() {
        long now = SystemClock.uptimeMillis();
        TrafficLightCountdown light;
        NavigationRoute route;
        NavigationGuidance guidance;
        synchronized (lock) {
            light = mergedLight();
            route = mergedRoute(now);
            guidance = mergedGuidance(now);
            if (!guidance.visible(now) && heldJunction.receivedAt >= 0) {
                if (now - heldJunction.receivedAt < StudyScene.JUNCTION_HOLD_MS) {
                    guidance = heldJunction;
                } else {
                    heldJunction = NavigationGuidance.waiting();
                }
            }
        }
        listener.guidanceChanged(guidance);
        listener.changed(light, route, evidence());
    }

    /** Newest live light wins; a waiting report from one map never clears another's live light. */
    private TrafficLightCountdown mergedLight() {
        TrafficLightCountdown best = null;
        for (TrafficLightCountdown light : lights) {
            if (light.mode != TrafficLightCountdown.Mode.LIVE) continue;
            if (best == null || light.startedAt >= best.startedAt) best = light;
        }
        return best == null ? TrafficLightCountdown.waiting() : best;
    }

    private NavigationRoute mergedRoute(long now) {
        NavigationRoute best = null;
        for (NavigationRoute route : routes) {
            if (route.mode != NavigationRoute.Mode.LIVE || !route.visible(now)) continue;
            if (best == null || route.receivedAt >= best.receivedAt) best = route;
        }
        return best == null ? NavigationRoute.noData() : best;
    }

    private NavigationGuidance mergedGuidance(long now) {
        NavigationGuidance best = null;
        for (NavigationGuidance guidance : guidances) {
            if (!guidance.visible(now)) continue;
            if (best == null || guidance.receivedAt >= best.receivedAt) best = guidance;
        }
        return best == null ? NavigationGuidance.waiting() : best;
    }

    JSONObject evidence() {
        int size = bridges.size();
        JSONObject[] reports = new JSONObject[size];
        int bestIndex = 0, bestScore = -1;
        for (int i = 0; i < size; i++) {
            reports[i] = bridges.get(i).evidence();
            JSONObject report = reports[i];
            int score = report.optInt("valid_light_updates") * 1000
                    + report.optInt("valid_guidance_updates") * 100 + report.optInt("messages") * 10
                    + ("registered_waiting_data".equals(report.optString("stage")) ? 1 : 0);
            if (score > bestScore) { bestScore = score; bestIndex = i; }
        }
        try {
            JSONObject base = new JSONObject(reports[bestIndex].toString());
            JSONArray sources = new JSONArray(), packages = new JSONArray();
            int messages = 0, registrations = 0, disconnects = 0, validLight = 0, validRoute = 0,
                    validGuidance = 0, single = 0, group = 0, requests = 0, rejectedUid = 0,
                    rejectedStale = 0, rejectedSize = 0, rejectedQueue = 0;
            for (JSONObject report : reports) {
                String pkg = report.optString("service_package");
                String stage = report.optString("stage");
                sources.put(new JSONObject()                    .put("service_package", pkg).put("stage", stage)
                        .put("last_failure", report.optString("last_failure"))
                        .put("observed_descriptor", report.optString("observed_descriptor"))
                        .put("messages", report.optInt("messages"))
                        .put("registrations_completed", report.optInt("registrations_completed"))
                        .put("requests_sent", report.optInt("requests_sent"))
                        .put("valid_light_updates", report.optInt("valid_light_updates"))
                        .put("valid_guidance_updates", report.optInt("valid_guidance_updates"))
                        .put("light_protocol_80189_messages", report.optInt("light_protocol_80189_messages"))
                        .put("light_protocol_80194_messages", report.optInt("light_protocol_80194_messages")))
                        ;
                packages.put(pkg);
                messages += report.optInt("messages");
                registrations += report.optInt("registrations_completed");
                disconnects += report.optInt("disconnects");
                validLight += report.optInt("valid_light_updates");
                validRoute += report.optInt("valid_route_updates");
                validGuidance += report.optInt("valid_guidance_updates");
                single += report.optInt("light_protocol_80189_messages");
                group += report.optInt("light_protocol_80194_messages");
                requests += report.optInt("requests_sent");
                rejectedUid += report.optInt("rejected_uid");
                rejectedStale += report.optInt("rejected_stale_generation");
                rejectedSize += report.optInt("rejected_size");
                rejectedQueue += report.optInt("rejected_queue_full");
            }
            base.put("multi_source_binding", true).put("source_packages", packages)
                    .put("sources", sources)
                    .put("messages", messages).put("registrations_completed", registrations)
                    .put("disconnects", disconnects).put("valid_light_updates", validLight)
                    .put("valid_route_updates", validRoute).put("valid_guidance_updates", validGuidance)
                    .put("light_protocol_80189_messages", single)
                    .put("light_protocol_80194_messages", group)
                    .put("requests_sent", requests).put("rejected_uid", rejectedUid)
                    .put("rejected_stale_generation", rejectedStale)
                    .put("rejected_size", rejectedSize).put("rejected_queue_full", rejectedQueue);
            return base;
        } catch (JSONException impossible) {
            return new JSONObject();
        }
    }
}
