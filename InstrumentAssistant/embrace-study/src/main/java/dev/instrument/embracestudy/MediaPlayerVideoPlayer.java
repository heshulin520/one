package dev.instrument.embracestudy;

import android.media.MediaPlayer;
import android.view.Surface;
import java.io.File;
import java.io.IOException;

/** Production {@link VideoWallpaper.Player} backed by the platform MediaPlayer. */
final class MediaPlayerVideoPlayer implements VideoWallpaper.Player {
    private MediaPlayer media;

    @Override public boolean prepare(File clip, Object surface) {
        try {
            if (media != null) {
                try { media.release(); } catch (Throwable ignored) { }
                media = null;
            }
            MediaPlayer candidate = new MediaPlayer();
            if (surface instanceof Surface) candidate.setSurface((Surface) surface);
            candidate.setDataSource(clip.getAbsolutePath());
            candidate.setLooping(true);
            candidate.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
            candidate.prepare();
            media = candidate;
            return true;
        } catch (IOException | IllegalStateException | IllegalArgumentException refused) {
            return false;
        }
    }

    @Override public void start() {
        if (media != null) media.start();
    }

    @Override public void pause() {
        if (media != null && media.isPlaying()) media.pause();
    }

    @Override public void stop() {
        if (media != null) {
            try { media.stop(); } catch (IllegalStateException ignored) { }
        }
    }

    @Override public void release() {
        if (media != null) {
            try { media.release(); } catch (Throwable ignored) { }
            media = null;
        }
    }

    @Override public boolean isPlaying() {
        try { return media != null && media.isPlaying(); } catch (Throwable ignored) { return false; }
    }
}
