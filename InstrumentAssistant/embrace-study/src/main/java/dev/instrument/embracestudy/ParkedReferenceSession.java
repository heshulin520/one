package dev.instrument.embracestudy;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Recovery is scoped to this parked window; closing never restores physical output. */
final class ParkedReferenceSession {
    interface Listener {
        void changed(VehicleReferenceFrame vehicle, TrafficLightCountdown light,
                NavigationRoute route, JSONObject sensorReport, JSONObject navigationReport);
        default void guidanceChanged(NavigationGuidance guidance) {}
    }
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final VehicleSensorProbe probe;
    private final NavigationSourceRouter navigation;
    private final Listener listener;
    private final long deadline;
    private final boolean fixedDeadline;
    private volatile boolean active = true;
    private boolean started;
    private VehicleReferenceFrame vehicle = VehicleReferenceFrame.empty();
    private TrafficLightCountdown light = TrafficLightCountdown.waiting();
    private NavigationRoute route = NavigationRoute.noData();
    private NavigationGuidance guidance = NavigationGuidance.waiting();
    private JSONObject sensorReport = new JSONObject(), navigationReport = new JSONObject();
    private final Runnable next = () -> poll(false);
    private final Runnable timeout = this::close;

    ParkedReferenceSession(Context context, long deadline, Listener listener) {
        this(context, deadline, true, listener, new VehicleSensorProbe(context));
    }
    ParkedReferenceSession(Context context, long deadline, Listener listener, VehicleSensorProbe probe) {
        this(context, deadline, true, listener, probe);
    }
    ParkedReferenceSession(Context context, Listener listener) {
        this(context, Long.MAX_VALUE, false, listener, new VehicleSensorProbe(context));
    }
    private ParkedReferenceSession(Context context, long deadline, boolean fixedDeadline,
            Listener listener, VehicleSensorProbe probe) {
        this.probe = probe;
        this.deadline = deadline;
        this.fixedDeadline = fixedDeadline;
        this.listener = listener;
        NavigationJsonBridge.Listener navigationListener = new NavigationJsonBridge.Listener() {
            @Override public void guidanceChanged(NavigationGuidance value) {
                if (allowed()) guidance = value;
            }
            @Override public void changed(TrafficLightCountdown newLight, NavigationRoute newRoute, JSONObject report) {
                if (!allowed()) return;
                light = newLight;
                route = newRoute;
                navigationReport = report;
                emit();
            }
        };
        navigation = fixedDeadline
                ? new NavigationSourceRouter(context, navigationListener, deadline, this::allowed)
                : new NavigationSourceRouter(context, navigationListener, this::allowed);
    }
    void start() {
        if (started || !allowed()) return;
        started = true;
        if (fixedDeadline)
            main.postDelayed(timeout, Math.max(0, deadline - SystemClock.elapsedRealtime()));
        navigation.connect();
        poll(true);
    }
    private boolean allowed() {
        return active && (!fixedDeadline || SystemClock.elapsedRealtime() < deadline);
    }
    private void poll(boolean first) {
        if (!allowed()) return;
        worker.execute(() -> {
            JSONObject report = null;
            try {
                report = probe.poll(this::allowed);
            } catch (Exception | LinkageError ignored) {}
            if (!allowed()) { probe.close(); return; }
            JSONObject result = report;
            main.post(() -> {
                if (!allowed()) return;
                sensorReport = result == null ? new JSONObject() : result;
                vehicle = VehicleReferenceFrame.fromProbe(result, SystemClock.elapsedRealtime());
                emit();
                if (result != null && (result.optBoolean("sensor_manager_created") || probe.retryPending()))
                    main.postDelayed(next, 500);
            });
        });
    }
    private void emit() {
        listener.guidanceChanged(guidance);
        listener.changed(vehicle, light, route, sensorReport, navigationReport);
    }
    void close() {
        if (!active) return;
        active = false;
        main.removeCallbacks(next);
        main.removeCallbacks(timeout);
        probe.stopAccepting();
        navigation.close();
        worker.execute(probe::close);
        worker.shutdown();
        vehicle = VehicleReferenceFrame.empty();
        light = TrafficLightCountdown.waiting();
        route = NavigationRoute.noData();
        guidance = NavigationGuidance.waiting();
    }
}
