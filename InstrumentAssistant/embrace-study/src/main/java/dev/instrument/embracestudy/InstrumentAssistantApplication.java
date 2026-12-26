package dev.instrument.embracestudy;

import android.app.Application;

/** Starts the OEM DIM binder early, matching XiaoBa's dashboard bootstrap order. */
public final class InstrumentAssistantApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        // Install first: any FATAL during the rest of bootstrap must leave a pullable report.
        CrashLog.install(this);
        AudioSpectrumSource.get().bind(this);
        DimActivationBridge.prewarm(this);
        // The head unit's own components flip accelerometer_rotation back to 1 and the built-in
        // display lands on rotation=2, so one correction on start is not enough: keep watching the
        // two switches and take them back whenever the system changes them.
        ScreenUprightGuard.enforceAsync(this);
        ScreenUprightGuard.watch(this);
    }
}
