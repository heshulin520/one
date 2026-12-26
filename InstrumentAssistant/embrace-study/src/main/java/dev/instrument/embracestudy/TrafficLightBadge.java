package dev.instrument.embracestudy;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.io.InputStream;

/**
 * Host addition above the recovered center layer, not an extracted Xiaoba drawable.
 *
 * <p>The compact cluster badge is a pixel-faithful reproduction of the "Honglvdeng Linghang"
 * (mojoxing.com, com.xlsyn.light v3.1.0) night float shown in the reference app's feature art: ONE
 * translucent capsule (25% black veil {@code #40000000} + 40% white hairline {@code #66FFFFFF},
 * v0.6.195) containing one radial-gradient signal disc with a solid WHITE
 * arrow and a glowing
 * seven-segment countdown in that direction's phase colour. Left / right directions use real
 * bending turn arrows (↰ / ↱) and straight uses an upward arrow (↑), as the driver requires;
 * the arrows stay separate, never a joined intersection plate, and each direction still owns its
 * own phase and seconds ("一个方向一个信息").
 * The app palette is red {@code #F72D2D}, green {@code #00B849}, yellow {@code #FFB70F}.
 *
 * <p>{@link #colorFor(TrafficLightCountdown.Phase)} intentionally keeps its historical values
 * (used by unrelated cluster/device assertions); the reference palette is applied only inside
 * this compact badge through {@link #signalColor(TrafficLightCountdown.Phase)}.
 */
final class TrafficLightBadge {
    static final int LEFT = 745, TOP = 34, RIGHT = 1175, BOTTOM = 124;

    /** Compact parked badge footprint beside the speed readout. */
    static final int COMPACT_W = 172, COMPACT_H = 100;
    /** Capsule geometry: 64-high pill, 2px rim, radius = half the height. */
    static final int OUTLINE_WIDTH = 2;
    static final int CARD_TOP = OUTLINE_WIDTH, CARD_H = 64, CARD_RADIUS = CARD_H / 2, CARD_GAP = 8;
    /**
     * v0.6.195: translucent capsule, not a removed capsule. Same veil/rim recipe as
     * {@link NavigationCapsulePainter} — 25% black fill keeps the album cover and lyrics legible
     * underneath while the 40% white hairline keeps the pill silhouette visible on a black gauge.
     */
    static final int OUTLINE_COLOR = 0x66ffffff;
    static final int CAPSULE_COLOR = 0x40000000;
    /** Reference-app signal palette: red #F72D2D, green #00B849, yellow #FFB70F. */
    static final int SIGNAL_RED = 0xfff72d2d, SIGNAL_GREEN = 0xff00b849, SIGNAL_YELLOW = 0xffffb70f;
    static final int SIGNAL_UNKNOWN = 0xff939da6;

    /** Seven-segment bitmask for digits 0-9: bit0=a(top), b, c, d(bottom), e, f, g(middle). */
    private static final int[] SEGMENT_MAP = {
            0b0111111, // 0: a b c d e f
            0b0000110, // 1: b c
            0b1011011, // 2: a b d e g
            0b1001111, // 3: a b c d g
            0b1100110, // 4: b c f g
            0b1101101, // 5: a c d f g
            0b1111101, // 6: a c d e f g
            0b0000111, // 7: a b c
            0b1111111, // 8: all
            0b1101111  // 9: a b c d f g
    };
    /** Row layout: single 172, two 140+8+140, three 90*3+8*2 (always ends within 288). */
    static final int SINGLE_W = COMPACT_W, DOUBLE_W = 140, TRIPLE_W = 90, MAX_ROW_RIGHT = 288;
    static final int DIRECTION_BASELINE = 94;
    /**
     * Reference-float geometry. Every reported direction gets the SAME disc radius, digit height
     * and slot pitch; only the number of slots changes the capsule width. Keeping one pitch for
     * 1 / 2 / 3 lights is what makes the lamps look uniform instead of shrinking as the row grows.
     * The widest three-light row still ends inside {@link #MAX_ROW_RIGHT}.
     */
    static final int REF_DISC_R = 20, REF_DIGIT_H = 36, REF_NUM_GAP = 6;
    static final int SLOT_W_WITH_DISTANCE = 72, SLOT_W_WITHOUT_DISTANCE = 84, SLOT_GAP = 6;
    /**
     * One fixed countdown cell for every lamp: the 26px band right of the disc (two 13px digit
     * advances at the reference size). Every countdown - "8", "24" or "--" - is drawn at this same
     * fixed size and centred inside this cell, in single / double / triple rows and with or
     * without the inline distance, so no lamp's number grows or shrinks relative to another.
     */
    static final float NUM_CELL_W = SLOT_W_WITH_DISTANCE - 2f * REF_DISC_R - REF_NUM_GAP;

    /** Amap direction codes verified from the 9.5 head-unit build's getDirectionName switch. */
    static final int DIR_UTURN = 0, DIR_LEFT = 1, DIR_STRAIGHT = 2, DIR_RIGHT = 3;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path arrow = new Path();

    // Phase-coloured signal discs and the seven-segment font come from the reference art. The
    // arrows themselves are drawn from ONE vector shape in drawReferenceArrow for every phase and
    // every direction, so red / green / yellow lamps and left / straight / right lamps always
    // share the same stroke weight, height and centring (Amap-style uniform lane arrows).
    private Bitmap[] discBase;   // indexed by phase ordinal
    private Typeface digitalTypeface;
    private boolean exactAssets;

    TrafficLightBadge() { }

    TrafficLightBadge(AssetManager assets) {
        loadReferenceAssets(assets);
    }

    void loadReferenceAssets(AssetManager assets) {
        if (assets == null) return;
        discBase = new Bitmap[TrafficLightCountdown.Phase.values().length];
        boolean ok = true;
        ok &= loadDisc(assets, TrafficLightCountdown.Phase.RED, "traffic-disc-red.png");
        ok &= loadDisc(assets, TrafficLightCountdown.Phase.GREEN, "traffic-disc-green.png");
        ok &= loadDisc(assets, TrafficLightCountdown.Phase.YELLOW, "traffic-disc-yellow.png");
        try {
            digitalTypeface = Typeface.createFromAsset(assets, "traffic-digital.ttf");
        } catch (Exception ignored) {
            digitalTypeface = null;
        }
        exactAssets = ok && digitalTypeface != null;
    }

    private boolean loadDisc(AssetManager assets, TrafficLightCountdown.Phase phase,
            String discName) {
        try (InputStream input = assets.open(discName)) {
            Bitmap bitmap = BitmapFactory.decodeStream(input);
            if (bitmap == null) return false;
            discBase[phase.ordinal()] = bitmap;
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    boolean usesExactAssets() { return exactAssets; }

    void draw(Canvas canvas, TrafficLightCountdown countdown, long uptime, float reveal) {
        draw(canvas, countdown, uptime, reveal, true);
    }

    void drawContent(Canvas canvas, TrafficLightCountdown countdown, long uptime, float reveal) {
        draw(canvas, countdown, uptime, reveal, false);
    }

    /**
     * Draws the self-contained badge (with its own dark panel) at a different top-left corner.
     * The cluster places the badge in the empty left column while the guidance card keeps its
     * own space in the middle; the internal layout is unchanged, only the origin moves.
     */
    void drawAt(Canvas canvas, TrafficLightCountdown countdown, long uptime, float reveal,
            int targetLeft, int targetTop) {
        if (countdown.mode == TrafficLightCountdown.Mode.HIDDEN || reveal <= 0) return;
        int save = canvas.save();
        try {
            canvas.translate(targetLeft - LEFT, targetTop - TOP);
            draw(canvas, countdown, uptime, reveal, true);
        } finally { canvas.restoreToCount(save); }
    }

    /** One reported light inside the reference float: its own phase, seconds and direction. */
    private static final class LightSlot {
        final TrafficLightCountdown.Phase phase;
        final int seconds, direction;
        LightSlot(TrafficLightCountdown.Phase phase, int seconds, int direction) {
            this.phase = phase;
            this.seconds = seconds;
            this.direction = direction;
        }
    }

    /**
     * The parked cluster reproduces ONE reference-app night float beside the speed readout:
     * distance on the left, then a gradient disc + white direction arrow + glowing digital countdown
     * for every reported direction. Left / right are flat horizontal arrows, straight points up,
     * as on Amap's multi-direction cruise signal card. Each slot keeps
     * its own phase and seconds; the arrows stay separate inside the shared dark capsule.
     * Nothing is drawn outside the footprint.
     */
    void drawCompact(Canvas canvas, TrafficLightCountdown countdown, NavigationGuidance guidance,
            long uptime, float reveal, int left, int top) {
        drawCompact(canvas, countdown, guidance, uptime, reveal, left, top, false, false);
    }

    void drawCompact(Canvas canvas, TrafficLightCountdown countdown, NavigationGuidance guidance,
            long uptime, float reveal, int left, int top, boolean infoAbove) {
        drawCompact(canvas, countdown, guidance, uptime, reveal, left, top, infoAbove, infoAbove);
    }

    /**
     * @param infoAbove when the two-line junction snapshot is printed above the capsule, the
     *                  reference app omits the distance inside the pill; the capsule then holds
     *                  only signal discs and countdowns, leaving room for full-size reference art.
     * @param holdDistance retained only to preserve the caller contract; the distance/"米" column
     *                     is no longer painted (driver request 2026-12-24), so all geometry stays put.
     */
    void drawCompact(Canvas canvas, TrafficLightCountdown countdown, NavigationGuidance guidance,
            long uptime, float reveal, int left, int top, boolean infoAbove, boolean holdDistance) {
        if (countdown.mode == TrafficLightCountdown.Mode.HIDDEN || reveal <= 0) return;
        java.util.List<TrafficLightCountdown.SlotReading> live = countdown.readSlots(uptime);
        java.util.ArrayList<LightSlot> slots = new java.util.ArrayList<>();
        if (!live.isEmpty()) {
            int count = Math.min(TrafficLightCountdown.MAX_SLOTS, live.size());
            java.util.Set<NavigationGuidance.Turn> drawnTurns =
                    java.util.EnumSet.noneOf(NavigationGuidance.Turn.class);
            for (int i = 0; i < count; i++) {
                TrafficLightCountdown.SlotReading slot = live.get(i);
                // One direction gets exactly one countdown. Some head-unit builds repeat a turn in
                // one 80194 group, or split it across alias codes (1 and 4/6 both draw as LEFT);
                // painting every slot then shows two identical arrows and two countdowns for the
                // same direction. Keep the first source-reported reading in wire order, never
                // invent or merge seconds. Slots with no reported direction have no direction
                // family and are never deduplicated against one another.
                NavigationGuidance.Turn turn = turnForDirection(slot.direction);
                if (turn != NavigationGuidance.Turn.UNKNOWN && !drawnTurns.add(turn)) continue;
                slots.add(new LightSlot(slot.phase, slot.seconds, slot.direction));
            }
        } else {
            // No live 80194 group has arrived. Reproduce the reference "Honglvdeng Linghang"
            // lamp group in the demonstrative states too, so the parked cluster shows the
            // left / straight / right capsule instead of a single dot. This stays a simulation:
            // DEMO uses the labelled demo phase; WAITING/expired stays phase-neutral grey "--".
            // Only the LIVE branch above may present reported phases and seconds as real.
            TrafficLightCountdown.Reading demo = countdown.read(uptime);
            boolean demoMode = countdown.mode == TrafficLightCountdown.Mode.DEMO;
            TrafficLightCountdown.Phase phase = demoMode ? demo.phase
                    : TrafficLightCountdown.Phase.UNKNOWN;
            int seconds = demoMode && demo.seconds > 0 ? demo.seconds : -1;
            slots.add(new LightSlot(phase, seconds, DIR_LEFT));
            slots.add(new LightSlot(phase, seconds > 2 ? seconds - 2 : -1, DIR_STRAIGHT));
            slots.add(new LightSlot(phase, seconds > 4 ? seconds - 4 : -1, DIR_RIGHT));
        }
        // A lane direction is only ever drawn from what that specific lamp reported (or from the
        // per-slot direction remembered by NavigationJsonBridge on a sparse update). Never copy one
        // lamp's direction onto its neighbours: a group reported as "left, unknown, unknown" must
        // not become "left, left, left" — that invented two arrows and hid the other lanes, which
        // is exactly the "only one direction / only a left arrow" symptom on the cluster. A lamp
        // with no source-reported direction keeps its disc and countdown but draws no arrow.
        boolean showDistance = !infoAbove;
        int[] layout = referenceLayout(slots.size(), showDistance);
        int w = referenceWidth(slots.size(), showDistance);
        // Keep the last source-reported metres while a light is live OR while the caller is
        // holding the junction text through a sparse 30407 gap. Never invent a new distance.
        boolean held = holdDistance && guidance != null && guidance.receivedAt >= 0
                || countdown.mode == TrafficLightCountdown.Mode.LIVE
                && countdown.read(uptime).phase != TrafficLightCountdown.Phase.UNKNOWN;
        int save = canvas.save();
        try {
            canvas.translate(left, top);
            canvas.clipRect(0, 0, MAX_ROW_RIGHT, COMPACT_H);
            drawReferenceCapsule(canvas, w, layout, slots, guidance, uptime, reveal, held, showDistance);
        } finally { canvas.restoreToCount(save); }
    }

    /** {@code pad, distance width, slot width, slot gap} for 1 / 2 / 3 reported lights. */
    private static int[] referenceLayout(int count) { return referenceLayout(count, true); }

    private static int[] referenceLayout(int count, boolean showDistance) {
        if (!showDistance) {
            // Reference night float without the inline distance: one uniform disc + digits pitch.
            return new int[]{10, 0, SLOT_W_WITHOUT_DISTANCE, SLOT_GAP};
        }
        // Three slots need a shorter distance column to stay inside MAX_ROW_RIGHT. The lamp pitch
        // itself never changes, so every disc and countdown keeps the exact same size.
        if (count >= 3) return new int[]{6, 44, SLOT_W_WITH_DISTANCE, SLOT_GAP};
        return new int[]{12, 60, SLOT_W_WITH_DISTANCE, SLOT_GAP};
    }

    /** Total float width for a given number of reported directions. */
    static int referenceWidth(int count) { return referenceWidth(count, true); }

    static int referenceWidth(int count, boolean showDistance) {
        int[] layout = referenceLayout(count, showDistance);
        return layout[0] * 2 + layout[1] + count * layout[2] + (count - 1) * layout[3];
    }

    static int widthFor(int count) {
        if (count <= 1) return SINGLE_W;
        if (count == 2) return DOUBLE_W;
        return TRIPLE_W;
    }

    /** Draws the single dark reference float and every direction pair inside it. */
    private void drawReferenceCapsule(Canvas canvas, int w, int[] layout,
            java.util.List<LightSlot> slots, NavigationGuidance guidance, long uptime, float reveal,
            boolean held, boolean showDistance) {
        // v0.6.195: the driver asked for a TRANSPARENT capsule, not for removing the capsule.
        // Restore the pill silhouette with a translucent dark veil and a thin white hairline
        // (same recipe as NavigationCapsulePainter), so the cover artwork and lyrics behind the
        // pinned 450/188 anchor show through while the capsule shape stays visible. Disc, arrow
        // and countdown coordinates remain unchanged.
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        color(CAPSULE_COLOR, reveal);
        canvas.drawRoundRect(0f, CARD_TOP, w, CARD_TOP + CARD_H,
                CARD_RADIUS, CARD_RADIUS, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(OUTLINE_WIDTH);
        color(OUTLINE_COLOR, reveal);
        // Inset by half the stroke so the rim's outer edge stays inside 0..w (<= 288).
        canvas.drawRoundRect(1f, CARD_TOP + 1f, w - 1f, CARD_TOP + CARD_H - 1f,
                CARD_RADIUS - 1f, CARD_RADIUS - 1f, paint);
        paint.setStyle(Paint.Style.FILL);

        int pad = layout[0], distW = layout[1], slotW = layout[2], gap = layout[3];
        float cy = CARD_TOP + CARD_H / 2f;
        boolean compact = slots.size() >= 3;
        // Driver request 2026-12-24: drop the "386米"/"--米" distance info from the traffic-light
        // capsule. Keep pad/distW/layout untouched so every disc, arrow and countdown stays at its
        // exact calibrated position; the former distance column is simply left blank.
        // One fixed geometry for every slot. Previously the three-light row shrank to 16px and
        // the inline-distance row could grow to 26px, so the same lamp looked different sizes.
        float r = REF_DISC_R;
        float h = REF_DIGIT_H;
        float numGap = REF_NUM_GAP;
        float cursor = pad + distW;
        for (LightSlot slot : slots) {
            drawDirectionPair(canvas, cursor, cy, r, h, numGap, slotW, slot, reveal);
            cursor += slotW + gap;
        }
    }

    /** One gradient disc, one white direction arrow and one glowing seven-segment readout. */
    private void drawDirectionPair(Canvas canvas, float x, float cy, float r, float h,
            float numGap, int slotW, LightSlot slot, float reveal) {
        int signal = signalColor(slot.phase);
        float cx = x + r;
        if (exactAssets) {
            drawReferenceDisc(canvas, cx, cy, r, slot.phase, slot.direction, reveal);
        } else {
            drawGradientDisc(canvas, cx, cy, r, signal, reveal);
            drawReferenceArrow(canvas, cx, cy, slot.direction, reveal, r);
        }
        String digits = slot.seconds > 0 ? Integer.toString(slot.seconds) : "--";
        float numLeft = x + 2f * r + numGap;
        float numMaxW = slotW - 2f * r - numGap;
        if (exactAssets) {
            drawReferenceDigits(canvas, digits, numLeft, cy, h, numMaxW, signal, reveal);
        } else {
            drawGlowingNumber(canvas, digits, numLeft, cy, h, numMaxW, signal, reveal);
        }
    }

    /**
     * Phase-coloured glossy disc plus the shared vector lane arrow. The disc bitmaps carry no
     * baked arrow, so every phase uses the exact same arrow geometry and only the disc colour
     * changes. Unknown direction families keep the disc but draw no arrow (never invent one).
     */
    private void drawReferenceDisc(Canvas canvas, float cx, float cy, float r,
            TrafficLightCountdown.Phase phase, int direction, float reveal) {
        int index = phase.ordinal();
        if (index < discBase.length && discBase[index] != null) {
            int saved = canvas.save();
            try {
                paint.setShader(null);
                paint.setStyle(Paint.Style.FILL);
                paint.setAlpha(Math.round(255f * Math.max(0f, Math.min(1f, reveal))));
                android.graphics.RectF dst = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
                canvas.drawBitmap(discBase[index], null, dst, paint);
            } finally {
                paint.setAlpha(255);
                canvas.restoreToCount(saved);
            }
        } else {
            drawGradientDisc(canvas, cx, cy, r, signalColor(phase), reveal);
        }
        drawReferenceArrow(canvas, cx, cy, direction, reveal, r);
    }

    /** The reference countdown uses its bundled hollow seven-segment TTF with a phase-coloured glow. */
    private void drawReferenceDigits(Canvas canvas, String digits, float left, float cy, float h,
            float maxW, int signal, float reveal) {
        paint.setTypeface(digitalTypeface);
        paint.setTextAlign(Paint.Align.LEFT);
        // One fixed type size for every countdown: fit the two-digit reference width once instead
        // of shrinking each string to its own width, so a single digit ("8"), two digits ("24")
        // and "--" keep the exact same digit height in every slot and layout.
        float base = h * 1.49f;
        paint.setTextSize(base);
        float twoDigits = paint.measureText("00");
        float size = twoDigits > 0f ? Math.min(base, base * NUM_CELL_W / twoDigits) : base;
        paint.setTextSize(size);
        float width = paint.measureText(digits);
        if (width > NUM_CELL_W && width > 0) {
            // Three-digit readings (>99s) are the only case that may not overflow the cell.
            size = size * NUM_CELL_W / width;
            paint.setTextSize(size);
            width = paint.measureText(digits);
        }
        float x = left + (maxW - NUM_CELL_W) / 2f + (NUM_CELL_W - width) / 2f;
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = cy - (fm.ascent + fm.descent) / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(null);
        // A dim wide pass under a bright core reproduces the neon outline in the feature art.
        color(withAlpha(signal, 0.35f), reveal);
        canvas.drawText(digits, x, baseline, paint);
        color(withAlpha(signal, 0.95f), reveal);
        canvas.drawText(digits, x, baseline, paint);
        paint.setTypeface(Typeface.DEFAULT);
    }

    /** Concentric off-centre circles emulate the reference's radial-lit signal disc. */
    private void drawGradientDisc(Canvas canvas, float cx, float cy, float r,
            int signal, float reveal) {
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        // Soft phase-coloured halo, then layered circles: the reference discs have a lit rim
        // rather than a flat fill. Robolectric's API-28 graphics jar has no RadialGradient
        // constructor, so the gradient is built from a faint wide circle plus nested discs.
        paint.setColor(withAlpha(signal, 0.20f * reveal));
        canvas.drawCircle(cx, cy, r * 1.22f, paint);
        float[] radii = {1f, 0.84f, 0.64f, 0.42f, 0.20f};
        float[] shades = {0.60f, 0.78f, 0.96f, 1.18f, 1.42f};
        for (int i = 0; i < radii.length; i++) {
            color(shade(signal, shades[i]), reveal);
            float ox = cx - r * 0.10f * (1f - radii[i]);
            float oy = cy - r * 0.12f * (1f - radii[i]);
            canvas.drawCircle(ox, oy, r * radii[i], paint);
        }
    }

    /** Two-pass seven-segment digits: a wide dim halo under a thin bright core. */
    private void drawGlowingNumber(Canvas canvas, String digits, float left, float cy, float h,
            float maxW, int signal, float reveal) {
        float digitW = h * 0.56f, digitGap = h * 0.12f;
        // Fixed countdown size for every string: fit the two-digit cell once, never rescale a
        // single digit or "--" to its own width, so all lamps show the same digit height.
        float twoDigits = 2f * digitW + digitGap;
        if (twoDigits > NUM_CELL_W) {
            float k = NUM_CELL_W / twoDigits;
            h *= k; digitW *= k; digitGap *= k;
        }
        int count = digits.length();
        float total = count * digitW + Math.max(0, count - 1) * digitGap;
        if (total > NUM_CELL_W) {
            // Three-digit readings (>99s) are the only case that may not overflow the cell.
            float more = NUM_CELL_W / total;
            h *= more; digitW *= more; digitGap *= more; total = NUM_CELL_W;
        }
        float start = left + (maxW - NUM_CELL_W) / 2f + (NUM_CELL_W - total) / 2f;
        float top = cy - h / 2f;
        for (int i = 0; i < count; i++) {
            char c = digits.charAt(i);
            int mask = c >= '0' && c <= '9' ? SEGMENT_MAP[c - '0']
                    : c == '-' ? (1 << 6) : 0;
            float x = start + i * (digitW + digitGap);
            drawSevenSegmentDigit(canvas, x, top, digitW, h, mask,
                    shade(signal, 0.55f), reveal, Math.max(1.6f, h * 0.20f));
            drawSevenSegmentDigit(canvas, x, top, digitW, h, mask,
                    shade(signal, 1.32f), reveal, Math.max(1.4f, h * 0.10f));
        }
    }

    /**
     * Amap 9.5 verifies dir 0 U-turn, 1 left, 2 straight, 3 right. Group messages also carry the
     * normalized turn-icon codes (4/6 slight/sharp left, 5/7 slight/sharp right, 8 U-turn,
     * 9 straight) in some head-unit builds; accepting those families keeps the arrow on every
     * reported lamp instead of dropping it as "unknown". No code is invented: anything outside
     * the documented families still renders with no arrow.
     */
    static NavigationGuidance.Turn turnForDirection(int direction) {
        switch (direction) {
            case DIR_UTURN: case 8: return NavigationGuidance.Turn.UTURN;
            case DIR_LEFT: case 4: case 6: return NavigationGuidance.Turn.LEFT;
            case DIR_STRAIGHT: case 9: return NavigationGuidance.Turn.STRAIGHT;
            case DIR_RIGHT: case 5: case 7: return NavigationGuidance.Turn.RIGHT;
            default: return NavigationGuidance.Turn.UNKNOWN;
        }
    }

    /** Short direction label shared by the junction text and the arrow-family mapping. */
    static String labelForDirection(int direction) {
        switch (direction) {
            case DIR_UTURN: case 8: return "掉头";
            case DIR_LEFT: case 4: case 6: return "左转";
            case DIR_STRAIGHT: case 9: return "直行";
            case DIR_RIGHT: case 5: case 7: return "右转";
            default: return null;
        }
    }

    /**
     * Draws one seven-segment digit inside {@code (left, top, left+w, top+h)} with chamfered bars,
     * reproducing the reference app's luminous digital countdown. Segment bits: a=top, b=upper
     * right, c=lower right, d=bottom, e=lower left, f=upper left, g=middle.
     */
    private void drawSevenSegmentDigit(Canvas canvas, float left, float top, float w, float h,
            int mask, int rgb, float reveal, float thickness) {
        if (mask == 0) return;
        int alpha = Math.round((rgb >>> 24) * Math.max(0, Math.min(1, reveal)));
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(rgb);
        paint.setAlpha(alpha);
        float t = thickness;                           // caller layers a dim halo and a bright core
        float inset = t / 2f;
        float midY = top + h / 2f;
        float hiY = top + inset, loY = top + h - inset;
        float midX = left + w / 2f;
        float lx = left + inset, rx = left + w - inset;
        boolean a = bit(mask, 0), b = bit(mask, 1), c = bit(mask, 2), d = bit(mask, 3),
                e = bit(mask, 4), f = bit(mask, 5), g = bit(mask, 6);
        // Horizontal bars (a, g, d): chamfered hexagon spanning lx..rx at its centre line.
        if (a) hBar(canvas, lx, rx, hiY, t);
        if (g) hBar(canvas, lx, rx, midY, t);
        if (d) hBar(canvas, lx, rx, loY, t);
        // Vertical bars: upper-left f, upper-right b, lower-left e, lower-right c.
        if (f) vBar(canvas, lx, hiY, midY, t);
        if (b) vBar(canvas, rx, hiY, midY, t);
        if (e) vBar(canvas, lx, midY, loY, t);
        if (c) vBar(canvas, rx, midY, loY, t);
        paint.setStyle(Paint.Style.FILL);
    }

    private static boolean bit(int mask, int index) { return (mask & (1 << index)) != 0; }

    /** Chamfered horizontal segment centred on y, spanning x0..x1. */
    private void hBar(Canvas canvas, float x0, float x1, float y, float t) {
        float h = t / 2f;
        arrow.rewind();
        arrow.moveTo(x0 + h, y - h); arrow.lineTo(x1 - h, y - h);
        arrow.lineTo(x1, y); arrow.lineTo(x1 - h, y + h);
        arrow.lineTo(x0 + h, y + h); arrow.lineTo(x0, y); arrow.close();
        canvas.drawPath(arrow, paint);
    }

    /** Chamfered vertical segment centred on x, spanning y0..y1. */
    private void vBar(Canvas canvas, float x, float y0, float y1, float t) {
        float h = t / 2f;
        arrow.rewind();
        arrow.moveTo(x, y0); arrow.lineTo(x + h, y0 + h);
        arrow.lineTo(x + h, y1 - h); arrow.lineTo(x, y1);
        arrow.lineTo(x - h, y1 - h); arrow.lineTo(x - h, y0 + h); arrow.close();
        canvas.drawPath(arrow, paint);
    }

    /**
     * One Amap-style lane arrow used for every lamp. Amap's cruise signal card puts the white
     * arrow over a 60px disc in a shared 42x36px box (70% width / 60% height of the disc) and
     * draws left / straight / right as flat bold white arrows (not bent turn stems). All three
     * here use the same 10-unit-radius grid (~14x12 unit box), 3.2-unit round stroke, centred
     * on the disc; right is the exact mirror of left.
     */
    private void drawReferenceArrow(Canvas canvas, float cx, float cy, int direction,
            float reveal, float r) {
        NavigationGuidance.Turn turn = turnForDirection(direction);
        if (turn == NavigationGuidance.Turn.UNKNOWN) return;
        int saved = canvas.save();
        try {
            color(0xffffffff, reveal);
            canvas.translate(cx, cy);
            canvas.scale(r / 10f, r / 10f);
            paint.setShader(null);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(3.2f);
            arrow.rewind();
            if (turn == NavigationGuidance.Turn.STRAIGHT) {
                // Amap cruise card arrow: bold straight shaft with a round foot and a wide
                // triangular head, filling the same ~14x12 unit box as the flat left/right arrows.
                paint.setStyle(Paint.Style.STROKE);
                arrow.moveTo(0, 5.2f);
                arrow.lineTo(0, 0.8f);
                canvas.drawPath(arrow, paint);
                arrow.rewind();
                arrow.moveTo(0, -6.9f);
                arrow.lineTo(-4.6f, 1.6f);
                arrow.lineTo(4.6f, 1.6f);
                arrow.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(arrow, paint);
            } else if (turn == NavigationGuidance.Turn.LEFT
                    || turn == NavigationGuidance.Turn.RIGHT) {
                if (turn == NavigationGuidance.Turn.RIGHT) canvas.scale(-1f, 1f);
                // Amap's multi-direction lamp uses a flat bold arrow (not a bent turning stem):
                // horizontal shaft on the right and a broad head pointing left; right mirrors it.
                paint.setStyle(Paint.Style.STROKE);
                arrow.moveTo(5.0f, 0f);
                arrow.lineTo(-1.4f, 0f);
                canvas.drawPath(arrow, paint);
                arrow.rewind();
                arrow.moveTo(-6.9f, 0f);
                arrow.lineTo(-1.7f, 5.0f);
                arrow.lineTo(-1.7f, -5.0f);
                arrow.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(arrow, paint);
            } else {
                // U-turn keeps the same stroke weight: up, round bend, down, then a down-arrow.
                paint.setStyle(Paint.Style.STROKE);
                arrow.moveTo(2.6f, 4.6f);
                arrow.lineTo(2.6f, -1.2f);
                arrow.cubicTo(2.6f, -5.0f, -2.6f, -5.0f, -2.6f, -1.2f);
                arrow.lineTo(-2.6f, 1.4f);
                canvas.drawPath(arrow, paint);
                arrow.rewind();
                arrow.moveTo(-2.6f, 5.6f);
                arrow.lineTo(-5.6f, 1.0f);
                arrow.lineTo(0.4f, 1.0f);
                arrow.close();
                paint.setStyle(Paint.Style.FILL);
                canvas.drawPath(arrow, paint);
            }
        } finally {
            paint.setStyle(Paint.Style.FILL);
            canvas.restoreToCount(saved);
        }
    }

    /** Guidance turn back to the verified Amap direction code, for a single demo slot. */
    private static int directionForTurn(NavigationGuidance.Turn turn) {
        switch (turn) {
            case LEFT: return DIR_LEFT;
            case STRAIGHT: return DIR_STRAIGHT;
            case RIGHT: return DIR_RIGHT;
            case UTURN: return DIR_UTURN;
            default: return -1;
        }
    }

    private void draw(Canvas canvas, TrafficLightCountdown countdown, long uptime, float reveal, boolean background) {
        if (countdown.mode == TrafficLightCountdown.Mode.HIDDEN || reveal <= 0) return;
        TrafficLightCountdown.Reading reading = countdown.read(uptime);
        int save = canvas.save();
        try {
            canvas.clipRect(LEFT, TOP, RIGHT, BOTTOM);
            paint.setTypeface(Typeface.DEFAULT);
            if (background) {
                color(0xee101418, reveal);
                canvas.drawRoundRect(LEFT, TOP, RIGHT, BOTTOM, 28, 28, paint);
            }
            int signal = colorFor(reading.phase);
            color(signal, reveal);
            canvas.drawCircle(LEFT + 40, TOP + 35, 15, paint);
            paint.setTypeface(Typeface.DEFAULT_BOLD);
            paint.setTextSize(28);
            color(0xffeff2f5, reveal);
            String phaseLabel = label(reading.phase);
            if (countdown.mode == TrafficLightCountdown.Mode.LIVE) phaseLabel = phaseLabel.replace("演示", "导航");
            canvas.drawText(phaseLabel, LEFT + 68, TOP + 46, paint);
            paint.setTextSize(42);
            color(signal, reveal);
            canvas.drawText(reading.seconds > 0 ? Integer.toString(reading.seconds) : "--",
                    LEFT + 303, TOP + 47, paint);
            paint.setTextSize(22);
            canvas.drawText("秒", LEFT + 372, TOP + 47, paint);
            paint.setTypeface(Typeface.DEFAULT);
            paint.setTextSize(20);
            color(0xffbfc7cf, reveal);
            canvas.drawText(countdown.mode == TrafficLightCountdown.Mode.DEMO
                    ? "模拟读秒 · 非真实路口"
                    : countdown.mode == TrafficLightCountdown.Mode.LIVE && reading.seconds > 0
                            ? "导航上报 · 方向 " + countdown.direction + " · 未实车验收"
                            : "无新路口数据 · 不推算读秒",
                    LEFT + 26, TOP + 76, paint);
        } finally { canvas.restoreToCount(save); }
    }

    static int colorFor(TrafficLightCountdown.Phase phase) {
        switch (phase) {
            case RED: return 0xffff5b62;
            case GREEN: return 0xff53dc98;
            case YELLOW: return 0xffffc85a;
            default: return 0xff939da6;
        }
    }

    /** Exact palette of the reference traffic-light app, used inside the compact reference badge. */
    static int signalColor(TrafficLightCountdown.Phase phase) {
        switch (phase) {
            case RED: return SIGNAL_RED;
            case GREEN: return SIGNAL_GREEN;
            case YELLOW: return SIGNAL_YELLOW;
            default: return SIGNAL_UNKNOWN;
        }
    }

    /** factor <= 1 darkens toward black; factor > 1 blends toward white by (factor - 1). */
    static int shade(int color, float factor) {
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        if (factor <= 1f) {
            r = Math.round(r * factor); g = Math.round(g * factor); b = Math.round(b * factor);
        } else {
            float t = Math.min(1f, factor - 1f);
            r = Math.round(r + (255 - r) * t); g = Math.round(g + (255 - g) * t);
            b = Math.round(b + (255 - b) * t);
        }
        return 0xff000000 | (r << 16) | (g << 8) | b;
    }

    static int withAlpha(int rgb, float fade) {
        int alpha = Math.round(255 * Math.max(0, Math.min(1, fade)));
        return (alpha << 24) | (rgb & 0xffffff);
    }

    private static String label(TrafficLightCountdown.Phase phase) {
        switch (phase) {
            case RED: return "演示红灯";
            case GREEN: return "演示绿灯";
            case YELLOW: return "演示黄灯";
            default: return "红绿灯";
        }
    }

    private void color(int color, float reveal) {
        paint.setColor(color);
        paint.setAlpha(Math.round((color >>> 24) * Math.max(0, Math.min(1, reveal))));
    }
}
