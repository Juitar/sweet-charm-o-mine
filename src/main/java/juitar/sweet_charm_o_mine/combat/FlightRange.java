package juitar.sweet_charm_o_mine.combat;

import net.minecraft.world.phys.Vec3;

/** Distance is measured along the projectile's path, independently of the shooter's position. */
public interface FlightRange {
    void sweetCharm$setFlightRange(double distance);

    static Vec3 clip(Vec3 motion, double remaining) {
        double length = motion.length();
        return length <= remaining || length == 0 ? motion : motion.scale(remaining / length);
    }

    static double spend(double remaining, double travelled) {
        double left = remaining - travelled;
        return left < 1e-8 ? 0 : left;
    }
}
