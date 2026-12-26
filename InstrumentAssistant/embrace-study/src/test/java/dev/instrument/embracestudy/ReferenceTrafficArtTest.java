package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Pixel-faithful regression for the literal "红绿灯领航" v3.1.0 art copied into the app assets:
 * theAPK ships the lit disc + white arrow bitmaps and the hollow seven-segment TTF. These checks
 * make sure production actually uses those assets, that a lamp draws an arrow only for the lane
 * direction it actually reported (an unknown lane keeps its disc but no invented arrow), and that
 * the two-line junction
 * text matches the reference wording ("260m 右转" / "文一西路") without our own prefix.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ReferenceTrafficArtTest {

    private static int whitePixels(Bitmap b, int x0, int y0, int x1, int y1) {
        int[] px = new int[(x1 - x0) * (y1 - y0)];
        b.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0);
        int n = 0;
        for (int c : px) if ((c & 0xffffff) > 0xf2f2f2) n++;
        return n;
    }

    /** Counts only near-pure white: a glossy green/red disc highlight is not an arrow. */
    private static int pureWhitePixels(Bitmap b, int x0, int y0, int x1, int y1) {
        int[] px = new int[(x1 - x0) * (y1 - y0)];
        b.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0);
        int n = 0;
        for (int c : px) {
            int r = (c >> 16) & 255, g = (c >> 8) & 255, blue = c & 255;
            int max = Math.max(r, Math.max(g, blue)), min = Math.min(r, Math.min(g, blue));
            if (r >= 250 && g >= 250 && blue >= 250 && max - min <= 4) n++;
        }
        return n;
    }

    private static int coloredPixels(Bitmap b, int x0, int y0, int x1, int y1, int rgb, int tol) {
        int[] px = new int[(x1 - x0) * (y1 - y0)];
        b.getPixels(px, 0, x1 - x0, x0, y0, x1 - x0, y1 - y0);
        int n = 0;
        for (int c : px) {
            int d = Math.abs((c & 0xff) - (rgb & 0xff))
                    + Math.abs(((c >> 8) & 0xff) - ((rgb >> 8) & 0xff))
                    + Math.abs(((c >> 16) & 0xff) - ((rgb >> 16) & 0xff));
            if (d <= tol) n++;
        }
        return n;
    }

    @Test public void productionLoadsTheReferenceDiscAndDigitalFontAssets() {
        TrafficLightBadge badge = new TrafficLightBadge(RuntimeEnvironment.getApplication().getAssets());
        assertTrue("the bundled reference WebP/PNG art must be used on the cluster",
                badge.usesExactAssets());
    }

    /**
     * A group reported as "left, unknown, unknown" must NOT become "left, left, left". Only the
     * lamp that actually reported a lane direction gets an arrow; the two unknown lamps keep their
     * disc and countdown but draw no invented arrow — otherwise the cluster hides the real lanes
     * and shows the same left arrow on every light.
     */
    @Test public void unknownLanesKeepTheirDiscButNeverBorrowAnotherLanesArrow() {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 97, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 24, -1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.YELLOW, 12, -1));
            TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
            TrafficLightBadge badge = new TrafficLightBadge(RuntimeEnvironment.getApplication().getAssets());
            badge.drawCompact(new Canvas(frame), group, null, 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP, true);

            int left = StudyScene.CLUSTER_LIGHT_LEFT;
            int cy = StudyScene.CLUSTER_LIGHT_TOP + TrafficLightBadge.CARD_H / 2;
            // infoAbove layout: pad=10, uniform slot=84, gap=6, disc r=20.
            int[] centres = {left + 30, left + 120, left + 210};
            int firstArrow = pureWhitePixels(frame, centres[0] - 14, cy - 14, centres[0] + 14, cy + 14);
            int secondArrow = pureWhitePixels(frame, centres[1] - 14, cy - 14, centres[1] + 14, cy + 14);
            int thirdArrow = pureWhitePixels(frame, centres[2] - 14, cy - 14, centres[2] + 14, cy + 14);
            assertTrue("the reported left lane must keep its white arrow", firstArrow > 60);
            assertEquals("an unreported lane must not borrow the left arrow", 0, secondArrow);
            assertEquals("an unreported lane must not borrow the left arrow", 0, thirdArrow);
            assertTrue("first disc must stay reference red",
                    coloredPixels(frame, centres[0] - 16, cy - 16, centres[0] + 16, cy + 16,
                            TrafficLightBadge.SIGNAL_RED, 100) > 100);
            assertTrue("second disc must stay reference green",
                    coloredPixels(frame, centres[1] - 16, cy - 16, centres[1] + 16, cy + 16,
                            TrafficLightBadge.SIGNAL_GREEN, 100) > 100);
        } finally { frame.recycle(); }
    }

    @Test public void demoAndWaitingModesShowTheFullThreeDirectionCapsule() {
        // The head unit has never delivered 80194 in the collected evidence. In that state the
        // badge must still reproduce the reference multi-direction float (left/straight/right),
        // never collapse to one dot. DEMO is a labelled simulation; WAITING stays phase-neutral.
        for (TrafficLightCountdown state : new TrafficLightCountdown[] {
                TrafficLightCountdown.waiting(),
                TrafficLightCountdown.waiting().next(1000) }) {
            Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
            try {
                frame.eraseColor(0xff000000);
                TrafficLightBadge badge = new TrafficLightBadge(
                        RuntimeEnvironment.getApplication().getAssets());
                badge.drawCompact(new Canvas(frame), state, null, 1000, 1,
                        StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP, true);
                int cy = StudyScene.CLUSTER_LIGHT_TOP + TrafficLightBadge.CARD_H / 2;
                int[] centres = {StudyScene.CLUSTER_LIGHT_LEFT + 30,
                        StudyScene.CLUSTER_LIGHT_LEFT + 120,
                        StudyScene.CLUSTER_LIGHT_LEFT + 210};
                for (int i = 0; i < centres.length; i++) {
                    assertTrue("state " + state.mode + " direction " + i
                                    + " must keep a white reference arrow",
                            whitePixels(frame, centres[i] - 13, cy - 13,
                                    centres[i] + 13, cy + 13) > 40);
                }
            } finally { frame.recycle(); }
        }
    }

    @Test public void inlineDistanceIsDroppedWhenTheGuidanceLinesAreAlreadyPrintedAbove() {
        // The lamp pitch is identical for one, two and three slots; only the capsule width grows.
        assertEquals(156, TrafficLightBadge.referenceWidth(1, true));
        assertEquals(104, TrafficLightBadge.referenceWidth(1, false));
        assertEquals(234, TrafficLightBadge.referenceWidth(2, true));
        assertEquals(194, TrafficLightBadge.referenceWidth(2, false));
        assertEquals(284, TrafficLightBadge.referenceWidth(3, false));
        assertEquals(72, TrafficLightBadge.SLOT_W_WITH_DISTANCE);
        assertEquals(84, TrafficLightBadge.SLOT_W_WITHOUT_DISTANCE);
    }

    @Test public void everyLampUsesTheSameDiscAndCountdownGeometry() {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 20, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 20, 2));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 20, 3));
            TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
            TrafficLightBadge badge = new TrafficLightBadge(RuntimeEnvironment.getApplication().getAssets());
            frame.eraseColor(0xff000000);
            badge.drawCompact(new Canvas(frame), group, null, 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP, true);
            int cy = StudyScene.CLUSTER_LIGHT_TOP + TrafficLightBadge.CARD_H / 2;
            int[] centres = {StudyScene.CLUSTER_LIGHT_LEFT + 30,
                    StudyScene.CLUSTER_LIGHT_LEFT + 120, StudyScene.CLUSTER_LIGHT_LEFT + 210};
            int[] counts = new int[centres.length];
            for (int i = 0; i < centres.length; i++) {
                counts[i] = coloredPixels(frame, centres[i] - 20, cy - 20,
                        centres[i] + 20, cy + 20, TrafficLightBadge.SIGNAL_RED, 120);
                assertTrue("uniform lamp " + i + " must be painted", counts[i] > 100);
            }
            int min = Math.min(counts[0], Math.min(counts[1], counts[2]));
            int max = Math.max(counts[0], Math.max(counts[1], counts[2]));
            assertTrue("all lamp discs must have the same size (counts="
                    + java.util.Arrays.toString(counts) + ")", max - min <= max / 8);
        } finally { frame.recycle(); }
    }

    @Test public void leftStraightRightArrowsShareOneUnifiedSizeAndAlignment() {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 20, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 20, 2));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.YELLOW, 20, 3));
            TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
            TrafficLightBadge badge = new TrafficLightBadge(RuntimeEnvironment.getApplication().getAssets());
            badge.drawCompact(new Canvas(frame), group, null, 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP);
            int left = StudyScene.CLUSTER_LIGHT_LEFT;
            int cy = StudyScene.CLUSTER_LIGHT_TOP + TrafficLightBadge.CARD_H / 2;
            int[] centres = {left + 70, left + 148, left + 226};
            int[] heights = new int[3];
            int[] counts = new int[3];
            int[] midOffsets = new int[3];
            for (int i = 0; i < centres.length; i++) {
                int minY = Integer.MAX_VALUE, maxY = -1, count = 0;
                for (int y = cy - 22; y <= cy + 22; y++) {
                    for (int x = centres[i] - 22; x <= centres[i] + 22; x++) {
                        int pixel = frame.getPixel(x, y);
                        int r = (pixel >> 16) & 255, g = (pixel >> 8) & 255, b = pixel & 255;
                        if (r > 242 && g > 242 && b > 242) {
                            count++;
                            minY = Math.min(minY, y);
                            maxY = Math.max(maxY, y);
                        }
                    }
                }
                counts[i] = count;
                heights[i] = maxY >= minY ? maxY - minY + 1 : 0;
                midOffsets[i] = maxY >= minY ? (minY + maxY) / 2 - cy : 99;
                assertTrue("direction " + i + " must paint a white arrow", count > 80);
            }
            // Amap draws the flat left/right arrows and the vertical straight arrow in one
            // family: left and right are exact mirror shapes of equal height, all three sit on
            // the disc's horizontal centre line and carry similar visual weight.
            assertEquals("left and right flat arrows must be exact mirror heights",
                    heights[0], heights[2]);
            for (int i = 0; i < 3; i++) {
                assertTrue("arrow " + i + " must be vertically centred (offsets="
                                + java.util.Arrays.toString(midOffsets) + ")",
                        Math.abs(midOffsets[i]) <= 2);
            }
            int min = Math.min(counts[0], Math.min(counts[1], counts[2]));
            int max = Math.max(counts[0], Math.max(counts[1], counts[2]));
            assertTrue("all arrows must share the same visual weight (counts="
                    + java.util.Arrays.toString(counts) + ")", max <= min * 3 / 2);
        } finally { frame.recycle(); }
    }

    @Test public void junctionLinesCopyTheReferenceWordingExactly() throws Exception {
        NavigationGuidance guide = NavigationGuidance.decode(new JSONObject()
                .put("type", 1).put("icon", 3)
                .put("segRemainDistance", 260).put("nextRoadName", "文一西路"), 1000);
        String[] lines = NavigationGuidancePainter.junctionLines(guide);
        assertArrayEquals(new String[]{"260m 右转", "文一西路"}, lines);
        assertFalse("no self-invented 路口信息 prefix", lines[1].contains("路口信息"));
        assertFalse("no spaced unit", lines[0].contains("260 m"));
    }

    @Test public void junctionTextShowsEverySourceReportedDirection() throws Exception {
        NavigationGuidance guide = NavigationGuidance.decode(new JSONObject()
                .put("type", 1).put("icon", 3)
                .put("segRemainDistance", 386).put("nextRoadName", "文一西路"), 1000);
        String[] lines = NavigationGuidancePainter.junctionLines(guide,
                new int[]{TrafficLightBadge.DIR_LEFT, TrafficLightBadge.DIR_STRAIGHT,
                        TrafficLightBadge.DIR_RIGHT, TrafficLightBadge.DIR_STRAIGHT});
        assertArrayEquals(new String[]{"386m 左转 · 直行 · 右转", "文一西路"}, lines);

        java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
        slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 24,
                TrafficLightBadge.DIR_LEFT));
        slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 12,
                TrafficLightBadge.DIR_STRAIGHT));
        TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
        assertArrayEquals("only real reported lane directions may be printed",
                new int[]{TrafficLightBadge.DIR_LEFT, TrafficLightBadge.DIR_STRAIGHT},
                NavigationGuidancePainter.junctionDirections(group));
    }
}
