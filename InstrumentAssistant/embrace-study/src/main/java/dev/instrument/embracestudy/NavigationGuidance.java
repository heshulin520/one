package dev.instrument.embracestudy;

import org.json.JSONObject;

/** Read-only 30407 snapshot; local receipt time is not a verified source timestamp. */
final class NavigationGuidance {
    static final long MAX_AGE_MS = 5000;
    enum Turn { UNKNOWN, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, SHARP_LEFT, SHARP_RIGHT,
        UTURN, STRAIGHT, KEEP_LEFT, KEEP_RIGHT, ROUNDABOUT, EXIT_ROUNDABOUT, ARRIVE }
    final int icon, distanceMeters, headingDegrees, exitNumber;
    final Turn turn;
    final String nextRoad;
    final long receivedAt;

    private NavigationGuidance(int icon, int distance, int heading, int exit, String road, long now) {
        this.icon = icon;
        distanceMeters = distance;
        headingDegrees = heading;
        exitNumber = exit;
        nextRoad = road;
        receivedAt = now;
        turn = turnFor(icon);
    }

    static NavigationGuidance waiting() { return new NavigationGuidance(-1, -1, -1, -1, "", -1); }

    static NavigationGuidance decode(JSONObject data, long now) {
        if (data == null || now < 0 || NavigationProtocol.integer(data, "type",
                NavigationProtocol.integer(data, "guideType", -1)) == 2) return waiting();
        int icon = NavigationProtocol.integer(data, "newIcon", -1);
        if (icon <= 0) icon = NavigationProtocol.integer(data, "icon", -1);
        int exit = NavigationProtocol.integer(data, "roundAboutNum", -1);
        if (icon <= 0) {
            // d6's turnId normalization; unknown icons remain neutral, never guessed.
            int id = NavigationProtocol.integer(data, "turnId", -1);
            if (id >= 101 && id <= 120) icon = id - 100;
            else if (id >= 131 && id <= 140) {
                icon = 18;
                if (exit <= 0) exit = id - 130;
            } else {
                switch (id) {
                    case 141: icon = 21; break;
                    case 142: icon = 22; break;
                    case 143: icon = 24; break;
                    case 144: icon = 25; break;
                    case 145: icon = 26; break;
                    case 146: icon = 28; break;
                    case 147: icon = 65; break;
                    case 148: icon = 66; break;
                    default: icon = -1;
                }
            }
        }
        int distance = NavigationProtocol.integer(data, "segRemainDistance",
                NavigationProtocol.integer(data, "segRemainDis", -1));
        if (icon <= 0 || icon > 1000 || distance < 0 || distance > 1_000_000) return waiting();
        int heading = NavigationProtocol.integer(data, "carDirection", -1);
        if (heading < 0 || heading >= 360) heading = -1;
        Object road = data.opt("nextRoadName");
        String name = road instanceof String ? ((String) road).replaceAll("[\\p{Cntrl}]", " ").trim() : "";
        if (name.length() > 64) name = name.substring(0, 64);
        return new NavigationGuidance(icon, distance, heading, exit > 0 && exit <= 20 ? exit : -1, name, now);
    }

    boolean visible(long now) { return receivedAt >= 0 && now >= receivedAt && now - receivedAt < MAX_AGE_MS; }

    static Turn turnFor(int icon) {
        // Normalized icon semantics corroborated by yy's Chinese instruction mapping.
        switch (icon) {
            case 2: return Turn.LEFT;
            case 3: return Turn.RIGHT;
            case 4: return Turn.SLIGHT_LEFT;
            case 5: return Turn.SLIGHT_RIGHT;
            case 6: return Turn.SHARP_LEFT;
            case 7: return Turn.SHARP_RIGHT;
            case 8: return Turn.UTURN;
            case 9: return Turn.STRAIGHT;
            case 11: return Turn.ROUNDABOUT;
            case 12: return Turn.EXIT_ROUNDABOUT;
            case 15: return Turn.ARRIVE;
            case 65: return Turn.KEEP_LEFT;
            case 66: return Turn.KEEP_RIGHT;
            default: return Turn.UNKNOWN;
        }
    }

    String label() {
        switch (turn) {
            case LEFT: return "左转";
            case RIGHT: return "右转";
            case SLIGHT_LEFT: return "向左前方";
            case SLIGHT_RIGHT: return "向右前方";
            case SHARP_LEFT: return "向左后方";
            case SHARP_RIGHT: return "向右后方";
            case UTURN: return "掉头";
            case STRAIGHT: return "直行";
            case KEEP_LEFT: return "靠左行驶";
            case KEEP_RIGHT: return "靠右行驶";
            case ROUNDABOUT: return "进入环岛";
            case EXIT_ROUNDABOUT: return "驶出环岛";
            case ARRIVE: return "到达目的地";
            default: return "转向待核对";
        }
    }
}
