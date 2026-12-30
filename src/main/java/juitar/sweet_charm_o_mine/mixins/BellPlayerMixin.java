package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.HellsBell;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Player overrides actuallyHurt and owns its health write, exhaustion and statistics.
@Mixin(Player.class)
public abstract class BellPlayerMixin {
    @Redirect(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setHealth(F)V"))
    private void sweetCharm$deferPlayerHealth(Player target, float remaining, DamageSource source, float incoming) {
        HellsBell.applyHealth(target, source, remaining);
    }
}
