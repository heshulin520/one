package dev.instrument.embracestudy;

import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;

/**
 * Declares notification access so the OS lets this app enumerate public media sessions.
 *
 * <p>The service never reads notification content: it exists only because Android gates
 * {@code MediaSessionManager.getActiveSessions()} behind an enabled listener. All metadata comes
 * from the players' own {@link android.media.session.MediaSession} objects.</p>
 *
 * <p>Binding is also the most reliable "access was just granted" signal on car head units, whose
 * settings app sometimes writes the secure flag late, so a bound listener immediately wakes every
 * live read path instead of waiting for the next poll.</p>
 */
public final class MediaAccessService extends NotificationListenerService {
    @Override public void onListenerConnected() {
        super.onListenerConnected();
        new Handler(Looper.getMainLooper()).post(MediaSessionBridge::onAccessChanged);
    }
}
