package dev.instrument.embracestudy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Main-UI wallpaper chooser for the assistant. Purely local: a bundled CC-licensed photograph,
 * plus optional images the user picks from the device. Every picked image is downscaled and saved
 * to a private copy; nothing is uploaded, no network is used, and no third-party IP artwork is
 * bundled. This component never touches the physical instrument projection path.
 *
 * <p>The blur implementation is a Java port of car-launcher's WallpaperBlur (premultiplied box
 * blur, so transparent pixels cannot create coloured halos). Kept independent of Android views so
 * the ordering, persistence and downscale logic can be unit tested.</p>
 */
final class AssistantWallpaper {
    static final String PREFS = "assistant_wallpaper_v1";
    static final String KEY_INDEX = "index";
    static final String PRIVATE_FILE = "wallpaper_custom.jpg";
    static final int MAX_SIDE = 2560;
    static final int MAX_CUSTOM = 6;

    interface Source {
        /** Decodes the bundled licensed photograph, or returns null when unavailable. */
        Bitmap bundled();
        /** Reads the private custom-wallpaper file, or returns null when absent/unreadable. */
        Bitmap stored();
        /**
         * All built-in wallpapers in display order. Defaults to the single bundled image so
         * existing sources keep working; the activity overrides this to expose the full gallery.
         */
        default List<Bitmap> bundledGallery() {
            List<Bitmap> single = new ArrayList<>();
            Bitmap b = bundled();
            if (b != null) single.add(b);
            return single;
        }
    }

    static final class Entry {
        final String name;
        final boolean builtIn;
        final Bitmap bitmap;
        Entry(String name, boolean builtIn, Bitmap bitmap) {
            this.name = name; this.builtIn = builtIn; this.bitmap = bitmap;
        }
    }

    private final Context context;
    private final Source source;
    private final List<Entry> entries = new ArrayList<>();
    private int index;

    AssistantWallpaper(Context context, Source source) {
        this.context = context.getApplicationContext();
        this.source = source;
        reload();
    }

    /** Rebuilds the wallpaper list from the built-in gallery plus the private custom copy. */
    final void reload() {
        entries.clear();
        List<Bitmap> gallery = source.bundledGallery();
        if (gallery != null) {
            for (int i = 0; i < gallery.size(); i++) {
                Bitmap built = safe(gallery.get(i));
                if (built != null) {
                    entries.add(new Entry("内置壁纸 " + (i + 1) + "/" + gallery.size(), true, built));
                }
            }
        }
        Bitmap custom = safe(source.stored());
        if (custom != null) entries.add(new Entry("本地壁纸", false, custom));
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        index = clamp(prefs.getInt(KEY_INDEX, 0));
    }

    private int clamp(int value) {
        if (entries.isEmpty()) return 0;
        return ((value % entries.size()) + entries.size()) % entries.size();
    }

    boolean isEmpty() { return entries.isEmpty(); }
    int size() { return entries.size(); }
    int index() { return clamp(index); }
    Entry current() { return entries.isEmpty() ? null : entries.get(index()); }

    /** Moves to the next wallpaper with wrap-around; safe with zero/one entries. */
    Entry next() {
        if (entries.isEmpty()) return null;
        index = clamp(index + 1);
        persist();
        return entries.get(index);
    }

    Entry previous() {
        if (entries.isEmpty()) return null;
        index = clamp(index - 1);
        persist();
        return entries.get(index);
    }

    boolean select(int requested) {
        if (requested < 0 || requested >= entries.size()) return false;
        index = requested;
        persist();
        return true;
    }

    private void persist() {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_INDEX, index).apply();
    }

    /** Downscales a picked image to a private JPEG copy. Returns the decoded bounded bitmap. */
    Bitmap importPicked(Bitmap picked) throws IOException {
        if (picked == null || picked.isRecycled()) throw new IOException("图片无法解码");
        Bitmap bounded = downscale(picked, MAX_SIDE);
        File target = new File(context.getFilesDir(), PRIVATE_FILE);
        FileOutputStream out = new FileOutputStream(target);
        try {
            if (!bounded.compress(Bitmap.CompressFormat.JPEG, 88, out))
                throw new IOException("图片无法保存");
        } finally {
            out.close();
        }
        // Use the in-memory bitmap directly instead of decoding the file we just wrote: a failed
        // disk decode must never drop the wallpaper the user has just selected.
        entries.clear();
        List<Bitmap> gallery = source.bundledGallery();
        if (gallery != null) {
            for (int i = 0; i < gallery.size(); i++) {
                Bitmap built = safe(gallery.get(i));
                if (built != null) {
                    entries.add(new Entry("内置壁纸 " + (i + 1) + "/" + gallery.size(), true, built));
                }
            }
        }
        entries.add(new Entry("本地壁纸", false, bounded));
        index = entries.size() - 1; // select the freshly imported wallpaper
        persist();
        return bounded;
    }

    /** Removes the private copy and falls back to the bundled licensed wallpaper. */
    boolean restoreBundled() {
        File target = new File(context.getFilesDir(), PRIVATE_FILE);
        if (target.exists() && !target.delete()) return false;
        reload();
        index = 0;
        persist();
        return true;
    }

    static Bitmap downscale(Bitmap source, int maxSide) {
        int w = source.getWidth(), h = source.getHeight();
        if (w <= 0 || h <= 0) return source;
        float scale = Math.min(1f, (float) maxSide / Math.max(w, h));
        if (scale >= 1f) return source;
        return Bitmap.createScaledBitmap(source,
                Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
    }

    private static Bitmap safe(Bitmap bitmap) {
        return bitmap != null && !bitmap.isRecycled() ? bitmap : null;
    }

    /** Java port of WallpaperBlur.create: premultiplied box blur on a downsampled copy. */
    static Bitmap blur(Bitmap source) {
        if (source == null || source.isRecycled()) return null;
        final int maxEdge = 384;
        float scale = Math.min(1f, (float) maxEdge / Math.max(source.getWidth(), source.getHeight()));
        Bitmap small = Bitmap.createScaledBitmap(source,
                Math.max(1, Math.round(source.getWidth() * scale)),
                Math.max(1, Math.round(source.getHeight() * scale)), true);
        try {
            int w = small.getWidth(), h = small.getHeight();
            int[] pixels = new int[w * h];
            small.getPixels(pixels, 0, w, 0, 0, w, h);
            int[] blurred = blurArgb(pixels, w, h, 4, 3);
            return Bitmap.createBitmap(blurred, w, h, Bitmap.Config.ARGB_8888);
        } finally {
            if (small != source) small.recycle();
        }
    }

    static int[] blurArgb(int[] pixels, int width, int height, int radius, int passes) {
        if (width <= 0 || height <= 0 || (long) width * height != pixels.length)
            throw new IllegalArgumentException("bad dimensions");
        if (radius < 1 || radius > 32 || passes < 1 || passes > 4)
            throw new IllegalArgumentException("bad blur parameters");
        int[] input = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int color = pixels[i];
            int alpha = color >>> 24;
            input[i] = (alpha << 24)
                    | ((((color >>> 16) & 255) * alpha / 255) << 16)
                    | ((((color >>> 8) & 255) * alpha / 255) << 8)
                    | ((color & 255) * alpha / 255);
        }
        int[] output = new int[input.length];
        for (int pass = 0; pass < passes; pass++) {
            boxPass(input, output, width, height, radius, true);
            int[] swap = input; input = output; output = swap;
            boxPass(input, output, width, height, radius, false);
            swap = input; input = output; output = swap;
        }
        for (int i = 0; i < input.length; i++) {
            int color = input[i];
            int alpha = color >>> 24;
            input[i] = alpha == 0 ? 0
                    : (alpha << 24)
                    | (Math.min(255, ((color >>> 16) & 255) * 255 / alpha) << 16)
                    | (Math.min(255, ((color >>> 8) & 255) * 255 / alpha) << 8)
                    | Math.min(255, (color & 255) * 255 / alpha);
        }
        return input;
    }

    private static void boxPass(int[] input, int[] output, int width, int height,
                                int radius, boolean horizontal) {
        int length = horizontal ? width : height;
        int lines = horizontal ? height : width;
        int stride = horizontal ? 1 : width;
        int window = radius * 2 + 1;
        for (int line = 0; line < lines; line++) {
            int start = horizontal ? line * width : line;
            int alpha = 0, red = 0, green = 0, blue = 0;
            for (int position = -radius; position <= radius; position++) {
                int c = input[start + clamp(position, 0, length - 1) * stride];
                alpha += (c >>> 24);
                red += (c >>> 16) & 255;
                green += (c >>> 8) & 255;
                blue += c & 255;
            }
            for (int position = 0; position < length; position++) {
                output[start + position * stride] = (alpha / window << 24)
                        | (red / window << 16) | (green / window << 8) | (blue / window);
                int out = input[start + clamp(position - radius, 0, length - 1) * stride];
                int in = input[start + clamp(position + radius + 1, 0, length - 1) * stride];
                alpha += (in >>> 24) - (out >>> 24);
                red += ((in >>> 16) & 255) - ((out >>> 16) & 255);
                green += ((in >>> 8) & 255) - ((out >>> 8) & 255);
                blue += (in & 255) - (out & 255);
            }
        }
    }

    private static int clamp(int value, int lo, int hi) {
        return value < lo ? lo : value > hi ? hi : value;
    }

    String evidence() {
        Entry current = current();
        return "wallpaper: index=" + index() + "/" + size()
                + ", current=" + (current == null ? "none" : current.name)
                + ", private_copy=" + new File(context.getFilesDir(), PRIVATE_FILE).exists();
    }
}
