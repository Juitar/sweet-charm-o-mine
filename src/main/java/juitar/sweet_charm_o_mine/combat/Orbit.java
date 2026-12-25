package juitar.sweet_charm_o_mine.combat;

import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;

public interface Orbit {
    int sweetCharm$slot();

    // Fill the largest gaps first so the first two rounds protect opposite sides.
    static int freeSlot(Player player) {
        int count = orbitCapacity.count();
        boolean[] occupied = new boolean[count];
        for (BulletEntity bullet : player.level().getEntitiesOfClass(BulletEntity.class,
                player.getBoundingBox().inflate(8), b -> b.getOwner() == player)) {
            int slot = ((Orbit) bullet).sweetCharm$slot();
            if (slot >= 0 && slot < count) occupied[slot] = true;
        }
        int best = -1, longest = 0, gap = 0;
        for (int i = 0; i < 2 * count; i++) {
            gap = occupied[i % count] ? 0 : gap + 1;
            if (gap == count) return 0;
            if (gap > longest) {
                longest = gap;
                best = (i - gap / 2) % count;
            }
        }
        return best;
    }

    static Vec3 position(Player owner, int slot) {
        double angle = Math.PI * 2 * ((owner.level().getGameTime() % orbitPeriod.count()) / orbitPeriod.get()
                + slot / orbitCapacity.get());
        double radius = orbitRadius.get();
        return owner.getBoundingBox().getCenter().add(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    static boolean hostile(Player owner, Entity target) {
        return target instanceof Mob mob && mob.isAlive() && mob.isPickable() && !owner.isAlliedTo(mob)
                && (mob instanceof Enemy || mob.getTarget() == owner);
    }

    static boolean visible(Player owner, Vec3 point) {
        return owner.level().clip(new ClipContext(owner.getBoundingBox().getCenter(), point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS;
    }

    static EntityHitResult contact(Player owner, Entity round, Vec3 next) {
        Vec3 from = round.position();
        double radius = round.getBbWidth() * .5;
        var sweep = round.getBoundingBox().expandTowards(next.subtract(from)).inflate(radius);
        EntityHitResult closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (Mob mob : owner.level().getEntitiesOfClass(Mob.class, sweep, m -> hostile(owner, m))) {
            var bounds = mob.getBoundingBox().inflate(radius);
            // A mob can walk onto the round between ticks, starting the entire segment inside its box.
            Vec3 point = bounds.contains(from) ? from : bounds.clip(from, next).orElse(null);
            if (point == null || from.distanceToSqr(point) >= distance || !visible(owner, point)
                    || !owner.hasLineOfSight(mob)) continue;
            closest = new EntityHitResult(mob, point);
            distance = from.distanceToSqr(point);
        }
        return closest;
    }

    /** Fraction of this tick's travel before crossing the capture sphere, or -1 if still inside. */
    static double crossing(Vec3 offset, Vec3 velocity, double radius) {
        double c = offset.lengthSqr() - radius * radius;
        if (c >= 0) return 0;
        if (offset.add(velocity).lengthSqr() < radius * radius) return -1;
        double a = velocity.lengthSqr(), b = offset.dot(velocity);
        return Math.min(1, (Math.sqrt(b * b - a * c) - b) / a);
    }
}
