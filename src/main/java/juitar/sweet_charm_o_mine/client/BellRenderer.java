package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.HellsBell;
import juitar.sweet_charm_o_mine.network.BellPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ForgeRenderTypes;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

/** One world-space bell for each target the local player is accumulating damage on. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class BellRenderer {
    // Shading is baked into the texels. Directional lighting would dim the eyes a second time.
    private static final RenderType TYPE = ForgeRenderTypes.getUnlitTranslucent(SweetCharm.resource("textures/vfx/hells_bell.png"));
    private static final Map<Integer, Mark> MARKS = new HashMap<>();

    private BellRenderer() {}

    private static final class Mark {
        final LivingEntity target;
        BellPacket state;
        long deadline;
        long lastHit;
        long strike = -100;

        Mark(LivingEntity target) {
            this.target = target;
        }

        void update(BellPacket next, long now) {
            if (next.remaining() == 0) {
                strike = now;
            } else {
                // A subsequent hit may correct drift, but must never wind the clapper back.
                long end = now + next.remaining();
                deadline = state != null && state.due() == next.due() ? Math.min(end, deadline) : end;
                lastHit = now;
            }
            state = next;
        }

        boolean expired(long now) {
            if (target.isRemoved()) return true;
            if (state.remaining() == 0) return now - strike >= 8;
            // An interrupted or cancelled toll never produces a local impact.
            return !target.isAlive() || now - deadline >= 5;
        }
    }

    public static void receive(BellPacket packet) {
        var level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(packet.target()) instanceof LivingEntity target)) return;
        Mark mark = MARKS.get(packet.target());
        if (mark == null || mark.target != target) {
            mark = new Mark(target);
            MARKS.put(packet.target(), mark);
        }
        mark.update(packet, level.getGameTime());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || MARKS.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) MARKS.clear();
        else MARKS.values().removeIf(mark -> mark.target.level() != level || mark.expired(level.getGameTime()));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) MARKS.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || MARKS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var camera = event.getCamera();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer out = null;
        float partial = event.getPartialTick();
        long now = mc.level.getGameTime();
        for (Mark mark : MARKS.values()) {
            var target = mark.target;
            if (target.level() != mc.level || target.isInvisibleTo(mc.player) || mark.expired(now)) continue;
            double lift = target.hasCustomName() || target instanceof Player ? .94 : .43;
            var pos = target.getPosition(partial).add(0, target.getBbHeight() + lift, 0);
            float age = now - mark.strike + partial;
            boolean ringing = age >= 0 && age < 8;
            double span = ringing ? 2.1 : .85;
            if (!event.getFrustum().isVisible(AABB.ofSize(pos, span, 1, span))) continue;
            if (out == null) out = buffers.getBuffer(TYPE);
            var relative = pos.subtract(camera.getPosition());
            pose.pushPose();
            pose.translate(relative.x, relative.y, relative.z);
            // Retain the hollow underside at close range without hiding the eyes behind the lip.
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(-relative.x, -relative.z)));
            float elevation = (float) Math.atan2(relative.y, relative.horizontalDistance());
            // Keep the previous toll visible even when the next burst starts on the same tick.
            if (ringing && mc.options.particles().get() != ParticleStatus.MINIMAL) {
                pose.pushPose();
                pose.mulPose(Axis.XP.rotation(elevation + .32F));
                pose.translate(0, -.07, 0);
                ripple(pose, out, age, mc.options.particles().get() == ParticleStatus.DECREASED);
                pose.popPose();
            }
            pose.mulPose(Axis.XP.rotation(elevation - Mth.clamp(elevation, -.2F, .32F)));
            pose.mulPose(Axis.YP.rotationDegrees(-14));
            pose.scale(.36F, .36F, .36F);
            animate(pose, out, mark, now, partial, age);
            pose.popPose();
        }
        if (out != null) buffers.endBatch(TYPE);
    }

    private static void animate(PoseStack pose, VertexConsumer out, Mark mark, long now, float partial, float age) {
        var state = mark.state;
        float heat = 1 - (float) Math.exp(-state.damage() / 16F);
        int frame;
        float tilt, swing, alpha;
        pose.pushPose();
        if (state.remaining() > 0) {
            float left = mark.deadline - now - partial;
            float elapsed = state.duration() - left;
            float t = Mth.clamp(elapsed / state.duration(), 0, .98F);
            float pop = ease(elapsed / 2);
            float scale = .67F + .33F * pop;
            pose.translate(0, (.43F * Mth.sin(t * Mth.PI) - 2.9F * (1 - pop)) / 16, 0);
            pose.scale(scale, scale, scale);
            tilt = .09F * decay(3 * t) * Mth.sin(9 * t) - .105F * t * t * t * t;
            swing = -.5F * (1 - decay(8 * t)) + .28F * (float) Math.pow(t, 1.7) + .8633F * (float) Math.pow(t, 6);
            float pulse = .24F * decay(1.15F * (now - mark.lastHit + partial));
            frame = Math.round(6 * Math.min(1, heat + pulse));
            alpha = Mth.clamp(1 + left / 5, 0, 1);
        } else {
            float t = age / 20;
            pose.translate(0, .175F * ease(2 * t), 0);
            tilt = -.105F * decay(5 * t) * Mth.cos(17 * t) + .24F * decay(6 * t) * Mth.sin(17 * t);
            swing = .6435F * decay(6.8F * t) * Mth.cos(16 * t);
            frame = age < 1.6F ? 7 : Math.round(heat * 6 * decay(5 * (t - .08F)));
            alpha = Mth.clamp((7.4F - age) / 5.8F, 0, 1);
        }
        if (alpha > 0) BellModel.draw(pose, out, frame, tilt, swing, alpha);
        pose.popPose();
    }

    private static float decay(float x) {
        return (float) Math.exp(-x);
    }

    private static float ease(float t) {
        float left = 1 - Mth.clamp(t, 0, 1);
        return 1 - left * left * left;
    }

    private static void ripple(PoseStack pose, VertexConsumer out, float age, boolean reduced) {
        float t = age / 8;
        float radius = .16F + (reduced ? .58F : .84F) * t * (2 - t);
        float width = .085F - .055F * t;
        float alpha = 1 - t * t;
        band(pose, out, radius - width, radius, HellsBell.TOLL_RED, alpha);
        if (!reduced) band(pose, out, radius - 1.8F * width, radius - width, 0xBF1D38, alpha * .72F);
    }

    // Two adjacent color bands form a single hollow wave, using the model atlas's white texel.
    private static void band(PoseStack pose, VertexConsumer out, float inner, float outer, int rgb, float alpha) {
        float r = (rgb >> 16 & 255) / 255F, g = (rgb >> 8 & 255) / 255F, b = (rgb & 255) / 255F;
        for (int side = 0; side < 8; side++) {
            for (int corner = 0; corner < 4; corner++) {
                float angle = (side + (corner < 2 ? .5F : 1.5F)) * Mth.PI / 4;
                float radius = corner == 0 || corner == 3 ? outer : inner;
                out.vertex(pose.last().pose(), radius * Mth.cos(angle), 0, radius * Mth.sin(angle))
                        .color(r, g, b, alpha).uv(63 / 64F, 63 / 512F)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
                        .normal(pose.last().normal(), 0, 1, 0).endVertex();
            }
        }
    }
}
