package juitar.sweet_charm_o_mine.combat;

/** A main-hand downbeat and offhand answers on one repeating grid, shared by server and HUD. */
public record Duet(long mainSlot, int mainDelay, long offSlot, int offDelay, long mainReady, long offReady) {
    public static final int MAIN = 1, OFF = 2;

    public Duet {
        if (mainDelay < Groove.BEAT || offDelay < Groove.BEAT) throw new IllegalArgumentException("Invalid duet period");
    }

    // Both voices divide the same four-beat bar. Allow a small overrun (14 -> 12,
    // 26/28 -> 24) instead of halving the tempo or flipping accents every bar.
    static int period(int delay) {
        int period = Groove.BEAT;
        while (delay > period + Math.min(4, period / 6) && period <= Integer.MAX_VALUE / 2) {
            period *= 2;
        }
        return period;
    }

    public long main() { return mainSlot; }
    public long off() { return offSlot; }

    /** The backing plays this pattern even if an early shot already spent the cue. */
    public int pulseHand(long tick) {
        if ((tick - mainSlot) % mainDelay == 0) return MAIN;
        if ((tick - offSlot) % offDelay == 0) return OFF;
        return 0;
    }

    public int hands() { return mainSlot < offSlot ? MAIN : OFF; }
    public long ready() { return hands() == MAIN ? mainReady : offReady; }
    public long scoreTick() { return Math.min(mainSlot, offSlot); }
    public long next() { return scoreTick(); }

    // An external lock can close part or all of a window, never move its center.
    private static long playable(long slot, int period, long ready, int window) {
        long blocked = ready - slot - window;
        return blocked <= 0 ? slot : slot + (blocked + period - 1) / period * period;
    }

    Duet fit(long main, long off, int window) {
        return new Duet(playable(mainSlot, mainDelay, main, window), mainDelay,
                playable(offSlot, offDelay, off, window), offDelay, main, off);
    }

    public Duet after() {
        return hands() == MAIN
                ? new Duet(mainSlot + mainDelay, mainDelay, offSlot, offDelay, 0, offReady)
                : new Duet(mainSlot, mainDelay, offSlot + offDelay, offDelay, mainReady, 0);
    }

    public boolean expired(long now, int window) {
        return now - next() > window;
    }

    public Duet at(long now, int window) {
        if (!expired(now, window)) return this;
        long first = now - window;
        long a = main() < first ? mainSlot + ((first - mainSlot + mainDelay - 1) / mainDelay) * mainDelay : mainSlot;
        long b = off() < first ? offSlot + ((first - offSlot + offDelay - 1) / offDelay) * offDelay : offSlot;
        return new Duet(a, mainDelay, b, offDelay, a == mainSlot ? mainReady : 0, b == offSlot ? offReady : 0);
    }
}
