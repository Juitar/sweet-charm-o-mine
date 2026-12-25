package juitar.sweet_charm_o_mine.combat;

/** One unit of progress is one effective firing interval, including fractional modifiers. */
public final class ShotReserve {
    private int count;
    private double progress;
    private long pausedThrough = Long.MIN_VALUE;

    public int count() { return count; }

    public void tick(long now, double delay, int capacity) {
        if (count >= capacity) {
            count = capacity;
            progress = 0;
        } else if (now > pausedThrough) {
            progress += 1 / Math.max(1, delay);
            if (progress >= 1 - 1e-9) {
                count++;
                progress = count == capacity ? 0 : Math.max(0, progress - 1);
            }
        }
    }

    public void pause(long now, int ticks) {
        pausedThrough = now + ticks;
    }

    public boolean spend() {
        if (count == 0) return false;
        count--;
        return true;
    }

    void sync(int value) { count = value; }
}
