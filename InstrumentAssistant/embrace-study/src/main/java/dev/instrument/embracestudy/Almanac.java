package dev.instrument.embracestudy;

import android.icu.util.ChineseCalendar;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/**
 * Calendar stamp for the parked cluster: solar year-month-day with weekday, the Chinese lunar
 * date (sexagenary year, month, day, leap month) and a festival / statutory-holiday label.
 *
 * <p>Everything is derived from an epoch-millisecond value plus a time zone, using the platform
 * ICU {@link ChineseCalendar}; no network, no vehicle interface and no stored table that could
 * drift. Statutory holidays are the seven nationwide ones (元旦 / 春节 / 除夕 / 清明节 / 劳动节 /
 * 端午节 / 中秋节 / 国庆节); the yearly 调休 arrangement (which days are 休 / 班) is published per
 * year and is deliberately not guessed. Other common festivals are marked as ordinary labels.
 */
final class Almanac {
    private static final String[] GAN = {"甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸"};
    private static final String[] ZHI = {"子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥"};
    private static final String[] MONTHS = {"正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊"};
    private static final String[] WEEKDAYS = {
            "", "星期日", "星期一", "星期二", "星期三", "星期四", "星期五", "星期六"};
    private static final String[] DIGITS = {"", "一", "二", "三", "四", "五", "六", "七", "八", "九"};
    private static final Set<String> STATUTORY = new HashSet<>(Arrays.asList(
            "元旦", "春节", "除夕", "清明节", "劳动节", "端午节", "中秋节", "国庆节"));

    final String solarDate;
    final String weekday;
    final String lunarDate;
    final String festival;
    final boolean statutory;

    private Almanac(String solarDate, String weekday, String lunarDate, String festival) {
        this.solarDate = solarDate;
        this.weekday = weekday;
        this.lunarDate = lunarDate;
        this.festival = festival == null ? "" : festival;
        this.statutory = STATUTORY.contains(this.festival);
    }

    static Almanac of(long epochMillis, TimeZone timeZone) {
        TimeZone zone = timeZone == null ? TimeZone.getDefault() : timeZone;
        Calendar solar = Calendar.getInstance(zone, Locale.CHINA);
        solar.setTimeInMillis(epochMillis);
        int year = solar.get(Calendar.YEAR);
        int month = solar.get(Calendar.MONTH) + 1;
        int day = solar.get(Calendar.DAY_OF_MONTH);
        int dow = solar.get(Calendar.DAY_OF_WEEK);

        ChineseCalendar lunar = lunarAt(epochMillis, zone);
        int lunarMonth = lunar.get(ChineseCalendar.MONTH) + 1;
        int lunarDay = lunar.get(ChineseCalendar.DAY_OF_MONTH);
        boolean leap = lunar.get(ChineseCalendar.IS_LEAP_MONTH) == 1;
        int lunarYear = lunar.get(ChineseCalendar.EXTENDED_YEAR) - 2637;

        // 除夕 is the last day of the twelfth lunar month: the next civil day is 正月初一.
        Calendar tomorrow = Calendar.getInstance(zone, Locale.CHINA);
        tomorrow.setTimeInMillis(epochMillis);
        tomorrow.add(Calendar.DAY_OF_MONTH, 1);
        ChineseCalendar nextLunar = lunarAt(tomorrow.getTimeInMillis(), zone);
        boolean newYearEve = lunarMonth == 12 && !leap
                && nextLunar.get(ChineseCalendar.MONTH) == 0
                && nextLunar.get(ChineseCalendar.DAY_OF_MONTH) == 1;

        String festival = lunarFestival(lunarMonth, lunarDay, leap, newYearEve);
        if (festival.isEmpty()) festival = solarFestival(year, month, day, dow);

        return new Almanac(
                year + "年" + month + "月" + day + "日",
                WEEKDAYS[dow],
                "农历" + sexagenaryYear(lunarYear) + "年" + lunarMonthName(lunarMonth, leap)
                        + lunarDayName(lunarDay),
                festival);
    }

    private static ChineseCalendar lunarAt(long epochMillis, TimeZone zone) {
        ChineseCalendar lunar = new ChineseCalendar(
                android.icu.util.TimeZone.getTimeZone(zone.getID()));
        lunar.setTimeInMillis(epochMillis);
        return lunar;
    }

    /** 1984 is 甲子: a lunar year Y maps to index (Y - 4) mod 60. */
    static String sexagenaryYear(int lunarYear) {
        int index = Math.floorMod(lunarYear - 4, 60);
        return "" + GAN[index % 10] + ZHI[index % 12];
    }

    static String lunarMonthName(int month, boolean leap) {
        if (month < 1 || month > 12) return "";
        return (leap ? "闰" : "") + MONTHS[month - 1] + "月";
    }

    static String lunarDayName(int day) {
        if (day < 1 || day > 30) return "";
        if (day == 10) return "初十";
        if (day == 20) return "二十";
        if (day == 30) return "三十";
        if (day < 10) return "初" + DIGITS[day];
        if (day < 20) return "十" + DIGITS[day - 10];
        return "廿" + DIGITS[day - 20];
    }

    private static String lunarFestival(int month, int day, boolean leap, boolean newYearEve) {
        if (newYearEve) return "除夕";
        if (leap) return "";
        if (month == 1 && day == 1) return "春节";
        if (month == 1 && day == 15) return "元宵节";
        if (month == 5 && day == 5) return "端午节";
        if (month == 7 && day == 7) return "七夕";
        if (month == 7 && day == 15) return "中元节";
        if (month == 8 && day == 15) return "中秋节";
        if (month == 9 && day == 9) return "重阳节";
        if (month == 12 && day == 8) return "腊八节";
        if (month == 12 && day == 23) return "小年";
        return "";
    }

    private static String solarFestival(int year, int month, int day, int dow) {
        if (month == 1 && day == 1) return "元旦";
        if (month == 2 && day == 14) return "情人节";
        if (month == 3 && day == 8) return "妇女节";
        if (month == 3 && day == 12) return "植树节";
        if (month == 4 && day == 1) return "愚人节";
        if (month == 4 && day == qingmingDay(year)) return "清明节";
        if (month == 5 && day == 1) return "劳动节";
        if (month == 5 && day == 4) return "青年节";
        if (month == 5 && dow == Calendar.SUNDAY && day >= 8 && day <= 14) return "母亲节";
        if (month == 6 && day == 1) return "儿童节";
        if (month == 6 && dow == Calendar.SUNDAY && day >= 15 && day <= 21) return "父亲节";
        if (month == 7 && day == 1) return "建党节";
        if (month == 8 && day == 1) return "建军节";
        if (month == 9 && day == 10) return "教师节";
        if (month == 10 && day == 1) return "国庆节";
        if (month == 12 && day == 24) return "平安夜";
        if (month == 12 && day == 25) return "圣诞节";
        return "";
    }

    /**
     * 清明 falls on April 4 or 5 (occasionally 6 in a leap century). The century formula
     * [Y*0.2422 + C] - [Y/4] with C=4.81 is valid for 2000-2099; other years keep April 5.
     */
    static int qingmingDay(int year) {
        if (year < 2000 || year > 2099) return 5;
        int y = year % 100;
        return (int) Math.floor(y * 0.2422 + 4.81) - y / 4;
    }
}
