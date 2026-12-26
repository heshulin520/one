package dev.instrument.embracestudy;

import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.json.JSONObject;

final class MediaFrame {
    /**
     * Lyric carriers published by different players.
     *
     * <p>Android 9 has no public lyric key, so every player invents one. NetEase and several
     * Chinese players publish the de-facto {@code android.media.metadata.LYRIC}, while QQ Music,
     * Salt Player / 椒盐音乐 and Luna Music / 汽水音乐 expose vendor keys. Only the four real
     * players are supported: the local test player is never a song source. This list is tried
     * first; {@link #resolveLyric} then scans every published field for a real LRC time tag, a
     * {@code lyricInfo} JSON envelope, or a lyric file pointer, so an unlisted vendor key still
     * resolves.</p>
     */
    static final String[] LYRIC_KEYS = {
            "android.media.metadata.LYRIC",
            "android.media.metadata.LYRICS",
            "com.tencent.qqmusic.LYRIC",
            "com.tencent.qqmusic.LYRICS",
            "com.tencent.qqmusic.lyric",
            // Car builds publish under their own package, not the phone package.
            "com.tencent.qqmusiccar.LYRIC",
            "com.tencent.wecarflow.LYRIC",
            "com.salt.music.LYRIC",
            "com.salt.music.lyrics",
            "com.salt.music.LYRICS",
            "com.salt.music.lyric",
            "com.salt.music.LRC",
            "com.salt.music.lrc",
            "com.salt.music.LYRIC_FILE",
            "com.salt.music.LYRICS_URI",
            // 汽水音乐车机版 / Luna Music car.
            "com.luna.music.car.LYRIC",
            "com.luna.music.car.LYRICS",
            "com.luna.music.car.lyric",
            "com.luna.music.LYRIC",
            // ColorOS-style envelope adopted by several players, including newer Salt builds.
            "lyricInfo",
            "android.media.metadata.LYRIC_FILE",
            "lyric",
            "lyrics"
    };

    final String id;
    String title;
    String artist;
    /**
     * Resolved LRC text. Not final because {@link MediaSessionBridge} can fill it in
     * asynchronously after following a lyric file URI published by the player.
     */
    String lrc;
    /** Metadata field that supplied the lyrics, kept for the source diagnostics. */
    String lyricSource = "";
    final Bitmap cover;
    /** Queue neighbours published by the player; may be null when no queue is exposed. */
    final Bitmap previousCover, nextCover;
    final String previousTitle, nextTitle;
    /**
     * Ordered queue artwork around the active track for the carousel strip: index 0 is the
     * nearest neighbour, higher indices continue deeper into the queue. Empty when the player
     * does not expose a queue. {@link #previousCover}/{@link #nextCover} mirror element 0.
     */
    final List<Bitmap> previousCovers, nextCovers;
    final List<String> previousTitles, nextTitles;
    /** Publishing package, empty for the local demo clock. */
    final String sourcePackage;
    /** Human-readable player name, empty when it could not be resolved. */
    final String sourceLabel;
    final long duration, position, updated;
    final float speed;
    final boolean playing;
    private final boolean loopingFixture;

    MediaFrame(MediaMetadata metadata, PlaybackState state) {
        this(metadata, state, null, "", "");
    }

    MediaFrame(MediaMetadata metadata, PlaybackState state, Bitmap coverOverride,
            String sourcePackage, String sourceLabel) {
        this(metadata, state, coverOverride, sourcePackage, sourceLabel,
                Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), Collections.emptyList(), false);
    }

    MediaFrame(MediaMetadata metadata, PlaybackState state, Bitmap coverOverride,
            String sourcePackage, String sourceLabel, Bitmap previousArt, String previousTitle,
            Bitmap nextArt, String nextTitle) {
        this(metadata, state, coverOverride, sourcePackage, sourceLabel,
                one(previousArt), one(previousTitle), one(nextArt), one(nextTitle), false);
    }

    /**
     * Full carousel form. The four lists carry the queue in depth order (index 0 nearest). The
     * singleton fields are derived from element 0 so every existing caller keeps working. A static
     * factory (rather than a constructor) avoids an overload clash with the singleton form when a
     * caller passes {@code null} artwork.
     */
    static MediaFrame fromQueue(MediaMetadata metadata, PlaybackState state, Bitmap coverOverride,
            String sourcePackage, String sourceLabel, List<Bitmap> previousArt,
            List<String> previousTitles, List<Bitmap> nextArt, List<String> nextTitles) {
        return new MediaFrame(metadata, state, coverOverride, sourcePackage, sourceLabel,
                previousArt, previousTitles, nextArt, nextTitles, true);
    }

    private MediaFrame(MediaMetadata metadata, PlaybackState state, Bitmap coverOverride,
            String sourcePackage, String sourceLabel, List<Bitmap> previousArt,
            List<String> previousTitles, List<Bitmap> nextArt, List<String> nextTitles,
            boolean carousel) {
        id = string(metadata, MediaMetadata.METADATA_KEY_MEDIA_ID);
        title = first(metadata, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        artist = artist(metadata);
        LyricResult resolved = resolveLyric(metadata);
        lrc = resolved.text;
        lyricSource = resolved.field;
        Bitmap published = artwork(metadata);
        cover = coverOverride != null ? coverOverride : published;
        this.previousCovers = cleaned(previousArt);
        this.nextCovers = cleaned(nextArt);
        this.previousTitles = trimmed(previousTitles, previousCovers.size());
        this.nextTitles = trimmed(nextTitles, nextCovers.size());
        previousCover = previousCovers.isEmpty() ? null : previousCovers.get(0);
        nextCover = nextCovers.isEmpty() ? null : nextCovers.get(0);
        this.previousTitle = this.previousTitles.isEmpty() ? null : this.previousTitles.get(0);
        this.nextTitle = this.nextTitles.isEmpty() ? null : this.nextTitles.get(0);
        this.sourcePackage = sourcePackage == null ? "" : sourcePackage;
        this.sourceLabel = sourceLabel == null ? "" : sourceLabel;
        duration = metadata == null ? 0 : Math.max(0, metadata.getLong(MediaMetadata.METADATA_KEY_DURATION));
        position = state == null ? 0 : Math.max(0, state.getPosition());
        updated = state == null ? 0 : state.getLastPositionUpdateTime();
        speed = state == null || !Float.isFinite(state.getPlaybackSpeed()) ? 0 : state.getPlaybackSpeed();
        playing = state != null && state.getState() == PlaybackState.STATE_PLAYING;
        loopingFixture = id.startsWith("local-test-");
    }

    /** Fills lyrics discovered asynchronously (a lyric file URI that had to be opened). */
    void overrideLyrics(String text, String source) {
        lrc = text == null ? "" : text;
        lyricSource = source == null ? "" : source;
    }

    /**
     * Restores the real track title/artist when a player (Salt Player) publishes the current
     * lyric line in {@code TITLE} and the true "artist - song" pair in its display caption.
     */
    void overrideIdentity(String realTitle, String realArtist) {
        if (realTitle != null && !realTitle.trim().isEmpty()) title = realTitle.trim();
        if (realArtist != null && !realArtist.trim().isEmpty()) artist = realArtist.trim();
    }

    private static <T> List<T> one(T value) {
        if (value == null) return Collections.emptyList();
        return Collections.singletonList(value);
    }

    private static List<Bitmap> cleaned(List<Bitmap> source) {
        if (source == null || source.isEmpty()) return Collections.emptyList();
        List<Bitmap> result = new ArrayList<>(source.size());
        for (Bitmap bitmap : source) {
            if (bitmap != null && !bitmap.isRecycled()) result.add(bitmap);
            if (result.size() == 3) break;
        }
        return result.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(result);
    }

    private static List<String> trimmed(List<String> source, int size) {
        if (source == null || source.isEmpty() || size == 0) return Collections.emptyList();
        List<String> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String value = i < source.size() ? source.get(i) : null;
            result.add(value == null ? "" : value);
        }
        return Collections.unmodifiableList(result);
    }

    long positionAt(long realtime) {
        long value = position;
        if (playing && updated > 0) value += (long) (Math.max(0, realtime - updated) * speed);
        // The local test player intentionally loops its 30-second fixtures.
        return duration > 0 ? (loopingFixture ? Math.floorMod(value, duration)
                : Math.max(0, Math.min(value, duration))) : Math.max(0, value);
    }

    /** Player name for the status line; falls back to the package when no label was resolved. */
    String sourceName() {
        return sourceLabel.isEmpty() ? sourcePackage : sourceLabel;
    }

    private static Bitmap artwork(MediaMetadata metadata) {
        if (metadata == null) return null;
        for (String key : new String[] {MediaMetadata.METADATA_KEY_ALBUM_ART,
                MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            Bitmap value = metadata.getBitmap(key);
            if (value != null && !value.isRecycled()) return value;
        }
        return null;
    }

    private static String artist(MediaMetadata metadata) {
        String value = string(metadata, MediaMetadata.METADATA_KEY_ARTIST);
        if (!value.isEmpty()) return value;
        value = string(metadata, MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (!value.isEmpty()) return value;
        return string(metadata, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
    }

    /**
     * Outcome of the lyric search. A player may publish the text itself, a JSON {@code lyricInfo}
     * payload, or a pointer to an LRC file; the pointer is returned separately so the session
     * bridge can open it off the main thread.
     */
    static final class LyricResult {
        final String text, field, uri;
        LyricResult(String text, String field, String uri) {
            this.text = text == null ? "" : text;
            this.field = field == null ? "" : field;
            this.uri = uri == null ? "" : uri;
        }
    }

    private static final java.util.regex.Pattern LRC_STAMP = java.util.regex.Pattern.compile(
            "\\[\\d{1,4}:[0-5]\\d[.:]\\d{1,3}\\]|<\\d{1,4}:[0-5]\\d[.:]\\d{1,3}>");

    /**
     * Finds lyrics without depending on one vendor's key spelling. Known lyric keys are trusted
     * verbatim; for any other field only a real LRC time tag or a {@code lyricInfo} payload is
     * accepted, so a title or an artwork URI can never be mistaken for a lyric line.
     */
    static LyricResult resolveLyric(MediaMetadata metadata) {
        if (metadata == null) return new LyricResult("", "", "");
        Set<String> keys = new LinkedHashSet<>();
        for (String known : LYRIC_KEYS) keys.add(known);
        try {
            Set<String> published = metadata.keySet();
            if (published != null) keys.addAll(published);
        } catch (RuntimeException ignored) {
            // A few car players refuse key enumeration; the known-key path still works.
        }
        String pointer = "", pointerField = "";
        for (String key : keys) {
            if (key == null) continue;
            String value = string(metadata, key);
            if (value.isEmpty()) continue;
            boolean known = knownLyricKey(key);
            String trimmed = value.trim();
            if (trimmed.startsWith("{")) {
                String fromJson = lyricInfoText(trimmed);
                if (!fromJson.isEmpty()) return new LyricResult(fromJson, key + ".lyricInfo", "");
                continue;
            }
            String candidate = lyricPointer(trimmed);
            if (!candidate.isEmpty()
                    && (known || mentionsLyric(key) || endsWithLrc(candidate))) {
                if (pointer.isEmpty()) { pointer = candidate; pointerField = key; }
                continue;
            }
            if (known) return new LyricResult(value, key, "");
            if (LRC_STAMP.matcher(value).find()) return new LyricResult(value, key, "");
        }
        return new LyricResult("", pointerField, pointer);
    }

    /** Last-resort lyric carrier: some players publish it in session/state extras. */
    static String lyricFromExtras(Bundle... bundles) {
        if (bundles == null) return "";
        for (Bundle bundle : bundles) {
            if (bundle == null) continue;
            Set<String> keys;
            try { keys = bundle.keySet(); }
            catch (RuntimeException unavailable) { continue; }
            for (String key : keys) {
                if (key == null || !mentionsLyric(key)) continue;
                Object raw;
                try { raw = bundle.get(key); }
                catch (RuntimeException unavailable) { continue; }
                if (!(raw instanceof CharSequence)) continue;
                String value = raw.toString().trim();
                if (value.isEmpty()) continue;
                if (value.startsWith("{")) {
                    String fromJson = lyricInfoText(value);
                    if (!fromJson.isEmpty()) return fromJson;
                } else if (!lyricPointer(value).isEmpty()) {
                    continue; // A pointer is resolved by the session bridge's file path.
                } else {
                    return value;
                }
            }
        }
        return "";
    }

    private static boolean knownLyricKey(String key) {
        for (String candidate : LYRIC_KEYS) {
            if (candidate.equals(key)) return true;
        }
        return false;
    }

    private static boolean mentionsLyric(String key) {
        String lower = key.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("lyric") || lower.contains("lrc");
    }

    private static boolean endsWithLrc(String value) {
        return value.toLowerCase(java.util.Locale.ROOT).endsWith(".lrc");
    }

    /** Normalises a lyric file reference into a content/file URI the resolver can open. */
    private static String lyricPointer(String value) {
        String lower = value.toLowerCase(java.util.Locale.ROOT);
        if (value.startsWith("content://") || value.startsWith("file://")) {
            return lower.contains("lyric") || lower.contains("lrc") || endsWithLrc(lower)
                    ? value : "";
        }
        if (value.startsWith("/") && endsWithLrc(lower)) return "file://" + value;
        return "";
    }

    /** Reads the line-timed lane out of the common ColorOS-style lyricInfo JSON envelope. */
    private static String lyricInfoText(String raw) {
        try {
            JSONObject info = new JSONObject(raw);
            for (String field : new String[] {"lyric", "lrc", "rawLyric", "lyrics"}) {
                String text = info.optString(field, "");
                if (!text.trim().isEmpty()) return text;
            }
        } catch (Exception malformed) {
            // A JSON-looking title is simply a title; never surface the raw envelope.
        }
        return "";
    }

    private static String first(MediaMetadata metadata, String preferred, String fallback) {
        String value = string(metadata, preferred);
        return value.isEmpty() ? string(metadata, fallback) : value;
    }

    private static String string(MediaMetadata metadata, String key) {
        String value = metadata == null ? null : metadata.getString(key);
        return value == null ? "" : value.substring(0, Math.min(value.length(), 8192));
    }
}
