package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import java.io.File;
import java.io.FileOutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The user asked whether the cluster backdrop is really pure black. "Looks black" is not evidence:
 * the earlier translucent build also looked dark while the stock map was shining through. This test
 * measures the dominant colour of the rendered frame, so #000000 is proved by the pixel histogram
 * instead of by a constant in the source or by eyeballing a screenshot.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BackdropBlackTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void theDominantColourOfTheClusterFrameIsPureBlack() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap frame = null;
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setMedia(fixture(), 3000);
            scene.setLyrics(true, 3000);

            frame = Bitmap.createBitmap(1440, 540, Bitmap.Config.ARGB_8888);
            frame.eraseColor(0);
            for (long at = 3000; at <= 6000; at += 200) scene.draw(new Canvas(frame), 1440, 540, at);

            Map<Integer, Integer> histogram = histogram(frame);
            int total = 0;
            int darkestPercent = 0;
            StringBuilder top = new StringBuilder();
            int rank = 0;
            for (Map.Entry<Integer, Integer> entry : histogram.entrySet()) {
                total += entry.getValue();
                if (rank++ < 5) {
                    top.append(String.format("%06x=%d(%.1f%%) ", entry.getKey(), entry.getValue(),
                            100.0 * entry.getValue() / sampled(frame)));
                }
            }
            int black = histogram.getOrDefault(0x000000, 0);
            darkestPercent = (int) Math.round(100.0 * black / sampled(frame));
            System.out.println("[black] top=" + top);
            System.out.println("[black] pure #000000 share=" + darkestPercent + "% of "
                    + sampled(frame) + " sampled pixels");

            assertEquals("Backdrop must stay opaque", 0, transparent(frame));
            assertTrue("Pure black must be the dominant colour, was " + darkestPercent + "%: " + top,
                    darkestPercent > 55);
            int dominant = histogram.keySet().iterator().next();
            assertTrue("The most frequent colour must be #000000, was " + top + " dominant="
                    + String.format("%06x", dominant), dominant == 0x000000);
            int median = medianLuma(frame);
            System.out.println("[black] median luma=" + median + " corner="
                    + String.format("%08x", frame.getPixel(4, 4)) + " bottom="
                    + String.format("%08x", frame.getPixel(720, 534)));
            assertTrue("The frame must be genuinely dark, median luma=" + median, median < 12);
            assertEquals("Top-left corner sample", 0x000000, frame.getPixel(4, 4) & 0xffffff);
            assertEquals("Bottom edge sample", 0x000000, frame.getPixel(720, 534) & 0xffffff);
            save(frame, "cluster-backdrop-black.png");
        } finally {
            if (frame != null) frame.recycle();
            scene.dispose();
        }
    }

    private static MediaFrame fixture() {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-backdrop")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "测试曲目")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .putString("android.media.metadata.LYRIC", "[00:00.00]夜色渐深\n[00:04.00]第二句\n")
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build();
        return new MediaFrame(metadata, state, null, "dev.instrument.testplayer", "测试播放器");
    }

    private static int sampled(Bitmap frame) {
        return (frame.getWidth() / 2) * (frame.getHeight() / 2);
    }

    /** Colour histogram over every other pixel, ordered by frequency. */
    private static Map<Integer, Integer> histogram(Bitmap frame) {
        Map<Integer, Integer> raw = new LinkedHashMap<>();
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                int rgb = frame.getPixel(x, y) & 0xffffff;
                raw.merge(rgb, 1, Integer::sum);
            }
        }
        java.util.List<Map.Entry<Integer, Integer>> ordered =
                new java.util.ArrayList<>(raw.entrySet());
        ordered.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        Map<Integer, Integer> sorted = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> entry : ordered) sorted.put(entry.getKey(), entry.getValue());
        return sorted;
    }

    private static int medianLuma(Bitmap frame) {
        int[] buckets = new int[256];
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                int rgb = frame.getPixel(x, y);
                int luma = (int) (0.299 * ((rgb >> 16) & 255) + 0.587 * ((rgb >> 8) & 255)
                        + 0.114 * (rgb & 255));
                buckets[luma]++;
                count++;
            }
        }
        int seen = 0;
        for (int i = 0; i < 256; i++) {
            seen += buckets[i];
            if (seen * 2 >= count) return i;
        }
        return 255;
    }

    private static int transparent(Bitmap frame) {
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                if ((frame.getPixel(x, y) >>> 24) < 250) count++;
            }
        }
        return count;
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
    }
}
