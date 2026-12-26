package dev.instrument.embracestudy;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/**
 * The 2026-12-14 rear-cover photo showed a cyan band of the manufacturer's own cluster above the
 * clock. The window was 1920x720 but anchored at y=40, so the top 40px were never covered.
 *
 * <p>These assertions pin the two things that make an opaque backdrop honest: the window starts at
 * 0,0 and spans the whole display, and the theme keeps its 8:3 design canvas inside whatever window
 * it gets.
 */
@RunWith(RobolectricTestRunner.class)
public class FullBackdropGeometryTest {

    @Test public void opaqueFillCoversTheWholeDisplayIncludingTheTopRow() {
        ProjectionPlacement fill = ProjectionPlacement.fill(1920, 720);
        assertEquals("The window must start at x=0", 0, fill.x);
        assertEquals("The window must start at y=0, or the car's own band shows above the clock",
                0, fill.y);
        assertEquals(1920, fill.width);
        assertEquals(720, fill.height);
        assertEquals("No part of the display may be left uncovered", 1920, fill.displayWidth);
        assertEquals(720, fill.viewportHeight);
        assertEquals("Nothing may hang past the bottom edge",
                fill.viewportHeight, fill.y + fill.height);
    }

    @Test public void historicalGeometryLeavesAStripOnAPanelTallerThan720() {
        // dashboardVerified caps the height at 720 and keeps y=40, so on any panel taller than 720
        // the top 40px stayed uncovered — which is how the car's own band survived above the clock.
        // On exactly 720 the y is clamped away, which is why the local tests looked clean.
        ProjectionPlacement legacy = ProjectionPlacement.dashboardVerified(1920, 760);
        assertEquals(720, legacy.height);
        assertEquals(40, legacy.y);
        assertEquals("The old window ended flush with the bottom, leaving the top strip exposed",
                760, legacy.y + legacy.height);
        assertTrue("So the historical geometry is not a valid opaque fill",
                legacy.y > 0 || legacy.height < legacy.viewportHeight);
    }

    @Test public void fillCoversATallerPanelToo() {
        ProjectionPlacement fill = ProjectionPlacement.fill(1920, 760);
        assertEquals(0, fill.y);
        assertEquals(760, fill.height);
        assertEquals(760, fill.viewportHeight);
    }

    @Test public void designCanvasIsExactlyTheWindowOnTheVehiclePanel() {
        assertArrayEquals("An 8:3 panel must render byte-identically to the verified build",
                new int[] {0, 0, 1920, 720}, StudyView.designBox(1920, 720));
    }

    @Test public void widerPanelGetsBlackMarginsInsteadOfAStretchedGauge() {
        int[] box = StudyView.designBox(2400, 720);
        assertEquals("Theme keeps its 8:3 height", 720, box[3]);
        assertEquals("Theme keeps its 8:3 width", 1920, box[2]);
        assertEquals("Margins are centred", 240, box[0]);
        assertEquals(0, box[1]);
        assertTrue("Both margins together fill the panel", box[0] * 2 + box[2] == 2400);
    }

    /**
     * 2026-12-14 second report: after the window was widened to cover the whole display, the gauges
     * appeared lower than before. The cause was re-centring the 720-high design on a 1080-high
     * panel (y went from 40 to 180). The theme must keep the vehicle-tuned anchor, not the centre.
     */
    @Test public void contentAnchorStaysAtTheTunedPositionOnATallPanel() {
        // This is the exact anchor ParkedProjectionOutput now passes to the view on a 1920x1080
        // presentation display: the historical dashboardVerified geometry, not a centred box.
        ProjectionPlacement anchor = ProjectionPlacement.dashboardVerified(1920, 1080);
        assertEquals(0, anchor.x);
        assertEquals("The gauges were tuned at y=40; re-centring pushed them to y=180", 40, anchor.y);
        assertEquals(1920, anchor.width);
        assertEquals(720, anchor.height);

        int[] centred = StudyView.designBox(1920, 1080);
        assertEquals("designBox alone would have moved the content down to y=180", 180, centred[1]);
        assertTrue("So the fixed anchor must win over the centred fallback",
                anchor.y < centred[1]);

        // The window itself still covers the whole 1080-high panel — black fill is unaffected.
        ProjectionPlacement window = ProjectionPlacement.fill(1920, 1080);
        assertEquals(1080, window.height);
        assertEquals(0, window.y);
    }

    @Test public void tallerPanelGetsBlackBandsAboveAndBelow() {
        int[] box = StudyView.designBox(1920, 1080);
        assertEquals(1920, box[2]);
        assertEquals(720, box[3]);
        assertEquals(180, box[1]);
        assertEquals(0, box[0]);
    }
}
