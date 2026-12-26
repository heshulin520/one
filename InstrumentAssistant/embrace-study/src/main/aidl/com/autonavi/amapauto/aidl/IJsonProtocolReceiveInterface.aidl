package com.autonavi.amapauto.aidl;

interface IJsonProtocolReceiveInterface {
    void received(String json);
    String receivedSync(String json);
}
