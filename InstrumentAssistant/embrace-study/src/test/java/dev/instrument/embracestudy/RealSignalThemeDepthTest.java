package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * v0.6.193: crafted New Year / Spring Festival garlands, verified-only fuel scale and
 * multi-direction junction text. No selectable theme skin, uncalibrated vehicle value or
 * invented direction is drawn.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RealSignalThemeDepthTest {
    private static final TimeZone SHANGHAI = TimeZone.getTimeZone("Asia/Shanghai");

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance(SHANGHAI, Locale.CHINA);
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    @Test public void fuelScaleLightsOnlyVerifiedCalibratedReadings() {
        long now = android.os.SystemClock.elapsedRealtime();
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(image);
            FuelConsumptionPainter painter = new FuelConsumptionPainter();
            painter.draw(canvas, FuelConsumption.noData(), now, 1f);
            assertEquals("no data leaves every scale slot dark",
                    0, fuelGreen(image, 400, 612, 610, 620)
                            + fuelGreen(image, 1310, 612, 1520, 620));

            image.eraseColor(0);
            painter.draw(canvas, FuelConsumption.readings(
                    FuelConsumption.Reading.fromVerifiedSource(8.4f,
                            FuelConsumption.Unit.LITERS_PER_100_KM, "host-test-fixture-only", now),
                    null), now, 1f);
            assertTrue("calibrated 8.4 L/100km lights 7 of 10 cells, got "
                    + fuelGreen(image, 400, 612, 610, 620),
                    fuelGreen(image, 400, 612, 610, 620) >= 7 * 14 * 8
                            && fuelGreen(image, 1310, 612, 1520, 620) == 0);

            image.eraseColor(0);
            painter.draw(canvas, FuelConsumption.readings(
                    FuelConsumption.Reading.fromVerifiedSource(6f,
                            FuelConsumption.Unit.LITERS_PER_HOUR, "host-test-fixture-only", now),
                    null), now, 1f);
            assertEquals("uncalibrated L/h must not light a scale cell",
                    0, fuelGreen(image, 400, 612, 610, 620));
        } finally { image.recycle(); }
    }

    @Test public void newYearAndSpringGarlandsStayInTheTopStripWithoutPineGreen() throws Exception {
        String shots = System.getProperty("study.screenshots");
        StudyView view = new StudyView(RuntimeEnvironment.getApplication());
        view.setParkedPreview();
        view.setOpaqueFill(true);
        view.setParkedFit(false);
        view.setParkedContentInset(1f);
        view.setParkedGaugeMode(StudyScene.GAUGE_OUTSIDE);
        view.setContentBox(0, 40, 1920, 720);
        view.setNavigationCardPlacement(NavigationCardPlacement.DEFAULT);
        view.setLyrics(false);
        view.setClockZoneForTest(SHANGHAI);
        try {
            view.setWallClockForTest(at(2027, 1, 1, 9, 30));
            Bitmap newYear = render(view);
            save(newYear, "design-newyear-garland-1920x720.png", shots);
            assertTrue("New Year needs a crafted frost garland, got " + ink(newYear, 804, 6, 1560, 62),
                    ink(newYear, 804, 6, 1560, 62) > 500);
            assertEquals("New Year garland must not borrow Christmas pine green",
                    0, green(newYear, 800, 6, 1580, 64));
            assertEquals("garland must clear the centre gap and header, got "
                    + ink(newYear, 540, 0, 790, 88) + "/" + ink(newYear, 1150, 66, 1560, 88),
                    ink(newYear, 540, 0, 790, 88) + ink(newYear, 1150, 66, 1560, 88), 0);

            view.setWallClockForTest(at(2027, 2, 6, 9, 30));
            Bitmap spring = render(view);
            save(spring, "design-spring-garland-1920x720.png", shots);
            assertTrue("Spring Festival needs a crafted red-gold garland, got "
                    + ink(spring, 804, 6, 1560, 62), ink(spring, 804, 6, 1560, 62) > 500);
            assertTrue("Spring Festival garland needs red/gold ornaments, got "
                    + red(spring, 804, 6, 1560, 62), red(spring, 804, 6, 1560, 62) > 80);
            assertEquals("Spring Festival garland must not borrow pine green",
                    0, green(spring, 800, 6, 1580, 64));
            assertEquals("garland must clear the centre gap and header, got "
                    + ink(spring, 540, 0, 790, 88) + "/" + ink(spring, 1150, 66, 1560, 88),
                    ink(spring, 540, 0, 790, 88) + ink(spring, 1150, 66, 1560, 88), 0);
            assertTrue("New Year and Spring Festival garlands must be distinct, got "
                    + diff(newYear, spring, 804, 6, 1560, 62),
                    diff(newYear, spring, 804, 6, 1560, 62) > 100);
            spring.recycle();
            newYear.recycle();
        } finally { view.dispose(); }
    }

    @Test public void multipleReportedDirectionsStayAheadOfTheRoadName() throws Exception {
        NavigationGuidance guidance = NavigationGuidance.decode(
                new JSONObject().put("icon", 1).put("segRemainDistance", 260)
                        .put("nextRoadName", "中山路"), 1000L);
        int[] directions = {1, 0, 2};
        String[] split = NavigationGuidancePainter.junctionDisplayLines(guidance, directions);
        assertEquals("260m " + TrafficLightBadge.labelForDirection(1), split[0]);
        StringBuilder extra = new StringBuilder();
        for (int i = 1; i < directions.length; i++) {
            if (extra.length() > 0) extra.append(" · ");
            extra.append(TrafficLightBadge.labelForDirection(directions[i]));
        }
        assertEquals("every extra reported direction stays ahead of the road name",
                extra + " · 中山路", split[1]);

        String[] single = NavigationGuidancePainter.junctionDisplayLines(guidance, new int[]{1});
        assertEquals("260m " + TrafficLightBadge.labelForDirection(1), single[0]);
        assertEquals("single direction keeps the original road line", "中山路", single[1]);
    }

    private static void save(Bitmap image, String name, String directory) throws Exception {
        if (directory == null || directory.isEmpty()) return;
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(
                new java.io.File(directory, name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }

    private static Bitmap render(StudyView view) {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        frame.eraseColor(0xff000000);
        view.scene().draw(new Canvas(frame), 1920, 720, 4000);
        return frame;
    }

    private static int ink(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 70 || g > 70 || b > 70) count++;
            }
        }
        return count;
    }

    private static int green(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (g > 110 && r < 110 && b < 120 && g > r + 40) count++;
            }
        }
        return count;
    }

    private static int fuelGreen(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (g > 140 && g > r + 40 && g > b + 20) count++;
            }
        }
        return count;
    }

    private static int red(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 170 && g < 120 && b < 120 && r > g + 80) count++;
            }
        }
        return count;
    }

    private static int diff(Bitmap first, Bitmap second, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                if (first.getPixel(x, y) != second.getPixel(x, y)) count++;
            }
        }
        return count;
    }
}
