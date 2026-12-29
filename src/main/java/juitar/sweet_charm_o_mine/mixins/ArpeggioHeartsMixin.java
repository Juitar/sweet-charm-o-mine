package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.client.ArpeggioHearts;
import juitar.sweet_charm_o_mine.client.BandClient;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep Forge's row layout, regeneration bounce, damage flash and pack-specific heart art. */
@Mixin(Gui.class)
public abstract class ArpeggioHeartsMixin {
    @Unique private int sweetCharm$held;
    @Unique private boolean sweetCharm$half;
    @Unique private int sweetCharm$nextHeart;

    @Inject(method = "renderHearts", at = @At("HEAD"), require = 0)
    private void sweetCharm$beginHearts(GuiGraphics graphics, Player player, int x, int y, int rowHeight,
            int regen, float maxHealth, int health, int previous, int absorption, boolean flash, CallbackInfo ci) {
        sweetCharm$held = BandClient.heldHealth(player, health);
        sweetCharm$half = (health & 1) != 0;
        sweetCharm$nextHeart = 0;
    }

    // Only the fourth call draws current HP, from the highest filled slot down. Skip containers,
    // absorption (even when withered), and the blinking old-health layer. Fail open on replaced HUDs.
    @Inject(method = "renderHearts", at = @At(value = "INVOKE", ordinal = 3,
            target = "Lnet/minecraft/client/gui/Gui;renderHeart(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/gui/Gui$HeartType;IIIZZ)V"),
            require = 0)
    private void sweetCharm$markCurrentHeart(CallbackInfo ci) {
        if (sweetCharm$held <= 0) return;
        int size = sweetCharm$half ? 1 : 2;
        sweetCharm$nextHeart = sweetCharm$held < size ? 1 : 2;
        sweetCharm$held -= size;
        sweetCharm$half = false;
    }

    @ModifyArg(method = "renderHeart", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V"),
            index = 0, require = 0)
    private ResourceLocation sweetCharm$heartTexture(ResourceLocation original) {
        int marked = sweetCharm$nextHeart;
        sweetCharm$nextHeart = 0;
        return marked == 0 ? original : ArpeggioHearts.mark(original, marked == 1);
    }
}
