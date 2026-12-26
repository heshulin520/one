package dev.instrument.embracestudy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;
import dev.instrument.recovered.EmbraceGeometry;
import java.io.IOException;

public final class StudyView extends View {
    private final StudyScene scene;
    private long base = SystemClock.uptimeMillis();
    private long held;
    private boolean playing = true;
    private boolean active;
    private MediaFrame media;
    /**
     * Paints an opaque fill as part of the drawn scene, not as a View background. The cluster
     * compositor takes the surface pixels this method produces; a background drawable was ignored
     * there, which is why the map kept showing through a "black" projection.
     */
    private boolean opaqueFill;
    /**
     * Where the theme canvas sits inside the (now full-display) presentation window. The window
     * grew to cover the car's own cluster, but the gauges and lyrics must stay at the exact pixels
     * the user tuned against — never re-centre them on a taller screen.
     */
    private int[] contentBox;

    void setOpaqueFill(boolean enabled) {
        if (opaqueFill == enabled) return;
        opaqueFill = enabled;
        scene.setOpaqueFill(enabled);
        invalidate();
    }

    void setContentBox(int x, int y, int width, int height) {
        contentBox = new int[] {x, y, width, height};
        invalidate();
    }

    int[] contentBox() { return contentBox; }

    public StudyView(Context context) throws IOException {
        super(context);
        scene = new StudyScene(context.getAssets());
        scene.setNavigationCardPlacement(NavigationCardPlacement.load(context));
        updateDescription();
    }

    public long elapsed() {
        return playing && active ? held + SystemClock.uptimeMillis() - base : held;
    }

    /** Test seam: the scene owns the actual pixel work, including the opaque fill branch. */
    StudyScene scene() { return scene; }

    public boolean isPlaying() { return playing; }
    public boolean isLyrics() { return scene.isLyrics(); }
    /** True when the centre is actually drawing the lyric stage rather than the cover. */
    boolean isLyricsVisible() { return scene.isLyricsVisible(); }
    public boolean isInset() { return scene.isInset(); }
    MediaFrame mediaFrame() { return media; }
    int accentColor() { return scene.accentColor(); }
    int lyricIndex() { return scene.lyricIndex(); }
    void setParkedPreview() {
        scene.setParkedPreview(true);
        setVehicleReference(VehicleReferenceFrame.empty());
        setTrafficCountdown(TrafficLightCountdown.waiting());
        setNavigationRoute(NavigationRoute.noData());
        setNavigationGuidance(NavigationGuidance.waiting());
        setFuelConsumption(FuelConsumption.noData());
        setParkedMedia(null);
    }

    boolean isParkedPreview() { return scene.isParkedPreview(); }
    void setParkedFit(boolean enabled) { scene.setParkedFit(enabled); invalidate(); }
    boolean isParkedFit() { return scene.isParkedFit(); }
    void setParkedContentInset(float inset) { scene.setParkedContentInset(inset); invalidate(); }
    float parkedContentInset() { return scene.parkedContentInset(); }
    void setParkedGaugeMode(int mode) { scene.setParkedGaugeMode(mode); invalidate(); }
    int parkedGaugeMode() { return scene.parkedGaugeMode(); }
    void setParkedGeometryOverride(EmbraceGeometry geometry) {
        scene.setParkedGeometryOverride(geometry);
        invalidate();
    }
    boolean parkedGaugeArcVisible() { return scene.parkedGaugeArcVisible(); }
    float artworkBandLeft() { return scene.artworkBandLeft(); }
    float artworkBandRight() { return scene.artworkBandRight(); }
    VehicleReferenceFrame vehicleReference() { return scene.vehicleReference(); }
    void setVehicleReference(VehicleReferenceFrame frame) {
        scene.setVehicleReference(frame);
        if (scene.isParkedPreview()) scene.setFuelConsumption(scene.vehicleReference().fuel);
        updateDescription();
        invalidate();
    }

    void setParkedMedia(MediaFrame frame) {
        if (frame == null) frame = new MediaFrame(new android.media.MediaMetadata.Builder()
                .putString(android.media.MediaMetadata.METADATA_KEY_MEDIA_ID, "parked-no-song")
                .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "等待网易云歌曲")
                .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "未收到播放器数据")
                .build(), null);
        setMedia(frame);
    }
    TrafficLightCountdown trafficCountdown() { return scene.trafficCountdown(); }
    NavigationRoute navigationRoute() { return scene.navigationRoute(); }
    NavigationGuidance navigationGuidance() { return scene.navigationGuidance(); }
    NavigationCardPlacement navigationCardPlacement() { return scene.navigationCardPlacement(); }
    void setNavigationCardPlacement(NavigationCardPlacement position) {
        scene.setNavigationCardPlacement(position);
        invalidate();
    }
    void setNavigationGuidance(NavigationGuidance guidance) {
        scene.setNavigationGuidance(guidance);
        updateDescription();
        invalidate();
    }
    FuelConsumption fuelConsumption() { return scene.fuelConsumption(); }

    void setFuelConsumption(FuelConsumption snapshot) {
        scene.setFuelConsumption(snapshot);
        updateDescription();
        invalidate();
    }

    /** Last known weather for the top-right corner stamp; never triggers network by itself. */
    void setWeather(WeatherReport report) {
        scene.setWeather(report);
        invalidate();
    }
    WeatherReport weather() { return scene.weather(); }
    /** Test seam: fix the top-corner calendar clock. */
    void setWallClockForTest(long epochMillis) { scene.setWallClockForTest(epochMillis); }
    void setClockZoneForTest(java.util.TimeZone zone) { scene.setClockZoneForTest(zone); }

    void cycleNavigationCapsule() { setNavigationRoute(navigationRoute().next()); }

    void setNavigationRoute(NavigationRoute route) {
        scene.setNavigationRoute(route);
        updateDescription();
        invalidate();
    }

    int navigationButtonText() {
        switch (navigationRoute().mode) {
            case DEMO: return R.string.navigation_hide;
            case HIDDEN: return R.string.navigation_show;
            default: return R.string.navigation_demo;
        }
    }

    void cycleTrafficCountdown() {
        setTrafficCountdown(trafficCountdown().next(SystemClock.uptimeMillis()));
    }

    void setTrafficCountdown(TrafficLightCountdown countdown) {
        scene.setTrafficCountdown(countdown);
        updateDescription();
        invalidate();
    }

    private void updateDescription() {
        int description = trafficCountdown().mode == TrafficLightCountdown.Mode.DEMO
                ? R.string.traffic_demo_description : R.string.traffic_waiting_description;
        String descriptionText = getContext().getString(scene.isParkedPreview()
                ? R.string.parked_theme_description : R.string.preview_description) + " "
                + (trafficCountdown().mode == TrafficLightCountdown.Mode.LIVE ? "" : getContext().getString(description)) + " "
                + (navigationRoute().mode == NavigationRoute.Mode.LIVE ? "" : getContext().getString(navigationRoute().mode == NavigationRoute.Mode.DEMO
                        ? R.string.navigation_demo_description : R.string.navigation_waiting_description)
                ) + " " + fuelConsumption().description(SystemClock.elapsedRealtime());
        if (scene.isParkedPreview()) {
            long now = SystemClock.elapsedRealtime();
            descriptionText += vehicleReference().hasSpeed(now) ? " 参考车速，单位未校准。" : " 车速未连接。";
            descriptionText += vehicleReference().hasRpm(now) ? " 参考转速，单位未校准。" : " 转速未连接。";
        }
        if (trafficCountdown().mode == TrafficLightCountdown.Mode.LIVE)
            descriptionText += " 导航上报红绿灯，过期清空，未实车验收。";
        if (navigationRoute().mode == NavigationRoute.Mode.LIVE)
            descriptionText += " 导航上报路况，未实车验收。";
        NavigationGuidance guidance = navigationGuidance();
        if (guidance.visible(SystemClock.uptimeMillis()))
            descriptionText += " 导航上报前方 " + guidance.distanceMeters + " 米，" + guidance.label() + "，未实车验收。";
        if (!descriptionText.contentEquals(getContentDescription() == null ? "" : getContentDescription()))
            setContentDescription(descriptionText);
    }

    int trafficButtonText() {
        switch (trafficCountdown().mode) {
            case DEMO: return R.string.traffic_hide;
            case HIDDEN: return R.string.traffic_show;
            default: return R.string.traffic_demo;
        }
    }

    void setMedia(MediaFrame frame) {
        media = frame;
        scene.setMedia(frame, elapsed());
        invalidate();
    }

    public void setPlaying(boolean enabled) {
        if (playing == enabled) return;
        held = elapsed();
        base = SystemClock.uptimeMillis();
        playing = enabled;
        invalidate();
    }

    public void setActive(boolean enabled) {
        if (active == enabled) return;
        // Backgrounding must not advance the demo even if Play remains selected.
        if (!enabled && playing) held = elapsed();
        base = SystemClock.uptimeMillis();
        active = enabled;
        invalidate();
    }

    public void setLyrics(boolean enabled) {
        scene.setLyrics(enabled, elapsed());
        invalidate();
    }

    public void replay() {
        held = 0;
        base = SystemClock.uptimeMillis();
        scene.restart();
        invalidate();
    }

    void copyStateFrom(StudyView source, boolean alignClock) {
        if (alignClock) {
            held = source.elapsed();
            base = SystemClock.uptimeMillis();
            playing = source.playing;
        } else {
            setPlaying(source.isPlaying());
        }
        if (isLyrics() != source.isLyrics()) setLyrics(source.isLyrics());
        if (trafficCountdown() != source.trafficCountdown()) setTrafficCountdown(source.trafficCountdown());
        if (navigationRoute() != source.navigationRoute()) setNavigationRoute(source.navigationRoute());
        if (navigationGuidance() != source.navigationGuidance()) setNavigationGuidance(source.navigationGuidance());
        setNavigationCardPlacement(source.navigationCardPlacement());
        if (fuelConsumption() != source.fuelConsumption()) setFuelConsumption(source.fuelConsumption());
        setWeather(source.weather());
        setMedia(source.mediaFrame());
    }

    /**
     * Largest 8:3 canvas centred inside the window: x, y, width, height.
     *
     * <p>Returns exactly the window when it already is 8:3, so the verified 1920x720 panel renders
     * byte-identically to before this method existed.
     */
    static int[] designBox(int width, int height) {
        long boxHeight = Math.min((long) height, (long) width * 3 / 8);
        long boxWidth = boxHeight * 8 / 3;
        if (boxWidth <= 0 || boxHeight <= 0) return new int[] {0, 0, Math.max(1, width), Math.max(1, height)};
        return new int[] {(int) ((width - boxWidth) / 2), (int) ((height - boxHeight) / 2),
                (int) boxWidth, (int) boxHeight};
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth(), height = getHeight();
        if (opaqueFill && width > 0 && height > 0) {
            // The window now spans the whole display, so the fill has to reach its edges before the
            // theme draws: a strip of the manufacturer's cluster survived above the clock when the
            // window started at y=40. The theme keeps its 8:3 design canvas centred inside the
            // window, which is a no-op on a 1920x720 panel and black margins on anything wider.
            canvas.drawColor(ParkedProjectionOutput.BACKDROP);
            // Prefer the fixed, vehicle-tuned canvas; designBox is only a fallback for callers that
            // did not supply one. Centring a 720-high design on a taller screen moved every gauge
            // down by (screenHeight-720)/2 — the 2026-12-14 "position shifted down" report.
            int[] box = contentBox != null ? contentBox : designBox(width, height);
            canvas.save();
            canvas.translate(box[0], box[1]);
            scene.draw(canvas, box[2], box[3], elapsed());
            canvas.restore();
        } else {
            scene.draw(canvas, width, height, elapsed());
        }
        updateDescription();
        if (active && playing) postInvalidateOnAnimation();
        else if (active && (scene.isParkedPreview() || trafficCountdown().mode == TrafficLightCountdown.Mode.DEMO
                || trafficCountdown().mode == TrafficLightCountdown.Mode.LIVE
                || navigationGuidance().visible(SystemClock.uptimeMillis())))
            postInvalidateDelayed(100);
        else if (active && fuelConsumption().hasReadings()) postInvalidateDelayed(1000);
    }

    public void dispose() {
        active = false;
        scene.dispose();
    }
}
