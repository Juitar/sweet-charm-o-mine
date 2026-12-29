package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.HellsBell;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Player.hurt posts its own attack hook before calling LivingEntity.hurt. Catch both entry points. */
@Mixin({LivingEntity.class, Player.class})
public abstract class BellHitMixin {
    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void sweetCharm$deferHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> result) {
        if (HellsBell.collect((LivingEntity) (Object) this, source, amount)) {
            // Cancel the victim's damage path but let the weapon spend the round and run its hit effects.
            result.setReturnValue(true);
        }
    }
}
