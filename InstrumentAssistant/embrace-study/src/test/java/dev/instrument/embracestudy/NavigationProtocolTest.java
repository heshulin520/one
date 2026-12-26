package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NavigationProtocolTest {
    private NavigationProtocol.Update decode(int id, String data) {
        return NavigationProtocol.decode("{\"protocolId\":" + id + ",\"data\":" + data + "}", 100);
    }
    @Test public void recoveredStatusCodesUsePhaseSpecificSecondsAndNeverCycleLocally() {
        TrafficLightCountdown red = decode(80189,
                "{\"trafficLightStatus\":2,\"dir\":1,\"redLightCountDownSeconds\":30}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, red.mode);
        assertEquals(TrafficLightCountdown.Phase.RED, red.read(100).phase);
        assertEquals(30, red.read(100).seconds);
        assertEquals(29, red.read(2099).seconds);
        assertEquals(27, red.read(3100).seconds);
        assertEquals(-1, red.read(99).seconds);
        assertEquals(TrafficLightCountdown.Phase.GREEN, decode(80189,
                "{\"trafficLightStatus\":5,\"greenLightLastSecond\":9}").light.read(100).phase);
        assertEquals(TrafficLightCountdown.Phase.YELLOW, decode(80189,
                "{\"trafficLightStatus\":8,\"redLightCountDownSeconds\":3}").light.read(100).phase);
    }
    @Test public void absentContradictoryAndInvalidLightValuesRemainUnknown() {
        for (String data : new String[] {
                "{}", "null", "{\"trafficLightStatus\":7,\"redLightCountDownSeconds\":8}",
                "{\"trafficLightStatus\":5,\"redLightCountDownSeconds\":8}",
                "{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":0}",
                "{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":301}",
                "{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":\"8\"}",
                "{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8.5}",
                "{\"redLightCountDownSeconds\":8,\"greenLightLastSecond\":9}"}) {
            NavigationProtocol.Update update = decode(80189, data);
            assertTrue(update.lightChanged);
            assertEquals(data, TrafficLightCountdown.Mode.WAITING, update.light.mode);
        }
    }
    @Test public void multiLightGroupBecomesOneSlotPerReportedDirection() {
        TrafficLightCountdown single = decode(80194,
                "{\"data\":[{\"trafficLightStatus\":2,\"dir\":0,\"redLightCountDownSeconds\":8}]}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, single.mode);
        assertEquals(1, single.slots.size());
        assertEquals(TrafficLightCountdown.Phase.RED, single.read(100).phase);
        assertEquals(8, single.read(100).seconds);

        // Amap 9.5 serialises the group as trafficLights; earlier probes used data.data.
        NavigationProtocol.Update multiple = decode(80194,
                "{\"trafficLights\":["
                        + "{\"trafficLightStatus\":2,\"dir\":1,\"redLightCountDownSeconds\":8},"
                        + "{\"trafficLightStatus\":5,\"dir\":2,\"greenLightLastSecond\":9},"
                        + "{\"trafficLightStatus\":8,\"dir\":3,\"redCountdown\":3}]}");
        assertEquals(TrafficLightCountdown.Mode.LIVE, multiple.light.mode);
        assertEquals("source_reported_light_group_3", multiple.status);
        assertEquals(3, multiple.light.slots.size());
        assertEquals(TrafficLightCountdown.Phase.RED, multiple.light.slots.get(0).phase);
        assertEquals(1, multiple.light.slots.get(0).direction);
        assertEquals(TrafficLightCountdown.Phase.GREEN, multiple.light.slots.get(1).phase);
        assertEquals(9, multiple.light.slots.get(1).seconds);
        assertEquals(2, multiple.light.slots.get(1).direction);
        assertEquals(TrafficLightCountdown.Phase.YELLOW, multiple.light.slots.get(2).phase);
        assertEquals(3, multiple.light.slots.get(2).seconds);
        assertEquals(3, multiple.light.slots.get(2).direction);
        assertEquals(3, multiple.light.readSlots(100).size());
        // The shared receipt clock ticks every slot without inventing a phase.
        assertEquals(5, multiple.light.readSlots(3100).get(0).seconds);
        assertEquals(6, multiple.light.readSlots(3100).get(1).seconds);

        // Invalid entries are dropped, the valid entry still shows; empty group clears.
        TrafficLightCountdown filtered = decode(80194,
                "{\"data\":[{\"trafficLightStatus\":7,\"redLightCountDownSeconds\":8},"
                        + "{\"trafficLightStatus\":5,\"dir\":2,\"redLightCountDownSeconds\":8},"
                        + "{\"trafficLightStatus\":2,\"dir\":3,\"redLightCountDownSeconds\":6}]}").light;
        assertEquals(1, filtered.slots.size());
        assertEquals(TrafficLightCountdown.Phase.RED, filtered.slots.get(0).phase);
        assertEquals(TrafficLightCountdown.Mode.WAITING, decode(80194, "{\"data\":[]}").light.mode);
        assertEquals(TrafficLightCountdown.Mode.WAITING, decode(80194,
                "{\"trafficLights\":[{\"trafficLightStatus\":7,\"redLightCountDownSeconds\":8}]}").light.mode);
    }

    @Test public void groupDirectionArraySuppliesArrowsWhenEntriesOmitDir() {
        TrafficLightCountdown group = decode(80194,
                "{\"data\":["
                        + "{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8},"
                        + "{\"trafficLightStatus\":5,\"greenLightLastSecond\":9}],"
                        + "\"dirs\":[1,2]}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, group.mode);
        assertEquals(2, group.slots.size());
        assertEquals(1, group.slots.get(0).direction);
        assertEquals(2, group.slots.get(1).direction);
        assertEquals(NavigationGuidance.Turn.LEFT, TrafficLightBadge.turnForDirection(
                group.slots.get(0).direction));
        assertEquals(NavigationGuidance.Turn.STRAIGHT, TrafficLightBadge.turnForDirection(
                group.slots.get(1).direction));
    }

    /** Cruise (no route) rounds publish the light group alone; no guidance/route is required. */
    @Test public void cruiseLightGroupIsIndependentOfNavigationLayers() {
        NavigationProtocol.Update cruise = decode(80194,
                "{\"cruiseTrafficLights\":["
                        + "{\"trafficLightStatus\":2,\"dir\":1,\"redLightCountDownSeconds\":21},"
                        + "{\"trafficLightStatus\":5,\"dir\":3,\"greenLightLastSecond\":16}]}");
        assertEquals(TrafficLightCountdown.Mode.LIVE, cruise.light.mode);
        assertEquals("source_reported_light_group_2", cruise.status);
        assertEquals(2, cruise.light.slots.size());
        assertTrue(cruise.lightChanged);
        assertFalse("a cruise light must not invent turn guidance", cruise.guidanceChanged);
        assertFalse("a cruise light must not invent a route capsule", cruise.routeChanged);
        assertFalse(cruise.guidance.visible(100));
        assertEquals(NavigationRoute.Mode.NO_DATA, cruise.route.mode);
        String shape = cruise.keyShape.toString();
        assertTrue(shape.contains("cruiseTrafficLights[0].trafficLightStatus"));

        // Only an explicit navigation-end report clears the cruise light; a heartbeat does not.
        NavigationProtocol.Update heartbeat = decode(30201, "{\"autoStatus\":1}");
        assertFalse(heartbeat.lightChanged);
        NavigationProtocol.Update ended = decode(30200, "{\"autoStatus\":17}");
        assertTrue(ended.lightChanged);
        assertEquals(TrafficLightCountdown.Mode.WAITING, ended.light.mode);
    }

    @Test public void directionAliasAndModelFieldNamesAreAccepted() {
        TrafficLightCountdown red = decode(80189,
                "{\"trafficLightStatus\":2,\"direction\":2,\"redLightCountDownSeconds\":25}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, red.mode);
        assertEquals(2, red.direction);
        TrafficLightCountdown alias = decode(80189,
                "{\"trafficLightStatus\":2,\"dir\":1,\"redCountdown\":12}").light;
        assertEquals(12, alias.read(100).seconds);
        assertEquals(TrafficLightCountdown.Mode.WAITING, decode(80189,
                "{\"trafficLightStatus\":5,\"dir\":1,\"redCountdown\":12}").light.mode);
    }
    @Test public void routeCapsuleUsesObservedProtocolAndExpiresWithoutPersistingLiveState() {
        NavigationRoute route = decode(30435, "{\"totalDistance\":1000,\"remainDistance\":600,"
                + "\"tmcInfoList\":[{\"distance\":200,\"status\":1},{\"distance\":400,\"status\":3}]}").route;
        assertEquals(NavigationRoute.Mode.LIVE, route.mode);
        assertEquals(.4f, route.progress(), .001);
        assertEquals(2, route.count());
        assertTrue(route.visible(15099));
        assertFalse(route.visible(15100));
        assertFalse(route.visible(99));
        assertEquals(NavigationRoute.Mode.NO_DATA, NavigationRoute.restore(3).mode);
        assertEquals(TrafficLightCountdown.Mode.WAITING, TrafficLightCountdown.restore(3, 100).mode);
    }
    @Test public void invalidRouteAndEndNavigationClearRelevantLayers() {
        for (String data : new String[] {"null", "{}", "{\"totalDistance\":1,\"remainDistance\":2}",
                "{\"totalDistance\":100,\"remainDistance\":50,\"tmcInfoList\":[{\"distance\":-1,\"status\":1}]}",
                "{\"totalDistance\":100,\"remainDistance\":50,\"tmcInfoList\":[{\"distance\":50,\"status\":99}]}"} )
            assertEquals(NavigationRoute.Mode.NO_DATA, decode(30435, data).route.mode);
        NavigationProtocol.Update ended = decode(30200, "{\"autoStatus\":17}");
        assertTrue(ended.lightChanged);
        assertTrue(ended.routeChanged);
    }
    @Test public void malformedUnknownAndOversizedMessagesCannotProduceTelemetry() {
        for (String json : new String[] {null, "not json", " ".repeat(65537),
                "{\"protocolId\":1,\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8}}",
                "{\"protocolId\":\"80189\",\"data\":{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":8}}"})
            assertEquals(TrafficLightCountdown.Mode.WAITING, NavigationProtocol.decode(json, 100).light.mode);
    }

    @Test public void keyShapeKeepsFieldNamesAndNeverTheirValues() {
        NavigationProtocol.Update update = NavigationProtocol.decode(
                "{\"protocolId\":80194,\"data\":{\"trafficLights\":["
                        + "{\"trafficLightStatus\":2,\"redLightCountDownSeconds\":30,\"dir\":1}],"
                        + "\"roadName\":\"文一西路\",\"lat\":30.2741}}", 100);
        String shape = update.keyShape.toString();
        assertTrue(shape.contains("trafficLights"));
        assertTrue(shape.contains("trafficLights[0].trafficLightStatus"));
        assertTrue(shape.contains("roadName"));
        assertFalse("values must never leak into the probe", shape.contains("文一西路"));
        assertFalse(shape.contains("30.2741"));
        assertFalse(shape.contains("30,"));
        assertEquals(80194, update.protocol);
    }

    @Test public void keyShapeIsBoundedAndRejectsNoiseKeys() {
        StringBuilder data = new StringBuilder("{");
        for (int i = 0; i < 80; i++) data.append(i == 0 ? "" : ",").append("\"field").append(i).append("\":").append(i);
        data.append(",\"a b c\":1,\"way_too_long_field_name_that_should_not_survive_the_filter\":2}");
        NavigationProtocol.Update update = decode(80189, data.toString());
        assertTrue(update.keyShape.length() <= NavigationProtocol.MAX_KEYS);
        String shape = update.keyShape.toString();
        assertFalse(shape.contains("a b c"));
        assertFalse(shape.contains("way_too_long_field_name"));
    }

    @Test public void greenLightsSurviveZeroPlaceholdersAndCountdownSpellingVariants() {
        // A green entry can carry a zero placeholder in one alias next to its real countdown;
        // the zero must never win and erase the lamp (green lights "missing" in the capsule).
        TrafficLightCountdown zeroFirst = decode(80189,
                "{\"trafficLightStatus\":5,\"greenLightLastSecond\":0,"
                        + "\"greenLightCountDownSeconds\":14}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, zeroFirst.mode);
        assertEquals(TrafficLightCountdown.Phase.GREEN, zeroFirst.read(100).phase);
        assertEquals(14, zeroFirst.read(100).seconds);

        // Lower-case "d" and alternative state key seen in 30201/80194 probes stay accepted.
        TrafficLightCountdown lowerD = decode(80189,
                "{\"trafficLightStatus\":5,\"greenLightCountdownSeconds\":11}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, lowerD.mode);
        assertEquals(TrafficLightCountdown.Phase.GREEN, lowerD.read(100).phase);
        assertEquals(11, lowerD.read(100).seconds);

        TrafficLightCountdown stateAlias = decode(80189,
                "{\"trafficLightState\":5,\"greenLightCountDownSeconds\":12}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, stateAlias.mode);
        assertEquals(TrafficLightCountdown.Phase.GREEN, stateAlias.read(100).phase);
        assertEquals(12, stateAlias.read(100).seconds);

        TrafficLightCountdown redZeroFirst = decode(80189,
                "{\"trafficLightStatus\":2,\"redLightLastSecond\":0,"
                        + "\"redLightCountDownSeconds\":20}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, redZeroFirst.mode);
        assertEquals(20, redZeroFirst.read(100).seconds);

        // A group whose green slots use the aliases keeps every slot.
        TrafficLightCountdown group = decode(80194,
                "{\"trafficLights\":["
                        + "{\"trafficLightStatus\":2,\"dir\":1,\"redLightCountDownSeconds\":30},"
                        + "{\"trafficLightStatus\":5,\"dir\":2,\"greenLightLastSecond\":0,"
                        + "\"greenLightCountdownSeconds\":18},"
                        + "{\"trafficLightStatus\":5,\"dir\":3,\"greenLightCountDownSeconds\":6}]}").light;
        assertEquals(TrafficLightCountdown.Mode.LIVE, group.mode);
        assertEquals(3, group.slots.size());
        assertEquals(TrafficLightCountdown.Phase.GREEN, group.slots.get(1).phase);
        assertEquals(18, group.slots.get(1).seconds);
        assertEquals(2, group.slots.get(1).direction);
        assertEquals(TrafficLightCountdown.Phase.GREEN, group.slots.get(2).phase);
        assertEquals(6, group.slots.get(2).seconds);
        // Still never borrow another phase's seconds for a green light.
        assertEquals(TrafficLightCountdown.Mode.WAITING, decode(80189,
                "{\"trafficLightStatus\":5,\"greenLightLastSecond\":0,"
                        + "\"greenLightCountDownSeconds\":0,\"redLightCountDownSeconds\":9}").light.mode);
    }
}
