package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.items.SpecialAmmo;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "juitar.gwrexpansions.item.BOMD.SkullcrusherPowerShot", remap = false)
public abstract class SkullcrusherPowerShotMixin {
    @Inject(method = "countSkulls", at = @At("RETURN"), cancellable = true, require = 0)
    private static void sweetCharm$count(Player player, CallbackInfoReturnable<Integer> result) {
        result.setReturnValue(result.getReturnValueI() + SpecialAmmo.pocketSkulls(player));
    }

    @Inject(method = "consumeSkulls", at = @At("HEAD"), cancellable = true, require = 0)
    private static void sweetCharm$consume(Player player, int amount, CallbackInfoReturnable<Boolean> result) {
        int stored = SpecialAmmo.pocketSkulls(player);
        if (stored > 0) result.setReturnValue(SpecialAmmo.consumeSkulls(player, amount, stored));
    }
}
