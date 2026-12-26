package com.autonavi.amapauto.aidl;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;

// Wire order observed in the reference APK: request=1, register=2, unregister=3.
interface IJsonProtocolInterface {
    void request(String client, String json);
    void registerReceive(String client, IJsonProtocolReceiveInterface callback);
    void unregisterCallback(String client, IJsonProtocolReceiveInterface callback);
}
