package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowDisplayManager;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ProjectionPlacementTest {
    @Test public void boundedPixelPlacementUsesUpperAreaInsteadOfLogicalScreenCenter() {
        ProjectionPlacement p = ProjectionPlacement.top(1920, 1080);
        assertEquals(600, p.width);
        assertEquals(140, p.height);
        assertEquals(660, p.x);
        assertEquals(40, p.y);
        assertEquals(290, p.centered(true).y);
        assertEquals(470, p.centered(false).y);
    }

    @Test public void smallScreensAndOversizedMovesRemainInsideChosenViewport() {
        for (int[] size : new int[][] {{1024, 274}, {1920, 1080}, {1, 1}, {100, 50}}) {
            ProjectionPlacement p = ProjectionPlacement.top(size[0], size[1]).centered(true);
            for (int delta : new int[] {-10000, 10000, Integer.MIN_VALUE, Integer.MAX_VALUE}) {
                ProjectionPlacement moved = p.move(delta, delta);
                assertTrue(moved.x >= 0 && moved.y >= 0);
                assertTrue(moved.x + moved.width <= size[0]);
                assertTrue(moved.y + moved.height <= moved.viewportHeight);
            }
        }
    }

    @Test public void invalidDisplayDimensionsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> ProjectionPlacement.top(0, 1080));
        assertThrows(IllegalArgumentException.class, () -> ProjectionPlacement.top(1920, -1));
    }

    @Test public void highDensityDisplayUsesPixelsAndStaysAdjustableUntilManualStop() {
        int id = ShadowDisplayManager.addDisplay("w960dp-h540dp-xhdpi", 2);
        android.view.Display display = RuntimeEnvironment.getApplication()
                .getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id);
        Shadows.shadowOf(display).setFlags(android.view.Display.FLAG_PRESENTATION);
        ParkedProjectionOutput output = new ParkedProjectionOutput(RuntimeEnvironment.getApplication(), () -> {});
        try {
            assertTrue(output.start(id, true));
            WindowManager.LayoutParams attrs = output.presentation().getWindow().getAttributes();
            assertEquals(Gravity.TOP | Gravity.LEFT, attrs.gravity);
            assertEquals(600, attrs.width);
            assertEquals(140, attrs.height);
            assertEquals(40, attrs.y);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(14));
            assertTrue(output.preset(1));
            assertEquals(290, output.placement().y);
            assertTrue(output.move(0, -40));
            assertEquals(250, output.placement().y);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            assertTrue(output.isShowing());
            assertTrue(output.move(0, -40));
            assertEquals(210, output.placement().y);
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }

    @Test public void visualFeedbackRecordsGeometryButDoesNotClaimNormalThemeOutput() throws Exception {
        int id = ShadowDisplayManager.addDisplay("w1920dp-h1080dp-mdpi", 2);
        android.content.Context context = RuntimeEnvironment.getApplication();
        Shadows.shadowOf(context.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(id))
                .setFlags(android.view.Display.FLAG_PRESENTATION);
        ParkedProjectionOutput output = new ParkedProjectionOutput(context, () -> {});
        try {
            assertTrue(output.start(id, true));
            output.visualResult(true);
            org.json.JSONArray entries = AssistantEvidence.projections(context);
            org.json.JSONObject last = entries.getJSONObject(entries.length() - 1);
            assertEquals("user_reports_card_visible_only", last.getString("outcome"));
            assertFalse(last.getBoolean("normal_instrument_output_verified"));
            assertFalse(output.isShowing());
        } finally { output.close(); ShadowDisplayManager.removeDisplay(id); }
    }
}
