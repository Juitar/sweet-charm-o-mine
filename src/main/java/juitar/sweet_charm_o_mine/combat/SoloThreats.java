package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.DUNLOP_PICK;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class SoloThreats {
    private SoloThreats() {}

    private static final Map<Projectile, Vec3> IMPACTS = new WeakHashMap<>();
    private static final Map<Projectile, Set<UUID>> SEEN = new WeakHashMap<>();
    private static final Map<Player, Threats> PLAYERS = new WeakHashMap<>();
    private static final class Threats {
        long hurtAt = Long.MIN_VALUE;
        final Map<Integer, Roll> volleys = new HashMap<>();
    }

    // Reusing the same random value makes the strongest miss determine the chance
    // for the entire volley. Once successful it cannot produce another Solo.
    static final class Roll {
        final long until;
        final double value;
        boolean used;

        Roll(long until, double value) {
            this.until = until;
            this.value = value;
        }

        boolean tryChance(double chance) {
            if (used || value >= chance) return false;
            used = true;
            return true;
        }
    }

    static void clear(Player player) { PLAYERS.remove(player); }

    static void hurt(ServerPlayer player) {
        Threats state = PLAYERS.get(player);
        if (state == null && !DUNLOP_PICK.get().isEquippedBy(player)) return;
        if (state == null) PLAYERS.put(player, state = new Threats());
        state.hurtAt = player.level().getGameTime();
        for (Roll roll : state.volleys.values()) roll.used = true;
    }

    private static boolean eligible(ServerPlayer player, Entity owner) {
        if (owner == player || !player.isAlive() || player.isSpectator() || player.isAlliedTo(owner)) return false;
        if (owner instanceof Player other) return other.canHarmPlayer(player);
        return owner instanceof Enemy || owner instanceof Mob mob && mob.getTarget() == player;
    }

    private static void nearMiss(ServerPlayer player, Entity owner, double gap, double damage) {
        if (soloGrazeMax.get() <= 0 || !DUNLOP_PICK.get().isEquippedBy(player)) return;
        long now = player.level().getGameTime();
        Threats state = PLAYERS.computeIfAbsent(player, p -> new Threats());
        if (now == state.hurtAt) return;
        state.volleys.values().removeIf(r -> now >= r.until);
        Roll roll = state.volleys.computeIfAbsent(owner.getId(),
                id -> new Roll(now + soloVolleyTicks.count(), player.getRandom().nextDouble()));
        double chance = CombatMath.soloChance(gap, damage, soloGrazeRadius.get(), soloDangerDamage.get(),
                soloGrazeBase.fraction(), soloGrazeMax.fraction());
        if (roll.tryChance(chance)) Solo.arm(player);
    }

    private static boolean mark(Projectile shot, ServerPlayer player) {
        return SEEN.computeIfAbsent(shot, p -> new HashSet<>()).add(player.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void impact(ProjectileImpactEvent event) {
        Projectile shot = event.getProjectile();
        if (shot.level().isClientSide) return;
        HitResult hit = event.getRayTraceResult();
        if (hit instanceof EntityHitResult entity && entity.getEntity() instanceof ServerPlayer player) mark(shot, player);
        // Some projectiles advance a full tick even after hitting a wall.
        if (hit.getType() == HitResult.Type.BLOCK || hit.getType() == HitResult.Type.ENTITY) {
            IMPACTS.put(shot, hit.getLocation());
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void hit(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Entity direct = event.getSource().getDirectEntity();
        if (direct instanceof Projectile shot) mark(shot, player);
        // A connected melee swing, including a shield block, is not a miss.
        if (direct instanceof Mob mob && mob.getTarget() == player && DUNLOP_PICK.get().isEquippedBy(player)) {
            var state = PLAYERS.computeIfAbsent(player, p -> new Threats());
            long now = player.level().getGameTime();
            state.volleys.values().removeIf(r -> now >= r.until);
            state.volleys.put(mob.getId(), new Roll(player.level().getGameTime() + soloVolleyTicks.count(), 1));
        }
    }

    public static void swing(Mob mob) {
        if (!(mob.getTarget() instanceof ServerPlayer player) || mob instanceof RangedAttackMob
                || !eligible(player, mob) || !mob.hasLineOfSight(player)) return;
        double gap = Math.max(0, Math.sqrt(mob.getPerceivedTargetDistanceSquareForMeleeAttack(player))
                - Math.sqrt(mob.getMeleeAttackRangeSqr(player)));
        if (gap <= soloGrazeRadius.get() && mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
            nearMiss(player, mob, gap, mob.getAttributeValue(Attributes.ATTACK_DAMAGE));
        }
    }

    public static void afterFlight(Projectile shot) {
        Vec3 impact = IMPACTS.remove(shot);
        if (!(shot.level() instanceof ServerLevel level) || level.players().isEmpty() || shot.noPhysics) return;
        Vec3 end = impact == null ? shot.position() : impact;
        if (end.distanceToSqr(shot.xOld, shot.yOld, shot.zOld) < 1e-8) return;
        if (!(shot.getOwner() instanceof LivingEntity owner)) return;
        if (!(shot instanceof AbstractArrow || shot instanceof BulletEntity || shot instanceof AbstractHurtingProjectile
                || shot instanceof ShulkerBullet || shot instanceof LlamaSpit || shot instanceof FireworkRocketEntity
                || shot instanceof ThrownPotion || owner instanceof Enemy && !(shot instanceof ThrowableItemProjectile))) return;
        Vec3 start = new Vec3(shot.xOld, shot.yOld, shot.zOld);
        for (ServerPlayer player : level.players()) if (player != owner) pass(player, shot, owner, start, end);
    }

    public static void pass(ServerPlayer player, Projectile shot, LivingEntity owner, Vec3 from, Vec3 to) {
        double radius = soloGrazeRadius.get();
        var box = player.getBoundingBox();
        if (Math.min(from.x, to.x) > box.maxX + radius || Math.max(from.x, to.x) < box.minX - radius
                || Math.min(from.z, to.z) > box.maxZ + radius || Math.max(from.z, to.z) < box.minZ - radius
                || !eligible(player, owner)) return;
        Vec3 point = GrazePath.closestPass(box, from, to, radius);
        if (point == null || !mark(shot, player) || !Orbit.visible(player, point)) return;
        nearMiss(player, owner, Math.sqrt(box.distanceToSqr(point)), power(shot, from.distanceTo(to)));
    }

    private static double power(Projectile shot, double speed) {
        if (shot instanceof BulletEntity bullet) return bullet.getDamage();
        if (shot instanceof ThrownTrident) return 8;
        if (shot instanceof AbstractArrow arrow) return Math.ceil(arrow.getBaseDamage() * speed);
        if (shot instanceof LargeFireball || shot instanceof DragonFireball) return 12;
        if (shot instanceof WitherSkull) return 8;
        if (shot instanceof SmallFireball) return 5;
        if (shot instanceof LlamaSpit) return 1;
        // Many mod projectiles don't expose pre-hit damage. Use a modest estimate.
        return 4;
    }
}
