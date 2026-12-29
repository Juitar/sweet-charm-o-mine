package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.Performance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional bridge for GWRE's independent ammo roll. Technique selection still comes from item tags. */
@Pseudo
@Mixin(targets = "juitar.gwrexpansions.item.BOMD.Skullcrusher", remap = false)
public abstract class SkullcrusherAmmoMixin {
    @Inject(method = "shouldConsumeAmmo", at = @At("RETURN"), cancellable = true, require = 0, remap = false)
    private void sweetCharm$save(ItemStack gun, LivingEntity shooter, CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValueZ() && Performance.saveAmmo(shooter, gun)) callback.setReturnValue(false);
    }
}
