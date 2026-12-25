package juitar.sweet_charm_o_mine.combat;

public final class CombatMath {
    private CombatMath() {}

    public static double saving(double gunAndEnchantCost, double attributeCost, double bonus, double cap) {
        return Math.max(0, Math.min(cap, 1 - gunAndEnchantCost * attributeCost * (1 - bonus)));
    }

    public static int projectiles(int original, boolean shotgun, int factor, int extra, int saved) {
        return (shotgun ? original + extra : original * factor) + saved;
    }

    public static double soloChance(double gap, double damage, double radius, double dangerDamage,
                                    double base, double maximum) {
        if (gap < 0 || gap > radius || damage <= 0 || maximum <= 0) return 0;
        double proximity = 1 - gap / radius;
        double danger = Math.min(1, damage / dangerDamage);
        double floor = Math.min(base, maximum);
        return floor + (maximum - floor) * danger * proximity;
    }

    public static int soloShots(double delay, int budget, int limit, double roll) {
        double count = budget / Math.max(1, delay);
        return Math.min(limit, (int) count + (roll < count % 1 ? 1 : 0));
    }

    public static int chargeLevel(int hits, int step, int maximum) {
        return Math.min(maximum, 1 + (hits - 1) / step);
    }

    public static double headshot(double original, double normal, double nativeBonus) {
        return original > 1 ? original + nativeBonus : normal;
    }
}
