package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The 0.6.31 protocol probe only recorded counters; the driver had to send the report back to
 * learn what they meant. These checks pin the on-device verdict so both real-car runs are
 * self-explanatory, and that the verdict never turns into a write.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class LightProbeTest {

    private static JSONObject verdict(int single, int group) {
        return NavigationJsonBridge.lightProbeConclusion(single, group);
    }

    @Test public void neitherProtocolArrivedMeansNotDelivered() {
        JSONObject result = verdict(0, 0);
        assertEquals("not_delivered", result.optString("conclusion"));
        assertTrue(result.optBoolean("requires_two_rounds"));
        assertTrue(result.optString("next_action").contains("subscribe_attempts"));
        assertEquals("the verdict must not send anything", 0, result.optInt("requests_sent"));
    }

    @Test public void bothProtocolsArrivedMeansDecodingIsTheOnlyGap() {
        JSONObject result = verdict(3, 5);
        assertEquals("delivered_both", result.optString("conclusion"));
        assertFalse(result.optBoolean("requires_two_rounds"));
        assertTrue(result.optString("next_action").contains("protocol_key_shape"));
        assertEquals(0, result.optInt("requests_sent"));
    }

    @Test public void onlyCruiseGroupArrivedStillNeedsTheNavigationRound() {
        JSONObject result = verdict(0, 5);
        assertEquals("delivered_cruise_group_only", result.optString("conclusion"));
        assertTrue(result.optBoolean("requires_two_rounds"));
    }

    @Test public void onlySingleLightArrivedStillNeedsTheCruiseRound() {
        JSONObject result = verdict(3, 0);
        assertEquals("delivered_single_light_only", result.optString("conclusion"));
        assertTrue(result.optBoolean("requires_two_rounds"));
        assertTrue(result.optString("next_action").contains("cruise"));
    }
}
