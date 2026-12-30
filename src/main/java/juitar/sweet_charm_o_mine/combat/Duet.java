package juitar.sweet_charm_o_mine.combat;

/** One score slot for both barrels. Recovery can close a slot but cannot retime the backing. */
public record Duet(long next, int interval, long ready) {
    public static final int MAIN = 1, OFF = 2;
    private static final int USE_REPEAT = 4;

    public Duet {
        if (interval < Groove.BEAT) throw new IllegalArgumentException("Invalid duet period");
    }

    // Harmonic mean preserves the combined firing rate. Snap to a beat, half bar
    // or whole bars so reversing a pair never changes the rhythm or drifts off beat.
    public static int period(double main, double off) {
        double a = Math.max(1, Math.ceil(main / USE_REPEAT - 1e-7)) * USE_REPEAT;
        double b = Math.max(1, Math.ceil(off / USE_REPEAT - 1e-7)) * USE_REPEAT;
        double mean = 2.0 / (1.0 / a + 1.0 / b);
        if (mean < 16) return Groove.BEAT;
        if (mean < 1.5 * Groove.PHRASE) return Groove.PHRASE;
        return Math.max(1, (int) Math.round(mean / Groove.BAR)) * Groove.BAR;
    }

    public boolean pulseAt(long tick) { return (tick - next) % interval == 0; }

    public Duet at(long now, int window) {
        long first = now - window;
        if (first <= next) return this;
        return new Duet(first + Math.floorMod(next - first, interval), interval, 0);
    }

    // Holding Use retries every four ticks. Main wins ties. The offhand starts
    // one retry later and returns to that phase whenever a collision costs a retry.
    public static double heldInterval(double main, double off, boolean primary) {
        int a = Math.max(1, (int) Math.ceil(main / USE_REPEAT - 1e-7));
        int b = Math.max(1, (int) Math.ceil(off / USE_REPEAT - 1e-7));
        if (primary) return (double) a * USE_REPEAT;
        if (a == 1) return Double.POSITIVE_INFINITY;
        int phase = 1;
        for (int shots = 1; shots <= a; ++shots) {
            phase = (phase + b) % a;
            if (phase == 0) return (b + 1.0 / shots) * USE_REPEAT;
            if (phase == 1) break;
        }
        return (double) b * USE_REPEAT;
    }

    /** Equal multiplier for both weapons, including every pellet. A longer
     * musical rest pays back exactly the combined damage of held Use. */
    public double scale(double main, double off, double mainDamage, double offDamage) {
        double sum = mainDamage + offDamage;
        if (sum <= 0) return 1;
        double rate = mainDamage / heldInterval(main, off, true) + offDamage / heldInterval(main, off, false);
        return interval * rate / sum;
    }
}
