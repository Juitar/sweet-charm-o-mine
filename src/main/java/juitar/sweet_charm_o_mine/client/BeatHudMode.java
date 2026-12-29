package juitar.sweet_charm_o_mine.client;

/** Client display only. Neither cue placement controls the metronome audio or the Pick. */
public enum BeatHudMode {
    BOTH(true, true),
    LOWER_ONLY(true, false),
    CROSSHAIR_ONLY(false, true),
    OFF(false, false);

    public final boolean lower;
    public final boolean crosshair;

    BeatHudMode(boolean lower, boolean crosshair) {
        this.lower = lower;
        this.crosshair = crosshair;
    }
}
