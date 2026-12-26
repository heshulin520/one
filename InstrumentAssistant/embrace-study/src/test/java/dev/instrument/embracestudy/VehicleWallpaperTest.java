package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Head-unit wallpaper rules: the write goes through the public manager only, nothing is applied
 * without a picture, and the OEM theme surface is reported but never invoked.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VehicleWallpaperTest {

    private static Bitmap picture(int width, int height) {
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
    }

    @Test public void appliesSelectedPictureThroughThePublicManager() {
        Context context = RuntimeEnvironment.getApplication();
        Bitmap bitmap = picture(64, 32);
        assertEquals(VehicleWallpaper.Result.APPLIED, VehicleWallpaper.apply(context, bitmap));
        WallpaperManager manager = WallpaperManager.getInstance(context);
        assertNotNull("the system wallpaper must actually be written",
                org.robolectric.Shadows.shadowOf(manager).getBitmap(WallpaperManager.FLAG_SYSTEM));
    }

    @Test public void refusesWithoutAPictureAndLeavesWallpaperAlone() {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals(VehicleWallpaper.Result.NO_PICTURE, VehicleWallpaper.apply(context, null));
        Bitmap recycled = picture(8, 8);
        recycled.recycle();
        assertEquals("a recycled bitmap must never reach the launcher",
                VehicleWallpaper.Result.NO_PICTURE, VehicleWallpaper.apply(context, recycled));
    }

    @Test public void evidenceReportsThePublicPathAndZeroOemCalls() {
        String evidence = VehicleWallpaper.evidence(RuntimeEnvironment.getApplication());
        assertTrue(evidence.contains("system_wallpaper="));
        assertTrue(evidence.contains("oem_wallpaper_calls_invoked=0"));
        assertTrue("the report must state which OEM classes exist", evidence.contains("oneos_theme="));
    }

    @Test public void oemThemeSurfaceIsReportedWithoutAnyInvocation() {
        // The OEM classes are absent from this APK and from the JVM, so the honest report is
        // "absent" — and crucially no reflective call is attempted.
        String surface = VehicleWallpaper.themeSurface(RuntimeEnvironment.getApplication());
        assertEquals("absent", surface);
        assertNull(VehicleWallpaper.load(VehicleWallpaper.THEME_MANAGER,
                RuntimeEnvironment.getApplication()));
    }

    @Test public void signatureRenderingStaysReadable() throws Exception {
        java.lang.reflect.Method method =
                VehicleWallpaper.class.getDeclaredMethod("signature", java.lang.reflect.Method.class);
        method.setAccessible(true);
        String text = (String) method.invoke(null, VehicleWallpaper.class
                .getDeclaredMethod("apply", Context.class, Bitmap.class));
        assertEquals("apply(Context,Bitmap)", text);
    }
}
