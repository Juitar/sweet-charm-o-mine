package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

public final class CowboyHatRenderer implements ICurioRenderer {
    private static final ResourceLocation TEXTURE = SweetCharm.resource("textures/entity/cowboy_hat.png");
    private static final ModelPart HAT = createModel();

    static void register() {
        CuriosRendererRegistry.register(SweetCharmItems.COWBOY_HAT.get(), CowboyHatRenderer::new);
    }

    public static boolean replacesHelmet(LivingEntity wearer, HumanoidModel<?> model) {
        return model.head.visible && SweetCharmItems.COWBOY_HAT.get().isVisibleOn(wearer);
    }

    private static ModelPart createModel() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("hat", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-7, -7, -6, 14, 1, 12)
                .texOffs(40, 14).addBox(-8, -8, -5, 2, 1, 10)
                .texOffs(40, 14).addBox(6, -8, -5, 2, 1, 10)
                .texOffs(0, 14).addBox(-5, -11, -5, 10, 4, 10)
                .texOffs(41, 1).addBox(-4, -12, -4, 3, 1, 8)
                .texOffs(41, 1).addBox(1, -12, -4, 3, 1, 8),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32).bakeRoot().getChild("hat");
    }

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(
            ItemStack stack, SlotContext slot, PoseStack pose, RenderLayerParent<T, M> parent,
            MultiBufferSource buffers, int light, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (!(parent.getModel() instanceof HumanoidModel<?> model) || !model.head.visible
                || slot.entity().isInvisible() || (!slot.visible() && !slot.cosmetic())) return;

        pose.pushPose();
        model.head.translateAndRotate(pose);
        // Pumpkins and skulls still render in the separate custom head layer.
        ItemStack head = slot.entity().getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty() && !(head.getItem() instanceof ArmorItem)) {
            pose.translate(0, -2.02F / 16, 0);
        }
        renderModel(pose, buffers, light);
        pose.popPose();
    }

    static void renderModel(PoseStack pose, MultiBufferSource buffers, int light) {
        HAT.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                light, OverlayTexture.NO_OVERLAY);
    }
}
