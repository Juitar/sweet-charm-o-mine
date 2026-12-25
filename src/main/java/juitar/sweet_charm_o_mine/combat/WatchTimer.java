package juitar.sweet_charm_o_mine.combat;

/** Each phase snapshots its own duration. Ready time has no deadline. */
public record WatchTimer(Phase phase, long start, int ticks) {
    public enum Phase { OFF, CHARGING, READY, ACTIVE }
    public static final WatchTimer OFF = new WatchTimer(Phase.OFF, 0, 0);

    public static WatchTimer equip(long now, int cooldownSeconds) {
        return cooldownSeconds == 0 ? new WatchTimer(Phase.READY, now, 0)
                : new WatchTimer(Phase.CHARGING, now, cooldownSeconds * 20);
    }

    public WatchTimer advance(long now, int cooldownSeconds) {
        if (phase == Phase.ACTIVE && now >= start + ticks) {
            return equip(start + ticks, cooldownSeconds).advance(now, cooldownSeconds);
        }
        if (phase == Phase.CHARGING && now >= start + ticks) {
            return new WatchTimer(Phase.READY, start + ticks, 0);
        }
        return this;
    }

    public WatchTimer fire(long now, int durationSeconds) {
        return phase == Phase.READY ? new WatchTimer(Phase.ACTIVE, now, durationSeconds * 20) : this;
    }

    public double progress(long now, float partial) {
        if (ticks == 0) return phase == Phase.READY ? 1 : 0;
        return Math.min(1, Math.max(0, (now - start + (double) partial) / ticks));
    }
}
