package juitar.sweet_charm_o_mine.events;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.Powder;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.registry.SweetCharmAttributes;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRDamage;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.LivingEntity;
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
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0) return;
        LivingEntity victim = event.getEntity();
        if (event.getSource().getDirectEntity() instanceof BulletEntity bullet) {
            int seconds = bullet.getPersistentData().getInt("scomBurn");
            if (seconds > 0 && !victim.fireImmune()) victim.setSecondsOnFire(seconds);
        }
        if (victim.isOnFire() && SweetCharmItems.TABACCO_PIPE.get().isEquippedBy(player)) {
            event.setAmount((float) (event.getAmount() * (1 + CombatConfig.burnBonus.fraction())));
        }

        // Keep the legacy armor attribute usable by packs. The reworked charm grants entity piercing only.
        if (!event.getSource().is(GWRDamage.GUN) || event.getSource().is(DamageTypeTags.BYPASSES_ARMOR)) return;
        double penetration = player.getAttributeValue(SweetCharmAttributes.BULLET_ARMOR_PENETRATION.get());
        if (penetration <= 0 || victim.getArmorValue() == 0) return;
        float toughness = (float) victim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        float original = event.getAmount();
        float reduced = CombatRules.getDamageAfterAbsorb(original, victim.getArmorValue(), toughness);
        float desired = CombatRules.getDamageAfterAbsorb(original, (float) (victim.getArmorValue() * (1 - penetration)), toughness);
        if (reduced > 0) event.setAmount(original * desired / reduced);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void applyPowder(LivingDamageEvent event) {
        if (event.getAmount() > 0 && event.getSource().getEntity() instanceof ServerPlayer player
                && event.getSource().getDirectEntity() instanceof BulletEntity bullet
                && bullet.getPersistentData().getBoolean("scomPowder")) {
            var data = bullet.getPersistentData();
            Powder.attach(player, event.getEntity(), data.contains("scomGhostScale") ? data.getDouble("scomGhostScale") : 1);
        }
    }
}
