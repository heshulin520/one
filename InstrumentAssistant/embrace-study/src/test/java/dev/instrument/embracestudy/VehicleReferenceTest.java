package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VehicleReferenceTest {
    static JSONObject sample(String field, double raw, long received) throws Exception {
        return new JSONObject().put("field", field).put("support", "ACTIVE")
                .put("subscription_status", "accepted_waiting_callback")
                .put("raw_value", 999)
                .put("callback", new JSONObject().put("status", "callback_received_unverified")
                        .put("raw_value", raw).put("received_elapsed_ms", received));
    }
    static JSONObject report(JSONObject... samples) throws Exception {
        JSONArray array = new JSONArray();
        for (JSONObject sample : samples) array.put(sample);
        return new JSONObject().put("sensor_manager_created", true).put("signals", array);
    }
    @Test public void actualLowercaseSupportAcceptsFreshZeroAndIdleRpmButNotCachedGear() throws Exception {
        JSONObject speed = sample("SENSOR_TYPE_CAR_SPEED_FROM_IPK", 0, 1000).put("support", "active");
        JSONObject rpm = sample("SENSOR_TYPE_RPM", 748.5, 1000).put("support", "active");
        JSONObject gear = sample("SENSOR_TYPE_GEAR", 2097712, 1000).put("support", "active");
        gear.remove("callback");
        VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(report(speed, rpm, gear), 1011);
        assertTrue(frame.hasSpeed(1011));
        assertEquals(0, frame.speed.value, 0);
        assertEquals(748.5, frame.rpm.value, 0);
        assertEquals("", frame.gearLabel(1011));
        assertFalse(frame.hasRpm(3000));
    }
    @Test public void activeComparisonIsExactAndDoesNotAcceptInactiveOrUnknown() throws Exception {
        for (String support : new String[] {"inactive", "INACTIVE", "not_active", "", "unknown", " active "}) {
            assertFalse(SensorSupport.active(support));
            assertFalse(VehicleReferenceFrame.fromProbe(report(
                    sample("SENSOR_TYPE_RPM", 750, 100).put("support", support)), 100).hasRpm(100));
        }
        assertTrue(SensorSupport.active("AcTiVe"));
        assertFalse(SensorSupport.active(null));
    }
    @Test public void activeAcceptedRecentCallbacksReachReferenceValuesAndPreferIpk() throws Exception {
        VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(report(
                sample("SENSOR_TYPE_CAR_SPEED", 10, 100),
                sample("SENSOR_TYPE_CAR_SPEED_FROM_IPK", 20, 100),
                sample("SENSOR_TYPE_RPM", 900, 100)), 100);
        assertEquals(72, frame.speed.value, .01);
        assertEquals(900, frame.rpm.value, .01);
        assertTrue(frame.hasSpeed(2099));
        assertFalse(frame.hasSpeed(2100));
        assertFalse(frame.hasRpm(99));
    }
    @Test public void staleIpkFallsBackToFreshPublicCarSpeedNotCachedReads() throws Exception {
        VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(report(
                sample("SENSOR_TYPE_CAR_SPEED", 10, 2100),
                sample("SENSOR_TYPE_CAR_SPEED_FROM_IPK", 20, 100)), 2100);
        assertEquals(36, frame.speed.value, .01);
        JSONObject cached = sample("SENSOR_TYPE_RPM", 900, 100);
        cached.remove("callback");
        assertNull(VehicleReferenceFrame.fromProbe(report(cached), 100).rpm);
    }
    @Test public void rejectedUnsupportedFutureAndInvalidValuesNeverMakeNumbers() throws Exception {
        for (JSONObject invalid : new JSONObject[] {
                sample("SENSOR_TYPE_RPM", 900, 100).put("subscription_status", "registration_rejected"),
                sample("SENSOR_TYPE_RPM", 900, 100).put("support", "NOT_AVAILABLE"),
                sample("SENSOR_TYPE_RPM", 900, 101),
                sample("SENSOR_TYPE_RPM", -1, 100),
                sample("SENSOR_TYPE_RPM", 10000, 100),
                sample("SENSOR_TYPE_RPM", Float.MIN_VALUE, 100),
                sample("SENSOR_TYPE_CAR_SPEED", 100, 100),
                sample("UNKNOWN", 900, 100)}) {
            VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(report(invalid), 100);
            assertNull(frame.speed);
            assertNull(frame.rpm);
        }
        assertNull(VehicleReferenceFrame.fromProbe(null, 100).rpm);
    }
    @Test public void genuineCallbackZeroIsDisplayableButOneSignalCannotInventTheOther() throws Exception {
        VehicleReferenceFrame frame = VehicleReferenceFrame.fromProbe(
                report(sample("SENSOR_TYPE_RPM", 0, 100)), 100);
        assertTrue(frame.hasRpm(100));
        assertEquals(0, frame.rpm.value, 0);
        assertFalse(frame.hasSpeed(100));
    }
    @Test public void liveReferenceChangesOnlyGaugesAndPreservesTransparentPerimeter() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        StudyView view = new StudyView(context);
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            view.setParkedPreview();
            long now = SystemClock.elapsedRealtime();
            VehicleReferenceFrame values = VehicleReferenceFrame.fromProbe(report(
                    sample("SENSOR_TYPE_CAR_SPEED", 10, now), sample("SENSOR_TYPE_RPM", 900, now)), now);
            view.setVehicleReference(values);
            assertTrue(view.getContentDescription().toString().contains("参考车速"));
            assertTrue(view.getContentDescription().toString().contains("未校准"));
            view.measure(android.view.View.MeasureSpec.makeMeasureSpec(1920, 1073741824),
                    android.view.View.MeasureSpec.makeMeasureSpec(720, 1073741824));
            view.layout(0, 0, 1920, 720);
            SystemClock.sleep(1500);
            view.draw(new Canvas(frame));
            assertEquals(0, frame.getPixel(0, 0));
            assertNull(view.mediaFrame().cover);
            SystemClock.sleep(500);
            assertFalse(values.hasRpm(SystemClock.elapsedRealtime()));
            view.setVehicleReference(VehicleReferenceFrame.empty());
            assertTrue(view.getContentDescription().toString().contains("转速未连接"));
        } finally { view.dispose(); frame.recycle(); }
    }
}
