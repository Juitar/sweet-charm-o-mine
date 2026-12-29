package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;

public interface Orbit {
    int sweetCharm$slot();

    int sweetCharm$haloOwnerId();

    double sweetCharm$renderHeight(float partialTick);

    @Mod.EventBusSubscriber(modid = SweetCharm.MODID)
    final class Ring {
        private static final Map<UUID, ArrayDeque<BulletEntity>> RINGS = new HashMap<>();

        private Ring() {}

        private static void prune(Player owner, BulletEntity incoming, ArrayDeque<BulletEntity> deque) {
            Iterator<BulletEntity> it = deque.iterator();
            while (it.hasNext()) {
                BulletEntity b = it.next();
                if (b == incoming || b.isRemoved() || !b.isAlive() || b.level() != owner.level()
                        || ((Orbit) b).sweetCharm$slot() < 0) {
                    it.remove();
                }
            }
        }

        static int claimSlot(Player owner, BulletEntity incoming) {
            int cap = Math.max(1, orbitCapacity.count());
            ArrayDeque<BulletEntity> deque = RINGS.computeIfAbsent(owner.getUUID(), unused -> new ArrayDeque<>());
            prune(owner, incoming, deque);

            int reclaimed = -1;
            while (deque.size() >= cap) {
                BulletEntity oldest = deque.pollFirst();
                if (oldest == null) break;
                int slot = ((Orbit) oldest).sweetCharm$slot();
                if (slot >= 0 && slot < cap) reclaimed = slot;
                if (owner.level() instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                            oldest.getX(), oldest.getY(), oldest.getZ(), 5, 0.08, 0.08, 0.08, 0.04);
                }
                if (!oldest.isRemoved()) oldest.discard();
            }

            int chosen;
            if (reclaimed >= 0) {
                chosen = reclaimed;
            } else {
                boolean[] occupied = new boolean[cap];
                for (BulletEntity b : deque) {
                    int slot = ((Orbit) b).sweetCharm$slot();
                    if (slot >= 0 && slot < cap) occupied[slot] = true;
                }
                chosen = largestGapSlot(occupied, cap);
            }
            deque.addLast(incoming);
            return chosen;
        }

        static void release(Player owner, BulletEntity bullet) {
            if (owner == null) return;
            ArrayDeque<BulletEntity> deque = RINGS.get(owner.getUUID());
            if (deque == null) return;
            deque.remove(bullet);
            if (deque.isEmpty()) RINGS.remove(owner.getUUID());
        }

        static void clear(Player owner) {
            if (owner != null) RINGS.remove(owner.getUUID());
        }

        @SubscribeEvent
        public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
            RINGS.remove(event.getEntity().getUUID());
        }

        @SubscribeEvent
        public static void unload(LevelEvent.Unload event) {
            if (event.getLevel().isClientSide()) return;
            RINGS.values().forEach(deque -> deque.removeIf(b -> b.level() == event.getLevel()));
            RINGS.values().removeIf(ArrayDeque::isEmpty);
        }
    }

    static int claimSlot(Player owner, BulletEntity incoming) {
        return Ring.claimSlot(owner, incoming);
    }

    static void release(Player owner, BulletEntity bullet) {
        Ring.release(owner, bullet);
    }

    // Fill the largest gaps first so the first two rounds protect opposite sides.
    static int largestGapSlot(boolean[] occupied, int count) {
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
        return owner.getBoundingBox().getCenter().add(offset(owner.level().getGameTime(), slot, 0));
    }

    static Vec3 offset(long tick, int slot, double fraction) {
        int period = orbitPeriod.count();
        double angle = Math.PI * 2 * ((tick % period + fraction) / period + slot / orbitCapacity.get());
        double radius = orbitRadius.get();
        return new Vec3(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    static void returned(ServerLevel level, Player owner, Vec3 from, Vec3 to) {
        level.sendParticles(ParticleTypes.REVERSE_PORTAL, from.x, from.y, from.z, 10, .13, .13, .13, .09);
        level.sendParticles(ParticleTypes.PORTAL, to.x, to.y, to.z, 16, .13, .16, .13, .25);
        // A shotgun volley can fill the ring in a single tick. Play one arrival sound per volley.
        var data = owner.getPersistentData();
        long now = level.getGameTime();
        if (!data.contains("scomHaloSound") || data.getLong("scomHaloSound") != now) {
            data.putLong("scomHaloSound", now);
            Resonance.returned(owner);
            level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT,
                    SoundSource.PLAYERS, .48F, 1.25F + level.random.nextFloat() * .18F);
        }
        if (level.getDifficulty() == Difficulty.PEACEFUL || !level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                || level.random.nextDouble() >= endermiteChance.fraction()) return;
        var mite = EntityType.ENDERMITE.create(level);
        if (mite != null) {
            mite.moveTo(to.x, owner.getY(), to.z, owner.getYRot(), 0);
            if (level.noCollision(mite)) level.addFreshEntity(mite);
        }
    }

    static boolean hostile(Player owner, Entity target) {
        return target instanceof Mob mob && mob.isAlive() && mob.isPickable() && !owner.isAlliedTo(mob)
                && (mob instanceof Enemy || mob.getTarget() == owner);
    }

    static boolean canHit(Player owner, LivingEntity target) {
        if (target == owner || !target.isAlive() || !target.isPickable() || target.isSpectator()
                || owner.isAlliedTo(target) || target.isPassengerOfSameVehicle(owner)) {
            return false;
        }
        if (target instanceof Player other) return owner.canHarmPlayer(other);
        if (orbitHitFriendly.get()) return true;
        return hostile(owner, target);
    }

    static boolean visible(Player owner, Vec3 point) {
        return owner.level().clip(new ClipContext(owner.getBoundingBox().getCenter(), point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner)).getType() == HitResult.Type.MISS;
    }

    static EntityHitResult contact(Player owner, Entity round, Vec3 next) {
        Vec3 from = round.position();
        float scale = round instanceof BulletEntity b ? Cocktail.sizeScale(b) : 1.0F;
        double radius = round.getBbWidth() * .5 * scale;
        var sweep = round.getBoundingBox().expandTowards(next.subtract(from)).inflate(radius);
        EntityHitResult closest = null;
        double distance = Double.POSITIVE_INFINITY;
        for (LivingEntity target : owner.level().getEntitiesOfClass(LivingEntity.class, sweep, e -> canHit(owner, e))) {
            var bounds = target.getBoundingBox().inflate(radius);
            // A target can walk onto the round between ticks, starting the entire segment inside its box.
            Vec3 point = bounds.contains(from) ? from : bounds.clip(from, next).orElse(null);
            if (point == null || from.distanceToSqr(point) >= distance || !visible(owner, point)
                    || !owner.hasLineOfSight(target)) continue;
            closest = new EntityHitResult(target, point);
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
