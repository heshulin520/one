package dev.instrument.embracestudy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Weather stamp data path: wttr.in JSON parsing into a Chinese condition + temperature, code
 * label mapping, malformed payload rejection and the preferences cache age. No test touches the
 * network; only the pure parser and cache helpers are exercised.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class WeatherBridgeTest {

    @Test public void parsesWttrCurrentConditionIntoChineseSummary() {
        WeatherReport report = WeatherBridge.parse(
                "{\"current_condition\":[{\"temp_C\":\"7\",\"weatherCode\":\"266\"}]}");
        assertNotNull(report);
        assertTrue(report.valid());
        assertEquals("小雨", report.condition);
        assertEquals(7, report.temperatureC);
        assertEquals("小雨 7°C", report.summary());
    }

    @Test public void mapsCommonWeatherCodesToChineseLabels() {
        assertEquals("晴", WeatherBridge.labelFor(113));
        assertEquals("多云", WeatherBridge.labelFor(116));
        assertEquals("阴", WeatherBridge.labelFor(122));
        assertEquals("小雨", WeatherBridge.labelFor(296));
        assertEquals("中雨", WeatherBridge.labelFor(302));
        assertEquals("大雨", WeatherBridge.labelFor(308));
        assertEquals("雷阵雨", WeatherBridge.labelFor(386));
        assertEquals("小雪", WeatherBridge.labelFor(326));
        assertEquals("大雪", WeatherBridge.labelFor(338));
        assertEquals("雾", WeatherBridge.labelFor(248));
        assertEquals("", WeatherBridge.labelFor(999));
    }

    @Test public void rejectsMissingOrMalformedPayloads() {
        assertNull(WeatherBridge.parse(null));
        assertNull(WeatherBridge.parse(""));
        assertNull(WeatherBridge.parse("not json"));
        assertNull(WeatherBridge.parse("{}"));
        assertNull(WeatherBridge.parse("{\"current_condition\":[]}"));
        assertNull(WeatherBridge.parse("{\"current_condition\":[{\"temp_C\":\"7\"}]}"));
        assertNull(WeatherBridge.parse("{\"current_condition\":[{\"weatherCode\":\"113\"}]}"));
        assertNull(WeatherBridge.parse("{\"current_condition\":[{\"temp_C\":\"oops\",\"weatherCode\":\"113\"}]}"));
    }

    @Test public void cachedReadingRoundTripsAndGoesStaleAfterThreeHours() {
        Context app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences(WeatherBridge.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        WeatherBridge.resetForTest();
        try {
            WeatherReport empty = WeatherBridge.cached(app);
            assertFalse(empty.valid());
            assertEquals("--", empty.summary());

            long at = 1_700_000_000_000L;
            WeatherBridge.saveForTest(app, new WeatherReport("晴", 12, at));
            WeatherBridge.resetForTest();
            WeatherReport loaded = WeatherBridge.cached(app);
            assertTrue(loaded.valid());
            assertEquals("晴 12°C", loaded.summary());
            assertFalse(loaded.stale(at + WeatherReport.STALE_MILLIS - 1));
            assertTrue(loaded.stale(at + WeatherReport.STALE_MILLIS + 1));
            assertTrue("an invalid reading always counts as stale", WeatherReport.NONE.stale(at));
        } finally {
            WeatherBridge.resetForTest();
            app.getSharedPreferences(WeatherBridge.PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        }
    }
}
