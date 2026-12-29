package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.combat.ShotEffects;
import juitar.sweet_charm_o_mine.items.AmmoResolver;
import lykrast.gunswithoutroses.item.ChargeGunItem;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ChargeGunItem.class)
public class ChargeGunItemMixin {
    @Redirect(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getProjectile(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack sweetCharm$ammo(Player player, ItemStack gun) {
        return AmmoResolver.resolveAmmoPreview(gun, player);
    }

    @Redirect(method = "finishUsingItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/Item;I)V"))
    private void sweetCharm$cooldown(ItemCooldowns cooldowns, Item item, int delay,
                                     ItemStack stack, Level level, LivingEntity user) {
        Player player = (Player) user;
        if (!CowboyHat.skip(player, stack)) cooldowns.addCooldown(item, ShotEffects.cooldown(player, delay));
    }
}
