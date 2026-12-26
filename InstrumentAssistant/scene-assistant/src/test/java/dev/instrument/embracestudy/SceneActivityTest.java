package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.widget.Button;
import java.util.Collections;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SceneActivityTest {
    @Test public void defaultThemeHasNoSyntheticTelemetryOrSong() {
        try (ActivityController<SceneAssistantActivity> page = Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            assertFalse(page.get().engine().active());
            assertTrue(page.get().preview().isParkedPreview());
            assertEquals("parked-no-song", page.get().preview().mediaFrame().id);
            assertFalse(page.get().preview().vehicleReference().hasSpeed(0));
            // The rehearsal preview runs the labelled local demo cycle (red -> green -> yellow)
            // so the parked page can show every lamp colour without a live navigation source.
            assertEquals(TrafficLightCountdown.Mode.DEMO, page.get().preview().trafficCountdown().mode);
        }
    }
    @Test public void manualThemeChangesPreserveInsetAndNoData() {
        try (ActivityController<SceneAssistantActivity> page = Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            ((Button) page.get().findViewById(R.id.scene_lyrics)).performClick();
            assertTrue(page.get().preview().isLyrics()); assertTrue(page.get().preview().isInset());
            ((Button) page.get().findViewById(R.id.scene_cover)).performClick();
            assertFalse(page.get().preview().isLyrics());
            assertEquals("parked-no-song", page.get().preview().mediaFrame().id);
        }
    }
    @Test public void storedRulesNeverRestoreArmedState() {
        SceneRule s = new SceneRule("saved", SceneRule.Trigger.SPEED, 15, "D", "", 2, true, SceneRule.Action.LYRICS);
        try (ActivityController<SceneAssistantActivity> page = Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            page.get().replaceRules(Collections.singletonList(s));
        }
        try (ActivityController<SceneAssistantActivity> page = Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            assertFalse(page.get().engine().active()); assertEquals(0, page.get().engine().pendingCount());
        }
    }
    @Test public void strictJsonRejectsVehicleAndUnknownActions() throws Exception {
        SceneRule s = new SceneRule("json", SceneRule.Trigger.SPEED, 15, "D", "", 0, true, SceneRule.Action.COVER);
        assertEquals(s.description(), SceneRule.fromJson(s.toJson()).description());
        JSONObject json = s.toJson().put("previewAction", "DASHBOARD_OPEN");
        assertThrows(IllegalArgumentException.class, () -> SceneRule.fromJson(json));
        JSONObject floating = s.toJson().put("speedKmh", 1.5);
        assertThrows(IllegalArgumentException.class, () -> SceneRule.fromJson(floating));
    }
    @Test public void parametersHaveExplicitBounds() {
        assertThrows(IllegalArgumentException.class, () ->
                new SceneRule("x", SceneRule.Trigger.SPEED, 0, "D", "", 0, true, SceneRule.Action.COVER));
        assertThrows(IllegalArgumentException.class, () ->
                new SceneRule("x", SceneRule.Trigger.SPEED, 15, "X", "", 31, true, SceneRule.Action.COVER));
    }
}
