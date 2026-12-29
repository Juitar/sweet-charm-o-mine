package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;

import java.util.Map;
import java.util.stream.IntStream;

/** One texel per model unit. Each 64px row is a heat level, with the strike flash last. */
record BellModel(ModelPart shell, ModelPart clapper) {
    private static final BellModel[] FRAMES = IntStream.range(0, 8).mapToObj(BellModel::bake).toArray(BellModel[]::new);

    private static BellModel bake(int frame) {
        int row = frame * 64;
        var body = CubeListBuilder.create()
                // The walls and both steps of the lip are hollow, including from below.
                .texOffs(0, row + 0).addBox(-4, -2, 3, 8, 5, 1)
                .texOffs(18, row + 0).addBox(-4, -2, -4, 8, 5, 1)
                .texOffs(36, row + 0).addBox(-4, -2, -3, 1, 5, 6)
                .texOffs(50, row + 0).addBox(3, -2, -3, 1, 5, 6)
                .texOffs(0, row + 6).addBox(-5, -3, 4, 10, 1, 1)
                .texOffs(0, row + 8).addBox(-5, -3, -5, 10, 1, 1)
                .texOffs(0, row + 11).addBox(-5, -3, -4, 1, 1, 8)
                .texOffs(18, row + 11).addBox(4, -3, -4, 1, 1, 8)
                .texOffs(36, row + 11).addBox(-6, -5, 5, 12, 2, 1)
                .texOffs(36, row + 14).addBox(-6, -5, -6, 12, 2, 1)
                .texOffs(0, row + 20).addBox(-6, -5, -5, 1, 2, 10)
                .texOffs(22, row + 20).addBox(5, -5, -5, 1, 2, 10)
                // Crown, horns and hanger
                .texOffs(0, row + 32).addBox(-4, 3, -4, 8, 1, 8)
                .texOffs(32, row + 32).addBox(-3, 4, -3, 6, 1, 6)
                .texOffs(44, row + 17).addBox(-5, 2, -2, 1, 2, 4)
                .texOffs(54, row + 17).addBox(4, 2, -2, 1, 2, 4)
                .texOffs(44, row + 23).addBox(-7, 2, -2, 2, 2, 3)
                .texOffs(54, row + 23).addBox(5, 2, -2, 2, 2, 3)
                .texOffs(0, row + 41).addBox(-8, 4, -2, 2, 2, 3)
                .texOffs(10, row + 41).addBox(6, 4, -2, 2, 2, 3)
                .texOffs(20, row + 41).addBox(-7, 6, -1, 1, 1, 2)
                .texOffs(26, row + 41).addBox(6, 6, -1, 1, 1, 2)
                .texOffs(32, row + 41).addBox(-2, 5, -1, 1, 2, 2)
                .texOffs(38, row + 41).addBox(1, 5, -1, 1, 2, 2)
                .texOffs(44, row + 41).addBox(-2, 7, -1, 4, 1, 2);
        var tongue = CubeListBuilder.create()
                .texOffs(0, row + 46).addBox(-1, 0, -1, 2, 3, 2)
                .texOffs(8, row + 46).addBox(-0.5F, -6, -0.5F, 1, 6, 1)
                .texOffs(12, row + 46).addBox(-1, -8, -1, 2, 2, 2);
        return new BellModel(part(body), part(tongue));
    }

    private static ModelPart part(CubeListBuilder boxes) {
        return new ModelPart(boxes.getCubes().stream().map(c -> c.bake(64, 512)).toList(), Map.of());
    }

    static void draw(PoseStack pose, VertexConsumer out, int frame, float tilt, float swing, float alpha) {
        var model = FRAMES[frame];
        pose.pushPose();
        pose.translate(0, .25, 0);
        pose.mulPose(Axis.ZP.rotation(tilt));
        pose.translate(0, -.25, 0);
        model.shell.render(pose, out, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, alpha);
        pose.mulPose(Axis.ZP.rotation(swing));
        model.clapper.render(pose, out, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 1, 1, 1, alpha);
        pose.popPose();
    }
}
