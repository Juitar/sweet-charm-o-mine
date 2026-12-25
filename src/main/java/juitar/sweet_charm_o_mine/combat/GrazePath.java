package juitar.sweet_charm_o_mine.combat;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A finished pass, measured against the player's hitbox, not the camera or projectile end point. */
public final class GrazePath {
    private GrazePath() {}

    public static Vec3 closestPass(AABB body, Vec3 from, Vec3 to, double radius) {
        Vec3 motion = to.subtract(from);
        if (motion.lengthSqr() < 1e-8 || !body.inflate(radius).intersects(new AABB(from, to))) return null;
        // Wait until the projectile passes the player's centre plane. A shot still
        // approaching the player could turn into a direct hit on the next tick.
        Vec3 center = body.getCenter();
        if (motion.dot(center.subtract(from)) < 0 || motion.dot(center.subtract(to)) > 0) return null;
        if (body.contains(from) || body.contains(to) || body.clip(from, to).isPresent()) return null;

        // Squared distance to an AABB is convex along a line. Find the point where
        // its derivative changes sign, including parallel passes beside a flat face.
        double lo = 0, hi = 1;
        double t = motion.dot(center.subtract(from)) / motion.lengthSqr();
        for (int i = 0; i < 28; i++) {
            double dx = offset(from.x + motion.x * t, body.minX, body.maxX);
            double dy = offset(from.y + motion.y * t, body.minY, body.maxY);
            double dz = offset(from.z + motion.z * t, body.minZ, body.maxZ);
            double slope = dx * motion.x + dy * motion.y + dz * motion.z;
            if (Math.abs(slope) < 1e-14) break;
            if (slope < 0) lo = t;
            else hi = t;
            t = (lo + hi) * .5;
        }
        Vec3 point = from.add(motion.scale(t));
        return body.distanceToSqr(point) <= radius * radius ? point : null;
    }

    private static double offset(double pos, double min, double max) {
        return pos - Math.max(min, Math.min(max, pos));
    }
}
