package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.items.SpecialAmmo;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "juitar.gwrexpansions.item.BOMD.ObsidianLauncher", remap = false)
public abstract class ObsidianLauncherMixin {
    @Inject(method = "findAmmo", at = @At("RETURN"), cancellable = true, require = 0)
    private void sweetCharm$core(Player player, CallbackInfoReturnable<ItemStack> result) {
        if (result.getReturnValue().isEmpty()) {
            result.setReturnValue(SpecialAmmo.fallback(player, ItemStack.EMPTY, SpecialAmmo.CORE));
        }
    }

    @Redirect(method = {"use", "m_7203_"}, require = 0,
            at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
    private void sweetCharm$consumeCore(ItemStack ammo, int amount, Level level, Player player, InteractionHand hand) {
        SpecialAmmo.consume(player, ammo, amount);
    }
}
