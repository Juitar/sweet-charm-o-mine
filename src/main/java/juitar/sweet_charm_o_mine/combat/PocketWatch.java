package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import juitar.sweet_charm_o_mine.network.WatchPacket;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static juitar.sweet_charm_o_mine.combat.WatchTimer.Phase.*;
import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.GHOST_POCKET_WATCH;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class PocketWatch {
    private static final Map<ServerPlayer, PocketWatch> WORN = new WeakHashMap<>();
    private final ResourceKey<Level> dimension;
    private WatchTimer timer;
    private Vec3 anchor = Vec3.ZERO;
    private Vec3 rewindPos = Vec3.ZERO;
    private ItemStack boundGun = ItemStack.EMPTY;
    private boolean swapped;

    private PocketWatch(ServerPlayer player) {
        dimension = player.level().dimension();
        timer = WatchTimer.equipTicks(player.level().getGameTime(), cooldownTicks(player));
    }

    private static int cooldownTicks(ServerPlayer player) {
        return Resonance.shorter(watchCooldownSeconds.count() * 20, Resonance.bonus(player) * .5);
    }

    private WatchPacket packet(ServerPlayer player, boolean fired) {
        return new WatchPacket(player.getId(), timer, anchor, boundGun, fired);
    }

    private void sync(ServerPlayer player, boolean fired) {
        if (!(player instanceof FakePlayer)) {
            SweetCharmNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                    packet(player, fired));
        }
    }

    private static void remove(ServerPlayer player) {
        PocketWatch old = WORN.remove(player);
        if (old != null) {
            old.timer = WatchTimer.OFF;
            old.boundGun = ItemStack.EMPTY;
            old.sync(player, false);
        }
    }

    public static WatchTimer state(Player player) {
        if (!(player instanceof ServerPlayer sp)) return WatchTimer.OFF;
        PocketWatch state = WORN.get(sp);
        return state == null ? WatchTimer.OFF : state.timer;
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player) update(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) WORN.remove(player);
    }

    @SubscribeEvent
    public static void tracking(PlayerEvent.StartTracking event) {
        if (!(event.getTarget() instanceof ServerPlayer owner) || !(event.getEntity() instanceof ServerPlayer watcher)) return;
        PocketWatch state = WORN.get(owner);
        if (state != null && state.timer.phase() == ACTIVE) {
            SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), state.packet(owner, false));
        }
    }

    public static void onDamaged(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getAmount() > 0)
                || !player.isAlive() || player.getHealth() <= event.getAmount()) return;
        PocketWatch state = WORN.get(player);
        if (state == null || state.timer.phase() != ACTIVE || state.dimension != player.level().dimension()
                || player.level().getGameTime() >= state.timer.start() + state.timer.ticks()
                || !GHOST_POCKET_WATCH.get().isEquippedBy(player)) return;

        if (state.swapped) {
            state.dismiss(player);
            return;
        }

        ServerLevel level = player.serverLevel();
        Vec3 from = player.position();
        Vec3 to = state.rewindPos;
        boolean resonant = Resonance.bonus(player) > 0;
        BlockPos destination = BlockPos.containing(to);
        if (level.hasChunkAt(destination) && level.getWorldBorder().isWithinBounds(destination)
                && level.noCollision(player, player.getBoundingBox().move(to.subtract(from)))) {
            if (resonant) {
                // Both positions are feet positions. Keep the gun at its original muzzle offset.
                state.anchor = from.add(state.anchor.subtract(to));
                state.swapped = true;
            }
            if (player.isPassenger()) player.stopRiding();
            player.fallDistance = 0.0F;
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
            if (player instanceof FakePlayer) player.setPos(to.x, to.y, to.z);
            else player.teleportTo(to.x, to.y, to.z);

            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, from.x, from.y + 1.0, from.z, 12, 0.3, 0.5, 0.3, 0.04);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, from.x, from.y + 1.0, from.z, 14, 0.3, 0.5, 0.3, 0.08);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, to.x, to.y + 1.0, to.z, 12, 0.3, 0.5, 0.3, 0.04);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.x, to.y + 1.0, to.z, 14, 0.3, 0.5, 0.3, 0.08);
            level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1.35F);
            if (state.swapped) {
                state.sync(player, false);
                return;
            }
        }

        // A blocked destination must not cost the player their resonant swap.
        if (!resonant) state.dismiss(player);
    }

    private void dismiss(ServerPlayer player) {
        timer = WatchTimer.equipTicks(player.level().getGameTime(), cooldownTicks(player));
        boundGun = ItemStack.EMPTY;
        sync(player, false);
    }

    private static PocketWatch update(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !GHOST_POCKET_WATCH.get().isEquippedBy(player)) {
            remove(player);
            return null;
        }
        PocketWatch state = WORN.get(player);
        if (state == null || state.dimension != player.level().dimension()) {
            state = new PocketWatch(player);
            WORN.put(player, state);
            state.sync(player, false);
        } else {
            long now = player.level().getGameTime();
            if (state.timer.phase() == READY || now < state.timer.start() + state.timer.ticks()) return state;
            WatchTimer next = state.timer.advanceTicks(now, cooldownTicks(player));
            if (next != state.timer) {
                if (state.timer.phase() == ACTIVE && next.phase() != ACTIVE) {
                    state.boundGun = ItemStack.EMPTY;
                }
                state.timer = next;
                state.sync(player, false);
            }
        }
        return state;
    }

    // Instant rounds deliberately skip world insertion. Mirror them before the original ray is spent.
    public static void mirror(Player shooter, ItemStack weapon, List<BulletEntity> rounds, boolean instant) {
        if (!(shooter instanceof ServerPlayer player)) return;
        // Only main-hand weapon shots can summon the ghost or be mirrored by it.
        if (weapon.isEmpty() || weapon != player.getMainHandItem()) return;
        rounds.removeIf(shot -> shot.isRemoved() || (!instant && !shot.isAddedToWorld()));
        if (rounds.isEmpty()) return;
        PocketWatch state = update(player);
        if (state == null || state.timer.phase() == CHARGING) return;
        if (state.timer.phase() == READY) {
            state.timer = state.timer.fire(player.level().getGameTime(), watchDurationSeconds.count());
            state.anchor = rounds.get(0).position();
            state.rewindPos = player.position();
            state.swapped = false;
            state.boundGun = weapon.copyWithCount(1);
        } else if (state.timer.phase() == ACTIVE) {
            if (state.boundGun.isEmpty() || !weapon.is(state.boundGun.getItem())) return;
        }
        if (!player.level().hasChunkAt(BlockPos.containing(state.anchor))) return;
        state.sync(player, true);
        Vec3 view = player.getLookAngle();
        Vec3 direction = aim(player).subtract(state.anchor).normalize();
        if (direction.lengthSqr() < 1e-8) direction = view;
        Quaterniond rotation = new Quaterniond().rotationTo(view.x, view.y, view.z, direction.x, direction.y, direction.z);
        for (BulletEntity original : rounds) {
            if (!(original.getType().create(player.level()) instanceof BulletEntity copy)) continue;
            CompoundTag nbt = new CompoundTag();
            original.addAdditionalSaveData(nbt);
            copy.readAdditionalSaveData(nbt);
            copy.setOwner(player);
            copy.setItem(original.getItem().copy());
            copy.setHeadshotMultiplier(original.getHeadshotMultiplier());
            copy.setWaterInertia(original.getWaterInertia());
            copy.noPhysics = original.noPhysics;
            copy.setNoGravity(original.isNoGravity());
            copy.setRemainingFireTicks(original.getRemainingFireTicks());
            double scale = watchDamage.fraction();
            copy.setDamage(original.getDamage() * scale);
            CompoundTag data = copy.getPersistentData();
            data.merge(original.getPersistentData());
            data.putDouble("scomGhostScale", scale);
            if (data.contains("scomGain")) data.putDouble("scomGain", data.getDouble("scomGain") * scale);
            if (copy instanceof BulletScale scaled) {
                scaled.sweetCharm$setVisualScale(Cocktail.sizeScale(original));
            }
            Vec3 v = original.getDeltaMovement();
            Vector3d velocity = rotation.transform(new Vector3d(v.x, v.y, v.z));
            copy.setPos(state.anchor);
            copy.setDeltaMovement(velocity.x, velocity.y, velocity.z);
            copy.setYRot((float) Math.toDegrees(Math.atan2(velocity.x, velocity.z)));
            copy.setXRot((float) Math.toDegrees(Math.atan2(velocity.y, Math.hypot(velocity.x, velocity.z))));
            ShotEffects.runBonus(() -> player.level().addFreshEntity(copy));
        }
    }

    public static Vec3 aim(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = player.pick(96, 1, false).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(player, eye, end,
                player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                e -> e.isPickable() && !e.isSpectator() && !(e instanceof BulletEntity), eye.distanceToSqr(end));
        return hit == null ? end : hit.getLocation();
    }
}
