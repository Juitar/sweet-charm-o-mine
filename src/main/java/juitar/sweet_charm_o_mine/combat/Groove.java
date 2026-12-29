package juitar.sweet_charm_o_mine.combat;

/** One server clock per performer. A bar is fixed, even when a weapon plays across its boundary. */
public final class Groove {
    public static final int BEAT = 12, HALF = BEAT / 2, BAR = BEAT * 4, PHRASE = BEAT * 2;
    public static final int DEFAULT_WINDOW = 3, MAX_LEVEL = 4;
    public enum Mode {
        TAP, SUSTAIN, ALTERNATE;

        public int interval(double delay) {
            return spacing(delay, this != TAP);
        }
    }

    /** Anchor strokes to the music, including after a rest, miss or early input. */
    public static boolean downstroke(long elapsed) {
        return Math.floorMod(elapsed, BAR) < PHRASE;
    }
    private final long start;
    // next stays on the score. A late shot can delay this cue without shifting the next bar.
    private long next, end, readyAt;
    private int spacing, window, beatWindow, level, count, recoveryLead;
    private long lastPlayed = Long.MIN_VALUE;
    private long guardUntil = Long.MIN_VALUE;
    private boolean missed;
    private Duet duet;

    public Groove(long start, int spacing) {
        this(start, spacing, DEFAULT_WINDOW);
    }

    public Groove(long start, int spacing, int requestedWindow) {
        this.start = start;
        next = start;
        end = start + BAR;
        this.spacing = spacing;
        setWindows(requestedWindow);
    }

    // At least one tick between targets must remain a miss, even on the six-tick grid.
    private static int windowFor(int spacing, int requested) {
        return Math.min(Math.max(0, requested), Math.max(0, (spacing - 2) / 2));
    }

    private void setWindows(int requestedWindow) {
        window = windowFor(spacing, requestedWindow);
        // The sweep dash uses full musical beats even when the gun fires on eighth notes.
        beatWindow = windowFor(BEAT, requestedWindow);
    }

    public static int spacing(double delay, boolean continuous) {
        return continuous ? PHRASE : Math.max(1, (int) Math.ceil(delay / HALF - 1e-7)) * HALF;
    }

    public static double compensation(double delay, int spacing, double cap) {
        return Math.max(1, Math.min(1 + cap, spacing / Math.max(1, delay)));
    }

    public static int recordingTicks(int seconds, boolean band) {
        return band ? Math.max(1, Math.round(seconds * 20f / BAR)) * BAR : Math.max(1, seconds) * 20;
    }

    /** One input tick locally, up to four ticks for the snapshot and return trip online. */
    public static int inputLead(int latencyMs) {
        return Math.max(1, Math.min(4, Math.round(latencyMs / 50f)));
    }

    public long start() { return start; }
    public long next() { return duet == null ? Math.max(next, readyAt + recoveryLead) : duet.next(); }
    public long readyAt() { return duet == null ? readyAt : duet.ready(); }
    public int correction() { return (int) (next() - next); }
    public int spacing() { return spacing; }
    public int window() { return window; }
    public int level() { return level; }
    public boolean accent() { return level == MAX_LEVEL && Math.floorMod(next - start, BAR) == 0; }
    public Duet duet() { return duet; }
    public boolean inTime(long tick) {
        return (readyAt() == 0 || tick >= readyAt()) && Math.abs(next() - tick) <= window
                && (duet == null || !duet.expired(tick, window));
    }
    public boolean nearBeat(long tick) {
        return tick >= start - beatWindow && Math.floorMod(tick - start + beatWindow, BEAT) <= 2 * beatWindow;
    }

    /** A small overrun follows the real cooldown. A fully blocked cue waits for the
     * next eighth. Neither changes the band clock, forces a shot or spends the cue. */
    public void deferUntil(long ready, boolean heldShot) {
        if (guardUntil != Long.MIN_VALUE) return;
        if (heldShot && ready > next()) missed = true;
        readyAt = ready;
        recoveryLead = 0;
        if (ready > next + window) next += Math.floorDiv(ready - next + HALF - 1, HALF) * HALF;
    }

    /** Recovery from a confirmed shot can drift past the original window over several late taps.
     * Carry whole eighths into the score and keep the residual delay exact, without rounding up. */
    void recoverUntil(long ready, int latencyMs) {
        readyAt = ready;
        // The client starts a full timer on receipt. Center the cue on the expected return
        // of a usable press so network transit does not consume the player's late window.
        recoveryLead = ready == 0 ? 0 : inputLead(latencyMs);
        long target = ready + recoveryLead;
        if (target > next) next += (target - next) / HALF * HALF;
    }

    /** Melee recovery is independent of the backing eighths (a diamond axe takes 20 ticks). */
    public void fitSwing(long ready) {
        if (ready > next + window) next = ready;
    }

    // Keep this slot and its bar unsettled during shield startup. A release or a timeout
    // restores normal expiry, including a miss if the original window has already closed.
    public void raiseGuard(long tick) {
        guardUntil = duet == null && inTime(tick) ? tick + BEAT : Long.MIN_VALUE;
    }

    public void releaseGuard() { guardUntil = Long.MIN_VALUE; }

    // A new weapon can have the same rhythm as the old one, so retime may be a no-op.
    void resetWeapon() {
        releaseGuard();
        readyAt = 0;
        recoveryLead = 0;
        if (duet != null) {
            duet = new Duet(duet.mainSlot(), duet.mainDelay(), duet.offSlot(), duet.offDelay(), 0, 0);
            next = duet.scoreTick();
        }
    }

    public boolean block(long tick) {
        if (tick > guardUntil) return false;
        reserve();
        confirm();
        // A fast weapon may have had an entire extra window during this guard.
        // Skip that unplayable cue without giving it credit or breaking the streak.
        while (next < tick - window) step();
        advance(tick);
        return true;
    }

    private boolean expired(long now) {
        return duet == null ? next() < now - window && now > guardUntil : duet.expired(now, window);
    }

    private void step() {
        releaseGuard();
        readyAt = 0;
        recoveryLead = 0;
        if (duet == null) next += spacing;
        else {
            duet = duet.after();
            next = duet.scoreTick();
        }
    }

    // No lost shots when the next target occurs on beat one and the player hits it slightly early.
    public void advance(long now) {
        while (now >= end - window) {
            while (next < end && expired(now)) {
                missed = true;
                step();
            }
            // A wide window can keep the last shot of the old bar playable until this tick.
            if (next < end) break;
            if (missed) level = Math.max(0, level - 1);
            else if (count > 0) level = Math.min(MAX_LEVEL, level + 1);
            count = 0;
            missed = false;
            end += BAR;
        }
        while (expired(now)) {
            missed = true;
            step();
        }
    }

    public void retime(long now, int interval) {
        retime(now, interval, DEFAULT_WINDOW);
    }

    public void retime(long now, int interval, int requestedWindow) {
        setWindows(requestedWindow);
        advance(now);
        if (duet == null && spacing == interval) return;
        releaseGuard();
        duet = null;
        readyAt = 0;
        recoveryLead = 0;
        spacing = interval;
        setWindows(requestedWindow);
        // Never replay a spent beat or reopen a bar already scored with a different weapon.
        long first = Math.max(Math.max(end - BAR, now - window), lastPlayed + 1);
        next = start + Math.floorDiv(first - start + spacing - 1, spacing) * spacing;
        advance(now);
    }

    public void pair(long now, int main, int off, int requestedWindow) {
        releaseGuard();
        setWindows(requestedWindow);
        advance(now);
        int lead = Duet.period(main);
        int reply = Duet.period(off);
        spacing = Math.min(lead, reply) / 2;
        setWindows(requestedWindow);
        if (duet != null && duet.mainDelay() == lead && duet.offDelay() == reply) return;
        long first = Math.max(Math.max(end - BAR, now - window), lastPlayed + 1);
        long a = aligned(first, lead);
        long b = aligned(first - spacing, reply) + spacing;
        readyAt = 0;
        recoveryLead = 0;
        duet = new Duet(a, lead, b, reply, 0, 0);
        next = duet.scoreTick();
        advance(now);
    }

    private long aligned(long first, int delay) {
        return start + Math.floorDiv(first - start + delay - 1, delay) * delay;
    }

    public void fitPair(long mainReady, long offReady, boolean held) {
        if (mainReady == duet.mainReady() && offReady == duet.offReady()) return;
        missed |= held && (mainReady > duet.main() || offReady > duet.off());
        duet = duet.fit(mainReady, offReady, window);
        next = duet.scoreTick();
    }

    private void reserve() {
        lastPlayed = next();
        step();
    }

    private void confirm() { ++count; }
    public void miss() { missed = true; }

    public boolean play(long tick) {
        advance(tick);
        if (!inTime(tick)) {
            missed = true;
            return false;
        }
        reserve();
        confirm();
        return true;
    }
}
