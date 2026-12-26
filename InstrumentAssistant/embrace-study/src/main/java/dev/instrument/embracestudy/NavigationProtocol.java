package dev.instrument.embracestudy;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Numeric-only decoding of d6's observed JSON protocols. Never retains routes or coordinates. */
final class NavigationProtocol {
    static final int MAX_CHARS = 65_536;
    /** Upper bound on recorded field names, so one hostile message cannot bloat the evidence. */
    static final int MAX_KEYS = 32;
    /** Longest accepted field name; anything else is treated as noise rather than a key. */
    static final int MAX_KEY_CHARS = 32;
    static final class Update {
        int protocol = -1;
        boolean lightChanged, routeChanged, guidanceChanged;
        String status = "ignored_protocol";
        TrafficLightCountdown light = TrafficLightCountdown.waiting();
        NavigationRoute route = NavigationRoute.noData();
        NavigationGuidance guidance = NavigationGuidance.waiting();
        JSONObject guidanceFields = new JSONObject();
        /**
         * Field names only, never values. This is the probe that answers "does 80194 arrive, and
         * under which keys" without retaining coordinates, road names or light states.
         */
        JSONArray keyShape = new JSONArray();
    }

    static Update decode(String json, long now) {
        Update update = new Update();
        if (json == null || json.length() > MAX_CHARS) {
            update.status = "invalid_message";
            return update;
        }
        try {
            JSONObject root = new JSONObject(json);
            update.protocol = integer(root, "protocolId", -1);
            update.keyShape = keyShape(root);
            JSONObject data = root.optJSONObject("data");
            if (update.protocol == 80189) {
                update.lightChanged = true;
                update.status = "light_cleared";
                if (data == null) return update;
                TrafficLightCountdown.Slot slot = slot(data);
                if (slot != null) {
                    update.light = TrafficLightCountdown.liveSlots(
                            java.util.Collections.singletonList(slot), now);
                    update.status = update.light.mode == TrafficLightCountdown.Mode.LIVE
                            ? "source_reported_light" : "light_cleared";
                }
            } else if (update.protocol == 80194) {
                update.lightChanged = true;
                update.status = "light_cleared";
                if (data == null) return update;
                // 80194 carries a group of lights: Amap 9.5 serialises them as "trafficLights",
                // earlier probes showed the same array under "data". Cruise (no route) rounds
                // use the same public AIDL: the reference assistant logs "[80194] No cruise
                // traffic lights in data, hiding lights" and drives a separate
                // updateCruiseTrafficLight component, so a cruise-named container is accepted
                // too. Every entry still needs its own verified phase and matching countdown.
                JSONArray lights = data.optJSONArray("data");
                if (lights == null) lights = data.optJSONArray("trafficLights");
                if (lights == null) lights = data.optJSONArray("cruiseTrafficLights");
                if (lights == null || lights.length() == 0 || lights.length() > 64) return update;
                // Some 9.5 builds put the lane directions in a sibling array instead of repeating
                // "dir" inside every light entry. Read it only for entries that did not report a
                // direction themselves; never turn a missing direction into a guessed arrow.
                JSONArray directions = data.optJSONArray("dirs");
                if (directions == null) directions = data.optJSONArray("directions");
                if (directions == null) directions = data.optJSONArray("direction");
                java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
                for (int i = 0; i < lights.length()
                        && slots.size() < TrafficLightCountdown.MAX_SLOTS; i++) {
                    JSONObject entry = lights.optJSONObject(i);
                    TrafficLightCountdown.Slot slot = entry == null ? null : slot(entry);
                    if (slot == null) continue;
                    if (slot.direction < 0 && directions != null)
                        slot = new TrafficLightCountdown.Slot(slot.phase, slot.seconds,
                                arrayInteger(directions, i, -1));
                    slots.add(slot);
                }
                if (slots.isEmpty()) return update;
                update.light = TrafficLightCountdown.liveSlots(slots, now);
                if (update.light.mode == TrafficLightCountdown.Mode.LIVE) {
                    update.status = slots.size() == 1 ? "source_reported_light"
                            : "source_reported_light_group_" + slots.size();
                }
            } else if (update.protocol == 30407) {
                update.guidanceChanged = true;
                if (data != null) {
                    for (String key : new String[] {"newIcon", "icon", "turnId", "type", "guideType",
                            "segRemainDistance", "segRemainDis", "carDirection", "roundAboutNum"}) {
                        int value = integer(data, key, Integer.MIN_VALUE);
                        if (value != Integer.MIN_VALUE) update.guidanceFields.put(key, value);
                    }
                    update.guidanceFields.put("next_road_present", data.opt("nextRoadName") instanceof String
                            && !data.optString("nextRoadName").trim().isEmpty());
                }
                update.guidance = NavigationGuidance.decode(data, now);
                update.status = update.guidance.visible(now) ? "source_reported_guidance" : "guidance_cleared";
            } else if (update.protocol == 30435) {
                update.routeChanged = true;
                update.status = "route_cleared";
                if (data == null) return update;
                JSONArray segments = data.optJSONArray("tmcInfoList");
                if (segments == null || segments.length() == 0 || segments.length() > 256) return update;
                java.util.List<Integer> validStatuses = new java.util.ArrayList<>(), validLengths = new java.util.ArrayList<>();
                for (int i = 0; i < segments.length(); i++) {
                    JSONObject segment = segments.optJSONObject(i);
                    if (segment == null) continue;
                    int status = integer(segment, "status", -1), length = integer(segment, "distance", -1);
                    if (status < 0 || status > 5 || length <= 0) continue;
                    validStatuses.add(status);
                    validLengths.add(length);
                }
                if (validLengths.isEmpty()) return update;
                int[] statuses = new int[validLengths.size()], lengths = new int[validLengths.size()];
                for (int i = 0; i < lengths.length; i++) {
                    statuses[i] = validStatuses.get(i); lengths[i] = validLengths.get(i);
                }
                update.route = NavigationRoute.live(integer(data, "totalDistance", -1),
                        integer(data, "remainDistance", -1), statuses, lengths, now);
                update.status = update.route.mode == NavigationRoute.Mode.LIVE
                        ? validLengths.size() == segments.length() ? "source_reported_route"
                                : "source_reported_route_filtered_invalid_segments" : "route_cleared";
            } else if (update.protocol == 30200 && data != null) {
                int state = integer(data, "autoStatus", -1);
                if (state == 9 || state == 17 || state == 18 || state == 29) {
                    update.lightChanged = update.routeChanged = update.guidanceChanged = true;
                    update.status = "navigation_ended";
                }
            } else if (update.protocol == 30201 && data != null) {
                // 30201 is the only id the head unit ever pushed before the subscription was added.
                // Only decode it when the light fields are actually present; anything else stays
                // "ignored_protocol" so a status heartbeat can never be mistaken for a light.
                TrafficLightCountdown.Slot slot = slot(data);
                if (slot != null) {
                    update.lightChanged = true;
                    update.light = TrafficLightCountdown.liveSlots(
                            java.util.Collections.singletonList(slot), now);
                    update.status = update.light.mode == TrafficLightCountdown.Mode.LIVE
                            ? "source_reported_light_in_status_message" : "light_cleared";
                }
            }
        } catch (JSONException invalid) { update.status = "invalid_message"; }
        return update;
    }

    /**
     * Collects the message's field names (up to {@link #MAX_KEYS}) with one level of object and
     * array-element descent. Values are never read, so nothing personal or positional is retained.
     */
    static JSONArray keyShape(JSONObject root) {
        JSONArray shape = new JSONArray();
        collectKeys(root, "", shape, new HashSet<>());
        return shape;
    }

    private static void collectKeys(JSONObject object, String prefix, JSONArray shape, Set<String> seen) {
        if (object == null || shape.length() >= MAX_KEYS || prefix.length() > MAX_KEY_CHARS) return;
        for (Iterator<String> keys = object.keys(); keys.hasNext();) {
            String key = keys.next();
            if (key == null || key.length() == 0 || key.length() > MAX_KEY_CHARS) continue;
            if (!key.matches("[A-Za-z0-9_]+")) continue;
            String path = prefix + key;
            if (seen.add(path) && shape.length() < MAX_KEYS) shape.put(path);
            Object value = object.opt(key);
            if (shape.length() >= MAX_KEYS) return;
            if (value instanceof JSONObject) {
                collectKeys((JSONObject) value, path + ".", shape, seen);
            } else if (value instanceof JSONArray) {
                JSONArray array = (JSONArray) value;
                JSONObject first = array.optJSONObject(0);
                if (first != null) collectKeys(first, path + "[0].", shape, seen);
            }
        }
    }

    /**
     * Decodes one light entry from the Amap 9.5 protocol model (trafficLightStatus, dir,
     * redLightCountDownSeconds, greenLightLastSecond) with older alias names kept. Returns null
     * unless the entry names a known phase with a plausible phase-specific countdown, so a
     * heart-beat, contradictory or partial payload never becomes a light.
     */
    private static TrafficLightCountdown.Slot slot(JSONObject data) {
        if (data == null) return null;
        int status = first(data, "trafficLightStatus", "trafficLightState", "TRAFFIC_LIGHT_STATUS");
        if (status == 7) return null;
        // Prefer the first POSITIVE countdown across the known spellings: a heartbeat/placeholder
        // "0" in one alias (e.g. a green light that only carries greenLightCountDownSeconds while
        // greenLightLastSecond stays 0) must not mask the real remaining seconds and drop the
        // lamp, which is what made green lights disappear from the capsule.
        int red = positive(data, "redLightCountDownSeconds", "redLightCountdownSeconds",
                "redSeconds", "redCountdown", "redCountDown", "redLightLastSecond");
        int green = positive(data, "greenLightCountDownSeconds", "greenLightCountdownSeconds",
                "greenSeconds", "greenLastSecond", "greenLightLastSecond", "greenCountdown");
        TrafficLightCountdown.Phase phase = status == 2 ? TrafficLightCountdown.Phase.RED
                : status == 5 ? TrafficLightCountdown.Phase.GREEN
                : status == 8 ? TrafficLightCountdown.Phase.YELLOW : TrafficLightCountdown.Phase.UNKNOWN;
        if (phase == TrafficLightCountdown.Phase.UNKNOWN) {
            if (red > 0 && green <= 0) phase = TrafficLightCountdown.Phase.RED;
            else if (green > 0 && red <= 0) phase = TrafficLightCountdown.Phase.GREEN;
        }
        if (phase == TrafficLightCountdown.Phase.UNKNOWN) return null;
        int seconds = phase == TrafficLightCountdown.Phase.RED ? red
                : phase == TrafficLightCountdown.Phase.GREEN ? green : red > 0 ? red : green;
        if (seconds <= 0 || seconds > 300) return null;
        int direction = first(data, "dir", "direction", "trafficLightDir", "trafficLightDirection");
        return new TrafficLightCountdown.Slot(phase, seconds, direction);
    }

    /** First present integer among aliases; -1 when none is a plain integer. */
    private static int first(JSONObject data, String... keys) {
        for (String key : keys) {
            int value = integer(data, key, Integer.MIN_VALUE);
            if (value != Integer.MIN_VALUE) return value;
        }
        return -1;
    }

    /** First POSITIVE integer among aliases; -1 when all are absent, zero or non-positive. */
    private static int positive(JSONObject data, String... keys) {
        for (String key : keys) {
            int value = integer(data, key, Integer.MIN_VALUE);
            if (value != Integer.MIN_VALUE && value > 0) return value;
        }
        return -1;
    }

    private static int arrayInteger(JSONArray array, int index, int fallback) {
        Object raw = array.opt(index);
        if (!(raw instanceof Number)) return fallback;
        double number = ((Number) raw).doubleValue();
        if (!Double.isFinite(number) || number != Math.rint(number)
                || number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) return fallback;
        return (int) number;
    }

    static int integer(JSONObject object, String key, int fallback) {
        Object raw = object.opt(key);
        if (!(raw instanceof Number)) return fallback;
        double number = ((Number) raw).doubleValue();
        if (!Double.isFinite(number) || number != Math.rint(number)
                || number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) return fallback;
        return (int) number;
    }
}
