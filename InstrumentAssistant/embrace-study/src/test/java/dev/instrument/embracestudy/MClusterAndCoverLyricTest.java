package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowSystemClock;
import dev.instrument.recovered.EmbraceCenter;
import dev.instrument.recovered.EmbraceGeometry;

/** Pixel regression for the M-cluster fine tick comb and the cover-bottom scrolling lyric strip. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MClusterAndCoverLyricTest {
    static final String LRC =
            "[00:00.00]这是一句很长的滚动歌词用来验证封面底部横移走字不会被裁断\n"
            + "[00:04.00]第二句同样很长沿着封面下沿缓慢向左滚动显示当前播放内容\n";

    @Test public void mClusterTicksKeepGeometryAndShowDenseBlueRedCombs() throws Exception {
        assertEquals(170f, EmbraceGeometry.OUTSIDE.leftX, .01f);
        assertEquals(525f, EmbraceGeometry.OUTSIDE.bottomY, .01f);
        assertEquals(36f, EmbraceGeometry.OUTSIDE.depth, .01f);
        assertEquals(1480f, EmbraceGeometry.OUTSIDE.rightNumberX, .01f);
        assertEquals(450, StudyScene.CLUSTER_LIGHT_LEFT);
        assertEquals(55f, EmbraceCenter.gearRowSafeY(), .01f);
        StudyScene scene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        Bitmap image = frame();
        Bitmap cover = solid(0xff808080);
        try {
            scene.setMedia(media(cover), 0);
            animate(scene, image, 0, 4000);
            EmbraceGeometry geometry = EmbraceGeometry.INSET;
            int left = arcPixel(image, geometry, 96f / 260f - .08f, false);
            int right = arcPixel(image, geometry, 3400f / 8000f - .08f, true);
            assertTrue("Speed sweep should stay blue-dominant: " + Integer.toHexString(left),
                    (left & 255) > ((left >> 16) & 255) + 40);
            assertTrue("Rpm sweep should stay red-dominant: " + Integer.toHexString(right),
                    ((right >> 16) & 255) > (right & 255) + 40);
            Set<Integer> tickRows = new HashSet<>();
            int tickInk = 0;
            for (int tick = 6; tick <= 120; tick++) {
                float fraction = tick / 130f;
                for (int offset = -30; offset <= -6; offset += 3) {
                    int x = Math.round(geometry.x(fraction, offset, false));
                    int y = Math.round(geometry.y(fraction, offset, false));
                    int color = image.getPixel(x, y);
                    int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
                    if (r > 52 && g > 52 && b > 52) { tickRows.add(y); tickInk++; }
                }
            }
            assertTrue("M-cluster scale needs a dense fine tick comb, got " + tickRows.size() + " rows",
                    tickRows.size() >= 60);
            assertTrue("M-cluster ticks must stay bold, got " + tickInk + " ink samples",
                    tickInk >= 380);
            save(image, "m-cluster-ticks.png");
        } finally { scene.dispose(); image.recycle(); cover.recycle(); }
    }

    @Test public void coverLyricStripSitsBetweenCoverAndSpectrumScrollsAndHidesInLyricsMode() throws Exception {
        StudyScene scene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        Bitmap image = frame();
        Bitmap cover = solid(0xff808080);
        try {
            scene.setMedia(media(cover), 0);
            animate(scene, image, 0, 4000);
            int stripTop = Math.round(EmbraceCenter.lyricStripTop());
            int stripBottom = Math.round(EmbraceCenter.lyricStripBottom());
            // Geometry contract: strip below the cover stage and its frame corners, above the
            // spectrum; the playback bar still sits under the spectrum and clear of the capsule.
            assertTrue("Strip must sit below the cover stage: " + stripTop,
                    stripTop >= EmbraceCenter.stageBottom());
            float frameLeft = SportFrameAccent.leftEdge(
                    EmbraceCenter.stageTop(), EmbraceCenter.stageBottom());
            // Bottom corner arm runs 36 px inward from each frame edge; the pill must stay between.
            assertTrue("Strip must clear the frame's left bottom arm: " + frameLeft,
                    EmbraceCenter.lyricStripLeft() >= frameLeft + 36f);
            assertTrue("Strip must clear the frame's right bottom arm",
                    EmbraceCenter.lyricStripRight() <= 1920f - (frameLeft + 36f));
            assertTrue("Strip must stay above the spectrum: " + stripBottom,
                    stripBottom + 4f <= MusicSpectrum.TOP);
            assertTrue("Spectrum must stay above the playback bar with breathing room",
                    MusicSpectrum.BOTTOM + 4f <= PlaybackBar.barY());
            assertTrue("Playback track must stay clear of the spectrum slivers",
                    MusicSpectrum.BOTTOM + 2f <= PlaybackBar.barY() - 3f);
            assertTrue("Playback bar must stay above the bottom navigation capsule",
                    PlaybackBar.barY() + 12f < 631f);

            // The cover artwork is no longer dimmed by the lyric pill...
            int coverBottom = image.getPixel(960, Math.round(EmbraceCenter.stageBottom()) - 8);
            assertTrue("Cover bottom must stay bright without an overlay: "
                            + Integer.toHexString(coverBottom),
                    ((coverBottom >> 16) & 255) > 95);
            // ...and v0.6.164 removed the translucent capsule: the strip band must keep the same
            // plain dashboard background just above it (former pill fill was near-black here).
            int insideX = Math.round(EmbraceCenter.lyricStripLeft()) + 4;
            int outsideX = insideX - 12;
            int insideBand = image.getPixel(insideX, stripTop + 10);
            int outsideBand = image.getPixel(outsideX, stripTop + 10);
            int insideLum = (insideBand >> 16) & 255;
            int outsideLum = (outsideBand >> 16) & 255;
            // A dark translucent capsule would make the strip interior clearly DARKER than the
            // neighbouring background; the bare strip may only be equal or brighter (cover glow).
            assertTrue("Lyric strip must not paint a dark capsule plate: inside="
                            + Integer.toHexString(insideBand) + " outside=" + Integer.toHexString(outsideBand),
                    insideLum >= outsideLum - 12);
            // v0.6.187: two 34 px BOLD rows (current + upcoming) share the taller bare strip.
            int upperBottom = stripTop + 35;
            int firstX = glyphCentroid(image, stripTop, upperBottom);
            assertTrue("Current lyric glyphs must be centred in the strip", firstX > 700 && firstX < 1120);
            int firstY = -1, lastY = -1;
            for (int y = stripTop; y < stripBottom; y++)
                for (int x = Math.round(EmbraceCenter.lyricStripLeft());
                        x < Math.round(EmbraceCenter.lyricStripRight()); x++)
                    if (((image.getPixel(x, y) >> 16) & 255) > 130) {
                        if (firstY < 0) firstY = y;
                        lastY = y;
                    }
            assertTrue("Two 34 px bold rows must span at least 60 px, got " + firstY + ".." + lastY,
                    firstY >= stripTop && lastY < stripBottom && lastY - firstY + 1 >= 60);
            int upperInk = rowInk(image, stripTop, upperBottom, 130);
            int lowerInk = rowInk(image, upperBottom, stripBottom, 130);
            assertTrue("Both lyric rows must carry glyphs: " + upperInk + "/" + lowerInk,
                    upperInk > 80 && lowerInk > 80);
            assertTrue("Current row must be brighter than the upcoming row: "
                            + rowInk(image, stripTop, upperBottom, 190) + "/"
                            + rowInk(image, upperBottom, stripBottom, 190),
                    rowInk(image, stripTop, upperBottom, 190)
                            > rowInk(image, upperBottom, stripBottom, 190) + 40);
            int[] upperBefore = rowPixels(image, stripTop, upperBottom);
            int[] lowerBefore = rowPixels(image, upperBottom, stripBottom);
            save(image, "lyrics-between-cover-and-spectrum.png");

            // v0.6.179: real LRC progress paints a blue karaoke sweep from the left while the
            // unsung tail stays white. The sweep is clipped strictly to the current (upper) row.
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2));
            animate(scene, image, 4000, 4200);
            int[] half = highlightPixels(image, stripTop, upperBottom);
            assertTrue("Cover lyric must show a coloured sung highlight: " + half[0], half[0] >= 20);
            assertTrue("Unsung lyric tail must stay white: " + half[2], half[2] >= 20);
            assertTrue("Blue highlight must lead on the left (" + half[1] + " < " + half[3] + ")",
                    half[1] < half[3]);
            assertEquals("Upcoming row must never carry the karaoke sweep",
                    0, hueHighlightPixels(image, upperBottom, stripBottom, false)[0]);
            save(image, "cover-lyric-karaoke-highlight.png");

            ShadowSystemClock.advanceBy(Duration.ofSeconds(1));
            animate(scene, image, 4200, 4400);
            int[] laterHighlight = highlightPixels(image, stripTop, upperBottom);
            assertTrue("Karaoke highlight must advance right with playback ("
                            + half[0] + " -> " + laterHighlight[0] + ", "
                            + half[1] + " -> " + laterHighlight[1] + ")",
                    laterHighlight[0] > half[0] && laterHighlight[1] > half[1]);

            animate(scene, image, 4400, 9000);
            int upperDiff = rowDiff(image, stripTop, upperBottom, upperBefore);
            int lowerDiff = rowDiff(image, upperBottom, stripBottom, lowerBefore);
            assertTrue("Current long lyric must marquee over time, diff=" + upperDiff,
                    upperDiff > 300);
            assertTrue("Upcoming long lyric must marquee too, diff=" + lowerDiff,
                    lowerDiff > 300);

            scene.setLyrics(true, 9000);
            animate(scene, image, 9000, 9500);
            assertTrue("Lyrics mode must hide the standalone lyric strip",
                    glyphCentroid(image, stripTop, stripBottom, 110) == Integer.MAX_VALUE);
            save(image, "lyrics-mode-after-cover-pill.png");

            // v0.6.180: the karaoke sweep must share the cover artwork's hue, not a fixed blue.
            Bitmap redCover = solid(0xffe03030);
            Bitmap redImage = frame();
            StudyScene redScene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
            try {
                redScene.setMedia(media(redCover), 0);
                // Small line progress keeps the unsung tail inside the 280px visible strip.
                ShadowSystemClock.advanceBy(Duration.ofMillis(300));
                animate(redScene, redImage, 4400, 5200);
                int[] red = hueHighlightPixels(redImage, stripTop, upperBottom, true);
                assertTrue("Red cover must produce a red karaoke sweep, got " + red[0], red[0] >= 20);
                assertTrue("Unsung tail must stay white, got " + red[2], red[2] >= 20);
                assertTrue("Red sweep must lead on the left (" + red[1] + " < " + red[3] + ")",
                        red[1] < red[3]);
                int[] blue = hueHighlightPixels(redImage, stripTop, upperBottom, false);
                assertEquals("Red cover must not keep the old fixed-blue sweep", 0, blue[0]);
                save(redImage, "cover-lyric-hue-follows-cover-red.png");
            } finally { redScene.dispose(); redImage.recycle(); redCover.recycle(); }
        } finally { scene.dispose(); image.recycle(); cover.recycle(); }
    }

    private static int glyphCentroid(Bitmap image, int y0, int y1) {
        return glyphCentroid(image, y0, y1, 200);
    }

    private static int glyphCentroid(Bitmap image, int y0, int y1, int minChannel) {
        long sum = 0;
        int count = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = Math.round(EmbraceCenter.lyricStripLeft());
                    x < Math.round(EmbraceCenter.lyricStripRight()); x++) {
                int color = image.getPixel(x, y);
                int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
                if (r > minChannel && g > minChannel && b > minChannel) { sum += x; count++; }
            }
        }
        return count == 0 ? Integer.MAX_VALUE : Math.round(sum / (float) count);
    }

    /** Counts bright glyph pixels inside a single lyric row band. */
    private static int rowInk(Bitmap image, int y0, int y1, int minChannel) {
        int count = 0;
        for (int y = y0; y < y1; y++)
            for (int x = Math.round(EmbraceCenter.lyricStripLeft());
                    x < Math.round(EmbraceCenter.lyricStripRight()); x++) {
                int color = image.getPixel(x, y);
                if (((color >> 16) & 255) > minChannel
                        && ((color >> 8) & 255) > minChannel
                        && (color & 255) > minChannel) count++;
            }
        return count;
    }

    /** {blue sung count, blue centroid x, white unsung count, white centroid x}. */
    private static int[] highlightPixels(Bitmap image, int y0, int y1) {
        return hueHighlightPixels(image, y0, y1, false);
    }

    /** {sung count, sung centroid x, unsung white count, white centroid x}. */
    private static int[] hueHighlightPixels(Bitmap image, int y0, int y1, boolean red) {
        long tintSum = 0, whiteSum = 0;
        int tint = 0, white = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = Math.round(EmbraceCenter.lyricStripLeft());
                    x < Math.round(EmbraceCenter.lyricStripRight()); x++) {
                int color = image.getPixel(x, y);
                int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
                boolean sung = red ? (r > 180 && r > b + 60 && g < 160)
                        : (b > 200 && b > r + 60 && g > 100);
                if (sung) { tint++; tintSum += x; }
                else if (r > 180 && g > 180 && b > 180) { white++; whiteSum += x; }
            }
        }
        return new int[] {tint, tint == 0 ? 0 : Math.round(tintSum / (float) tint),
                white, white == 0 ? 0 : Math.round(whiteSum / (float) white)};
    }

    /** Captures all RGB pixels inside a lyric row band so horizontal marquee can be diffed. */
    private static int[] rowPixels(Bitmap image, int y0, int y1) {
        int width = Math.round(EmbraceCenter.lyricStripRight()
                - EmbraceCenter.lyricStripLeft());
        int[] pixels = new int[(y1 - y0) * width];
        int at = 0;
        for (int y = y0; y < y1; y++)
            for (int x = Math.round(EmbraceCenter.lyricStripLeft());
                    x < Math.round(EmbraceCenter.lyricStripRight()); x++)
                pixels[at++] = image.getPixel(x, y) & 0xffffff;
        return pixels;
    }

    /** Counts changed pixels between a captured row band and the current frame. */
    private static int rowDiff(Bitmap image, int y0, int y1, int[] before) {
        int width = Math.round(EmbraceCenter.lyricStripRight()
                - EmbraceCenter.lyricStripLeft());
        int changed = 0, at = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = Math.round(EmbraceCenter.lyricStripLeft());
                    x < Math.round(EmbraceCenter.lyricStripRight()); x++) {
                int now = image.getPixel(x, y) & 0xffffff, old = before[at++];
                int delta = Math.abs(((now >> 16) & 255) - ((old >> 16) & 255))
                        + Math.abs(((now >> 8) & 255) - ((old >> 8) & 255))
                        + Math.abs((now & 255) - (old & 255));
                if (delta > 60) changed++;
            }
        }
        return changed;
    }

    private static int brightestChannel(Bitmap image, int y0, int y1) {
        int best = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = 680; x < 1240; x++) {
                int color = image.getPixel(x, y);
                int r = (color >> 16) & 255;
                if (r > best) best = r;
            }
        }
        return best;
    }

    private static int arcPixel(Bitmap image, EmbraceGeometry geometry, float fraction, boolean right) {
        return image.getPixel(Math.round(geometry.x(fraction, 0, right)),
                Math.round(geometry.y(fraction, 0, right)));
    }

    private static Bitmap frame() { return Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888); }
    private static Bitmap solid(int color) {
        Bitmap result = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        result.eraseColor(color);
        return result;
    }
    private static MediaFrame media(Bitmap cover) {
        return new MediaFrame(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "m-cluster-cover-lyrics")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "滚动歌词测试")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "API28 fixture")
                .putString("android.media.metadata.LYRIC", LRC).build(),
                new PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build(),
                cover, "dev.instrument.testplayer", "测试播放器");
    }
    private static void animate(StudyScene scene, Bitmap image, long from, long until) {
        for (long time = from; time <= until; time += 40)
            scene.draw(new Canvas(image), 1920, 720, time);
    }
    private static void save(Bitmap image, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(System.getProperty("study.screenshots"), name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }
}
