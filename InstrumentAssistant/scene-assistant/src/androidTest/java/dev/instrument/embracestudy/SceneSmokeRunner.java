package dev.instrument.embracestudy;

import android.app.Instrumentation;
import android.os.Bundle;

/** Retained for the archived standalone test harness. */
public final class SceneSmokeRunner extends Instrumentation {
    @Override public void onCreate(Bundle args) { super.onCreate(args); start(); }
    @Override public void onStart() { new SceneRuntimeChecks().run(this); }
}
