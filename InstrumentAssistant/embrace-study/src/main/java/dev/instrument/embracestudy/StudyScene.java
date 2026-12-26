package dev.instrument.embracestudy;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import dev.instrument.recovered.CoverPixels;
import dev.instrument.recovered.CoverPalette;
import dev.instrument.recovered.EmbraceCenter;
import dev.instrument.recovered.EmbraceGeometry;
import dev.instrument.recovered.EmbracePainter;

/** Demo or public player metadata rendering; no network or vehicle interface. */
public final class StudyScene {
    static final long ENTRANCE_MILLIS = 2600;
    private static final String[] LINES = {
        "环抱主题离线演示",
        "歌曲封面化作仪表背景",
        "双侧弧形仪表环抱音乐",
        "五行文字跟随演示时钟",
        "当前未接入车辆信号",
        "请勿作为行车仪表使用"
    };
    /** Six demo lines at five seconds each; the offline lyric clock loops inside this window. */
    static final long DEMO_DURATION_MILLIS = LINES.length * 5000L;
    /**
     * 30407 guidance is pushed far less often than its five-second visibility window. Hold the
     * last source-reported junction for one complete approach so sparse/expired guidance does not
     * repeatedly blank the text. A new 30407 replaces it and an explicit navigation-end clears it.
     */
    static final long JUNCTION_HOLD_MS = 30_000L;
    private final EmbracePainter painter = new EmbracePainter();
    private final CoverPalette palette = new CoverPalette();
    private final Bitmap demoCover;
    private Bitmap cover, background, previousBackground, sourceCover;
    private long artworkChanged;
    private MediaFrame media;
    private TimedLyrics timedLyrics = new TimedLyrics("");
    private static final String DEMO_TITLE = "环抱主题 / 离线演示";
    private static final String DEMO_ARTIST = "本地演示 / 已授权封面素材";
    private String songTitle = DEMO_TITLE;
    private String songArtist = DEMO_ARTIST;
    private final List<RetiredBitmap> retired = new ArrayList<>();
    private int lyricIndex;
    private int liveLyricRevision;
    private static final class RetiredBitmap {
        final Bitmap bitmap;
        final long until;
        RetiredBitmap(Bitmap bitmap, long until) { this.bitmap = bitmap; this.until = until; }
    }
    private final EmbraceGeometry geometry = EmbraceGeometry.INSET;
    private EmbraceCenter center;
    private boolean lyrics;
    private long lastTime = -1;
    private float renderScale = 1;
    private final PlaybackBar playbackBar = new PlaybackBar();
    private final MusicSpectrum musicSpectrum = new MusicSpectrum();
    private final AdjacentCovers adjacentCovers = new AdjacentCovers();
    /** Cold-white light ray blooming just above the cover plate; hidden in lyrics mode. */
    private final CoverLightRay coverLightRay = new CoverLightRay();
    /** Flat blue/red chamfered frame around the centre cover stage; hidden in lyrics mode. */
    private final SportFrameAccent sportFrameAccent = new SportFrameAccent();
    /** Small local copies of covers already seen, used only for the previous-song card. */
    private final java.util.ArrayDeque<HistoryCover> coverHistory = new java.util.ArrayDeque<>();
    private static final int COVER_HISTORY_LIMIT = 6;
    /** An outgoing song's small cover plus the title it was played under. */
    private static final class HistoryCover {
        final Bitmap bitmap;
        final String title;
        HistoryCover(Bitmap bitmap, String title) {
            this.bitmap = bitmap;
            this.title = title == null ? "" : title;
        }
    }
    /** Test seam: a supplied 16-band FFT frame replaces the live output-mix capture. */
    private float[] spectrumBands;
    private final TrafficLightBadge trafficBadge;
    private TrafficLightCountdown traffic = TrafficLightCountdown.waiting();
    private final NavigationCapsulePainter navigationCapsule = new NavigationCapsulePainter();
    private NavigationRoute navigation = NavigationRoute.noData();
    private NavigationGuidance guidance = NavigationGuidance.waiting();
    /**
     * Last source-reported junction snapshot. 30407 can be much sparser than the 80194 light
     * stream, so it is kept for {@link #JUNCTION_HOLD_MS} even if the light expires first; no fresh
     * distance or road name is invented during the hold.
     */
    private NavigationGuidance lastJunction = NavigationGuidance.waiting();
    private final NavigationGuidancePainter guidancePainter = new NavigationGuidancePainter();
    private final NavigationHudPainter navigationHud = new NavigationHudPainter();
    private NavigationCardPlacement navigationCardPlacement = NavigationCardPlacement.DEFAULT;
    private final FuelConsumptionPainter fuelPainter = new FuelConsumptionPainter();
    private FuelConsumption fuel = FuelConsumption.noData();
    /** Top-corner date (solar + lunar + festival) and weather stamp for the parked cluster. */
    private final StatusStampPainter statusStamp = new StatusStampPainter();
    private WeatherReport weather = WeatherReport.NONE;
    /** Test seams: fixed wall clock / zone so calendar stamps render deterministically. */
    private long wallClockOverride = Long.MIN_VALUE;
    private TimeZone clockZoneOverride;
    private long positionMillis;
    private long durationMillis = DEMO_DURATION_MILLIS;
    private boolean parkedPreview;
    /** When set, the parked preview paints an opaque black field instead of clearing to alpha 0. */
    private boolean opaqueFill;

    void setOpaqueFill(boolean enabled) { opaqueFill = enabled; }
    boolean isOpaqueFill() { return opaqueFill; }
    private boolean parkedFit;
    /** Content-only inset (0.3..1); 1 = unchanged verified full-width theme. */
    private float parkedContentInset = 1f;
    /** Parked shell layout: the stock cluster may still draw its own rings under our window. */
    static final int GAUGE_CLASSIC = 0;
    /** Centre-band layout: no scale, no readouts, artwork limited to the middle band. */
    static final int GAUGE_EDGE = 1;
    static final int GAUGE_OFF = 2;
    /** Scale pushed outside the factory readouts, labels pointing inward. */
    static final int GAUGE_OUTSIDE = 3;
    /** Horizontal extent of the parked artwork band in 1920-space (keeps both factory readouts clear). */
    static final float BAND_LEFT = 440f;
    static final float BAND_RIGHT = 1480f;
    /**
     * Compact traffic-light capsule position on the parked cluster. Reference shot 5177 puts a
     * translucent capsule (turn arrow + countdown) with its direction label below, immediately to
     * the right of the speed number, not a 430x90 banner hugging the far-left bezel. The speed
     * readout sits at OUTSIDE.leftNumberX (~440) with its baseline near y=280; x=470 clears the
     * "0" glyph. The driver asked to lift the whole group by one capsule height so the junction
     * text and the lights do not crowd the number row: y=188 (was 252), i.e. 64px higher.
     * Driver request 2026-12-25: shift the capsule another 20 px left (470 -> 450) so it sits
     * closer to the scale column; widest row still ends at 734 well before the centre stage 790,
     * and the OUTSIDE gauge leaves the numeric speed readout to the factory cluster.
     * v0.6.175: pinned to these values again - the navigation position control must never move
     * the capsule (driver report 2026-12-25).
     */
    static final int CLUSTER_LIGHT_LEFT = 450;
    static final int CLUSTER_LIGHT_TOP = 188;
    private int parkedGaugeMode = GAUGE_EDGE;
    private EmbraceGeometry parkedGeometryOverride;
    private final ParkedBackdrop backdrop = new ParkedBackdrop();
    private final EmbracePainter.CenterLayer fittedCenter = new EmbracePainter.CenterLayer() {
        @Override public boolean isLyrics() { return center.isLyrics(); }
        @Override public float backgroundAlpha(long now) { return 0; }
        @Override public void draw(Canvas canvas, long now, float entrance) {
            center.draw(canvas, now, entrance);
        }
    };
    private final Paint missing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private VehicleReferenceFrame vehicle = VehicleReferenceFrame.empty();
    void setVehicleReference(VehicleReferenceFrame frame) {
        vehicle = frame == null ? VehicleReferenceFrame.empty() : frame;
    }
    VehicleReferenceFrame vehicleReference() { return vehicle; }

    void setParkedPreview(boolean enabled) { parkedPreview = enabled; }
    boolean isParkedPreview() { return parkedPreview; }
    void setParkedFit(boolean enabled) { parkedFit = enabled; }
    boolean isParkedFit() { return parkedPreview && parkedFit; }
    void setParkedContentInset(float inset) { parkedContentInset = inset; }
    float parkedContentInset() { return parkedContentInset; }
    /**
     * {@link #GAUGE_EDGE} flattens the reconstructed arc against the bezel and suppresses the
     * numeric readouts, because the vehicle's own cluster is still visible in the parked window
     * and used to be covered by a second copy of the speed/rpm numbers.
     */
    void setParkedGaugeMode(int mode) {
        parkedGaugeMode = mode == GAUGE_CLASSIC ? GAUGE_CLASSIC
                : mode == GAUGE_OFF ? GAUGE_OFF
                : mode == GAUGE_OUTSIDE ? GAUGE_OUTSIDE : GAUGE_EDGE;
    }
    int parkedGaugeMode() { return parkedGaugeMode; }
    /** False while parked in the band/off layouts: the stock cluster already shows the numbers. */
    boolean parkedNumbersVisible() { return !parkedPreview || parkedGaugeMode == GAUGE_CLASSIC; }
    /** The band layout deliberately paints no scale: the factory ring is already there. */
    boolean parkedGaugeArcVisible() {
        return !parkedPreview || parkedGaugeMode == GAUGE_CLASSIC || parkedGaugeMode == GAUGE_OUTSIDE;
    }
    /** Shell geometry actually used for arcs and readouts in the current display. */
    EmbraceGeometry shellGeometry() {
        if (!parkedPreview || parkedGaugeMode == GAUGE_CLASSIC) return EmbraceGeometry.INSET;
        if (parkedGaugeMode == GAUGE_OUTSIDE && parkedGeometryOverride != null)
            return parkedGeometryOverride;
        return parkedGaugeMode == GAUGE_OUTSIDE ? EmbraceGeometry.OUTSIDE : EmbraceGeometry.INSET;
    }
    /**
     * Live scale tuning set by the parked page while the user drags the scale into place on the
     * real cluster. Kept out of the shipped defaults until the value is confirmed on the car.
     */
    void setParkedGeometryOverride(EmbraceGeometry geometry) { parkedGeometryOverride = geometry; }
    EmbraceGeometry parkedGeometryOverride() { return parkedGeometryOverride; }
    /** Artwork band width; the classic layout keeps the full-frame atmosphere. */
    float artworkBandLeft() { return parkedPreview && parkedGaugeMode != GAUGE_CLASSIC ? BAND_LEFT : 0f; }
    float artworkBandRight() { return parkedPreview && parkedGaugeMode != GAUGE_CLASSIC ? BAND_RIGHT : 1920f; }

    public StudyScene(AssetManager assets) throws IOException {
        painter.setDualSportAccent(true);
        painter.setMClusterTicks(true);
        trafficBadge = new TrafficLightBadge(assets);
        guidancePainter.setReferenceTypeface(loadGuideTypeface(assets));
        try (InputStream input = assets.open("demo-cover.jpg")) {
            demoCover = BitmapFactory.decodeStream(input);
        }
        if (demoCover == null) throw new IOException("Demo artwork could not be decoded");
        cover = demoCover;
        background = backgroundFor(cover);
        resetCenter(0);
    }

    private static final int BACKDROP_W = 256, BACKDROP_H = 128;

    /** The reference app's bundled source-han sans for the two-line junction snapshot. */
    private static Typeface loadGuideTypeface(AssetManager assets) {
        try {
            return Typeface.createFromAsset(assets, "guide-medium.otf");
        } catch (Exception ignored) {
            return null;
        }
    }

    private Bitmap backgroundFor(Bitmap artwork) {
        if (artwork == null) { palette.setTarget(0, 0); return null; }
        // Palette stays on the legacy 64x64 grid so cover colour extraction is unchanged.
        Bitmap paletteThumb = Bitmap.createScaledBitmap(artwork, 64, 64, true);
        int[] palettePixels = new int[4096];
        paletteThumb.getPixels(palettePixels, 0, 64, 0, 0, 64, 64);
        float[] tint = CoverPalette.fromPixels(palettePixels);
        palette.setTarget(tint[0], tint[1]);
        if (paletteThumb != artwork) paletteThumb.recycle();
        // Blur on a larger grid: a 64x64 backdrop stretched to the cluster shows a visible
        // pixel grid; 256x128 with a radius-scaled blur keeps the same softness without mosaic.
        Bitmap scaled = Bitmap.createScaledBitmap(artwork, BACKDROP_W, BACKDROP_H, true);
        int[] pixels = new int[BACKDROP_W * BACKDROP_H];
        scaled.getPixels(pixels, 0, BACKDROP_W, 0, 0, BACKDROP_W, BACKDROP_H);
        Bitmap result = Bitmap.createBitmap(CoverPixels.blurredBackground(pixels, BACKDROP_W, BACKDROP_H),
                BACKDROP_W, BACKDROP_H, Bitmap.Config.ARGB_8888);
        if (scaled != artwork) scaled.recycle();
        return result;
    }

    /** Injects a 16-band FFT frame for deterministic rendering tests. */
    void setSpectrumBands(float[] bands) { spectrumBands = bands; }

    void setMedia(MediaFrame frame, long now) {
        if (frame == null && media == null) return;
        boolean firstParkedFrame = parkedPreview && media == null;
        boolean songChanged = frame == null || media == null || !frame.id.equals(media.id)
                || !frame.title.equals(media.title) || !frame.artist.equals(media.artist);
        boolean lyricsChanged = songChanged || !frame.lrc.equals(media.lrc);
        boolean artworkChanged = songChanged || !sameArtwork(frame.cover, sourceCover);
        String outgoingTitle = media == null ? "" : media.title;
        media = frame;
        songTitle = frame == null ? DEMO_TITLE : frame.title;
        songArtist = frame == null ? DEMO_ARTIST : frame.artist;
        if (lyricsChanged) {
            timedLyrics = new TimedLyrics(frame == null ? "" : frame.lrc);
            liveLyricRevision++;
        }
        if (songChanged) {
            center.setSong(songTitle, songArtist, now);
            center.setLyrics(new String[5], 0, Integer.MIN_VALUE, now);
        }
        // NetEase publishes current-line lyrics with new metadata parcels. Do not
        // regenerate artwork or restart its transition on every lyric callback.
        if (songChanged) rememberPreviousCover(now, outgoingTitle);
        updateAdjacentCovers(frame, now);
        if (!artworkChanged) return;
        sourceCover = frame == null ? null : frame.cover;
        Bitmap next = demoCover;
        if (frame != null) {
            next = null;
            if (frame.cover != null && !frame.cover.isRecycled()) {
                float ratio = Math.min(1, 512f / Math.max(frame.cover.getWidth(), frame.cover.getHeight()));
                Bitmap scaled = Bitmap.createScaledBitmap(frame.cover,
                        Math.max(1, Math.round(frame.cover.getWidth() * ratio)),
                        Math.max(1, Math.round(frame.cover.getHeight() * ratio)), true);
                next = scaled.copy(Bitmap.Config.ARGB_8888, false);
                if (scaled != frame.cover) scaled.recycle();
            }
        }
        Bitmap nextBackground = backgroundFor(next);
        retire(cover == demoCover ? null : cover, now + 1000);
        retire(previousBackground, now + 1000);
        previousBackground = background;
        cover = next;
        background = nextBackground;
        this.artworkChanged = now;
        if (parkedPreview) {
            int tint = 0xffe6e6e6;
            if (next != null) {
                int[] pixels = new int[4096];
                Bitmap thumbnail = Bitmap.createScaledBitmap(next, 64, 64, true);
                thumbnail.getPixels(pixels, 0, 64, 0, 0, 64, 64);
                float[] colors = CoverPalette.fromPixels(pixels);
                tint = CoverPalette.accent(colors[0], colors[1]);
                if (thumbnail != next) thumbnail.recycle();
            }
            backdrop.update(background, tint, now);
        }
        center.setCover(cover, now);
        // Never crossfade the offline demo artwork onto a physical parked preview.
        if (firstParkedFrame) {
            clearRetired();
            resetCenter(now);
        }
    }

    /** Keeps a small copy of the outgoing cover for the "previous song" card. */
    private void rememberPreviousCover(long now, String title) {
        if (cover == null || cover == demoCover || cover.isRecycled()) return;
        Bitmap copy = Bitmap.createScaledBitmap(cover, 160, 160, true);
        if (copy.isRecycled()) return;
        coverHistory.addLast(new HistoryCover(copy, title));
        while (coverHistory.size() > COVER_HISTORY_LIMIT) {
            HistoryCover old = coverHistory.removeFirst();
            if (old != null && old.bitmap != null && !old.bitmap.isRecycled()) old.bitmap.recycle();
        }
    }

    /**
     * Queue artwork wins; a player without a queue can still show the cover it played last. The
     * next card is only drawn from a real queue item - no invented or duplicated artwork.
     */
    private void updateAdjacentCovers(MediaFrame frame, long now) {
        List<Bitmap> previousArt = frame == null ? java.util.Collections.emptyList() : frame.previousCovers;
        List<String> previousTitles = frame == null ? java.util.Collections.emptyList() : frame.previousTitles;
        List<Bitmap> nextArt = frame == null ? java.util.Collections.emptyList() : frame.nextCovers;
        List<String> nextTitles = frame == null ? java.util.Collections.emptyList() : frame.nextTitles;
        // Song identities shown on the left, used only to avoid mirroring the same track on the
        // right; the visible labels of the history cards stay blank.
        List<String> previousSongs = previousTitles;
        // A player that stops publishing a queue must not leave stale local covers on screen, but
        // the covers it already played are still truthful "previous" candidates. Fill the near
        // previous slots from that history (most recent first) only when no queue was reported.
        boolean hasCurrentArt = frame != null && frame.cover != null && !frame.cover.isRecycled();
        // v0.6.166: NetEase / QQ Music only show previous/next cards for covers they publish as
        // queue neighbours. When they report no queue the strip stays empty instead of showing a
        // lone history card; players with working side covers keep the history fallback.
        boolean queueOnly = frame != null && AdjacentCovers.queueOnlySideCovers(frame.sourcePackage);
        if (previousArt.isEmpty() && hasCurrentArt && !coverHistory.isEmpty() && !queueOnly) {
            List<Bitmap> fallback = new ArrayList<>();
            List<String> labels = new ArrayList<>();
            List<String> songs = new ArrayList<>();
            java.util.Iterator<HistoryCover> it = coverHistory.descendingIterator();
            while (it.hasNext() && fallback.size() < 3) {
                HistoryCover seen = it.next();
                if (seen.bitmap != null && !seen.bitmap.isRecycled()) {
                    fallback.add(seen.bitmap);
                    labels.add("");
                    songs.add(seen.title);
                }
            }
            previousArt = fallback;
            previousTitles = labels;
            previousSongs = songs;
        }
        // Never mirror the left card on the right: a two-track loop (or a library wrap) can
        // propose the very song the previous side already shows. Same title = same song; artwork
        // alone is compared only when one side has no title (two album tracks can share a cover).
        if (!nextArt.isEmpty() && !previousArt.isEmpty()) {
            List<Bitmap> filteredArt = new ArrayList<>();
            List<String> filteredTitles = new ArrayList<>();
            for (int i = 0; i < nextArt.size(); i++) {
                Bitmap candidate = nextArt.get(i);
                if (candidate == null || candidate.isRecycled()) continue;
                String title = i < nextTitles.size() ? nextTitles.get(i) : "";
                boolean repeat = false;
                for (int j = 0; j < previousArt.size(); j++) {
                    String shownTitle = j < previousSongs.size() ? previousSongs.get(j) : "";
                    if (sameSongTitle(title, shownTitle)) { repeat = true; break; }
                    if ((title.isEmpty() || shownTitle.isEmpty())
                            && sameArtwork(previousArt.get(j), candidate)) {
                        repeat = true;
                        break;
                    }
                }
                if (repeat) continue;
                filteredArt.add(candidate);
                filteredTitles.add(title);
            }
            nextArt = filteredArt;
            nextTitles = filteredTitles;
        }
        adjacentCovers.setCovers(previousArt, previousTitles, nextArt, nextTitles, now);
    }

    /** Same song title after bracket/punctuation normalisation; empty titles never match. */
    static boolean sameSongTitle(String left, String right) {
        String a = LocalLyrics.norm(LocalLyrics.simplify(left));
        String b = LocalLyrics.norm(LocalLyrics.simplify(right));
        return !a.isEmpty() && a.equals(b);
    }

    private static boolean sameArtwork(Bitmap first, Bitmap second) {
        if (first == second) return true;
        if (first == null || second == null || first.isRecycled() || second.isRecycled()) return false;
        return first.getWidth() == second.getWidth() && first.getHeight() == second.getHeight()
                && first.sameAs(second);
    }

    private void retire(Bitmap bitmap, long until) {
        if (bitmap != null) retired.add(new RetiredBitmap(bitmap, until));
    }

    private void collect(long now) {
        if (previousBackground != null && now - artworkChanged >= 900) {
            retire(previousBackground, now);
            previousBackground = null;
        }
        retired.removeIf(item -> {
            if (now < item.until) return false;
            item.bitmap.recycle();
            return true;
        });
    }

    public void setLyrics(boolean enabled) {
        setLyrics(enabled, Math.max(0, lastTime));
    }

    public void setLyrics(boolean enabled, long now) {
        lyrics = enabled;
        center.transitionLyrics(enabled, now, entranceProgress(now), renderScale);
    }

    public boolean isLyrics() { return lyrics; }

    /** True when the centre is actually painting the lyric stage (requested mode, not data). */
    public boolean isLyricsVisible() { return center != null && center.isLyrics(); }

    /**
     * Last-resort single row for a lyric payload that is not ordinary timed LRC: a player's
     * current-line string, or a format whose timestamps the timed parser did not recognise.
     * Bracket tags are stripped and whitespace collapsed so lines like "[00:00.00]" or "[00:00.00]你好"
     * give either an empty string (placeholder mode) or clean readable text instead of raw tags.
     */
    static String plainLyricLine(String raw) {
        if (raw == null) return "";
        String text = raw.replaceAll("\\[[^\\]]*\\]", " ")
                .replaceAll("[\\s\\u3000]+", " ").trim();
        return text.length() <= 256 ? text : text.substring(0, 256);
    }

    public boolean isInset() { return geometry == EmbraceGeometry.INSET; }
    TrafficLightCountdown trafficCountdown() { return traffic; }
    void setTrafficCountdown(TrafficLightCountdown countdown) { traffic = countdown; }
    NavigationRoute navigationRoute() { return navigation; }
    void setNavigationRoute(NavigationRoute route) { navigation = route; }
    NavigationGuidance navigationGuidance() { return guidance; }
    NavigationGuidance heldJunction() { return lastJunction; }
    NavigationCardPlacement navigationCardPlacement() { return navigationCardPlacement; }
    /** Age of the held 30407 snapshot, bounded to {@link #JUNCTION_HOLD_MS} for display. */
    long junctionAgeMs(long now) {
        return lastJunction.receivedAt < 0 || now < lastJunction.receivedAt
                ? Long.MAX_VALUE : now - lastJunction.receivedAt;
    }
    boolean junctionHoldActive(long now) {
        return lastJunction.receivedAt >= 0 && junctionAgeMs(now) < JUNCTION_HOLD_MS;
    }
    boolean isJunctionVisible(long now) {
        return guidance.visible(now) || junctionHoldActive(now);
    }
    int[] junctionDirections(long now) {
        return NavigationGuidancePainter.junctionDirections(traffic);
    }
    void setNavigationCardPlacement(NavigationCardPlacement position) {
        navigationCardPlacement = position == null ? NavigationCardPlacement.DEFAULT : position;
    }
    /**
     * v0.6.172 mapped the stored navigation-card position onto the parked navigation block.
     * v0.6.175: the driver reported the traffic-light capsule itself had moved, so the capsule is
     * pinned again to its confirmed anchor ({@link #CLUSTER_LIGHT_LEFT} / {@link #CLUSTER_LIGHT_TOP},
     * x=450 / y=188) and only the turn-guidance text follows the saved position. With the default
     * reading (698/250) the text still sits directly above the capsule. Bounds only stop clipping;
     * they are not an OEM warning-safe rectangle.
     */
    static final int NAV_BLOCK_MARGIN = 24;
    /** Ascent headroom of the two junction lines printed 48 px above the capsule. */
    static final int NAV_TEXT_HEADROOM = 88;

    static int navigationBlockLeft(NavigationCardPlacement position) {
        NavigationCardPlacement p = position == null ? NavigationCardPlacement.DEFAULT : position;
        int left = CLUSTER_LIGHT_LEFT + p.x - NavigationCardPlacement.DEFAULT.x;
        return Math.max(NAV_BLOCK_MARGIN,
                Math.min(1920 - NAV_BLOCK_MARGIN - TrafficLightBadge.MAX_ROW_RIGHT, left));
    }

    static int navigationBlockTop(NavigationCardPlacement position) {
        NavigationCardPlacement p = position == null ? NavigationCardPlacement.DEFAULT : position;
        int top = CLUSTER_LIGHT_TOP + p.y - NavigationCardPlacement.DEFAULT.y;
        return Math.max(NAV_BLOCK_MARGIN + NAV_TEXT_HEADROOM,
                Math.min(720 - NAV_BLOCK_MARGIN - TrafficLightBadge.COMPACT_H, top));
    }
    void setNavigationGuidance(NavigationGuidance value) {
        guidance = value == null ? NavigationGuidance.waiting() : value;
        if (guidance.receivedAt >= 0 && guidance.distanceMeters >= 0) {
            // Only a message that actually decoded can become the held junction snapshot.
            lastJunction = guidance;
        } else if (guidance.receivedAt < 0 && guidance.distanceMeters < 0
                && guidance.nextRoad.isEmpty()) {
            // Explicit navigation-end / invalid update: never keep a stale junction indefinitely.
            lastJunction = NavigationGuidance.waiting();
        }
    }
    FuelConsumption fuelConsumption() { return fuel; }
    void setFuelConsumption(FuelConsumption snapshot) {
        fuel = snapshot == null ? FuelConsumption.noData() : snapshot;
    }
    void setWeather(WeatherReport report) {
        weather = report == null ? WeatherReport.NONE : report;
    }
    WeatherReport weather() { return weather; }
    /** Test seam: fix the calendar stamp's wall-clock time instead of reading the system clock. */
    void setWallClockForTest(long epochMillis) { wallClockOverride = epochMillis; }
    void setClockZoneForTest(TimeZone zone) { clockZoneOverride = zone; }

    public void restart() {
        lastTime = -1;
        palette.reset();
        resetCenter(0);
        clearRetired();
    }

    private void clearRetired() {
        if (previousBackground != null) { previousBackground.recycle(); previousBackground = null; }
        for (RetiredBitmap item : retired) item.bitmap.recycle();
        retired.clear();
    }

    private void resetCenter(long now) {
        if (center != null) center.dispose();
        center = new EmbraceCenter(geometry);
        center.setSong(songTitle, songArtist, now);
        center.setCover(cover, now);
        center.setLyricsRequested(lyrics);
    }

    public void draw(Canvas canvas, int width, int height, long elapsedMillis) {
        if (width <= 0 || height <= 0) return;
        long now = Math.max(0, elapsedMillis);
        if (now < lastTime) {
            palette.reset();
            resetCenter(now);
            clearRetired();
        }
        lastTime = now;
        palette.advance(now);
        collect(now);
        String[] window;
        float lyricProgress;
        if (media != null) {
            long position = media.positionAt(SystemClock.elapsedRealtime());
            positionMillis = position;
            durationMillis = media.duration;
            lyricIndex = timedLyrics.index(position);
            window = timedLyrics.window(lyricIndex);
            lyricProgress = timedLyrics.progress(lyricIndex, position, media.duration);
            if (timedLyrics.isEmpty() && !media.lrc.trim().isEmpty()) {
                String fallback = plainLyricLine(media.lrc);
                if (!fallback.isEmpty()) {
                    window[2] = fallback;
                    lyricIndex = liveLyricRevision;
                    // A live current-line field has no per-word timing.
                    lyricProgress = 0;
                }
            }
        } else {
            positionMillis = now % DEMO_DURATION_MILLIS;
            durationMillis = DEMO_DURATION_MILLIS;
            lyricIndex = (int) ((now / 5000) % LINES.length);
            window = new String[5];
            for (int row = 0; row < 5; row++) {
                int line = lyricIndex + row - 2;
                window[row] = line >= 0 && line < LINES.length ? LINES[line] : null;
            }
            lyricProgress = (now % 5000) / 5000f;
        }
        center.setLyrics(window, lyricProgress, lyricIndex, now);
        boolean fitted = isParkedFit();
        ThemeViewport viewport = ThemeViewport.of(width, height, fitted, parkedContentInset);
        renderScale = viewport.scale;
        // The parked window sits on top of a cluster that keeps drawing its own rings; only the
        // classic mode re-adds our copy of them, and the edge mode keeps the arc but drops the
        // duplicated speed/rpm numbers entirely.
        boolean parkedGauges = !parkedGaugeArcVisible();
        boolean parkedNumbers = parkedNumbersVisible();
        painter.setGaugesVisible(!parkedGauges);
        painter.setBackgroundBand(artworkBandLeft(), artworkBandRight());
        EmbraceGeometry shell = shellGeometry();
        int save = canvas.save();
        try {
            // Parked preview used to clear the whole canvas to transparent so the running map could
            // act as the backdrop. That clear is what made every "black background" attempt vanish:
            // the fill was painted and then wiped a few lines later. With an opaque backdrop the
            // scene paints black instead, which is what actually hides the map on the cluster.
            if (parkedPreview && !opaqueFill) canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
            else canvas.drawColor(0xff000000);
            canvas.translate(viewport.x, viewport.y);
            canvas.scale(viewport.scale, viewport.scale);
            if (fitted) backdrop.draw(canvas, now, EmbraceGeometry.reveal(entranceProgress(now), 0, .25f));
            long vehicleNow = SystemClock.elapsedRealtime();
            boolean speedAvailable = !parkedPreview || vehicle.hasSpeed(vehicleNow);
            boolean rpmAvailable = !parkedPreview || vehicle.hasRpm(vehicleNow);
            painter.drawStudyFrame(canvas, 1920, now, entranceProgress(now),
                    shell, parkedPreview ? speedAvailable ? vehicle.speed.value : 0 : 96,
                    parkedPreview ? rpmAvailable ? vehicle.rpm.value : 0 : 3400,
                    palette.accent(), parkedNumbers, fitted ? null : background, fitted ? null : previousBackground,
                    EmbraceGeometry.clamp((now - artworkChanged) / 900f, 1),
                    fitted ? fittedCenter : center, false, true,
                    speedAvailable, rpmAvailable, parkedPreview);
            sportFrameAccent.draw(canvas,
                    EmbraceGeometry.reveal(entranceProgress(now), .3f, .3f),
                    EmbraceCenter.stageTop(), EmbraceCenter.stageBottom(), isLyricsVisible());
            // Classic owns both anchor columns. The outside-scale layout leaves the speed readout
            // to the factory cluster, but it still needs an explicit rpm placeholder: with no live
            // vehicle signal drawNumbers is skipped entirely and the tachometer looked absent.
            if (parkedPreview && (parkedGaugeMode == GAUGE_CLASSIC
                    || parkedGaugeMode == GAUGE_OUTSIDE)) {
                EmbraceGeometry readout = shell;
                missing.setColor(0xffc3c8cc);
                missing.setTextAlign(Paint.Align.CENTER);
                missing.setTextSize(72);
                if (parkedGaugeMode == GAUGE_CLASSIC && !speedAvailable) {
                    canvas.drawText("--", readout.leftNumberX, readout.leftNumberY + 22, missing);
                }
                if (!rpmAvailable) {
                    canvas.drawText("--", readout.rightNumberX, readout.rightNumberY + 22, missing);
                }
                missing.setTextSize(24);
                if (parkedGaugeMode == GAUGE_CLASSIC) {
                    canvas.drawText(speedAvailable ? "参考车速 · 未校准" : "车速未连接",
                            readout.leftNumberX, readout.leftNumberY + 96, missing);
                    canvas.drawText(rpmAvailable ? "参考转速 · 未校准" : "转速未连接",
                            readout.rightNumberX, readout.rightNumberY + 96, missing);
                } else if (!rpmAvailable) {
                    canvas.drawText("转速未连接", readout.rightNumberX, readout.rightNumberY + 96, missing);
                }
            }
            // Cold-white light ray above the cover: lights up on entrance and on every artwork
            // change, sharing the adjacent-cover reveal and disappearing in lyrics mode.
            coverLightRay.draw(canvas, now,
                    EmbraceGeometry.reveal(entranceProgress(now), .45f, .25f), !lyrics,
                    artworkChanged);
            // Queue-reported previous/next artwork sits beside the cover plate; lyrics mode keeps
            // the centre block clean, so the side strip disappears together with the spectrum.
            adjacentCovers.draw(canvas, now,
                    EmbraceGeometry.reveal(entranceProgress(now), .45f, .25f), !lyrics);
            playbackBar.draw(canvas, positionMillis, durationMillis,
                    palette.accent(), EmbraceGeometry.reveal(entranceProgress(now), .35f, .3f));
            // QQ-music-style spaced sliver equaliser in the gap under the cover stage. Cover mode
            // only: lyrics keep the clean five-row block. Each sliver's height comes from its own
            // FFT band (or an injected test frame) and its crest ends in a soft round cap; with no
            // capture the row lies low, never self-animating.
            if (!lyrics) {
                boolean playing = media == null || media.playing;
                float bandReveal = EmbraceGeometry.reveal(entranceProgress(now), .35f, .3f);
                musicSpectrum.draw(canvas, now, playing, bandReveal, spectrumBands);
            }
            float navigationReveal = EmbraceGeometry.reveal(entranceProgress(now), .35f, .3f);
            if (parkedPreview) {
                // On the physical cluster there is no frosted card: the junction snapshot is plain
                // text directly above the traffic-light capsule (driver request 2026-12-15,
                // "text only, no frame"). 30407 arrives far less often than 80194 and its own
                // visibility is only five seconds, so the last decoded junction is held for a full
                // approach even if the light expires first. No new distance or road is invented.
                long navNow = SystemClock.uptimeMillis();
                boolean freshGuide = guidance.visible(navNow);
                boolean heldJunction = !freshGuide && junctionHoldActive(navNow);
                NavigationGuidance shown = freshGuide ? guidance
                        : heldJunction ? lastJunction : null;
                int[] directions = shown == null ? null : junctionDirections(navNow);
                int navigationLeft = navigationBlockLeft(navigationCardPlacement);
                int navigationTop = navigationBlockTop(navigationCardPlacement);
                guidancePainter.drawTextOnly(canvas, shown, navNow, navigationReveal,
                        navigationLeft, navigationTop - 48, heldJunction, directions);
                // v0.6.175: the capsule stays hard-pinned at the confirmed 450/188 anchor; the
                // navigation position control moves the turn text only (driver report 2026-12-25).
                trafficBadge.drawCompact(canvas, traffic, guidance,
                        navNow, navigationReveal,
                        CLUSTER_LIGHT_LEFT, CLUSTER_LIGHT_TOP, shown != null, shown != null);
            } else {
                trafficBadge.draw(canvas, traffic, SystemClock.uptimeMillis(), navigationReveal);
                guidancePainter.draw(canvas, guidance, SystemClock.uptimeMillis(), navigationReveal);
            }
            navigationCapsule.draw(canvas, navigation,
                    EmbraceGeometry.reveal(entranceProgress(now), .35f, .3f));
            fuelPainter.draw(canvas, fuel, SystemClock.elapsedRealtime(),
                    EmbraceGeometry.reveal(entranceProgress(now), .35f, .3f));
            // Date / lunar date / festival and weather live in the empty top corners of the
            // parked cluster only (projection, simulator preview and the home rehearsal preview),
            // above the gauge ticks (y>=124), so the calibrated gauge geometry is untouched.
            if (parkedPreview) {
                long wallClock = wallClockOverride != Long.MIN_VALUE
                        ? wallClockOverride : System.currentTimeMillis();
                float linkRatio = media != null && media.playing && media.duration > 0
                        ? Math.max(0f, Math.min(1f, positionMillis / (float) media.duration)) : -1f;
                long navNow = SystemClock.uptimeMillis();
                boolean hasNavigationLink = (traffic != null && traffic.mode == TrafficLightCountdown.Mode.LIVE)
                        || (guidance != null && guidance.visible(navNow))
                        || junctionHoldActive(navNow);
                long elapsed = SystemClock.elapsedRealtime();
                boolean hasVehicleProbe = vehicle != null && (
                        vehicle.hasSpeed(elapsed) || vehicle.hasRpm(elapsed)
                        || (vehicle.gear != null && vehicle.gear.fresh(elapsed))
                        || (vehicle.ignition != null && vehicle.ignition.fresh(elapsed)));
                statusStamp.draw(canvas, wallClock,
                        clockZoneOverride != null ? clockZoneOverride : TimeZone.getDefault(),
                        weather, EmbraceGeometry.reveal(entranceProgress(now), .15f, .3f),
                        palette.accent(), lyrics,
                        media != null, media != null && media.playing, linkRatio,
                        hasNavigationLink, hasVehicleProbe);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    public void dispose() {
        backdrop.dispose();
        center.dispose();
        if (cover != null && cover != demoCover) cover.recycle();
        demoCover.recycle();
        if (background != null) background.recycle();
        if (previousBackground != null) previousBackground.recycle();
        for (RetiredBitmap item : retired) item.bitmap.recycle();
        retired.clear();
        for (HistoryCover history : coverHistory) {
            if (history.bitmap != null && !history.bitmap.isRecycled()) history.bitmap.recycle();
        }
        coverHistory.clear();
        adjacentCovers.clear();
    }

    int accentColor() { return palette.accent(); }
    int lyricIndex() { return lyricIndex; }
    long positionMillis() { return positionMillis; }
    long durationMillis() { return durationMillis; }

    static float entranceProgress(long now) {
        return EmbraceGeometry.clamp(Math.max(0, now) / (float) ENTRANCE_MILLIS, 1);
    }
}
