package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import dev.instrument.recovered.EmbraceGeometry;

/**
 * Field report from the physical dashboard: the stock cluster keeps drawing its own rings, tick
 * labels and the big speed/rpm digits under our window. Two vehicle photos show that the reference
 * layout only paints a centred band and leaves both sides untouched, and that a scale - when one is
 * wanted - has to sit outside those digits, never on top of them. These tests pin the band layout,
 * the outside-scale geometry and the removal of the duplicate readouts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ParkedEdgeGaugeTest {

    @Test public void parkedProjectionDefaultsToTheCentreBandWithoutGaugesOrReadouts() throws Exception {
        StudyScene scene = scene(false);
        try {
            assertEquals(StudyScene.GAUGE_EDGE, scene.parkedGaugeMode());
            assertFalse("stock cluster already shows km/h and rpm", scene.parkedNumbersVisible());
            assertFalse("the band layout must not repaint the factory scale", scene.parkedGaugeArcVisible());
            assertEquals(StudyScene.BAND_LEFT, scene.artworkBandLeft(), .5f);
            assertEquals(StudyScene.BAND_RIGHT, scene.artworkBandRight(), .5f);
        } finally { scene.dispose(); }
    }

    @Test public void artworkStopsBeforeBothFactoryReadouts() throws Exception {
        StudyScene scene = scene(false);
        Bitmap cover = solid(0xff267eff), image = frame();
        try {
            scene.setMedia(media("blue", cover), 0);
            animate(scene, image, 0, 4000);
            // Factory speed sits around x=390 and rpm around x=1600 in 1920-space; both columns and
            // the outer bezel must stay completely untouched (fully transparent window).
            assertEquals("left bezel must stay clear", 0, image.getPixel(100, 360));
            assertEquals("left readout column must stay clear", 0, image.getPixel(390, 360));
            assertEquals("right readout column must stay clear", 0, image.getPixel(1600, 360));
            assertEquals("right bezel must stay clear", 0, image.getPixel(1820, 360));
            int centre = image.getPixel(960, 360);
            assertTrue("centre band must carry the blurred artwork: " + Integer.toHexString(centre),
                    (centre >>> 24) > 0);
            assertTrue("blue cover must leave the blue channel ahead: " + Integer.toHexString(centre),
                    (centre & 255) > ((centre >> 16) & 255));
        } finally { scene.dispose(); cover.recycle(); image.recycle(); }
    }

    @Test public void artworkBandFadesOutInsteadOfCuttingAHardRectangle() throws Exception {
        StudyScene scene = scene(false);
        Bitmap cover = solid(0xff267eff), image = frame();
        try {
            scene.setMedia(media("feather", cover), 0);
            animate(scene, image, 0, 4000);
            // Sample the backdrop at a row below the navigation card and above the song block,
            // where only the artwork band is painted. Alpha must climb monotonically from the
            // factory readout column into the band, then fall back to zero before the other one.
            int[] row = new int[1920];
            for (int x = 0; x < row.length; x++) row[x] = image.getPixel(x, 330) >>> 24;
            assertEquals("left bezel stays clear", 0, row[100]);
            assertEquals("left factory readout column stays clear", 0, row[390]);
            assertEquals("right factory readout column stays clear", 0, row[1600]);
            assertEquals("right bezel stays clear", 0, row[1820]);
            assertEquals("band seam must not be opaque", 0, row[(int) StudyScene.BAND_LEFT]);
            assertEquals("band seam must not be opaque", 0, row[(int) StudyScene.BAND_RIGHT - 1]);
            for (int x = (int) StudyScene.BAND_LEFT + 1; x < 960; x++)
                assertTrue("left edge alpha must not jump at x=" + x + ": " + row[x - 1]
                        + " -> " + row[x], row[x] >= row[x - 1]);
            for (int x = 961; x < (int) StudyScene.BAND_RIGHT; x++)
                assertTrue("right edge alpha must not jump at x=" + x + ": " + row[x - 1]
                        + " -> " + row[x], row[x] <= row[x - 1]);
            assertTrue("band core must stay tinted: " + Integer.toHexString(image.getPixel(960, 330)),
                    row[960] > 0);
        } finally { scene.dispose(); cover.recycle(); image.recycle(); }
    }

    @Test public void featheredBandKeepsTheArtworkTintAndTrackChanges() throws Exception {
        StudyScene scene = scene(false);
        Bitmap blue = solid(0xff267eff), red = solid(0xffff3b30), image = frame();
        try {
            scene.setMedia(media("blue", blue), 0);
            animate(scene, image, 0, 2600);
            int first = image.getPixel(960, 330);
            assertTrue((first & 255) > ((first >> 16) & 255));
            scene.setMedia(media("red", red), 3000);
            animate(scene, image, 3000, 5600);
            int second = image.getPixel(960, 330);
            assertTrue("a track change must repaint the feathered band: "
                    + Integer.toHexString(second), ((second >> 16) & 255) > (second & 255));
            assertEquals("edges stay clear after the track change", 0, image.getPixel(390, 330));
            assertEquals("edges stay clear after the track change", 0, image.getPixel(1600, 330));
        } finally { scene.dispose(); blue.recycle(); red.recycle(); image.recycle(); }
    }

    @Test public void outsideScaleHugsTheBezelAndPointsItsLabelsInward() {
        float outsideLeft = EmbraceGeometry.OUTSIDE.centerX(false) - EmbraceGeometry.OUTSIDE.radius;
        float outsideRight = EmbraceGeometry.OUTSIDE.centerX(true) + EmbraceGeometry.OUTSIDE.radius;
        float insetLeft = EmbraceGeometry.INSET.centerX(false) - EmbraceGeometry.INSET.radius;
        assertEquals("outside apex x", 170f, outsideLeft, .5f);
        assertEquals("outside right apex x", 1750f, outsideRight, .5f);
        assertTrue("the outside scale must sit further out than the inset one", outsideLeft < insetLeft);
        assertFalse("digits belong inside the scale, not outside it", EmbraceGeometry.OUTSIDE.labelsInside);
        // The dial must stay the original size: only the band may move vertically. A shorter span
        // or a shallower depth shrinks the radius and the whole scale visibly reads as "smaller"
        // on the car, which is exactly what the 0.6.40 rebuild did (radius 641 instead of 690.2).
        assertEquals("outside span", 440f, EmbraceGeometry.OUTSIDE.bottomY - EmbraceGeometry.OUTSIDE.topY, .5f);
        assertEquals("outside radius must match the original dial", 690.2f,
                EmbraceGeometry.OUTSIDE.radius, .5f);
        assertEquals("outside band top", 85f, EmbraceGeometry.OUTSIDE.topY, .5f);
        assertEquals("outside band bottom", 525f, EmbraceGeometry.OUTSIDE.bottomY, .5f);
        // The driver tuned dx -70 / dy -20 by hand on the car (2026-12-12) and that result is now
        // the shipped baseline. These four values are the baked-in outcome: folding the offsets
        // into the constant is what keeps a reinstall, or a cleared data directory, from
        // re-centring the scale. Re-adding the deltas at runtime would push it 70 px further out.
        assertEquals("numbers column left", 440f, EmbraceGeometry.OUTSIDE.leftNumberX, .5f);
        assertEquals("numbers row y", 280f, EmbraceGeometry.OUTSIDE.leftNumberY, .5f);
        assertEquals("numbers column right", 1480f, EmbraceGeometry.OUTSIDE.rightNumberX, .5f);
        assertEquals("numbers row y right", 280f, EmbraceGeometry.OUTSIDE.rightNumberY, .5f);
        // Ticks run inward from the apex, so even the longest one stays on screen.
        for (boolean right : new boolean[] {false, true})
            for (float fraction = 0; fraction <= 1; fraction += .1f) {
                float y = EmbraceGeometry.OUTSIDE.y(fraction, 0, right);
                float x = EmbraceGeometry.OUTSIDE.x(fraction, -26, right);
                assertTrue("arc y=" + y + " leaves the window", y >= 0 && y <= 720);
                assertTrue("tick x=" + x + " leaves the window", x >= 0 && x <= 1920);
            }
    }

    @Test public void gaugeModesSelectShellAndReadoutsIndependently() throws Exception {
        StudyScene scene = scene(false);
        try {
            scene.setParkedGaugeMode(StudyScene.GAUGE_OUTSIDE);
            assertEquals(EmbraceGeometry.OUTSIDE, scene.shellGeometry());
            assertTrue("outside mode draws its own scale", scene.parkedGaugeArcVisible());
            assertFalse("outside mode still leaves the digits to the cluster", scene.parkedNumbersVisible());
            assertEquals("outside mode keeps the centre band", StudyScene.BAND_LEFT,
                    scene.artworkBandLeft(), .5f);

            scene.setParkedGaugeMode(StudyScene.GAUGE_CLASSIC);
            assertEquals(EmbraceGeometry.INSET, scene.shellGeometry());
            assertTrue(scene.parkedGaugeArcVisible());
            assertTrue("classic mode asks for its own readouts", scene.parkedNumbersVisible());
            assertEquals("classic mode restores the full-frame atmosphere", 0f,
                    scene.artworkBandLeft(), .5f);
            assertEquals(1920f, scene.artworkBandRight(), .5f);

            scene.setParkedGaugeMode(StudyScene.GAUGE_OFF);
            assertFalse(scene.parkedGaugeArcVisible());
            assertFalse(scene.parkedNumbersVisible());
        } finally { scene.dispose(); }
    }

    @Test public void unknownModeFallsBackToTheCentreBand() throws Exception {
        StudyScene scene = scene(false);
        try {
            scene.setParkedGaugeMode(42);
            assertEquals(StudyScene.GAUGE_EDGE, scene.parkedGaugeMode());
            assertFalse(scene.parkedGaugeArcVisible());
            assertEquals(StudyScene.BAND_LEFT, scene.artworkBandLeft(), .5f);
        } finally { scene.dispose(); }
    }

    private StudyScene scene(boolean fitted) throws Exception {
        StudyScene result = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        result.setParkedPreview(true);
        result.setParkedFit(fitted);
        return result;
    }
    private MediaFrame media(String id, Bitmap cover) {
        return new MediaFrame(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Fixture / parked edge")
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
}
