package dev.instrument.embracestudy;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.MediaStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Local-library look-ahead for players that publish no MediaSession queue (Salt Player /
 * 椒盐音乐): the right-hand "up next" covers are the real songs that follow the active track in
 * the device's own audio collection.
 *
 * <p>Nothing is invented: every card is a library row with its own embedded artwork, ordered by
 * the platform's usual audio sort key, wrapping at the end of the library like a looping player.
 * Tracks without artwork are skipped instead of borrowing the current or another song's cover;
 * the scan is bounded so a large artless collection cannot stall the background thread.</p>
 */
final class LocalLibrary {
    private LocalLibrary() {}

    /** Number of next-song cards the carousel draws on the right. */
    static final int LOOKAHEAD = 2;
    /** Upper bound of library rows inspected for artwork before giving up. */
    static final int MAX_SCAN = 24;
    private static final int MIN_SCORE = 70;
    private static final int ART_EDGE = 320;

    /** Real next-track artwork and title, both taken from MediaStore. */
    static final class Neighbour {
        final Bitmap art;
        final String title;

        Neighbour(Bitmap art, String title) {
            this.art = art;
            this.title = title == null ? "" : title;
        }
    }

    private static final class Row {
        final long id, albumId;
        final String title, artist;

        Row(long id, long albumId, String title, String artist) {
            this.id = id;
            this.albumId = albumId;
            this.title = title == null ? "" : title;
            this.artist = artist == null ? "" : artist;
        }
    }

    /**
     * Resolves up to {@code count} following tracks with real artwork. Safe to call off the
     * main thread; returns an empty list whenever the library or the current track cannot be
     * matched, so a caller never shows guessed artwork.
     */
    static List<Neighbour> lookahead(Context context, MediaMetadata metadata, int count) {
        if (context == null || metadata == null || count <= 0
                || !LocalLyrics.hasStorageAccess(context)) return Collections.emptyList();
        LocalLyrics.Identity identity = LocalLyrics.identity(metadata);
        if (identity.candidates.isEmpty()) return Collections.emptyList();
        List<Row> library = rows(context);
        if (library.size() < 2) return Collections.emptyList();
        int index = matchIndex(pairs(library), identity);
        if (index < 0) return Collections.emptyList();
        int[] order = nextIndices(library.size(), index, Math.min(MAX_SCAN, library.size() - 1));
        List<Neighbour> result = new ArrayList<>();
        for (int candidate : order) {
            Row row = library.get(candidate);
            Bitmap art = artwork(context, row);
            if (art == null || art.isRecycled()) continue;
            result.add(new Neighbour(art, row.title));
            if (result.size() >= count) break;
        }
        return result;
    }

    /** Best-matching library row index for the identity, or -1 when nothing scores high enough. */
    static int matchIndex(List<String[]> library, LocalLyrics.Identity identity) {
        if (library == null || identity == null || identity.candidates.isEmpty()) return -1;
        int best = 0, index = -1;
        for (int i = 0; i < library.size(); i++) {
            String[] row = library.get(i);
            if (row == null || row.length < 2) continue;
            int score = LocalLyrics.score(row[0], row[1], identity.candidates);
            if (score > best) {
                best = score;
                index = i;
            }
        }
        return best < MIN_SCORE ? -1 : index;
    }

    /**
     * Wrapped indices of the rows after {@code index}, excluding the current row itself. The
     * wrap matches a looping player: the last track's next is the first track.
     */
    static int[] nextIndices(int size, int index, int count) {
        if (size < 2 || index < 0 || index >= size || count <= 0) return new int[0];
        int limit = Math.min(count, size - 1);
        int[] out = new int[limit];
        for (int i = 0; i < limit; i++) out[i] = (index + 1 + i) % size;
        return out;
    }

    private static List<String[]> pairs(List<Row> library) {
        List<String[]> result = new ArrayList<>(library.size());
        for (Row row : library) result.add(new String[] {row.title, row.artist});
        return result;
    }

    private static List<Row> rows(Context context) {
        List<Row> rows = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = context.getContentResolver().query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[] {
                            MediaStore.Audio.Media._ID,
                            MediaStore.Audio.Media.TITLE,
                            MediaStore.Audio.Media.ARTIST,
                            MediaStore.Audio.Media.ALBUM_ID
                    },
                    MediaStore.Audio.Media.IS_MUSIC + " != 0",
                    null,
                    MediaStore.Audio.Media.DEFAULT_SORT_ORDER);
            if (cursor == null) return rows;
            int idCol = cursor.getColumnIndex(MediaStore.Audio.Media._ID);
            int titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID);
            if (idCol < 0 || titleCol < 0) return rows;
            while (cursor.moveToNext()) {
                String title = cursor.getString(titleCol);
                if (title == null || title.trim().isEmpty()) continue;
                rows.add(new Row(cursor.getLong(idCol),
                        albumCol < 0 ? -1 : cursor.getLong(albumCol),
                        title, artistCol < 0 ? "" : cursor.getString(artistCol)));
            }
        } catch (RuntimeException unavailable) {
            rows.clear();
        } finally {
            if (cursor != null) {
                try { cursor.close(); } catch (RuntimeException ignored) { }
            }
        }
        return rows;
    }

    private static Bitmap artwork(Context context, Row row) {
        Bitmap art = null;
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(context, audioUri(row.id));
            byte[] picture = retriever.getEmbeddedPicture();
            if (picture != null && picture.length > 0) art = scaled(picture);
        } catch (RuntimeException unreadable) {
            art = null;
        } finally {
            try { retriever.release(); } catch (RuntimeException | java.io.IOException ignored) { }
        }
        if (art == null && row.albumId > 0) art = albumArt(context, row.albumId);
        return art == null || art.isRecycled() ? null : art;
    }

    private static Uri audioUri(long id) {
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
    }

    /** Legacy album-art provider, the only artwork path for tag-less rows on older builds. */
    private static Bitmap albumArt(Context context, long albumId) {
        Uri uri = ContentUris.withAppendedId(
                Uri.parse("content://media/external/audio/albumart"), albumId);
        try (java.io.InputStream stream = context.getContentResolver().openInputStream(uri)) {
            if (stream == null) return null;
            return BitmapFactory.decodeStream(stream);
        } catch (RuntimeException | java.io.IOException unavailable) {
            return null;
        }
    }

    private static Bitmap scaled(byte[] encoded) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(encoded, 0, encoded.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= ART_EDGE
                || bounds.outHeight / (sample * 2) >= ART_EDGE) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return BitmapFactory.decodeByteArray(encoded, 0, encoded.length, options);
    }
}
