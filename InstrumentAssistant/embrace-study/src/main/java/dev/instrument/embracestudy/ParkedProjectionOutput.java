package dev.instrument.embracestudy;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;
import org.json.JSONException;
import org.json.JSONObject;

/** Explicit parked projection. Never auto-selects output or uses hidden OEM window types. */
final class ParkedProjectionOutput implements DisplayManager.DisplayListener {
    private final Context context;
    private final DisplayManager manager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private Presentation presentation;
    /** The live classic presentation, kept typed so the backdrop can be switched in place. */
    private TestCard liveCard;
    private WindowManager overlayManager;
    private WindowManager.LayoutParams overlayAttrs;
    private StudyView themeView;
    private MediaHub music;
    private ParkedReferenceSession referenceSession;
    private JSONObject referenceSensors = new JSONObject(), referenceNavigation = new JSONObject();
    private String dataStatus = "";
    private boolean referenceRequested;
    private boolean overlay, theme;
    private int requestedDisplay = -1;
    private String mediaStatus = "not_requested";
    private int selected = -1;
    private boolean closed;
    private boolean activationPending;
    private String message;
    /** True while the user's projection session is wanted; false only after an explicit stop. */
    private boolean sessionWanted;
    /** True while the window is being re-created after the system/map tore it down. */
    private boolean recovering;
    private int recoveryAttempts;
    private int recoverySuccesses;
    private String recoveryLastOutcome = "";
    private StartRequest startRequest;
    private static final long RECOVERY_RETRY_MS = 500;
    private static final int RECOVERY_MAX_ATTEMPTS = 60;
    private final Runnable recovery = this::attemptRecovery;
    /** Weather refresh cadence while the projection window is showing (network stays off-main). */
    private static final long WEATHER_REFRESH_MS = 10 * 60 * 1000L;
    private final Runnable weatherRefresh = new Runnable() {
        @Override public void run() {
            if (closed || themeView == null) return;
            final StudyView view = themeView;
            WeatherBridge.refreshIfStale(context, () -> {
                if (!closed && themeView == view) view.setWeather(WeatherBridge.cached(context));
            });
            main.postDelayed(this, WEATHER_REFRESH_MS);
        }
    };

    /** Everything needed to rebuild the same window on the same display after an unexpected tear-down. */
    private static final class StartRequest {
        int displayId;
        final boolean theme, large, lyrics, overlay, referenceData, fullWidth, fitted;
        StartRequest(int displayId, boolean theme, boolean large, boolean lyrics, boolean overlay,
                boolean referenceData, boolean fullWidth, boolean fitted) {
            this.displayId = displayId;
            this.theme = theme;
            this.large = large;
            this.lyrics = lyrics;
            this.overlay = overlay;
            this.referenceData = referenceData;
            this.fullWidth = fullWidth;
            this.fitted = fitted;
        }
    }
    private ProjectionPlacement placement;
    private DimActivationBridge dim;
    private NavigationCardPlacement navigationCardPlacement;
    /** Content-only inset for the "centred/narrowed" mode; window geometry is never changed. */
    private float contentInset = 1f;
    /**
     * Locked to the calibrated OUTSIDE placement with the bold v0.6.153 M ticks. The driver
     * explicitly requires the gauge position to stay put: GAUGE_CLASSIC would re-map shellGeometry
     * to INSET and move both dials, so it must never become the projection default again.
     */
    private int parkedGaugeMode = StudyScene.GAUGE_OUTSIDE;
    /** Navigation frames this session actually accepted; the experiment compares it per channel. */
    private int referenceFrames;

    ParkedProjectionOutput(Context context, Runnable changed) {
        this.context = context;
        this.changed = changed;
        manager = context.getSystemService(DisplayManager.class);
        message = context.getString(R.string.projection_idle);
        navigationCardPlacement = NavigationCardPlacement.load(context);
        if (manager != null) manager.registerDisplayListener(this, main);
    }

    Display[] candidates() {
        if (manager == null || closed) return new Display[0];
        try {
            java.util.List<Display> displays = new java.util.ArrayList<>();
            for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
                if (display.isValid() && display.getDisplayId() != Display.DEFAULT_DISPLAY) displays.add(display);
            }
            return displays.toArray(new Display[0]);
        } catch (RuntimeException unavailable) { return new Display[0]; }
    }

    boolean start(int displayId, boolean parkingConfirmed) {
        return start(displayId, parkingConfirmed, false, false, false, false);
    }

    boolean start(int displayId, boolean parkingConfirmed, boolean theme,
            boolean large, boolean lyrics, boolean overlay) {
        return start(displayId, parkingConfirmed, theme, large, lyrics, overlay, false);
    }

    boolean start(int displayId, boolean parkingConfirmed, boolean theme,
            boolean large, boolean lyrics, boolean overlay, boolean referenceData) {
        return start(displayId, parkingConfirmed, theme, large, lyrics, overlay, referenceData, false);
    }

    boolean start(int displayId, boolean parkingConfirmed, boolean theme,
            boolean large, boolean lyrics, boolean overlay, boolean referenceData, boolean fullWidth) {
        return start(displayId, parkingConfirmed, theme, large, lyrics, overlay, referenceData, fullWidth, false);
    }

    /**
     * Two reproducible display paths, selected by the caller after an explicit parked confirmation.
     *
     * <p>{@code MODE_DIM_LIGHT} keeps only {@code setPresentationToDimSwitch} at activation: DIM
     * hands the cluster's presentation input over to us without claiming the navigation source or
     * switching the cluster mode up front. Its guard then walks the same official channel the stock
     * map uses and reclaims navigation mode/source/protocol only when the cluster mode has actually
     * drifted (the map exited navigation or no map ever navigated), so a running map is left alone
     * while a map exit can no longer take the projected dashboard away (v0.6.167).
     * {@code MODE_OFFICIAL_DIM} is the full Xiaoba chain (presentation + navigation source +
     * {@code switchNaviMode(3)}) at activation.
     * {@code MODE_CLASSIC_DIRECT} shows a plain standard Presentation with no DIM call at all, which
     * only creates a window on Display 2; its guard-only bridge reclaims on a real drift.
     * Neither path auto-selects a display.</p>
     */
    static final int MODE_CLASSIC_DIRECT = 0;
    static final int MODE_OFFICIAL_DIM = 1;
    static final int MODE_DIM_LIGHT = 2;
    /**
     * Default channel: the full DIM chain. On the vehicle the cluster only renders a presentation
     * while the cluster navigation mode is active; the light path (presentation switch only)
     * therefore depended on the stock map navigating to keep the picture visible, and lost it as
     * soon as the map exited. The full chain claims the navigation source and switches the
     * cluster mode itself, so projection no longer borrows the map's navigation session.
     */
    private int activationMode = MODE_OFFICIAL_DIM;
    /**
     * Current cover/lyric choice for this projection session. Kept live so a window rebuilt by
     * recovery keeps the mode the driver last picked instead of the stale flag from start().
     */
    private boolean lyricsTarget;
    /** Desired guard state for the next/running projection; the screen toggle drives it live. */
    private boolean guardDesired = true;
    /**
     * Draw an opaque backdrop inside the projection window so the running map underneath cannot
     * show through. The vehicle report was unambiguous: with a transparent window the cluster
     * showed the AMap canvas with the dashboard painted on top, and "navigation still shares the
     * cluster". Covering it here needs no system permission and leaves the map running normally
     * on the centre screen.
     */
    private boolean opaqueBackdrop = true;
    /**
     * 2026-12-15: the driver asked for the projection window to be a solid picture, never a
     * see-through overlay. The historical toggle that let the map shine through is kept as a
     * method for callers/tests, but its "off" value is now ignored: the output surface is always
     * OPAQUE with a black backdrop covering every pixel. There is no translucent code path left.
     */
    private static final boolean SOLID_PICTURE_ONLY = true;
    /**
     * The fill is painted inside the content view, not on the window background. On this head unit
     * the DIM compositor takes the presentation surface and ignores the window's background
     * drawable, so a window-level colour still let the map through; the surface pixels themselves
     * have to be opaque.
     */
    static final int BACKDROP = 0xff000000;
    /**
     * 2026-12-14, real car: a rear-cover report showed a cyan band above the clock and a stop on
     * every drive. Both were written into the code as deliberate behaviour and both were wrong for
     * this use case.
     *
     * <ul>
     *   <li>An opaque backdrop is a claim that nothing of the car's own cluster survives. That
     *       claim only holds if the window covers the whole display, so {@link
     *       ProjectionPlacement#fill} replaces the historical y=40 geometry whenever the fill is
     *       opaque. Without it the top 40px of the manufacturer's band stayed visible.</li>
     *   <li>"Parked only" was a self-imposed safety line: {@code contradictsParking} stopped the
     *       projection as soon as the selector left P. The user drives with this dashboard, so the
     *       projection now survives motion. The read-only vehicle bus, the explicit confirmation
     *       and the manual stop are all unchanged.</li>
     * </ul>
     */
    private boolean keepAliveWhileDriving = true;

    void setActivationMode(int mode) {
        activationMode = mode == MODE_CLASSIC_DIRECT ? MODE_CLASSIC_DIRECT
                : mode == MODE_DIM_LIGHT ? MODE_DIM_LIGHT
                : MODE_OFFICIAL_DIM;
    }

    int activationMode() { return activationMode; }

    /** True when the guard-only keep-alive bridge was armed (classic direct + guard enabled). */
    boolean classicGuardArmed() {
        return dim != null && dim.isGuardOnlyProjection();
    }

    static String activationModeName(int mode) {
        return mode == MODE_CLASSIC_DIRECT ? "classic_direct_no_dim"
                : mode == MODE_OFFICIAL_DIM ? "official_dim_activation"
                : "dim_light_presentation_only";
    }

    /** 1f = vehicle-verified full-width theme; <1f narrows only the drawn theme, not the window. */
    void setContentInset(float inset) { contentInset = Math.max(0.3f, Math.min(1f, inset)); }
    float contentInset() { return contentInset; }

    void setParkedGaugeMode(int mode) {
        parkedGaugeMode = mode == StudyScene.GAUGE_CLASSIC ? StudyScene.GAUGE_CLASSIC
                : mode == StudyScene.GAUGE_OFF ? StudyScene.GAUGE_OFF
                : mode == StudyScene.GAUGE_OUTSIDE ? StudyScene.GAUGE_OUTSIDE
                : StudyScene.GAUGE_EDGE;
    }
    int parkedGaugeMode() { return parkedGaugeMode; }

    // Live scale tuning: the parked page exposes +/- controls so the scale can be brought into
    // place while watching the real cluster, instead of rebuilding the APK for every estimate.
    private float tuneDx, tuneDy, tuneSpan, tuneDepth, tuneSize;

    void setParkedGaugeTuning(float dx, float dy, float span, float depth, float size) {
        tuneDx = dx;
        tuneDy = dy;
        tuneSpan = span;
        tuneDepth = depth;
        tuneSize = size;
        applyParkedGaugeTuning();
    }

    private void applyParkedGaugeTuning() {
        if (themeView == null) return;
        boolean untouched = tuneDx == 0 && tuneDy == 0 && tuneSpan == 0 && tuneDepth == 0 && tuneSize == 0;
        if (untouched) {
            themeView.setParkedGeometryOverride(null);
            return;
        }
        dev.instrument.recovered.EmbraceGeometry base = dev.instrument.recovered.EmbraceGeometry.OUTSIDE;
        float span = (base.bottomY - base.topY) + tuneSpan;
        float depth = Math.max(6f, base.depth + tuneDepth);
        themeView.setParkedGeometryOverride(dev.instrument.recovered.EmbraceGeometry.tuned(
                base, tuneDx, tuneDy, span, depth, Math.max(24f, base.numberSize + tuneSize)));
    }

    static String gaugeModeName(int mode) {
        return mode == StudyScene.GAUGE_CLASSIC ? "classic"
                : mode == StudyScene.GAUGE_OFF ? "off"
                : mode == StudyScene.GAUGE_OUTSIDE ? "outside_scale" : "centre_band";
    }

    boolean start(int displayId, boolean parkingConfirmed, boolean theme,
            boolean large, boolean lyrics, boolean overlay, boolean referenceData, boolean fullWidth, boolean fitted) {
        stop();
        sessionWanted = true;
        startRequest = new StartRequest(displayId, theme, large, lyrics, overlay, referenceData, fullWidth, fitted);
        lyricsTarget = lyrics;
        recovering = false;
        recoveryAttempts = 0;
        recoveryLastOutcome = "";
        main.removeCallbacks(recovery);
        referenceSensors = new JSONObject();
        referenceNavigation = new JSONObject();
        dataStatus = "";
        referenceRequested = referenceData && theme;
        requestedDisplay = displayId;
        this.theme = theme;
        this.overlay = overlay;
        record("start_requested");
        if (closed || !parkingConfirmed) return fail(R.string.projection_confirmation_required);
        if (overlay && (!theme || !Settings.canDrawOverlays(context)))
            return fail(R.string.projection_overlay_denied);
        try {
            if (!prepareDisplay(displayId, large, lyrics, fullWidth, fitted))
                return fail(R.string.projection_display_unavailable);
            if (activationMode == MODE_CLASSIC_DIRECT) {
                // Reproduce the 0.6.4 vehicle-confirmed presentation: standard Presentation shown
                // immediately, no navigation mode switch at activation. The physical dashboard
                // photo from 2026-11-28 was produced by exactly this path.
                showPrepared();
                // Driver report: classic direct works while AMap navigates but the dashboard goes
                // back to the stock picture as soon as navigation exits, and nothing reclaims it.
                // Arm a guard-only DIM bridge: it re-asserts the presentation input on a timer and
                // reclaims the cluster navigation mode ONLY after a real map-exit drift, so a map
                // that is still navigating is left untouched. Failure here must NOT tear down the
                // already-visible classic window - the guard is best-effort keep-alive, not a
                // precondition for visibility.
                beginClassicGuard(displayId);
                message = context.getString(R.string.projection_classic_submitted, displayId);
                record("classic_direct_submitted_not_visually_verified");
                changed.run();
                return true;
            }
            // Show our window BEFORE switching the cluster over: DIM composites whatever window
            // is already on the display when the input/presentation switch lands. Switching first
            // (0.6.80..0.6.88) handed the cluster to a surface that did not exist yet, so the
            // dashboard stayed black until a map navigation switch forced DIM to re-composite
            // (driver report 2026-12-16). If the window cannot be shown the catch below stops
            // everything exactly as before.
            showPrepared();
            beginDimActivation(displayId);
            return true;
        } catch (java.io.IOException | RuntimeException | LinkageError failure) {
            activationPending = false;
            record("failed_" + failure.getClass().getSimpleName());
            stop("start_failed");
            String reason = failure.getMessage();
            if (reason == null) reason = "";
            if (reason.length() > 240) reason = reason.substring(0, 240);
            message = context.getString(R.string.projection_failed, displayId,
                    failure.getClass().getSimpleName(), reason);
            changed.run();
            return false;
        }
    }

    /**
     * Creates the placement and content view for one display. Shared by a cold start and by the
     * window recovery path so a recovered window keeps the exact same geometry/content flags.
     */
    private boolean prepareDisplay(int displayId, boolean large, boolean lyrics,
            boolean fullWidth, boolean fitted) throws java.io.IOException {
        Display target = null;
        for (Display candidate : candidates())
            if (candidate.getDisplayId() == displayId) target = candidate;
        if (target == null) return false;
        selected = displayId;
        DisplayMetrics metrics = new DisplayMetrics();
        target.getRealMetrics(metrics);
        placement = theme
                ? fullWidth
                        ? fitted || opaqueBackdrop
                                ? ProjectionPlacement.fill(metrics.widthPixels, metrics.heightPixels)
                                : ProjectionPlacement.dashboardVerified(metrics.widthPixels, metrics.heightPixels)
                        : ProjectionPlacement.theme(metrics.widthPixels, metrics.heightPixels, large)
                : ProjectionPlacement.top(metrics.widthPixels, metrics.heightPixels);
        if (theme) {
            themeView = new StudyView(context.createDisplayContext(target));
            android.util.Log.d("EmbraceBackdrop", "create view opaqueBackdrop=" + opaqueBackdrop);
            themeView.setOpaqueFill(opaqueBackdrop);
            // An opaque window spans the whole display, but the theme itself must stay on the
            // exact 1920x720 canvas the gauges/card were tuned against. Feed the historical
            // geometry as a fixed anchor so a taller panel no longer shifts everything down.
            if (fullWidth && opaqueBackdrop) {
                ProjectionPlacement anchor = fitted
                        ? ProjectionPlacement.referenceTheme(metrics.widthPixels, metrics.heightPixels)
                        : ProjectionPlacement.dashboardVerified(metrics.widthPixels, metrics.heightPixels);
                themeView.setContentBox(anchor.x, anchor.y, anchor.width, anchor.height);
            }
            themeView.setParkedPreview();
            themeView.setParkedFit(fitted);
            // Narrowed mode scales only the drawn theme toward the centre; the window stays at
            // the vehicle-verified dashboardVerified(1920x720, x=0, y=40) geometry.
            themeView.setParkedContentInset(contentInset);
            themeView.setParkedGaugeMode(parkedGaugeMode);
            applyParkedGaugeTuning();
            themeView.setNavigationCardPlacement(navigationCardPlacement);
            themeView.setLyrics(lyrics);
            themeView.setWeather(WeatherBridge.cached(context));
        }
        return true;
    }

    /**
     * Best-effort keep-alive for the classic direct channel. The standard Presentation is already
     * showing before this runs; this bridge only arms a periodic guard that re-asserts the DIM
     * presentation input and, if a running map exits navigation (mode drifts back to OFF), reclaims
     * the cluster navigation mode/source so our window stays on the dashboard. Unlike
     * {@link #beginDimActivation(int)} there is no navigation claim at activation and no failure
     * teardown: if OEM DIM is unavailable the classic window simply stays as it always did.
     */
    private void beginClassicGuard(int displayId) {
        if (!guardDesired) return;
        DimActivationBridge guard = new DimActivationBridge(context);
        dim = guard;
        guard.setGuardOnlyProjection(true);
        guard.setNavigationDomain(true); // guard may reclaim after a map-exit drift
        guard.setOfficialNavigationProtocol(true); // re-send the protocol that actually lights the cluster
        guard.setPresentationGuard(true);
        guard.setObserver(() -> {
            if (!closed && dim == guard) record("classic_guard_stage");
        });
        record("classic_guard_started");
        // Deliberately no activationPending flip and no finishActivation callback: the window is
        // already visible and this bridge must never be able to stop or block it.
        guard.start(result -> {
            if (closed || dim != guard) return;
            if (result.success) record(result.simulated
                    ? "classic_guard_simulated_not_physical"
                    : "classic_guard_armed_not_visually_verified");
            else record("classic_guard_unavailable_window_kept");
            changed.run();
        });
    }

    private void beginDimActivation(int displayId) {
        DimActivationBridge activation = new DimActivationBridge(context);
        dim = activation;
        boolean lightChannel = activationMode == MODE_DIM_LIGHT;
        activation.setNavigationDomain(!lightChannel);
        // Driver decision 2026-12-25: forced projection walks the map channel. The light channel
        // still activates presentation-only (no navigation source / mode switch up front), but
        // its guard reclaims through the same official channel the stock map uses whenever the
        // cluster navigation mode drifts away from FULL (map exited, or no map ever navigated),
        // so opening or closing the car map can never take the projected dashboard away.
        activation.setMapChannelReclaim(lightChannel);
        // Driver report 2026-12-16: directly projecting without any stock map showed a black
        // cluster until the user switched the cluster into the map's navigation mode. The full
        // channel therefore also sends the official DIM protocol the stock map uses, so the
        // cluster enters navigation mode on its own and renders our presentation.
        activation.setOfficialNavigationProtocol(activationMode == MODE_OFFICIAL_DIM);
        // A running map calls setPresentationToDimSwitch and switchNaviMode too; re-assert our
        // ownership periodically so the picture stays ours. For the full chain the guard also
        // restores the cluster navigation mode after the map exits navigation.
        // The screen toggle may have released the guard ("hand the dashboard back"); a fresh
        // start then honours that choice instead of silently re-arming the fight.
        activation.setPresentationGuard(guardDesired);
        activation.setObserver(() -> {
            if (!closed && activationPending) record("dim_activation_stage");
        });
        activationPending = true;
        message = context.getString(R.string.projection_activating_dim, displayId);
        record("dim_activation_started");
        changed.run();
        activation.start(result -> finishActivation(displayId, result));
    }

    private void finishActivation(int displayId, DimActivationBridge.Result result) {
        if (closed || selected != displayId || !activationPending) return;
        activationPending = false;
        if (!result.success) {
            record("dim_activation_failed");
            stop("dim_activation_failed");
            message = context.getString(R.string.projection_dim_failed, displayId, result.detail);
            changed.run();
            return;
        }
        try {
            // The window was already shown before activation (or rebuilt by recovery); only
            // create one when it is missing, then immediately re-assert the presentation switch
            // now that both the surface and the navigation mode exist.
            if (!isShowing()) showPrepared();
            if (dim != null) dim.reassertNow();
            if (recovering) {
                recovering = false;
                recoverySuccesses++;
                recoveryLastOutcome = "recovered_after_reactivation";
                record("window_recovered_after_reactivation_not_visually_verified");
            }
            message = context.getString(result.simulated
                    ? R.string.projection_submitted_simulator
                    : R.string.projection_submitted, selected);
            record(result.simulated
                    ? "simulator_window_submitted_not_physical_dim"
                    : "dim_activated_window_submitted_not_visually_verified");
            changed.run();
        } catch (java.io.IOException | RuntimeException failure) {
            activationPending = false;
            if (sessionWanted && startRequest != null && !closed) {
                // The display likely disappeared with the map's presentation; schedule recovery
                // instead of ending the user's session.
                record("window_lost_during_activation");
                scheduleRecovery("display_unavailable_after_activation");
                message = context.getString(R.string.projection_recovering, displayId);
                changed.run();
                return;
            }
            record("failed_" + failure.getClass().getSimpleName());
            stop("start_failed");
            String reason = failure.getMessage();
            if (reason == null) reason = "";
            if (reason.length() > 240) reason = reason.substring(0, 240);
            message = context.getString(R.string.projection_failed, displayId,
                    failure.getClass().getSimpleName(), reason);
            changed.run();
        }
    }

    private void showPrepared() throws java.io.IOException {
        if (overlay) {
            if (themeView == null) throw new IllegalStateException("Overlay requires theme content");
            overlayManager = context.createDisplayContext(
                    manager.getDisplay(selected)).getSystemService(WindowManager.class);
            if (overlayManager == null) throw new IllegalStateException("No display window manager");
            // Solid picture only: never let the centre-screen map or the desktop composite
            // through the projection window, including the overlay route.
            overlayAttrs = new WindowManager.LayoutParams(placement.width, placement.height,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, solidFlags(),
                    android.graphics.PixelFormat.OPAQUE);
            placeAttrs(overlayAttrs, placement);
            overlayManager.addView(themeView, overlayAttrs);
        } else {
            Display target = manager.getDisplay(selected);
            if (target == null || !target.isValid()) throw new java.io.IOException("Target display disappeared");
            presentation = new TestCard(context, target, placement, themeView, opaqueBackdrop);
            liveCard = (TestCard) presentation;
            presentation.setOnDismissListener(dialog -> {
                if (presentation == dialog) {
                    if (sessionWanted && !closed) onUnexpectedWindowLoss("window_dismissed");
                    else stop("window_dismissed");
                }
            });
            presentation.show();
            if (presentation.getWindow() == null) throw new IllegalStateException("No presentation window");
        }
        if (!isShowing()) throw new IllegalStateException("Window show() returned without showing");
        if (themeView != null) {
            themeView.setActive(true);
            main.removeCallbacks(weatherRefresh);
            main.post(weatherRefresh);
            mediaStatus = "connecting";
            music = new MediaHub(context, (frame, status) -> {
                if (themeView == null || !isShowing()) return;
                themeView.setParkedMedia(frame);
                if (!status.equals(mediaStatus)) {
                    mediaStatus = status;
                    // A status change is the moment the media path has an answer, so its diagnostics
                    // belong in the evidence: "the OS handed us zero sessions" and "the player is
                    // not recognised" are different problems with different fixes.
                    record("media_status_changed");
                    changed.run();
                }
            });
            music.connect();
            if (referenceRequested) {
                referenceSession = new ParkedReferenceSession(context,
                        new ParkedReferenceSession.Listener() {
                            @Override public void guidanceChanged(NavigationGuidance guidance) {
                                if (themeView != null && isShowing())
                                    themeView.setNavigationGuidance(guidance);
                            }
                            @Override public void changed(VehicleReferenceFrame vehicle, TrafficLightCountdown light,
                                    NavigationRoute route, JSONObject sensors, JSONObject navigation) {
                                acceptReference(vehicle, light, route, sensors, navigation);
                            }
                        });
                referenceSession.start();
            }
        }
        scheduleLayoutSample();
    }

    /**
     * Samples the real window/View geometry once the system has had time to lay it out.
     *
     * <p>Historical reports could not distinguish "the window was never laid out" from "it was laid
     * out but not visible", because the only measurement was taken immediately after {@code show()}
     * and always read {@code 0x0}. This second, read-only sample makes the next on-vehicle report
     * decisive instead of ambiguous.</p>
     */
    private void scheduleLayoutSample() {
        final StudyView view = themeView;
        if (view == null) return;
        final int displayId = selected;
        view.postDelayed(() -> {
            if (closed || themeView != view || selected != displayId) return;
            try {
                JSONObject sample = windowSnapshot()
                        .put("sample_delay_ms", 800)
                        .put("elapsed_ms", SystemClock.elapsedRealtime());
                JSONObject evidence = baseEvidence("post_layout_sample").put("window_sample", sample);
                if (placement != null) evidence.put("expected_width_px", placement.width)
                        .put("expected_height_px", placement.height)
                        .put("x_px", placement.x).put("y_px", placement.y);
                AssistantEvidence.projection(context, evidence);
            } catch (JSONException | RuntimeException ignored) { /* Sampling must never break output. */ }
        }, 800);
    }

    /**
     * The window as this process can see it: surface attachment, visibility and the measured size.
     *
     * <p>These are the proxies a vehicle run can be judged by without a photo, so the channel
     * experiment samples the same shape early and late in every stage. They prove the window
     * exists and is composed into the display; they cannot prove the physical cluster shows it.
     */
    JSONObject windowSnapshot() {
        JSONObject sample = new JSONObject();
        try {
            Window window = presentation == null ? null : presentation.getWindow();
            sample.put("presentation_showing", presentation != null && presentation.isShowing())
                    .put("presentation_present", presentation != null)
                    .put("decor_present", window != null)
                    .put("decor_shown", window != null && window.getDecorView().isShown())
                    .put("decor_attached", window != null && window.getDecorView().isAttachedToWindow())
                    .put("measured_width_px", themeView == null ? 0 : themeView.getWidth())
                    .put("measured_height_px", themeView == null ? 0 : themeView.getHeight())
                    .put("view_visible", themeView != null && themeView.isShown())
                    .put("overlay_attached", overlayManager != null && themeView != null
                            && themeView.isAttachedToWindow());
        } catch (JSONException | RuntimeException ignored) { /* Report what was readable. */ }
        return sample;
    }

    /** DIM call evidence for the channel currently in use; null when the channel never called DIM. */
    JSONObject activationEvidence() {
        return dim == null ? null : dim.evidence();
    }

    /** Read-only navigation/reference activity, so the experiment can tell a live map from silence. */
    JSONObject referenceSnapshot() {
        JSONObject snapshot = new JSONObject();
        try {
            snapshot.put("requested", referenceRequested)
                    .put("frames", referenceFrames)
                    .put("sensors_stage", referenceSensors.optString("stage", ""))
                    .put("sensors_failure", referenceSensors.optString("failure", ""))
                    .put("navigation_stage", referenceNavigation.optString("stage", ""))
                    .put("navigation_parse_status", referenceNavigation.optString("parse_status", ""))
                    .put("data_status", dataStatus);
        } catch (JSONException | RuntimeException ignored) { /* Empty snapshot is a valid answer. */ }
        return snapshot;
    }

    private JSONObject baseEvidence(String outcome) throws JSONException {
        return new JSONObject().put("display_id", selected)
                .put("content_mode", theme ? "parked_theme" : "position_card")
                .put("window_route", overlay ? "authorized_overlay_2038" : "standard_presentation")
                .put("activation_mode", activationModeName(activationMode))
                .put("outcome", outcome)
                .put("normal_instrument_output_verified", false)
                .put("observed_elapsed_ms", SystemClock.elapsedRealtime())
                .put("observed_wall_ms", System.currentTimeMillis());
    }

    void acceptReference(VehicleReferenceFrame vehicle, TrafficLightCountdown light, NavigationRoute route,
            JSONObject sensors, JSONObject navigation) {
        long now = SystemClock.elapsedRealtime();
        if (!referenceRequested || themeView == null || !isShowing()) return;
        referenceFrames++;
        referenceSensors = sensors;
        referenceNavigation = navigation;
        if (vehicle.contradictsParking(now) && !keepAliveWhileDriving) {
            stop("parking_contradicted_by_reference");
            message = context.getString(R.string.projection_parking_contradicted);
            changed.run();
            return;
        }
        themeView.setVehicleReference(vehicle);
        themeView.setTrafficCountdown(light);
        themeView.setNavigationRoute(route);
        dataStatus = context.getString(R.string.projection_reference_status,
                sensors.optString("stage", "等待接口"), sensors.optString("failure", ""),
                navigation.optString("stage", "等待导航"), navigation.optString("parse_status", "等待消息"));
        dataStatus += "\n" + context.getString(R.string.projection_signal_status,
                vehicle.hasSpeed(now) ? "近期回调·未校准" : "等待有效回调",
                vehicle.hasRpm(now) ? "近期回调·未校准" : "等待有效回调",
                vehicle.gearLabel(now).isEmpty() ? "未知" : vehicle.gearLabel(now), vehicle.fuel.description(now));
        changed.run();
    }

    private boolean fail(int resource) {
        sessionWanted = false;
        startRequest = null;
        recovering = false;
        main.removeCallbacks(recovery);
        record("rejected_" + context.getResources().getResourceEntryName(resource));
        message = context.getString(resource);
        changed.run();
        return false;
    }

    boolean isShowing() {
        return (presentation != null && presentation.isShowing())
                || (overlayManager != null && themeView != null && themeView.isAttachedToWindow());
    }
    boolean isActive() { return activationPending || isShowing() || recovering; }
    /** True while the window is being re-created after the system/map tore it down. */
    boolean isRecovering() { return recovering; }
    /** True once the session was torn down, e.g. explicit stop or the display went away. */
    boolean isClosed() { return closed; }
    int displayId() { return selected; }
    String message() { return message; }
    String dataStatus() { return dataStatus; }
    /** Current read-only music source description; empty until a theme window requested media. */
    String mediaStatus() { return "not_requested".equals(mediaStatus) ? "" : mediaStatus; }

    /** What the OS enumerated for the generic media path; empty when no bridge is running. */
    JSONObject mediaDiagnostics() {
        return music == null ? new JSONObject() : music.diagnostics();
    }
    Presentation presentation() { return presentation; }
    ProjectionPlacement placement() { return placement; }
    StudyView themeView() { return themeView; }
    NavigationCardPlacement navigationCardPlacement() { return navigationCardPlacement; }

    void setNavigationCardPlacement(NavigationCardPlacement position) {
        setNavigationCardPlacement(position, true);
    }

    void setNavigationCardPlacement(NavigationCardPlacement position, boolean persist) {
        if (closed) return;
        navigationCardPlacement = position == null ? NavigationCardPlacement.DEFAULT : position;
        if (persist) navigationCardPlacement.save(context);
        if (isShowing()) {
            if (themeView != null) {
                themeView.setNavigationCardPlacement(navigationCardPlacement);
                if (persist) record("navigation_card_adjusted_not_visually_verified");
            }
        }
        changed.run();
    }
    WindowManager.LayoutParams attributes() {
        return overlay ? overlayAttrs : presentation == null ? null : presentation.getWindow().getAttributes();
    }

    /**
     * Cover / lyric switch on the running projection.
     *
     * <p>Until now the content mode was read once in {@link #start} and handed to the theme view as
     * the {@code lyrics} flag, so the only way to change it was to stop and re-project — which is
     * why the panel looked "stuck on lyrics". The theme view already supports a live transition
     * ({@code setLyrics}), so switching costs one redraw: same window, same DIM activation, no
     * re-claim of the cluster input.</p>
     *
     * @return false when there is no theme window to switch (no projection running).
     */
    boolean setLyricsLive(boolean enabled) {
        if (closed) return false;
        // Remember the choice even while the window is being rebuilt, so the recovered view opens
        // in the mode the driver asked for instead of the initial start() flag.
        lyricsTarget = enabled;
        if (themeView == null) {
            changed.run();
            return false;
        }
        if (themeView.isLyrics() == enabled) {
            changed.run();
            return true;
        }
        themeView.setLyrics(enabled);
        record("lyrics_switched_live_not_visually_verified");
        changed.run();
        return true;
    }

    /** True when the running theme window is drawing the lyric band instead of the cover. */
    boolean isLyricsLive() { return themeView != null && themeView.isLyrics(); }

    /**
     * Remembered cover/lyric choice, valid even when no projection window exists yet (or while it
     * is being rebuilt). Toggle controls must flip this rather than {@link #isLyricsLive()},
     * which reads false whenever themeView is null and would make the switch one-way.
     */
    boolean isLyricsTarget() { return lyricsTarget; }

    /**
     * Live guard switch for the instrument/default screen toggle.
     *
     * <p>Turning the guard off stops the periodic re-assert of the presentation input, so a running
     * map (AMap) can take the cluster back with its own {@code setPresentationToDimSwitch} call —
     * this is the "hand the dashboard back" side of the toggle. Turning it on again only resumes
     * the re-assert; it never claims the navigation source, so the map's turn-by-turn keeps
     * running untouched. Both directions cost no window rebuild and no DIM re-activation.</p>
     */
    void setGuardLive(boolean enabled) {
        guardDesired = enabled;
        if (closed || dim == null) return;
        dim.setPresentationGuard(enabled);
        record(enabled ? "guard_resumed_not_visually_verified" : "guard_released_map_may_take_over");
        changed.run();
    }

    /** Last requested guard state; true unless the screen toggle released it. */
    boolean guardDesired() { return guardDesired; }

    /**
     * Kept as a setter so existing callers/tests still compile, but a translucent request is no
     * longer honoured: the projection window is a solid picture in every mode. The value is
     * normalised to {@code true} before it reaches the view or the window, so nothing can make the
     * map or the desktop shine through again.
     */
    void setOpaqueBackdrop(boolean enabled) {
        boolean solid = SOLID_PICTURE_ONLY || enabled;
        opaqueBackdrop = solid;
        android.util.Log.d("EmbraceBackdrop", "setOpaqueBackdrop requested=" + enabled
                + " effective=" + solid + " view=" + (themeView != null));
        if (themeView != null) {
            themeView.setOpaqueFill(solid);
            themeView.invalidate();
        }
        TestCard card = liveCard;
        if (card != null) card.applyBackdrop(solid);
        record(solid ? "backdrop_opaque_map_hidden" : "backdrop_translucent_map_visible");
        changed.run();
    }

    /** Always true: the projection is a solid picture that covers whatever is underneath. */
    boolean opaqueBackdrop() { return opaqueBackdrop; }

    boolean move(int dx, int dy) {
        if (!isShowing()) return false;
        return apply(placement.move(dx, dy));
    }

    boolean preset(int mode) {
        if (!isShowing()) return false;
        return apply(mode == 0 ? (theme ? placement.atTop()
                : ProjectionPlacement.top(placement.displayWidth, placement.displayHeight))
                : placement.centered(theme || mode == 1));
    }

    private boolean apply(ProjectionPlacement next) {
        try {
            placement = next;
            if (overlay) {
                placeAttrs(overlayAttrs, next);
                overlayManager.updateViewLayout(themeView, overlayAttrs);
            } else ((TestCard) presentation).place(next);
            record("adjusted_not_visually_verified");
            changed.run();
            return true;
        } catch (RuntimeException failure) { stop(); return false; }
    }

    void visualResult(boolean visible) {
        if (!isShowing()) return;
        record(visible ? (theme ? "user_reports_theme_visible_only" : "user_reports_card_visible_only")
                : "user_reports_clipped_or_covered");
        stop("visual_result");
    }

    private void record(String outcome) {
        try {
            WindowManager.LayoutParams attrs = attributes();
            JSONObject evidence = new JSONObject().put("display_id", requestedDisplay)
                    .put("content_mode", theme ? "parked_theme" : "position_card")
                    .put("window_route", overlay ? "authorized_overlay_2038" : "standard_presentation")
                    .put("activation_mode", activationModeName(activationMode))
                    .put("overlay_permission_granted", Settings.canDrawOverlays(context))
                    .put("media_status", mediaStatus)
                    .put("media_auto_detect", true)
                    .put("media_diagnostics", music == null ? new JSONObject() : music.diagnostics())
                    .put("media_manual_connect_required", false)
                    .put("session_mode", "until_manual_stop_or_page_background")
                    .put("session_wanted", sessionWanted)
                    .put("window_recoveries", recoverySuccesses)
                    .put("window_recovery_attempts", recoveryAttempts)
                    .put("window_recovery_active", recovering)
                    .put("window_recovery_last_outcome", recoveryLastOutcome)
                    .put("observed_elapsed_ms", SystemClock.elapsedRealtime())
                    .put("observed_wall_ms", System.currentTimeMillis()).put("outcome", outcome)
                    .put("normal_instrument_output_verified", false)
                    .put("vehicle_numbers_connected", false).put("oem_warning_coexistence_verified", false);
            if (dim != null) evidence.put("dim_activation", dim.evidence());
            evidence.put("reference_data_requested", referenceRequested)
                    .put("reference_vehicle_report", referenceSensors)
                    .put("reference_navigation_report", referenceNavigation)
                    .put("reference_unit_profile", "normal_ISensor_speed_times_3.6_rpm_raw")
                    .put("vehicle_units_calibrated", false);
            evidence.put("charging_module_present", false)
                    .put("internet_permission_present", false);
            evidence.put("stops_on_observed_motion_or_known_nonpark_gear", !keepAliveWhileDriving)
                    .put("keeps_projecting_while_driving", keepAliveWhileDriving)
                    .put("parking_signal_verified", false);
            if (placement != null) evidence.put("backdrop_covers_whole_display",
                    opaqueBackdrop && placement.x == 0 && placement.y == 0
                            && placement.width == placement.displayWidth
                            && placement.height == placement.viewportHeight);
            evidence.put("navigation_card", new JSONObject()
                    .put("layout", "merged_turn_and_light").put("units", "theme_1920x720")
                    .put("x", navigationCardPlacement.x).put("y", navigationCardPlacement.y)
                    .put("width", NavigationCardPlacement.WIDTH).put("height", NavigationCardPlacement.HEIGHT)
                    .put("position_saved_only_no_output_restore", true));
            if (placement != null) evidence.put("width_px", placement.displayWidth)
                    .put("reference_origin_layout", placement.referenceOrigin)
                    .put("height_px", placement.displayHeight).put("viewport_height_px", placement.viewportHeight)
                    .put("card_width_px", placement.width).put("card_height_px", placement.height)
                    .put("x_px", placement.x).put("y_px", placement.y)
                    .put("dashboard_verified_recipe", placement.x == 0 && placement.y == 40
                            && themeView != null && !themeView.isParkedFit());
            if (attrs != null) evidence.put("gravity", attrs.gravity)
                    .put("window_type", attrs.type).put("window_flags", attrs.flags)
                    .put("requested_width_px", attrs.width).put("requested_height_px", attrs.height);
            if (themeView != null) {
                ThemeViewport viewport = ThemeViewport.of(placement.width, placement.height, themeView.isParkedFit());
                evidence.put("content_layout_profile", themeView.isParkedFit() ? "inset_fit_78"
                                : contentInset < 1f ? "centred_narrowed" : "legacy_inset")
                        .put("content_inset", contentInset)
                        .put("content_scale", viewport.scale).put("content_x_px", viewport.x)
                        .put("content_y_px", viewport.y).put("content_width_px", viewport.width)
                        .put("content_height_px", viewport.height)
                        .put("soft_blurred_artwork_backdrop", true)
                        .put("artwork_backdrop_alpha", dev.instrument.recovered.EmbracePainter.ATMOSPHERIC_BACKGROUND)
                        .put("artwork_band_left_px", themeView.artworkBandLeft())
                        .put("artwork_band_right_px", themeView.artworkBandRight())
                        .put("artwork_band_narrowed",
                                themeView.artworkBandRight() - themeView.artworkBandLeft() < 1919f)
                        .put("artwork_band_edges_feathered", true)
                        .put("artwork_band_edge_profile", "smoothstep")
                        .put("parked_gauge_mode", gaugeModeName(themeView.parkedGaugeMode()))
                        .put("parked_gauge_arc_visible", themeView.parkedGaugeArcVisible())
                        .put("rpm_placeholder_when_no_signal", true)
                        .put("navigation_card_x_in_window_px", viewport.x + navigationCardPlacement.x * viewport.scale)
                        .put("navigation_card_y_in_window_px", viewport.y + navigationCardPlacement.y * viewport.scale)
                        .put("oem_safe_rect_verified", false);
                MediaFrame frame = themeView.mediaFrame();
                if (frame != null && !frame.sourcePackage.isEmpty()) {
                    evidence.put("media_source_package", frame.sourcePackage)
                            .put("media_source_label", frame.sourceName())
                            .put("media_known_player",
                                    !MediaSessionBridge.knownPlayer(frame.sourcePackage).isEmpty());
                }
                evidence.put("measured_width_px", themeView.getWidth())
                        .put("measured_height_px", themeView.getHeight())
                        .put("lyrics_requested", themeView.isLyrics())
                        .put("lyrics_visible", themeView.isLyricsVisible())
                        .put("artwork_received", frame != null && frame.cover != null)
                        .put("lyrics_received", frame != null && !frame.lrc.isEmpty())
                        .put("lyrics_chars", frame == null ? 0 : frame.lrc.length())
                        .put("live_song_received", frame != null && !"parked-no-song".equals(frame.id)
                                && !frame.title.isEmpty())
                        .put("previous_artwork_received", frame != null && frame.previousCover != null)
                        .put("next_artwork_received", frame != null && frame.nextCover != null)
                        .put("spectrum_bars", MusicSpectrum.BAR_COUNT)
                        .put("spectrum_band_height_px",
                                Math.round(MusicSpectrum.BOTTOM - MusicSpectrum.TOP));
                long navNow = SystemClock.uptimeMillis();
                dev.instrument.embracestudy.StudyScene scene = themeView.scene();
                evidence.put("junction_visible", scene.isJunctionVisible(navNow))
                        .put("junction_fresh", scene.navigationGuidance().visible(navNow))
                        .put("junction_held", scene.junctionHoldActive(navNow))
                        .put("junction_age_ms", scene.junctionAgeMs(navNow))
                        .put("junction_hold_ms", dev.instrument.embracestudy.StudyScene.JUNCTION_HOLD_MS)
                        .put("junction_directions", java.util.Arrays.toString(scene.junctionDirections(navNow)))
                        .put("traffic_light_recent", scene.trafficCountdown().read(navNow).phase
                                != dev.instrument.embracestudy.TrafficLightCountdown.Phase.UNKNOWN);
                long now = SystemClock.elapsedRealtime();
                evidence.put("reference_speed_displayed", themeView.vehicleReference().hasSpeed(now))
                        .put("reference_rpm_displayed", themeView.vehicleReference().hasRpm(now))
                        .put("reference_fuel_displayed", themeView.fuelConsumption().current(false, now) != null
                                || themeView.fuelConsumption().current(true, now) != null)
                        .put("fuel_units_verified", false);
            }
            AssistantEvidence.projection(context, evidence);
        } catch (JSONException | RuntimeException ignored) { /* Output must remain stoppable if evidence fails. */ }
    }

    void stop() {
        stop("manual_or_background");
    }

    private void stop(String reason) {
        sessionWanted = false;
        startRequest = null;
        recovering = false;
        main.removeCallbacks(recovery);
        main.removeCallbacks(weatherRefresh);
        stopInternal(reason, true);
    }

    /**
     * Tears the window/media/reference side down. When {@code stopActivation} is false the DIM
     * bridge is kept alive and still guarding: the cluster navigation mode must not be released
     * just because the window is being rebuilt after the system or map tore it down.
     */
    private void stopInternal(String reason, boolean stopActivation) {
        if (stopActivation && !"visual_result".equals(reason)
                && (presentation != null || themeView != null || activationPending))
            record("stopped_" + reason);
        Presentation old = presentation;
        StudyView oldView = themeView;
        WindowManager oldManager = overlayManager;
        MediaHub oldMusic = music;
        ParkedReferenceSession oldReference = referenceSession;
        DimActivationBridge oldDim = dim;
        presentation = null;
        liveCard = null;
        themeView = null;
        overlayManager = null;
        overlayAttrs = null;
        music = null;
        referenceSession = null;
        activationPending = false;
        selected = -1;
        placement = null;
        if (stopActivation) {
            dim = null;
            if (oldDim != null) oldDim.stop();
        } else {
            // Keep the active bridge so the reclaimed navigation mode stays held.
            dim = oldDim;
        }
        if (oldView != null) oldView.setActive(false);
        if (oldReference != null) oldReference.close();
        try { if (oldMusic != null) oldMusic.disconnect(); }
        catch (RuntimeException ignored) { /* A dead media service must not retain the window. */ }
        try {
            if (old != null) old.dismiss();
            if (oldManager != null && oldView != null) oldManager.removeViewImmediate(oldView);
        } catch (RuntimeException ignored) { /* Display removal may already have removed the window. */ }
        finally { if (oldView != null) oldView.dispose(); }
        mediaStatus = "not_requested";
        dataStatus = "";
        if (stopActivation) message = context.getString(R.string.projection_stopped);
        changed.run();
    }

    /** The system or the map dismissed our window / display while the user still wants projection. */
    private void onUnexpectedWindowLoss(String reason) {
        if (closed) return;
        // A recovery activation owns the next step; its completion/failure path reschedules.
        if (recovering && activationPending) return;
        if (!sessionWanted || startRequest == null || activationPending) {
            stop(reason);
            return;
        }
        record("window_lost_" + reason);
        // Drop the dead window/theme immediately (same disposal contract as before) but keep the
        // DIM bridge and the wanted session so the window can be rebuilt below.
        stopInternal(reason, false);
        scheduleRecovery(reason);
    }

    private void scheduleRecovery(String reason) {
        if (closed || !sessionWanted || startRequest == null) return;
        if (!recovering) {
            recovering = true;
            recoveryAttempts = 0;
            recoveryLastOutcome = reason;
            record("window_recovery_scheduled");
        }
        main.removeCallbacks(recovery);
        main.postDelayed(recovery, RECOVERY_RETRY_MS);
        changed.run();
    }

    /**
     * Rebuilds the Presentation/overlay on the cluster display after an unexpected tear-down
     * (map navigation exit, display removal/re-add, system dismissal). The DIM bridge and its
     * navigation-mode guard stay alive, and the window is re-asserted immediately.
     */
    private void attemptRecovery() {
        if (closed || !sessionWanted || startRequest == null) { recovering = false; return; }
        recoveryAttempts++;
        Display target = recoveryDisplay();
        if (target == null) {
            if (recoveryAttempts >= RECOVERY_MAX_ATTEMPTS) {
                record("window_recovery_abandoned");
                stop("recovery_display_unavailable");
                return;
            }
            main.removeCallbacks(recovery);
            main.postDelayed(recovery, RECOVERY_RETRY_MS);
            return;
        }
        int displayId = target.getDisplayId();
        startRequest.displayId = displayId;
        requestedDisplay = displayId;
        try {
            stopInternal("recovery_reset", false);
            StartRequest spec = startRequest;
            this.theme = spec.theme;
            this.overlay = spec.overlay;
            referenceRequested = spec.referenceData && spec.theme;
            referenceSensors = new JSONObject();
            referenceNavigation = new JSONObject();
            dataStatus = "";
            if (!prepareDisplay(displayId, spec.large, lyricsTarget, spec.fullWidth, spec.fitted))
                throw new java.io.IOException("Target display disappeared");
            if (activationMode != MODE_CLASSIC_DIRECT && dim == null) {
                // The bridge was somehow lost; put the window back first, then re-activate so
                // the cluster switches onto a live surface (never onto a missing window).
                showPrepared();
                beginDimActivation(displayId);
                return;
            }
            showPrepared();
            if (dim != null) dim.reassertNow();
            recovering = false;
            recoverySuccesses++;
            recoveryLastOutcome = "recovered";
            message = context.getString(R.string.projection_recovered, displayId);
            record("window_recovered_not_visually_verified");
            changed.run();
        } catch (java.io.IOException | RuntimeException failure) {
            record("window_recovery_attempt_failed_" + failure.getClass().getSimpleName());
            if (recoveryAttempts >= RECOVERY_MAX_ATTEMPTS) {
                recovering = false;
                stop("recovery_failed");
                return;
            }
            main.removeCallbacks(recovery);
            main.postDelayed(recovery, RECOVERY_RETRY_MS);
        }
    }

    /** Exact original display id first; after a few tries a single remaining cluster display is used. */
    private Display recoveryDisplay() {
        if (manager == null || startRequest == null) return null;
        Display[] list = candidates();
        for (Display display : list)
            if (display.getDisplayId() == startRequest.displayId) return display;
        if (recoveryAttempts > 4 && list.length == 1) {
            record("window_recovery_retargeted");
            return list[0];
        }
        return null;
    }

    void close() {
        if (closed) return;
        closed = true;
        stop();
        if (manager != null) manager.unregisterDisplayListener(this);
    }

    @Override public void onDisplayAdded(int displayId) {
        if (recovering && startRequest != null && displayId == startRequest.displayId) {
            main.removeCallbacks(recovery);
            main.post(recovery);
        }
    }
    @Override public void onDisplayRemoved(int displayId) {
        if (displayId != selected) return;
        if (sessionWanted && !closed) onUnexpectedWindowLoss("display_removed");
        else stop("display_removed");
    }
    @Override public void onDisplayChanged(int displayId) {
        if (displayId != selected || manager == null) return;
        Display display = manager.getDisplay(displayId);
        if (display == null || !display.isValid()) {
            if (sessionWanted && !closed) onUnexpectedWindowLoss("display_changed_unavailable");
            else stop("display_changed_unavailable");
        }
    }

    private static int safeFlags() {
        return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
    }

    /**
     * Overlay route flags for the solid-picture mode. Kept distinct from {@link #safeFlags()} so
     * the intent is explicit: same focus/touch safety, plus an opaque, full-screen backdrop. The
     * surface format is OPAQUE (set at the LayoutParams construction), so no extra flag is needed
     * to stop the underlying window from compositing through.
     */
    private static int solidFlags() {
        return safeFlags();
    }

    @android.annotation.SuppressLint("RtlHardcoded")
    private static void placeAttrs(WindowManager.LayoutParams attrs, ProjectionPlacement p) {
        attrs.gravity = Gravity.TOP | Gravity.LEFT;
        attrs.x = p.x;
        attrs.y = p.y;
        attrs.width = p.width;
        attrs.height = p.height;
    }

    private static final class TestCard extends Presentation {
        private ProjectionPlacement placement;
        private TextView card;
        private final StudyView themeView;
        private final boolean opaque;
        TestCard(Context context, Display display, ProjectionPlacement placement, StudyView themeView,
                boolean opaque) {
            super(context, display, R.style.StudyTheme);
            this.placement = placement;
            this.themeView = themeView;
            this.opaque = opaque;
        }

        /**
         * Switches the fill in place. The content view carries the colour because that is what ends
         * up in the surface DIM composites; the window background is only a second belt for the
         * case where the compositor does honour it.
         */
        void applyBackdrop(boolean enabled) {
            boolean solid = SOLID_PICTURE_ONLY || enabled;
            if (themeView != null) {
                themeView.setOpaqueFill(solid);
                themeView.invalidate();
            }
            Window window = getWindow();
            if (window == null) return;
            // Solid picture only: an opaque pixel format and a black background in every case.
            window.setFormat(android.graphics.PixelFormat.OPAQUE);
            window.setBackgroundDrawable(new ColorDrawable(BACKDROP));
        }

        @android.annotation.SuppressLint("RtlHardcoded") // Absolute display pixels, not a reading-direction layout.
        void place(ProjectionPlacement next) {
            placement = next;
            Window window = getWindow();
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.gravity = Gravity.TOP | Gravity.LEFT;
            attrs.x = next.x;
            attrs.y = next.y;
            attrs.width = next.width;
            attrs.height = next.height;
            window.setAttributes(attrs);
            if (card != null) card.setText(getContext().getString(R.string.projection_card_position,
                    getDisplay().getDisplayId(), next.x, next.y, next.viewportHeight));
        }

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            Window window = getWindow();
            if (window != null) {
                // Solid picture only: the projection surface replaces whatever is underneath
                // instead of blending with the map or the desktop. No translucent branch remains.
                window.setBackgroundDrawable(new ColorDrawable(BACKDROP));
                window.setFormat(android.graphics.PixelFormat.OPAQUE);
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
                place(placement);
            }
            if (themeView != null) {
                setContentView(themeView);
                place(placement);
                return;
            }
            card = new TextView(getContext());
            card.setTextColor(Color.WHITE);
            card.setBackgroundColor(0xff193946);
            card.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 20);
            card.setGravity(Gravity.CENTER);
            card.setPadding(8, 8, 8, 8);
            setContentView(card);
            place(placement);
        }
    }
}
