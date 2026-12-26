package dev.instrument.embracestudy;

/** Window coordinates are physical pixels, independent of the head unit's dp density. */
final class ProjectionPlacement {
    final int displayWidth, displayHeight, viewportHeight, width, height, x, y;
    final boolean referenceOrigin;

    private ProjectionPlacement(int dw, int dh, int vh, int x, int y) {
        this(dw, dh, vh, Math.min(600, dw * 3 / 5), Math.min(140, vh * 2 / 5), x, y);
    }

    private ProjectionPlacement(int dw, int dh, int vh, int w, int h, int x, int y) {
        this(dw, dh, vh, w, h, x, y, false);
    }
    private ProjectionPlacement(int dw, int dh, int vh, int w, int h, int x, int y, boolean referenceOrigin) {
        if (dw <= 0 || dh <= 0) throw new IllegalArgumentException("Invalid display size");
        displayWidth = dw;
        displayHeight = dh;
        viewportHeight = Math.max(1, Math.min(vh, dh));
        width = Math.max(1, Math.min(w, dw));
        height = Math.max(1, Math.min(h, viewportHeight));
        this.x = Math.max(0, Math.min(x, dw - width));
        this.y = Math.max(0, Math.min(y, viewportHeight - height));
        this.referenceOrigin = referenceOrigin;
    }

    static ProjectionPlacement top(int width, int height) {
        return new ProjectionPlacement(width, height, height, (width - Math.min(600, width * 3 / 5)) / 2, 40);
    }

    ProjectionPlacement move(int dx, int dy) {
        return new ProjectionPlacement(displayWidth, displayHeight, viewportHeight, width, height,
                (int) Math.max(0, Math.min((long) x + dx, displayWidth)),
                (int) Math.max(0, Math.min((long) y + dy, viewportHeight)), referenceOrigin);
    }

    ProjectionPlacement centered(boolean upper720) {
        int vh = upper720 ? Math.min(720, displayHeight) : displayHeight;
        return new ProjectionPlacement(displayWidth, displayHeight, vh, width, height,
                (displayWidth - width) / 2, (vh - Math.min(height, vh)) / 2, referenceOrigin);
    }

    static ProjectionPlacement theme(int dw, int dh, boolean large) {
        if (dw <= 0 || dh <= 0) throw new IllegalArgumentException("Invalid display size");
        int vh = Math.min(720, dh);
        int w = Math.min(large ? 1440 : 960, Math.min(dw, vh * 8 / 3));
        int h = Math.max(1, w * 3 / 8);
        return new ProjectionPlacement(dw, dh, vh, w, h, (dw - w) / 2, (vh - h) / 2);
    }

    ProjectionPlacement atTop() {
        return new ProjectionPlacement(displayWidth, displayHeight, viewportHeight, width, height,
                referenceOrigin ? 0 : (displayWidth - width) / 2, referenceOrigin ? 0 : 40, referenceOrigin);
    }

    /**
     * The only full-theme geometry a user has ever reported as physically visible on the dashboard
     * (session 0.6.10, {@code user_reports_theme_visible_only}): full 1920x720 canvas, anchored at
     * x=0, offset y=40, and deliberately <em>not</em> inset to 78%. Later builds switched to
     * {@code inset_fit_78} with y=0 and every run after that reported {@code measured=0x0} plus
     * {@code submitted_not_visually_verified}.
     */
    static ProjectionPlacement dashboardVerified(int dw, int dh) {
        if (dw <= 0 || dh <= 0) throw new IllegalArgumentException("Invalid display size");
        int h = Math.min(720, dh);
        int w = Math.max(1, (int) Math.min(1920L, Math.min((long) dw, h * 8L / 3)));
        return new ProjectionPlacement(dw, dh, dh, w, Math.max(1, w * 3 / 8), 0, 40, true);
    }

    /**
     * Whole-display geometry for an opaque backdrop.
     *
     * <p>An opaque fill is only truthful if it covers every pixel the driver can see: the previous
     * y=40 offset left a 40px strip of the manufacturer's own cluster above the clock, which is
     * exactly what the 2026-12-14 rear-cover photo shows. The window therefore starts at 0,0 and
     * spans the full display; the theme itself keeps its 8:3 design canvas via {@code StudyView},
     * so a wider panel gets black margins instead of a stretched gauge.
     */
    static ProjectionPlacement fill(int dw, int dh) {
        if (dw <= 0 || dh <= 0) throw new IllegalArgumentException("Invalid display size");
        return new ProjectionPlacement(dw, dh, dh, dw, dh, 0, 0);
    }

    static ProjectionPlacement referenceTheme(int dw, int dh) {
        if (dw <= 0 || dh <= 0) throw new IllegalArgumentException("Invalid display size");
        int h = Math.min(720, dh);
        int w = Math.max(1, (int) Math.min(1920L, Math.min((long) dw, h * 8L / 3)));
        return new ProjectionPlacement(dw, dh, dh, w, Math.max(1, w * 3 / 8), 0, 0, true);
    }
}
