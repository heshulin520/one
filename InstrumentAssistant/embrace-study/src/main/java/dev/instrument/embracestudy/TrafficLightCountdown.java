package dev.instrument.embracestudy;

/** Demo and source-reported readings; live data never advances to an invented phase. */
final class TrafficLightCountdown {
    enum Mode { WAITING, DEMO, HIDDEN, LIVE }
    enum Phase { UNKNOWN, RED, GREEN, YELLOW }
    static final class Reading {
        final Phase phase;
        final int seconds;
        Reading(Phase phase, int seconds) { this.phase = phase; this.seconds = seconds; }
    }

    /** One direction slot as reported by the map (Amap 80194 gives several lights per junction). */
    static final class Slot {
        final Phase phase;
        final int seconds, direction;
        Slot(Phase phase, int seconds, int direction) {
            this.phase = phase; this.seconds = seconds; this.direction = direction;
        }
    }

    /** Per-slot reading after the shared receipt clock ticks the seconds down. */
    static final class SlotReading {
        final Phase phase;
        final int seconds, direction;
        SlotReading(Phase phase, int seconds, int direction) {
            this.phase = phase; this.seconds = seconds; this.direction = direction;
        }
    }

    /** At most left/straight/right capsules, matching the reference HUD's three slots. */
    static final int MAX_SLOTS = 3;

    /**
     * How long a source-reported reading is held before it expires. Matches xiaoba's zr2 light
     * cache (12s): navigation pushes arrive every few seconds, so a 3s window blanked the badge
     * between updates and made a working feed look like "no data".
     */
    static final long LIVE_MAX_AGE_MS = 12000;

    final Mode mode;
    final long startedAt;
    final Phase reportedPhase;
    final int reportedSeconds, direction;
    /** Live slots in wire order; empty for waiting/demo/hidden. The primary fields mirror slot 0. */
    final java.util.List<Slot> slots;

    private TrafficLightCountdown(Mode mode, long startedAt) {
        this(mode, startedAt, Phase.UNKNOWN, -1, -1, java.util.Collections.<Slot>emptyList());
    }

    private TrafficLightCountdown(Mode mode, long startedAt, Phase phase, int seconds, int direction) {
        this(mode, startedAt, phase, seconds, direction, mode == Mode.LIVE
                ? java.util.Collections.singletonList(new Slot(phase, seconds, direction))
                : java.util.Collections.<Slot>emptyList());
    }

    private TrafficLightCountdown(Mode mode, long startedAt, Phase phase, int seconds, int direction,
            java.util.List<Slot> slots) {
        this.mode = mode;
        this.startedAt = startedAt;
        reportedPhase = phase;
        reportedSeconds = seconds;
        this.direction = direction;
        this.slots = slots;
    }

    static TrafficLightCountdown waiting() { return new TrafficLightCountdown(Mode.WAITING, 0); }
    static TrafficLightCountdown live(Phase phase, int seconds, int direction, long receivedAt) {
        if (phase == null || phase == Phase.UNKNOWN || seconds <= 0 || seconds > 300 || receivedAt < 0)
            return waiting();
        return new TrafficLightCountdown(Mode.LIVE, receivedAt, phase, seconds, direction);
    }

    /**
     * Live report covering one or more direction slots. Every slot keeps its own reported phase,
     * seconds and direction; invalid slots are dropped rather than guessed. The receipt time is
     * shared so all slots expire and tick together.
     */
    static TrafficLightCountdown liveSlots(java.util.List<Slot> reported, long receivedAt) {
        if (reported == null || receivedAt < 0) return waiting();
        java.util.List<Slot> valid = new java.util.ArrayList<>();
        for (Slot slot : reported) {
            if (slot == null || slot.phase == null || slot.phase == Phase.UNKNOWN
                    || slot.seconds <= 0 || slot.seconds > 300) continue;
            valid.add(slot);
            if (valid.size() >= MAX_SLOTS) break;
        }
        if (valid.isEmpty()) return waiting();
        Slot first = valid.get(0);
        return new TrafficLightCountdown(Mode.LIVE, receivedAt, first.phase, first.seconds,
                first.direction, java.util.Collections.unmodifiableList(valid));
    }

    /**
     * Reuses a lane direction that the map itself reported in an earlier update when a later
     * message omits {@code dir} for that slot. This is reported-data continuity, not a guessed
     * arrow: a slot that has never had a source-reported direction stays unknown and is drawn
     * without an arrow. The phase and countdown are never borrowed from the older message.
     */
    static TrafficLightCountdown withRememberedDirections(TrafficLightCountdown source,
            int[] remembered) {
        if (source == null || source.mode != Mode.LIVE || source.slots.isEmpty()
                || remembered == null || remembered.length == 0) return source;
        boolean changed = false;
        java.util.List<Slot> filled = new java.util.ArrayList<>();
        for (int i = 0; i < source.slots.size(); i++) {
            Slot slot = source.slots.get(i);
            int direction = slot.direction;
            if (direction < 0 && i < remembered.length && remembered[i] >= 0) {
                direction = remembered[i];
                changed = true;
            }
            filled.add(new Slot(slot.phase, slot.seconds, direction));
        }
        if (!changed) return source;
        Slot first = filled.get(0);
        return new TrafficLightCountdown(Mode.LIVE, source.startedAt,
                source.reportedPhase, source.reportedSeconds, first.direction,
                java.util.Collections.unmodifiableList(filled));
    }

    /** Records the source-reported lane directions by slot index for the next sparse message. */
    static void rememberDirections(TrafficLightCountdown countdown, int[] target) {
        if (target == null) return;
        java.util.Arrays.fill(target, -1);
        if (countdown == null || countdown.mode != Mode.LIVE) return;
        for (int i = 0; i < target.length && i < countdown.slots.size(); i++)
            target[i] = countdown.slots.get(i).direction;
    }

    static TrafficLightCountdown restore(int mode, long startedAt) {
        if (mode < 0 || mode >= Mode.LIVE.ordinal() || startedAt < 0) return waiting();
        return new TrafficLightCountdown(Mode.values()[mode], startedAt);
    }

    TrafficLightCountdown next(long now) {
        if (mode == Mode.WAITING) return new TrafficLightCountdown(Mode.DEMO, Math.max(0, now));
        if (mode == Mode.DEMO) return new TrafficLightCountdown(Mode.HIDDEN, 0);
        return waiting();
    }

    /**
     * Per-slot countdown at {@code now}. Live slots only: demo/waiting keep their single-slot
     * behaviour through {@link #read(long)} so the old banner stays unchanged.
     */
    java.util.List<SlotReading> readSlots(long now) {
        java.util.List<SlotReading> out = new java.util.ArrayList<>();
        if (mode == Mode.LIVE) {
            if (now < startedAt || now - startedAt >= LIVE_MAX_AGE_MS) return out;
            int elapsedSeconds = (int) ((now - startedAt) / 1000);
            for (Slot slot : slots) {
                out.add(new SlotReading(slot.phase, Math.max(0, slot.seconds - elapsedSeconds),
                        slot.direction));
            }
            return out;
        }
        return out;
    }

    Reading read(long now) {
        if (mode == Mode.LIVE) {
            // Hold the reported phase for LIVE_MAX_AGE_MS and tick the seconds down locally.
            // The phase is never advanced to an invented colour: at 0s the badge shows "--".
            if (now < startedAt || now - startedAt >= LIVE_MAX_AGE_MS)
                return new Reading(Phase.UNKNOWN, -1);
            int remaining = (int) Math.max(0, reportedSeconds - (now - startedAt) / 1000);
            return new Reading(reportedPhase, remaining);
        }
        if (mode != Mode.DEMO || now < startedAt) return new Reading(Phase.UNKNOWN, -1);
        // Only this explicitly labelled demo may generate the next phase at a boundary.
        long elapsedSeconds = ((now - startedAt) / 1000) % 60;
        if (elapsedSeconds < 30) return new Reading(Phase.RED, (int) (30 - elapsedSeconds));
        if (elapsedSeconds < 55) return new Reading(Phase.GREEN, (int) (55 - elapsedSeconds));
        return new Reading(Phase.YELLOW, (int) (60 - elapsedSeconds));
    }
}
