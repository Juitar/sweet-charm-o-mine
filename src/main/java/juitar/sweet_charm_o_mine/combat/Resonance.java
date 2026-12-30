package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

/** Gear-specific bonuses for the tuning fork. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class Resonance {
    public static final int PIERCE_BONUS_PERCENT = 10;
    private static final DustParticleOptions GLINT = new DustParticleOptions(new Vector3f(.47F, .96F, 1F), .75F);

    private Resonance() {}

    static double bonus(LivingEntity wearer) {
        return RESONANCE_TUNING_FORK.get().isEquippedBy(wearer) ? CombatConfig.resonanceBonus.fraction() : 0;
    }

    static int extraWindow(LivingEntity wearer) {
        return RESONANCE_TUNING_FORK.get().isEquippedBy(wearer) ? CombatConfig.resonanceWindow.count() : 0;
    }

    static double stronger(LivingEntity wearer, double value) {
        return value * (1 + bonus(wearer));
    }

    static int shorter(LivingEntity wearer, int ticks) {
        return shorter(ticks, bonus(wearer));
    }

    static int shorter(int ticks, double reduction) {
        return ticks <= 0 ? 0 : Math.max(1, (int) Math.round(ticks * (1 - reduction)));
    }

    @SubscribeEvent
    public static void brace(LivingKnockBackEvent event) {
        if (event.getEntity() instanceof Player p && p.isShiftKeyDown() && p.onGround()
                && (p.getMainHandItem().getItem() instanceof GunItem || p.getOffhandItem().getItem() instanceof GunItem)
                && LEAD_SINKER.get().isEquippedBy(p) && bonus(p) > 0) {
            event.setStrength(event.getStrength() * .5F);
        }
    }

    public static void changedAmmo(Player p) {
        if (p instanceof ServerPlayer && bonus(p) > 0)
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 30, 0));
    }

    static void returned(Player p) {
        if (bonus(p) > 0 && ENDER_HALO.get().isEquippedBy(p) && ready(p, "scomHaloGuard", 120))
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, 0));
    }

    static void intercepted(Entity owner, Entity attacker) {
        if (owner instanceof ServerPlayer p && Orbit.hostile(p, attacker) && p.isAlive()
                && p.getHealth() < p.getMaxHealth() && GILDED_COIN.get().isEquippedBy(p)
                && bonus(p) > 0 && ready(p, "scomCoinHeal", 60)) p.heal(1);
    }

    private static boolean ready(Player p, String key, int cooldown) {
        var data = p.getPersistentData();
        long now = p.level().getGameTime();
        if (now < data.getLong(key)) return false;
        data.putLong(key, now + cooldown);
        return true;
    }

    static void ring(ServerLevel level, Vec3 center, Vec3 right, Vec3 up, double radius, double speed) {
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            Vec3 radial = right.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
            Vec3 point = center.add(radial.scale(radius));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, point.x, point.y, point.z,
                    0, radial.x, radial.y, radial.z, speed);
        }
    }

    static void savedShot(ServerPlayer player) {
        if (player instanceof FakePlayer) return;
        Vec3 point = player.getEyePosition().add(player.getLookAngle().scale(.9))
                .subtract(player.getUpVector(1).scale(.22));
        player.serverLevel().sendParticles(player, GLINT, false, point.x, point.y, point.z,
                3, .055, .035, .055, .01);
    }
}
