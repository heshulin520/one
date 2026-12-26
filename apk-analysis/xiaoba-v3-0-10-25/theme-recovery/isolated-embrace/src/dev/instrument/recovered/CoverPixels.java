package dev.instrument.recovered;

/** Original gk2.IlOl / View.IllI pixel operations, without the loader or media repository. */
public final class CoverPixels {
    private CoverPixels() {}

    public static int[] blurredBackground(int[] scaled64Pixels) {
        return blurredBackground(scaled64Pixels, 64, 64);
    }

    /**
     * Same box-blur + saturation pipeline at an arbitrary source resolution. Raising the source
     * resolution keeps the backdrop free of the visible 64x64 pixel grid when it is stretched to
     * the parked cluster. The blur radius scales with width so the perceived softness is unchanged.
     */
    public static int[] blurredBackground(int[] pixels, int width, int height) {
        if (pixels == null || width <= 0 || height <= 0 || pixels.length != width * height) {
            throw new IllegalArgumentException("Expected a width*height cover pixel array");
        }
        int[] result = pixels.clone();
        int[] scratch = new int[Math.max(width, height)];
        int radius = Math.max(2, width / 21); // 64 -> 3 (legacy), 256 -> 12
        for (int pass = 0; pass < 3; pass++) {
            for (int row = 0; row < height; row++) blurLine(row * width, 1, result, scratch, width, radius);
            for (int column = 0; column < width; column++) blurLine(column, width, result, scratch, height, radius);
        }
        for (int i = 0; i < result.length; i++) {
            int pixel = result[i];
            float red = (pixel >> 16) & 255;
            float green = (pixel >> 8) & 255;
            float blue = pixel & 255;
            float luminance = .114f * blue + .587f * green + .299f * red;
            result[i] = (pixel & 0xff000000)
                    | (channel((((red - luminance) * 1.25f) + luminance) / 255f) << 16)
                    | (channel((((green - luminance) * 1.25f) + luminance) / 255f) << 8)
                    | channel((((blue - luminance) * 1.25f) + luminance) / 255f);
        }
        return result;
    }

    private static int channel(float value) {
        return Math.max(0, Math.min(255, Math.round(value * 255f)));
    }

    private static void blurLine(int start, int stride, int[] pixels, int[] scratch, int length, int radius) {
        for (int i = 0; i < length; i++) scratch[i] = pixels[start + i * stride];
        long red = 0, green = 0, blue = 0;
        int window = radius * 2 + 1;
        for (int i = -radius; i <= radius; i++) {
            int pixel = scratch[Math.max(0, Math.min(length - 1, i))];
            red += (pixel >> 16) & 255;
            green += (pixel >> 8) & 255;
            blue = blue + (pixel & 255);
        }
        for (int i = 0; i < length; i++) {
            pixels[start + i * stride] = 0xff000000 | ((int) (red / window) << 16)
                    | ((int) (green / window) << 8) | (int) (blue / window);
            int removed = scratch[Math.max(0, i - radius)];
            int added = scratch[Math.min(length - 1, i + radius + 1)];
            red += ((added >> 16) & 255) - ((removed >> 16) & 255);
            green += ((added >> 8) & 255) - ((removed >> 8) & 255);
            blue += (added & 255) - (removed & 255);
        }
    }
}
