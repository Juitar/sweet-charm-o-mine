package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

import java.util.Map;
import java.util.WeakHashMap;

public final class SlimeCharmRenderer implements ICurioRenderer {
    private static final ResourceLocation TEXTURE = SweetCharm.resource("textures/entity/slime_charm.png");
    private static final Map<LivingEntity, SlimeMotion> MOTION = new WeakHashMap<>();

    static void register() {
        CuriosRendererRegistry.register(SweetCharmItems.SLIME_CHARM.get(), SlimeCharmRenderer::new);
    }

    public static void recoil(int owner) {
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(owner) instanceof LivingEntity wearer) {
            MOTION.computeIfAbsent(wearer, ignored -> new SlimeMotion()).fire(wearer.tickCount);
        }
    }

    @Override
    public <T extends LivingEntity, M extends EntityModel<T>> void render(
            ItemStack stack, SlotContext slot, PoseStack pose, RenderLayerParent<T, M> parent,
            MultiBufferSource buffers, int light, float limbSwing, float limbSwingAmount,
            float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        LivingEntity wearer = slot.entity();
        if (!(parent.getModel() instanceof HumanoidModel<?> model) || !model.body.visible
                || wearer.isInvisible() || (!slot.visible() && !slot.cosmetic())) return;

        boolean free = !wearer.isPassenger() && !wearer.isInWaterOrBubble() && !wearer.isInLava()
                && !wearer.isFallFlying() && !wearer.onClimbable()
                && !(wearer instanceof Player player && player.getAbilities().flying);
        SlimeMotion.Pose motion = MOTION.computeIfAbsent(wearer, ignored -> new SlimeMotion())
                .animate(wearer.tickCount, partialTick, free ? limbSwingAmount : 0,
                        free && !wearer.onGround(), free && wearer.onGround());

        // Follow the torso instead of swinging with the arm. Lift onto the pauldrons when armored.
        float shoulder = wearer.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArmorItem ? 1 : 0;
        boolean hat = CowboyHatRenderer.replacesHelmet(wearer, model);
        float side = hat ? 6.8F : wearer.getItemBySlot(EquipmentSlot.HEAD).getItem() instanceof ArmorItem ? 7.1F : 6.47F;
        float height = motion.height();
        pose.pushPose();
        model.body.translateAndRotate(pose);
        pose.scale(1 / 16F, 1 / 16F, 1 / 16F);
        pose.translate(side, -shoulder - motion.lift(), -.22F + motion.back());
        if (hat) {
            // Keep the crown below the wearer's brim. The felt stays rigid as the jelly squashes.
            height = Math.min(height * (1 - .11F * shoulder), (4.42F - shoulder - motion.lift()) / 3.6F);
            pose.pushPose();
            pose.translate(.12F, -3.6F * height + .12F, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(4 + (1 - height) * 9));
            pose.scale(16 * .30F, 16 * .25F, 16 * .30F);
            pose.translate(0, 6 / 16F, 0);
            CowboyHatRenderer.renderModel(pose, buffers, light);
            pose.popPose();
        }
        pose.scale(motion.width(), height, motion.width());
        var out = buffers.getBuffer(RenderType.entityTranslucentCull(TEXTURE));
        var matrix = pose.last();
        CORE.draw(matrix, out, light);
        GLAZE.draw(matrix, out, light);
        float eyes = motion.eyes();
        front(matrix, out, light, -1.2F, -1.72F - .68F * eyes, -1.824F, 2.4F, .8F * eyes, 38, 12, 6, 2);
        pose.popPose();
    }

    // The atlas uses per-face UVs. Only the outward faces of the translucent boxes are visible.
    private static final Box CORE = new Box(1.58F, -3.1F, -.32F, -1.12F, 1.32F, 0, 10, 18, 0, 18, 12, 8, 7, 6);
    private static final Box GLAZE = new Box(2, -3.6F, 0, -1.8F, 1.8F, 0, 12, 24, 36, 48, 0, 10, 9, 9);

    private record Box(float x, float top, float bottom, float near, float far,
                       int frontU, int sideU, int topU, int rearU, int bottomU, int v, int w, int h, int d) {
        void draw(PoseStack.Pose p, VertexConsumer out, int light) {
            float height = bottom - top, depth = far - near;
            front(p, out, light, -x, top, near, 2*x, height, frontU, v, w, h);
            quad(p, out, light, x, top, far, -2*x, 0, height, 0, rearU, v, w, h, 0, 0, 1);
            quad(p, out, light, x, top, near, 0, depth, height, 0, sideU, v, d, h, 1, 0, 0);
            quad(p, out, light, -x, top, far, 0, -depth, height, 0, sideU, v, d, h, -1, 0, 0);
            quad(p, out, light, -x, top, far, 2*x, 0, 0, -depth, topU, v, w, d, 0, -1, 0);
            quad(p, out, light, -x, bottom, near, 2*x, 0, 0, depth, bottomU, v, w, d, 0, 1, 0);
        }
    }

    private static void front(PoseStack.Pose p, VertexConsumer out, int light, float x, float y, float z,
                              float width, float height, int u, int v, int w, int h) {
        quad(p, out, light, x, y, z, width, 0, height, 0, u, v, w, h, 0, 0, -1);
    }

    private static void quad(PoseStack.Pose p, VertexConsumer out, int light, float x, float y, float z,
                             float ux, float uz, float vy, float vz,
                             int u, int v, int w, int h, int nx, int ny, int nz) {
        vertex(p, out, light, x, y, z, u, v, nx, ny, nz);
        vertex(p, out, light, x, y+vy, z+vz, u, v+h, nx, ny, nz);
        vertex(p, out, light, x+ux, y+vy, z+vz+uz, u+w, v+h, nx, ny, nz);
        vertex(p, out, light, x+ux, y, z+uz, u+w, v, nx, ny, nz);
    }

    private static void vertex(PoseStack.Pose p, VertexConsumer out, int light, float x, float y, float z,
                               int u, int v, int nx, int ny, int nz) {
        out.vertex(p.pose(), x, y, z).color(255, 255, 255, 255).uv(u / 64F, v / 32F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(p.normal(), nx, ny, nz).endVertex();
    }
}
