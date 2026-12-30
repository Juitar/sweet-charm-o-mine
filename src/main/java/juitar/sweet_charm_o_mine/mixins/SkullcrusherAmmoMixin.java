package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.items.SpecialAmmo;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional bridge for GWRE's independent ammo roll. Technique selection still comes from item tags. */
@Pseudo
@Mixin(targets = "juitar.gwrexpansions.item.BOMD.Skullcrusher", remap = false)
public abstract class SkullcrusherAmmoMixin {
    @Redirect(method = {"use", "m_7203_", "onUseTick", "m_5929_"}, require = 0,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/entity/player/Player;getOffhandItem()Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack sweetCharm$skullFallback(Player player) {
        return SpecialAmmo.fallback(player, player.getOffhandItem(), SpecialAmmo.SKULL);
    }

    @Redirect(method = {"onUseTick", "m_5929_"}, require = 0,
            at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
    private void sweetCharm$consumeSkull(ItemStack ammo, int amount, Level level, LivingEntity user, ItemStack gun, int ticks) {
        SpecialAmmo.consume((Player) user, ammo, amount);
    }

    @Inject(method = "shouldConsumeAmmo", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private void sweetCharm$save(ItemStack gun, LivingEntity shooter, CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() && Performance.saveAmmo(shooter, gun)) callback.setReturnValue(false);
    }
}
