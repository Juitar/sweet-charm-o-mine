package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.item.BurstGunItem;
import lykrast.gunswithoutroses.item.ChargeGunItem;
import lykrast.gunswithoutroses.item.GatlingItem;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Explicit pack tags win over the fallback stats of untagged guns. */
public enum Technique {
    NONE, SHRED, POWER_CHORD, ARPEGGIO, SWEEP;

    private final TagKey<Item> tag = TagKey.create(Registries.ITEM,
            SweetCharm.resource("pick/" + name().toLowerCase(java.util.Locale.ROOT)));
    private static final TagKey<Item> GATLING = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("gunswithoutroses", "gun/gatling"));
    private static final TagKey<Item> ALTERNATE_PICKING = TagKey.create(Registries.ITEM,
            SweetCharm.resource("pick/alternate_picking"));

    public static Technique of(ItemStack stack) {
        if (!(stack.getItem() instanceof GunItem gun)) return NONE;
        if (stack.is(SHRED.tag)) return SHRED;
        if (stack.is(POWER_CHORD.tag)) return POWER_CHORD;
        if (stack.is(ARPEGGIO.tag)) return ARPEGGIO;
        if (stack.is(SWEEP.tag) || gun instanceof GatlingItem || gun instanceof BurstGunItem) return SWEEP;
        if (gun.getProjectilesPerShot(stack, null) > 1) return ARPEGGIO;
        return gun.getFireDelay(stack, null) >= 22 || gun.getDamageMultiplier(stack, null) >= 1.5
                || gun.getBonusDamage(stack, null) >= 4 ? POWER_CHORD : SWEEP;
    }

    public static boolean continuous(ItemStack stack) {
        return stack.getItem() instanceof GatlingItem || stack.is(GATLING) || stack.is(SHRED.tag);
    }

    public static boolean paired(Player player) {
        return player.getMainHandItem().getItem() instanceof GunItem
                && player.getOffhandItem().getItem() instanceof GunItem;
    }

    /** These weapons already select the next barrel in their own use() logic. */
    public static boolean alternatePicking(ItemStack main, ItemStack off) {
        return main.getItem() != off.getItem() && main.is(ALTERNATE_PICKING) && off.is(ALTERNATE_PICKING)
                && instant(main) && instant(off);
    }

    public static boolean instant(ItemStack stack) {
        return stack.getItem() instanceof GunItem && !continuous(stack) && stack.getUseDuration() == 0
                && !(stack.getItem() instanceof BurstGunItem) && !(stack.getItem() instanceof ChargeGunItem);
    }

    public static InteractionHand leadHand(Player player) {
        return !(player.getMainHandItem().getItem() instanceof GunItem) && player.getOffhandItem().getItem() instanceof GunItem
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    public static double delay(Player player, ItemStack stack) {
        if (!(stack.getItem() instanceof GunItem gun)) return Groove.BEAT;
        if (gun instanceof GatlingItem gatling) return Math.max(1, gatling.getFireDelayFractional(stack, player));
        double d = gun.getFireDelay(stack, player) * ShotEffects.delayFactor(player);
        if (gun instanceof BurstGunItem) d += gun.getUseDuration(stack) + 1;
        if (gun instanceof ChargeGunItem charged) d += charged.getChargeTime(stack);
        return Math.max(1, d);
    }
}
