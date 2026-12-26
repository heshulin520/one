package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class SceneRuleEngineTest {
    private SceneRule rule(String id, SceneRule.Trigger trigger, boolean once, int delay) {
        return new SceneRule(id, trigger, 15, "D", "car", delay, once, SceneRule.Action.LYRICS);
    }
    private SceneRuleEngine engine(SceneRule... rules) {
        SceneRuleEngine result = new SceneRuleEngine();
        result.replace(Arrays.asList(rules)); result.start(); return result;
    }
    private SceneRuleEngine.Event speed(double value) {
        return new SceneRuleEngine.Event(SceneRule.Trigger.SPEED, value, null, false);
    }
    private SceneRuleEngine.Event gear(String value) {
        return new SceneRuleEngine.Event(SceneRule.Trigger.GEAR, 0, value, false);
    }
    private SceneRuleEngine.Event on(boolean value) {
        return new SceneRuleEngine.Event(SceneRule.Trigger.IGNITION_ON, 0, null, value);
    }
    @Test public void thresholdAndHysteresis() {
        SceneRuleEngine e = engine(rule("s", SceneRule.Trigger.SPEED, false, 0));
        assertEquals(0, e.accept(speed(14.9), 0));
        assertEquals(1, e.accept(speed(15), 1)); e.tick(1);
        assertEquals(0, e.accept(speed(20), 4000));
        e.accept(speed(13), 5000);
        assertEquals(0, e.accept(speed(15), 6000));
        e.accept(speed(12.99), 7000);
        assertEquals(1, e.accept(speed(15), 8000));
    }
    @Test public void speedOnceAndTripReset() {
        SceneRuleEngine e = engine(rule("s", SceneRule.Trigger.SPEED, true, 0));
        assertEquals(1, e.accept(speed(15), 0)); e.tick(0);
        e.accept(speed(0), 4000);
        assertEquals(0, e.accept(speed(15), 5000));
        e.resetTrip();
        assertEquals(1, e.accept(speed(15), 6000));
    }
    @Test public void speedCooldownStillConsumesThresholdCrossing() {
        SceneRuleEngine e = engine(rule("s", SceneRule.Trigger.SPEED, false, 0));
        e.accept(speed(15), 0); e.tick(0); e.accept(speed(0), 10);
        assertEquals(0, e.accept(speed(15), 20));
        assertEquals(0, e.accept(speed(15), 4000));
        e.accept(speed(0), 5000);
        assertEquals(1, e.accept(speed(15), 6000));
    }
    @Test public void firstGearIsBaselineAndSameGearDoesNotTrigger() {
        SceneRuleEngine e = engine(rule("g", SceneRule.Trigger.GEAR, false, 0));
        assertEquals(0, e.accept(gear("D"), 0));
        assertEquals(0, e.accept(gear("D"), 1));
        e.accept(gear("P"), 2);
        assertEquals(1, e.accept(gear("D"), 3)); e.tick(3);
        assertEquals(0, e.accept(gear("D"), 4));
        e.accept(gear("P"), 5);
        assertEquals(1, e.accept(gear("D"), 6));
    }
    @Test public void gearOnceAndOffResetsTrip() {
        SceneRuleEngine e = engine(rule("g", SceneRule.Trigger.GEAR, true, 0));
        e.accept(gear("P"), 0);
        assertEquals(1, e.accept(gear("D"), 1)); e.tick(1);
        e.accept(gear("P"), 2);
        assertEquals(0, e.accept(gear("D"), 3));
        e.accept(on(false), 4); e.accept(gear("P"), 5);
        assertEquals(1, e.accept(gear("D"), 6));
    }
    @Test public void ignitionEdgeAndFirstOn() {
        SceneRuleEngine e = engine(rule("i", SceneRule.Trigger.IGNITION_ON, false, 0));
        assertEquals(1, e.accept(on(true), 0)); e.tick(0);
        assertEquals(0, e.accept(on(true), 4000));
        e.accept(on(false), 5000);
        assertEquals(1, e.accept(on(true), 6000));
    }
    @Test public void connectionMatchAndCooldown() {
        SceneRuleEngine e = engine(rule("b", SceneRule.Trigger.BT_CONNECT, true, 0));
        assertEquals(0, e.accept(new SceneRuleEngine.Event(SceneRule.Trigger.BT_CONNECT, 0, "other", false), 0));
        SceneRuleEngine.Event car = new SceneRuleEngine.Event(SceneRule.Trigger.BT_CONNECT, 0, "CAR", false);
        assertEquals(1, e.accept(car, 1)); e.tick(1);
        assertEquals(0, e.accept(car, 3000));
        assertEquals(1, e.accept(car, 3001));
    }
    @Test public void wifiEmptyMeansAnyConnection() {
        SceneRule r = new SceneRule("w", SceneRule.Trigger.WIFI_CONNECT, 15, "D", "", 0, false, SceneRule.Action.COVER);
        SceneRuleEngine e = engine(r);
        assertEquals(1, e.accept(new SceneRuleEngine.Event(SceneRule.Trigger.WIFI_CONNECT, 0, "test-only", false), 0));
    }
    @Test public void delayIsExactAndOnlyLocalActions() {
        SceneRuleEngine e = engine(rule("s", SceneRule.Trigger.SPEED, true, 2));
        e.accept(speed(15), 0);
        assertTrue(e.tick(1999).isEmpty());
        assertEquals(Collections.singletonList(SceneRule.Action.LYRICS), e.tick(2000));
        assertTrue(e.tick(2001).isEmpty());
        assertEquals(4, SceneRule.Action.values().length);
    }
    @Test public void stopAndReplaceCancelPendingAndDoNotAutoArm() {
        SceneRule s = rule("s", SceneRule.Trigger.SPEED, true, 2);
        SceneRuleEngine e = engine(s); e.accept(speed(15), 0);
        e.stop(); assertEquals(0, e.pendingCount()); assertTrue(e.tick(5000).isEmpty());
        e.start(); e.accept(speed(15), 6000); e.replace(Collections.singletonList(s));
        assertFalse(e.active()); assertEquals(0, e.pendingCount()); assertTrue(e.tick(10000).isEmpty());
    }
    @Test public void tripEndCancelsDelayedAction() {
        SceneRuleEngine e = engine(rule("s", SceneRule.Trigger.SPEED, true, 2));
        e.accept(speed(15), 0); e.accept(on(false), 1);
        assertTrue(e.tick(3000).isEmpty()); assertEquals(0, e.pendingCount());
    }
    @Test public void invalidEventsDoNotEnterEngine() {
        SceneRuleEngine e = engine(rule("s", SceneRule.Trigger.SPEED, true, 0));
        for (double value : new double[] {-1, 261, Double.NaN, Double.POSITIVE_INFINITY})
            assertEquals(0, e.accept(speed(value), 0));
        assertEquals(0, e.accept(gear("unknown"), 0));
        assertEquals(0, e.accept(null, 0));
        assertEquals(0, e.accept(speed(15), -1));
        assertEquals(0, e.pendingCount());
    }
    @Test public void pendingQueueIsBounded() {
        SceneRuleEngine e = engine(rule("g", SceneRule.Trigger.GEAR, false, 30));
        e.accept(gear("P"), 0);
        for (int i = 0; i < 100; i++) { e.accept(gear("D"), i); e.accept(gear("P"), i); }
        assertEquals(SceneRuleEngine.MAX_PENDING, e.pendingCount());
    }
    @Test public void tooManyRulesAndDuplicateIdsAreRejected() {
        SceneRule s = rule("s", SceneRule.Trigger.SPEED, true, 0);
        assertThrows(IllegalArgumentException.class, () -> engine(s, s));
        List<SceneRule> list = new ArrayList<>();
        for (int i = 0; i < 17; i++) list.add(rule("s" + i, SceneRule.Trigger.SPEED, true, 0));
        assertThrows(IllegalArgumentException.class, () -> new SceneRuleEngine().replace(list));
    }
    @Test public void catalogDistinguishesDynamicAndLegacyEntrypoints() {
        assertEquals(22, SceneCatalog.ENTRIES.size());
        assertEquals(19, SceneCatalog.ENTRIES.stream().filter(e -> e.source.contains("动态")).count());
        assertEquals(3, SceneCatalog.ENTRIES.stream().filter(e -> e.id.startsWith("legacy")).count());
        assertEquals(22, SceneCatalog.ENTRIES.stream().map(e -> e.id).distinct().count());
    }
}
