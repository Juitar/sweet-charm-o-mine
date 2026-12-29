package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.HellsBell;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.mehvahdjukaar.dummmmmmy.configs.ClientConfigs", remap = false)
public abstract class BellDamageColorMixin {
    // Only replace Target Dummy's fallback. Keep explicit colors from the player's config.
    @Inject(method = "getDamageColor", at = @At("TAIL"), cancellable = true, require = 0)
    private static void sweetCharm$bellColor(ResourceLocation type, CallbackInfoReturnable<Integer> result) {
        if (HellsBell.TOLL.location().equals(type)) result.setReturnValue(HellsBell.TOLL_RED);
    }
}
