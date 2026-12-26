package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Calendar stamp correctness: solar date + weekday, Chinese lunar date through the platform ICU
 * calendar, and festival / statutory-holiday labels. Pure formatting, no network or vehicle data.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AlmanacTest {
    private static final TimeZone SHANGHAI = TimeZone.getTimeZone("Asia/Shanghai");

    private static long at(int year, int month, int day, int hour, int minute, TimeZone zone) {
        Calendar calendar = Calendar.getInstance(zone, Locale.CHINA);
        calendar.clear();
        calendar.set(year, month - 1, day, hour, minute, 0);
        return calendar.getTimeInMillis();
    }

    @Test public void solarWeekdayAndLunarDateForAnOrdinaryDay() {
        Almanac a = Almanac.of(at(2026, 12, 25, 12, 0, SHANGHAI), SHANGHAI);
        assertEquals("2026年12月25日", a.solarDate);
        assertEquals("星期五", a.weekday);
        assertEquals("农历丙午年冬月十七", a.lunarDate);
        assertEquals("圣诞节", a.festival);
        assertFalse("圣诞节 is not a statutory holiday", a.statutory);
    }

    @Test public void springFestivalAndNewYearsEveAreStatutory() {
        Almanac newYear = Almanac.of(at(2026, 2, 17, 12, 0, SHANGHAI), SHANGHAI);
        assertEquals("农历丙午年正月初一", newYear.lunarDate);
        assertEquals("春节", newYear.festival);
        assertTrue(newYear.statutory);
        assertEquals("星期二", newYear.weekday);

        Almanac eve = Almanac.of(at(2026, 2, 16, 12, 0, SHANGHAI), SHANGHAI);
        assertEquals("农历乙巳年腊月廿九", eve.lunarDate);
        assertEquals("除夕", eve.festival);
        assertTrue("除夕 has been a statutory holiday since 2025", eve.statutory);
    }

    @Test public void leapMonthIsNamedAndCarriesNoFestival() {
        Almanac leap = Almanac.of(at(2025, 7, 25, 12, 0, SHANGHAI), SHANGHAI);
        assertEquals("农历乙巳年闰六月初一", leap.lunarDate);
        assertEquals("", leap.festival);
        assertFalse(leap.statutory);

        Almanac regular = Almanac.of(at(2025, 8, 25, 12, 0, SHANGHAI), SHANGHAI);
        assertEquals("农历乙巳年七月初三", regular.lunarDate);
    }

    @Test public void statutoryHolidaysAreMarkedAcrossTheYear() {
        String[][] cases = {
                {"2026-01-01", "元旦"}, {"2026-04-05", "清明节"}, {"2026-05-01", "劳动节"},
                {"2026-06-19", "端午节"}, {"2026-09-25", "中秋节"}, {"2026-10-01", "国庆节"}};
        for (String[] item : cases) {
            String[] parts = item[0].split("-");
            Almanac a = Almanac.of(at(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]), 12, 0, SHANGHAI), SHANGHAI);
            assertEquals(item[1], item[1], a.festival);
            assertTrue(item[1] + " must be highlighted as statutory", a.statutory);
        }
    }

    @Test public void ordinaryFestivalsAreLabelledWithoutStatutoryHighlight() {
        String[][] cases = {
                {"2026-02-14", "情人节"}, {"2026-03-08", "妇女节"}, {"2026-03-12", "植树节"},
                {"2026-05-10", "母亲节"}, {"2026-06-21", "父亲节"}};
        for (String[] item : cases) {
            String[] parts = item[0].split("-");
            Almanac a = Almanac.of(at(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                    Integer.parseInt(parts[2]), 12, 0, SHANGHAI), SHANGHAI);
            assertEquals(item[1], item[1], a.festival);
            assertFalse(item[1] + " is not statutory", a.statutory);
        }
    }

    @Test public void localMidnightKeepsTheLocalCivilDayAndLunarNamingStaysReadable() {
        // 2026-12-24 16:30 UTC is already 2026-12-25 00:30 in Shanghai.
        Almanac midnight = Almanac.of(at(2026, 12, 24, 16, 30, TimeZone.getTimeZone("UTC")), SHANGHAI);
        assertEquals("2026年12月25日", midnight.solarDate);
        assertEquals("星期五", midnight.weekday);
        assertEquals("农历丙午年冬月十七", midnight.lunarDate);

        assertEquals("初十", Almanac.lunarDayName(10));
        assertEquals("二十", Almanac.lunarDayName(20));
        assertEquals("廿九", Almanac.lunarDayName(29));
        assertEquals("三十", Almanac.lunarDayName(30));
        assertEquals("甲子", Almanac.sexagenaryYear(1984));
        assertEquals("乙巳", Almanac.sexagenaryYear(2025));
    }
}
