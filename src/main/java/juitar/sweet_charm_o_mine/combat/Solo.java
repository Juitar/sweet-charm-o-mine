package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.BandCue;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.network.BandCue.Kind.*;

/** A chord moves along the shot line. Only the recurring downstroke surrounds the performer. */
public final class Solo {
    public static final ResourceKey<DamageType> RESONANCE =
            ResourceKey.create(Registries.DAMAGE_TYPE, SweetCharm.resource("resonance"));

    private Solo() {}

    public static void clear(Player player) {
        Performance.clear(player);
        SoloThreats.clear(player);
    }

    public static void onGraze(ServerPlayer player) {
        Performance.graze(player);
    }

    public static void unleashPowerChord(ServerLevel level, ServerPlayer player, Vec3 target,
                                         double scale, int step, boolean echo) {
        chord(level, player, target, scale, step, false, echo);
    }

    public static void chord(ServerLevel level, ServerPlayer player, Vec3 target,
                             double scale, int step, boolean field, boolean echo) {
        Vec3 origin = field ? player.getBoundingBox().getCenter() : player.getEyePosition();
        double radius = Resonance.stronger(player, pickChordRadius.get());
        Vec3 line = target.subtract(origin);
        Vec3 axis = line.lengthSqr() > .001 ? line.normalize() : player.getLookAngle();
        double length = field ? 0 : Math.min(96, line.length() + radius * .75);
        Vec3 end = origin.add(axis.scale(length));
        double reach = field ? radius : Math.min(2.3, radius * .28);
        float damage = (float) (pickChordDamage.get() * scale);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(origin, end).inflate(reach))) {
            if (!canStrike(player, victim, false)) continue;
            Vec3 point = victim.getBoundingBox().getCenter();
            Vec3 delta = point.subtract(origin);
            double along = delta.dot(axis);
            if (!field && (along < 0 || along > length)) continue;
            Vec3 nearest = field ? origin : origin.add(axis.scale(along));
            if (victim.getBoundingBox().distanceToSqr(nearest) > reach * reach || !Orbit.visible(player, point)) continue;
            strike(player, victim, damage);
            if (victim.isAlive()) {
                Vec3 push = (field ? delta : axis).multiply(1, 0, 1).normalize().scale(field ? .8 : .34);
                victim.push(push.x, field ? .24 : .08, push.z);
                victim.hurtMarked = true;
            }
        }
        Powder.detonateInRadius(level, player, field ? origin : target, reach);
        BandCue.send(player, field ? FIELD : CHORD, origin, field ? origin.add(radius, 0, 0) : end, step, echo);
        if (!echo) Looper.recordMusic(player, field ? Looper.EffectType.FIELD : Looper.EffectType.POWER_CHORD, scale, step);
    }

    private static boolean canStrike(ServerPlayer p, LivingEntity e, boolean seeking) {
        if (e == p || !e.isAlive() || !e.isPickable() || e.isSpectator() || e.isInvulnerable()
                || p.isAlliedTo(e) || e.isAlliedTo(p) || e.isPassengerOfSameVehicle(p)) return false;
        if (e instanceof Player other) return !seeking && p.canHarmPlayer(other) && !other.getAbilities().invulnerable;
        if (e instanceof OwnableEntity pet && p.getUUID().equals(pet.getOwnerUUID())) return false;
        return musicHitFriendly.get() || Orbit.hostile(p, e);
    }

    /** Prefer the crosshair, then recent combat targets. Never auto-select another player. */
    public static void notes(ServerPlayer p, int count, double damage, boolean echo, boolean harmonic) {
        Vec3 origin = p.getEyePosition();
        double range = count > 1 ? 16 : 40;
        List<LivingEntity> targets = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range),
                e -> canStrike(p, e, true) && e.distanceToSqr(p) <= range * range && Orbit.visible(p, e.getBoundingBox().getCenter()));
        Vec3 aim = p.getLookAngle();
        Vec3 end = origin.add(aim.scale(range));
        record Candidate(LivingEntity entity, int priority, double score) {}
        var ranked = targets.stream().map(e -> {
            Vec3 delta = e.getBoundingBox().getCenter().subtract(origin);
            boolean aimed = e.getBoundingBox().inflate(e.getPickRadius()).clip(origin, end).isPresent();
            boolean recent = e.getLastHurtByMob() == p && e.tickCount - e.getLastHurtByMobTimestamp() <= 100;
            int priority = aimed ? 0 : recent ? 1 : Orbit.hostile(p, e) ? 2 : 3;
            double score = delta.length() + (count > 1 ? 0 : 32 * (1 - delta.normalize().dot(aim)));
            return new Candidate(e, priority, score);
        }).sorted(Comparator.comparingInt(Candidate::priority).thenComparingDouble(Candidate::score)).toList();
        // Don't divert a second or third Sweep note to a bystander while a fight is in progress.
        int preferred = 0;
        while (preferred < ranked.size() && ranked.get(preferred).priority < 3) ++preferred;
        int size = preferred > 0 ? preferred : ranked.size();
        for (int i = 0; i < count; i++) {
            LivingEntity enemy = size == 0 ? null : ranked.get(i % size).entity;
            Vec3 point = enemy == null ? origin.add(aim.yRot((i - (count - 1) * .5F) * .25F).scale(7))
                    : enemy.getBoundingBox().getCenter();
            if (enemy != null) strike(p, enemy, damage);
            BandCue.send(p, harmonic ? HARMONIC : NOTE, origin, point, i, echo);
        }
        if (!echo && count > 1) Looper.recordMusic(p, Looper.EffectType.SWEEP_NOTES, damage, count);
    }

    public static void harmonic(ServerPlayer p, LivingEntity target, double damage, boolean bent) {
        if (damage <= 0 || !canStrike(p, target, false) || !Orbit.visible(p, target.getBoundingBox().getCenter())) return;
        strike(p, target, damage);
        BandCue.send(p, HARMONIC, p.getEyePosition(), target.getBoundingBox().getCenter(), bent ? 1 : 0, false);
        Looper.recordMusic(p, Looper.EffectType.HARMONIC, damage, bent ? 1 : 0);
    }

    private static void strike(ServerPlayer player, LivingEntity target, double amount) {
        if (amount <= 0 || !target.isAlive() || target == player || player.isAlliedTo(target)) return;
        int immune = target.invulnerableTime;
        target.invulnerableTime = 0;
        try {
            var type = player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(RESONANCE);
            target.hurt(new DamageSource(type, player), (float) amount);
        } finally {
            target.invulnerableTime = immune;
        }
    }
}
