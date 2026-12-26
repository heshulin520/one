package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.os.Binder;
import android.os.IBinder;
import android.os.Parcel;
import com.autonavi.amapauto.aidl.IJsonProtocolInterface;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NavigationWireTest {
    @Test public void generatedNavigationClientMatchesObservedRegisterAndUnregisterParcelOrder() throws Exception {
        IJsonProtocolReceiveInterface callback = new IJsonProtocolReceiveInterface.Stub() {
            public void received(String json) {}
            public String receivedSync(String json) { return null; }
        };
        int[] calls = {0};
        IBinder service = new Binder() {
            @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags) {
                assertTrue(code == 2 || code == 3);
                in.enforceInterface(NavigationJsonBridge.DESCRIPTOR);
                assertEquals("our-client", in.readString());
                assertSame(callback.asBinder(), in.readStrongBinder());
                assertEquals(0, flags);
                calls[0]++;
                out.writeNoException();
                return true;
            }
        };
        IJsonProtocolInterface client = IJsonProtocolInterface.Stub.asInterface(service);
        client.registerReceive("our-client", callback);
        client.unregisterCallback("our-client", callback);
        assertEquals(2, calls[0]);
    }
    @Test public void callbackWireAcceptsBothObservedTransactionsOnAndroid9() throws Exception {
        String[] received = {null};
        IJsonProtocolReceiveInterface callback = new IJsonProtocolReceiveInterface.Stub() {
            public void received(String json) { received[0] = json; }
            public String receivedSync(String json) { received[0] = json; return null; }
        };
        for (int code : new int[] {1, 2}) {
            Parcel in = Parcel.obtain(), out = Parcel.obtain();
            try {
                in.writeInterfaceToken("com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface");
                in.writeString("numeric-fixture-" + code);
                assertTrue(callback.asBinder().transact(code, in, out, 0));
                out.readException();
                assertEquals("numeric-fixture-" + code, received[0]);
                if (code == 2) assertNull(out.readString());
            } finally { in.recycle(); out.recycle(); }
        }
    }
}
