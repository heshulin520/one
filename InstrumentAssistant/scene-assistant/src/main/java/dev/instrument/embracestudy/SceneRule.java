package dev.instrument.embracestudy;

import org.json.JSONObject;

/** Local preview actions only; no original action string is executable here. */
final class SceneRule {
    enum Trigger { SPEED, GEAR, IGNITION_ON, BT_CONNECT, WIFI_CONNECT }
    enum Action { COVER, LYRICS, PREVIEW_OPEN, PREVIEW_CLOSE }
    final String id, gear, extra;
    final Trigger trigger;
    final Action action;
    final int speedKmh, delaySeconds;
    final boolean oncePerTrip;

    SceneRule(String id, Trigger trigger, int speed, String gear, String extra,
            int delay, boolean once, Action action) {
        if (id == null || id.isEmpty() || id.length() > 80 || trigger == null || action == null
                || speed < 1 || speed > 260 || delay < 0 || delay > 30
                || !validGear(gear) || extra == null || extra.length() > 80)
            throw new IllegalArgumentException("Invalid local scene rule");
        this.id = id; this.trigger = trigger; speedKmh = speed; this.gear = gear;
        this.extra = extra.trim(); delaySeconds = delay; oncePerTrip = once; this.action = action;
    }
    static boolean validGear(String gear) {
        return "P".equals(gear) || "R".equals(gear) || "N".equals(gear)
                || "D".equals(gear) || "M".equals(gear);
    }
    JSONObject toJson() throws org.json.JSONException {
        return new JSONObject().put("id", id).put("trigger", trigger.name()).put("speedKmh", speedKmh)
                .put("gear", gear).put("triggerExtra", extra).put("delaySeconds", delaySeconds)
                .put("oncePerTrip", oncePerTrip).put("previewAction", action.name());
    }
    static SceneRule fromJson(JSONObject json) throws org.json.JSONException {
        Object speed = json.get("speedKmh"), delay = json.get("delaySeconds"), once = json.get("oncePerTrip");
        if (!(speed instanceof Integer) || !(delay instanceof Integer) || !(once instanceof Boolean))
            throw new IllegalArgumentException("Strict numeric rule fields required");
        return new SceneRule(json.getString("id"), Trigger.valueOf(json.getString("trigger")),
                (Integer) speed, json.getString("gear"), json.getString("triggerExtra"),
                (Integer) delay, (Boolean) once, Action.valueOf(json.getString("previewAction")));
    }
    String description() {
        return triggerTitle() + (trigger == Trigger.SPEED ? " ≥ " + speedKmh + " km/h"
                : trigger == Trigger.GEAR ? " → " + gear : extra.isEmpty() ? "" : " → " + extra)
                + " / " + actionTitle(action) + " / " + delaySeconds + "秒"
                + (oncePerTrip ? " / 每程一次" : " / 重复");
    }
    String triggerTitle() {
        switch (trigger) {
            case SPEED: return "车速";
            case GEAR: return "挡位";
            case IGNITION_ON: return "通电";
            case BT_CONNECT: return "蓝牙连接";
            default: return "WiFi 连接";
        }
    }
    static String actionTitle(Action action) {
        switch (action) {
            case COVER: return "封面主题";
            case LYRICS: return "歌词主题";
            case PREVIEW_OPEN: return "打开本页预览";
            default: return "关闭本页预览";
        }
    }
}
