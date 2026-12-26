package dev.instrument.embracestudy;

import android.content.Context;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Local MP4 wallpaper for the assistant MAIN UI only. A user-picked video is copied to a private
 * file (never uploaded, no network) and played looped on a TextureView surface. The decoder is
 * best-effort: if the platform cannot decode the clip, the caller keeps the static wallpaper.
 * This component never touches the instrument Presentation path and never writes to the vehicle.
 *
 * <p>File/URI handling is kept independent of MediaPlayer so it can be unit tested on the JVM;
 * the real player is behind {@link Player} and every decoder call is guarded.</p>
 */
final class VideoWallpaper {
    static final String PRIVATE_FILE = "wallpaper_video.mp4";
    static final long MAX_BYTES = 120L * 1024 * 1024; // bound a picked clip to 120 MB

    /** Minimal surface-source abstraction; implemented by MediaPlayer in production. */
    interface Player {
        boolean prepare(File clip, Object surface);
        void start();
        void pause();
        void stop();
        void release();
        boolean isPlaying();
    }

    /** Opens a picked Uri as an InputStream; injectable for tests. */
    interface Content {
        InputStream open(Uri uri) throws IOException;
    }

    private final Context context;
    private final Player player;
    private final Content content;
    private volatile boolean active;
    private volatile String failure = "";

    VideoWallpaper(Context context, Player player, Content content) {
        this.context = context.getApplicationContext();
        this.player = player;
        this.content = content;
    }

    File privateFile() { return new File(context.getFilesDir(), PRIVATE_FILE); }

    boolean hasClip() { return privateFile().exists() && privateFile().length() > 0; }

    boolean isActive() { return active; }

    String failure() { return failure; }

    /**
     * Copies a picked video to the private file with a size cap. Returns the copy, or throws when
     * the source cannot be read / exceeds the cap. No decode happens here.
     */
    File importClip(Uri uri) throws IOException {
        if (uri == null) throw new IOException("no uri");
        File target = privateFile();
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("cannot create private dir");
        }
        long copied = 0;
        InputStream in = content.open(uri);
        if (in == null) throw new IOException("cannot open video");
        OutputStream out = new FileOutputStream(target);
        try {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                copied += read;
                if (copied > MAX_BYTES) throw new IOException("video too large");
                out.write(buffer, 0, read);
            }
        } finally {
            try { out.close(); } catch (IOException ignored) { }
            try { in.close(); } catch (IOException ignored) { }
        }
        if (copied == 0) {
            if (!target.delete()) { /* best effort */ }
            throw new IOException("empty video");
        }
        failure = "";
        return target;
    }

    /** Prepares and starts playback on the given surface. False means fall back to the still wallpaper. */
    boolean start(Object surface) {
        failure = "";
        if (!hasClip()) { failure = "no_clip"; return false; }
        boolean prepared;
        try {
            prepared = player.prepare(privateFile(), surface);
        } catch (Throwable refused) {
            failure = "prepare_failed:" + refused.getClass().getSimpleName();
            return false;
        }
        if (!prepared) { failure = "decode_unsupported"; return false; }
        try {
            player.start();
            active = true;
            return true;
        } catch (Throwable refused) {
            failure = "start_failed:" + refused.getClass().getSimpleName();
            return false;
        }
    }

    void pause() {
        if (!active) return;
        try { player.pause(); } catch (Throwable ignored) { }
    }

    void resume() {
        if (!hasClip()) return;
        try {
            player.start();
            active = true;
        } catch (Throwable ignored) { }
    }

    void stop() {
        active = false;
        try { player.stop(); } catch (Throwable ignored) { }
    }

    void release() {
        active = false;
        try { player.release(); } catch (Throwable ignored) { }
    }

    /** Removes the private clip; caller should restore the still wallpaper afterwards. */
    boolean removeClip() {
        release();
        File clip = privateFile();
        return !clip.exists() || clip.delete();
    }

    String evidence() {
        return "video_wallpaper: clip=" + hasClip()
                + ", active=" + active
                + ", failure=" + (failure.isEmpty() ? "none" : failure);
    }
}
