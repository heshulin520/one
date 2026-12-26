package dev.instrument.embracestudy;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Reproduces the Android 9 DIM presentation activation observed in XiaoBa.
 * It never treats a missing OEM class or a reflection failure as success.
 */
final class DimActivationBridge {
    interface Listener {
        void completed(Result result);
    }

    interface Observer {
        void changed();
    }

    static final class Result {
        final boolean success;
        final boolean simulated;
        final String detail;

        Result(boolean success, boolean simulated, String detail) {
            this.success = success;
            this.simulated = simulated;
            this.detail = detail;
        }
    }

    private static final String INTERACTION =
            "com.ecarx.xui.adaptapi.diminteraction.DimInteraction";
    private static final String CONNECTABLE =
            "com.ecarx.xui.adaptapi.binder.IConnectable";
    private static final String CONNECT_WATCHER =
            "com.ecarx.xui.adaptapi.binder.IConnectable$IConnectWatcher";
    private static final String INTERACTION_CALLBACK =
            "com.ecarx.xui.adaptapi.diminteraction.DimInteraction$IInteractionCallback";
    private static final String MENU_CALLBACK =
            "com.ecarx.xui.adaptapi.diminteraction.IDimMenuInteraction$IDimMenuInteractionCallback";
    private static final String NAVIGATION_CALLBACK =
            "com.ecarx.xui.adaptapi.diminteraction.INaviInteraction$INavigationInteractionCallback";
    private static final String PROTOCOL_MANAGER = "ecarx.dimprotocol.DIMProtocolManager";
    private static final int PRESENTATION_TYPE = 1;
    private static final int NAVIGATION_MODE = 3;
    private static final int NAVIGATION_SOURCE_ACTIVE = 1;
    private static final int NAVIGATION_SOURCE_INACTIVE = 0;
    private static final long RETRY_MS = 250;
    private static final long RECONNECT_MS = 1_500;
    private static final long ACTIVATION_WINDOW_MS = 8_000;
    /** How often the guard re-asserts presentation ownership against a competing map.
     *  A map (AMap) calls the same switch API when navigation starts or the user opens it, so the
     *  reclaim window defines how long the dashboard can show the map instead of us. 800ms keeps
     *  the visible takeover below a blink without flooding the OEM binder. */
    private static final long PRESENTATION_RECLAIM_MS = 800;
    /** Fast retry after a failed reclaim, so one lost round-trip does not leave the map on the
     *  cluster for a full period. */
    private static final long PRESENTATION_RETRY_MS = 200;
    private static final Object SHARED_LOCK = new Object();
    private static Object sharedInteraction;
    private static Object sharedConnectWatcher;
    private static boolean sharedConnected;
    private static boolean sharedConnectRequested;
    private static long sharedLastConnectAt;
    private static final JSONArray sharedTrace = new JSONArray();

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final boolean allowSimulator;
    private final JSONArray trace = new JSONArray();
    private final Runnable retry = this::attempt;
    private Listener listener;
    private Object interaction;
    private Object menu;
    private Object navigation;
    private Object interactionCallback;
    private Object menuCallback;
    private Object navigationCallback;
    private Observer observer;
    private boolean active;
    private boolean completed;
    private boolean closed;
    private boolean connectionOnly;
    private boolean connected;
    private boolean simulated;
    private boolean presentationEnabled;
    private boolean navigationSourceActive;
    private boolean naviModeRestored;
    private int attempts;
    private int ihuReadyAttempts;
    private int originalNaviMode = Integer.MIN_VALUE;
    private long startedAt;
    private long lastIhuReadyAt;
    private String stage = "idle";
    private String failure = "";
    private JSONObject protocolEvidence = new JSONObject();
    private boolean protocolControlEnabled;
    /** When false the activation never claims the navigation domain (map-conflict-free path). */
    private boolean navigationDomainEnabled = true;
    /** When true the presentation input is periodically re-asserted so a map cannot take it back. */
    private boolean presentationGuardEnabled;
    /**
     * Classic-direct keep-alive bridge. It connects DIM, enables the presentation input and arms
     * the reclaim guard (so exiting AMap navigation cannot take the cluster back), but never
     * claims the navigation domain at activation: while the map is still navigating the cluster is
     * left to it, and only a real mode drift triggers switchNaviMode(3) plus a source claim.
     */
    private boolean guardOnlyProjection;
    /**
     * Light-channel forced keep-alive through the map channel. Activation still only switches the
     * DIM presentation input (no navigation source, no cluster mode write), but the guard then
     * walks the same official channel the stock map uses: whenever the cluster navigation mode is
     * not FULL (the map exited navigation or never navigated), it reclaims
     * {@code switchNaviMode(3)} + the navigation source + {@code DIMProtocolManager}; while a map
     * is navigating (mode is already FULL) the guard only re-asserts the presentation input.
     * Driver decision 2026-12-25: forced projection must walk the map channel so it is not at the
     * mercy of the car map being opened or closed.
     */
    private boolean mapChannelReclaimEnabled;
    /**
     * When true the activation also sends the Xiaoba-compatible official navigation protocol
     * ({@code DIMProtocolManager.setNaviMode(3)} + {@code sendMessageToDIM(... [1])}) after
     * {@code switchNaviMode(3)}. Driver report 2026-12-16: without a stock map navigating, the
     * legacy DimInteraction chain alone left the cluster black; the map's own activation goes
     * through this protocol, which is what actually puts the cluster into navigation mode.
     */
    private boolean officialProtocolEnabled;
    /** True once the official navigation protocol has been sent successfully in this bridge. */
    private boolean protocolSent;
    private int presentationReclaims;
    /** How many times the guard had to restore the cluster navigation mode/source after a map exit. */
    private int navigationReclaims;
    /** Guard ticks since activation; used for the slower unconditional re-assert fallback. */
    private int guardTicks;

    /**
     * XiaoBa connects DIM during Application.onCreate, before the dashboard is requested.
     * Keep the binder connection alive so projection never depends on another launcher.
     */
    static void prewarm(Context context) {
        if (context == null || simulatorDevice()) return;
        prewarmForTests(context);
    }

    static void prewarmForTests(Context context) {
        if (context == null) return;
        try {
            ensureSharedConnection(context.getApplicationContext());
        } catch (Throwable ignored) {
            // start() records the real OEM failure when projection is requested.
        }
    }

    static void resetForTests() {
        synchronized (SHARED_LOCK) {
            sharedInteraction = null;
            sharedConnectWatcher = null;
            sharedConnected = false;
            sharedConnectRequested = false;
            sharedLastConnectAt = 0;
            while (sharedTrace.length() > 0) sharedTrace.remove(0);
        }
    }

    DimActivationBridge(Context context) {
        this(context, true);
    }

    DimActivationBridge(Context context, boolean allowSimulator) {
        this.context = context.getApplicationContext();
        this.allowSimulator = allowSimulator;
    }

    /**
     * Explicit opt-in to the Xiaoba-compatible control path: setNaviMode + sendMessageToDIM.
     * Off by default; when on, the bridge sends real DIM display messages after a parked,
     * confirmed diagnostic. Never writes vehicle signals and never borrows a signature.
     */
    void optInProtocolControl(boolean enabled) {
        protocolControlEnabled = enabled;
    }

    /**
     * Whether this activation may claim the navigation domain. The full Xiaoba chain calls
     * {@code notifyNavigationStatus(1)}, {@code notifyTurnByTurnStarted} and
     * {@code switchNaviMode(3)}; a running map does exactly the same, so both sides fight over the
     * cluster's navigation source and mode. Turning this off keeps only
     * {@code setPresentationToDimSwitch}, which is the part that actually hands the cluster over.
     */
    void setNavigationDomain(boolean enabled) {
        navigationDomainEnabled = enabled;
    }

    /**
     * Keeps our claim on the cluster presentation input. A running map calls the same
     * {@code setPresentationToDimSwitch} API when navigation starts, so the last writer wins and
     * the map can take the dashboard back mid-projection. When enabled, activation schedules a
     * periodic re-assert that only repeats the presentation switch; it never claims the navigation
     * source or changes the cluster navigation mode, so the map's own turn-by-turn state is left
     * untouched. This is what makes the projection stay on screen with "pure dashboard" content.
     */
    void setPresentationGuard(boolean enabled) {
        presentationGuardEnabled = enabled;
    }

    /**
     * Arms the classic-direct keep-alive path: guard-only, no initial navigation claim. The
     * presentation input is switched and guarded, but the cluster navigation mode/source are only
     * reclaimed when a map exits navigation (a real drift), never pre-emptively.
     */
    void setGuardOnlyProjection(boolean enabled) {
        guardOnlyProjection = enabled;
    }

    boolean isGuardOnlyProjection() { return guardOnlyProjection; }

    /**
     * Light-channel force keep-alive: keep the activation presentation-only, but let the guard
     * reclaim the cluster through the map's own official channel on a real navigation-mode drift.
     */
    void setMapChannelReclaim(boolean enabled) {
        mapChannelReclaimEnabled = enabled;
    }

    boolean isMapChannelReclaimEnabled() { return mapChannelReclaimEnabled; }

    /**
     * Also drive the cluster into navigation mode through the official DIM protocol
     * ({@code DIMProtocolManager}, the same path the stock map uses). Only the full DIM channel
     * turns this on; the light channel and the diagnostic connection-only path never do.
     */
    void setOfficialNavigationProtocol(boolean enabled) {
        officialProtocolEnabled = enabled;
    }

    /**
     * Sends the official navigation protocol and records the outcome; returns true when it
     * succeeded. Without {@code force} it is a no-op once a send has succeeded.
     */
    private boolean sendOfficialNavigationProtocol(boolean force) {
        if (protocolSent && !force) return true;
        ProtocolResult result = activateProtocolCompatibility(requestedNaviMode(), context);
        protocolEvidence = result.evidence();
        trace("official_navigation_protocol", result.detail);
        if (result.success) protocolSent = true;
        return result.success;
    }

    private void schedulePresentationReclaim() {
        main.removeCallbacks(presentationReclaim);
        if (!presentationGuardEnabled || simulated || !presentationEnabled || interaction == null) return;
        main.postDelayed(presentationReclaim, PRESENTATION_RECLAIM_MS);
    }

    /** Fast retry path used after a failed reclaim round-trip. */
    private void schedulePresentationRetry() {
        main.removeCallbacks(presentationReclaim);
        main.postDelayed(presentationReclaim, PRESENTATION_RETRY_MS);
    }

    /**
     * Re-asserts the projection immediately (called when the window has been re-created). The
     * periodic guard would otherwise leave the cluster on the map/native screen for up to one
     * period after a recovery.
     */
    void reassertNow() {
        if (!active || closed || simulated || !presentationEnabled || interaction == null) return;
        main.removeCallbacks(presentationReclaim);
        main.post(presentationReclaim);
    }

    private final Runnable presentationReclaim = () -> {
        if (!active || closed || simulated || !presentationEnabled || interaction == null) return;
        boolean ok = true;
        try {
            interaction.getClass().getMethod("setPresentationToDimSwitch", Integer.TYPE,
                    String.class, String.class, Boolean.TYPE)
                    .invoke(interaction, PRESENTATION_TYPE, "", "", true);
            presentationReclaims++;
            trace("presentation_reclaimed", "re-asserted presentation input to keep map from taking over");
            sharedTrace("presentation_reclaimed", "guarded projection re-asserted presentation input");
        } catch (Throwable problem) {
            ok = false;
            trace("presentation_reclaim_failed", describe(problem));
        }
        // A map claims both the presentation input and the cluster's navigation domain. When that
        // map ends navigation it switches the cluster navigation mode back to OFF and drops the
        // navigation source; without restoring them the cluster stops rendering our presentation
        // even though our window is still alive. This is the "instrument exits with AMap" bug.
        if (navigationDomainEnabled || guardOnlyProjection || mapChannelReclaimEnabled) {
            try {
                reclaimNavigationDomain();
            } catch (Throwable problem) {
                // A failed navigation re-assert must not turn the presentation guard into a
                // 200 ms hot loop; the next regular tick retries it.
                trace("navigation_reclaim_failed", describe(problem));
            }
        }
        if (ok) schedulePresentationReclaim();
        else schedulePresentationRetry();
    };

    /**
     * Keeps the cluster in the navigation/presentation state our window needs: navi mode
     * {@code FULL} plus an active navigation source. It reads the current mode first so the
     * steady-state path does not spam {@code switchNaviMode}; if the mode cannot be read, a slower
     * unconditional re-assert still runs.
     */
    private void reclaimNavigationDomain() throws Throwable {
        guardTicks++;
        boolean modeRead = false;
        boolean drifted = false;
        if (menu != null) {
            try {
                Object current = menu.getClass().getMethod("getNaviMode").invoke(menu);
                if (current instanceof Integer) {
                    modeRead = true;
                    drifted = (Integer) current != NAVIGATION_MODE;
                }
            } catch (NoSuchMethodException ignored) {
                // Older interface: fall through to the periodic unconditional re-assert.
            }
        }
        if ((guardOnlyProjection || mapChannelReclaimEnabled) && modeRead && !drifted) {
            // Keep-alive channels coexist with a running map: if the cluster is already in
            // navigation mode the map owns it, so do NOT claim the source or resend the official
            // protocol on a timer. Only a real drift (map exit switched the mode back to OFF, or
            // no map was ever navigating) makes this guard reclaim through the map channel.
            return;
        }
        boolean periodic = guardTicks % 4 == 0;
        if (menu != null && (drifted || (!modeRead && periodic))) {
            Object result = menu.getClass().getMethod("switchNaviMode", Integer.TYPE)
                    .invoke(menu, NAVIGATION_MODE);
            if (result instanceof Boolean && !((Boolean) result)) {
                throw new IllegalStateException("switchNaviMode returned false");
            }
            navigationReclaims++;
            trace("navigation_mode_reclaimed", "cluster navi mode restored to "
                    + NAVIGATION_MODE + " after map release");
            sharedTrace("navigation_mode_reclaimed", "cluster navi mode re-asserted by guard");
            drifted = true;
        }
        if (navigation == null) loadNavigationInteraction();
        if (drifted || periodic) {
            if (navigation != null) {
                navigation.getClass().getMethod("notifyNavigationStatus", Integer.TYPE)
                        .invoke(navigation, NAVIGATION_SOURCE_ACTIVE);
                navigationSourceActive = true;
                trace("navigation_status_reclaimed", "navigation source re-asserted");
                try {
                    navigation.getClass().getMethod("notifyTurnByTurnStarted").invoke(navigation);
                    trace("turn_by_turn_reclaimed", "navigation source re-asserted");
                } catch (Throwable unavailable) {
                    trace("turn_by_turn_reclaim_failed", describe(unavailable));
                }
            }
            if (officialProtocolEnabled || mapChannelReclaimEnabled) {
                // The stock map drives the cluster into navigation mode through the official
                // protocol; re-send it so the cluster keeps rendering our presentation after a
                // map exits navigation or when no map ever ran (driver report 2026-12-16).
                sendOfficialNavigationProtocol(true);
            }
        }
    }

    void start(Listener callback) {
        if (callback == null || active) return;
        listener = callback;
        active = true;
        startedAt = SystemClock.elapsedRealtime();
        if (allowSimulator && simulatorDevice()) {
            simulated = true;
            complete(true, "模拟器路径：未加载或调用真实 OEM DIM");
            return;
        }
        stage("starting");
        attempt();
    }

    void startConnectionOnly(Listener callback) {
        connectionOnly = true;
        start(callback);
    }

    void setObserver(Observer callback) {
        observer = callback;
    }

    private static boolean simulatorDevice() {
        return SimulatorGate.allowed()
                || Build.FINGERPRINT != null && Build.FINGERPRINT.toLowerCase().contains("robolectric");
    }

    private void attempt() {
        if (!active || completed) return;
        attempts++;
        try {
            stage("creating_dim_interaction");
            if (interaction == null) {
                interaction = ensureSharedConnection(context);
            }

            stage("loading_dim_menu");
            if (!loadDimMenu()) return;
            registerMenuCallback();
            registerInteractionCallback();
            loadNavigationInteraction();
            registerNavigationCallback();

            if (!connectShared()) {
                retry("等待 OEM DIM onConnected");
                return;
            }
            if (connectionOnly) {
                if (protocolControlEnabled && !simulated) {
                    stage("activating_official_protocol");
                    ProtocolResult activated = activateProtocolCompatibility(requestedNaviMode(), context);
                    protocolEvidence = activated.evidence();
                    trace("official_protocol_activation", activated.detail);
                    complete(true, "OEM DIM 已回调 onConnected；官方通道试通结果："
                            + (activated.success ? "成功" : "失败 - " + activated.detail));
                } else {
                    complete(true, "OEM DIM 已回调 onConnected；未切换 Presentation 或导航模式");
                }
                return;
            }

            stage("enabling_presentation_switch");
            if (!presentationEnabled) {
                interaction.getClass().getMethod("setPresentationToDimSwitch", Integer.TYPE,
                        String.class, String.class, Boolean.TYPE)
                        .invoke(interaction, PRESENTATION_TYPE, "", "", true);
                presentationEnabled = true;
            }

            if (guardOnlyProjection) {
                // Classic-direct keep-alive: switch the presentation input and arm the guard, but
                // leave the cluster navigation mode/source to whichever map owns them right now.
                // The periodic guard re-claims them only on a real drift (map exit), so a map that
                // is still navigating is never disturbed at activation. Record the observed mode so
                // stop() can hand the cluster back exactly as it found it.
                if (originalNaviMode == Integer.MIN_VALUE) {
                    try {
                        Object mode = menu.getClass().getMethod("getNaviMode").invoke(menu);
                        if (mode instanceof Integer) originalNaviMode = (Integer) mode;
                    } catch (NoSuchMethodException ignored) {
                        originalNaviMode = -1;
                    }
                }
                trace("guard_only_projection_armed",
                        "presentation switch on; navi mode left to map, guard reclaims on exit");
                complete(true, "经典直投已布防守卫：导航退出后自动抢回投屏");
                return;
            }

            if (!navigationDomainEnabled) {
                // Light path: only ask DIM to switch its presentation input to us. The navigation
                // source claim and the cluster navigation-mode switch are what collide with the
                // map's own turn-by-turn source, so activation deliberately touches neither.
                // With map-channel reclaim the guard later walks the map's own channel only when
                // the cluster mode has actually drifted (map exited / no map navigating), so the
                // projection is not at the mercy of the car map being opened or closed.
                if (mapChannelReclaimEnabled && originalNaviMode == Integer.MIN_VALUE) {
                    // Remember the observed mode so stop() can hand the cluster back as found.
                    try {
                        Object mode = menu.getClass().getMethod("getNaviMode").invoke(menu);
                        if (mode instanceof Integer) originalNaviMode = (Integer) mode;
                    } catch (NoSuchMethodException ignored) {
                        originalNaviMode = -1;
                    }
                }
                trace("navigation_domain_skipped", mapChannelReclaimEnabled
                        ? "presentation switch only; guard reclaims map channel on navi-mode drift"
                        : "presentation switch only; navigation source and navi mode untouched");
                complete(true, mapChannelReclaimEnabled
                        ? "仅切换 DIM 展示源；guard 按地图官方通道强制保留仪表画面"
                        : "仅切换 DIM 展示源，未声明导航源、未改仪表导航模式");
                return;
            }

            if (originalNaviMode == Integer.MIN_VALUE) {
                try {
                    Object mode = menu.getClass().getMethod("getNaviMode").invoke(menu);
                    if (mode instanceof Integer) originalNaviMode = (Integer) mode;
                } catch (NoSuchMethodException ignored) {
                    originalNaviMode = -1;
                }
            }

            stage("activating_navigation_source");
            loadNavigationInteraction();
            if (navigation == null) {
                retry("NaviInteraction 尚未就绪");
                return;
            }
            activateNavigationSource();

            stage("switching_navigation_mode");
            menu.getClass().getMethod("switchNaviMode", Integer.TYPE)
                    .invoke(menu, NAVIGATION_MODE);
            if (officialProtocolEnabled) {
                trace("official_navigation_protocol_requested",
                        "switchNaviMode(" + NAVIGATION_MODE + ") done; sending DIMProtocolManager mode");
                sendOfficialNavigationProtocol(false);
            }
            complete(true, "DIM 调用链执行完成，等待屏幕 2 目视确认");
        } catch (ClassNotFoundException missing) {
            fail("OEM DIM 类不可见: " + missing.getMessage());
        } catch (NoSuchMethodException missing) {
            fail("OEM DIM 方法不匹配: " + missing.getMessage());
        } catch (SecurityException denied) {
            fail("OEM DIM 权限拒绝: " + describe(denied));
        } catch (Throwable problem) {
            retry("DIM 激活失败: " + describe(problem));
        }
    }

    private boolean loadDimMenu() throws Throwable {
        if (menu != null) return true;
        Object candidate = interaction.getClass().getMethod("getDimMenuInteraction").invoke(interaction);
        if (candidate == null) {
            retry("DimMenuInteraction 尚未就绪");
            return false;
        }
        menu = candidate;
        trace("dim_menu_ready", candidate.getClass().getName());
        return true;
    }

    private void loadNavigationInteraction() throws Throwable {
        if (navigation != null) return;
        Object candidate = interaction.getClass().getMethod("getNaviInteraction").invoke(interaction);
        if (candidate == null) {
            trace("navi_interaction_not_ready", "getNaviInteraction returned null");
            return;
        }
        navigation = candidate;
        trace("navi_interaction_ready", candidate.getClass().getName());
    }

    private boolean connectShared() throws Throwable {
        if (interaction == null) interaction = ensureSharedConnection(context);
        ensureSharedConnection(context);
        synchronized (SHARED_LOCK) {
            connected = sharedConnected;
            return connected;
        }
    }

    private static Object ensureSharedConnection(Context context) throws Throwable {
        if (context == null) throw new IllegalStateException("DIM context is null");
        Object candidate;
        synchronized (SHARED_LOCK) {
            if (sharedInteraction == null) {
                sharedTrace("class_lookup_started", INTERACTION);
                Class<?> type;
                try {
                    type = Class.forName(INTERACTION);
                    sharedTrace("class_loaded", type.getClassLoader() == null
                            ? "bootstrap" : type.getClassLoader().toString());
                    sharedTrace("create_method_found",
                            type.getMethod("create", Context.class).toGenericString());
                    sharedInteraction = type.getMethod("create", Context.class)
                            .invoke(null, context.getApplicationContext());
                } catch (Throwable failure) {
                    sharedTrace("class_or_create_failed", describe(failure));
                    throw failure;
                }
                if (sharedInteraction == null) {
                    sharedTrace("create_returned_null", "");
                    throw new IllegalStateException("DimInteraction.create returned null");
                }
                sharedTrace("create_returned", sharedInteraction.getClass().getName());
            }
            Class<?> connectable = Class.forName(CONNECTABLE);
            sharedTrace("connectable_type_loaded", CONNECTABLE);
            if (!connectable.isInstance(sharedInteraction)) {
                sharedTrace("connectable_instance_check_failed",
                        sharedInteraction.getClass().getName());
                throw new IllegalStateException("DimInteraction 未实现 OEM IConnectable");
            }
            sharedTrace("connectable_instance_check_passed", "");
            if (sharedConnectWatcher == null) {
                Class<?> watcherType = Class.forName(CONNECT_WATCHER);
                Object watcher = Proxy.newProxyInstance(watcherType.getClassLoader(),
                        new Class<?>[] {watcherType}, new SharedConnectionHandler());
                try {
                    connectable.getMethod("registerConnectWatcher", watcherType)
                            .invoke(sharedInteraction, watcher);
                    sharedConnectWatcher = watcher;
                    sharedTrace("connect_watcher_registered", watcherType.getName());
                } catch (Throwable failure) {
                    sharedTrace("connect_watcher_failed", describe(failure));
                    throw failure;
                }
            }
            candidate = sharedInteraction;
        }

        boolean requestConnect;
        long now = SystemClock.elapsedRealtime();
        synchronized (SHARED_LOCK) {
            requestConnect = !sharedConnected
                    && (!sharedConnectRequested || now - sharedLastConnectAt >= RECONNECT_MS);
            if (requestConnect) {
                sharedConnectRequested = true;
                sharedLastConnectAt = now;
            }
        }
        if (requestConnect) {
            Class<?> connectable = Class.forName(CONNECTABLE);
            sharedTrace("connect_called", connectable.getName());
            try {
                Object result = connectable.getMethod("connect").invoke(candidate);
                sharedTrace("connect_returned", result == null ? "void_or_null" : result.toString());
            } catch (Throwable failure) {
                sharedTrace("connect_failed", describe(failure));
                throw failure;
            }
        } else {
            sharedTrace("connect_not_repeated",
                    sharedConnected ? "already_connected" : "retry_backoff");
        }
        return candidate;
    }

    private void registerInteractionCallback() {
        if (interactionCallback != null) return;
        try {
            Class<?> callbackType = Class.forName(INTERACTION_CALLBACK);
            Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(),
                    new Class<?>[] {callbackType}, (proxy, method, args) ->
                            defaultValue(method.getReturnType()));
            interaction.getClass().getMethod("registerInteractionCallback", callbackType)
                    .invoke(interaction, callback);
            interactionCallback = callback;
            trace("interaction_callback_registered", callbackType.getName());
        } catch (Throwable unavailable) {
            trace("interaction_callback_unavailable", describe(unavailable));
        }
    }

    private void registerMenuCallback() {
        if (menu == null || menuCallback != null) return;
        try {
            Class<?> callbackType = Class.forName(MENU_CALLBACK);
            Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(),
                    new Class<?>[] {callbackType}, (proxy, method, args) -> {
                        if (method.getName().startsWith("on")) {
                            main.post(() -> onMenuCallback(method.getName(), args));
                        }
                        return defaultValue(method.getReturnType());
                    });
            menu.getClass().getMethod("registerDimMenuInteractionCallback", callbackType)
                    .invoke(menu, callback);
            menuCallback = callback;
            trace("menu_callback_registered", callbackType.getName());
        } catch (Throwable unavailable) {
            trace("menu_callback_unavailable", describe(unavailable));
        }
    }

    private void registerNavigationCallback() {
        if (navigation == null || navigationCallback != null) return;
        try {
            Class<?> callbackType = Class.forName(NAVIGATION_CALLBACK);
            Object callback = Proxy.newProxyInstance(callbackType.getClassLoader(),
                    new Class<?>[] {callbackType}, (proxy, method, args) -> {
                        if (method.getName().startsWith("on")) {
                            main.post(() -> trace("navigation_callback", method.getName()));
                        }
                        return defaultValue(method.getReturnType());
                    });
            navigation.getClass().getMethod("registerNavigationInteractionCallback", callbackType)
                    .invoke(navigation, callback);
            navigationCallback = callback;
            trace("navigation_callback_registered", callbackType.getName());
        } catch (Throwable unavailable) {
            trace("navigation_callback_unavailable", describe(unavailable));
        }
    }

    private void onMenuCallback(String name, Object[] args) {
        trace("menu_callback", name);
        if (!"onEngineStatusChanged".equals(name) || args == null || args.length == 0
                || !(args[0] instanceof Boolean) || (Boolean) args[0]) return;
        if (Build.VERSION.SDK_INT >= 30 || menu == null || ihuReadyAttempts >= 30) return;
        long now = SystemClock.elapsedRealtime();
        if (lastIhuReadyAt != 0 && now - lastIhuReadyAt < RECONNECT_MS) return;
        try {
            Object ready = Class.forName("android.os.SystemProperties")
                    .getMethod("getInt", String.class, Integer.TYPE)
                    .invoke(null, "android.dimmenu.ready", 0);
            if (ready instanceof Integer && (Integer) ready == 0) {
                menu.getClass().getMethod("notifyIHUReady").invoke(menu);
                ihuReadyAttempts++;
                lastIhuReadyAt = now;
                trace("ihu_ready_answered", "attempt=" + ihuReadyAttempts);
            } else {
                trace("ihu_ready_not_needed", String.valueOf(ready));
            }
        } catch (Throwable unavailable) {
            trace("ihu_ready_failed", describe(unavailable));
        }
    }

    private void activateNavigationSource() throws Throwable {
        if (navigation == null) {
            navigation = interaction.getClass().getMethod("getNaviInteraction").invoke(interaction);
            if (navigation == null) {
                throw new IllegalStateException("getNaviInteraction returned null");
            }
        }
        navigation.getClass().getMethod("notifyNavigationStatus", Integer.TYPE)
                .invoke(navigation, NAVIGATION_SOURCE_ACTIVE);
        navigationSourceActive = true;
        trace("navigation_status", Integer.toString(NAVIGATION_SOURCE_ACTIVE));
        try {
            navigation.getClass().getMethod("notifyTurnByTurnStarted").invoke(navigation);
            trace("turn_by_turn_started", "navigation source activation");
        } catch (Throwable unavailable) {
            trace("turn_by_turn_start_failed", describe(unavailable));
            if (activateProtocolCompatibility()) {
                trace("navigation_protocol_fallback", "DIMProtocolManager mode and status sent");
            } else {
                trace("navigation_protocol_fallback_unavailable",
                        "legacy switchNaviMode remains active");
            }
        }
    }

    private boolean activateProtocolCompatibility() {
        ProtocolResult result = activateProtocolCompatibility(requestedNaviMode(), context);
        protocolEvidence = result.evidence();
        trace("dim_protocol_manager", result.detail);
        if (result.success) {
            protocolSent = true;
            trace("navigation_protocol_fallback", result.detail);
        } else {
            trace("navigation_protocol_fallback_failed", result.detail);
        }
        return result.success;
    }

    /** The mode the caller actually wants; defaults to the full-screen navigation mode. */
    private int requestedNaviMode() {
        return NAVIGATION_MODE;
    }

    /**
     * Xiaoba-compatible DIM activation, reconstructed from the decompiled launcher dex.
     *
     * <p>Xiaoba reflectively calls {@code DIMProtocolManager.getInstance(context)}, then
     * {@code setNaviMode(mapped)} where requested modes 3 and 4 map to 3 and everything else
     * maps to 4. It then sends a payload byte: mode 3 -> {1}, mode 2 -> {2}, otherwise none.
     * The message code is (0,8,14) on SDK 30 and (2,8,17) elsewhere. Both byte and int
     * overloads of {@code sendMessageToDIM} are supported. This method never borrows a
     * signature, never writes vehicle signals, and reports every step as evidence.</p>
     */
    static ProtocolResult activateProtocolCompatibility(int requestedMode, Context context) {
        JSONObject evidence = new JSONObject();
        try {
            evidence.put("requested_mode", requestedMode);
            int mapped = (requestedMode == 3 || requestedMode == 4) ? 3 : 4;
            evidence.put("set_navi_mode", mapped);
            byte[] payload = null;
            if (mapped == 3) payload = new byte[] {1};
            else if (mapped == 2) payload = new byte[] {2};
            evidence.put("payload_present", payload != null);

            Class<?> type = Class.forName(PROTOCOL_MANAGER);
            evidence.put("manager_class_visible", true);
            Object manager = type.getMethod("getInstance", Context.class)
                    .invoke(null, context.getApplicationContext());
            if (manager == null) {
                evidence.put("manager_instance", "null");
                return ProtocolResult.failure(evidence, "DIMProtocolManager.getInstance returned null");
            }
            evidence.put("manager_instance", "non_null");

            type.getMethod("setNaviMode", Integer.TYPE).invoke(manager, mapped);
            evidence.put("set_navi_mode_called", true);

            if (payload == null) {
                evidence.put("send_message", "skipped_no_payload");
                return ProtocolResult.success(evidence, "setNaviMode(" + mapped + ") succeeded; no payload for mode");
            }

            byte codeA = Build.VERSION.SDK_INT == 30 ? (byte) 0 : (byte) 2;
            byte codeB = 8;
            byte codeC = Build.VERSION.SDK_INT == 30 ? (byte) 14 : (byte) 17;
            evidence.put("message_code", codeA + "," + codeB + "," + codeC);
            boolean sent = sendMessageCompat(type, manager, codeA, codeB, codeC, payload, evidence);
            if (!sent) {
                return ProtocolResult.failure(evidence, "sendMessageToDIM failed after setNaviMode(" + mapped + ")");
            }
            return ProtocolResult.success(evidence,
                    "setNaviMode(" + mapped + ") + sendMessageToDIM succeeded");
        } catch (Throwable unavailable) {
            safePut(evidence, "error", describe(unavailable));
            return ProtocolResult.failure(evidence, describe(unavailable));
        }
    }

    private static void safePut(JSONObject target, String key, Object value) {
        try { target.put(key, value); } catch (JSONException ignored) { }
    }

    private static boolean sendMessageCompat(Class<?> type, Object manager,
                                              byte a, byte b, byte c, byte[] payload,
                                              JSONObject evidence) {
        try {
            type.getMethod("sendMessageToDIM",
                    Byte.TYPE, Byte.TYPE, Byte.TYPE, byte[].class)
                    .invoke(manager, a, b, c, payload);
            evidence.put("send_message_signature", "byte,byte,byte,byte[]");
            return true;
        } catch (NoSuchMethodException byteSignature) {
            try {
                type.getMethod("sendMessageToDIM",
                        Integer.TYPE, Integer.TYPE, Integer.TYPE, byte[].class)
                        .invoke(manager, (int) a, (int) b, (int) c, payload);
                evidence.put("send_message_signature", "int,int,int,byte[]");
                return true;
            } catch (Throwable intFailure) {
                safePut(evidence, "send_message_error", describe(intFailure));
                return false;
            }
        } catch (Throwable byteFailure) {
            safePut(evidence, "send_message_error", describe(byteFailure));
            return false;
        }
    }

    /** Result of a Xiaoba-compatible protocol activation attempt, with full evidence. */
    static final class ProtocolResult {
        final boolean success;
        final String detail;
        private final JSONObject evidence;

        private ProtocolResult(boolean success, String detail, JSONObject evidence) {
            this.success = success;
            this.detail = detail;
            this.evidence = evidence;
        }

        static ProtocolResult success(JSONObject evidence, String detail) {
            return new ProtocolResult(true, detail, evidence);
        }

        static ProtocolResult failure(JSONObject evidence, String detail) {
            return new ProtocolResult(false, detail, evidence);
        }

        JSONObject evidence() {
            JSONObject copy = new JSONObject();
            try {
                JSONObject keys = evidence == null ? new JSONObject() : evidence;
                java.util.Iterator<String> it = keys.keys();
                while (it.hasNext()) {
                    String key = it.next();
                    copy.put(key, keys.opt(key));
                }
                copy.put("success", success);
                copy.put("detail", detail);
                copy.put("identity_borrowed", false);
                copy.put("vehicle_written", false);
                copy.put("control_called", success);
            } catch (org.json.JSONException ignored) { }
            return copy;
        }
    }

    private static final class SharedConnectionHandler implements InvocationHandler {
        @Override public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("onConnected".equals(name)) {
                synchronized (SHARED_LOCK) {
                    sharedConnected = true;
                    sharedTrace("onConnected", "OEM connection callback");
                }
                return null;
            }
            if ("onDisConnected".equals(name) || "onDisconnected".equals(name)) {
                synchronized (SHARED_LOCK) {
                    sharedConnected = false;
                    sharedConnectRequested = false;
                    sharedLastConnectAt = 0;
                    sharedTrace("onDisConnected", "OEM connection callback");
                }
                return null;
            }
            return defaultValue(method.getReturnType());
        }
    }

    private void retry(String reason) {
        failure = bounded(reason);
        trace("retry", failure);
        if (SystemClock.elapsedRealtime() - startedAt >= ACTIVATION_WINDOW_MS) {
            fail(failure);
            return;
        }
        scheduleRetry(failure);
    }

    private void scheduleRetry(String reason) {
        if (!active || completed) return;
        failure = bounded(reason);
        main.removeCallbacks(retry);
        main.postDelayed(retry, RETRY_MS);
    }

    private void fail(String reason) {
        if (!active || completed) return;
        failure = bounded(reason);
        trace("failed", failure);
        disablePresentation();
        restoreNaviMode();
        deactivateNavigationSource();
        complete(false, failure);
    }

    private void complete(boolean success, String detail) {
        if (completed) return;
        completed = true;
        stage(success ? simulated ? "simulated_complete" : "dim_calls_complete" : "failed");
        failure = success ? "" : bounded(detail);
        if (success) schedulePresentationReclaim();
        Listener callback = listener;
        listener = null;
        if (callback != null) callback.completed(new Result(success, simulated, bounded(detail)));
    }

    void stop() {
        if (!active && !completed) return;
        active = false;
        main.removeCallbacks(retry);
        main.removeCallbacks(presentationReclaim);
        disablePresentation();
        restoreNaviMode();
        deactivateNavigationSource();
        stage = "stopped";
        trace("stopped", simulated ? "simulator path" : "presentation switch disabled");
    }

    void close() {
        closed = true;
        main.removeCallbacks(presentationReclaim);
        stop();
    }

    private void disablePresentation() {
        if (!presentationEnabled || interaction == null || simulated) return;
        try {
            interaction.getClass().getMethod("setPresentationToDimSwitch", Integer.TYPE,
                    String.class, String.class, Boolean.TYPE)
                    .invoke(interaction, PRESENTATION_TYPE, "", "", false);
            trace("presentation_disabled", "setPresentationToDimSwitch(false)");
        } catch (Throwable problem) {
            trace("presentation_disable_failed", describe(problem));
        } finally {
            presentationEnabled = false;
        }
    }

    private void restoreNaviMode() {
        if (naviModeRestored || simulated || menu == null || originalNaviMode == Integer.MIN_VALUE) return;
        if (originalNaviMode == NAVIGATION_MODE) {
            naviModeRestored = true;
            return;
        }
        try {
            menu.getClass().getMethod("switchNaviMode", Integer.TYPE)
                    .invoke(menu, originalNaviMode);
            trace("navi_mode_restored", Integer.toString(originalNaviMode));
        } catch (Throwable problem) {
            trace("navi_mode_restore_failed", describe(problem));
        } finally {
            naviModeRestored = true;
        }
    }

    private void deactivateNavigationSource() {
        if (!navigationSourceActive || navigation == null || simulated) return;
        try {
            navigation.getClass().getMethod("notifyNavigationStatus", Integer.TYPE)
                    .invoke(navigation, NAVIGATION_SOURCE_INACTIVE);
            trace("navigation_status", Integer.toString(NAVIGATION_SOURCE_INACTIVE));
        } catch (Throwable problem) {
            trace("navigation_status_deactivate_failed", describe(problem));
        } finally {
            navigationSourceActive = false;
        }
        try {
            navigation.getClass().getMethod("notifyTurnByTurnStopped").invoke(navigation);
            trace("turn_by_turn_stopped", "navigation source deactivation");
        } catch (NoSuchMethodException unavailable) {
            trace("turn_by_turn_stop_unavailable", describe(unavailable));
        } catch (Throwable problem) {
            trace("turn_by_turn_stop_failed", describe(problem));
        }
    }

    JSONObject evidence() {
        try {
            JSONArray shared;
            synchronized (SHARED_LOCK) {
                shared = new JSONArray(sharedTrace.toString());
            }
            return new JSONObject()
                    .put("implemented", true)
                    .put("connection_only", connectionOnly)
                    .put("simulated", simulated)
                    .put("active", active)
                    .put("completed", completed)
                    .put("class_loaded", interaction != null)
                    .put("interaction_created", interaction != null)
                    .put("dim_menu_loaded", menu != null)
                    .put("navi_interaction_loaded", navigation != null)
                    .put("interaction_callback_registered", interactionCallback != null)
                    .put("menu_callback_registered", menuCallback != null)
                    .put("navigation_callback_registered", navigationCallback != null)
                    .put("connected_callback", connected)
                    .put("navigation_source_active", navigationSourceActive)
                    .put("navigation_domain_enabled", navigationDomainEnabled)
                    .put("official_navigation_protocol_enabled", officialProtocolEnabled)
                    .put("official_navigation_protocol_sent", protocolSent)
                    .put("presentation_guard_enabled", presentationGuardEnabled)
                    .put("guard_only_projection", guardOnlyProjection)
                    .put("map_channel_reclaim_enabled", mapChannelReclaimEnabled)
                    .put("presentation_reclaims", presentationReclaims)
                    .put("navigation_reclaims", navigationReclaims)
                    .put("guard_ticks", guardTicks)
                    .put("attempts", attempts)
                    .put("ihu_ready_attempts", ihuReadyAttempts)
                    .put("stage", stage)
                    .put("failure", failure)
                    .put("dim_protocol_activation", protocolEvidence.length() == 0
                            ? JSONObject.NULL : protocolEvidence)
                    .put("protocol_control_opt_in", protocolControlEnabled)
                    .put("presentation_type", PRESENTATION_TYPE)
                    .put("navigation_mode", NAVIGATION_MODE)
                    .put("original_navigation_mode", originalNaviMode == Integer.MIN_VALUE
                            ? JSONObject.NULL : originalNaviMode)
                    .put("trace", new JSONArray(trace.toString()))
                    .put("shared_trace", shared)
                    .put("physical_dim_verified", false);
        } catch (JSONException impossible) {
            return new JSONObject();
        }
    }

    private void stage(String value) {
        stage = value;
        trace(value, "");
        Observer callback = observer;
        if (callback != null) main.post(callback::changed);
    }

    private void trace(String event, String detail) {
        try {
            trace.put(new JSONObject().put("event", event)
                    .put("elapsed_ms", Math.max(0, SystemClock.elapsedRealtime() - startedAt))
                    .put("detail", bounded(detail)));
        } catch (JSONException ignored) {
            // Diagnostics must never prevent stopping or restoring the presentation switch.
        }
    }

    private static String describe(Throwable problem) {
        Throwable cause = problem;
        while (cause instanceof InvocationTargetException && cause.getCause() != null)
            cause = cause.getCause();
        String message = cause.getMessage();
        return bounded(cause.getClass().getSimpleName() + (message == null ? "" : ": " + message));
    }

    private static String bounded(String value) {
        if (value == null) return "";
        return value.length() <= 240 ? value : value.substring(0, 240);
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

    private static void sharedTrace(String event, String detail) {
        synchronized (SHARED_LOCK) {
            try {
                JSONArray bounded = new JSONArray();
                for (int i = Math.max(0, sharedTrace.length() - 63); i < sharedTrace.length(); i++)
                    bounded.put(sharedTrace.opt(i));
                bounded.put(new JSONObject().put("event", event)
                        .put("elapsed_ms", SystemClock.elapsedRealtime())
                        .put("detail", bounded(detail)));
                while (sharedTrace.length() > 0) sharedTrace.remove(0);
                for (int i = 0; i < bounded.length(); i++) sharedTrace.put(bounded.opt(i));
            } catch (JSONException ignored) {
                // OEM connection must continue even if diagnostics cannot be serialized.
            }
        }
    }
}
