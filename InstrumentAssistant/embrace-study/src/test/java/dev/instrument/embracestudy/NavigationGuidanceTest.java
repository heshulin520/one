package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NavigationGuidanceTest {
    private NavigationProtocol.Update update(String data, long now) {
        return NavigationProtocol.decode("{\"protocolId\":30407,\"data\":" + data + "}", now);
    }
    private NavigationGuidance guide(int icon, int distance, long now) {
        return update("{\"newIcon\":" + icon + ",\"segRemainDistance\":" + distance + "}", now).guidance;
    }

    @Test public void primaryFieldsAreSeparateFromTotalRouteAndTrafficLightDirection() {
        NavigationProtocol.Update value = update("{\"newIcon\":2,\"segRemainDistance\":500,"
                + "\"routeRemainDis\":6000,\"dir\":4,\"carDirection\":270,\"nextRoadName\":\"测试道路\"}", 100);
        assertTrue(value.guidanceChanged);
        assertFalse(value.routeChanged);
        assertFalse(value.lightChanged);
        assertEquals(NavigationGuidance.Turn.LEFT, value.guidance.turn);
        assertEquals(500, value.guidance.distanceMeters);
        assertEquals(270, value.guidance.headingDegrees);
        assertEquals("测试道路", value.guidance.nextRoad);
        assertEquals("source_reported_guidance", value.status);
        assertFalse(value.guidanceFields.toString().contains("测试道路"));
    }
    @Test public void iconDistanceAliasesAndZeroDistanceAreAcceptedWithoutRouteTotals() {
        NavigationGuidance value = update("{\"newIcon\":0,\"icon\":3,\"segRemainDis\":0}", 100).guidance;
        assertTrue(value.visible(100));
        assertEquals(NavigationGuidance.Turn.RIGHT, value.turn);
        assertEquals(0, value.distanceMeters);
    }
    @Test public void recoveredTurnIdNormalizationKeepsUnmappedVariantsNeutral() {
        for (int id = 101; id <= 120; id++)
            assertEquals(id - 100, update("{\"turnId\":" + id + ",\"segRemainDis\":50}", 100).guidance.icon);
        for (int id = 131; id <= 140; id++) {
            NavigationGuidance value = update("{\"turnId\":" + id + ",\"segRemainDis\":50}", 100).guidance;
            assertEquals(18, value.icon);
            assertEquals(id - 130, value.exitNumber);
            assertEquals(NavigationGuidance.Turn.UNKNOWN, value.turn);
        }
        int[] ids = {141,142,143,144,145,146,147,148}, icons = {21,22,24,25,26,28,65,66};
        for (int i = 0; i < ids.length; i++)
            assertEquals(icons[i], update("{\"turnId\":" + ids[i] + ",\"segRemainDis\":50}", 100).guidance.icon);
    }
    @Test public void normalizedLeftRightStraightAndUturnHaveDistinctMeanings() {
        assertEquals("左转", guide(2, 10, 100).label());
        assertEquals("右转", guide(3, 10, 100).label());
        assertEquals("直行", guide(9, 10, 100).label());
        assertEquals("掉头", guide(8, 10, 100).label());
        assertEquals("靠左行驶", guide(65, 10, 100).label());
        assertEquals("靠右行驶", guide(66, 10, 100).label());
    }
    @Test public void malformedOrMissingFieldsCannotBecomeInventedTurnsOrDistances() {
        for (String data : new String[] {"null", "{}", "{\"newIcon\":2}", "{\"segRemainDis\":50}",
                "{\"newIcon\":\"2\",\"segRemainDis\":50}", "{\"newIcon\":2.5,\"segRemainDis\":50}",
                "{\"newIcon\":2,\"segRemainDis\":\"50\"}", "{\"newIcon\":2,\"segRemainDis\":-1}",
                "{\"newIcon\":2,\"segRemainDis\":1000001}", "{\"turnId\":130,\"segRemainDis\":50}",
                "{\"newIcon\":2,\"routeRemainDis\":500}", "{\"newIcon\":1001,\"segRemainDis\":50}"})
            assertFalse(data, update(data, 100).guidance.visible(100));
    }
    @Test public void guidanceExpiresAndDistanceIsNeverLocallyDecremented() {
        NavigationGuidance value = guide(2, 500, 100);
        assertFalse(value.visible(99));
        assertTrue(value.visible(5099));
        assertFalse(value.visible(5100));
        assertEquals(500, value.distanceMeters);
        assertFalse(guide(2, 500, -1).visible(0));
    }
    @Test public void endAndCruiseMessagesClearGuidanceWithoutReplayingHistory() {
        for (int state : new int[] {9,17,18,29})
            assertTrue(NavigationProtocol.decode("{\"protocolId\":30200,\"data\":{\"autoStatus\":" + state + "}}", 100).guidanceChanged);
        for (String key : new String[] {"type", "guideType"})
            assertFalse(update("{\"" + key + "\":2,\"newIcon\":2,\"segRemainDis\":50}", 100).guidance.visible(100));
    }
    @Test public void unknownIconDoesNotSilentlyBecomeLeftOrStraight() {
        NavigationGuidance value = guide(999, 80, 100);
        assertTrue(value.visible(100));
        assertEquals(NavigationGuidance.Turn.UNKNOWN, value.turn);
        assertEquals("转向待核对", value.label());
    }
    @Test public void roadTextAndHeadingAreBoundedAndNoSvgOrCoordinatesAreLoaded() {
        NavigationGuidance value = update("{\"newIcon\":2,\"segRemainDis\":50,\"carDirection\":360,"
                + "\"nextRoadName\":\"\\n" + "路".repeat(100) + "\",\"turnSvg\":\"https://invalid/\"}", 100).guidance;
        assertEquals(64, value.nextRoad.length());
        assertEquals(-1, value.headingDegrees);
        assertFalse(value.nextRoad.contains("\n"));
        assertTrue(update("{\"newIcon\":2,\"segRemainDis\":50,\"nextRoadName\":42}", 100).guidance.nextRoad.isEmpty());
    }
    @Test public void noSourceExpiredAndEntranceCardsLeaveCanvasTransparent() {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            NavigationGuidancePainter painter = new NavigationGuidancePainter();
            painter.draw(new Canvas(image), NavigationGuidance.waiting(), 100, 1);
            painter.draw(new Canvas(image), guide(2, 500, 100), 5100, 1);
            painter.draw(new Canvas(image), guide(2, 500, 100), 100, 0);
            for (int y = 0; y < 720; y += 4) for (int x = 0; x < 1920; x += 4)
                assertEquals(0, image.getPixel(x, y));
        } finally { image.recycle(); }
    }
    @Test public void leftAndRightArrowsDifferAndDrawingStaysInsideReservedBand() throws Exception {
        Bitmap left = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        Bitmap right = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            NavigationGuidancePainter painter = new NavigationGuidancePainter();
            Canvas canvas = new Canvas(left);
            int saves = canvas.getSaveCount();
            painter.draw(canvas, guide(2, 500, 100), 100, 1);
            assertEquals(saves, canvas.getSaveCount());
            painter.draw(new Canvas(right), guide(3, 500, 100), 100, 1);
            assertNotEquals(left.getPixel(NavigationGuidancePainter.LEFT + 22, 69),
                    right.getPixel(NavigationGuidancePainter.LEFT + 22, 69));
            assertEquals(0, left.getPixel(282, 69));
            assertEquals(0, left.getPixel(745, 70));
            assertEquals(0, left.getPixel(400, 125));
            save(left, "navigation-guide-left.png");
            save(right, "navigation-guide-right.png");
        } finally { left.recycle(); right.recycle(); }
    }
    @Test public void fullThemeAddsOnlyGuidanceBandAndPreservesMusicAndOtherCards() throws Exception {
        StudyScene plain = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        StudyScene guided = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        Bitmap before = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        Bitmap after = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            guided.setNavigationGuidance(guide(2, 500, SystemClock.uptimeMillis()));
            plain.draw(new Canvas(before), 1920, 720, 12000);
            guided.draw(new Canvas(after), 1920, 720, 12000);
            int changes = 0;
            for (int y = 0; y < 720; y++) for (int x = 0; x < 1920; x++) {
                if (before.getPixel(x, y) == after.getPixel(x, y)) continue;
                assertTrue(x >= NavigationGuidancePainter.LEFT && x < NavigationGuidancePainter.RIGHT
                        && y >= NavigationGuidancePainter.TOP && y < NavigationGuidancePainter.BOTTOM);
                changes++;
            }
            assertTrue(changes > 2000);
            save(after, "navigation-guide-theme.png");
        } finally { plain.dispose(); guided.dispose(); before.recycle(); after.recycle(); }
    }
    @Test public void dualScreenCopiesLiveSnapshotWithoutSavingOrInventingDemo() throws Exception {
        StudyView source = new StudyView(RuntimeEnvironment.getApplication());
        StudyView cluster = new StudyView(RuntimeEnvironment.getApplication());
        try {
            source.setNavigationGuidance(guide(3, 180, SystemClock.uptimeMillis()));
            cluster.copyStateFrom(source, true);
            assertSame(source.navigationGuidance(), cluster.navigationGuidance());
            assertTrue(cluster.getContentDescription().toString().contains("180 米，右转"));
            cluster.setParkedPreview();
            assertFalse(cluster.navigationGuidance().visible(SystemClock.uptimeMillis()));
        } finally { source.dispose(); cluster.dispose(); }
    }
    @Test public void heldJunctionIsBoundedAndClearedByNavigationEnd() throws Exception {
        StudyScene scene = new StudyScene(RuntimeEnvironment.getApplication().getAssets());
        try {
            scene.setNavigationGuidance(guide(2, 386, SystemClock.uptimeMillis()));
            assertTrue("a decoded 30407 must start the hold", scene.junctionHoldActive(SystemClock.uptimeMillis()));
            scene.setNavigationGuidance(NavigationGuidance.waiting());
            assertFalse("explicit end must clear the cached junction",
                    scene.junctionHoldActive(SystemClock.uptimeMillis()));

            scene.setNavigationGuidance(guide(2, 386, SystemClock.uptimeMillis()));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(
                    java.time.Duration.ofMillis(StudyScene.JUNCTION_HOLD_MS + 1000));
            long now = SystemClock.uptimeMillis();
            assertFalse("hold must be bounded so a stale junction cannot live forever",
                    scene.junctionHoldActive(now));
            assertFalse("junction text must disappear after the bounded hold",
                    scene.isJunctionVisible(now));
        } finally { scene.dispose(); }
    }

    @Test public void broadcastGuideFieldsAreDiagnosticOnlyAndNeverTrustedForRendering() throws Exception {
        JSONObject report = NavigationMessageProbe.observe(new Intent("AUTO_GUIDE_INFO_FOR_INTERNAL_WIDGET")
                .putExtra("ICON", 2).putExtra("SEG_REMAIN_DIS", 500).putExtra("NEXT_ROAD_NAME", "private road"));
        assertEquals(2, report.getJSONObject("numeric_fields").getInt("ICON"));
        assertEquals(500, report.getJSONObject("numeric_fields").getInt("SEG_REMAIN_DIS"));
        assertFalse(report.getBoolean("sender_authenticated"));
        assertFalse(report.getBoolean("used_for_instrument"));
        assertFalse(report.toString().contains("private road"));
    }
    private void save(Bitmap image, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException();
        try (FileOutputStream out = new FileOutputStream(new File(folder, name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }
}
