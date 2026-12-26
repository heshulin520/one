package com.ecarx.xui.adaptapi.diminteraction;

import android.content.Context;
import com.ecarx.xui.adaptapi.binder.IConnectable;
import java.util.ArrayList;
import java.util.List;

/** JVM-only OEM facade used to verify reflection order; never packaged in the APK. */
public final class DimInteraction implements IConnectable {
    public static final List<String> calls = new ArrayList<>();
    public static boolean autoConnect = true;
    public static boolean turnStartFails;
    /** Simulated cluster navigation mode; OFF=1 initially, FULL=3 while a map is navigating. */
    public static int naviMode = 1;
    private static DimInteraction reference;
    private final Navi navi = new Navi();

    public static void reset() {
        calls.clear();
        autoConnect = true;
        turnStartFails = false;
        naviMode = 1;
        reference = null;
    }

    /** Simulates the stock map ending navigation and switching the cluster mode back. */
    public static void simulateMapExitNaviMode(int mode) {
        naviMode = mode;
    }

    public static DimInteraction create(Context context) {
        calls.add("create");
        reference = new DimInteraction();
        return reference;
    }

    public Object getDimMenuInteraction() {
        calls.add("get_menu");
        return new Menu();
    }

    public Object getNaviInteraction() {
        calls.add("get_navi");
        return navi;
    }

    @Override public void registerConnectWatcher(IConnectWatcher watcher) {
        calls.add("register_connect");
        connected = watcher;
    }

    @Override public void connect() {
        calls.add("connect");
        if (autoConnect && connected != null) connected.onConnected();
    }

    public static void emitConnected() {
        if (reference != null && reference.connected != null) reference.connected.onConnected();
    }

    public void registerInteractionCallback(IInteractionCallback callback) {
        calls.add("register_interaction_callback");
    }

    public void setPresentationToDimSwitch(int type, String left, String right, boolean enabled) {
        calls.add("presentation:" + type + ":" + enabled);
    }

    private IConnectWatcher connected;

    public interface IInteractionCallback {
    }

    public static final class Menu {
        public int getNaviMode() {
            return naviMode;
        }

        public boolean switchNaviMode(int mode) {
            calls.add("mode:" + mode);
            naviMode = mode;
            return true;
        }
    }

    public static final class Navi {
        public void notifyNavigationStatus(int status) {
            calls.add("navigation:" + status);
        }

        public void notifyTurnByTurnStarted() {
            if (turnStartFails) throw new IllegalStateException("TBT unavailable");
            calls.add("turn_start");
        }

        public void notifyTurnByTurnStopped() {
            calls.add("turn_stop");
        }
    }
}
