package juitar.sweet_charm_o_mine.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import juitar.sweet_charm_o_mine.client.CowboyHatRenderer;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidArmorLayer.class)
public abstract class CowboyHatArmorMixin {
    @Inject(method = "renderArmorPiece", at = @At("HEAD"), cancellable = true)
    private void sweetCharm$hideHelmet(PoseStack pose, MultiBufferSource buffers, LivingEntity wearer,
                                       EquipmentSlot slot, int light, HumanoidModel<?> armor, CallbackInfo ci) {
        if (slot != EquipmentSlot.HEAD || wearer.getItemBySlot(slot).isEmpty()) return;
        var layer = (HumanoidArmorLayer<?, ?, ?>) (Object) this;
        if (CowboyHatRenderer.replacesHelmet(wearer, layer.getParentModel())) ci.cancel();
    }
}
