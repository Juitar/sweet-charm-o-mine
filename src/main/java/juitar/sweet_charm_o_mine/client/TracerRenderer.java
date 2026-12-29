package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.TracerPacket;
import net.minecraft.Util;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class TracerRenderer {
    private static final long DURATION_MS = 160L;
    private record Tracer(Vec3 start, Vec3 end, int color, long born) {}
    private static final List<Tracer> TRACERS = new ArrayList<>();

    private TracerRenderer() {}

    public static void receive(TracerPacket packet) {
        if (TRACERS.size() >= 64) TRACERS.remove(0);
        var level = Minecraft.getInstance().level;
        if (level != null && packet.trail() != ParticleTypes.SMOKE) {
            // The instantaneous round never runs GWR's client move(), so sample its own trail here.
            int count = Math.min(14, (int) Math.ceil(packet.start().distanceTo(packet.end()) / 1.25));
            for (int i = 1; i <= count; i++) {
                Vec3 p = packet.start().lerp(packet.end(), (double) i / count);
                level.addParticle(packet.trail(), p.x, p.y, p.z, 0, 0, 0);
            }
        }
        TRACERS.add(new Tracer(packet.start(), packet.end(), packet.color(), Util.getMillis()));
    }

    public static void clear() {
        TRACERS.clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) TRACERS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || TRACERS.isEmpty()) return;
        long now = Util.getMillis();
        TRACERS.removeIf(t -> now - t.born >= DURATION_MS);
        if (TRACERS.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        Matrix4f mat = pose.last().pose();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());

        for (Tracer tracer : TRACERS) {
            float fade = 1.0F - (now - tracer.born) / (float) DURATION_MS;
            int alpha = Math.max(0, Math.min(255, (int) (fade * 240)));
            int r = (tracer.color >> 16) & 0xFF;
            int g = (tracer.color >> 8) & 0xFF;
            int b = tracer.color & 0xFF;
            Vec3 n = tracer.end.subtract(tracer.start);
            double l = n.length();
            if (l < 1e-5) continue;
            float nx = (float) (n.x / l), ny = (float) (n.y / l), nz = (float) (n.z / l);
            lines.vertex(mat, (float) tracer.start.x, (float) tracer.start.y, (float) tracer.start.z)
                    .color(r, g, b, alpha).normal(pose.last().normal(), nx, ny, nz).endVertex();
            lines.vertex(mat, (float) tracer.end.x, (float) tracer.end.y, (float) tracer.end.z)
                    .color(r, g, b, Math.max(20, alpha / 3)).normal(pose.last().normal(), nx, ny, nz).endVertex();
        }
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }
}
