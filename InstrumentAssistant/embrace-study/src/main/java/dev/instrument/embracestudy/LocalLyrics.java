package dev.instrument.embracestudy;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaMetadata;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Lyrics for local players that keep the text in the audio file instead of the media session.
 *
 * <p>Salt Player (椒盐音乐) publishes only the current line through {@code METADATA_KEY_TITLE}
 * when its car-lyrics option is on; its full LRC lives in the audio tag (FLAC {@code LYRICS},
 * MP3 {@code USLT}/{@code TXXX}, MP4 {@code ©lyr}) or in a same-named {@code .lrc}. The bridge
 * uses the stable subtitle fields to recover the real artist/title, finds the matching local
 * audio row in MediaStore, and reads that tag read-only. Nothing here touches playback.</p>
 */
final class LocalLyrics {
    private LocalLyrics() {}

    static final int REQUEST_STORAGE = 0x51A7;
    private static final int MAX_TAG_BYTES = 8 * 1024 * 1024;
    private static final int MAX_SIDECAR_BYTES = 512 * 1024;
    private static final String[] LYRIC_TAGS = {
            "LYRICS", "LYRIC", "UNSYNCEDLYRICS", "SYNCEDLYRICS", "SYNCDLYRICS", "LRC"
    };
    private static final Pattern LRC_STAMP = Pattern.compile(
            "\\[\\d{1,4}:[0-5]\\d[.:]\\d{1,3}\\]|<\\d{1,4}:[0-5]\\d[.:]\\d{1,3}>");

    /** Stable identity for the current track plus the (title, artist) pairs to match it by. */
    static final class Identity {
        final String key;
        final List<String[]> candidates;
        /** Real song title/artist recovered from the paired "artist - song" caption, or "". */
        final String title, artist;
        final boolean paired;

        Identity(String key, List<String[]> candidates) {
            this(key, candidates, "", "", false);
        }

        Identity(String key, List<String[]> candidates, String title, String artist, boolean paired) {
            this.key = key == null ? "" : key;
            this.candidates = candidates;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
            this.paired = paired;
        }
    }

    /**
     * Derives the real song identity from a Salt-style metadata bundle. Car-lyrics builds replace
     * {@code TITLE} with the current lyric line, so the paired display subtitle ("artist - song")
     * is preferred; ordinary metadata (artist + title) still works unchanged.
     */
    static Identity identity(MediaMetadata metadata) {
        Map<String, String[]> pairs = new LinkedHashMap<>();
        if (metadata == null) return new Identity("", new ArrayList<>());
        String title = get(metadata, MediaMetadata.METADATA_KEY_TITLE);
        String artist = get(metadata, MediaMetadata.METADATA_KEY_ARTIST);
        String albumArtist = get(metadata, MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        String album = get(metadata, MediaMetadata.METADATA_KEY_ALBUM);
        String displayTitle = get(metadata, "android.media.metadata.DISPLAY_TITLE");
        String subtitle = get(metadata, "android.media.metadata.DISPLAY_SUBTITLE");
        String description = get(metadata, "android.media.metadata.DISPLAY_DESCRIPTION");
        String splitArtist = "", splitTitle = "";
        for (String source : new String[] {subtitle, artist, albumArtist, description}) {
            String[] split = splitPair(source);
            if (split == null) continue;
            add(pairs, split[1], split[0]);
            if (splitTitle.isEmpty()) {
                splitArtist = split[0];
                splitTitle = split[1];
            }
        }
        String baseArtist = !splitArtist.isEmpty() ? splitArtist : artist;
        boolean pairedSubtitle = splitPair(subtitle) != null;
        if (!splitTitle.isEmpty()) add(pairs, splitTitle, baseArtist);
        if (!pairedSubtitle) {
            // Only trust TITLE when the player is not replacing it with the current lyric line.
            add(pairs, title, baseArtist);
            add(pairs, displayTitle, artist.isEmpty() ? baseArtist : artist);
            if (!description.isEmpty() && splitPair(description) == null) {
                add(pairs, description, baseArtist);
            }
        }
        if (!album.isEmpty()) add(pairs, album, baseArtist);
        // Album as title and album/artist as performer covers compilations whose title differs.
        if (!album.isEmpty() && !artist.isEmpty() && !artist.equals(baseArtist)) add(pairs, album, artist);

        String key;
        if (subtitle != null && splitPair(subtitle) != null) {
            key = "sub|" + norm(subtitle) + "|" + norm(album);
        } else if (subtitle != null && splitPair(artist) != null) {
            key = "car|" + norm(subtitle) + "|" + norm(album);
        } else {
            key = "meta|" + norm(artist.isEmpty() ? baseArtist : artist) + "|" + norm(title)
                    + "|" + norm(album);
        }
        return new Identity(key, new ArrayList<>(pairs.values()), splitTitle, splitArtist,
                !splitTitle.isEmpty());
    }

    private static void add(Map<String, String[]> pairs, String title, String artist) {
        String t = clean(title), a = clean(artist);
        if (t.isEmpty()) return;
        String nt = norm(t), na = norm(a);
        if (nt.isEmpty()) return;
        String key = nt + "|" + na;
        if (!pairs.containsKey(key)) pairs.put(key, new String[] {t, a});
    }

    private static String get(MediaMetadata metadata, String key) {
        try {
            String value = metadata.getString(key);
            return value == null ? "" : value.trim();
        } catch (RuntimeException unavailable) {
            return "";
        }
    }

    /** Splits "artist - song" (also en/em dash) without breaking names that have no separator. */
    static String[] splitPair(String value) {
        String text = clean(value);
        if (text.isEmpty()) return null;
        int at = -1, sepLength = 0;
        for (String sep : new String[] {" - ", " – ", " — ", "－"}) {
            int found = text.indexOf(sep);
            if (found > 0 && found + sep.length() < text.length()) {
                at = found;
                sepLength = sep.length();
                break;
            }
        }
        if (at <= 0) return null;
        String left = text.substring(0, at).trim();
        String right = text.substring(at + sepLength).trim();
        if (left.isEmpty() || right.isEmpty()) return null;
        return new String[] {left, right};
    }

    private static String clean(String value) {
        return value == null ? "" : value.replace('\u0000', ' ').trim();
    }

    static String norm(String value) {
        if (value == null) return "";
        String lower = value.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (Character.isLetterOrDigit(c)) out.append(c);
        }
        return out.toString();
    }

    /** Removes bracketed suffixes such as "（国语版）" / "(Live)" for a secondary match. */
    static String simplify(String value) {
        if (value == null) return "";
        return value.replaceAll("[（(\\[【].*?[)）\\]】]", " ").trim();
    }

    /**
     * Score of a MediaStore row against the identity candidates. Title dominates; artist adds
     * weight or vetoes a same-title song by another performer. Returns 0 for no usable match.
     */
    static int score(String rowTitle, String rowArtist, List<String[]> candidates) {
        if (candidates == null || candidates.isEmpty()) return 0;
        String rt = norm(rowTitle), ra = norm(rowArtist);
        if (rt.isEmpty()) return 0;
        String rs = norm(simplify(rowTitle));
        int best = 0;
        for (String[] candidate : candidates) {
            if (candidate == null || candidate.length < 2) continue;
            String ct = norm(candidate[0]), ca = norm(candidate[1]);
            if (ct.isEmpty()) continue;
            String cs = norm(simplify(candidate[0]));
            int titleScore = 0;
            if (rt.equals(ct)) titleScore = 100;
            else if (!rs.isEmpty() && !cs.isEmpty() && rs.equals(cs)) titleScore = 85;
            else if (ct.length() >= 2 && (rt.contains(ct) || ct.contains(rt))) titleScore = 60;
            else if (!rs.isEmpty() && !cs.isEmpty() && cs.length() >= 2
                    && (rs.contains(cs) || cs.contains(rs))) titleScore = 50;
            if (titleScore == 0) continue;
            int artistScore = 0;
            if (!ca.isEmpty() && !ra.isEmpty()) {
                if (ra.equals(ca)) artistScore = 30;
                else if (ra.contains(ca) || ca.contains(ra)) artistScore = 15;
                // A same-title song by a different performer must fall below the accept threshold.
                else artistScore = -45;
            }
            int total = titleScore + artistScore;
            if (total > best) best = total;
        }
        return best;
    }

    /** Checks read access to the shared audio collection used for local-tag lookup. */
    static boolean hasStorageAccess(Context context) {
        if (context == null) return false;
        try {
            return context.checkSelfPermission(storagePermission()) == PackageManager.PERMISSION_GRANTED;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    static void requestStorageAccess(Activity activity) {
        if (activity == null || hasStorageAccess(activity)) return;
        try {
            activity.requestPermissions(new String[] {storagePermission()}, REQUEST_STORAGE);
        } catch (RuntimeException unavailable) {
            // The activity can refuse while backgrounded; the user can retry from the button.
        }
    }

    private static String storagePermission() {
        return Build.VERSION.SDK_INT >= 33
                ? "android.permission.READ_MEDIA_AUDIO"
                : "android.permission.READ_EXTERNAL_STORAGE";
    }

    /**
     * Finds the local audio matching the session metadata and returns its embedded/sidecar
     * lyrics, or empty when nothing matched. Safe to call off the main thread.
     */
    static String lookup(Context context, MediaMetadata metadata) {
        if (context == null || metadata == null || !hasStorageAccess(context)) return "";
        Identity identity = identity(metadata);
        if (identity.candidates.isEmpty()) return "";
        Cursor cursor = null;
        try {
            Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] projection = {
                    MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                    MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DATA
            };
            cursor = context.getContentResolver().query(uri, projection, null, null, null);
            if (cursor == null) return "";
            int idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID);
            int titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA);
            if (idCol < 0 || titleCol < 0) return "";
            int bestScore = 0;
            long bestId = -1;
            String bestData = "";
            while (cursor.moveToNext()) {
                String rowTitle = cursor.getString(titleCol);
                String rowArtist = artistCol < 0 ? "" : cursor.getString(artistCol);
                int score = score(rowTitle, rowArtist, identity.candidates);
                if (score > bestScore) {
                    bestScore = score;
                    bestId = cursor.getLong(idCol);
                    bestData = dataCol < 0 ? "" : cursor.getString(dataCol);
                }
            }
            if (bestScore < 70 || bestId < 0) return "";
            Uri audio = Uri.withAppendedPath(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    String.valueOf(bestId));
            String sidecar = readSidecar(bestData);
            if (!sidecar.isEmpty()) return sidecar;
            return readEmbedded(context, audio);
        } catch (RuntimeException unavailable) {
            return "";
        } finally {
            if (cursor != null) {
                try { cursor.close(); } catch (RuntimeException ignored) { }
            }
        }
    }

    /** Parses an LRC sidecar next to the audio file, if one exists. */
    static String readSidecar(String audioPath) {
        if (audioPath == null || audioPath.isEmpty()) return "";
        int dot = audioPath.lastIndexOf('.');
        int slash = Math.max(audioPath.lastIndexOf('/'), audioPath.lastIndexOf('\\'));
        if (dot <= slash) return "";
        String base = audioPath.substring(0, dot);
        for (String ext : new String[] {".lrc", ".LRC"}) {
            try {
                File file = new File(base + ext);
                if (!file.isFile() || file.length() <= 0 || file.length() > MAX_SIDECAR_BYTES) continue;
                byte[] bytes = readAll(new FileInputStream(file), MAX_SIDECAR_BYTES);
                String text = decodeLrcBytes(bytes);
                if (!text.isEmpty()) return text;
            } catch (IOException | RuntimeException unreadable) {
                // Try the other case or fall through to the embedded tag.
            }
        }
        return "";
    }

    /** Opens a MediaStore audio URI and reads only its leading metadata area. */
    private static String readEmbedded(Context context, Uri audio) {
        ParcelFileDescriptor fd = null;
        FileInputStream in = null;
        try {
            fd = context.getContentResolver().openFileDescriptor(audio, "r");
            if (fd == null) return "";
            in = new FileInputStream(fd.getFileDescriptor());
            byte[] data = readAll(in, MAX_TAG_BYTES);
            return extractLyrics(data);
        } catch (IOException | RuntimeException unavailable) {
            return "";
        } finally {
            if (in != null) try { in.close(); } catch (IOException ignored) { }
            if (fd != null) try { fd.close(); } catch (IOException ignored) { }
        }
    }

    private static byte[] readAll(InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        int remaining = max;
        while (remaining > 0) {
            int read = in.read(buffer, 0, Math.min(buffer.length, remaining));
            if (read < 0) break;
            out.write(buffer, 0, read);
            remaining -= read;
        }
        return out.toByteArray();
    }

    /** Decodes an LRC file: UTF-8 first, GBK fallback when replacement characters dominate. */
    static String decodeLrcBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "";
        int start = 0;
        if (bytes.length >= 3 && (bytes[0] & 0xff) == 0xEF && (bytes[1] & 0xff) == 0xBB
                && (bytes[2] & 0xff) == 0xBF) start = 3;
        String utf8 = new String(bytes, start, bytes.length - start, StandardCharsets.UTF_8);
        int broken = 0;
        for (int i = 0; i < utf8.length(); i++) if (utf8.charAt(i) == '\uFFFD') broken++;
        if (broken * 20 > utf8.length() && broken > 0) {
            try {
                String gbk = new String(bytes, Charset.forName("GBK"));
                int gbkBroken = 0;
                for (int i = 0; i < gbk.length(); i++) if (gbk.charAt(i) == '\uFFFD') gbkBroken++;
                if (gbkBroken <= broken) return stripNuls(gbk).trim();
            } catch (RuntimeException unsupported) {
                // Fall through to UTF-8.
            }
        }
        return stripNuls(utf8).trim();
    }

    static boolean hasLrcStamp(String text) {
        return text != null && !text.isEmpty() && LRC_STAMP.matcher(text).find();
    }

    /** Extracts embedded lyrics from a file head (FLAC, ID3v2-tagged audio, or MP4/M4A). */
    static String extractLyrics(byte[] data) {
        if (data == null || data.length < 4) return "";
        if (data[0] == 'f' && data[1] == 'L' && data[2] == 'a' && data[3] == 'C') {
            String text = flacLyrics(data);
            if (!text.isEmpty()) return text;
        }
        if (data[0] == 'I' && data[1] == 'D' && data[2] == '3') {
            String text = id3Lyrics(data);
            if (!text.isEmpty()) return text;
        }
        if (data.length > 12 && data[4] == 'f' && data[5] == 't' && data[6] == 'y' && data[7] == 'p') {
            return mp4Lyrics(data);
        }
        return "";
    }

    private static String flacLyrics(byte[] data) {
        int pos = 4;
        String fallback = "";
        while (pos + 4 <= data.length) {
            int header = data[pos] & 0xff;
            boolean last = (header & 0x80) != 0;
            int type = header & 0x7f;
            int size = ((data[pos + 1] & 0xff) << 16) | ((data[pos + 2] & 0xff) << 8)
                    | (data[pos + 3] & 0xff);
            pos += 4;
            if (pos + size > data.length) break;
            if (type == 4) {
                String text = vorbisComment(data, pos, size);
                if (hasLrcStamp(text)) return text;
                if (fallback.isEmpty() && !text.isEmpty()) fallback = text;
            }
            pos += size;
            if (last) break;
        }
        return fallback;
    }

    private static String vorbisComment(byte[] data, int start, int size) {
        int end = start + size;
        int p = start;
        if (p + 4 > end) return "";
        int vendorLength = le32(data, p);
        p += 4;
        if (vendorLength < 0 || p + vendorLength > end) return "";
        p += vendorLength;
        if (p + 4 > end) return "";
        int count = le32(data, p);
        p += 4;
        String fallback = "";
        for (int i = 0; i < count && p + 4 <= end; i++) {
            int length = le32(data, p);
            p += 4;
            if (length < 0 || p + length > end) break;
            String entry = new String(data, p, length, StandardCharsets.UTF_8);
            p += length;
            int eq = entry.indexOf('=');
            if (eq <= 0) continue;
            String key = entry.substring(0, eq).trim().toUpperCase(Locale.ROOT);
            if (!isLyricTag(key)) continue;
            String value = stripNuls(entry.substring(eq + 1)).trim();
            if (value.isEmpty()) continue;
            if (hasLrcStamp(value)) return value;
            if (fallback.isEmpty()) fallback = value;
        }
        return fallback;
    }

    private static boolean isLyricTag(String key) {
        for (String tag : LYRIC_TAGS) if (tag.equals(key)) return true;
        return key.contains("LYRIC");
    }

    private static String id3Lyrics(byte[] data) {
        if (data.length < 10) return "";
        int version = data[3] & 0xff;
        int flags = data[5] & 0xff;
        int size = syncSafe(data, 6, 4);
        if (size <= 0) return "";
        int pos = 10;
        int end = Math.min(data.length, 10 + size);
        if ((flags & 0x40) != 0 && (version == 3 || version == 4)) {
            if (pos + 4 > end) return "";
            int extended = version == 4 ? syncSafe(data, pos, 4) : be32(data, pos);
            if (extended > 0) pos += version == 4 ? extended : 4 + extended;
        }
        boolean v22 = version == 2;
        String fallback = "";
        while (pos < end) {
            if (v22) {
                if (pos + 6 > end) break;
                String id = new String(data, pos, 3, StandardCharsets.ISO_8859_1);
                if (id.charAt(0) == '\u0000') break;
                int frameSize = ((data[pos + 3] & 0xff) << 16) | ((data[pos + 4] & 0xff) << 8)
                        | (data[pos + 5] & 0xff);
                pos += 6;
                if (frameSize <= 0 || pos + frameSize > end) break;
                if ("ULT".equals(id)) {
                    String text = id3Text(data, pos, pos + frameSize, false);
                    if (hasLrcStamp(text)) return text;
                    if (fallback.isEmpty()) fallback = text;
                }
                pos += frameSize;
            } else {
                if (pos + 10 > end) break;
                String id = new String(data, pos, 4, StandardCharsets.ISO_8859_1);
                if (id.charAt(0) == '\u0000') break;
                int frameSize = version == 4 ? syncSafe(data, pos + 4, 4) : be32(data, pos + 4);
                pos += 10;
                if (frameSize <= 0) break;
                if (pos + frameSize > end) frameSize = end - pos;
                if ("USLT".equals(id)) {
                    String text = id3Text(data, pos, pos + frameSize, false);
                    if (hasLrcStamp(text)) return text;
                    if (fallback.isEmpty()) fallback = text;
                } else if ("TXXX".equals(id)) {
                    String text = id3Text(data, pos, pos + frameSize, true);
                    if (!text.isEmpty()) {
                        if (hasLrcStamp(text)) return text;
                        if (fallback.isEmpty()) fallback = text;
                    }
                }
                pos += frameSize;
            }
        }
        return fallback;
    }

    /**
     * Reads the text payload of an ID3 USLT/ULT (language + descriptor + text) or TXXX
     * (description + value) frame. Only TXXX frames whose description mentions lyrics qualify.
     */
    private static String id3Text(byte[] data, int start, int end, boolean userText) {
        if (start + 4 > end) return "";
        int encoding = data[start] & 0xff;
        int p = start + 1;
        if (!userText) p += 3; // language code
        if (p >= end) return "";
        boolean wide = encoding == 1 || encoding == 2;
        int descStart = p;
        if (wide) {
            while (p + 1 < end && !(data[p] == 0 && data[p + 1] == 0)) p += 2;
            p += 2;
        } else {
            while (p < end && data[p] != 0) p++;
            p += 1;
        }
        if (p > end) p = end;
        if (userText) {
            String description = decodeText(data, descStart, Math.max(0, p - descStart - (wide ? 2 : 1)), encoding);
            String upper = description.toUpperCase(Locale.ROOT);
            if (!upper.contains("LYRIC") && !upper.contains("LRC")) return "";
        }
        String text = decodeText(data, p, end - p, encoding);
        return stripNuls(text).trim();
    }

    private static String decodeText(byte[] data, int offset, int length, int encoding) {
        if (length <= 0 || offset < 0 || offset + length > data.length) return "";
        String text;
        try {
            if (encoding == 1) {
                if (length >= 2 && (data[offset] & 0xff) == 0xFE && (data[offset + 1] & 0xff) == 0xFF) {
                    text = new String(data, offset + 2, length - 2, StandardCharsets.UTF_16BE);
                } else if (length >= 2 && (data[offset] & 0xff) == 0xFF && (data[offset + 1] & 0xff) == 0xFE) {
                    text = new String(data, offset + 2, length - 2, StandardCharsets.UTF_16LE);
                } else {
                    text = new String(data, offset, length, StandardCharsets.UTF_16LE);
                }
            } else if (encoding == 2) {
                text = new String(data, offset, length, StandardCharsets.UTF_16BE);
            } else if (encoding == 3) {
                text = new String(data, offset, length, StandardCharsets.UTF_8);
            } else {
                boolean ascii = true;
                for (int i = offset; i < offset + length; i++) {
                    if ((data[i] & 0xff) >= 0x80) { ascii = false; break; }
                }
                text = ascii
                        ? new String(data, offset, length, StandardCharsets.ISO_8859_1)
                        : new String(data, offset, length, Charset.forName("GBK"));
            }
        } catch (RuntimeException unavailable) {
            text = new String(data, offset, length, StandardCharsets.UTF_8);
        }
        return text;
    }

    /** Pulls the ©lyr text out of an MP4/M4A ilst metadata atom. */
    private static String mp4Lyrics(byte[] data) {
        int lyricAtom = -1;
        for (int i = 4; i + 8 <= data.length; i++) {
            if ((data[i] & 0xff) != 0xA9 || data[i + 1] != 'l' || data[i + 2] != 'y'
                    || data[i + 3] != 'r') continue;
            int size = be32(data, i - 4);
            if (size < 16 || i - 4 + size > data.length) continue;
            lyricAtom = i - 4;
            break;
        }
        if (lyricAtom < 0) return "";
        int atomSize = be32(data, lyricAtom);
        int end = lyricAtom + atomSize;
        for (int p = lyricAtom + 8; p + 16 <= end; ) {
            int size = be32(data, p);
            if (size < 8 || p + size > end) break;
            if (data[p + 4] == 'd' && data[p + 5] == 'a' && data[p + 6] == 't'
                    && data[p + 7] == 'a') {
                int type = be32(data, p + 8);
                int textStart = p + 16;
                int length = p + size - textStart;
                if (length > 0) {
                    // MP4 data atom type 2 is UTF-16BE; type 1 (and most tags) is UTF-8.
                    String text = type == 2
                            ? new String(data, textStart, length, StandardCharsets.UTF_16BE)
                            : new String(data, textStart, length, StandardCharsets.UTF_8);
                    return stripNuls(text).trim();
                }
            }
            p += size;
        }
        return "";
    }

    private static int be32(byte[] data, int offset) {
        if (offset < 0 || offset + 4 > data.length) return -1;
        return ((data[offset] & 0xff) << 24) | ((data[offset + 1] & 0xff) << 16)
                | ((data[offset + 2] & 0xff) << 8) | (data[offset + 3] & 0xff);
    }

    private static int le32(byte[] data, int offset) {
        if (offset < 0 || offset + 4 > data.length) return -1;
        return (data[offset] & 0xff) | ((data[offset + 1] & 0xff) << 8)
                | ((data[offset + 2] & 0xff) << 16) | ((data[offset + 3] & 0xff) << 24);
    }

    private static int syncSafe(byte[] data, int offset, int length) {
        if (offset < 0 || offset + length > data.length) return -1;
        int value = 0;
        for (int i = 0; i < length; i++) value = (value << 7) | (data[offset + i] & 0x7f);
        return value;
    }

    private static String stripNuls(String value) {
        if (value == null) return "";
        int end = value.length();
        while (end > 0 && (value.charAt(end - 1) == '\u0000' || value.charAt(end - 1) == '\uFEFF')) end--;
        int start = 0;
        while (start < end && (value.charAt(start) == '\u0000' || value.charAt(start) == '\uFEFF')) start++;
        return value.substring(start, end);
    }
}
