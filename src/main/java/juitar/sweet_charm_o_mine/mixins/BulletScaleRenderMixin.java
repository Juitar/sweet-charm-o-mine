package juitar.sweet_charm_o_mine.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import juitar.sweet_charm_o_mine.combat.BulletScale;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntityRenderDispatcher.class)
public abstract class BulletScaleRenderMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private <E extends Entity> void sweetCharm$scaleBullet(EntityRenderer<E> renderer, E entity, float entityYaw,
                                                           float partialTicks, PoseStack poseStack,
                                                           MultiBufferSource buffer, int packedLight) {
        if (entity instanceof BulletScale scaled) {
            float scale = scaled.sweetCharm$visualScale();
            if (Math.abs(scale - 1.0F) > 1e-4F) {
                poseStack.pushPose();
                try {
                    poseStack.scale(scale, scale, scale);
                    renderer.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
                } finally {
                    poseStack.popPose();
                }
                return;
            }
        }
        renderer.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }
}
