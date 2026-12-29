package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.network.LooperPacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.item.IBullet;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

import static juitar.sweet_charm_o_mine.combat.LooperTimer.Phase.*;
import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.LOOPER_PEDAL;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.GROOVE;

/** Remembers the player's phrasing, including ordinary shots. Replays effects without spawning a gun volley. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class Looper {
    public enum EffectType {
        BLOCK_HIT,
        POWER_CHORD,
        POWDER_BLAST,
        SMOKE_PUFF, FIELD, NOTE, SWEEP_NOTES, RECOVERY, HARMONIC
    }

    private record RecordedEffect(
            int tickOffset,
            EffectType type,
            ItemStack ammo,
            Direction face,
            double damage,
            int level
    ) {}

    private static final ThreadLocal<Integer> REPLAY_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final Map<ServerPlayer, Looper> WORN = new WeakHashMap<>();

    private final ResourceKey<Level> dimension;
    private LooperTimer timer;
    private final List<RecordedEffect> buffer = new ArrayList<>();
    private final Set<String> tickDedup = new HashSet<>();
    private long lastRecordTick = Long.MIN_VALUE;
    private int replayIndex;
    private long lastNote = -1000;

    private Looper(ServerPlayer player) {
        dimension = player.level().dimension();
        timer = LooperTimer.ready(player.level().getGameTime());
    }

    public static boolean isReplaying() {
        return REPLAY_DEPTH.get() > 0;
    }

    public static void runReplaying(Runnable action) {
        REPLAY_DEPTH.set(REPLAY_DEPTH.get() + 1);
        try {
            action.run();
        } finally {
            int next = REPLAY_DEPTH.get() - 1;
            if (next <= 0) REPLAY_DEPTH.remove();
            else REPLAY_DEPTH.set(next);
        }
    }

    private void sync(ServerPlayer player, boolean cue) {
        if (!(player instanceof FakePlayer)) {
            SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new LooperPacket(timer, buffer.size(), cue));
        }
    }

    private static void remove(ServerPlayer player) {
        Looper old = WORN.remove(player);
        if (old != null) {
            old.timer = LooperTimer.OFF;
            old.buffer.clear();
            old.tickDedup.clear();
            old.sync(player, false);
        }
    }

    public static LooperTimer state(Player player) {
        if (!(player instanceof ServerPlayer server)) return LooperTimer.OFF;
        Looper state = WORN.get(server);
        return state == null ? LooperTimer.OFF : state.timer;
    }

    public static int recordedCount(Player player) {
        if (!(player instanceof ServerPlayer server)) return 0;
        Looper state = WORN.get(server);
        return state == null ? 0 : state.buffer.size();
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) WORN.remove(player);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) {
            update(player);
        }
    }

    private static Looper ensure(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !LOOPER_PEDAL.get().isEquippedBy(player)) {
            remove(player);
            return null;
        }
        Looper state = WORN.get(player);
        if (state == null || state.dimension != player.level().dimension()) {
            state = new Looper(player);
            WORN.put(player, state);
            state.sync(player, false);
        }
        return state;
    }

    public static void update(ServerPlayer player) {
        Looper state = ensure(player);
        if (state == null) return;
        long now = player.level().getGameTime();

        if (state.timer.phase() == COOLDOWN) {
            if (now >= state.timer.start() + state.timer.ticks()) {
                state.timer = LooperTimer.ready(now);
                state.sync(player, false);
            }
            return;
        }

        if (state.timer.phase() == RECORDING && now >= state.timer.start() + state.timer.ticks()) {
            if (state.buffer.isEmpty()) {
                state.timer = LooperTimer.ready(now);
                state.sync(player, false);
            } else {
                state.buffer.sort(Comparator.comparingInt(RecordedEffect::tickOffset));
                int span = Math.max(1, state.buffer.get(state.buffer.size() - 1).tickOffset() + 1);
                state.replayIndex = 0;
                state.timer = LooperTimer.replaying(now, span);
                state.sync(player, true);
            }
        }

        if (state.timer.phase() == REPLAYING) {
            long elapsed = now - state.timer.start();
            while (state.replayIndex < state.buffer.size()
                    && elapsed >= state.buffer.get(state.replayIndex).tickOffset()) {
                int idx = state.replayIndex++;
                replayEffect(player, state.buffer.get(idx), idx);
            }
            if (state.replayIndex >= state.buffer.size()) {
                state.buffer.clear();
                state.tickDedup.clear();
                state.replayIndex = 0;
                int cooldown = Resonance.shorter(player, looperCooldownSeconds.count() * 20);
                state.timer = LooperTimer.cooldownTicks(now, cooldown);
                state.sync(player, false);
            }
        }
    }

    private static void record(ServerPlayer player, EffectType type, String dedupKey,
                               ItemStack ammo, Direction face, double damage, int level) {
        if (isReplaying()) return;
        Looper state = ensure(player);
        if (state == null) return;
        LooperTimer.Phase phase = state.timer.phase();
        if (phase != READY && phase != RECORDING) return;
        long now = player.level().getGameTime();
        if (phase == RECORDING && now - state.timer.start() >= state.timer.ticks()) return;
        if (type == EffectType.NOTE && now - state.lastNote < Groove.HALF) return;
        if (now != state.lastRecordTick) {
            state.lastRecordTick = now;
            state.tickDedup.clear();
        }
        if (!state.tickDedup.add(dedupKey)) return;
        if (state.buffer.size() >= looperMaxEffects.count()) {
            // A rapid gun cannot crowd out an important response at the end of the take.
            if (type == EffectType.NOTE) return;
            int filler = -1;
            for (int i = state.buffer.size() - 1; i >= 0; --i) {
                if (state.buffer.get(i).type() == EffectType.NOTE) { filler = i; break; }
            }
            if (filler < 0) return;
            state.buffer.remove(filler);
        }
        if (type == EffectType.NOTE) state.lastNote = now;

        boolean started = false;
        if (phase == READY) {
            state.buffer.clear();
            state.timer = new LooperTimer(RECORDING, now, Groove.recordingTicks(looperRecordSeconds.count(),
                    GROOVE.get().isEquippedBy(player)));
            started = true;
        }
        int offset = (int) Math.max(0L, now - state.timer.start());
        state.buffer.add(new RecordedEffect(offset, type, ammo, face, damage, level));
        state.sync(player, started);
    }

    public static void recordBlockHit(ServerPlayer player, BulletEntity bullet, BlockHitResult hit) {
        ItemStack raw = bullet.getItem();
        if (raw.isEmpty() || !(raw.getItem() instanceof IBullet) || bullet.getPersistentData().contains("scomGhostScale")) return;
        // Base ammo has an empty impact callback. Its volley already recorded the useful musical echo.
        if (raw.getItem().getClass() == lykrast.gunswithoutroses.item.BulletItem.class
                && bullet.getPersistentData().contains(BandVolley.ID)) return;
        var id = ForgeRegistries.ITEMS.getKey(raw.getItem());
        String key = "BLK:" + (id == null ? raw.getItem().toString() : id.toString());
        record(player, EffectType.BLOCK_HIT, key, raw.copyWithCount(1), hit.getDirection(), bullet.getDamage(), 0);
    }

    public static void recordMusic(ServerPlayer player, EffectType type, double amount, int variation) {
        if (amount <= 0) return;
        record(player, type, type.name(), ItemStack.EMPTY, Direction.UP, amount, variation);
    }

    public static void recordPowderBlast(ServerPlayer player, int blastLevel) {
        record(player, EffectType.POWDER_BLAST, "BLAST", ItemStack.EMPTY, Direction.UP, 0.0, blastLevel);
    }

    public static void recordSmokePuff(ServerPlayer player) {
        record(player, EffectType.SMOKE_PUFF, "SMOKE", ItemStack.EMPTY, Direction.UP, 0.0, 0);
    }

    public static Vec3 replayTarget(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = player.pick(48.0, 1.0F, false).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(player, eye, end,
                player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
                e -> e.isPickable() && !e.isSpectator() && !(e instanceof BulletEntity),
                eye.distanceToSqr(end));
        return hit == null ? end : hit.getLocation();
    }

    private static void replayEffect(ServerPlayer player, RecordedEffect eff, int index) {
        ServerLevel level = player.serverLevel();
        double scale = looperEffectScale.fraction();
        runReplaying(() -> {
            switch (eff.type()) {
                case BLOCK_HIT -> {
                    Vec3 target = replayTarget(player);
                    ItemStack ammoStack = eff.ammo().copy();
                    IBullet ammo = ammoStack.getItem() instanceof IBullet b ? b : GWRItems.ironBullet.get();
                    BulletEntity transientBullet = ammo.createProjectile(level, ammoStack, player);
                    if (transientBullet == null) {
                        transientBullet = new BulletEntity(level, player);
                    }
                    transientBullet.setItem(ammoStack);
                    transientBullet.setOwner(player);
                    transientBullet.setPos(target.x, target.y, target.z);
                    transientBullet.setDamage(Math.max(0.5, eff.damage() * scale));
                    BlockHitResult synthetic = new BlockHitResult(target, eff.face(), BlockPos.containing(target), false);
                    try {
                        ((BulletHitAccess) transientBullet).sweetCharm$blockImpact(synthetic);
                    } catch (RuntimeException ex) {
                        SweetCharm.LOG.warn("Looper block-hit replay failed for {}", ammoStack, ex);
                    } finally {
                        if (!transientBullet.isRemoved()) transientBullet.discard();
                    }
                    spawnReplayPulse(level, target, index);
                    BandCue.send(player, BandCue.Kind.NOTE, player.getEyePosition(), target, 0, true);
                }
                case POWER_CHORD, FIELD -> Solo.chord(level, player, replayTarget(player), scale * eff.damage(),
                        eff.level(), eff.type() == EffectType.FIELD, true);
                case SWEEP_NOTES -> Solo.notes(player, eff.level(), scale * eff.damage(), true, false);
                case NOTE, HARMONIC -> Solo.notes(player, 1, scale * eff.damage(), true, eff.type() == EffectType.HARMONIC);
                case RECOVERY -> Arpeggio.recover(player, (float) (scale * eff.damage()), true);
                case POWDER_BLAST -> Powder.triggerLooperBlast(level, player, replayTarget(player), eff.level(), scale);
                case SMOKE_PUFF -> TobaccoPipe.puffSmoke(player, scale, true);
            }
        });
    }

    private static void spawnReplayPulse(ServerLevel level, Vec3 pos, int index) {
        for (int i = 0; i < 8; i++) {
            double a = (Math.PI * 2.0 * i) / 8.0;
            level.sendParticles(ParticleTypes.GLOW,
                    pos.x + Math.cos(a) * 0.45, pos.y + 0.1, pos.z + Math.sin(a) * 0.45,
                    1, 0.0, 0.02, 0.0, 0.02);
        }
        level.sendParticles(ParticleTypes.NOTE, pos.x, pos.y + 0.35, pos.z, 0, (index % 12) / 12.0, 0.0, 0.0, 1.0);
    }
}
