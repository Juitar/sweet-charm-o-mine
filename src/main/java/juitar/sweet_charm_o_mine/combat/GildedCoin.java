package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.Optional;
import java.util.function.Predicate;

import static juitar.sweet_charm_o_mine.config.CombatConfig.coinHitboxBonus;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.GILDED_COIN;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class GildedCoin {
    // Avoid a world query per moving projectile in dimensions with no active coin rings.
    private static final Map<Level, Long> ACTIVE_RINGS = new WeakHashMap<>();

    private GildedCoin() {}

    public static double radiusBonus(BulletEntity bullet) {
        return bullet.getPersistentData().getDouble("scomHitboxBonus");
    }

    @Nullable
    public static EntityHitResult findEntityHit(Level level, Entity projectile, Vec3 start, Vec3 end,
                                                AABB searchBox, Predicate<Entity> filter, double bonus) {
        return findEntityHit(level, projectile, start, end, searchBox, filter, bonus, 1.0F);
    }

    @Nullable
    public static EntityHitResult findEntityHit(Level level, Entity projectile, Vec3 start, Vec3 end,
                                                AABB searchBox, Predicate<Entity> filter, double bonus, float scale) {
        double safeScale = Math.max(0.25D, scale);
        double margin = 0.3D * safeScale * (1.0D + Math.max(0.0D, bonus));
        double closest = Double.MAX_VALUE;
        Entity hitEntity = null;
        Vec3 hitPos = null;
        AABB expanded = searchBox.inflate(margin);
        for (Entity candidate : level.getEntities(projectile, expanded, filter)) {
            AABB box = candidate.getBoundingBox().inflate(margin);
            Optional<Vec3> clip = box.contains(start) ? Optional.of(start) : box.clip(start, end);
            if (clip.isEmpty()) continue;
            double dist = start.distanceToSqr(clip.get());
            if (dist < closest) {
                closest = dist;
                hitEntity = candidate;
                hitPos = clip.get();
            }
        }
        return hitEntity == null ? null : new EntityHitResult(hitEntity, hitPos);
    }

    public static boolean canIntercept(BulletEntity bullet, @Nullable Entity owner, Projectile target) {
        if (bullet.isRemoved() || target == bullet || !target.isAlive() || target.isRemoved()) return false;
        if (CombatConfig.isProtectedProjectile(target)) return false;
        Entity targetOwner = target.getOwner();
        if (owner != null && targetOwner != null) {
            if (targetOwner == owner || owner.isAlliedTo(targetOwner)) return false;
        }
        CompoundTag seen = bullet.getPersistentData().getCompound("scomIntercepted");
        return !seen.contains(target.getStringUUID());
    }

    public static void syncOrbit(BulletEntity bullet, Player owner) {
        var data = bullet.getPersistentData();
        boolean equipped = GILDED_COIN.get().isEquippedBy(owner);
        if (equipped) ACTIVE_RINGS.put(bullet.level(), bullet.level().getGameTime());
        if (equipped == data.getBoolean("scomGildedCoin")) return;
        if (equipped) apply(bullet, owner);
        else {
            data.remove("scomGildedCoin");
            data.remove("scomHitboxBonus");
        }
    }

    private static double margin(BulletEntity bullet) {
        double scale = Math.max(0.25D, Cocktail.sizeScale(bullet));
        return 0.3D * scale * (1 + Math.max(0, radiusBonus(bullet))) + bullet.getBbWidth() * 0.5D * scale;
    }

    // A fast arrow can cross the whole ring and hit its victim before the next orbit tick.
    // Stop at the real impact, so a wall in front of the ring still wins.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeImpact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (interceptIncoming(shot, shot.position(), event.getRayTraceResult().getLocation())) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.STOP_AT_CURRENT_NO_DAMAGE);
        }
    }

    public static boolean interceptIncoming(Projectile shot, Vec3 start, Vec3 end) {
        if (shot.level().isClientSide || shot.isRemoved() || start.distanceToSqr(end) < 1e-8
                || shot instanceof Orbit orbit && orbit.sweetCharm$slot() >= 0) return false;
        // If the incoming projectile ticks first, the ring was last updated one tick ago.
        Long active = ACTIVE_RINGS.get(shot.level());
        if (active == null || active < shot.level().getGameTime() - 1) return false;
        double halfWidth = shot.getBbWidth() * .5;
        // Search by the incoming path, then test the exact hitbox of each occupied slot.
        AABB search = new AABB(start, end).inflate(1 + halfWidth, 1 + shot.getBbHeight(), 1 + halfWidth);
        BulletEntity closest = null;
        Vec3 impact = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (BulletEntity round : shot.level().getEntitiesOfClass(BulletEntity.class, search,
                b -> ((Orbit) b).sweetCharm$slot() >= 0 && b.getPersistentData().getBoolean("scomGildedCoin"))) {
            if (!(round.getOwner() instanceof Player owner) || !canIntercept(round, owner, shot)) continue;
            double reach = margin(round);
            double horizontal = reach + halfWidth;
            double vertical = Math.max(reach, owner.getBbHeight() * .5);
            // Projectile positions are at the bottom of their boxes.
            var box = new AABB(round.position(), round.position()).inflate(horizontal, vertical, horizontal)
                    .expandTowards(0, -shot.getBbHeight(), 0);
            Vec3 point = box.contains(start) ? start : box.clip(start, end).orElse(null);
            if (point == null || start.distanceToSqr(point) >= nearest || !Orbit.visible(owner, point)) continue;
            closest = round;
            impact = point;
            nearest = start.distanceToSqr(point);
        }
        if (closest == null) return false;
        resolve(closest, shot, impact, start.subtract(end));
        return true;
    }

    public static int interceptSegment(BulletEntity bullet, Vec3 start, Vec3 end) {
        return interceptSegmentAt(bullet, start, end) != null ? 1 : 0;
    }

    @Nullable
    public static Vec3 interceptSegmentAt(BulletEntity bullet, Vec3 start, Vec3 end) {
        if (bullet.level().isClientSide || bullet.isRemoved()
                || !bullet.getPersistentData().getBoolean("scomGildedCoin")) return null;
        Entity owner = bullet.getOwner();
        double margin = margin(bullet);
        boolean orbiting = ((Orbit) bullet).sweetCharm$slot() >= 0;
        double vertical = orbiting && owner != null ? Math.max(margin, owner.getBbHeight() * .5) : margin;
        AABB sweep = new AABB(start, end).inflate(margin + .5, vertical + .5, margin + .5);
        record Hit(Projectile projectile, Vec3 point, double distSqr) {}
        Hit closest = null;
        for (Projectile candidate : bullet.level().getEntitiesOfClass(Projectile.class, sweep,
                p -> canIntercept(bullet, owner, p))) {
            AABB box = candidate.getBoundingBox().inflate(margin, vertical, margin);
            Optional<Vec3> clip = box.contains(start) ? Optional.of(start) : box.clip(start, end);
            if (clip.isEmpty() || orbiting && owner instanceof Player player && !Orbit.visible(player, clip.get())) continue;
            double d2 = start.distanceToSqr(clip.get());
            if (closest == null || d2 < closest.distSqr()) {
                closest = new Hit(candidate, clip.get(), d2);
            }
        }
        if (closest == null || closest.projectile.isRemoved()) return null;
        resolve(bullet, closest.projectile, closest.point, end.subtract(start));
        return closest.point;
    }

    private static void resolve(BulletEntity bullet, Projectile incoming, Vec3 impact, Vec3 travel) {
        Entity owner = bullet.getOwner();
        Entity attacker = incoming.getOwner();
        // A special ammo callback can spawn more projectiles at this very point.
        bullet.getPersistentData().remove("scomGildedCoin");
        discard(incoming);
        Direction face = travel.lengthSqr() > 1e-8
                ? Direction.getNearest(-travel.x, -travel.y, -travel.z)
                : Direction.UP;
        BlockHitResult synthetic = new BlockHitResult(impact, face, BlockPos.containing(impact), false);
        try {
            bullet.setPos(impact);
            Resonance.intercepted(owner, attacker);
            if (owner instanceof ServerPlayer sp) Looper.recordBlockHit(sp, bullet, synthetic);
            ((BulletHitAccess) bullet).sweetCharm$blockImpact(synthetic);
        } catch (RuntimeException ex) {
            SweetCharm.LOG.warn("Coin impact failed for {} at {}", bullet.getType(), impact, ex);
        } finally {
            discard(bullet);
        }
        if (bullet.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.CRIT, impact.x, impact.y, impact.z, 5, 0.08, 0.08, 0.08, 0.08);
            server.playSound(null, impact.x, impact.y, impact.z,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.8F);
        }
    }

    private static void discard(Projectile projectile) {
        if (projectile instanceof BulletEntity round && round.getOwner() instanceof Player player) {
            Orbit.release(player, round);
            SlimeBounces.unregister(player, round);
        }
        if (!projectile.isRemoved()) projectile.discard();
    }

    public static void apply(BulletEntity bullet, Player owner) {
        bullet.getPersistentData().putBoolean("scomGildedCoin", true);
        bullet.getPersistentData().putDouble("scomHitboxBonus", coinHitboxBonus.fraction());
    }
}
