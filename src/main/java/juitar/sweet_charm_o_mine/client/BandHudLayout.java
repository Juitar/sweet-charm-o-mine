package juitar.sweet_charm_o_mine.client;

/** Vanilla GUI pixels. The rhythm row and the two accessory indicators occupy different safe areas. */
public final class BandHudLayout {
    public static final int BEAT_HALF_WIDTH = 67, PEDAL_WIDTH = 32, PICK_WIDTH = 35;
    public static final int PICK_OFFSET = PEDAL_WIDTH + 5;
    private static final int HOTBAR_HALF = 91, OFFHAND = 29;

    private BandHudLayout() {}

    public record Beat(int x, int y, float scale, int reservedHeight) {}
    public record Dock(int x, int pedalY, int pickX, int pickY, float scale) {}

    /** Count half-hearts using vanilla's rounding before and after the pending deduction. */
    public static int heldHealth(float current, float debt) {
        if (!(current > 0 && debt > 0)) return 0;
        int visible = (int) Math.ceil(current);
        int safe = (int) Math.ceil(Math.max(0, current - debt));
        // Even a fractional debt that doesn't cross a half-heart boundary needs a warning.
        return Math.max(1, visible - safe);
    }

    /** A stacked row reuses the same twenty half-heart positions for every layer. */
    public static boolean heldInRow(int health, int held, int halfSlot) {
        return halfSlot >= 0 && halfSlot < Math.min(20, health)
                && Math.floorMod(health - 1 - halfSlot, 20) < held;
    }

    /** Forge increments leftHeight for the armor row even when there is no armor to display. */
    public static Beat beat(int width, int height, int leftHeight, int rightHeight, boolean emptyArmor,
                            float scale, int lift) {
        int left = leftHeight - (emptyArmor ? 10 : 0);
        int occupied = Math.max(49, Math.max(left, rightHeight));
        int x = width / 2;
        int safeTop = height / 2 + 24;
        // With an extreme health or mount stack, use the less crowded half above the opposite row.
        if (height - occupied - 10 * scale + 4 < safeTop) {
            x += left >= rightHeight ? 49 : -49;
            scale = Math.min(scale, 40f / BEAT_HALF_WIDTH);
            occupied = Math.max(49, Math.min(left, rightHeight));
        }
        int half = (int) Math.ceil(5 * scale);
        int baseline = height - occupied - half + 4;
        int y = Math.max(safeTop + half, baseline - lift);
        return new Beat(x, y, scale, height - y + half + 11);
    }

    /** Keep the pedal fixed when a temporary Pick gauge appears, even at the offhand boundary. */
    public static Dock dock(int width, int height, boolean paired, float scale, int inset, int lift) {
        int limit = width / 2 - HOTBAR_HALF - OFFHAND - 2;
        int slotWidth = Math.max(PEDAL_WIDTH, PICK_WIDTH);
        scale = Math.min(scale, Math.max(1, limit - 2) / (float) slotWidth);
        int x = Math.max(2, Math.min(7 + inset, limit - (int) Math.ceil(slotWidth * scale)));
        int y = height - 12 - Math.min(lift, Math.max(0, height / 3 - 24));
        int beside = x + Math.round(PICK_OFFSET * scale);
        boolean stacked = paired && beside + Math.ceil(PICK_WIDTH * scale) > limit;
        int pickX = paired && !stacked ? beside : x;
        int pickY = y - (stacked ? Math.round(14 * scale) : 0);
        return new Dock(x, y - Math.round(5 * scale), pickX, pickY, scale);
    }
}
