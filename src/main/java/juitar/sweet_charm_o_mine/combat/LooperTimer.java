package juitar.sweet_charm_o_mine.combat;

/** Looper Pedal lifecycle: READY -> RECORDING -> REPLAYING -> COOLDOWN -> READY. */
public record LooperTimer(Phase phase, long start, int ticks) {
    public enum Phase { OFF, READY, RECORDING, REPLAYING, COOLDOWN }
    public static final LooperTimer OFF = new LooperTimer(Phase.OFF, 0, 0);

    public static LooperTimer ready(long now) {
        return new LooperTimer(Phase.READY, now, 0);
    }

    public static LooperTimer recording(long now, int recordSeconds) {
        return new LooperTimer(Phase.RECORDING, now, Math.max(1, recordSeconds) * 20);
    }

    public static LooperTimer replaying(long now, int replayTicks) {
        return new LooperTimer(Phase.REPLAYING, now, Math.max(1, replayTicks));
    }

    public static LooperTimer cooldown(long now, int cooldownSeconds) {
        return cooldownTicks(now, cooldownSeconds * 20);
    }

    static LooperTimer cooldownTicks(long now, int ticks) {
        return ticks <= 0 ? ready(now) : new LooperTimer(Phase.COOLDOWN, now, ticks);
    }

    public double progress(long now, float partial) {
        if (ticks <= 0) return phase == Phase.READY ? 1 : 0;
        return Math.min(1, Math.max(0, (now - start + (double) partial) / ticks));
    }
}
