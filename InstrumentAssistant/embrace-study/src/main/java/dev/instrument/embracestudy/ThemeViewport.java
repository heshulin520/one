package dev.instrument.embracestudy;

/** Content bounds inside the unchanged window; not a verified OEM safety rectangle. */
final class ThemeViewport {
    static final float FIT = .78f;
    final float x, y, width, height, scale;

    private ThemeViewport(float x, float y, float scale) {
        this.x = x; this.y = y; this.scale = scale;
        width = 1920 * scale;
        height = 720 * scale;
    }

    static ThemeViewport of(int width, int height, boolean fitted) {
        return of(width, height, fitted, 1f);
    }

    /**
     * Content-only inset. Unlike {@code fitted} this never shifts the content downward: the window
     * geometry stays at the vehicle-verified 1920x720/y=40 recipe, and only the drawn theme is
     * scaled toward the centre so the stock gauges on both sides remain visible. Used by the new
     * "centred / narrowed" content mode; the default mode passes {@code inset=1} and is unchanged.
     */
    static ThemeViewport of(int width, int height, boolean fitted, float inset) {
        float base = Math.max(0, Math.min(width / 1920f, height / 720f));
        float contentScale = Math.max(0.3f, Math.min(1f, inset));
        float scale = base * (fitted ? FIT : 1) * contentScale;
        // Preserve the legacy vertical centre for the default and fitted paths byte-for-byte;
        // only the new non-fitted narrowed mode recentres the (smaller) content vertically.
        float centreBase = (!fitted && contentScale < 1f) ? scale : base;
        return new ThemeViewport((width - 1920 * scale) / 2,
                (height - 720 * centreBase) / 2 + (fitted ? 720 * base * .15f : 0), scale);
    }
}
