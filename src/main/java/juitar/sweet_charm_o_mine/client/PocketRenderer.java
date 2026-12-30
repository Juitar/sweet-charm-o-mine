package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.items.BulletManager;
import juitar.sweet_charm_o_mine.items.PocketItem;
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
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

import java.util.Locale;

final class PocketRenderer implements ICurioRenderer {
    private static final int MAX_VISIBLE = 2;
    private static final ModelPart POUCH = createModel();
    private final ResourceLocation texture;

    private PocketRenderer(PocketItem item) {
        String tier = item.getPocketType().name().toLowerCase(Locale.ROOT);
        texture = SweetCharm.resource("textures/entity/bullet_pocket/" + tier + ".png");
    }

    static void register() {
        for (var entry : SweetCharmItems.REG.getEntries()) {
            if (entry.get() instanceof PocketItem pocket) {
                CuriosRendererRegistry.register(pocket, () -> new PocketRenderer(pocket));
            }
        }
    }

    private static ModelPart createModel() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("pouch", CubeListBuilder.create()
                .texOffs(0, 0).addBox(0, -3, -2, 5, 3, 2)
                .texOffs(0, 5).addBox(0, -5, -3, 5, 2, 3)
                .texOffs(0, 10).addBox(2, -3, -3, 1, 1, 1),
                PartPose.offset(-2.5F, 6, 0));
        return LayerDefinition.create(mesh, 16, 16).bakeRoot().getChild("pouch");
    }

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(
            ItemStack stack, SlotContext slot, PoseStack pose, RenderLayerParent<T, M> parent,
            MultiBufferSource buffers, int light, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (!(parent.getModel() instanceof HumanoidModel<?> model)
                || slot.entity().isInvisible() || (!slot.visible() && !slot.cosmetic())) {
            return;
        }
        int position = displayPosition(slot);
        if (position >= MAX_VISIBLE) return;

        boolean right = position == 0;
        ModelPart leg = right ? model.rightLeg : model.leftLeg;
        if (!leg.visible) return;

        // Anchor to the base leg even on skins with transparent pants. Vanilla leggings
        // extend 0.4 pixels. A slight inset prevents coplanar faces in both cases.
        float offset = slot.entity().getItemBySlot(EquipmentSlot.LEGS).isEmpty() ? 1.975F : 2.375F;
        pose.pushPose();
        leg.translateAndRotate(pose);
        // Crouching lowers the hands over the flap. Give them one pixel of clearance.
        pose.translate((right ? -offset : offset) / 16, model.crouching ? 1.0F / 16 : 0, 0);
        pose.mulPose(Axis.YP.rotationDegrees(right ? 90 : -90));
        POUCH.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    // Count only visible pockets ahead of this one in BulletManager's slot order.
    private static int displayPosition(SlotContext slot) {
        String dedicated = BulletManager.DEDICATED_POCKET_SLOT;
        if (dedicated.equals(slot.identifier()) && slot.index() == 0) return 0;

        return CuriosApi.getCuriosInventory(slot.entity()).map(inventory -> {
            int position = 0;
            for (var entry : inventory.getCurios().entrySet()) {
                String id = entry.getKey();
                boolean current = id.equals(slot.identifier());
                if (!current && !dedicated.equals(id)
                        && (dedicated.equals(slot.identifier()) || id.compareTo(slot.identifier()) > 0)) continue;

                var handler = entry.getValue();
                int limit = current ? slot.index() : handler.getSlots();
                for (int i = 0; i < limit; i++) {
                    ItemStack shown = handler.getCosmeticStacks().getStackInSlot(i);
                    if (shown.isEmpty()) {
                        if (i >= handler.getRenders().size() || !handler.getRenders().get(i)) continue;
                        shown = handler.getStacks().getStackInSlot(i);
                    }
                    if (shown.getItem() instanceof PocketItem && ++position == MAX_VISIBLE) {
                        return MAX_VISIBLE;
                    }
                }
            }
            return position;
        }).orElse(MAX_VISIBLE);
    }
}
