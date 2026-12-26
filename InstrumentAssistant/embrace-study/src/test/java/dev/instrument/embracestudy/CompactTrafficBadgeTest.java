package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * The parked cluster reproduces the mojoxing "Honglvdeng Linghang" night float exactly: ONE
 * translucent capsule (25% dark veil + 40% white hairline, v0.6.195) carrying, for every reported
 * direction, a radial-lit phase disc with a solid white direction arrow (bending ↰ / ↱ for
 * left / right, straight ↑ for straight) and a glowing seven-segment countdown in that direction's
 * phase colour. The reference feature
 * art shows a red left light beside a green straight light; there are no Chinese direction
 * captions and the arrows are not joined into an intersection plate. Each direction still owns
 * its own phase and seconds ("一个方向一个信息"). These tests pin that geometry and palette.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CompactTrafficBadgeTest {

    private static NavigationGuidance guidance(long now) throws org.json.JSONException {
        return NavigationGuidance.decode(new org.json.JSONObject()
                .put("type", 1).put("icon", 3)
                .put("segRemainDistance", 386).put("nextRoadName", "文一西路"), now);
    }

    @Test public void referenceFloatStaysCompactBesideTheSpeedNumber() {
        assertTrue("badge must stay compact, far smaller than the old 430x90 banner",
                TrafficLightBadge.COMPACT_W <= 180 && TrafficLightBadge.COMPACT_H <= 110);
        assertEquals(TrafficLightBadge.CARD_H / 2, TrafficLightBadge.CARD_RADIUS);
        assertTrue("capsule must be a pill, not a thin bar", TrafficLightBadge.CARD_H >= 56);
        assertTrue("badge must start to the right of the speed number, not at the bezel",
                StudyScene.CLUSTER_LIGHT_LEFT >= 446 && StudyScene.CLUSTER_LIGHT_LEFT < 560);
        assertTrue("badge must not reach the cover/lyrics stage",
                StudyScene.CLUSTER_LIGHT_LEFT + TrafficLightBadge.MAX_ROW_RIGHT < 800);
        assertTrue("badge must keep a breathing gap before the centre cover plate",
                StudyScene.CLUSTER_LIGHT_LEFT + TrafficLightBadge.MAX_ROW_RIGHT <= 765);
        assertEquals("capsule rim must be visible, not removed",
                0x66ffffff, TrafficLightBadge.OUTLINE_COLOR);
        assertEquals("capsule veil must be translucent so cover art shows through",
                0x40000000, TrafficLightBadge.CAPSULE_COLOR);
        assertEquals(156, TrafficLightBadge.referenceWidth(1));
        assertEquals(234, TrafficLightBadge.referenceWidth(2));
        assertEquals(284, TrafficLightBadge.referenceWidth(3));
        assertTrue("three directions must fit the reserved row",
                TrafficLightBadge.referenceWidth(3) <= TrafficLightBadge.MAX_ROW_RIGHT);
    }

    @Test public void singleLightFloatShowsGradientDiscTurnArrowAndDigitsWithoutMetres() throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            TrafficLightBadge badge = new TrafficLightBadge();
            TrafficLightCountdown red = TrafficLightCountdown.live(
                    TrafficLightCountdown.Phase.RED, 30, TrafficLightBadge.DIR_LEFT, 1000);
            badge.drawCompact(new Canvas(frame), red, guidance(1000), 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP);
            int left = StudyScene.CLUSTER_LIGHT_LEFT, top = StudyScene.CLUSTER_LIGHT_TOP;
            int midY = top + TrafficLightBadge.CARD_H / 2;

            // v0.6.195: the translucent pill veil and hairline are asserted on a coloured
            // canvas in transparentCapsuleLetsCoverArtShowThrough(); here only the signal art
            // and the no-caption / no-overflow geometry are checked on pure black.
            // Driver request 2026-12-24: no distance / "米" info in the traffic-light capsule.
            // The former distance column stays blank so disc/arrow/digit coordinates never move.
            assertEquals("distance and 米 unit must not be painted in the float", 0,
                    whitePixels(frame, left + 4, top + 8, left + 70, top + 56));
            // Gradient red disc sits in the first slot at its calibrated position.
            assertTrue("a red signal disc must sit in the first slot",
                    coloredPixels(frame, left + 72, top + 14, left + 112, top + 54,
                            TrafficLightBadge.SIGNAL_RED, 90) > 150);
            assertEquals("green must not appear in a red phase", 0,
                    coloredPixels(frame, left + 4, top + 4, left + 168, top + 62,
                            TrafficLightBadge.SIGNAL_GREEN, 45));
            // Amap flat arrow: a broad horizontal white arrow centred on the disc, head on
            // the left, shaft to the right; no bent stem underneath.
            assertTrue("left arrow head must reach the left of its disc",
                    whitePixels(frame, left + 72, midY - 7, left + 88, midY + 7) > 5);
            assertTrue("left arrow shaft must run to the right of its head",
                    whitePixels(frame, left + 86, midY - 4, left + 104, midY + 4) > 8);
            assertEquals("flat left arrow paints nothing in the lower stem band", 0,
                    whitePixels(frame, left + 84, midY + 13, left + 100, midY + 20));
            assertEquals("arrow must not be a horizontal shaft far above the centre", 0,
                    whitePixels(frame, left + 86, midY - 20, left + 100, midY - 13));
            // Glowing seven-segment countdown in the same phase colour.
            assertTrue("countdown digits must be painted in the phase colour",
                    coloredPixels(frame, left + 116, top + 10, left + 166, top + 56,
                            TrafficLightBadge.SIGNAL_RED, 180) > 20);
            // The reference float has no Chinese caption under the capsule.
            assertEquals("no direction caption under the float", 0,
                    ink(frame, left, top + 70, left + 172, top + 100));

            assertEquals("no ink left of the badge", 0, ink(frame, 0, 0, left, 720));
            assertEquals("no ink above the badge", 0, ink(frame, 0, 0, 1920, top));
            assertEquals("no ink beyond the badge's right edge", 0,
                    ink(frame, left + 174, 0, 1920, 720));
        } finally { frame.recycle(); }
    }

    @Test public void transparentCapsuleKeepsItsVisiblePillShapeWithoutHidingCoverArt() throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            int cover = 0xff3366aa;
            // 25% black veil over the cover and 40% white hairline over that veil.
            int veiledCover = 0xff264c7f;
            int rimOverCover = 0xff7d94b2;
            frame.eraseColor(cover);
            TrafficLightBadge badge = new TrafficLightBadge();
            TrafficLightCountdown red = TrafficLightCountdown.live(
                    TrafficLightCountdown.Phase.RED, 30, TrafficLightBadge.DIR_LEFT, 1000);
            badge.drawCompact(new Canvas(frame), red, guidance(1000), 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP);
            int left = StudyScene.CLUSTER_LIGHT_LEFT, top = StudyScene.CLUSTER_LIGHT_TOP;
            int w = TrafficLightBadge.referenceWidth(1);
            // The pill body is visible as a gentle veil, but the cover colour still dominates.
            assertTrue("translucent pill veil must show over the cover artwork",
                    coloredPixels(frame, left + 8, top + 10, left + 60, top + 58,
                            veiledCover, 8) > 1500);
            assertTrue("pill hairline must be visible along the top edge",
                    coloredPixels(frame, left + 40, top + 1, left + 120, top + 6,
                            rimOverCover, 40) > 80);
            assertEquals("no opaque dark capsule plate may cover the artwork", 0,
                    coloredPixels(frame, left, top, left + 172, top + 66, 0xff050608, 12));
            assertEquals("no opaque dark outline may cover the artwork", 0,
                    coloredPixels(frame, left, top, left + 172, top + 66, 0xff121820, 12));
            assertEquals("old #0C0C0F solid plate must not return", 0,
                    coloredPixels(frame, left, top, left + 172, top + 66, 0xff0c0c0f, 12));
            // Signal disc, arrow and phase-coloured digits stay at their calibrated anchor.
            assertTrue("red signal disc must still be painted",
                    coloredPixels(frame, left + 72, top + 14, left + 112, top + 54,
                            TrafficLightBadge.SIGNAL_RED, 90) > 150);
            assertTrue("countdown digits must still be painted",
                    coloredPixels(frame, left + 116, top + 10, left + 166, top + 56,
                            TrafficLightBadge.SIGNAL_RED, 180) > 20);
            assertEquals("nothing painted left of the pinned anchor", 0,
                    diffFrom(frame, cover, 0, 0, left, 720));
            assertEquals("nothing painted above the pinned anchor", 0,
                    diffFrom(frame, cover, 0, 0, 1920, top));
            assertEquals("nothing painted past the single pill", 0,
                    diffFrom(frame, cover, left + w + 2, 0, 1920, 720));
            java.io.File folder = new java.io.File(System.getProperty("study.screenshots"));
            if (folder.isDirectory()) {
                Bitmap crop = Bitmap.createBitmap(frame, left - 16, top - 10, w + 48, 96);
                try {
                    Bitmap scaled = Bitmap.createScaledBitmap(crop, crop.getWidth() * 3,
                            crop.getHeight() * 3, false);
                    try (java.io.FileOutputStream output = new java.io.FileOutputStream(
                            new java.io.File(folder, "translucent-capsule-on-cover.png"))) {
                        assertTrue(scaled.compress(Bitmap.CompressFormat.PNG, 100, output));
                    } finally { scaled.recycle(); }
                } finally { crop.recycle(); }
            }
        } finally { frame.recycle(); }
    }

    @Test public void twoDirectionsShareOneCapsuleWithIndependentPhaseArrowAndDigits() throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 97, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 24, 2));
            TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
            new TrafficLightBadge().drawCompact(new Canvas(frame), group, guidance(1000), 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP);
            int left = StudyScene.CLUSTER_LIGHT_LEFT, top = StudyScene.CLUSTER_LIGHT_TOP;
            int midY = top + TrafficLightBadge.CARD_H / 2;

            assertTrue("red left disc", coloredPixels(frame, left + 72, top + 14, left + 112,
                    top + 54, TrafficLightBadge.SIGNAL_RED, 90) > 150);
            assertTrue("green straight disc", coloredPixels(frame, left + 150, top + 14, left + 190,
                    top + 54, TrafficLightBadge.SIGNAL_GREEN, 90) > 150);
            assertEquals("left slot must not borrow green", 0,
                    coloredPixels(frame, left + 70, top + 12, left + 114, top + 56,
                            TrafficLightBadge.SIGNAL_GREEN, 45));
            assertEquals("straight slot must not borrow red", 0,
                    coloredPixels(frame, left + 148, top + 12, left + 192, top + 56,
                            TrafficLightBadge.SIGNAL_RED, 45));
            // Each arrow keeps its own shape: left is a flat horizontal arrow, straight points up.
            assertTrue("left arrow head", whitePixels(frame, left + 72, midY - 7,
                    left + 88, midY + 7) > 5);
            assertTrue("left arrow horizontal shaft", whitePixels(frame, left + 86,
                    midY - 4, left + 104, midY + 4) > 8);
            assertTrue("straight arrow tip points up", whitePixels(frame, left + 160, midY - 14,
                    left + 180, midY - 2) > 10);
            assertTrue("red countdown", coloredPixels(frame, left + 116, top + 10, left + 146,
                    top + 56, TrafficLightBadge.SIGNAL_RED, 180) > 20);
            assertTrue("green countdown", coloredPixels(frame, left + 194, top + 10, left + 224,
                    top + 56, TrafficLightBadge.SIGNAL_GREEN, 180) > 20);
            // One capsule only: nothing is painted past the two-slot float.
            assertEquals("no extra pills after the single reference float", 0,
                    ink(frame, left + 276, 0, 1920, 720));
        } finally { frame.recycle(); }
    }

    @Test public void threeDirectionsStillFitInTheSharedDarkCapsule() throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 8, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 15, 2));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.YELLOW, 5, 3));
            TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
            new TrafficLightBadge().drawCompact(new Canvas(frame), group, null, 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP);
            int left = StudyScene.CLUSTER_LIGHT_LEFT, top = StudyScene.CLUSTER_LIGHT_TOP;
            assertTrue("red slot", coloredPixels(frame, left + 50, top + 18, left + 82,
                    top + 50, TrafficLightBadge.SIGNAL_RED, 90) > 60);
            assertTrue("green slot", coloredPixels(frame, left + 128, top + 18, left + 160,
                    top + 50, TrafficLightBadge.SIGNAL_GREEN, 90) > 60);
            assertTrue("yellow slot", coloredPixels(frame, left + 206, top + 18, left + 238,
                    top + 50, TrafficLightBadge.SIGNAL_YELLOW, 90) > 60);
            assertEquals("three-light capsule must not paint distance or 米", 0,
                    whitePixels(frame, left + 4, top + 8, left + 48, top + 56));
            assertEquals("float must not spill past the reserved 288px row", 0,
                    ink(frame, left + TrafficLightBadge.MAX_ROW_RIGHT + 4, 0, 1920, 720));
        } finally { frame.recycle(); }
    }

    @Test public void leftAndRightDirectionsUseAmapFlatHorizontalArrows() throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 8, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 15, 2));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.YELLOW, 5, 3));
            TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
            new TrafficLightBadge().drawCompact(new Canvas(frame), group, null, 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP);
            int left = StudyScene.CLUSTER_LIGHT_LEFT;
            int midY = StudyScene.CLUSTER_LIGHT_TOP + TrafficLightBadge.CARD_H / 2;

            // Three slots: 44px distance column, 72px pitch -> disc centres at +70, +148, +226.
            // Amap's multi-direction lamp shows flat bold arrows: left arrow points left and is
            // mirrored exactly by the right arrow, both centred on the same horizontal midline.
            assertTrue("left arrow head points left", whitePixels(frame, left + 57, midY - 8,
                    left + 71, midY + 8) > 5);
            assertTrue("left arrow shaft runs horizontally to the right", whitePixels(frame,
                    left + 72, midY - 4, left + 85, midY + 4) > 8);
            assertTrue("right arrow head points right", whitePixels(frame, left + 225, midY - 8,
                    left + 239, midY + 8) > 5);
            assertTrue("right arrow shaft runs horizontally to the left", whitePixels(frame,
                    left + 211, midY - 4, left + 224, midY + 4) > 8);
            assertEquals("flat horizontal arrows have no bent stem under the disc", 0,
                    whitePixels(frame, left + 211, midY + 12, left + 243, midY + 20));
            assertEquals("no ink past the three-direction float", 0,
                    ink(frame, left + TrafficLightBadge.MAX_ROW_RIGHT + 4, 0, 1920, 720));
        } finally { frame.recycle(); }
    }

    @Test public void everyCountdownUsesTheSameDigitHeight() throws Exception {
        int oneDigit = countdownBandHeight(8);
        int twoDigits = countdownBandHeight(48);
        int waiting = countdownBandHeight(-1);
        assertTrue("countdown digits must be painted", oneDigit > 8 && twoDigits > 8);
        assertEquals("a one-digit countdown must match the height of two digits", oneDigit, twoDigits);
        // "--" is two horizontal dashes, so its ink band is naturally short; it must be painted
        // at the same type size and never grow taller than a real digit.
        assertTrue("waiting placeholder must be painted", waiting > 0 && waiting <= oneDigit);
    }

    /** Vertical extent of the countdown glyphs right of the single signal disc. */
    private static int countdownBandHeight(int seconds) throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            boolean live = seconds > 0;
            TrafficLightCountdown light = live
                    ? TrafficLightCountdown.live(TrafficLightCountdown.Phase.RED, seconds,
                            TrafficLightBadge.DIR_LEFT, 1000)
                    : TrafficLightCountdown.waiting();
            new TrafficLightBadge().drawCompact(new Canvas(frame), light,
                    live ? guidance(1000) : null, 1000, 1,
                    StudyScene.CLUSTER_LIGHT_LEFT, StudyScene.CLUSTER_LIGHT_TOP);
            int left = StudyScene.CLUSTER_LIGHT_LEFT, top = StudyScene.CLUSTER_LIGHT_TOP;
            // One live slot uses the 60px distance column (slot at +72, countdown cell +118);
            // the waiting preview shows three slots with the 44px column (slot at +50, cell +96).
            int x0 = left + (live ? 116 : 94), x1 = left + (live ? 146 : 126);
            int y0 = top + 6, y1 = top + 60;
            int first = -1, last = -1;
            for (int y = y0; y < y1; y++) {
                boolean row = false;
                for (int x = x0; x < x1 && !row; x++) {
                    int pixel = frame.getPixel(x, y);
                    int r = (pixel >> 16) & 255, g = (pixel >> 8) & 255, b = pixel & 255;
                    // Red phase digits (dim halo or bright core) or the neutral grey placeholder.
                    row = live ? (r > 90 && r - g > 30 && r - b > 30)
                            : (Math.abs(r - g) < 30 && Math.abs(g - b) < 30 && r > 70);
                }
                if (row) {
                    if (first < 0) first = y;
                    last = y;
                }
            }
            return first < 0 ? 0 : last - first + 1;
        } finally { frame.recycle(); }
    }

    /**
     * Driver decision 2026-12-24: when a light appears there must never be two countdowns for the
     * same direction. A 80194 group may repeat a turn or split it across alias codes (1 and 4/6
     * both draw as LEFT); only the first source-reported reading in wire order is painted. Slots
     * with no reported direction keep their own discs and countdowns (no direction to dedupe by).
     */
    @Test public void duplicateDirectionNeverDrawsTwoCountdowns() throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            frame.eraseColor(0xff000000);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 30, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 18, 4));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.YELLOW, 12, 2));
            TrafficLightCountdown group = TrafficLightCountdown.liveSlots(slots, 1000);
            assertEquals("all three source slots stay in the model", 3, group.slots.size());
            int left = StudyScene.CLUSTER_LIGHT_LEFT, top = StudyScene.CLUSTER_LIGHT_TOP;
            new TrafficLightBadge().drawCompact(new Canvas(frame), group, null, 1000, 1, left, top);

            // Two unique directions => two-slot capsule (pad 12 / blank distance 60 / slot 72 /
            // gap 6 = 234 wide). The blank distance column stays put so calibrated coordinates
            // never move: disc centres at +92 and +170, countdown cells at +118 and +196.
            assertEquals("duplicate direction must not widen the capsule to three slots", 0,
                    ink(frame, left + 240, 0, 1920, 720));
            assertEquals("the deduplicated green lamp must not be painted", 0,
                    coloredPixels(frame, left, top, left + 240, top + 66,
                            TrafficLightBadge.SIGNAL_GREEN, 45));
            // First slot keeps the first reported left reading: red disc + red countdown.
            assertTrue("first slot must keep the red left disc",
                    coloredPixels(frame, left + 72, top + 14, left + 112, top + 54,
                            TrafficLightBadge.SIGNAL_RED, 90) > 150);
            assertTrue("first slot must keep its red countdown",
                    coloredPixels(frame, left + 116, top + 10, left + 146, top + 56,
                            TrafficLightBadge.SIGNAL_RED, 180) > 20);
            // Second slot is the reported straight lamp: yellow disc + yellow countdown.
            assertTrue("second slot must keep the yellow straight disc",
                    coloredPixels(frame, left + 150, top + 14, left + 190, top + 54,
                            TrafficLightBadge.SIGNAL_YELLOW, 90) > 150);
            assertTrue("second slot must keep its yellow countdown",
                    coloredPixels(frame, left + 194, top + 10, left + 224, top + 56,
                            TrafficLightBadge.SIGNAL_YELLOW, 180) > 20);
            java.io.File folder = new java.io.File(System.getProperty("study.screenshots"));
            if (folder.isDirectory()) {
                try (java.io.FileOutputStream output = new java.io.FileOutputStream(
                        new java.io.File(folder, "duplicate-direction-deduped.png"))) {
                    assertTrue(frame.compress(Bitmap.CompressFormat.PNG, 100, output));
                }
            }
        } finally { frame.recycle(); }

        // Unknown directions have no direction family: two reported lamps stay two lamps.
        Bitmap unknown = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            unknown.eraseColor(0xff000000);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 20, -1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 15, -1));
            int left = StudyScene.CLUSTER_LIGHT_LEFT, top = StudyScene.CLUSTER_LIGHT_TOP;
            new TrafficLightBadge().drawCompact(new Canvas(unknown),
                    TrafficLightCountdown.liveSlots(slots, 1000), null, 1000, 1, left, top);
            assertTrue("undirected lamp 0 keeps its disc", coloredPixels(unknown,
                    left + 72, top + 14, left + 112, top + 54,
                    TrafficLightBadge.SIGNAL_RED, 90) > 150);
            assertTrue("undirected lamp 1 keeps its disc", coloredPixels(unknown,
                    left + 150, top + 14, left + 190, top + 54,
                    TrafficLightBadge.SIGNAL_GREEN, 90) > 150);
        } finally { unknown.recycle(); }
    }

    @Test public void directionCodesFollowVerifiedAmapMapping() {
        assertEquals(NavigationGuidance.Turn.UTURN, TrafficLightBadge.turnForDirection(0));
        assertEquals(NavigationGuidance.Turn.LEFT, TrafficLightBadge.turnForDirection(1));
        assertEquals(NavigationGuidance.Turn.STRAIGHT, TrafficLightBadge.turnForDirection(2));
        assertEquals(NavigationGuidance.Turn.RIGHT, TrafficLightBadge.turnForDirection(3));
        assertEquals(NavigationGuidance.Turn.UNKNOWN, TrafficLightBadge.turnForDirection(-1));
        assertEquals("左转", TrafficLightBadge.labelForDirection(1));
        assertEquals("直行", TrafficLightBadge.labelForDirection(2));
        assertEquals("右转", TrafficLightBadge.labelForDirection(3));
        assertEquals("掉头", TrafficLightBadge.labelForDirection(0));
        assertNull(TrafficLightBadge.labelForDirection(-1));
    }

    private static int ink(Bitmap image, int x0, int y0, int x1, int y1) {
        int count = 0;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++)
                if (image.getPixel(x, y) != 0xff000000) count++;
        return count;
    }

    private static int diffFrom(Bitmap image, int background, int x0, int y0, int x1, int y1) {
        int count = 0;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++)
                if (image.getPixel(x, y) != background) count++;
        return count;
    }

    private static int coloredPixels(Bitmap image, int x0, int y0, int x1, int y1, int signal,
            int tolerance) {
        int count = 0;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++) {
                int pixel = image.getPixel(x, y) & 0xffffff;
                int target = signal & 0xffffff;
                int dist = Math.abs(((pixel >> 16) & 255) - ((target >> 16) & 255))
                        + Math.abs(((pixel >> 8) & 255) - ((target >> 8) & 255))
                        + Math.abs((pixel & 255) - (target & 255));
                if (dist < tolerance) count++;
            }
        return count;
    }

    private static int whitePixels(Bitmap image, int x0, int y0, int x1, int y1) {
        int count = 0;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++) {
                int pixel = image.getPixel(x, y) & 0xffffff;
                if (((pixel >> 16) & 255) > 200 && ((pixel >> 8) & 255) > 200
                        && (pixel & 255) > 200) count++;
            }
        return count;
    }
}
