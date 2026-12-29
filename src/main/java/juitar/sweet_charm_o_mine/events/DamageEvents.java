package juitar.sweet_charm_o_mine.events;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.Powder;
import juitar.sweet_charm_o_mine.combat.BulletHitAccess;
import juitar.sweet_charm_o_mine.combat.Arpeggio;
import juitar.sweet_charm_o_mine.combat.HellsBell;
import juitar.sweet_charm_o_mine.combat.PocketWatch;
import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.combat.TobaccoPipe;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.registry.SweetCharmAttributes;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRDamage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class DamageEvents {
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getSource().is(HellsBell.TOLL) || !(event.getSource().getEntity() instanceof ServerPlayer player)
                || event.getAmount() <= 0) return;
        event.setAmount(outgoing(player, event.getEntity(), event.getSource(), event.getAmount()));
    }

    public static float outgoing(ServerPlayer player, LivingEntity victim, DamageSource source, float amount) {
        if (source.getDirectEntity() instanceof BulletEntity bullet) {
            int seconds = bullet.getPersistentData().getInt("scomBurn");
            if (seconds > 0) {
                if (!victim.fireImmune()) victim.setSecondsOnFire(seconds);
                TobaccoPipe.scorch(victim, seconds * 20);
            }
        }
        if (TobaccoPipe.isBurningOrScorched(victim) && SweetCharmItems.TABACCO_PIPE.get().isEquippedBy(player)) {
            amount *= 1 + CombatConfig.burnBonus.fraction();
        }

        // Keep the legacy armor attribute usable by packs. The reworked charm grants entity piercing only.
        if (!source.is(GWRDamage.GUN) || source.is(DamageTypeTags.BYPASSES_ARMOR)) return amount;
        double penetration = player.getAttributeValue(SweetCharmAttributes.BULLET_ARMOR_PENETRATION.get());
        if (penetration <= 0 || victim.getArmorValue() == 0) return amount;
        float toughness = (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        float reduced = CombatRules.getDamageAfterAbsorb(amount, victim.getArmorValue(), toughness);
        float desired = CombatRules.getDamageAfterAbsorb(amount, (float) (victim.getArmorValue() * (1 - penetration)), toughness);
        return reduced > 0 ? amount * desired / reduced : amount;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void applyDamageEffects(LivingDamageEvent event) {
        if (!(event.getAmount() > 0)) return;
        if (!event.getSource().is(HellsBell.TOLL) && !event.getSource().is(Arpeggio.DEFERRED)) {
            projectileHit(event.getSource(), event.getEntity(), event.getAmount());
        }
        PocketWatch.onDamaged(event);
        if (event.getSource().is(Arpeggio.DEFERRED)) return;
        if (event.getEntity() instanceof ServerPlayer wearer) Arpeggio.intercept(wearer, event);
        if (event.getEntity() instanceof ServerPlayer victimPlayer && victimPlayer.isAlive()
                && victimPlayer.getHealth() > event.getAmount()
                && SweetCharmItems.TABACCO_PIPE.get().isEquippedBy(victimPlayer)) {
            TobaccoPipe.onWearerDamaged(victimPlayer);
        }
    }

    public static void projectileHit(DamageSource source, LivingEntity target, float amount) {
        if (!(source.getEntity() instanceof ServerPlayer player)
                || !(source.getDirectEntity() instanceof Projectile bullet)) return;

        var data = bullet.getPersistentData();
        if (bullet instanceof BulletEntity round && round instanceof BulletHitAccess access
                && access.sweetCharm$impact() != null) {
            access.sweetCharm$impact().hit(player, round, target);
        }
        if (bullet instanceof BulletEntity && data.getBoolean("scomPowder")) {
            Powder.attach(player, target, data.contains("scomGhostScale") ? data.getDouble("scomGhostScale") : 1);
        }
        Performance.hit(player, bullet, target, amount);
    }
}
