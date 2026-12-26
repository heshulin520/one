package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import dev.instrument.recovered.EmbraceCenter;
import dev.instrument.recovered.EmbraceGeometry;

/** Pixel regression for the Ultra-inspired blue/red sport accents; no data or geometry moves. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SportClusterAccentTest {
    @Test public void dualSportArcsTintBlueLeftAndRedRightWithoutChangingGeometry() throws Exception {
        assertEquals(170f, EmbraceGeometry.OUTSIDE.leftX, .01f);
        assertEquals(1480f, EmbraceGeometry.OUTSIDE.rightNumberX, .01f);
        assertEquals(450, StudyScene.CLUSTER_LIGHT_LEFT);
        StudyScene scene = scene(false);
        Bitmap image = frame();
        Bitmap cover = solid(0xff808080);
        try {
            scene.setMedia(media("neutral", cover), 0);
            animate(scene, image, 0, 4000);
            EmbraceGeometry geometry = EmbraceGeometry.INSET;
            float speed = 96f / 260f;
            float rpm = 3400f / 8000f;
            int left = arcPixel(image, geometry, speed - .08f, false);
            int right = arcPixel(image, geometry, rpm - .08f, true);
            assertTrue("Speed sweep should be blue-dominant: " + Integer.toHexString(left),
                    (left & 255) > ((left >> 16) & 255) + 40);
            assertTrue("Rpm sweep should be red-dominant: " + Integer.toHexString(right),
                    ((right >> 16) & 255) > (right & 255) + 40);
            save(image, "sport-dual-arcs.png");
        } finally { scene.dispose(); image.recycle(); cover.recycle(); }
    }

    @Test public void chamferedFrameHugsTheCoverWithoutCrowdingCapsuleOrGearRow() throws Exception {
        float left = SportFrameAccent.leftEdge(EmbraceCenter.stageTop(), EmbraceCenter.stageBottom());
        float stageHalf = (EmbraceCenter.stageBottom() - EmbraceCenter.stageTop()) / 2f;
        float right = SportFrameAccent.STAGE_CX + stageHalf + SportFrameAccent.CLEARANCE;
        float top = EmbraceCenter.stageTop() - SportFrameAccent.CLEARANCE;
        // Capsule longest row ends at CLUSTER_LIGHT_LEFT + MAX_ROW_RIGHT(288) = 738.
        assertTrue("Accent frame must stay clear of the traffic capsule", left >= 450 + 288 + 10);
        assertTrue("Accent bar must stay below the factory gear row",
                top - 6f >= EmbraceCenter.gearRowSafeY());
        StudyScene scene = scene(true);
        Bitmap image = frame();
        Bitmap cover = solid(0xff808080);
        try {
            ThemeViewport viewport = ThemeViewport.of(1920, 720, true, 1f);
            int bx = Math.round(viewport.x + left * viewport.scale);
            int rx = Math.round(viewport.x + right * viewport.scale);
            int by = Math.round(viewport.y + (top + 27) * viewport.scale);
            scene.setMedia(media("neutral", cover), 0);
            animate(scene, image, 0, 4000);
            int blue = image.getPixel(bx, by);
            int red = image.getPixel(rx, by);
            assertTrue("Left chamfer should be blue: " + Integer.toHexString(blue),
                    (blue & 255) > ((blue >> 16) & 255) + 40);
            assertTrue("Right chamfer should be red: " + Integer.toHexString(red),
                    ((red >> 16) & 255) > (red & 255) + 40);
            // The split top bar must sit on the same edge as the corner arms; a 6px step here
            // is what made the outer outline look misaligned around the cover.
            int topY = Math.round(viewport.y + top * viewport.scale);
            int leftBar = image.getPixel(Math.round(viewport.x + (left + 72f) * viewport.scale), topY);
            int rightBar = image.getPixel(Math.round(viewport.x + (right - 72f) * viewport.scale), topY);
            assertTrue("Left top bar must align with the corner arm: " + Integer.toHexString(leftBar),
                    (leftBar & 255) > ((leftBar >> 16) & 255) + 40);
            assertTrue("Right top bar must align with the corner arm: " + Integer.toHexString(rightBar),
                    ((rightBar >> 16) & 255) > (rightBar & 255) + 40);
            save(image, "sport-angular-frame.png");
            scene.setLyrics(true, 4000);
            animate(scene, image, 4000, 4500);
            int hiddenBlue = image.getPixel(bx, by);
            int hiddenRed = image.getPixel(rx, by);
            assertTrue("Lyrics mode must hide the angular frame",
                    Math.abs((hiddenBlue & 255) - ((hiddenBlue >> 16) & 255)) <= 30
                    && Math.abs(((hiddenRed >> 16) & 255) - (hiddenRed & 255)) <= 30);
        } finally { scene.dispose(); image.recycle(); cover.recycle(); }
    }

    private static int arcPixel(Bitmap image, EmbraceGeometry geometry, float fraction, boolean right) {
        return image.getPixel(Math.round(geometry.x(fraction, 0, right)),
                Math.round(geometry.y(fraction, 0, right)));
    }

    private StudyScene scene(boolean parked) throws Exception {
        StudyScene result = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        result.setParkedPreview(parked);
        result.setParkedFit(parked);
        return result;
    }
    private MediaFrame media(String id, Bitmap cover) {
        return new MediaFrame(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Sport theme fixture")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "API28 fixture")
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover).build(), null);
    }
    private Bitmap solid(int color) {
        Bitmap result = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        result.eraseColor(color);
        return result;
    }
    private Bitmap frame() { return Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888); }
    private void animate(StudyScene scene, Bitmap image, long from, long until) {
        for (long time = from; time <= until; time += 40)
            scene.draw(new Canvas(image), 1920, 720, time);
    }
    private void save(Bitmap image, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(System.getProperty("study.screenshots"), name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }
}
