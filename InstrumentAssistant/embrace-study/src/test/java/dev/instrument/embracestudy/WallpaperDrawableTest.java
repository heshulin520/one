package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Verifies the wallpaper background is actually blurred before it is painted. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class WallpaperDrawableTest {

    private static Bitmap photo() {
        Bitmap bitmap = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.rgb(40, 120, 200));
        return bitmap;
    }

    @Test public void setBlursThePhotoAndPaintsTheDownscaledCopy() {
        WallpaperDrawable drawable = new WallpaperDrawable(0xa0000000);
        Bitmap source = photo();
        drawable.set(source);

        assertTrue(drawable.isBlurEnabled());
        Bitmap painted = drawable.displayed();
        assertNotNull(painted);
        assertNotSame(source, painted);
        assertTrue("blurred copy must be downscaled", painted.getWidth() <= 384);
        assertSame("original is still tracked for re-apply", source, drawable.get());
    }

    @Test public void disablingBlurPaintsTheOriginalPhoto() {
        WallpaperDrawable drawable = new WallpaperDrawable(0xa0000000);
        Bitmap source = photo();
        drawable.set(source);
        drawable.setBlurEnabled(false);

        assertFalse(drawable.isBlurEnabled());
        assertSame(source, drawable.displayed());
    }

    @Test public void reApplyingTheSamePhotoReusesTheBlurredCopy() {
        WallpaperDrawable drawable = new WallpaperDrawable(0xa0000000);
        Bitmap source = photo();
        drawable.set(source);
        Bitmap first = drawable.displayed();
        drawable.set(source);

        assertSame("blur must not be recomputed for an unchanged source", first, drawable.displayed());
    }

    @Test public void clearingThePhotoLeavesNothingToPaintAndDrawDoesNotCrash() {
        WallpaperDrawable drawable = new WallpaperDrawable(0xa0000000);
        drawable.set(photo());
        drawable.set(null);

        assertNull(drawable.displayed());
        drawable.setBounds(0, 0, 1920, 720);
        drawable.draw(new Canvas(Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888)));
    }

    @Test public void recycledSourceIsIgnoredInsteadOfCrashing() {
        WallpaperDrawable drawable = new WallpaperDrawable(0xa0000000);
        Bitmap source = photo();
        source.recycle();
        drawable.set(source);

        assertNull(drawable.get());
        assertNull(drawable.displayed());
    }
}
