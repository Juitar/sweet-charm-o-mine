package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import juitar.sweet_charm_o_mine.network.TracerPacket;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.GILDED_COIN;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.SPURS;

public final class Spurs {
    private static final ResourceLocation DIAMOND_SHRAPNEL = ResourceLocation.fromNamespaceAndPath(
            "gwrexpansions", "diamond_bullet_shrapnel");
    private static final double RECOIL_PER_DAMAGE = 0.038D;
    private static final int RECOVERY_TICKS = 10;
    private static final Map<Player, Integer> LAST_SHOT = new WeakHashMap<>();

    private Spurs() {}

    static boolean isShrapnel(BulletEntity bullet) {
        // GWRE uses the ordinary bullet entity type for fragments. Only the carried item identifies them.
        return DIAMOND_SHRAPNEL.equals(ForgeRegistries.ITEMS.getKey(bullet.getItem().getItem()));
    }

    public static double recoilMagnitude(GunItem gun, ItemStack stack, ItemStack ammo) {
        double scale = spursRecoil.fraction();
        if (scale <= 0) return 0;
        double paper = GunAccess.paperDamage(gun, stack, ammo);
        return Math.min(spursMaxImpulse.get(), paper * RECOIL_PER_DAMAGE * scale);
    }

    public static void applyRecoil(GunItem gun, Player player, ItemStack stack, ItemStack ammo) {
        if (player.level().isClientSide || player.isPassenger() || !SPURS.get().isEquippedBy(player)) return;
        double bonus = Resonance.bonus(player);
        boolean braced = bonus > 0 && player.onGround() && player.isShiftKeyDown();
        double impulse = recoilMagnitude(gun, stack, ammo) * (1 - bonus);
        if (impulse <= 1e-4) return;

        // Use actual shot spacing, including spin-up, bursts, both hands and free shots.
        int now = player.tickCount;
        Integer previous = LAST_SHOT.put(player, now);
        int gap = previous == null ? RECOVERY_TICKS : now - previous;
        if (gap <= 0 || braced) return;
        Vec3 direction = player.getLookAngle().reverse();
        Vec3 velocity = player.getDeltaMovement();
        double along = Math.max(0, velocity.dot(direction));
        double recovery = Math.min(1, gap / (double) RECOVERY_TICKS);
        // Fade only the new impulse. Do not clamp movement from jumps, knockback or other mods.
        impulse *= recovery * Math.max(0, 1 - along / spursMaxImpulse.get());
        Vec3 push = direction.scale(impulse);
        if (gap < RECOVERY_TICKS && push.y > 0) {
            // Rapid shots cannot keep boosting an airborne player, even with high-damage ammo.
            push = new Vec3(push.x, player.onGround() ? Math.min(push.y, .04 * gap) : 0, push.z);
        }
        if (push.lengthSqr() < 1e-8) return;
        player.setDeltaMovement(velocity.add(push));
        player.hurtMarked = true;
    }

    private static int trailColor(ParticleOptions trail) {
        if (trail instanceof DustParticleOptions dust) {
            var c = dust.getColor();
            return Mth.color(c.x(), c.y(), c.z());
        }
        if (trail == ParticleTypes.FLAME || trail == ParticleTypes.LAVA) return 0xFF843D;
        if (trail == ParticleTypes.SOUL_FIRE_FLAME) return 0x57F4F2;
        if (trail == ParticleTypes.SPLASH) return 0x65BDFF;
        if (trail == ParticleTypes.CLOUD) return 0xDEEEFF;
        if (trail == ParticleTypes.REVERSE_PORTAL || trail == ParticleTypes.PORTAL) return 0xBE84FF;
        if (trail == ParticleTypes.ITEM_SLIME) return 0x93E864;
        return 0xFFE6A3;
    }

    public static void flush(Player owner, List<BulletEntity> bullets) {
        for (BulletEntity bullet : bullets) {
            if (!bullet.isRemoved()) {
                resolveHitscan(owner, bullet);
            }
        }
    }

    public static void resolveHitscan(Player owner, BulletEntity bullet) {
        if (bullet.level().isClientSide || bullet.isRemoved()) return;
        if (!(bullet.level() instanceof ServerLevel level)) return;

        Vec3 start = bullet.position();
        Vec3 vel = bullet.getDeltaMovement();
        Vec3 dir = vel.lengthSqr() > 1e-8 ? vel.normalize() : owner.getLookAngle().normalize();

        double maxRange = spursRange.get();
        if (bullet.getPersistentData().contains("scomSinkerHitscanRange")) {
            maxRange = bullet.getPersistentData().getDouble("scomSinkerHitscanRange");
        }
        Vec3 travel = dir.scale(maxRange);
        var nativeBullet = (BulletHitAccess) bullet;
        var trail = nativeBullet.sweetCharm$trail();
        Vec3 finalEnd = null;
        if (GILDED_COIN.get().isEquippedBy(owner) || bullet.getPersistentData().getBoolean("scomGildedCoin")) {
            bullet.getPersistentData().putBoolean("scomGildedCoin", true);
            Vec3 end = start.add(travel);
            if (!bullet.noPhysics) end = level.clip(new ClipContext(start, end,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bullet)).getLocation();
            finalEnd = GildedCoin.interceptSegmentAt(bullet, start, end);
        }

        if (finalEnd == null) {
            finalEnd = nativeBullet.sweetCharm$trace(travel);
        }
        HighVoltage.impact(bullet, start, finalEnd);
        if (!bullet.isRemoved()) bullet.discard();

        int color = bullet.getPersistentData().contains("scomGhostScale") ? 0x7AE5FF
                : trailColor(trail);
        SweetCharmNetwork.CHANNEL.send(
                PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(
                        start.x, start.y, start.z, 96.0D, level.dimension())),
                new TracerPacket(start, finalEnd, color, trail));
    }
}
