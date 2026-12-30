package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.Performance;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Forge's RightClickItem event runs after vanilla has already rejected a cooling weapon. */
@Mixin(ServerPlayerGameMode.class)
public abstract class GrooveUseMixin {
    @Inject(method = "useItem", at = @At("HEAD"))
    private void sweetCharm$beginDuet(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                                        CallbackInfoReturnable<InteractionResult> callback) {
        Performance.beginUse(player, stack);
    }

    @Inject(method = "useItem", at = @At("RETURN"))
    private void sweetCharm$finishDuet(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                                       CallbackInfoReturnable<InteractionResult> callback) {
        if (hand == InteractionHand.MAIN_HAND) Performance.finishUse(player, stack, callback.getReturnValue().consumesAction());
    }
}
