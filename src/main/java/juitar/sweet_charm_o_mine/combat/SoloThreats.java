package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

import static juitar.sweet_charm_o_mine.config.CombatConfig.pickGrazeRadius;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.DUNLOP_PICK;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class SoloThreats {
    private SoloThreats() {}

    private static final Map<Projectile, Vec3> IMPACTS = new WeakHashMap<>();
    private static final Map<Projectile, Set<UUID>> SEEN = new WeakHashMap<>();

    static void clear(Player player) {
        // Seen sets are weakly keyed by projectile.
    }

    private static boolean eligible(ServerPlayer player, Entity owner) {
        if (owner == player || !player.isAlive() || player.isSpectator() || player.isAlliedTo(owner)) return false;
        if (owner instanceof Player other) return other.canHarmPlayer(player);
        return owner instanceof Enemy || owner instanceof Mob mob && mob.getTarget() == player;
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
        if (hit.getType() == HitResult.Type.BLOCK || hit.getType() == HitResult.Type.ENTITY) {
            IMPACTS.put(shot, hit.getLocation());
        }
    }

    public static void swing(Mob mob) {
        if (!(mob.getTarget() instanceof ServerPlayer player) || mob instanceof RangedAttackMob
                || !DUNLOP_PICK.get().isEquippedBy(player)
                || !eligible(player, mob) || !mob.hasLineOfSight(player)) return;
        double gap = Math.max(0, Math.sqrt(mob.getPerceivedTargetDistanceSquareForMeleeAttack(player))
                - Math.sqrt(mob.getMeleeAttackRangeSqr(player)));
        if (gap <= Resonance.stronger(player, pickGrazeRadius.get())) {
            Solo.onGraze(player);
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
        if (!DUNLOP_PICK.get().isEquippedBy(player)) return;
        double radius = Resonance.stronger(player, pickGrazeRadius.get());
        var box = player.getBoundingBox();
        if (Math.min(from.x, to.x) > box.maxX + radius || Math.max(from.x, to.x) < box.minX - radius
                || Math.min(from.z, to.z) > box.maxZ + radius || Math.max(from.z, to.z) < box.minZ - radius
                || !eligible(player, owner)) return;
        Vec3 point = GrazePath.closestPass(box, from, to, radius);
        if (point == null || !mark(shot, player) || !Orbit.visible(player, point)) return;
        Solo.onGraze(player);
    }
}
