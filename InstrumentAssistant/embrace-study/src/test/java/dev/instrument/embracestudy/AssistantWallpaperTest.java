package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AssistantWallpaperTest {
    private static final AssistantWallpaper.Source NONE = new AssistantWallpaper.Source() {
        @Override public Bitmap bundled() { return null; }
        @Override public Bitmap stored() { return null; }
    };

    @Test public void noSourcesStaysEmptyAndSwipesAreNoOps() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(AssistantWallpaper.PREFS, Context.MODE_PRIVATE)
                .edit().clear().apply();
        AssistantWallpaper wallpaper = new AssistantWallpaper(context, NONE);
        assertTrue(wallpaper.isEmpty());
        assertEquals(0, wallpaper.size());
        assertNull(wallpaper.current());
        assertNull(wallpaper.next());
        assertNull(wallpaper.previous());
        assertFalse(wallpaper.select(0));
    }

    @Test public void bundledAndCustomCycleWithWrapAroundAndPersistIndex() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(AssistantWallpaper.PREFS, Context.MODE_PRIVATE)
                .edit().clear().apply();
        AssistantWallpaper.Source two = new AssistantWallpaper.Source() {
            @Override public Bitmap bundled() { return Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888); }
            @Override public Bitmap stored() { return Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888); }
        };
        AssistantWallpaper wallpaper = new AssistantWallpaper(context, two);
        assertEquals(2, wallpaper.size());
        assertEquals(0, wallpaper.index());
        assertTrue(wallpaper.current().builtIn);
        assertFalse(wallpaper.next().builtIn); // wrapped to custom
        assertTrue(wallpaper.next().builtIn);  // wrapped back to built-in
        assertTrue(wallpaper.previous().builtIn == false);
        // persisted index is read back by a fresh instance
        AssistantWallpaper reopened = new AssistantWallpaper(context, two);
        assertEquals(1, reopened.index());
    }

    @Test public void bundledGalleryCyclesAllBuiltInsThenCustom() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(AssistantWallpaper.PREFS, Context.MODE_PRIVATE)
                .edit().clear().apply();
        AssistantWallpaper.Source gallery = new AssistantWallpaper.Source() {
            @Override public Bitmap bundled() {
                return Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888);
            }
            @Override public List<Bitmap> bundledGallery() {
                List<Bitmap> list = new ArrayList<>();
                for (int i = 0; i < 15; i++) {
                    list.add(Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888));
                }
                return list;
            }
            @Override public Bitmap stored() { return null; }
        };
        AssistantWallpaper wallpaper = new AssistantWallpaper(context, gallery);
        assertEquals(15, wallpaper.size());
        assertTrue(wallpaper.current().builtIn);
        // Walk all 15 built-ins and wrap back to the first without leaving the built-in range.
        for (int i = 0; i < 15; i++) {
            assertTrue(wallpaper.current().builtIn);
            assertTrue(wallpaper.next().builtIn);
        }
        assertEquals(0, wallpaper.index());
        // Persisted index survives a fresh instance over the full-size gallery.
        wallpaper.next(); wallpaper.next();
        AssistantWallpaper reopened = new AssistantWallpaper(context, gallery);
        assertEquals(2, reopened.index());
    }

    @Test public void importDownscalesSavesPrivateCopyAndSelectsIt() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(AssistantWallpaper.PREFS, Context.MODE_PRIVATE).edit().clear().apply();
        File stored = new File(context.getFilesDir(), AssistantWallpaper.PRIVATE_FILE);
        if (stored.exists()) assertTrue(stored.delete());
        AssistantWallpaper wallpaper = new AssistantWallpaper(context, NONE);
        Bitmap big = Bitmap.createBitmap(4000, 2000, Bitmap.Config.ARGB_8888);
        Bitmap bounded = wallpaper.importPicked(big);
        assertTrue(bounded.getWidth() <= AssistantWallpaper.MAX_SIDE);
        assertTrue(stored.exists());
        assertEquals(1, wallpaper.size());
        assertFalse(wallpaper.current().builtIn);
        assertTrue(wallpaper.restoreBundled());
        assertFalse(stored.exists());
        assertTrue(wallpaper.isEmpty());
    }

    @Test public void blurDownscalesAndDoesNotBleedFullyTransparentPixels() {
        Bitmap source = Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888);
        source.eraseColor(Color.TRANSPARENT);
        Bitmap blurred = AssistantWallpaper.blur(source);
        assertNotNull(blurred);
        assertTrue(blurred.getWidth() <= 384);
        assertEquals(0, blurred.getPixel(blurred.getWidth() / 2, blurred.getHeight() / 2));
    }

    @Test public void blurRejectsBadParameters() {
        try {
            AssistantWallpaper.blurArgb(new int[4], 2, 2, 0, 3);
            fail("expected rejection");
        } catch (IllegalArgumentException expected) { }
        try {
            AssistantWallpaper.blurArgb(new int[4], 2, 2, 4, 5);
            fail("expected rejection");
        } catch (IllegalArgumentException expected) { }
    }

    @Test public void evidenceDeclaresLocalOnlyScope() {
        Context context = RuntimeEnvironment.getApplication();
        AssistantWallpaper wallpaper = new AssistantWallpaper(context, NONE);
        String evidence = wallpaper.evidence();
        assertTrue(evidence.contains("wallpaper:"));
        assertTrue(evidence.contains("private_copy="));
    }
}
