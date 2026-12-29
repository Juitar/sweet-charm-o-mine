package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class Powder {
    private record Key(UUID owner, UUID target) {}
    private record Blast(UUID owner, Vec3 center, int level, int repeats, long due, double scale, boolean primary) {}
    private static final Map<ServerLevel, Powder> WORLDS = new IdentityHashMap<>();
    private final Map<Key, Charge> charges = new HashMap<>();
    private final Queue<Blast> pending = new PriorityQueue<>(Comparator.comparingLong(Blast::due));

    private static final class Charge {
        int hits = 1;
        long due;
        double scale;
        Charge(long now, double scale) {
            due = now + fuse.count();
            this.scale = scale;
        }
        int level() { return CombatMath.chargeLevel(hits, hitsPerLevel.count(), maxLevel.count()); }
        void addHit() {
            if (level() < maxLevel.count()) {
                hits++;
                due += fuseExtension.count();
            }
        }
    }

    public static void attach(ServerPlayer shooter, LivingEntity victim) {
        attach(shooter, victim, 1);
    }

    public static void attach(ServerPlayer shooter, LivingEntity victim, double scale) {
        if (!(victim.level() instanceof ServerLevel level) || shooter == victim) return;
        Powder powder = WORLDS.computeIfAbsent(level, unused -> new Powder());
        Key key = new Key(shooter.getUUID(), victim.getUUID());
        Charge existing = powder.charges.get(key);
        if (existing == null) powder.charges.put(key, new Charge(level.getGameTime(), scale));
        else {
            // Shared charges keep the strongest contributor, even when the ghost hit first.
            existing.scale = Math.max(existing.scale, scale);
            existing.addHit();
        }
    }

    public static int detonateInRadius(ServerLevel level, ServerPlayer owner, Vec3 center, double radius) {
        Powder powder = WORLDS.get(level);
        if (powder == null) return 0;
        double r2 = radius * radius;
        long now = level.getGameTime();
        int count = 0;
        for (Key key : List.copyOf(powder.charges.keySet())) {
            if (!key.owner().equals(owner.getUUID())) continue;
            if (level.getEntity(key.target()) instanceof LivingEntity target
                    && target.getBoundingBox().getCenter().distanceToSqr(center) <= r2) {
                powder.detonate(key, target, now);
                count++;
            }
        }
        return count;
    }

    public static void triggerLooperBlast(ServerLevel level, ServerPlayer owner, Vec3 center, int blastLevel, double scale) {
        Powder powder = WORLDS.computeIfAbsent(level, unused -> new Powder());
        int clampedLevel = Math.max(1, blastLevel);
        Blast blast = new Blast(owner.getUUID(), center, clampedLevel, 0, level.getGameTime(), scale, false);
        Looper.runReplaying(() -> powder.explode(level, owner, blast, level.getGameTime()));
    }

    // Remove first, then queue: two mutually triggering targets can never re-arm each other.
    private void detonate(Key key, LivingEntity target, long now) {
        Charge charge = charges.remove(key);
        if (charge == null) return;
        boolean hot = TobaccoPipe.isBurningOrScorched(target);
        pending.add(new Blast(key.owner(), target.getBoundingBox().getCenter(),
                charge.level() + (hot ? fireLevels.count() : 0), hot ? fireRepeats.count() : 0, now, charge.scale, true));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void death(LivingDeathEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level)) return;
        Powder powder = WORLDS.get(level);
        if (powder == null) return;
        for (Key key : List.copyOf(powder.charges.keySet())) {
            if (key.target().equals(target.getUUID())) powder.detonate(key, target, level.getGameTime());
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) WORLDS.remove(level);
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        Powder powder = WORLDS.get(level);
        if (powder == null) return;
        long now = level.getGameTime();
        for (Key key : List.copyOf(powder.charges.keySet())) {
            Charge charge = powder.charges.get(key);
            if (!(level.getEntity(key.target()) instanceof LivingEntity target)
                    || !(level.getEntity(key.owner()) instanceof ServerPlayer)) {
                powder.charges.remove(key);
            } else if (now >= charge.due || !target.isAlive()) {
                powder.detonate(key, target, now);
            } else if (now % 5 == 0) {
                level.sendParticles(ParticleTypes.FLAME, target.getX(), target.getY(0.6), target.getZ(),
                        charge.level(), 0.25, 0.25, 0.25, 0.01);
            }
        }
        // Bound work in dense fights. Excess chain reactions continue on the following tick.
        for (int i = 0; i < 64 && !powder.pending.isEmpty() && powder.pending.peek().due() <= now; i++) {
            Blast blast = powder.pending.remove();
            if (level.getEntity(blast.owner()) instanceof ServerPlayer owner) {
                powder.explode(level, owner, blast, now);
            }
        }
        if (powder.charges.isEmpty() && powder.pending.isEmpty()) WORLDS.remove(level);
    }

    private void explode(ServerLevel level, ServerPlayer owner, Blast blast, long now) {
        Vec3 center = blast.center();
        double normalRadius = baseRadius.get() + (blast.level() - 1) * radiusStep.get();
        // Radius already amplifies both the area and the damage falloff.
        double radius = normalRadius * (1 + Resonance.bonus(owner) * .5);
        double damage = (baseDamage.get() + (blast.level() - 1) * damageStep.get()) * blast.scale();
        if (blast.primary() && !Looper.isReplaying()) {
            Looper.recordPowderBlast(owner, blast.level());
        }
        level.sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z, blast.level(), 0.35, 0.35, 0.35, 0);
        if (blast.primary() && radius > normalRadius) {
            Resonance.ring(level, center, new Vec3(1, 0, 0), new Vec3(0, 0, 1),
                    Math.min(1, radius * .4), Math.min(.36, radius * .08));
        }
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1, 1);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, new AABB(center, center).inflate(radius))) {
            if (victim == owner || !victim.isAlive() || victim.isSpectator() || owner.isAlliedTo(victim)
                    || victim instanceof Player other && !owner.canHarmPlayer(other)) continue;
            Vec3 point = victim.getBoundingBox().getCenter();
            double distance = point.distanceTo(center);
            if (distance >= radius || level.clip(new ClipContext(center, point, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, owner)).getType() != HitResult.Type.MISS) continue;
            detonate(new Key(blast.owner(), victim.getUUID()), victim, now);
            if (damage <= 0) continue;
            int immune = victim.invulnerableTime;
            victim.invulnerableTime = 0;
            try {
                victim.hurt(level.damageSources().explosion(owner, owner), (float) (damage * (1 - distance / radius)));
            } finally {
                victim.invulnerableTime = immune;
            }
        }
        if (blast.repeats() > 0) pending.add(new Blast(blast.owner(), center, blast.level(),
                blast.repeats() - 1, now + repeatDelay.count(), blast.scale(), false));
    }
}
