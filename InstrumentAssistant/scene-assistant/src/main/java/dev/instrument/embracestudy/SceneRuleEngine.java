package dev.instrument.embracestudy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reconstructed task semantics. The caller provides synthetic foreground events only. */
final class SceneRuleEngine {
    static final int MAX_RULES = 16, MAX_PENDING = 64;
    static final class Event {
        final SceneRule.Trigger trigger;
        final double speed;
        final String value;
        final boolean ignitionOn;
        Event(SceneRule.Trigger trigger, double speed, String value, boolean ignitionOn) {
            this.trigger = trigger; this.speed = speed; this.value = value; this.ignitionOn = ignitionOn;
        }
    }
    private static final class Pending {
        final SceneRule rule;
        final long at;
        Pending(SceneRule rule, long at) { this.rule = rule; this.at = at; }
    }
    private final List<SceneRule> rules = new ArrayList<>();
    private final List<Pending> pending = new ArrayList<>();
    private final Set<String> consumed = new HashSet<>();
    private final Map<String, Boolean> speedReady = new HashMap<>();
    private final Map<String, Long> lastDispatch = new HashMap<>();
    private String lastGear;
    private Boolean ignition;
    private boolean active;

    void replace(List<SceneRule> next) {
        Set<String> ids = new HashSet<>();
        if (next.size() > MAX_RULES) throw new IllegalArgumentException("Rule limit");
        for (SceneRule rule : next)
            if (rule == null || !ids.add(rule.id)) throw new IllegalArgumentException("Null rule or duplicate ID");
        stop();
        rules.clear(); rules.addAll(next);
    }
    void start() { active = true; }
    void stop() { active = false; resetTrip(); }
    boolean active() { return active; }
    int pendingCount() { return pending.size(); }
    void resetTrip() {
        pending.clear(); consumed.clear(); speedReady.clear(); lastDispatch.clear();
        lastGear = null; ignition = null;
    }
    int accept(Event event, long now) {
        if (!active || event == null || event.trigger == null || now < 0) return 0;
        if (event.trigger == SceneRule.Trigger.SPEED
                && (!Double.isFinite(event.speed) || event.speed < 0 || event.speed > 260)) return 0;
        if (event.trigger == SceneRule.Trigger.GEAR && !SceneRule.validGear(event.value)) return 0;
        if ((event.trigger == SceneRule.Trigger.BT_CONNECT || event.trigger == SceneRule.Trigger.WIFI_CONNECT)
                && (event.value == null || event.value.length() > 80)) return 0;
        String oldGear = lastGear;
        Boolean wasOn = ignition;
        if (event.trigger == SceneRule.Trigger.GEAR) lastGear = event.value;
        if (event.trigger == SceneRule.Trigger.IGNITION_ON) {
            ignition = event.ignitionOn;
            if (!event.ignitionOn) {
                // Safer than the original: trip end also cancels delayed preview actions.
                resetTrip(); ignition = false; return 0;
            }
        }
        int scheduled = 0;
        for (SceneRule rule : rules) {
            if (rule.trigger != event.trigger) continue;
            boolean matches;
            switch (rule.trigger) {
                case SPEED:
                    boolean ready = speedReady.getOrDefault(rule.id, true);
                    matches = event.speed >= rule.speedKmh && ready;
                    if (!rule.oncePerTrip && event.speed < rule.speedKmh - 2)
                        speedReady.put(rule.id, true);
                    break;
                case GEAR:
                    matches = oldGear != null && !event.value.equals(oldGear) && event.value.equals(rule.gear);
                    break;
                case IGNITION_ON: matches = event.ignitionOn && !Boolean.TRUE.equals(wasOn); break;
                default:
                    matches = rule.extra.isEmpty() || rule.extra.equalsIgnoreCase(event.value);
            }
            boolean once = rule.oncePerTrip && rule.trigger != SceneRule.Trigger.BT_CONNECT
                    && rule.trigger != SceneRule.Trigger.WIFI_CONNECT;
            Long previous = lastDispatch.get(rule.id);
            if (matches && rule.trigger == SceneRule.Trigger.SPEED) speedReady.put(rule.id, false);
            if (!matches || (once && consumed.contains(rule.id)) || pending.size() >= MAX_PENDING
                    || (rule.trigger != SceneRule.Trigger.GEAR && previous != null && now - previous < 3000))
                continue;
            lastDispatch.put(rule.id, now);
            if (once) consumed.add(rule.id);
            pending.add(new Pending(rule, now + rule.delaySeconds * 1000L));
            scheduled++;
        }
        return scheduled;
    }
    List<SceneRule.Action> tick(long now) {
        List<SceneRule.Action> result = new ArrayList<>();
        if (!active) return result;
        java.util.Iterator<Pending> iterator = pending.iterator();
        while (iterator.hasNext()) {
            Pending item = iterator.next();
            if (now >= item.at) { result.add(item.rule.action); iterator.remove(); }
        }
        return result;
    }
}
