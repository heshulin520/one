package ecarx.dimprotocol;

import android.content.Context;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** JVM-only Android 9 protocol facade; never packaged in the APK. */
public final class DIMProtocolManager {
    public static final List<String> calls = new ArrayList<>();
    private static final DIMProtocolManager INSTANCE = new DIMProtocolManager();

    public static void reset() {
        calls.clear();
    }

    public static DIMProtocolManager getInstance(Context context) {
        calls.add("get_instance");
        return INSTANCE;
    }

    public void setNaviMode(int mode) {
        calls.add("set_mode:" + mode);
    }

    public void sendMessageToDIM(byte channel, byte type, byte command, byte[] payload) {
        record(channel, type, command, payload);
    }

    public void sendMessageToDIM(int channel, int type, int command, byte[] payload) {
        record(channel, type, command, payload);
    }

    private static void record(int channel, int type, int command, byte[] payload) {
        calls.add("send:" + channel + ":" + type + ":" + command + ":"
                + Arrays.toString(payload));
    }
}
