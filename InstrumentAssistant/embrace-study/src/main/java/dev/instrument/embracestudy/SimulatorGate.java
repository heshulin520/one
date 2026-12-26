package dev.instrument.embracestudy;

import android.os.Build;

/** This gate is for the local simulator only, never for firmware approval. */
final class SimulatorGate {
    static boolean allowed() { return allowed(Build.HARDWARE, Build.MODEL, Build.FINGERPRINT); }

    static boolean allowed(String hardware, String model, String fingerprint) {
        if (hardware == null || model == null || fingerprint == null) return false;
        return ("ranchu".equals(hardware) || "goldfish".equals(hardware))
                && (model.startsWith("Android SDK built for ") || model.startsWith("sdk_gphone"))
                && (fingerprint.startsWith("Android/sdk_")
                    || fingerprint.startsWith("google/sdk_gphone"));
    }

    private SimulatorGate() { }
}
