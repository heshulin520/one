package dev.instrument.embracestudy;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Theme coordinates, not GPS coordinates or a verified OEM safety rectangle.
 *
 * <p>0.6.53 shrinks the panel again: 640x70 read over one of the factory cluster's own readouts on
 * the car, so the width drops to 560. The height follows the legacy 820x90 content grid at the same
 * ratio (90 x 560/820 = 61.5 -> 62), which keeps every inner block — turn text, divider, light
 * badge — inside the panel without any letterboxing.</p>
 */
final class NavigationCardPlacement {
    static final int WIDTH = 560, HEIGHT = 62, MAX_X = 1920 - WIDTH, MAX_Y = 720 - HEIGHT;
    /**
     * v5: the 2026-12-14 driver report said the card sits on top of the car's gear readout
     * (the P/R/N/D row at the very top of the cluster). y=55 put the panel right under that row.
     * A new key is used on purpose so the car's already-saved v4 y=55 cannot override the lowered
     * default; the old v4 value is abandoned rather than migrated.
     */
    static final String PREFERENCES = "navigation_card_position_v5";
    /**
     * x keeps the driver's tuned centre (978 -> 698 for the 560-wide panel). y moves down from 55
     * to 250: the frosted card is designed to float over the blurred cover artwork, so it now sits
     * at the top of the centre stage (0.6.79 lifted the stage to 172..492), clear of the factory
     * gear row and still above the playback bar (y=540) and the bottom traffic capsule (631..710).
     */
    static final NavigationCardPlacement DEFAULT = new NavigationCardPlacement(698, 250);
    final int x, y;

    NavigationCardPlacement(int x, int y) {
        this.x = Math.max(0, Math.min(MAX_X, x));
        this.y = Math.max(0, Math.min(MAX_Y, y));
    }

    NavigationCardPlacement move(int dx, int dy) {
        return new NavigationCardPlacement((int) Math.max(0, Math.min(MAX_X, (long) x + dx)),
                (int) Math.max(0, Math.min(MAX_Y, (long) y + dy)));
    }

    static NavigationCardPlacement load(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE);
        try {
            return new NavigationCardPlacement(preferences.getInt("x", DEFAULT.x),
                    preferences.getInt("y", DEFAULT.y));
        } catch (ClassCastException invalid) { return DEFAULT; }
    }

    void save(Context context) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                .putInt("x", x).putInt("y", y).apply();
    }
}
