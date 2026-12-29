package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.client.StackedHearts;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiGraphics.class)
public abstract class StackedHeartBlitMixin {
    @Inject(method = "blit(Lnet/minecraft/resources/ResourceLocation;IIIIII)V", at = @At("HEAD"), require = 0)
    private void sweetCharm$heartSprite(ResourceLocation texture, int x, int y, int u, int v,
                                         int width, int height, CallbackInfo ci) {
        if (width == 9 && height == 9) StackedHearts.blit((GuiGraphics) (Object) this, texture, x, y, u, v);
    }
}
