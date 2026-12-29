package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Vanilla actions supply the timing. No second key or client damage claim is involved. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class MeleeRhythm {
    private static final TagKey<Item> MELEE = TagKey.create(Registries.ITEM, SweetCharm.resource("groove/melee"));

    private MeleeRhythm() {}

    static boolean weapon(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() instanceof GunItem) return false;
        if (stack.is(MELEE) || stack.canPerformAction(ToolActions.SWORD_SWEEP)
                || stack.canPerformAction(ToolActions.AXE_DIG)) return true;
        if (stack.getItem() instanceof DiggerItem || stack.getItem() instanceof ProjectileWeaponItem
                || shield(stack)) return false;
        return stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)
                .stream().anyMatch(modifier -> modifier.getAmount() > 0);
    }

    static boolean shield(ItemStack stack) {
        return !stack.isEmpty() && stack.canPerformAction(ToolActions.SHIELD_BLOCK);
    }

    // Player.attack samples at +0.5 tick. Account for float rounding on 1.6-speed swords.
    static int interval(double delay) {
        return Math.max(Groove.HALF, (int) Math.ceil(delay - .50001));
    }

    static int recovery(Player p) {
        return Math.max(0, (int) Math.ceil((1 - p.getAttackStrengthScale(.5f))
                * p.getCurrentItemAttackStrengthDelay() - 1e-5));
    }

    static boolean charged(Player p) {
        return p.getAttackStrengthScale(.5f) > .9f;
    }

    static boolean guardAvailable(Player p) {
        return available(p, p.getMainHandItem()) || available(p, p.getOffhandItem());
    }

    private static boolean available(Player p, ItemStack stack) {
        return shield(stack) && !p.getCooldowns().isOnCooldown(stack.getItem());
    }

    /** A shield can play the cue even while the weapon is still recovering. */
    public static boolean canPlay(Player p) {
        return charged(p) || p.getMainHandItem().getItem() instanceof GunItem
                || p.getOffhandItem().getItem() instanceof GunItem
                || guardAvailable(p);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void swing(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getTarget() instanceof LivingEntity target
                && target != p && !p.isAlliedTo(target) && weapon(p.getMainHandItem())) {
            Performance.swing(p, target);
        }
    }

    // Only the original target can confirm a swing. A sweep, thorns, a thrown trident or
    // another damage event attributed to the player must not consume a second pulse.
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void strike(LivingDamageEvent event) {
        event.setAmount(scaleHit(event.getSource(), event.getEntity(), event.getAmount()));
    }

    static float scaleHit(DamageSource source, LivingEntity target, float amount) {
        if (amount > 0 && source.getEntity() instanceof ServerPlayer p
                && source.getDirectEntity() == p && !source.is(DamageTypeTags.IS_PROJECTILE)
                && !source.is(DamageTypeTags.IS_EXPLOSION)) {
            return (float) (amount * Performance.strike(p, target));
        }
        return amount;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void raise(LivingEntityUseItemEvent.Start event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getDuration() > 0 && shield(event.getItem())) {
            Performance.raise(p);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void block(ShieldBlockEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getBlockedDamage() > 0 && p.isBlocking()) {
            Performance.block(p);
        }
    }
}
