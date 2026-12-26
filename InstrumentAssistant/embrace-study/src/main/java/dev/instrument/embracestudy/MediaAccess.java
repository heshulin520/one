package dev.instrument.embracestudy;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;
import android.util.Log;

/**
 * Notification-access gate for generic media-session reading.
 *
 * <p>Android only exposes {@code MediaSessionManager.getActiveSessions()} to system components,
 * an enabled {@link android.service.notification.NotificationListenerService}, or holders of the
 * signature-level MEDIA_CONTENT_CONTROL permission. The study host therefore declares its own
 * listener service and asks the user to enable it once; nothing is read from notification text,
 * and no permission is granted silently.</p>
 *
 * <p>The enabled-listener list is a secure setting, not a readable API, so it is parsed exactly as
 * the system settings page writes it: flattened component names separated by colons.</p>
 */
final class MediaAccess {
    private static final String ENABLED_LISTENERS = "enabled_notification_listeners";
    private static final String TAG = "MediaAccess";

    private MediaAccess() {}

    static boolean enabled(Context context) {
        if (context == null) return false;
        // The supported query first: on Android 11 the secure-string form is not a stable
        // contract (an OEM build returned an empty value while the switch was already on, which
        // made every player look "unauthorised"). The OS list is the same source the Settings
        // page writes.
        Boolean listed = grantedByManager(context);
        if (listed != null && listed) return true;
        boolean parsed = grantedBySetting(context);
        if (!parsed) {
            Log.i(TAG, "notification access not granted: api=" + listed + " setting=" + parsed);
        }
        return parsed;
    }

    /** OS view of this listener's access; null means the query itself was unavailable. */
    private static Boolean grantedByManager(Context context) {
        try {
            NotificationManager manager =
                    (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) return null;
            return manager.isNotificationListenerAccessGranted(
                    new ComponentName(context, MediaAccessService.class));
        } catch (RuntimeException unavailable) {
            Log.i(TAG, "listener access query failed: " + unavailable.getClass().getSimpleName());
            return null;
        }
    }

    private static boolean grantedBySetting(Context context) {
        try {
            String value = Settings.Secure.getString(context.getContentResolver(), ENABLED_LISTENERS);
            if (value == null || value.isEmpty()) return false;
            String self = context.getPackageName();
            for (String entry : value.split(":")) {
                ComponentName component = ComponentName.unflattenFromString(entry);
                if (component != null && self.equals(component.getPackageName())) return true;
            }
            return false;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /** Opens the system notification-access page; returns false when the device has none. */
    static boolean openSettings(Context context) {
        if (context == null) return false;
        try {
            context.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
