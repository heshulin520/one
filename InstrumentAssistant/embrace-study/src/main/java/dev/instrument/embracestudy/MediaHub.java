package dev.instrument.embracestudy;

import android.content.Context;

/**
 * Single read-only music source for the theme and the projection.
 *
 * <p>Two independent read paths feed it: the explicit NetEase public
 * {@code MediaBrowserService} bridge, and the generic public media-session list that covers QQ
 * Music, Salt Player / 椒盐音乐 and any other standard player. Whichever player is actually
 * playing wins; the other path is kept connected so switching apps does not need a reconnect.</p>
 *
 * <p>Nothing here controls playback. The instrument only mirrors title, artist, cover, lyrics and
 * progress; transport stays inside the player app.</p>
 */
final class MediaHub {
    interface Listener { void changed(MediaFrame frame, String status); }

    private final Context context;
    private final Listener listener;
    private final NetEaseBridge netease;
    private final MediaSessionBridge sessions;
    private MediaFrame neteaseFrame, sessionFrame;
    private String neteaseStatus = "", sessionStatus = "";
    private boolean connected;

    MediaHub(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        netease = new NetEaseBridge(context, (frame, status) -> {
            neteaseFrame = frame;
            neteaseStatus = status == null ? "" : status;
            publish();
        });
        sessions = new MediaSessionBridge(context, (frame, status) -> {
            sessionFrame = frame;
            sessionStatus = status == null ? "" : status;
            publish();
        });
    }

    void connect() {
        if (connected) return;
        connected = true;
        netease.connect();
        sessions.connect();
    }

    void disconnect() {
        connected = false;
        netease.disconnect();
        sessions.disconnect();
        neteaseFrame = null;
        sessionFrame = null;
        neteaseStatus = "";
        sessionStatus = "";
    }

    /** Drops both paths and re-enumerates, so "recognise again" needs no app restart. */
    void reconnect() {
        netease.disconnect();
        sessions.disconnect();
        neteaseFrame = null;
        sessionFrame = null;
        neteaseStatus = "";
        sessionStatus = "";
        connected = false;
        connect();
    }

    boolean isConnected() { return connected; }

    /** True when the generic path has notification access; the NetEase path never needs it. */
    boolean genericAccessGranted() { return MediaAccess.enabled(context); }

    /** Latest status of the generic path, used by the settings page. */
    String sessionStatus() { return sessionStatus; }

    /**
     * Why the current frame (or the absence of one) looks the way it does: which sessions the OS
     * enumerated, which one was attached, and which field read failed. Users report "QQ Music is
     * not recognised" while the system may still be publishing its session, so this has to be
     * recorded instead of guessed.
     */
    org.json.JSONObject diagnostics() {
        try {
            return new org.json.JSONObject()
                    .put("generic_access_granted", genericAccessGranted())
                    .put("session_path", sessions.diagnostics())
                    .put("session_status", sessionStatus)
                    .put("netease_status", neteaseStatus);
        } catch (org.json.JSONException impossible) {
            return new org.json.JSONObject();
        }
    }

    private void publish() {
        if (!connected) return;
        MediaFrame best = pick(sessionFrame, neteaseFrame);
        if (best != null) {
            listener.changed(best, best.title.isEmpty()
                    ? waitingStatus()
                    : context.getString(R.string.media_session_connected,
                            best.sourceName().isEmpty() ? best.sourcePackage : best.sourceName()));
            return;
        }
        listener.changed(null, waitingStatus());
    }

    private String waitingStatus() {
        // Prefer the path that explains a real obstacle (missing access) over "no song yet".
        if (!sessionStatus.isEmpty() && sessionStatus.equals(
                context.getString(R.string.media_access_required))) return sessionStatus;
        if (!sessionStatus.isEmpty()) return sessionStatus;
        if (!neteaseStatus.isEmpty()) return neteaseStatus;
        return context.getString(R.string.media_session_waiting);
    }

    /**
     * Arbitration between the two read paths.
     *
     * <p>The rule is deliberately simple and testable: a playing frame wins; otherwise a frame
     * that actually carries a title wins; otherwise the most recently updated one wins. When both
     * paths describe the same NetEase track, either answer is correct.</p>
     */
    static MediaFrame pick(MediaFrame session, MediaFrame netease) {
        if (session == null) return netease;
        if (netease == null) return session;
        if (session.playing != netease.playing) return session.playing ? session : netease;
        boolean sessionTitle = !session.title.isEmpty();
        boolean neteaseTitle = !netease.title.isEmpty();
        if (sessionTitle != neteaseTitle) return sessionTitle ? session : netease;
        if (session.updated != netease.updated) return session.updated > netease.updated ? session : netease;
        return session;
    }
}
