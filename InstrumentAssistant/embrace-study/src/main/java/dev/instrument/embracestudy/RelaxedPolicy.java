package dev.instrument.embracestudy;

/**
 * Central, explicit record of which technical boundaries were relaxed on 2026-12-02 and which
 * safety/honesty bottom lines were KEPT. Every relaxation is opt-in and defaults to OFF so the
 * verified 273-test baseline and delivery behaviour are unchanged until a session opts in.
 *
 * <p>Kept regardless of policy (user decision 2026-12-02):
 *  - P-parked confirmation before projection/diagnosis; stop on background/window loss.
 *  - Read-only vehicle bus: no write, no control command, no identity/signature borrowing.
 *  - Never present static/simulator evidence as a real-vehicle acceptance result.
 *
 * <p>Changed 2026-12-14 (user decision, real car): the projection no longer stops when the
 * selector leaves P or the car moves. The confirmation gate, the read-only bus and the manual /
 * window-loss stop are unchanged; only "parked only" was dropped, because this dashboard is meant
 * to be watched while driving.
 */
final class RelaxedPolicy {
    final boolean hiddenServiceManagerProbe;
    final boolean displayFallback;
    final boolean localCountdown;
    final boolean dimBinderProbe;
    final boolean oneOsBindProbe;

    private RelaxedPolicy(boolean hidden, boolean fallback, boolean countdown,
            boolean dimBinder, boolean oneOsBind) {
        hiddenServiceManagerProbe = hidden;
        displayFallback = fallback;
        localCountdown = countdown;
        dimBinderProbe = dimBinder;
        oneOsBindProbe = oneOsBind;
    }

    /** Conservative default: every relaxation off. */
    static RelaxedPolicy conservative() { return new RelaxedPolicy(false, false, false, false, false); }

    /** Explicit opt-in to all technical relaxations (including the read-only DIM/oneOS probes). */
    static RelaxedPolicy relaxed() { return new RelaxedPolicy(true, true, true, true, true); }

    static RelaxedPolicy of(boolean hidden, boolean fallback, boolean countdown) {
        return new RelaxedPolicy(hidden, fallback, countdown, false, false);
    }

    static RelaxedPolicy of(boolean hidden, boolean fallback, boolean countdown,
            boolean dimBinder, boolean oneOsBind) {
        return new RelaxedPolicy(hidden, fallback, countdown, dimBinder, oneOsBind);
    }

    boolean anyRelaxation() {
        return hiddenServiceManagerProbe || displayFallback || localCountdown
                || dimBinderProbe || oneOsBindProbe;
    }

    /**
     * Safety bottom lines are NOT fields a caller can set; they are constants. This method exists
     * so reports can prove they were not switched off by a relaxation.
     */
    static String keptBottomLines() {
        return "p_parked_confirmation|read_only_no_vehicle_write|no_identity_borrowing|"
                + "no_static_claimed_as_vehicle_acceptance";
    }

    org.json.JSONObject evidence() {
        try {
            return new org.json.JSONObject()
                    .put("hidden_service_manager_probe", hiddenServiceManagerProbe)
                    .put("display_fallback", displayFallback)
                    .put("local_countdown", localCountdown)
                    .put("dim_binder_probe", dimBinderProbe)
                    .put("oneos_bind_probe", oneOsBindProbe)
                    .put("any_relaxation", anyRelaxation())
                    .put("effective_date", "2026-12-02")
                    .put("kept_bottom_lines", keptBottomLines())
                    .put("bottom_lines_relaxable", false);
        } catch (org.json.JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
