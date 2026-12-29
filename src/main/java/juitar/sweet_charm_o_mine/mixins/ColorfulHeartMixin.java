package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.client.StackedHearts;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "terrails.colorfulhearts.render.RenderUtils", remap = false)
public abstract class ColorfulHeartMixin {
    @Inject(method = "drawColoredTexturedQuad(Lorg/joml/Matrix4f;IIIIIFFFFIIII)V", at = @At("HEAD"), require = 0)
    private static void sweetCharm$heartSprite(Matrix4f pose, int x, int endX, int y, int endY, int z,
            float u, float endU, float v, float endV, int r, int g, int b, int a, CallbackInfo ci) {
        if (endX - x == 9 && endY - y == 9) StackedHearts.colored(x, y, u, v);
    }
}
