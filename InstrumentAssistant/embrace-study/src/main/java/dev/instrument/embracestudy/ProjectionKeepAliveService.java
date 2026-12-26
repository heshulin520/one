package dev.instrument.embracestudy;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * Foreground service that keeps the projection process alive while a dashboard session is showing.
 *
 * <p>The window itself is owned by {@link ProjectionSession}; this service only raises the process
 * priority and exposes a persistent notification to return to the control page or stop the
 * projection. It never selects an output and never touches vehicle signals.</p>
 */
public final class ProjectionKeepAliveService extends Service {
    static final String ACTION_STOP = "dev.instrument.embracestudy.projection.STOP";
    private static final String CHANNEL = "projection_keepalive";
    private static final int NOTIFICATION_ID = 0x5041;

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        // Android 8+ kills the process when startForegroundService() is not followed by
        // startForeground() within 5 s. The command is issued only once the projection window is
        // showing, and raising a fresh presentation on a virtual/slow display can hold the main
        // thread for seconds - so onStartCommand arrived too late and the cluster session died with
        // RemoteServiceException ("did not then call Service.startForeground"). Raise the
        // notification while the service is being created, which is dispatched before any command.
        raiseForeground();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            ProjectionSession.get(this).output.stop();
            stopSelf();
            return START_NOT_STICKY;
        }
        // Repeat is cheap and covers a start that skipped onCreate (START_STICKY restart).
        raiseForeground();
        return START_STICKY;
    }

    /**
     * Puts the service in the foreground, falling back to the smallest legal notification so a
     * decorative failure (icon / pending intent) can never skip the call the platform is waiting
     * for. Silently swallowing that error is what took the whole process down.
     */
    private void raiseForeground() {
        try {
            startForeground(NOTIFICATION_ID, notification());
            return;
        } catch (RuntimeException ignored) { /* Fall through to the minimal notification. */ }
        try {
            startForeground(NOTIFICATION_ID, minimalNotification());
        } catch (RuntimeException ignored) { /* Host forbids FGS entirely; nothing else to try. */ }
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onDestroy() {
        try { stopForeground(true); } catch (RuntimeException ignored) { }
        super.onDestroy();
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        try {
            if (manager.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(CHANNEL,
                        getString(R.string.projection_keepalive_channel),
                        NotificationManager.IMPORTANCE_LOW);
                channel.setDescription(getString(R.string.projection_keepalive_channel_desc));
                manager.createNotificationChannel(channel);
            }
        } catch (RuntimeException ignored) { }
    }

    private Notification notification() {
        Intent open = new Intent(this, ParkedProjectionActivity.class);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT
                | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent content = PendingIntent.getActivity(this, 1, open, flags);
        Intent stop = new Intent(this, ProjectionKeepAliveService.class).setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 2, stop, flags);
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return builder.setSmallIcon(R.drawable.ic_study)
                .setContentTitle(getString(R.string.projection_keepalive_title))
                .setContentText(getString(R.string.projection_keepalive_text))
                .setContentIntent(content)
                .setOngoing(true)
                .addAction(R.drawable.ic_study, getString(R.string.projection_stop), stopIntent)
                .build();
    }

    /** Smallest notification that still satisfies the foreground contract: no intents, no actions. */
    private Notification minimalNotification() {
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        return builder.setSmallIcon(R.drawable.ic_study)
                .setContentTitle(getString(R.string.projection_keepalive_title))
                .setOngoing(true)
                .build();
    }

    static void start(Context context) {
        Intent intent = new Intent(context, ProjectionKeepAliveService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent);
            else context.startService(intent);
        } catch (RuntimeException ignored) { /* Control page must stay usable if FGS is restricted. */ }
    }

    static void stop(Context context) {
        try { context.stopService(new Intent(context, ProjectionKeepAliveService.class)); }
        catch (RuntimeException ignored) { }
    }
}
