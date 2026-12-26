package dev.instrument.embracestudy;

import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Pixel regression for the parked date/weather stamp: solar + lunar + festival in the top-left
 * corner, weather + age in the top-right corner, statutory holidays highlighted amber, ordinary
 * festivals blue, the gap before the centre stage kept clear, and the stamp staying visible in
 * lyrics mode. Rendered with the projection recipe on the 1920x720 design canvas.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StatusStampRenderTest {
    private static final TimeZone SHANGHAI = TimeZone.getTimeZone("Asia/Shanghai");

    private static long at(int year, int month, int day, int hour, int minute) {
        Calendar calendar = Calendar.getInstance(SHANGHAI, Locale.CHINA);
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    private static StudyView parkedView() throws Exception {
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
        return view;
    }

    private static Bitmap render(StudyView view, long sceneTime) {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        frame.eraseColor(0xff000000);
        view.scene().draw(new Canvas(frame), 1920, 720, sceneTime);
        return frame;
    }

    private static int ink(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        int[] pixels = new int[(right - left) * (bottom - top)];
        frame.getPixels(pixels, 0, right - left, left, top, right - left, bottom - top);
        for (int pixel : pixels) {
            int r = (pixel >> 16) & 255, g = (pixel >> 8) & 255, b = pixel & 255;
            if (r > 70 || g > 70 || b > 70) count++;
        }
        return count;
    }

    private static int rightmostInk(Bitmap frame, int left, int top, int right, int bottom) {
        int rightmost = -1;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 70 || g > 70 || b > 70) rightmost = Math.max(rightmost, x);
            }
        }
        return rightmost;
    }

    private static int maxRowInk(Bitmap frame, int left, int top, int right, int bottom) {
        int max = 0;
        for (int y = top; y < bottom; y++) {
            max = Math.max(max, ink(frame, left, y, right, y + 1));
        }
        return max;
    }

    private static int[] inkRows(Bitmap frame, int left, int top, int right, int bottom) {
        int first = -1, last = -1;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 70 || g > 70 || b > 70) {
                    if (first < 0) first = y;
                    last = y;
                    break;
                }
            }
        }
        return new int[] {first, last};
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

    /** Pixel mismatch between a band and its horizontal mirror image about (left+right)/2. */
    private static int mirrorDiff(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                if (frame.getPixel(x, y) != frame.getPixel(left + right - x, y)) count++;
            }
        }
        return count;
    }

    private static int magenta(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 160 && b > 120 && g < 150 && r > g + 70) count++;
            }
        }
        return count;
    }

    private static int cyan(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (b > 140 && g > 120 && b > r + 60) count++;
            }
        }
        return count;
    }

    private static int amber(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 170 && g > 110 && b < 130 && r > b + 90) count++;
            }
        }
        return count;
    }

    /** Champagne-gold hairline ink, tolerant of sub-pixel stroke coverage and entrance alpha. */
    private static int goldRule(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (r > 120 && g > 85 && b < 110 && r > g + 25 && g > b + 30) count++;
            }
        }
        return count;
    }

    private static int blue(Bitmap frame, int left, int top, int right, int bottom) {
        int count = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int c = frame.getPixel(x, y);
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                if (b > 170 && b > r + 40) count++;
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

    @Test public void statutoryHolidayAndWeatherAreDrawnInTheTopCornersWithoutTouchingTheCentre() throws Exception {
        StudyView view = parkedView();
        try {
            long now = at(2026, 10, 1, 9, 30);
            view.setWallClockForTest(now);
            view.setWeather(new WeatherReport("小雨", 7, now - 10 * 60 * 1000L));
            Bitmap frame = render(view, 4000);
            int leftInk = ink(frame, 20, 6, 450, 88);
            int rightInk = ink(frame, 1450, 6, 1900, 88);
            assertTrue("top-left must show solar + lunar + festival text, got " + leftInk, leftInk > 400);
            assertTrue("top-right must show weather + age text, got " + rightInk, rightInk > 200);
            // v0.6.180: the real "小雨" reading gets a flat blue rain-cloud icon left of the text.
            assertTrue("rain condition must draw its blue rain icon, got "
                    + blue(frame, 1600, 6, 1820, 44), blue(frame, 1600, 6, 1820, 44) > 15);
            assertTrue("国庆节 must be highlighted in statutory amber, got "
                    + amber(frame, 20, 40, 450, 80), amber(frame, 20, 40, 450, 80) > 60);
            // v0.6.176: raised 16 px so the first line aligns with the factory P / 9°C row
            // (gear-row band y 0..55), while the second line stays well above the gauge arc.
            int[] solarRows = inkRows(frame, 20, 0, 470, 44);
            String solarMsg = "solar/clock line must sit in the factory gear-row band, rows "
                    + solarRows[0] + ".." + solarRows[1];
            assertTrue(solarMsg, solarRows[0] >= 8 && solarRows[0] <= 15
                    && solarRows[1] >= 34 && solarRows[1] <= 42);
            int[] lunarRows = inkRows(frame, 20, 40, 470, 82);
            String lunarMsg = "lunar/festival line must clear the gauge arc top, rows "
                    + lunarRows[0] + ".." + lunarRows[1];
            assertTrue(lunarMsg, lunarRows[0] >= 42 && lunarRows[0] <= 50
                    && lunarRows[1] >= 62 && lunarRows[1] <= 72);
            assertTrue("stamp must not clip at the top edge, got " + ink(frame, 20, 0, 540, 8),
                    ink(frame, 20, 0, 540, 8) == 0);
            int[] weatherRows = inkRows(frame, 1450, 0, 1900, 44);
            String weatherMsg = "weather summary must align with the same raised first line, rows "
                    + weatherRows[0] + ".." + weatherRows[1];
            assertTrue(weatherMsg, weatherRows[0] >= 8 && weatherRows[0] <= 15
                    && weatherRows[1] >= 34 && weatherRows[1] <= 42);
            // The column between the stamp and the centre stage/header stays clear.
            assertTrue("gap before the centre block must stay empty, got "
                    + ink(frame, 540, 0, 790, 88), ink(frame, 540, 0, 790, 88) == 0);
            // v0.6.181: other festivals must not inherit the Christmas pine garland.
            assertTrue("non-Christmas festival must not draw pine garland, got "
                    + green(frame, 800, 6, 1580, 64), green(frame, 800, 6, 1580, 64) == 0);
            // The wall clock (HH:mm:ss) sits right of the weekday and ticks every second, while
            // the date / lunar / festival lines above stay byte-identical.
            assertTrue("clock must be drawn right of the weekday, got " + ink(frame, 325, 6, 540, 46),
                    ink(frame, 325, 6, 540, 46) > 100);
            view.setWallClockForTest(now + 1000L);
            Bitmap secondLater = render(view, 4000);
            int clockChanged = diff(frame, secondLater, 325, 6, 540, 46);
            int dateChanged = diff(frame, secondLater, 20, 6, 320, 80);
            assertTrue("clock must refresh when the second changes, changed=" + clockChanged, clockChanged > 20);
            assertTrue("date/lunar lines must stay fixed between seconds, changed=" + dateChanged, dateChanged == 0);
            secondLater.recycle();
            save(frame, "date-weather-stamp-1920x720.png");

            // Losing the weather feed falls back to an honest waiting placeholder, not fake weather.
            view.setWeather(WeatherReport.NONE);
            Bitmap offline = render(view, 4000);
            assertTrue("placeholder must still be drawn in the corner, got "
                    + ink(offline, 1450, 6, 1900, 88), ink(offline, 1450, 6, 1900, 88) > 100);
            assertTrue("offline placeholder must never draw a weather icon, got "
                    + blue(offline, 1600, 6, 1740, 44), blue(offline, 1600, 6, 1740, 44) == 0);
            offline.recycle();
            frame.recycle();
        } finally { view.dispose(); }
    }

    private static void save(Bitmap image, String name) throws Exception {
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(new java.io.File(
                System.getProperty("study.screenshots"), name))) {
            assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }

    @Test public void ordinaryFestivalUsesCalmBlueAndStampSurvivesLyricsMode() throws Exception {
        StudyView view = parkedView();
        try {
            long now = at(2026, 12, 25, 12, 0);
            view.setWallClockForTest(now);
            view.setWeather(new WeatherReport("晴", -3, now - 60000L));
            Bitmap cover = render(view, 4000);
            assertTrue("top-left stamp must be drawn, got " + ink(cover, 20, 6, 450, 88),
                    ink(cover, 20, 6, 450, 88) > 300);
            assertTrue("圣诞节 is an ordinary festival: calm blue label, got "
                    + blue(cover, 20, 40, 450, 80), blue(cover, 20, 40, 450, 80) > 40);
            assertTrue("negative temperatures must stay in the corner stamp, got "
                    + ink(cover, 1450, 6, 1900, 88), ink(cover, 1450, 6, 1900, 88) > 100);
            // v0.6.180: "晴" gets a flat amber sun icon; Christmas gets its tree + snowflakes.
            assertTrue("sunny condition must draw an amber sun icon, got "
                    + amber(cover, 1600, 6, 1830, 44), amber(cover, 1600, 6, 1830, 44) > 40);
            save(cover, "christmas-particles-skin-1920x720.png");
            assertTrue("Christmas decor must draw a clean green tree beside the festival line, got "
                    + green(cover, 455, 40, 535, 84), green(cover, 455, 40, 535, 84) > 180);
            assertTrue("Christmas tree needs gold star and ornaments, got "
                    + amber(cover, 455, 36, 535, 84), amber(cover, 455, 36, 535, 84) > 18);
            // v0.6.192: the horizontal ribbon is gone; Christmas is expressed as a sparse,
            // asymmetric drifting particle scatter of snow, gold, red confetti and pine shards.
            int bandInk = ink(cover, 812, 8, 1552, 62);
            assertTrue("Christmas particle field must be visible, got " + bandInk, bandInk > 220);
            assertTrue("Christmas must not draw the old horizontal gold rule, got "
                    + goldRule(cover, 812, 28, 1552, 36), goldRule(cover, 812, 28, 1552, 36) < 120);
            assertTrue("particles must not form a solid horizontal line, maxRowInk="
                    + maxRowInk(cover, 804, 6, 1560, 62),
                    maxRowInk(cover, 804, 6, 1560, 62) < 100);
            assertTrue("particles must be scattered across the whole band, got "
                    + ink(cover, 812, 8, 1035, 62) + "/" + ink(cover, 1035, 8, 1258, 62)
                    + "/" + ink(cover, 1258, 8, 1481, 62) + "/" + ink(cover, 1481, 8, 1552, 62),
                    ink(cover, 812, 8, 1035, 62) > 20 && ink(cover, 1035, 8, 1258, 62) > 20
                            && ink(cover, 1258, 8, 1481, 62) > 20
                            && ink(cover, 1481, 8, 1552, 62) > 10);
            assertTrue("particles must be irregular, not mirrored about x=1182, mirrorDiff="
                    + mirrorDiff(cover, 804, 6, 1560, 62),
                    mirrorDiff(cover, 804, 6, 1560, 62) > 200);
            assertTrue("Christmas particles need snow/green/red/gold, got "
                    + green(cover, 812, 8, 1552, 62) + "/" + red(cover, 812, 8, 1552, 62)
                    + "/" + goldRule(cover, 812, 8, 1552, 62),
                    green(cover, 812, 8, 1552, 62) > 25
                            && red(cover, 812, 8, 1552, 62) > 25
                            && goldRule(cover, 812, 8, 1552, 62) > 20);
            assertTrue("particles must never spill into the header / weather / gap bands, got "
                    + ink(cover, 540, 0, 790, 88) + "/" + ink(cover, 804, 0, 1560, 6)
                    + "/" + ink(cover, 1150, 66, 1560, 88) + "/" + green(cover, 1580, 6, 1900, 64),
                    ink(cover, 540, 0, 790, 88) == 0 && ink(cover, 804, 0, 1560, 6) == 0
                            && ink(cover, 1150, 66, 1560, 88) == 0
                            && green(cover, 1580, 6, 1900, 64) == 0);
            view.setWallClockForTest(now + 2000L);
            Bitmap drifted = render(view, 4000);
            assertTrue("particles must drift with the wall clock, diff="
                    + diff(cover, drifted, 804, 6, 1560, 62),
                    diff(cover, drifted, 804, 6, 1560, 62) > 40);
            assertTrue("drifting particles must not change the calendar lines, diff="
                    + diff(cover, drifted, 20, 6, 320, 88),
                    diff(cover, drifted, 20, 6, 320, 88) == 0);
            drifted.recycle();
            // Christmas Eve gets its own seed and warm gold-only particle palette.
            view.setWallClockForTest(at(2026, 12, 24, 20, 0));
            Bitmap eve = render(view, 4000);
            assertTrue("Christmas Eve must keep the particle scatter, got "
                    + ink(eve, 812, 8, 1552, 62), ink(eve, 812, 8, 1552, 62) > 220);
            assertTrue("Christmas Eve must be warm gold only, red=" + red(eve, 804, 6, 1560, 62)
                    + "/green=" + green(eve, 804, 6, 1560, 62),
                    red(eve, 804, 6, 1560, 62) == 0 && green(eve, 804, 6, 1560, 62) == 0);
            assertTrue("Christmas Eve ornament palette must differ from Christmas Day, got "
                    + diff(cover, eve, 804, 6, 1560, 62),
                    diff(cover, eve, 804, 6, 1560, 62) > 80);
            save(eve, "christmas-eve-particles-1920x720.png");
            eve.recycle();
            view.setWallClockForTest(at(2026, 3, 4, 12, 0));
            Bitmap plainDay = render(view, 4000);
            // The M-scale gauge geometry is shared by every theme: Christmas must not move a
            // single tick pixel on either the speed or the tachometer arc.
            assertTrue("Christmas must not move the left gauge ticks, got "
                    + diff(cover, plainDay, 140, 90, 460, 600),
                    diff(cover, plainDay, 140, 90, 460, 600) == 0);
            assertTrue("Christmas must not move the right gauge ticks, got "
                    + diff(cover, plainDay, 1460, 90, 1780, 600),
                    diff(cover, plainDay, 1460, 90, 1780, 600) == 0);
            assertTrue("non-holiday days must not draw festive decor, got "
                    + ink(plainDay, 455, 36, 535, 84), ink(plainDay, 455, 36, 535, 84) == 0);
            assertTrue("non-holiday days must not draw snowflakes, got "
                    + ink(plainDay, 1260, 10, 1470, 70), ink(plainDay, 1260, 10, 1470, 70) == 0);
            plainDay.recycle();

            // v0.6.193: every selectable theme skin and decorative plugin band is gone.
            // Ordinary days leave the top band completely empty; only the real calendar
            // stamp (and calendar-driven festive decor on actual festivals) draws ink.
            view.setWallClockForTest(at(2026, 3, 4, 12, 0));
            Bitmap clean = render(view, 4000);
            assertTrue("ordinary days must leave the decorative band empty, got "
                    + ink(clean, 804, 6, 1560, 62), ink(clean, 804, 6, 1560, 62) == 0);
            assertTrue("the corner stamp must stay intact, got "
                    + ink(clean, 20, 6, 450, 88), ink(clean, 20, 6, 450, 88) > 300);
            assertTrue("left gauge ticks must stay identical to the Christmas frame, got "
                    + diff(cover, clean, 140, 90, 460, 600),
                    diff(cover, clean, 140, 90, 460, 600) == 0);
            assertTrue("right gauge ticks must stay identical to the Christmas frame, got "
                    + diff(cover, clean, 1460, 90, 1780, 600),
                    diff(cover, clean, 1460, 90, 1780, 600) == 0);
            save(clean, "design-clean-flat-1920x720.png");
            clean.recycle();

            view.setWallClockForTest(now);
            int rightEdge = rightmostInk(cover, 20, 6, 790, 42);
            assertTrue("even the longest date + clock stays left of the clear centre gap, edge " + rightEdge,
                    rightEdge > 380 && rightEdge < 540);
            save(cover, "christmas-decor-weather-sun-1920x720.png");
            save(cover, "christmas-particles-skin-1920x720.png");
            assertTrue("gap before the centre block must stay empty with a two-digit month, got "
                    + ink(cover, 540, 0, 790, 88), ink(cover, 540, 0, 790, 88) == 0);

            view.setLyrics(true);
            Bitmap lyrics = render(view, 4000);
            assertTrue("the corner stamp stays visible in lyrics mode, got "
                    + ink(lyrics, 20, 6, 450, 88), ink(lyrics, 20, 6, 450, 88) > 300);
            assertTrue(ink(lyrics, 1450, 6, 1900, 88) > 100);
            lyrics.recycle();
            cover.recycle();
        } finally { view.dispose(); }
    }
}
