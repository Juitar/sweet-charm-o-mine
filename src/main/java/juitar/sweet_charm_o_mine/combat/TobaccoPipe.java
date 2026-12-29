package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.registry.SweetCharmEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class TobaccoPipe {
    private record ScorchEntry(long startedAt, long expiresAt) {}
    private static final class HealOverTime {
        double remaining;
        int ticksLeft;
        double carry;

        HealOverTime(double remaining, int ticksLeft) {
            this.remaining = remaining;
            this.ticksLeft = ticksLeft;
        }
    }

    private static final Map<ServerLevel, Map<UUID, ScorchEntry>> SCORCHED = new IdentityHashMap<>();
    private static final Map<UUID, Long> SMOKE_COOLDOWN = new HashMap<>();
    private static final Map<ServerPlayer, HealOverTime> ACTIVE_HEALS = new WeakHashMap<>();

    private TobaccoPipe() {}

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearCooldown(player);
        }
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            tickPlayer(player);
        }
    }

    public static void tickPlayer(ServerPlayer player) {
        HealOverTime h = ACTIVE_HEALS.get(player);
        if (h == null) return;
        if (!player.isAlive() || h.ticksLeft <= 0 || h.remaining <= 1e-6) {
            ACTIVE_HEALS.remove(player);
            return;
        }
        if (!player.hasEffect(SweetCharmEffects.TOBACCO_HAZE.get())) {
            if (h.ticksLeft <= 1) {
                double flush = h.remaining + h.carry;
                if (flush > 0.0) player.heal((float) flush);
            }
            ACTIVE_HEALS.remove(player);
            return;
        }
        double step = h.remaining / h.ticksLeft;
        h.remaining -= step;
        h.ticksLeft--;
        h.carry += step;
        if (h.ticksLeft <= 0 || h.carry >= 0.25) {
            player.heal((float) h.carry);
            h.carry = 0.0;
        }
        if (h.ticksLeft <= 0) {
            ACTIVE_HEALS.remove(player);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            SCORCHED.remove(level);
            SmokeCover.unload(level);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        SmokeCover.tick(level, now);
        Map<UUID, ScorchEntry> map = SCORCHED.get(level);
        if (map != null) {
            Iterator<Map.Entry<UUID, ScorchEntry>> it = map.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<UUID, ScorchEntry> entry = it.next();
                if (now >= entry.getValue().expiresAt()) {
                    it.remove();
                    continue;
                }
                if (now % 4L == 0L && level.getEntity(entry.getKey()) instanceof LivingEntity living && living.isAlive()) {
                    level.sendParticles(ParticleTypes.SMALL_FLAME,
                            living.getX(), living.getY(0.55), living.getZ(),
                            1, living.getBbWidth() * 0.35, living.getBbHeight() * 0.25, living.getBbWidth() * 0.35, 0.01);
                }
            }
            if (map.isEmpty()) SCORCHED.remove(level);
        }
    }

    public static boolean isScorched(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) return false;
        Map<UUID, ScorchEntry> map = SCORCHED.get(level);
        if (map == null) return false;
        ScorchEntry entry = map.get(entity.getUUID());
        return entry != null && level.getGameTime() < entry.expiresAt();
    }

    public static boolean isBurningOrScorched(LivingEntity entity) {
        return entity.isOnFire() || isScorched(entity);
    }

    public static void scorch(LivingEntity victim, int ticks) {
        if (ticks <= 0 || !(victim.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        long expires = now + ticks;
        Map<UUID, ScorchEntry> map = SCORCHED.computeIfAbsent(level, unused -> new HashMap<>());
        UUID id = victim.getUUID();
        ScorchEntry existing = map.get(id);
        if (existing != null && now < existing.expiresAt()) {
            map.put(id, new ScorchEntry(existing.startedAt(), Math.max(existing.expiresAt(), expires)));
        } else {
            map.put(id, new ScorchEntry(now, expires));
        }
    }

    public static void clearCooldown(ServerPlayer player) {
        SMOKE_COOLDOWN.remove(player.getUUID());
        ACTIVE_HEALS.remove(player);
        SmokeCover.clear(player);
    }

    @SubscribeEvent
    public static void retarget(LivingChangeTargetEvent event) {
        if (SmokeCover.blocks(event.getEntity(), event.getNewTarget())) event.setCanceled(true);
    }

    public static int smokeTicks(double bonus, double scale) {
        return (int) Math.round(pipeSmokeSeconds.count() * 20 * (1 + bonus) * Math.min(1.5, scale));
    }

    public static void onWearerDamaged(ServerPlayer player) {
        long now = player.level().getGameTime();
        long cdTicks = Math.max(1L, pipeSmokeCooldown.count()) * 20L;
        Long last = SMOKE_COOLDOWN.get(player.getUUID());
        if (last != null && now - last < cdTicks) return;
        SMOKE_COOLDOWN.put(player.getUUID(), now);
        puffSmoke(player, 1.0, false);
    }

    public static void puffSmoke(ServerPlayer player, double scale, boolean fromLooper) {
        if (!(player.level() instanceof ServerLevel level)) return;
        double bonus = Resonance.bonus(player);
        double heal = (pipeHealFlat.get() + player.getMaxHealth() * pipeHealPercent.fraction()) * (1 + bonus) * scale;
        int duration = (int) Math.round(pipeBuffSeconds.count() * 20.0 * Math.min(1.5, scale));
        if (duration > 0) {
            player.addEffect(new MobEffectInstance(SweetCharmEffects.TOBACCO_HAZE.get(),
                    duration, 0, false, true, true));
        }
        if (heal > 0.0 && duration > 0) {
            HealOverTime existing = ACTIVE_HEALS.get(player);
            if (existing == null) {
                ACTIVE_HEALS.put(player, new HealOverTime(heal, duration));
            } else {
                existing.remaining += heal;
                existing.ticksLeft = Math.max(existing.ticksLeft, duration);
            }
        }
        playPuff(level, player.getEyePosition().add(player.getLookAngle().scale(.95)));
        SmokeCover.exhale(player, pipeSmokeRadius.get(), smokeTicks(bonus, scale), bonus > 0);
        if (!fromLooper) {
            Looper.recordSmokePuff(player);
        }
    }

    private static void playPuff(ServerLevel level, Vec3 center) {
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.CAMPFIRE_CRACKLE, SoundSource.PLAYERS, 0.55F, 0.72F);
        level.playSound(null, center.x, center.y, center.z,
                SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.25F, 0.65F);
    }
}
