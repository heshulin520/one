package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Local proof for the "cluster only shows our projection, the stock map must not shine through"
 * requirement. The cluster compositor takes the raw surface pixels, so the only thing that matters
 * is whether the drawn frame is fully opaque. These tests render the real scene off-device and
 * inspect the produced pixels instead of trusting a boolean flag.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class OpaqueBackdropTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void opaqueFillLeavesNoTransparentPixelForTheMapToShowThrough() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            Bitmap frame = draw(scene, 1440, 540, 4000);
            try {
                int holes = transparent(frame);
                System.out.println("[ob] opaque-on holes=" + holes + " samples=" + samples(frame));
                assertEquals("Every frame pixel must be opaque: holes=" + holes + " samples=" + samples(frame),
                        0, holes);
                int darkest = 255;
                int brightest = 0;
                for (int y = 20; y < 540; y += 40) {
                    for (int x = 20; x < 1440; x += 40) {
                        int rgb = frame.getPixel(x, y) & 0xffffff;
                        darkest = Math.min(darkest, rgb);
                        brightest = Math.max(brightest, rgb);
                    }
                }
                // The gauges and lyrics are legitimately bright; what must hold is that the field
                // around them is the black backdrop, so no map strokes can survive underneath.
                int[][] corners = {{6, 6}, {1434, 534}, {6, 534}, {1434, 6}, {720, 4}};
                for (int[] corner : corners) {
                    int rgb = frame.getPixel(corner[0], corner[1]) & 0xffffff;
                    assertTrue("Backdrop must be black at " + corner[0] + "," + corner[1]
                                    + " but found #" + String.format("%06x", rgb),
                            ((rgb >> 16) & 255) < 0x28 && ((rgb >> 8) & 255) < 0x28 && (rgb & 255) < 0x28);
                }
                assertTrue("Scene content must still be painted on top of the backdrop", brightest > 0x404040);
                save(frame, "cluster-opaque-on.png");
            } finally { frame.recycle(); }
        } finally { scene.dispose(); }
    }

    @Test public void releasingTheToggleRestoresTheTransparentComposite() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(false);
            Bitmap frame = draw(scene, 1440, 540, 4000);
            try {
                int holes = transparent(frame);
                int total = (1440 / 2) * (540 / 2);
                System.out.println("[ob] opaque-off holes=" + holes + "/" + total + " samples=" + samples(frame));
                assertTrue("Unchecked must keep the historical see-through window: holes=" + holes + "/" + total,
                        holes > total * 8 / 10);
                save(frame, "cluster-opaque-off.png");
            } finally { frame.recycle(); }
        } finally { scene.dispose(); }
    }

    @Test public void projectionOutputAlwaysKeepsTheSolidPictureEvenWhenAskedToBeTransparent() throws Exception {
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue("Opaque backdrop is the default for a cluster projection", output.opaqueBackdrop());
            // 2026-12-15: the driver asked for a solid picture. A caller (or a stale preference)
            // asking for a translucent window must be ignored, so nothing can make the map show
            // through the projection again.
            output.setOpaqueBackdrop(false);
            assertTrue("A translucent request must be ignored: the projection stays a solid picture",
                    output.opaqueBackdrop());
            output.setOpaqueBackdrop(true);
            assertTrue(output.opaqueBackdrop());
        } finally { output.close(); }
    }

    private static Bitmap draw(StudyScene scene, int width, int height, long elapsed) {
        Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        frame.eraseColor(0);
        scene.draw(new Canvas(frame), width, height, elapsed);
        return frame;
    }

    /** Number of pixels the compositor would let the underlying map through. */
    private static int transparent(Bitmap frame) {
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                if ((frame.getPixel(x, y) >>> 24) < 250) count++;
            }
        }
        return count;
    }

    private static String samples(Bitmap frame) {
        StringBuilder text = new StringBuilder();
        int[][] points = {{10, 10}, {720, 270}, {1430, 530}, {720, 20}, {20, 520}};
        for (int[] point : points) {
            text.append(String.format("%08x@%d,%d ", frame.getPixel(point[0], point[1]), point[0], point[1]));
        }
        return text.toString();
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
    }
}
