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
import java.util.Arrays;

/**
 * Previous/next artwork cards around the main cover. Queue-reported artwork is authoritative;
 * when a player publishes no queue the last heard cover is still available for the previous card.
 * Test canvas is 1440x540 = 0.75x the 1920x720 design canvas.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AdjacentCoversTest {
    private static final float SCALE = .75f;
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void queueNeighboursAreDrawnBesideTheMainCover() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap previous = solid(0xff2bd47a), current = solid(0xfff05a5a), next = solid(0xff4aa8ff);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(frame("song-2", "第二首", current, previous, next), 3000);
            scene.setSpectrumBands(livelyBands());
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 3400);
            save(frame, "music-adjacent-covers.png");

            int green = count(frame, AdjacentCovers.LEFT_X, greenPixel());
            int blue = count(frame, AdjacentCovers.RIGHT_X, bluePixel());
            int middleGreen = count(frame, 960f, greenPixel());
            System.out.println("[covers] previous=" + green + " next=" + blue
                    + " centreGreen=" + middleGreen);
            assertTrue("queue previous cover must be visible, was " + green, green > 200);
            assertTrue("queue next cover must be visible, was " + blue, blue > 200);
            assertEquals("previous artwork must not spill into the main plate", 0, middleGreen);
        } finally {
            previous.recycle(); current.recycle(); next.recycle();
            scene.dispose();
        }
    }

    /**
     * v0.6.166: NetEase Cloud Music and QQ Music do not publish a usable previous/next queue on
     * this head unit. Their strip must stay completely empty instead of showing a single history
     * card on the left; players with real queue artwork (next test) keep their cards.
     */
    @Test public void neteaseAndQqHideSideCardsWhenNoQueueArtIsPublished() throws Exception {
        String[] packages = {
                "com.netease.cloudmusic.iot", "com.netease.cloudmusic",
                "com.tencent.qqmusiccar", "com.tencent.qqmusic", "com.flyme.auto.music"
        };
        for (String pkg : packages) {
            StudyScene scene = new StudyScene(context.getAssets());
            Bitmap first = solid(0xff2bd47a), second = solid(0xfff05a5a);
            try {
                scene.setParkedPreview(true);
                scene.setOpaqueFill(true);
                scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
                scene.setMedia(frame(pkg, "song-1", "第一首", first, null, null), 2000);
                scene.setLyrics(false, 2000);
                settle(scene, 2000, 2200);
                scene.setMedia(frame(pkg, "song-2", "第二首", second, null, null), 2400);
                Bitmap out = settle(scene, 2400, 2900);
                int green = count(out, AdjacentCovers.LEFT_X, greenPixel());
                int blue = count(out, AdjacentCovers.RIGHT_X, bluePixel());
                System.out.println("[covers] " + pkg + " history previous=" + green
                        + " next=" + blue);
                assertEquals(pkg + " must not show a history previous card", 0, green);
                assertEquals(pkg + " must not invent a next card", 0, blue);
            } finally {
                first.recycle(); second.recycle();
                scene.dispose();
            }
        }
    }

    /** A NetEase/QQ frame that really carries queue artwork still shows both side cards. */
    @Test public void qqMusicQueueCoversAreKept() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap previous = solid(0xff2bd47a), current = solid(0xfff05a5a), next = solid(0xff4aa8ff);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            MediaMetadata metadata = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "qq-song")
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "队列测试")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                    .build();
            PlaybackState state = new PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f).build();
            MediaFrame carousel = MediaFrame.fromQueue(metadata, state, current,
                    "com.tencent.qqmusiccar", "QQ音乐车机版",
                    java.util.Collections.singletonList(previous),
                    java.util.Collections.singletonList("上一首"),
                    java.util.Collections.singletonList(next),
                    java.util.Collections.singletonList("下一首"));
            scene.setMedia(carousel, 3000);
            scene.setLyrics(false, 3000);
            Bitmap out = settle(scene, 3000, 3400);
            int green = count(out, AdjacentCovers.LEFT_X, greenPixel());
            int blue = count(out, AdjacentCovers.RIGHT_X, bluePixel());
            System.out.println("[covers] qq queue previous=" + green + " next=" + blue);
            assertTrue("queue previous cover must stay visible, was " + green, green > 200);
            assertTrue("queue next cover must stay visible, was " + blue, blue > 200);
        } finally {
            previous.recycle(); current.recycle(); next.recycle();
            scene.dispose();
        }
    }

    @Test public void previousSongCoverFallsBackToPlayedHistory() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap first = solid(0xff2bd47a), second = solid(0xfff05a5a);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(frame("song-1", "第一首", first, null, null), 2000);
            scene.setLyrics(false, 2000);
            settle(scene, 2000, 2200);
            scene.setMedia(frame("song-2", "第二首", second, null, null), 2400);
            Bitmap frame = settle(scene, 2400, 2900);
            int green = count(frame, AdjacentCovers.LEFT_X, greenPixel());
            int blue = count(frame, AdjacentCovers.RIGHT_X, bluePixel());
            System.out.println("[covers] history previous=" + green + " invented next=" + blue);
            assertTrue("last heard cover must be shown on the previous card", green > 200);
            assertEquals("no queue means no invented next cover", 0, blue);
        } finally {
            first.recycle(); second.recycle();
            scene.dispose();
        }
    }

    @Test public void nextCardRepeatingThePreviousSongIsDropped() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap previous = solid(0xff2bd47a), current = solid(0xfff05a5a);
        Bitmap sameSongArt = solid(0xff2bd47a), distinct = solid(0xff4aa8ff);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            MediaMetadata metadata = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "song-loop")
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "循环测试")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                    .build();
            PlaybackState state = new PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f).build();
            MediaFrame carousel = MediaFrame.fromQueue(metadata, state,
                    current, "com.salt.music", "椒盐音乐",
                    java.util.Collections.singletonList(previous),
                    java.util.Collections.singletonList("光辉岁月 (国语版)"),
                    Arrays.asList(sameSongArt, distinct),
                    Arrays.asList("光辉岁月（国语版）", "真正的下一首"));
            scene.setMedia(carousel, 3000);
            scene.setSpectrumBands(livelyBands());
            scene.setLyrics(false, 3000);
            Bitmap out = settle(scene, 3000, 3400);
            int green = count(out, AdjacentCovers.RIGHT_X, greenPixel());
            int blue = count(out, AdjacentCovers.RIGHT_X, bluePixel());
            int leftGreen = count(out, AdjacentCovers.LEFT_X, greenPixel());
            System.out.println("[covers] repeated green=" + green + " shifted blue=" + blue
                    + " leftGreen=" + leftGreen);
            assertTrue("previous card stays on the left", leftGreen > 200);
            assertEquals("next card repeating the previous song must be dropped", 0, green);
            assertTrue("the distinct next cover moves into the nearest slot", blue > 150);
        } finally {
            previous.recycle(); current.recycle(); sameSongArt.recycle(); distinct.recycle();
            scene.dispose();
        }
    }

    @Test public void nextCardFromSameAlbumKeepsItsArtwork() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap previous = solid(0xff2bd47a), current = solid(0xfff05a5a);
        Bitmap albumMate = solid(0xff2bd47a);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            MediaMetadata metadata = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "song-album")
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "专辑曲目")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                    .build();
            PlaybackState state = new PlaybackState.Builder()
                    .setState(PlaybackState.STATE_PLAYING, 0, 1f).build();
            MediaFrame carousel = MediaFrame.fromQueue(metadata, state,
                    current, "com.salt.music", "椒盐音乐",
                    java.util.Collections.singletonList(previous),
                    java.util.Collections.singletonList("专辑第一首"),
                    java.util.Collections.singletonList(albumMate),
                    java.util.Collections.singletonList("专辑第二首"));
            scene.setMedia(carousel, 3000);
            scene.setSpectrumBands(livelyBands());
            scene.setLyrics(false, 3000);
            Bitmap out = settle(scene, 3000, 3400);
            int rightGreen = count(out, AdjacentCovers.RIGHT_X, greenPixel());
            int leftGreen = count(out, AdjacentCovers.LEFT_X, greenPixel());
            System.out.println("[covers] album previous=" + leftGreen + " mate=" + rightGreen);
            assertTrue("previous album track stays on the left", leftGreen > 200);
            assertTrue("a different song from the same album keeps its shared cover",
                    rightGreen > 200);
        } finally {
            previous.recycle(); current.recycle(); albumMate.recycle();
            scene.dispose();
        }
    }

    @Test public void lyricsModeHidesTheAdjacentStrip() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap previous = solid(0xff2bd47a), current = solid(0xfff05a5a), next = solid(0xff4aa8ff);
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(frame("song-2", "第二首", current, previous, next), 3000);
            scene.setLyrics(false, 3000);
            settle(scene, 3000, 3400);
            scene.setLyrics(true, 3500);
            Bitmap frame = settle(scene, 3500, 4100);
            int green = count(frame, AdjacentCovers.LEFT_X, greenPixel());
            int blue = count(frame, AdjacentCovers.RIGHT_X, bluePixel());
            System.out.println("[covers] lyrics previous=" + green + " next=" + blue);
            assertTrue("lyrics mode must clear previous art, was " + green, green < 30);
            assertTrue("lyrics mode must clear next art, was " + blue, blue < 30);
        } finally {
            previous.recycle(); current.recycle(); next.recycle();
            scene.dispose();
        }
    }

    @Test public void asymmetricCarouselMatchesReferenceLayout() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap[] prev = { solid(0xff2bd47a), solid(0xffd47a2b), solid(0xff7a2bd4) };
        Bitmap current = solid(0xfff05a5a);
        Bitmap[] next = { solid(0xff4aa8ff), solid(0xff4affb0), solid(0xffb04aff) };
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            MediaFrame carousel = carouselFrame(prev, current, next);
            scene.setMedia(carousel, 3000);
            scene.setSpectrumBands(livelyBands());
            scene.setLyrics(false, 3000);
            Bitmap out = settle(scene, 3000, 3400);
            save(out, "music-cover-carousel.png");

            int p0 = count(out, AdjacentCovers.LEFT_X, 34f, greenPixel());
            int p1 = count(out, AdjacentCovers.LEFT_X - 88f, 30f, amberPixel());
            int n0 = count(out, AdjacentCovers.RIGHT_X, 34f, bluePixel());
            int n1 = count(out, AdjacentCovers.RIGHT_X + 88f, 30f, mintPixel());
            int n2 = count(out, AdjacentCovers.RIGHT_X + 164f, 26f, magentaPixel());
            // The far right (mint) card carries a silver CD disc near its lower-right area.
            int disc = count(out, AdjacentCovers.RIGHT_X + 108f, 22f, silverPixel());
            System.out.println("[carousel] prev=" + p0 + "/" + p1
                    + " next=" + n0 + "/" + n1 + "/" + n2 + " disc=" + disc);
            // Reference layout: one cover left of the plate, two on the right.
            assertTrue("nearest previous cover must be visible, was " + p0, p0 > 150);
            assertEquals("no second previous cover in the reference layout", 0, p1);
            assertTrue("nearest next cover must be visible, was " + n0, n0 > 150);
            assertTrue("second next cover must be visible, was " + n1, n1 > 80);
            assertEquals("no third next cover in the reference layout", 0, n2);
            assertTrue("silver CD disc must be printed on the far right card, was " + disc,
                    disc > 120);
        } finally {
            for (Bitmap b : prev) b.recycle();
            current.recycle();
            for (Bitmap b : next) b.recycle();
            scene.dispose();
        }
    }

    /**
     * Driver request 2026-12-19: the queue covers are enlarged and fall off in perspective from the
     * centre plate. Measuring each distinct cover colour's on-screen height locks both properties —
     * the nearest card is bigger than the old 132px card (99px on this 0.75x canvas), and the three
     * right-side depths shrink near > mid > far instead of reading as three flat equal squares.
     */
    @Test public void sideCoversAreEnlargedWithPerspectiveFalloff() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap[] prev = { solid(0xff2bd47a), solid(0xffd47a2b), solid(0xff7a2bd4) };
        Bitmap current = solid(0xfff05a5a);
        Bitmap[] next = { solid(0xff4aa8ff), solid(0xff4affb0), solid(0xffb04aff) };
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setTrafficCountdown(TrafficLightCountdown.restore(2, 0));
            scene.setMedia(carouselFrame(prev, current, next), 3000);
            scene.setSpectrumBands(livelyBands());
            scene.setLyrics(false, 3000);
            Bitmap out = settle(scene, 3000, 3400);
            save(out, "music-cover-perspective-falloff.png");

            int[] blue = bounds(out, bluePixel());    // nearest right card (side > 0)
            int[] mint = bounds(out, mintPixel());    // middle right card
            int nearH = blue == null ? 0 : blue[3] - blue[1] + 1;
            int midH = mint == null ? 0 : mint[3] - mint[1] + 1;
            // Near edge (towards the plate) of the same card must be taller than its far edge:
            // that trapezoid narrowing is the perspective tilt, not a flat square.
            float leftEdgeX = (AdjacentCovers.RIGHT_X - AdjacentCovers.CARD_SIZE / 2f + 8f) * SCALE;
            float rightEdgeX = (AdjacentCovers.RIGHT_X + AdjacentCovers.CARD_SIZE / 2f - 8f) * SCALE;
            int nearEdgeH = columnHeight(out, Math.round(leftEdgeX), bluePixel());
            int farEdgeH = columnHeight(out, Math.round(rightEdgeX), bluePixel());
            System.out.println("[perspective] nearH=" + nearH + " midH=" + midH
                    + " nearEdgeH=" + nearEdgeH + " farEdgeH=" + farEdgeH);
            assertTrue("nearest side cover must be enlarged past the old 99px card, was " + nearH,
                    nearH > 110);
            assertTrue("near cover must tower over the mid cover, near=" + nearH
                    + " mid=" + midH, nearH > midH + 12);
            assertTrue("card must lean back in perspective, near edge=" + nearEdgeH
                    + " far edge=" + farEdgeH, nearEdgeH > farEdgeH + 6);
        } finally {
            for (Bitmap b : prev) b.recycle();
            current.recycle();
            for (Bitmap b : next) b.recycle();
            scene.dispose();
        }
    }

    /** Vertical span of matching pixels in one column — used to compare a card's two trapezoid edges. */
    private static int columnHeight(Bitmap frame, int x, Pixel pixel) {
        int minY = Integer.MAX_VALUE, maxY = -1;
        for (int y = 0; y < frame.getHeight(); y++) {
            if (x >= 0 && x < frame.getWidth() && pixel.matches(frame.getPixel(x, y) & 0xffffff)) {
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
            }
        }
        return maxY < 0 ? 0 : maxY - minY + 1;
    }

    /** Bounding box {minX, minY, maxX, maxY} of pixels matching {@code pixel}, or null if none. */
    private static int[] bounds(Bitmap frame, Pixel pixel) {
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = -1, maxY = -1;
        for (int y = 0; y < frame.getHeight(); y++) {
            for (int x = 0; x < frame.getWidth(); x++) {
                if (pixel.matches(frame.getPixel(x, y) & 0xffffff)) {
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                }
            }
        }
        return maxX < 0 ? null : new int[] { minX, minY, maxX, maxY };
    }

    private static MediaFrame carouselFrame(Bitmap[] prev, Bitmap current, Bitmap[] next) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "song-carousel")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "轮播测试")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build();
        return MediaFrame.fromQueue(metadata, state, current, "dev.instrument.testplayer", "测试播放器",
                Arrays.asList(prev), Arrays.asList("上一首", "上上首", "上上上首"),
                Arrays.asList(next), Arrays.asList("下一首", "下下首", "下下下首"));
    }

    private static MediaFrame frame(String id, String title, Bitmap cover,
            Bitmap previous, Bitmap next) {
        return frame("dev.instrument.testplayer", id, title, cover, previous, next);
    }

    private static MediaFrame frame(String pkg, String id, String title, Bitmap cover,
            Bitmap previous, Bitmap next) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build();
        return new MediaFrame(metadata, state, cover, pkg, pkg,
                previous, previous == null ? null : "上一首", next,
                next == null ? null : "下一首");
    }

    private interface Pixel { boolean matches(int rgb); }

    private static Pixel greenPixel() {
        return rgb -> {
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            return g > 80 && g > r + 35 && g > b + 20;
        };
    }

    private static Pixel bluePixel() {
        return rgb -> {
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            return b > 95 && b > g + 35 && b > r + 40;
        };
    }

    private static Pixel amberPixel() {
        return rgb -> {
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            return r > 100 && g > 55 && r > b + 40 && g > b + 20;
        };
    }

    /** Near-neutral bright pixels: the silver CD, not the saturated mint cover or dark backdrop. */
    private static Pixel silverPixel() {
        return rgb -> {
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            return min > 70 && max - min < 42;
        };
    }

    private static Pixel mintPixel() {
        return rgb -> {
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            return g > 90 && g > r + 30 && b > r + 20 && g > b;
        };
    }

    private static Pixel magentaPixel() {
        return rgb -> {
            int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
            return r > 90 && b > 90 && r > g + 40 && b > g + 30;
        };
    }

    private static int count(Bitmap frame, float designCx, Pixel pixel) {
        return count(frame, designCx, AdjacentCovers.CARD_SIZE / 2f, pixel);
    }

    /**
     * Counts matching pixels in a column window centred on designCx. The carousel test passes a
     * narrow half-width so a smaller, farther card is measured without catching its neighbour.
     */
    private static int count(Bitmap frame, float designCx, float designHalf, Pixel pixel) {
        int cx = Math.round(designCx * SCALE);
        int half = Math.round(designHalf * SCALE);
        int top = Math.round(AdjacentCovers.TOP * SCALE);
        int bottom = Math.round((AdjacentCovers.TOP + AdjacentCovers.CARD_SIZE) * SCALE);
        int hits = 0;
        for (int x = cx - half + 2; x < cx + half - 2; x++) {
            for (int y = top + 2; y < bottom - 2; y++) {
                if (x < 0 || y < 0 || x >= frame.getWidth() || y >= frame.getHeight()) continue;
                if (pixel.matches(frame.getPixel(x, y) & 0xffffff)) hits++;
            }
        }
        return hits;
    }

    /** Deterministic 16-band frame so the verification screenshot shows the enlarged equaliser. */
    private static float[] livelyBands() {
        float[] bands = new float[16];
        for (int i = 0; i < bands.length; i++) {
            bands[i] = 0.18f + 0.7f * (float) Math.abs(Math.sin((i + 1) * .47));
        }
        return bands;
    }

    private static Bitmap solid(int color) {
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(color);
        return bitmap;
    }

    private static Bitmap settle(StudyScene scene, long from, long to) {
        Bitmap last = null;
        for (long at = from; at <= to; at += 100) {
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
        try { bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); }
        finally { out.close(); }
    }
}
