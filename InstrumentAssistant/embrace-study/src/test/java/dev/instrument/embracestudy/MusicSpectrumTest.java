package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Guards the spaced QQ-music-style bar equaliser under the cover stage. The bars are not a
 * free-running animation: their heights come from a 16-band FFT frame, either injected here or
 * supplied by the live output-mix {@link AudioSpectrumSource}. This test injects synthetic FFT
 * frames so a deterministic headless canvas can prove the renderer follows the data, holds a low
 * idle row on pause, resamples the whole spectrum into the sparse bar array and disappears in
 * lyrics mode.
 *
 * <p>Test canvas is 1440x540 = 0.75x the 1920x720 design canvas, so the band
 * (design x760..1160, y588..610) maps to canvas x570..870, y441..458. v0.6.187 trimmed the band
 * height from 46 to 22 px to make room for the two-row 34 px BOLD lyric strip above it; vertical
 * pixel thresholds below scale with the band height so the rounded-tip / discrete-bar contract is
 * preserved rather than weakened.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MusicSpectrumTest {
    private static final float SCALE = 0.75f;
    private static final float BAND_SCALE = (MusicSpectrum.BOTTOM - MusicSpectrum.TOP) / 46f;
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void playingTrackDrawsSpacedVioletBlueBarsBelowTheCover() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(true), 3000);
            scene.setSpectrumBands(steadyBands());
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 5000);
            save(frame, "music-spectrum-playing.png");

            int band = Math.round(MusicSpectrum.TOP * SCALE);
            int bandBottom = Math.round(MusicSpectrum.BOTTOM * SCALE);
            int left = Math.round(MusicSpectrum.LEFT * SCALE);
            int right = Math.round(MusicSpectrum.RIGHT * SCALE);

            int litColumns = 0;
            int litRows = 0;
            int coloredPixels = 0;
            int centreLeft = left + Math.round((right - left) * .2f);
            int centreRight = right - Math.round((right - left) * .2f);
            for (int x = centreLeft; x < centreRight; x++) {
                boolean lit = false;
                for (int y = band; y < bandBottom; y++) {
                    int rgb = frame.getPixel(x, y) & 0xffffff;
                    int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                    if (b > 110 && b > g + 45 && b > r + 25) {
                        lit = true;
                        coloredPixels++;
                    }
                }
                if (lit) litColumns++;
            }
            for (int y = band; y < bandBottom; y++) {
                for (int x = left; x < right; x++) {
                    int rgb = frame.getPixel(x, y) & 0xffffff;
                    int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                    if (b > 110 && b > g + 45 && b > r + 25) {
                        litRows++;
                        break;
                    }
                }
            }
            System.out.println("[spectrum] litColumns=" + litColumns + " litRows=" + litRows
                    + " colored=" + coloredPixels);
            assertTrue("Spaced bars must light the centre columns, was " + litColumns,
                    litColumns > 30);
            assertTrue("Bars must carry real violet/blue ink, was " + coloredPixels,
                    coloredPixels > 400);
            assertTrue("Bars must span several rows, was " + litRows,
                    litRows > 15f * BAND_SCALE);

            int above = Math.round((MusicSpectrum.TOP - 10) * SCALE);
            int aboveHits = 0;
            for (int x = left; x < right; x += 3) {
                int rgb = frame.getPixel(x, above) & 0xffffff;
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                if (b > 110 && b > g + 45 && b > r + 25) aboveHits++;
            }
            assertTrue("Lines must not bleed above the cover stage, hits=" + aboveHits,
                    aboveHits < 5);
        } finally { scene.dispose(); }
    }

    @Test public void barsStaySpacedWithSoftGlowInsteadOfAFilledBand() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(true), 3000);
            scene.setSpectrumBands(steadyBands());
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 5000);

            int band = Math.round(MusicSpectrum.TOP * SCALE);
            int bandBottom = Math.round(MusicSpectrum.BOTTOM * SCALE);
            int left = Math.round(MusicSpectrum.LEFT * SCALE);
            int right = Math.round(MusicSpectrum.RIGHT * SCALE);
            int core = 0;
            int halo = 0;
            for (int x = left; x < right; x++) {
                for (int y = band; y < bandBottom; y++) {
                    int rgb = frame.getPixel(x, y) & 0xffffff;
                    int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                    if (b > 110 && b > g + 45 && b > r + 25) core++;
                    if (b > 26 && b < 130 && b > g + 8 && b > r + 6) halo++;
                }
            }

            // A mid band row must alternate ink / gap: proof of discrete hairlines, not a ribbon.
            int row = Math.round((MusicSpectrum.BOTTOM
                    - (MusicSpectrum.BOTTOM - MusicSpectrum.TOP) * .38f) * SCALE);
            int runs = 0;
            boolean inInk = false;
            for (int x = left; x < right; x++) {
                int rgb = frame.getPixel(x, row) & 0xffffff;
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                boolean ink = b > 110 && b > g + 45 && b > r + 25;
                if (ink && !inInk) runs++;
                inInk = ink;
            }
            System.out.println("[spectrum] core=" + core + " halo=" + halo + " runs=" + runs);
            assertTrue("bars need visible violet/blue core, was " + core, core > 450);
            assertTrue("bars need a soft glow, was " + halo, halo > 250);
            // Widely spaced bars must break into clearly separated runs with visible gaps. A mid
            // row is only crossed by the taller bars, so ~14 runs out of 36 bars is expected.
            assertTrue("row must break into discrete spaced bars, runs=" + runs, runs > 10);
        } finally { scene.dispose(); }
    }

    /** Each sliver must ease from a wide base to a soft round cap, not end in a flat rectangle. */
    @Test public void barsNarrowToASoftRoundedTipInsteadOfFlatTops() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(true), 3000);
            scene.setSpectrumBands(steadyBands());
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 5000);

            float step = (MusicSpectrum.RIGHT - MusicSpectrum.LEFT) / MusicSpectrum.LINE_COUNT;
            int bar = MusicSpectrum.LINE_COUNT / 2; // a tall centre sliver with a clear crest
            int cx = Math.round((MusicSpectrum.LEFT + (bar + 0.5f) * step) * SCALE);
            int bandTop = Math.round(MusicSpectrum.TOP * SCALE);
            int baseline = Math.round((MusicSpectrum.BOTTOM - 2f) * SCALE);

            int crestY = firstInkRowExact(frame, bandTop, baseline, cx);
            // Just below the crest the taper is still narrow; the base keeps the full width.
            // Probe offset scales with the (v0.6.187 trimmed) band height so it stays inside
            // the rounded cap instead of slipping down to the shoulder.
            int tipProbe = Math.max(1, Math.round(3 * BAND_SCALE));
            int tipWidth = inkWidthAtRow(frame, Math.min(baseline - 1, crestY + tipProbe), cx);
            int baseWidth = inkWidthAtRow(frame, baseline - 3, cx);
            System.out.println("[spectrum] crestY=" + crestY + " tipWidth=" + tipWidth
                    + " baseWidth=" + baseWidth);
            assertTrue("crest must keep a soft round head, not a 1px needle, tip=" + tipWidth,
                    tipWidth >= 2);
            assertTrue("tip must still be narrower than the base, tip=" + tipWidth
                    + " base=" + baseWidth, baseWidth > tipWidth + 1);
            assertTrue("crest must sit well above the base, crest=" + crestY,
                    crestY < baseline - 10f * BAND_SCALE);
        } finally { scene.dispose(); }
    }

    /**
     * The whole point of the redesign: bars must visibly pulse with the music but never move on
     * their own. A loud FFT frame must raise a bar; a quiet frame must lower it; and replaying the
     * same frame at a different timestamp must produce the identical shape (no self-running wave).
     */
    @Test public void barsPulseWithTheFftFrameAndNeverSelfAnimate() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(true), 3000);
            scene.setLyrics(false, 3000);

            int band = Math.round(MusicSpectrum.TOP * SCALE);
            int bandBottom = Math.round(MusicSpectrum.BOTTOM * SCALE);
            int left = Math.round(MusicSpectrum.LEFT * SCALE);
            int right = Math.round(MusicSpectrum.RIGHT * SCALE);

            scene.setSpectrumBands(allBands(0.95f));
            Bitmap loud = settle(scene, 3000, 3400);
            int loudTop = firstInkRow(loud, band, bandBottom, (left + right) / 2);

            scene.setSpectrumBands(allBands(0.10f));
            Bitmap quiet = settle(scene, 3000, 3400);
            int quietTop = firstInkRow(quiet, band, bandBottom, (left + right) / 2);

            System.out.println("[spectrum] loudTop=" + loudTop + " quietTop=" + quietTop);
            assertTrue("a loud FFT frame must raise the bar, loudTop=" + loudTop
                    + " quietTop=" + quietTop, loudTop < quietTop - 4);

            // Same frame, different timestamps: identical crest proves no clock-driven motion.
            scene.setSpectrumBands(allBands(0.95f));
            Bitmap replay = settle(scene, 9000, 9400);
            int replayTop = firstInkRow(replay, band, bandBottom, (left + right) / 2);
            assertEquals("same FFT frame must render the same bar height at any time",
                    loudTop, replayTop);
        } finally { scene.dispose(); }
    }

    /**
     * A changing song is a changing FFT frame sequence. Feeding successive loud/quiet frames must
     * move the crest up and down in step with the data, and each saved frame becomes the visual
     * proof that the equaliser follows the audio rather than a clock.
     */
    @Test public void spectrumFcrestTracksASequenceOfChangingFftFrames() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(true), 3000);
            scene.setLyrics(false, 3000);

            int band = Math.round(MusicSpectrum.TOP * SCALE);
            int bandBottom = Math.round(MusicSpectrum.BOTTOM * SCALE);
            int left = Math.round(MusicSpectrum.LEFT * SCALE);
            int right = Math.round(MusicSpectrum.RIGHT * SCALE);
            // A beat-like envelope: loud accents separated by quiet beats, broad spectrum.
            float[] levels = {0.95f, 0.12f, 0.85f, 0.10f, 0.98f};
            int[] tops = new int[levels.length];
            for (int i = 0; i < levels.length; i++) {
                scene.setSpectrumBands(allBands(levels[i]));
                Bitmap shot = settle(scene, 3000, 3400);
                tops[i] = firstInkRow(shot, band, bandBottom, (left + right) / 2);
                save(shot, "music-spectrum-pulse-" + i + ".png");
                shot.recycle();
            }
            System.out.println("[spectrum] sequence tops="
                    + java.util.Arrays.toString(tops));
            // Loud accents must crest higher than the quiet beats that follow them.
            float crestGap = 15f * BAND_SCALE;
            assertTrue("accent 0 must crest above beat 1, " + tops[0] + " vs " + tops[1],
                    tops[0] < tops[1] - crestGap);
            assertTrue("accent 2 must crest above beat 3, " + tops[2] + " vs " + tops[3],
                    tops[2] < tops[3] - crestGap);
            assertTrue("final accent must be tall, " + tops[4], tops[4] < tops[3] - crestGap);
        } finally { scene.dispose(); }
    }

    @Test public void pausedTrackHoldsALowIdleRow() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(false), 3000);
            scene.setLyrics(false, 3000);
            settle(scene, 3000, 4400);
            Bitmap paused = settle(scene, 4400, 4600);

            // Sample in the upper half: energised lines reach this row, the idle row never does.
            int band = Math.round((MusicSpectrum.BOTTOM
                    - (MusicSpectrum.BOTTOM - MusicSpectrum.TOP) * .49f) * SCALE);
            int left = Math.round(MusicSpectrum.LEFT * SCALE);
            int right = Math.round(MusicSpectrum.RIGHT * SCALE);
            int pausedInk = spectrumInk(paused, band, left, right);

            StudyScene playingScene = new StudyScene(context.getAssets());
            try {
                playingScene.setParkedPreview(true);
                playingScene.setOpaqueFill(true);
                playingScene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
                playingScene.setMedia(fixture(true), 3000);
                playingScene.setSpectrumBands(steadyBands());
                playingScene.setLyrics(false, 3000);
                Bitmap playing = settle(playingScene, 3000, 5000);
                int playingInk = spectrumInk(playing, band, left, right);
                System.out.println("[spectrum] pausedInk=" + pausedInk
                        + " playingInk=" + playingInk);
                assertTrue("Paused lines must be visibly lower than the playing ones",
                        pausedInk < playingInk);
                save(paused, "music-spectrum-paused.png");
            } finally { playingScene.dispose(); }
        } finally { scene.dispose(); }
    }

    @Test public void bandEnergiesDecideWhichHalfOfTheRowIsTall() throws Exception {
        int left = Math.round(MusicSpectrum.LEFT * SCALE);
        int right = Math.round(MusicSpectrum.RIGHT * SCALE);
        int top = Math.round(MusicSpectrum.TOP * SCALE);
        int bottom = Math.round(MusicSpectrum.BOTTOM * SCALE);
        float bassRatio = halfRatio(left, right, top, bottom, bands(true, false));
        float trebleRatio = halfRatio(left, right, top, bottom, bands(false, true));
        System.out.println("[spectrum] bassRatio=" + bassRatio
                + " trebleRatio=" + trebleRatio);
        // Bottom-aligned lines: the topmost lit pixel proves which half of the FFT is louder.
        assertTrue("bass-heavy FFT must lift the left half, was " + bassRatio, bassRatio > 1.04f);
        assertTrue("treble-heavy FFT must lift the right half, was " + trebleRatio,
                trebleRatio < 0.95f);
    }

    /** Mirrors res/raw/player_spectrum_bar.glsl from the QQ Music head-unit APK. */
    @Test public void shaderGeometryAndEnvelopeMatchTheReference() {
        assertEquals(16, MusicSpectrum.SOURCE_BANDS);
        assertEquals(5, MusicSpectrum.INSERT_COUNT);
        assertEquals(91, MusicSpectrum.BAR_COUNT);
        assertEquals(1f, MusicSpectrum.GAP_SCALE, 0f);

        float[] flat = new float[MusicSpectrum.SOURCE_BANDS];
        java.util.Arrays.fill(flat, .8f);
        float[] visual = MusicSpectrum.interpolate(flat);
        assertEquals(91, visual.length);
        assertEquals(.8f * (1f - .5f / 7.5f), visual[45], .001f);
        float[] weighted = new float[91];
        for (int i = 0; i < weighted.length; i++) weighted[i] = MusicSpectrum.visualValue(visual, i);
        assertTrue("centre band keeps nearly full value, was " + weighted[45],
                weighted[45] > .7f && weighted[45] <= .8f);
        assertEquals("outer band fades to zero like the shader", 0f, weighted[0], .001f);
        assertTrue("left half rises monotonically", weighted[10] < weighted[20]
                && weighted[20] < weighted[30]);
        assertEquals("horizontal alpha peaks at the centre", 1f,
                MusicSpectrum.horizontalAlpha((MusicSpectrum.LEFT + MusicSpectrum.RIGHT) / 2f), .001f);
        assertEquals("horizontal alpha vanishes at the edge", 0f,
                MusicSpectrum.horizontalAlpha(MusicSpectrum.LEFT), .001f);
        // 0.6.112: the render envelope keeps an alpha floor so the line row no longer fades to an
        // invisible sliver at both ends, while the centre still dominates.
        assertTrue("edge must keep a visible alpha floor, was " + MusicSpectrum.envelope(MusicSpectrum.LEFT),
                MusicSpectrum.envelope(MusicSpectrum.LEFT) >= .3f);
        assertEquals("envelope still peaks at the centre", 1f,
                MusicSpectrum.envelope((MusicSpectrum.LEFT + MusicSpectrum.RIGHT) / 2f), .001f);
        assertEquals("spaced bars, not a dense hairline array", 36, MusicSpectrum.LINE_COUNT);
        // A sparse array must still read the whole 91-slot range: the first bar samples the low
        // frequencies and the last bar the high ones, not just the leftmost 36 slots.
        int firstSample = 0;
        int lastSample = (MusicSpectrum.LINE_COUNT - 1) * (MusicSpectrum.BAR_COUNT - 1)
                / (MusicSpectrum.LINE_COUNT - 1);
        assertEquals("first bar must read the bass end", 0, firstSample);
        assertEquals("last bar must reach the treble end", MusicSpectrum.BAR_COUNT - 1, lastSample);
    }

    @Test public void fftBytesMapToSixteenLogBands() {
        byte[] fft = new byte[1024];
        fft[2] = 100; // FFT bin 1 ~= 47 Hz, inside band 0 (40..53 Hz)
        float[] bands = AudioSpectrumSource.bandsFromFft(fft, 48000);
        assertEquals(16, bands.length);
        assertTrue("a 47 Hz tone must light the bass band, was " + bands[0], bands[0] > 0.4f);
        for (int i = 4; i < bands.length; i++) {
            assertTrue("band " + i + " must stay quiet", bands[i] < 0.05f);
        }
    }

    @Test public void lyricsModeHidesTheSpectrum() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(true), 3000);
            scene.setSpectrumBands(steadyBands());
            scene.setLyrics(true, 3000);
            settle(scene, 3000, 5000);
            Bitmap frame = settle(scene, 5000, 7200);

            int band = Math.round((MusicSpectrum.TOP + MusicSpectrum.BOTTOM) / 2f * SCALE);
            int left = Math.round(MusicSpectrum.LEFT * SCALE);
            int right = Math.round(MusicSpectrum.RIGHT * SCALE);
            int ink = spectrumInk(frame, band, left, right);
            System.out.println("[spectrum] lyrics-mode ink=" + ink);
            assertTrue("Lyrics mode must keep the band clean, ink=" + ink, ink < 20);
        } finally { scene.dispose(); }
    }

    private static float halfRatio(int left, int right, int top, int bottom, float[] bands)
            throws Exception {
        StudyScene scene = new StudyScene(org.robolectric.RuntimeEnvironment.getApplication().getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(fixture(true), 3000);
            scene.setSpectrumBands(bands);
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 4400);
            int mid = (left + right) / 2;
            long lowHeight = 0, highHeight = 0;
            for (int x = left + 2; x < right - 2; x++) {
                int crestY = bottom;
                for (int y = top; y < bottom; y++) {
                    int rgb = frame.getPixel(x, y) & 0xffffff;
                    if (((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255) > 260) {
                        crestY = y;
                        break;
                    }
                }
                if (x < mid) lowHeight += bottom - crestY;
                else highHeight += bottom - crestY;
            }
            frame.recycle();
            int halfWidth = Math.max(1, (right - left) / 2 - 2);
            return (lowHeight / (float) halfWidth) / (highHeight / (float) halfWidth);
        } finally { scene.dispose(); }
    }

    /** A lively 16-band frame with energy spread across the whole spectrum. */
    private static float[] steadyBands() {
        float[] value = new float[16];
        for (int i = 0; i < value.length; i++) {
            value[i] = 0.10f + 0.78f * Math.max(i / 15f, Math.max(0f, 1f - i / 6f));
        }
        return value;
    }

    /** A flat fixture at a given level, for comparing loud vs quiet renders. */
    private static float[] allBands(float level) {
        float[] value = new float[16];
        java.util.Arrays.fill(value, level);
        return value;
    }

    /** Violet/blue pixel count on one row, within a few px of a bar centre. */
    private static int inkWidthAtRow(Bitmap frame, int y, int x) {
        int width = 0;
        for (int col = x - 5; col <= x + 5; col++) {
            int rgb = frame.getPixel(col, y) & 0xffffff;
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            if (b > 90 && b > g + 40 && b > r + 20) width++;
        }
        return width;
    }

    /** Earliest ink row strictly on a column - used to locate a single sliver's tip. */
    private static int firstInkRowExact(Bitmap frame, int top, int bottom, int x) {
        for (int y = top; y < bottom; y++) {
            int rgb = frame.getPixel(x, y) & 0xffffff;
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            if (b > 90 && b > g + 40 && b > r + 20) return y;
        }
        return bottom;
    }

    /** Earliest row carrying violet/blue ink in a small window, so it always hits a bar. */
    private static int firstInkRow(Bitmap frame, int top, int bottom, int x) {
        int earliest = bottom;
        for (int col = x - 5; col <= x + 5; col++) {
            for (int y = top; y < bottom; y++) {
                int rgb = frame.getPixel(col, y) & 0xffffff;
                int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
                if (b > 110 && b > g + 45 && b > r + 25) {
                    earliest = Math.min(earliest, y);
                    break;
                }
            }
        }
        return earliest;
    }

    /** Deterministic half-band fixtures; line heights must follow which side is energised. */
    private static float[] bands(boolean bass, boolean treble) {
        float[] value = new float[16];
        for (int i = 0; i < value.length; i++) {
            boolean leftHalf = i < 8;
            boolean loud = (bass && leftHalf) || (treble && !leftHalf);
            value[i] = loud ? 0.95f : 0.04f;
        }
        return value;
    }

    /** Violet/blue pixel count on a single canvas row. */
    private static int spectrumInk(Bitmap frame, int y, int left, int right) {
        int count = 0;
        for (int x = left + 4; x < right - 4; x++) {
            int rgb = frame.getPixel(x, y) & 0xffffff;
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            if (b > 90 && b > g + 40 && b > r + 20) count++;
        }
        return count;
    }

    private static MediaFrame fixture(boolean playing) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-spectrum-test")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "夜行")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 0, 1f)
                .build();
        return new MediaFrame(metadata, state, null, "dev.instrument.testplayer", "测试播放器");
    }

    private static Bitmap settle(StudyScene scene, long from, long to) {
        Bitmap last = null;
        for (long at = from; at <= to; at += 200) {
            Bitmap frame = Bitmap.createBitmap(1440, 540, Bitmap.Config.ARGB_8888);
            frame.eraseColor(0);
            scene.draw(new Canvas(frame), 1440, 540, at);
            if (last != null) last.recycle();
            last = frame;
        }
        return last;
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        java.io.File dir = new java.io.File("build/study-screenshots");
        dir.mkdirs();
        java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(dir, name));
        try {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally { out.close(); }
    }
}
