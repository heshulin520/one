package com.ecarx.xui.adaptapi.binder;

/** JVM-only OEM connection contract used by the DIM reflection test. */
public interface IConnectable {
    void registerConnectWatcher(IConnectWatcher watcher);

    void connect();

    interface IConnectWatcher {
        void onConnected();

        void onDisConnected();
    }
}
