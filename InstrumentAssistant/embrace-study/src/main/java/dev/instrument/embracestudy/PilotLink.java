package dev.instrument.embracestudy;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

/**
 * Linkage with the separately installed closed-source traffic-light app "红绿灯领航"
 * ({@code com.mojoxing.light}).
 *
 * <p>The traffic-light engine lives in its private native library ({@code liblight.so}, a
 * signature-checked SDK talking to {@code tli.mojoxing.com}) behind its own WeChat QR login, and
 * the app exports no data service, provider or broadcast. Its countdown therefore cannot be read
 * or redrawn by this app. What this helper does is bring the installed 领航 app up together with a
 * projection, so the driver only opens 仪表助手; the instrument's own traffic-light capsule keeps
 * showing only what the navigation protocol reports.</p>
 */
public final class PilotLink {
    /** Package name of 红绿灯领航 (星路智联). */
    public static final String PACKAGE = "com.mojoxing.light";
    static final String LAUNCH_ACTIVITY = "com.xlsyn.nav.feature.main.StartActivity";
    private static final String PREFS = "pilot_link_v1";
    private static final String KEY_AUTO = "auto_start";

    private PilotLink() { }

    public static boolean installed(Context context) {
        if (context == null) return false;
        try {
            context.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (RuntimeException | android.content.pm.PackageManager.NameNotFoundException missing) {
            return false;
        }
    }

    public static String versionName(Context context) {
        if (context == null) return "";
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(PACKAGE, 0);
            return info.versionName == null ? "" : info.versionName;
        } catch (RuntimeException | android.content.pm.PackageManager.NameNotFoundException missing) {
            return "";
        }
    }

    /** Default on: once 领航 is installed, projection start brings it up; can be turned off. */
    public static boolean autoStartEnabled(Context context) {
        return prefs(context).getBoolean(KEY_AUTO, true);
    }

    public static void setAutoStartEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(KEY_AUTO, enabled).apply();
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Starts the installed 领航 launcher page in a new task; false when the app is absent or the
     * launcher refuses to start. Its launcher page is the only exported entry that starts its
     * floating-window service (KeepAliveService is not exported; BootReceiver also opens the app),
     * so this is the closest a background linkage can get without touching its private data.
     */
    public static boolean open(Context context) {
        if (context == null || !installed(context)) return false;
        Intent intent = new Intent(Intent.ACTION_MAIN)
                .setClassName(PACKAGE, LAUNCH_ACTIVITY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return true;
        } catch (RuntimeException explicitFailure) {
            Intent fallback = context.getPackageManager().getLaunchIntentForPackage(PACKAGE);
            if (fallback == null) return false;
            try {
                context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return true;
            } catch (RuntimeException fallbackFailure) {
                return false;
            }
        }
    }
}
