package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import juitar.sweet_charm_o_mine.network.WatchPacket;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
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
    private boolean offhand;

    private PocketWatch(ServerPlayer player) {
        dimension = player.level().dimension();
        timer = WatchTimer.equip(player.level().getGameTime(), watchCooldownSeconds.count());
    }

    private WatchPacket packet(ServerPlayer player, boolean fired) {
        return new WatchPacket(player.getId(), timer, anchor, offhand, fired);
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
            old.sync(player, false);
        }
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
            WatchTimer next = state.timer.advance(player.level().getGameTime(), watchCooldownSeconds.count());
            if (next != state.timer) {
                state.timer = next;
                state.sync(player, false);
            }
        }
        return state;
    }

    // Invoked after the original volley has actually joined the level. Never fire another gun use.
    public static void mirror(Player shooter, ItemStack weapon, List<BulletEntity> rounds) {
        if (!(shooter instanceof ServerPlayer player)) return;
        rounds.removeIf(shot -> shot.isRemoved() || !shot.isAddedToWorld());
        if (rounds.isEmpty()) return;
        PocketWatch state = update(player);
        if (state == null || state.timer.phase() == CHARGING) return;
        if (state.timer.phase() == READY) {
            state.timer = state.timer.fire(player.level().getGameTime(), watchDurationSeconds.count());
            state.anchor = rounds.get(0).position();
        }
        state.offhand = weapon == player.getOffhandItem();
        if (!player.level().hasChunkAt(net.minecraft.core.BlockPos.containing(state.anchor))) return;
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
            Vec3 v = original.getDeltaMovement();
            Vector3d velocity = rotation.transform(new Vector3d(v.x, v.y, v.z));
            copy.setPos(state.anchor);
            copy.setDeltaMovement(velocity.x, velocity.y, velocity.z);
            copy.setYRot((float) Math.toDegrees(Math.atan2(velocity.x, velocity.z)));
            copy.setXRot((float) Math.toDegrees(Math.atan2(velocity.y, Math.hypot(velocity.x, velocity.z))));
            player.level().addFreshEntity(copy);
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
