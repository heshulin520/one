package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.widget.Spinner;
import android.view.View;
import android.view.ViewGroup;
import dev.instrument.recovered.CoverPixels;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ParkedFitTest {
    @Test public void geometryLeavesTopBottomAndSideReservesWithoutChangingAspect() {
        ThemeViewport full = ThemeViewport.of(1920, 720, true);
        assertEquals(211.2, full.x, .01);
        assertEquals(108, full.y, .01);
        assertEquals(1497.6, full.width, .01);
        assertEquals(561.6, full.height, .01);
        for (int[] size : new int[][] {{1024, 274}, {960, 360}, {720, 1280}, {1, 1}}) {
            ThemeViewport p = ThemeViewport.of(size[0], size[1], true);
            assertTrue(p.x >= 0 && p.y >= 0);
            assertTrue(p.x + p.width <= size[0] + .001);
            assertTrue(p.y + p.height <= size[1] + .001);
            assertEquals(1920f / 720, p.width / p.height, .001);
        }
        assertEquals(1, ThemeViewport.of(1920, 720, false).scale, 0);
    }

    @Test public void defaultIsVerifiedFullWidthRecipeAndDoesNotAutostartOrRequestData() {
        try (var controller = Robolectric.buildActivity(ParkedProjectionActivity.class).setup()) {
            ParkedProjectionActivity page = controller.get();
            Spinner modes = spinner(page.findViewById(android.R.id.content));
            assertNotNull(modes);
            // Default is the only geometry ever confirmed visible on the physical dashboard
            // (0.6.10: full width, y=40, no 78% inset), not the preferred-looking inset fit.
            assertEquals(5, modes.getSelectedItemPosition());
            assertTrue(modes.getSelectedItem().toString().contains("已验证配方"));
            assertFalse(page.output().isShowing());
            assertNull(page.output().themeView());
        }
    }

    @Test public void fittedThemeHasTransparentHeaderFooterAndSharpSmallerCover() throws Exception {
        StudyScene scene = scene();
        Bitmap cover = solid(0xffff6626), image = frame();
        try {
            scene.setMedia(media("orange", cover), 0);
            animate(scene, image, 0, 4000);
            for (int y : new int[] {0, 40, 100, 675, 719})
                for (int x = 0; x < 1920; x += 7) assertEquals("Reserve " + x + "/" + y, 0, image.getPixel(x, y));
            assertEquals(0, image.getPixel(100, 360));
            assertEquals(0, image.getPixel(1800, 360));
            int center = image.getPixel(960, 380);
            assertTrue(((center >> 16) & 255) > 200);
            assertTrue((center >>> 24) > 200);
            save(image, "parked-fit-orange.png");
        } finally { scene.dispose(); cover.recycle(); image.recycle(); }
    }

    @Test public void softBackdropBlursDetailDarkensAndHasNoHardRectangularEdge() {
        int[] raw = new int[4096];
        for (int y = 0; y < 64; y++)
            for (int x = 0; x < 64; x++) raw[y * 64 + x] = (x + y) % 2 == 0 ? 0xffeeeeee : 0xff222222;
        Bitmap blurred = Bitmap.createBitmap(CoverPixels.blurredBackground(raw), 64, 64, Bitmap.Config.ARGB_8888);
        ParkedBackdrop backdrop = new ParkedBackdrop();
        Bitmap image = frame();
        try {
            backdrop.update(blurred, 0xffaaaaaa, 0);
            backdrop.draw(new Canvas(image), 1000, 1);
            int inside = image.getPixel(700, 345), neighbor = image.getPixel(703, 345);
            assertTrue((inside >>> 24) > 100);
            assertTrue((inside & 255) < 140);
            assertTrue(Math.abs((inside & 255) - (neighbor & 255)) < 10);
            assertEquals(0, image.getPixel(419, 345));
            assertTrue((image.getPixel(421, 345) >>> 24) < 10);
            assertEquals(0, image.getPixel(700, 89));
        } finally { backdrop.dispose(); blurred.recycle(); image.recycle(); }
    }

    @Test public void backgroundAndAccentFollowBlueOrangeArtworkWithoutMovingGauges() throws Exception {
        StudyScene scene = scene();
        Bitmap blue = solid(0xff267eff), orange = solid(0xffff6626), image = frame();
        try {
            scene.setMedia(media("blue", blue), 0);
            animate(scene, image, 0, 4000);
            // Probe the backdrop glow above the plate, not a fixed point beside it: after a track
            // change the previous artwork is now drawn as a real enlarged side card, so a point at
            // (700,380) would read that card instead of the cover-tinted background.
            int first = strongestHue(image);
            assertTrue((first & 255) > ((first >> 16) & 255) + 30);
            assertTrue((scene.accentColor() & 255) > ((scene.accentColor() >> 16) & 255));
            save(image, "parked-fit-blue.png");
            scene.setMedia(media("orange", orange), 4000);
            animate(scene, image, 4000, 7000);
            int second = strongestHue(image);
            assertTrue(((second >> 16) & 255) > (second & 255) + 30);
            assertTrue(((scene.accentColor() >> 16) & 255) > (scene.accentColor() & 255));
            assertTrue(scene.isInset());
            scene.setLyrics(true, 7000);
            animate(scene, image, 7000, 8500);
            assertEquals(0, image.getPixel(960, 50));
            save(image, "parked-fit-lyrics.png");
            try (java.io.InputStream input = RuntimeEnvironment.getApplication().getAssets().open("demo-cover.jpg")) {
                Bitmap photo = android.graphics.BitmapFactory.decodeStream(input);
                try {
                    scene.setLyrics(false, 8500);
                    scene.setMedia(media("licensed-artwork-fixture", photo), 8500);
                    animate(scene, image, 8500, 11500);
                    save(image, "parked-fit-artwork.png");
                } finally { photo.recycle(); }
            }
        } finally { scene.dispose(); blue.recycle(); orange.recycle(); image.recycle(); }
    }

    @Test public void missingArtworkImmediatelyClearsColoredBackdropAndEventuallyNeutralizesAccent() throws Exception {
        StudyScene scene = scene();
        Bitmap cover = solid(0xff267eff), image = frame();
        try {
            scene.setMedia(media("blue", cover), 0);
            animate(scene, image, 0, 4000);
            assertTrue((image.getPixel(700, 380) >>> 24) > 0);
            scene.setMedia(media("missing", null), 4000);
            scene.draw(new Canvas(image), 1920, 720, 4001);
            assertEquals(0, image.getPixel(700, 380));
            animate(scene, image, 4040, 7000);
            int accent = scene.accentColor();
            assertTrue(Math.abs((accent & 255) - ((accent >> 16) & 255)) <= 3);
            assertEquals(0, image.getPixel(700, 380));
        } finally { scene.dispose(); cover.recycle(); image.recycle(); }
    }

    private StudyScene scene() throws Exception {
        StudyScene result = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        result.setParkedPreview(true);
        result.setParkedFit(true);
        return result;
    }
    private MediaFrame media(String id, Bitmap cover) {
        return new MediaFrame(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, id)
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Fixture / not live music")
                .putString("android.media.metadata.LYRIC", "[00:00.00]API28 fixture")
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover).build(), null);
    }
    private Bitmap solid(int color) {
        Bitmap result = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        result.eraseColor(color);
        return result;
    }
    /**
     * Most saturated backdrop pixel in the glow band above the centre plate. Stays clear of the
     * enlarged queue cards (which sit lower and to the sides) and of the header/thumbnail row.
     */
    private static int strongestHue(Bitmap image) {
        int best = 0, bestScore = -1;
        for (int y = 176; y <= 214; y++) {
            for (int x = 700; x <= 1220; x += 2) {
                int c = image.getPixel(x, y);
                int r = (c >> 16) & 255, b = c & 255;
                int score = Math.abs(r - b);
                if (score > bestScore) { bestScore = score; best = c; }
            }
        }
        return best;
    }

    private Bitmap frame() { return Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888); }
    private void animate(StudyScene scene, Bitmap image, long from, long until) {
        // Monotonic calls preserve the actual palette/transition clock.
        for (long time = from; time <= until; time += 40)
            scene.draw(new Canvas(image), 1920, 720, time);
    }
    private void save(Bitmap image, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(System.getProperty("study.screenshots"), name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }
    private Spinner spinner(View view) {
        if (view instanceof Spinner) return (Spinner) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Spinner result = spinner(group.getChildAt(i));
                if (result != null) return result;
            }
        }
        return null;
    }
}
