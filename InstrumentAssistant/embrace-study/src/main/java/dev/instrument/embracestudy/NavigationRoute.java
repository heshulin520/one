package dev.instrument.embracestudy;

/** Immutable route snapshot. Live routes are never restored from saved demo state. */
final class NavigationRoute {
    enum Mode { NO_DATA, DEMO, HIDDEN, LIVE }
    final Mode mode;
    final int totalMeters, remainingMeters;
    private final int[] statuses, lengths;
    final long segmentMeters;
    final long receivedAt;

    private NavigationRoute(Mode mode, int total, int remaining, int[] statuses, int[] lengths, long sum) {
        this(mode, total, remaining, statuses, lengths, sum, 0);
    }
    private NavigationRoute(Mode mode, int total, int remaining, int[] statuses, int[] lengths, long sum, long receivedAt) {
        this.mode = mode;
        totalMeters = total;
        remainingMeters = remaining;
        this.statuses = statuses;
        this.lengths = lengths;
        segmentMeters = sum;
        this.receivedAt = receivedAt;
    }

    static NavigationRoute noData() { return empty(Mode.NO_DATA); }
    private static NavigationRoute empty(Mode mode) {
        return new NavigationRoute(mode, 0, 0, new int[0], new int[0], 0);
    }
    static NavigationRoute preview(int total, int remaining, int[] statuses, int[] lengths) {
        if (total <= 0 || remaining < 0 || remaining > total || statuses == null || lengths == null
                || statuses.length == 0 || statuses.length != lengths.length || statuses.length > 256)
            return noData();
        int[] copiedStatuses = statuses.clone(), copiedLengths = lengths.clone();
        long sum = 0;
        for (int length : copiedLengths) {
            if (length < 0) return noData();
            sum += length;
        }
        if (sum <= 0) return noData();
        return new NavigationRoute(Mode.DEMO, total, remaining, copiedStatuses, copiedLengths, sum);
    }
    static NavigationRoute live(int total, int remaining, int[] statuses, int[] lengths, long now) {
        NavigationRoute checked = preview(total, remaining, statuses, lengths);
        if (checked.mode != Mode.DEMO || now < 0) return noData();
        return new NavigationRoute(Mode.LIVE, total, remaining, checked.statuses, checked.lengths,
                checked.segmentMeters, now);
    }
    boolean visible(long now) {
        return mode == Mode.DEMO || mode == Mode.LIVE && now >= receivedAt && now - receivedAt < 15_000;
    }
    NavigationRoute next() {
        if (mode == Mode.NO_DATA) {
            // Original widget's explicit preview fixture, never presented as real junction data.
            return preview(21000, 14700, new int[] {1, 2, 1, 5, 3, 5, 1},
                    new int[] {900, 400, 1600, 5200, 600, 4800, 1200});
        }
        return mode == Mode.DEMO ? empty(Mode.HIDDEN) : noData();
    }
    static NavigationRoute restore(int mode) {
        if (mode == Mode.DEMO.ordinal()) return noData().next();
        return mode == Mode.HIDDEN.ordinal() ? empty(Mode.HIDDEN) : noData();
    }
    float progress() { return mode == Mode.DEMO || mode == Mode.LIVE
            ? (totalMeters - remainingMeters) / (float) totalMeters : 0; }
    int count() { return statuses.length; }
    int status(int index) { return statuses[index]; }
    int length(int index) { return lengths[index]; }
}
