package dev.instrument.embracestudy;

import android.content.Context;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.database.ContentObserver;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Read-only bridge over the public {@link MediaSessionManager} session list.
 *
 * <p>This is the generic counterpart of {@link NetEaseBridge}: instead of binding one vendor's
 * exported {@code MediaBrowserService}, it enumerates the sessions published by the real players
 * (QQ Music, NetEase Cloud Music / 网易云音乐, Salt Player / 椒盐音乐, Luna Music / 汽水音乐) and
 * reads only their metadata and playback state. The local test player is hard-excluded: every song
 * test must use one of those four real players. It never sends transport commands, never reads
 * notification text and never touches account data.</p>
 *
 * <p>Enumeration requires notification access, which the user grants once for this app; when it is
 * missing the bridge reports that explicitly instead of pretending a player is absent.</p>
 */
final class MediaSessionBridge {
    interface Listener { void changed(MediaFrame frame, String status); }

    /** Hard exclusion: the local test player is never a song source for tests or the instrument. */
    private static final String TEST_PLAYER = "dev.instrument.testplayer";
    private static final String TAG = "MediaSessionBridge";
    /**
     * Player packages present on OS N head units plus common Android music apps. A fixed label is
     * used before asking the package manager: a player installed as an updated system app may
     * apply a generic label, and the package manager lookup can fail when visibility is restricted.
     * These package names are public app identifiers, not proof that the app exists or works on
     * this car; unknown packages still fall back to their real package name.
     */
    private static final Map<String, String> KNOWN_PLAYERS = new HashMap<>();
    static {
        KNOWN_PLAYERS.put("com.tencent.qqmusiccar", "QQ音乐车机版");
        KNOWN_PLAYERS.put("com.tencent.qqmusic", "QQ音乐");
        KNOWN_PLAYERS.put("com.flyme.auto.music", "QQ音乐（车机预装）");
        KNOWN_PLAYERS.put("com.tencent.wecarflow", "爱趣听");
        KNOWN_PLAYERS.put("com.salt.music", "椒盐音乐");
        KNOWN_PLAYERS.put("com.netease.cloudmusic.iot", "网易云音乐");
        KNOWN_PLAYERS.put("com.netease.cloudmusic", "网易云音乐（手机版）");
        KNOWN_PLAYERS.put("com.kugou.android", "酷狗音乐");
        KNOWN_PLAYERS.put("cn.kuwo.player", "酷我音乐");
        KNOWN_PLAYERS.put("com.luna.music.car", "汽水音乐（车机版）");
    }

    private static final long POLL_MS = 1000;
    private static final long IDLE_POLL_MS = 3000;
    /**
     * Back-off while notification access is missing. The first retry is quick so a just-granted
     * permission is picked up immediately even on ROMs whose secure-setting observer is silent;
     * later attempts stretch out and then stop, because the observer below is the real trigger and
     * a permanent 5 s poll would burn battery for nothing.
     */
    private static final long[] RETRY_MS = { 4000, 15000, 45000, 120000 };

    /** Live bridges, so the listener service can wake them the moment access is granted. */
    private static final List<WeakReference<MediaSessionBridge>> LIVE = new CopyOnWriteArrayList<>();
    private static final int MAX_ART_EDGE = 512;
    private static final int MAX_ART_CACHE = 8;

    private final Context context;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, String> labels = new HashMap<>();
    /**
     * Artwork cache. The key carries the TRACK IDENTITY as well as the URI: several car players
     * reuse one content/file URI for the "current cover" slot, so a URI-only cache hands the new
     * song the previous song's bitmap. Queue icons use a separate queue-item namespace because
     * their identity comes from the queue id, not from the active metadata.
     */
    private final Map<String, Bitmap> artwork = new java.util.LinkedHashMap<>();
    private final Set<String> pendingNeighbourArt = new HashSet<>();
    /** Lyric text decoded from file URIs, keyed by the URI. */
    private final Map<String, String> lyrics = new HashMap<>();
    private final Set<String> pendingLyric = new HashSet<>();
    /** Local-tag lyrics (Salt Player / 椒盐音乐) keyed by stable track identity; "" = checked, none. */
    private final Map<String, String> localLyrics = new HashMap<>();
    private final Set<String> pendingLocalLyrics = new HashSet<>();
    /**
     * Library look-ahead covers for local players that expose no queue (Salt Player): keyed by
     * the same stable track identity as the local lyrics, holding only real MediaStore artwork.
     */
    private final Map<String, Neighbours> localSides = new HashMap<>();
    private final Set<String> pendingLocalSides = new HashSet<>();
    private String lastLyricField = "", lastLyricUri = "", lastLocalLyric = "";
    private String lastLocalSide = "";
    private static final int LOCAL_SIDE_CACHE = 16;
    /** Field names only, never values: enough to tell whether a player publishes lyrics at all. */
    private List<String> lastMetadataKeys = new ArrayList<>();
    private MediaSessionManager manager;
    private MediaController controller;
    private MediaController.Callback callback;
    private MediaMetadata metadata;
    /** Art cache keys currently being decoded; more than one may overlap during a fast skip. */
    private final Set<String> pendingArt = new HashSet<>();
    /** Cache key of the art the selected player is showing right now. */
    private String currentArtKey = "";
    private String status = "";
    /** One line per enumerated session, plus the last field read that failed. */
    private final List<String> observed = new ArrayList<>();
    private String lastFailure = "";
    private ContentObserver accessObserver;
    private boolean scanning, blocked;
    /**
     * Read-only fallback for head units that hide other apps' sessions from notification
     * listeners: bind each installed player's PUBLIC MediaBrowserService and read the same
     * metadata/state through its session token. No transport command is ever sent.
     */
    private static final int MAX_BROWSER_PLAYERS = 8;
    private final List<MediaBrowser> browsers = new ArrayList<>();
    private final List<MediaController> browserControllers = new ArrayList<>();
    private final List<String> browserServices = new ArrayList<>();
    private boolean browserScanDone;
    private int attempt;
    private int generation;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!scanning) return;
            scan();
            publish();
            handler.postDelayed(this, controller == null ? IDLE_POLL_MS : POLL_MS);
        }
    };

    /** Fallback for ROMs that never notify the secure-setting observer. */
    private final Runnable retry = new Runnable() {
        @Override public void run() {
            if (!blocked) return;
            scanning = false;
            connect();
        }
    };

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged =
            sessions -> { if (scanning) { scan(); publish(); } };

    MediaSessionBridge(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    void connect() {
        if (scanning && !blocked) return;
        track();
        attempt = 0;
        generation++;
        // The browser fallback is independent of notification access, so it is prepared first.
        discoverBrowsers();
        scanning = true;
        blocked = false;
        if (!MediaAccess.enabled(context)) {
            denied(REFUSED_ACCESS_MISSING);
            scanning = true;
            scan();
            publish();
            handler.postDelayed(poll, IDLE_POLL_MS);
            return;
        }
        manager = (MediaSessionManager) context.getSystemService(Context.MEDIA_SESSION_SERVICE);
        // A retry after access was granted must not keep two copies of the same listener.
        try { manager.removeOnActiveSessionsChangedListener(sessionsChanged); }
        catch (RuntimeException ignored) { }
        if (manager == null) {
            status = context.getString(R.string.media_session_unavailable);
            if (browserControllers.isEmpty()) listener.changed(null, status);
            handler.postDelayed(poll, IDLE_POLL_MS);
            return;
        }
        // Registering with a null component asks for MEDIA_CONTENT_CONTROL, a signature permission
        // no third-party app holds, so the call throws even when notification access is granted.
        // The listener's own component is the documented form; the null form stays only as a
        // fallback for ROMs that expect it.
        ComponentName self = new ComponentName(context, MediaAccessService.class);
        try {
            manager.addOnActiveSessionsChangedListener(sessionsChanged, self, handler);
        } catch (SecurityException componentDenied) {
            lastFailure = "listener_component_denied";
            Log.i(TAG, "listener registration refused with own component, retrying with null");
            try {
                manager.addOnActiveSessionsChangedListener(sessionsChanged, null, handler);
            } catch (SecurityException deniedEitherWay) {
                // Keep reading via MediaBrowser even when the OEM refuses session enumeration.
                denied(REFUSED_BY_SYSTEM);
                scanning = true;
            }
        } catch (RuntimeException unavailable) {
            status = context.getString(R.string.media_session_unavailable);
            if (browserControllers.isEmpty()) listener.changed(null, status);
        }
        scan();
        publish();
        handler.postDelayed(poll, POLL_MS);
    }

    /** Binds installed players' exported browser services; no playback control, no private API. */
    private void discoverBrowsers() {
        if (browserScanDone) return;
        browserScanDone = true;
        PackageManager packages = context.getPackageManager();
        if (packages == null) return;
        List<ResolveInfo> found;
        try {
            found = packages.queryIntentServices(
                    new Intent("android.media.browse.MediaBrowserService"), 0);
        } catch (RuntimeException unavailable) {
            lastFailure = "browser_query:" + unavailable.getClass().getSimpleName();
            return;
        }
        if (found == null) return;
        final int request = generation;
        for (ResolveInfo info : found) {
            if (browserCount() >= MAX_BROWSER_PLAYERS) break;
            if (info == null || info.serviceInfo == null) continue;
            final String pkg = info.serviceInfo.packageName;
            if (pkg == null || pkg.equals(context.getPackageName()) || TEST_PLAYER.equals(pkg)
                    || "com.netease.cloudmusic.iot".equals(pkg)) continue;
            if (!info.serviceInfo.exported) continue;
            String permission = info.serviceInfo.permission;
            if (permission != null && context.checkPermission(permission,
                    android.os.Process.myPid(), android.os.Process.myUid())
                    != PackageManager.PERMISSION_GRANTED) continue;
            final ComponentName component = new ComponentName(pkg, info.serviceInfo.name);
            // The callback is passed to the constructor, so it cannot capture the variable being
            // assigned; a one-element holder keeps the reference without a definite-assignment error.
            final MediaBrowser[] holder = new MediaBrowser[1];
            try {
                holder[0] = new MediaBrowser(context, component, new MediaBrowser.ConnectionCallback() {
                    @Override public void onConnected() {
                        MediaBrowser connected = holder[0];
                        if (request != generation || connected == null || !connected.isConnected()) return;
                        try {
                            MediaController candidate = new MediaController(
                                    context, connected.getSessionToken());
                            if (!pkg.equals(candidate.getPackageName())) return;
                            synchronized (browserControllers) {
                                for (MediaController known : browserControllers) {
                                    if (sameSession(known, candidate)) return;
                                }
                                browserControllers.add(candidate);
                            }
                            handler.post(() -> { if (scanning) { scan(); publish(); } });
                        } catch (RuntimeException ignored) { /* Player went away mid-bind. */ }
                    }
                    @Override public void onConnectionFailed() { }
                    @Override public void onConnectionSuspended() { }
                }, null);
            } catch (RuntimeException unavailable) {
                lastFailure = "browser_bind:" + unavailable.getClass().getSimpleName();
                continue;
            }
            synchronized (browsers) { browsers.add(holder[0]); }
            browserServices.add(pkg + "/" + component.getClassName());
            try { holder[0].connect(); }
            catch (RuntimeException ignored) { /* A player may be mid-upgrade. */ }
        }
    }

    private int browserCount() {
        synchronized (browsers) { return browsers.size(); }
    }

    void disconnect() {
        scanning = false;
        blocked = false;
        attempt = 0;
        generation++;
        handler.removeCallbacks(poll);
        handler.removeCallbacks(retry);
        unwatchAccess();
        untrack();
        synchronized (browsers) {
            for (MediaBrowser browser : browsers) {
                try { browser.disconnect(); } catch (RuntimeException ignored) { }
            }
            browsers.clear();
        }
        synchronized (browserControllers) { browserControllers.clear(); }
        browserServices.clear();
        browserScanDone = false;
        if (manager != null) {
            try { manager.removeOnActiveSessionsChangedListener(sessionsChanged); }
            catch (RuntimeException ignored) { /* A dead system service must not retain the view. */ }
        }
        detach();
        manager = null;
        metadata = null;
        synchronized (pendingArt) { pendingArt.clear(); }
        currentArtKey = "";
        blocked = false;
        status = "";
        artwork.clear();
        lyrics.clear();
        pendingLyric.clear();
        localLyrics.clear();
        pendingLocalLyrics.clear();
        localSides.clear();
        pendingLocalSides.clear();
        lastLocalLyric = "";
        lastLocalSide = "";
        lastLyricField = "";
        lastLyricUri = "";
        lastMetadataKeys = new ArrayList<>();
    }

    /** Latest status text, so a caller can render it without waiting for the next frame. */
    String status() { return status; }

    /**
     * Two different obstacles produced the same "please grant notification access" text before:
     * the switch really is off, or the switch is on and the system refuses the query anyway
     * (head units do this with their own media stack). Telling the driver to flip a switch that is
     * already on sends them in circles, so the reason picks the message.
     */
    private static final String REFUSED_ACCESS_MISSING = "access_missing";
    private static final String REFUSED_BY_SYSTEM = "system_refused";

    private void denied(String reason) {
        blocked = true;
        scanning = false;
        handler.removeCallbacks(poll);
        MediaController previous = controller;
        detach();
        lastFailure = reason;
        status = context.getString(REFUSED_BY_SYSTEM.equals(reason)
                ? R.string.media_access_refused : R.string.media_access_required);
        Log.i(TAG, "media session path blocked: " + reason);
        // A bound MediaBrowser may still be delivering a real song; do not blank it just because
        // the session list is unavailable.
        if (previous != null || browserCount() == 0) listener.changed(null, status);
        watchAccess();
        long delay = retryDelay(attempt++);
        if (delay > 0) handler.postDelayed(retry, delay);
    }

    /**
     * Watches the secure setting the system settings page writes, so granting notification access
     * while a projection is already up is picked up within a frame instead of after a restart.
     */
    private void watchAccess() {
        if (accessObserver != null) return;
        ContentObserver observer = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange) {
                if (!blocked) return;
                handler.removeCallbacks(retry);
                attempt = 0;
                scanning = false;
                connect();
            }
        };
        try {
            context.getContentResolver().registerContentObserver(
                    Settings.Secure.getUriFor("enabled_notification_listeners"), false, observer);
            accessObserver = observer;
        } catch (RuntimeException unavailable) {
            // Fall back to the bounded retry chain above.
        }
    }

    private void unwatchAccess() {
        if (accessObserver == null) return;
        try { context.getContentResolver().unregisterContentObserver(accessObserver); }
        catch (RuntimeException ignored) { /* A dead resolver must not retain the bridge. */ }
        accessObserver = null;
    }

    /** Bounded back-off; 0 means "stop retrying, the observer will wake us". */
    static long retryDelay(int attempt) {
        if (attempt < 0) return RETRY_MS[0];
        return attempt < RETRY_MS.length ? RETRY_MS[attempt] : 0;
    }

    /** Called by {@link MediaAccessService} on the main thread when the listener is bound. */
    static void onAccessChanged() {
        for (WeakReference<MediaSessionBridge> reference : LIVE) {
            MediaSessionBridge bridge = reference.get();
            if (bridge != null) bridge.wake();
        }
    }

    private void wake() {
        if (!blocked) return;
        handler.removeCallbacks(retry);
        attempt = 0;
        scanning = false;
        connect();
    }

    private void track() {
        for (WeakReference<MediaSessionBridge> reference : LIVE) {
            MediaSessionBridge value = reference.get();
            if (value == this) return;
            if (value == null) LIVE.remove(reference);
        }
        LIVE.add(new WeakReference<>(this));
    }

    private void untrack() {
        for (WeakReference<MediaSessionBridge> reference : LIVE) {
            MediaSessionBridge value = reference.get();
            if (value == null || value == this) LIVE.remove(reference);
        }
    }

    private void scan() {
        if (!scanning) return;
        List<MediaController> sessions = new ArrayList<>();
        if (!blocked && manager != null) {
            try {
                List<MediaController> enumerated = enumerate();
                if (enumerated != null) sessions.addAll(enumerated);
            } catch (SecurityException denied) {
                denied(REFUSED_BY_SYSTEM);
            } catch (RuntimeException unavailable) {
                // Keep the reason: an OEM build that hides sessions from third-party listeners
                // looks exactly like "the player never registered"; browsers may still answer.
                lastFailure = "enumerate:" + unavailable.getClass().getSimpleName();
            }
        }
        synchronized (browserControllers) {
            for (MediaController candidate : browserControllers) {
                boolean duplicate = false;
                for (MediaController seen : sessions) {
                    if (sameSession(seen, candidate)) { duplicate = true; break; }
                }
                if (!duplicate) sessions.add(candidate);
            }
        }
        observed.clear();
        MediaController best = null;
        PlaybackState bestState = null;
        String bestPkg = "";
        for (MediaController candidate : sessions) {
            if (candidate == null) continue;
            String pkg;
            try { pkg = candidate.getPackageName(); }
            catch (RuntimeException dead) {
                observed.add("unreadable_package:" + dead.getClass().getSimpleName());
                continue;
            }
            if (pkg == null || pkg.equals(context.getPackageName()) || pkg.equals(TEST_PLAYER)) continue;
            // One unreadable field must not remove the whole candidate: QQ Music car builds reject
            // some PlaybackState/MediaMetadata calls, and dropping the session there is exactly how
            // "only NetEase works" happened.
            PlaybackState state = stateOf(candidate);
            String title = titleOf(candidate);
            boolean viaBrowser;
            synchronized (browserControllers) {
                viaBrowser = false;
                for (MediaController browser : browserControllers) {
                    if (sameSession(browser, candidate)) { viaBrowser = true; break; }
                }
            }
            observed.add(pkg + (viaBrowser ? "|browser" : "|session")
                    + "|state=" + (state == null ? "unreadable" : state.getState())
                    + "|updated=" + (state == null ? 0 : state.getLastPositionUpdateTime())
                    + "|title=" + title
                    + "|known=" + !knownPlayer(pkg).isEmpty());
            if (best == null || better(pkg, state, bestPkg, bestState) > 0) {
                best = candidate;
                bestState = state;
                bestPkg = pkg;
            }
        }
        if (!sameSession(best, controller)) attach(best);
    }

    /**
     * Enumerates sessions as <b>our own</b> notification listener.
     *
     * <p>{@code getActiveSessions(null)} is not a wildcard a third-party app may use: a null
     * component is reserved for holders of the signature-level MEDIA_CONTENT_CONTROL permission.
     * On this head unit it does not even throw — it simply returns an empty list, which is why
     * every player except the dedicated NetEase bridge stayed invisible while the secure setting
     * said notification access was granted. Passing the enabled listener component is what the
     * platform actually expects from us.</p>
     */
    private List<MediaController> enumerate() {
        ComponentName self = new ComponentName(context, MediaAccessService.class);
        try {
            List<MediaController> sessions = manager.getActiveSessions(self);
            if (sessions != null && !sessions.isEmpty()) return sessions;
            // Some ROMs bind the listener but answer the component query with an empty stack; the
            // null form then only works if the OEM relaxed the permission check, so it is a
            // fallback that is recorded instead of trusted.
            lastFailure = "component_query_empty";
            List<MediaController> relaxed = manager.getActiveSessions(null);
            return relaxed == null ? java.util.Collections.emptyList() : relaxed;
        } catch (SecurityException deniedByComponent) {
            lastFailure = "component_denied:" + deniedByComponent.getClass().getSimpleName();
            try {
                List<MediaController> relaxed = manager.getActiveSessions(null);
                return relaxed == null ? java.util.Collections.emptyList() : relaxed;
            } catch (SecurityException deniedEitherWay) {
                // Both forms refused even though this app is an enabled notification listener:
                // the head unit does not let third-party listeners enumerate sessions at all, so
                // QQ Music / Salt Player can never appear through this path.
                lastFailure = "both_denied:SecurityException";
                throw deniedEitherWay;
            }
        }
    }

    /**
     * Playing wins, then the player whose state was refreshed last, then a package we can name.
     */
    private int better(String pkg, PlaybackState state, String currentPkg, PlaybackState current) {
        return compare(playingOf(state), updatedOf(state), knownPlayer(pkg).isEmpty() ? 0 : 1,
                playingOf(current), updatedOf(current), knownPlayer(currentPkg).isEmpty() ? 0 : 1);
    }

    static int compare(boolean playingLeft, long updatedLeft, int knownLeft,
            boolean playingRight, long updatedRight, int knownRight) {
        if (playingLeft != playingRight) return playingLeft ? 1 : -1;
        if (updatedLeft != updatedRight) return updatedLeft > updatedRight ? 1 : -1;
        if (knownLeft != knownRight) return knownLeft > knownRight ? 1 : -1;
        return 0;
    }

    /** Four-argument form kept for callers that do not know the package (both treated equally). */
    static int compare(boolean playingLeft, long updatedLeft,
            boolean playingRight, long updatedRight) {
        return compare(playingLeft, updatedLeft, 0, playingRight, updatedRight, 0);
    }

    private static boolean playingOf(PlaybackState state) {
        return state != null && state.getState() == PlaybackState.STATE_PLAYING;
    }

    private static long updatedOf(PlaybackState state) {
        return state == null ? 0 : Math.max(0, state.getLastPositionUpdateTime());
    }

    private PlaybackState stateOf(MediaController candidate) {
        try { return candidate.getPlaybackState(); }
        catch (RuntimeException dead) {
            lastFailure = "playback_state:" + dead.getClass().getSimpleName();
            return null;
        }
    }

    private String titleOf(MediaController candidate) {
        try {
            MediaMetadata value = candidate.getMetadata();
            if (value == null) return "";
            String title = value.getString(MediaMetadata.METADATA_KEY_TITLE);
            return title == null ? "" : title.substring(0, Math.min(title.length(), 64));
        } catch (RuntimeException dead) {
            lastFailure = "metadata:" + dead.getClass().getSimpleName();
            return "";
        }
    }

    /** A new MediaController instance is returned per enumeration, so compare the session token. */
    private static boolean sameSession(MediaController left, MediaController right) {
        if (left == right) return true;
        if (left == null || right == null) return false;
        try {
            android.media.session.MediaSession.Token a = left.getSessionToken();
            android.media.session.MediaSession.Token b = right.getSessionToken();
            return a != null && b != null && a.equals(b);
        } catch (RuntimeException dead) { return false; }
    }

    /**
     * What the OS actually handed us, for the evidence file. Without this, "the player is not
     * recognised" cannot be told apart from "the player never published a session" or "the OEM
     * hides other apps' sessions from our listener".
     */
    JSONObject diagnostics() {
        try {
            JSONArray seen = new JSONArray();
            for (String entry : observed) seen.put(entry);
            JSONArray bound = new JSONArray();
            synchronized (browserControllers) {
                for (MediaController candidate : browserControllers) bound.put(packageOf(candidate));
            }
            JSONArray discovered = new JSONArray();
            for (String service : browserServices) discovered.put(service);
            return new JSONObject()
                    .put("notification_access", MediaAccess.enabled(context))
                    .put("browser_services", discovered)
                    .put("browser_controllers", bound)
                    .put("sessions_seen", seen)
                    .put("selected_package", controller == null ? "" : packageOf(controller))
                    .put("selected_title", metadata == null ? "" : titleOf(controller))
                    .put("lyric_field", lastLyricField)
                    .put("lyric_from_file", !lastLyricUri.isEmpty())
                    .put("lyric_files_cached", lyrics.size())
                    .put("local_lyric_cached", lastLocalLyric.isEmpty() ? "" : lastLocalLyric)
                    .put("local_side_cached", lastLocalSide.isEmpty() ? "" : lastLocalSide)
                    .put("metadata_keys", new JSONArray(lastMetadataKeys))
                    .put("last_failure", lastFailure);
        } catch (org.json.JSONException impossible) {
            return new JSONObject();
        }
    }

    static Bundle extrasOf(MediaController controller) {
        if (controller == null) return null;
        try { return controller.getExtras(); }
        catch (RuntimeException unavailable) { return null; }
    }

    static Bundle extrasOf(PlaybackState state) {
        return state == null ? null : state.getExtras();
    }

    private void requestLyric(String uri) {
        synchronized (pendingLyric) {
            if (!pendingLyric.add(uri)) return;
        }
        final int request = generation;
        new Thread(() -> {
            String text = readLyric(uri);
            try {
                if (!text.isEmpty() && request == generation && scanning) {
                    synchronized (pendingLyric) {
                        if (lyrics.size() >= MAX_ART_CACHE) lyrics.clear();
                        lyrics.put(uri, text);
                    }
                    handler.post(this::publish);
                }
            } finally {
                synchronized (pendingLyric) { pendingLyric.remove(uri); }
            }
        }, "media-lyric").start();
    }

    private void requestLocalLyrics(MediaMetadata snapshot, String key) {
        synchronized (pendingLocalLyrics) {
            if (!pendingLocalLyrics.add(key)) return;
        }
        final int request = generation;
        new Thread(() -> {
            String text = LocalLyrics.lookup(context, snapshot);
            try {
                if (request == generation && scanning) {
                    synchronized (localLyrics) {
                        if (localLyrics.size() >= MAX_ART_CACHE * 2) localLyrics.clear();
                        localLyrics.put(key, text);
                    }
                    handler.post(this::publish);
                }
            } finally {
                synchronized (pendingLocalLyrics) { pendingLocalLyrics.remove(key); }
            }
        }, "local-lyric").start();
    }

    /**
     * Reads the next songs from the local library for a queue-less local player, off the main
     * thread. The resulting artwork and titles are cached by track identity and published.
     */
    private void requestLocalSides(MediaMetadata snapshot, String key) {
        synchronized (pendingLocalSides) {
            if (!pendingLocalSides.add(key)) return;
        }
        final int request = generation;
        new Thread(() -> {
            List<LocalLibrary.Neighbour> found =
                    LocalLibrary.lookahead(context, snapshot, LocalLibrary.LOOKAHEAD);
            try {
                if (request == generation && scanning) {
                    List<Bitmap> art = new ArrayList<>();
                    List<String> titles = new ArrayList<>();
                    for (LocalLibrary.Neighbour neighbour : found) {
                        if (neighbour == null || neighbour.art == null
                                || neighbour.art.isRecycled()) continue;
                        art.add(neighbour.art);
                        titles.add(neighbour.title);
                    }
                    Neighbours sides = new Neighbours(java.util.Collections.emptyList(),
                            java.util.Collections.emptyList(), art, titles);
                    synchronized (localSides) {
                        if (localSides.size() >= LOCAL_SIDE_CACHE) localSides.clear();
                        localSides.put(key, sides);
                    }
                    handler.post(this::publish);
                }
            } finally {
                synchronized (pendingLocalSides) { pendingLocalSides.remove(key); }
            }
        }, "local-side").start();
    }

    /** Opens an LRC pointer published by a player, bounded in size and encoding-safe. */
    private String readLyric(String reference) {
        Uri parsed;
        try { parsed = Uri.parse(reference); }
        catch (RuntimeException invalid) { return ""; }
        String scheme = parsed.getScheme();
        if (scheme == null || !(scheme.equals("content") || scheme.equals("file"))) return "";
        final int limit = 262_144;
        try (InputStream stream = context.getContentResolver().openInputStream(parsed)) {
            if (stream == null) return "";
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int total = 0, count;
            while ((count = stream.read(buffer)) > 0 && total < limit) {
                int take = Math.min(count, limit - total);
                out.write(buffer, 0, take);
                total += take;
            }
            return decodeLyric(out.toByteArray());
        } catch (RuntimeException | java.io.IOException unavailable) {
            return "";
        }
    }

    /** UTF-8 first, GBK fallback for the legacy LRC files Chinese players still ship. */
    static String decodeLyric(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "";
        String utf8 = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        int broken = 0;
        for (int i = 0; i < utf8.length(); i++) {
            if (utf8.charAt(i) == '\uFFFD') broken++;
        }
        if (utf8.length() > 0 && broken * 20 > utf8.length()) {
            try {
                String legacy = new String(bytes, "GBK");
                int legacyBroken = 0;
                for (int i = 0; i < legacy.length(); i++) {
                    if (legacy.charAt(i) == '\uFFFD') legacyBroken++;
                }
                if (legacyBroken <= broken) return legacy;
            } catch (java.io.UnsupportedEncodingException impossible) {
                // GBK is present on every Android runtime; fall through to the UTF-8 result.
            }
        }
        return utf8;
    }

    private String packageOf(MediaController value) {
        try { return String.valueOf(value.getPackageName()); }
        catch (RuntimeException dead) { return ""; }
    }

    private void attach(MediaController next) {
        if (controller != null && callback != null) {
            try { controller.unregisterCallback(callback); }
            catch (RuntimeException ignored) { /* Session may already be gone. */ }
        }
        controller = next;
        callback = null;
        metadata = null;
        synchronized (pendingArt) { pendingArt.clear(); }
        currentArtKey = "";
        if (next == null) return;
        final int request = generation;
        callback = new MediaController.Callback() {
            @Override public void onMetadataChanged(MediaMetadata value) {
                if (request != generation) return;
                metadata = value;
                publish();
            }
            @Override public void onPlaybackStateChanged(PlaybackState state) {
                if (request == generation) publish();
            }
            @Override public void onSessionDestroyed() {
                if (request != generation) return;
                attach(null);
                publish();
            }
        };
        try {
            next.registerCallback(callback, handler);
            metadata = next.getMetadata();
        } catch (RuntimeException dead) {
            attach(null);
        }
    }

    private void detach() {
        if (controller != null && callback != null) {
            try { controller.unregisterCallback(callback); }
            catch (RuntimeException ignored) { /* Session may already be gone. */ }
        }
        controller = null;
        callback = null;
        metadata = null;
    }

    private void publish() {
        if (!scanning) return;
        if (controller == null) {
            status = MediaAccess.enabled(context)
                    ? context.getString(R.string.media_session_waiting)
                    : context.getString(R.string.media_access_required);
            listener.changed(null, status);
            return;
        }
        String pkg = "";
        try { pkg = controller.getPackageName(); }
        catch (RuntimeException dead) { /* Keep the last known label. */ }
        if (pkg == null) pkg = "";
        // Each read is independent: a car player that rejects one call must still contribute the
        // fields it does publish, instead of dropping the whole session (the old behaviour, which
        // silently fell back to the NetEase bridge for every non-NetEase player).
        MediaMetadata value = metadata;
        if (value == null) {
            try { value = controller.getMetadata(); }
            catch (RuntimeException dead) {
                lastFailure = "metadata:" + dead.getClass().getSimpleName();
            }
        }
        LocalLyrics.Identity identity = value == null ? null : LocalLyrics.identity(value);
        String trackKey = trackKey(value, pkg, identity);
        Bitmap art = artworkFor(value, trackKey);
        Neighbours neighbours = neighbours(controller, value);
        MediaFrame.LyricResult lyric = MediaFrame.resolveLyric(value);
        // Salt Player publishes no MediaSession queue, so the right-hand "up next" cards have no
        // session source. Fill them from the real songs following this one in the local library
        // (artwork-bearing rows only), resolved off the main thread and cached per track identity.
        lastLocalSide = "";
        List<Bitmap> nextArt = neighbours.nextArt;
        List<String> nextTitles = neighbours.nextTitle;
        if ((nextArt == null || nextArt.isEmpty()) && identity != null
                && "com.salt.music".equals(pkg) && !identity.key.isEmpty()
                && LocalLyrics.hasStorageAccess(context)) {
            Neighbours cached;
            synchronized (localSides) { cached = localSides.get(identity.key); }
            if (cached != null) {
                nextArt = cached.nextArt;
                nextTitles = cached.nextTitle;
                if (!nextArt.isEmpty()) lastLocalSide = identity.key;
            } else {
                requestLocalSides(value, identity.key);
            }
        }
        try {
            Set<String> publishedKeys = value == null ? null : value.keySet();
            List<String> keys = publishedKeys == null ? new ArrayList<>()
                    : new ArrayList<>(publishedKeys);
            lastMetadataKeys = keys.size() > 40 ? keys.subList(0, 40) : keys;
        } catch (RuntimeException ignored) {
            lastMetadataKeys = new ArrayList<>();
        }
        PlaybackState state = stateOf(controller);
        MediaFrame frame;
        try {
            frame = MediaFrame.fromQueue(value, state, art, pkg, label(pkg),
                    neighbours.previousArt, neighbours.previousTitle,
                    nextArt, nextTitles);
        } catch (RuntimeException dead) {
            lastFailure = "frame:" + dead.getClass().getSimpleName();
            return;
        }
        // Salt Player's car-lyrics mode replaces TITLE with the current line; restore the real
        // "artist - song" pair from its paired display caption before anything uses the title.
        if (identity != null && identity.paired && "com.salt.music".equals(pkg)) {
            frame.overrideIdentity(identity.title, identity.artist);
        }
        lastLyricField = lyric.field;
        lastLyricUri = lyric.uri;
        if (frame.lrc.isEmpty() && !lyric.uri.isEmpty()) {
            String cached = lyrics.get(lyric.uri);
            if (cached == null) requestLyric(lyric.uri);
            else frame.overrideLyrics(cached, lyric.field + "@file");
        }
        if (frame.lrc.isEmpty()) {
            String fromExtras = MediaFrame.lyricFromExtras(extrasOf(controller), extrasOf(state));
            if (!fromExtras.isEmpty()) frame.overrideLyrics(fromExtras, "extras");
        }
        // Salt Player publishes only the current line in TITLE; its full LRC is embedded in the
        // local audio file (or a .lrc next to it). Resolve that off the main thread and cache it
        // under the stable "artist - song" identity so per-line metadata churn does not re-scan.
        lastLocalLyric = "";
        if (frame.lrc.isEmpty() && identity != null && LocalLyrics.hasStorageAccess(context)
                && !identity.key.isEmpty()) {
            String cached;
            synchronized (localLyrics) { cached = localLyrics.get(identity.key); }
            if (cached != null) {
                if (!cached.isEmpty()) {
                    frame.overrideLyrics(cached, "local-embedded");
                    lastLocalLyric = identity.key;
                }
            } else {
                requestLocalLyrics(value, identity.key);
            }
        }
        status = frame.title.isEmpty()
                ? context.getString(R.string.media_session_waiting)
                : context.getString(R.string.media_session_connected,
                        frame.sourceName().isEmpty() ? pkg : frame.sourceName());
        listener.changed(frame, status);
    }

    /** Verified head-unit player name, empty for any package we have not identified. */
    static String knownPlayer(String pkg) {
        return pkg == null ? "" : (KNOWN_PLAYERS.get(pkg) == null ? "" : KNOWN_PLAYERS.get(pkg));
    }

    private String label(String pkg) {
        if (pkg.isEmpty()) return "";
        String cached = labels.get(pkg);
        if (cached != null) return cached;
        String known = knownPlayer(pkg);
        if (!known.isEmpty()) {
            labels.put(pkg, known);
            return known;
        }
        String value = pkg;
        try {
            PackageManager packages = context.getPackageManager();
            ApplicationInfo info = packages.getApplicationInfo(pkg, 0);
            CharSequence text = packages.getApplicationLabel(info);
            if (text != null && text.length() > 0) value = text.toString();
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // Unknown or not visible package: the package name is still a truthful label.
        }
        labels.put(pkg, value);
        return value;
    }

    /** Queue neighbours of the active track, in depth order, when a queue is exposed. */
    private static final class Neighbours {
        static final Neighbours NONE = new Neighbours(
                java.util.Collections.emptyList(), java.util.Collections.emptyList(),
                java.util.Collections.emptyList(), java.util.Collections.emptyList());
        final List<Bitmap> previousArt, nextArt;
        final List<String> previousTitle, nextTitle;

        Neighbours(List<Bitmap> previousArt, List<String> previousTitle,
                List<Bitmap> nextArt, List<String> nextTitle) {
            this.previousArt = previousArt;
            this.previousTitle = previousTitle;
            this.nextArt = nextArt;
            this.nextTitle = nextTitle;
        }
    }

    /**
     * Reads the previous/next queue items without trusting their artwork to be present. QQ Music
     * car publishes icons either as bitmaps or as content URIs; the latter are decoded once and
     * re-published through {@link #publish()} when ready. A session with no queue yields no side
     * cards rather than duplicated current artwork.
     */
    private Neighbours neighbours(MediaController controller, MediaMetadata current) {
        if (controller == null) return Neighbours.NONE;
        try {
            List<MediaSession.QueueItem> queue = controller.getQueue();
            if (queue == null || queue.isEmpty()) return Neighbours.NONE;
            PlaybackState state = stateOf(controller);
            long active = state == null ? -1L : state.getActiveQueueItemId();
            int index = -1;
            for (int i = 0; i < queue.size(); i++) {
                if (queue.get(i).getQueueId() == active) { index = i; break; }
            }
            if (index < 0 && current != null) {
                String id = current.getString(MediaMetadata.METADATA_KEY_MEDIA_ID);
                String title = current.getString(MediaMetadata.METADATA_KEY_TITLE);
                for (int i = 0; i < queue.size(); i++) {
                    MediaDescription d = queue.get(i).getDescription();
                    if (d == null) continue;
                    if (id != null && !id.isEmpty() && id.equals(d.getMediaId())) { index = i; break; }
                    if (title != null && !title.isEmpty() && title.equals(String.valueOf(d.getTitle()))) {
                        index = i;
                        break;
                    }
                }
            }
            if (index < 0) return Neighbours.NONE;
            // Queue order wraps: players loop their list, so the first track's previous is the
            // last queue item and the last track's next is the first. Collect a short run of
            // neighbours in depth order (nearest first) for the carousel strip, stopping at a
            // single-item queue or when artwork runs out. Only real queue artwork is published.
            int size = queue.size();
            if (size < 2) return Neighbours.NONE;
            int depth = Math.min(3, size - 1);
            List<Bitmap> beforeArt = new ArrayList<>();
            List<String> beforeTitle = new ArrayList<>();
            List<Bitmap> afterArt = new ArrayList<>();
            List<String> afterTitle = new ArrayList<>();
            for (int step = 1; step <= depth; step++) {
                MediaDescription before = queue.get((index - step + size) % size).getDescription();
                MediaDescription after = queue.get((index + step) % size).getDescription();
                beforeArt.add(descriptionArt(before));
                beforeTitle.add(titleOf(before));
                afterArt.add(descriptionArt(after));
                afterTitle.add(titleOf(after));
            }
            return new Neighbours(beforeArt, beforeTitle, afterArt, afterTitle);
        } catch (RuntimeException unavailable) {
            lastFailure = "queue:" + unavailable.getClass().getSimpleName();
            return Neighbours.NONE;
        }
    }

    private static String titleOf(MediaDescription description) {
        if (description == null || description.getTitle() == null) return null;
        return description.getTitle().toString();
    }

    private Bitmap descriptionArt(MediaDescription description) {
        if (description == null) return null;
        Bitmap bitmap = description.getIconBitmap();
        if (bitmap != null && !bitmap.isRecycled()) return bitmap;
        Uri uri = description.getIconUri();
        if (uri == null) return null;
        String reference = uri.toString();
        String key = queueArtKey(description, reference);
        Bitmap cached;
        synchronized (artwork) { cached = artwork.get(key); }
        if (cached != null && !cached.isRecycled()) return cached;
        requestNeighbourArtwork(key, reference);
        return null;
    }

    /** Queue icons are identified by queue id, never by the reusable "current cover" slot. */
    static String queueArtKey(MediaDescription description, String uri) {
        String id = "";
        try { id = description == null || description.getMediaId() == null ? "" : description.getMediaId(); }
        catch (RuntimeException ignored) { /* A dead queue item still has its URI. */ }
        return "queue|" + safe(id) + "|" + uri;
    }

    private void requestNeighbourArtwork(String key, String uri) {
        synchronized (pendingNeighbourArt) {
            if (!pendingNeighbourArt.add(key)) return;
        }
        final int request = generation;
        new Thread(() -> {
            Bitmap decoded = decode(uri);
            handler.post(() -> {
                synchronized (pendingNeighbourArt) { pendingNeighbourArt.remove(key); }
                if (decoded != null && request == generation && scanning) {
                    putArtwork(key, decoded);
                    publish();
                }
            });
        }, "media-neighbour-art").start();
    }

    /** Cache key for the active song. The identity part is what keeps a reused URI honest. */
    static String artCacheKey(String trackKey, String uri) {
        return (trackKey == null ? "" : trackKey) + "|" + uri;
    }

    /** Stable song identity, including players whose TITLE is replaced by the current lyric line. */
    static String trackKey(MediaMetadata value, String pkg, LocalLyrics.Identity identity) {
        String safePkg = safe(pkg);
        if (identity != null && !identity.key.isEmpty()) return "track|" + safePkg + "|" + safe(identity.key);
        return "track|" + safePkg + "|" + safe(text(value, MediaMetadata.METADATA_KEY_MEDIA_ID))
                + "|" + safe(text(value, MediaMetadata.METADATA_KEY_TITLE))
                + "|" + safe(text(value, MediaMetadata.METADATA_KEY_ARTIST))
                + "|" + safe(text(value, MediaMetadata.METADATA_KEY_ALBUM));
    }

    private static String text(MediaMetadata value, String key) {
        if (value == null) return "";
        String result = value.getString(key);
        return result == null ? "" : result;
    }

    private static String safe(String value) {
        if (value == null) return "";
        String clean = value.replace('|', '_').replace('\n', '_');
        return clean.substring(0, Math.min(clean.length(), 160));
    }

    private void putArtwork(String key, Bitmap decoded) {
        synchronized (artwork) {
            if (decoded == null || decoded.isRecycled()) return;
            if (artwork.size() >= MAX_ART_CACHE && !artwork.containsKey(key)) {
                java.util.Iterator<String> oldest = artwork.keySet().iterator();
                if (oldest.hasNext()) { oldest.next(); oldest.remove(); }
            }
            artwork.put(key, decoded);
        }
    }

    private Bitmap artworkFor(MediaMetadata value, String track) {
        if (value == null) return null;
        String uri = text(value, MediaMetadata.METADATA_KEY_ART_URI);
        if (uri.isEmpty()) uri = text(value, MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
        String key = uri.isEmpty() ? "" : artCacheKey(track, uri);
        currentArtKey = key;
        if (key.isEmpty()) return null;
        Bitmap cached;
        synchronized (artwork) { cached = artwork.get(key); }
        if (cached != null && !cached.isRecycled()) return cached;
        requestArtwork(key, uri);
        return null;
    }

    /**
     * Players such as QQ Music publish cover art as a URI instead of a bitmap. The decode runs off
     * the main thread; its result is cached under the SONG that requested it and only a result for
     * the song still on screen is published. A fast skip therefore cannot paint the old song's
     * cover onto the new title, even when the player reuses the same content URI.
     */
    private void requestArtwork(String key, String uri) {
        synchronized (pendingArt) {
            if (!pendingArt.add(key)) return;
        }
        final int request = generation;
        new Thread(() -> {
            Bitmap decoded = decode(uri);
            handler.post(() -> {
                synchronized (pendingArt) { pendingArt.remove(key); }
                if (request != generation || !scanning) return;
                if (decoded != null && !decoded.isRecycled()) putArtwork(key, decoded);
                if (key.equals(currentArtKey)) publish();
            });
        }, "media-artwork").start();
    }

    private Bitmap decode(String uri) {
        Uri parsed;
        try { parsed = Uri.parse(uri); }
        catch (RuntimeException invalid) { return null; }
        String scheme = parsed.getScheme();
        if (scheme == null || !(scheme.equals("content") || scheme.equals("file"))) return null;
        try (InputStream stream = context.getContentResolver().openInputStream(parsed)) {
            if (stream == null) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeStream(stream, null, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= MAX_ART_EDGE
                    || bounds.outHeight / (sample * 2) >= MAX_ART_EDGE) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream second = context.getContentResolver().openInputStream(parsed)) {
                if (second == null) return null;
                return BitmapFactory.decodeStream(second, null, options);
            }
        } catch (RuntimeException | java.io.IOException unavailable) {
            return null;
        }
    }
}
