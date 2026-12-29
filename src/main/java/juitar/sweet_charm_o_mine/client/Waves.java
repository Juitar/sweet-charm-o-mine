package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

import static juitar.sweet_charm_o_mine.network.BandCue.Kind.*;

/**
 * Expressive pixel-art musical VFX for Groove, Dunlop Pick, Looper Pedal, and Resonance Tuning Fork.
 * Pass 1 (band_vfx core shader): sculpted musical sonic-boom contours (4/5/6-point starbursts,
 *   oscillating sine-wave EQ walls, sweeping crescent arcs, scalloped harp flowers, dancing ribbons).
 * Pass 2 (band_notes.png 128x128): lively rocking/dancing musical notes, pixel starbursts, EQ bars & sigils.
 */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class Waves {
    // Core shader materials (Pass 1)
    private static final int MAT_RING = 0;
    private static final int MAT_WAVE_WALL = 1;
    private static final int MAT_RIBBON = 2;
    private static final int MAT_CRESCENT = 3;
    private static final int MAT_SPARK = 4;
    private static final int MAT_BURST_STAR = 5;

    // Textured sprite atlas band_notes.png (128x128, Pass 2)
    private static final ResourceLocation NOTES_ATLAS = SweetCharm.resource("textures/vfx/band_notes.png");
    private static final float NOTES_W = 128.0F;
    private static final float NOTES_H = 128.0F;

    // Row 0 (y = 0, 16x16): Musical note glyphs
    private static final int TILE_EIGHTH = 0;
    private static final int TILE_BEAMED = 1;
    private static final int TILE_SIXTEENTH = 2;
    private static final int TILE_CLEF = 3;
    private static final int TILE_SHARP = 4;
    private static final int TILE_SNAPPED = 5;
    private static final int TILE_FORK = 6;
    private static final int TILE_PICK = 7;

    // Row 1 (y = 16, 16x16): Stars, crescents, animated EQ, trill
    private static final int TILE_CRESCENT = 0;
    private static final int TILE_STAR4_SOLID = 1;
    private static final int TILE_EQ_BASE = 2;    // frames 2, 3, 4
    private static final int TILE_STAR5_SOLID = 5;
    private static final int TILE_STAR4_RING = 6;
    private static final int TILE_TRILL = 7;

    // Row 2 & 3 (32x32 medallions / sonic boom shapes)
    private static final int SIGIL_STAR6_U = 0,   SIGIL_STAR6_V = 32;
    private static final int SIGIL_STAR5_U = 32,  SIGIL_STAR5_V = 32;
    private static final int SIGIL_PETAL_U = 64,  SIGIL_PETAL_V = 32;
    private static final int SIGIL_LOOPER_U = 96, SIGIL_LOOPER_V = 32;
    private static final int SIGIL_STAR4_U = 0,   SIGIL_STAR4_V = 64;
    private static final int SIGIL_CRES_U = 32,   SIGIL_CRES_V = 64;
    private static final int SIGIL_WAVE_U = 64,   SIGIL_WAVE_V = 64;
    private static final int SIGIL_SNAP_U = 96,   SIGIL_SNAP_V = 64;

    // Musical accessory palettes
    private static final int COLOR_CHORD = 0xFF9E3D;
    private static final int COLOR_GOLD = 0xFFD45C;
    private static final int COLOR_SWEEP = 0x45FCD2;
    private static final int COLOR_HARMONIC = 0xFF5E7A;
    private static final int COLOR_SNAP = 0xFF3E58;
    private static final int COLOR_ECHO = 0xA791FF;
    private static final int COLOR_RESONANCE = 0x6EE6F2;

    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 EAST = new Vec3(1, 0, 0);
    private static final Vec3 SOUTH = new Vec3(0, 0, 1);

    private static final ArrayDeque<Pulse> ACTIVE = new ArrayDeque<>();
    private static final List<VisiblePulse> VISIBLE = new ArrayList<>(64);
    private static ShaderInstance bandShader;
    private static long seedCounter = 1L;

    private enum WaveShape { STAR_4, STAR_5, STAR_6, SINE_WAVE, PETAL_6, JAGGED_SNAP }
    private record Pulse(BandCue cue, long start, int life, long seed, boolean resonant, Vec3 lookDir) {}
    private record VisiblePulse(Pulse pulse, double t, boolean self1P, double fieldRadius) {}

    private static final RenderStateShard.TransparencyStateShard PREMULTIPLIED =
            new RenderStateShard.TransparencyStateShard("scom_band_vfx_premultiplied",
                    () -> {
                        RenderSystem.enableBlend();
                        RenderSystem.blendFuncSeparate(
                                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                    },
                    () -> {
                        RenderSystem.disableBlend();
                        RenderSystem.defaultBlendFunc();
                    });

    private static final class Layer extends RenderStateShard {
        private Layer() { super("scom_band_vfx_state", () -> {}, () -> {}); }

        static final RenderType BAND_VFX = RenderType.create(
                "scom_band_vfx",
                DefaultVertexFormat.POSITION_COLOR_TEX,
                VertexFormat.Mode.QUADS,
                32768,
                false,
                false,
                RenderType.CompositeState.builder()
                        .setShaderState(new ShaderStateShard(() -> bandShader))
                        .setTransparencyState(PREMULTIPLIED)
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setOutputState(WEATHER_TARGET)
                        .createCompositeState(false));

        static final RenderType BAND_NOTES = RenderType.create(
                "scom_band_notes",
                DefaultVertexFormat.POSITION_TEX_COLOR,
                VertexFormat.Mode.QUADS,
                8192,
                false,
                true,
                RenderType.CompositeState.builder()
                        .setShaderState(new ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new TextureStateShard(NOTES_ATLAS, false, false))
                        .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setDepthTestState(LEQUAL_DEPTH_TEST)
                        .setWriteMaskState(COLOR_WRITE)
                        .setOutputState(WEATHER_TARGET)
                        .createCompositeState(false));
    }

    private Waves() {}

    public static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                            SweetCharm.resource("band_vfx"), DefaultVertexFormat.POSITION_COLOR_TEX),
                    shader -> bandShader = shader);
        } catch (IOException e) {
            throw new RuntimeException("Failed to register band_vfx core shader", e);
        }
    }

    static void receive(BandCue cue, long now) {
        int life = switch (cue.kind()) {
            case FIELD -> 14;
            case CHORD, RIFF -> 11;
            case SNAP, RESOLVE -> 10;
            case DASH, NOTE, HARMONIC -> 9;
            case ACCENT, BEND, RECOVER, READY -> 8;
            case SHOT -> 6;
            default -> 0;
        };
        if (life == 0) return;

        Minecraft mc = Minecraft.getInstance();
        boolean resonant = false;
        Vec3 look = Vec3.ZERO;
        if (mc.level != null) {
            Entity owner = mc.level.getEntity(cue.owner());
            if (owner instanceof LivingEntity living) {
                resonant = SweetCharmItems.RESONANCE_TUNING_FORK.get().isEquippedBy(living);
                look = living.getLookAngle();
            }
        }
        if (ACTIVE.size() >= 64) ACTIVE.removeFirst();
        long seed = (seedCounter++ * 0x9E3779B97F4A7C15L) ^ (now * 31L) ^ cue.owner();
        ACTIVE.addLast(new Pulse(cue, now, life, seed, resonant, look));
    }

    static void clear() {
        ACTIVE.clear();
        VISIBLE.clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER || ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;

        long now = level.getGameTime();
        ACTIVE.removeIf(p -> now - p.start >= p.life);
        if (ACTIVE.isEmpty()) return;

        Camera camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        Frustum frustum = event.getFrustum();
        float partial = event.getPartialTick();
        ParticleStatus particles = mc.options.particles().get();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        int localId = mc.player == null ? -1 : mc.player.getId();

        VISIBLE.clear();
        for (Pulse pulse : ACTIVE) {
            BandCue c = pulse.cue;
            double t = Mth.clamp((now - pulse.start + partial) / (double) pulse.life, 0.0, 1.0);
            boolean self1P = firstPerson && c.owner() == localId;
            double fieldR = c.kind() == FIELD ? Math.max(2.0, c.from().distanceTo(c.to())) : 0.0;

            AABB bounds = switch (c.kind()) {
                case CHORD, DASH, NOTE, HARMONIC -> new AABB(c.from(), c.to()).inflate(2.8);
                case FIELD -> new AABB(c.from(), c.from()).inflate(fieldR + 1.8, 2.8, fieldR + 1.8);
                case ACCENT, BEND, SHOT -> {
                    Vec3 anchor = resolveOwnerEye(level, c.owner(), c.from(), partial);
                    yield new AABB(anchor, anchor).inflate(2.8);
                }
                case RIFF, RECOVER, SNAP, RESOLVE, READY -> {
                    Vec3 feet = resolveOwnerFeet(level, c.owner(), c.from(), partial);
                    yield new AABB(feet, feet).inflate(2.8);
                }
                default -> null;
            };
            if (bounds != null && frustum.isVisible(bounds)) {
                VISIBLE.add(new VisiblePulse(pulse, t, self1P, fieldR));
            }
        }
        if (VISIBLE.isEmpty()) return;

        var buffers = mc.renderBuffers().bufferSource();
        Matrix4f pose = new Matrix4f();

        // PASS 1: Core-shader fluid musical contours (starbursts, vibrating waves, crescents, ribbons)
        if (bandShader != null) {
            VertexConsumer vfxOut = buffers.getBuffer(Layer.BAND_VFX);
            for (VisiblePulse vp : VISIBLE) {
                renderShaderPass(vfxOut, pose, level, eye, camera, vp, partial, particles);
            }
            buffers.endBatch(Layer.BAND_VFX);
        }

        // PASS 2: Lively rocking pixel musical notes, star glyphs, EQ bars & oriented sonic-boom sigils
        VertexConsumer notesOut = buffers.getBuffer(Layer.BAND_NOTES);
        for (VisiblePulse vp : VISIBLE) {
            renderNotesPass(notesOut, pose, level, eye, camera, vp, partial, particles);
        }
        buffers.endBatch(Layer.BAND_NOTES);
    }

    // =========================================================================
    // PASS 1: EXPRESSIVE MUSICAL CONTOURS (Layer.BAND_VFX)
    // =========================================================================

    private static void renderShaderPass(VertexConsumer out, Matrix4f pose, Level level, Vec3 eye,
                                         Camera camera, VisiblePulse vp, float partial, ParticleStatus particles) {
        Pulse pulse = vp.pulse;
        BandCue c = pulse.cue;
        double t = vp.t;
        boolean self1P = vp.self1P;

        switch (c.kind()) {
            case CHORD -> renderForwardChordVfx(out, pose, eye, camera, pulse, t, self1P, particles);
            case FIELD -> renderRadialFieldVfx(out, pose, eye, camera, pulse, t, vp.fieldRadius, particles);
            case DASH -> renderDashVfx(out, pose, eye, camera, pulse, t, self1P, particles);
            case NOTE, HARMONIC -> renderSonicBoltVfx(out, pose, eye, camera, pulse, t, self1P, particles);
            case ACCENT -> {
                Vec3 anchor = resolveOwnerEye(level, c.owner(), c.from(), partial);
                Vec3 dir = resolveOwnerLook(level, c.owner(), pulse.lookDir, partial);
                Vec3 center = anchor.add(dir.scale(self1P ? 1.48 : 1.05)).add(0, self1P ? -0.18 : -0.05, 0);
                renderAccentVfx(out, pose, eye, camera, center, dir, t, self1P, particles);
            }
            case BEND -> {
                Vec3 anchor = resolveOwnerEye(level, c.owner(), c.from(), partial);
                Vec3 dir = resolveOwnerLook(level, c.owner(), pulse.lookDir, partial);
                Vec3 center = anchor.add(dir.scale(self1P ? 1.50 : 1.10)).add(0, self1P ? -0.34 : -0.18, 0);
                renderBendVfx(out, pose, eye, camera, center, dir, t, self1P, particles);
            }
            case RIFF, RECOVER, SNAP, RESOLVE, READY -> {
                Vec3 feet = resolveOwnerFeet(level, c.owner(), c.from(), partial);
                renderPlayerCueVfx(out, pose, eye, camera, feet, pulse, t, self1P, particles);
            }
            default -> {}
        }
    }

    private static void renderForwardChordVfx(VertexConsumer out, Matrix4f pose, Vec3 eye, Camera camera,
                                              Pulse pulse, double t, boolean isSelf1P, ParticleStatus particles) {
        BandCue c = pulse.cue;
        Vec3 diff = c.to().subtract(c.from());
        double totalLen = diff.length();
        if (totalLen < 0.08) return;
        Vec3 axis = diff.scale(1.0 / totalLen);
        Vec3 start = isSelf1P ? c.from().add(axis.scale(Math.min(0.85, totalLen * 0.25))).add(0, -0.10, 0) : c.from();
        Vec3 a = start.subtract(eye);
        Vec3 b = c.to().subtract(eye);

        Vec3 right = axis.cross(Math.abs(axis.y) > 0.96 ? EAST : UP).normalize();
        Vec3 up = right.cross(axis).normalize();
        int tint = c.echo() ? COLOR_ECHO : COLOR_CHORD;

        // Lead wave: spinning 5-point rock starburst! Trailing waves: vibrating guitar-string sine waves!
        for (int j = 0; j < 3; ++j) {
            double localT = (t - j * 0.11) / 0.78;
            if (localT <= 0.0 || localT >= 1.0) continue;
            double ease = 1.0 - (1.0 - localT) * (1.0 - localT);
            Vec3 center = a.lerp(b, 0.08 + ease * 0.92);
            double dist = center.length();
            double nearScale = Mth.clamp((dist - 0.15) / 0.95, 0.40, 1.0);
            double radius = (0.32 + 1.25 * Math.sqrt(ease)) * nearScale;
            double width = (j == 0 ? 0.23 : 0.15) * (1.0 - 0.25 * localT) * nearScale;
            float alpha = (float) ((1.0 - localT) * (j == 0 ? 0.95 : 0.64));
            double rot = pulse.seed * 0.001 + j * 0.65 + t * (j == 0 ? 1.8 : -1.2);
            WaveShape shape = (j == 0) ? WaveShape.STAR_5 : WaveShape.SINE_WAVE;

            emitShapedWaveRing(out, pose, center, right, up, radius, width, rot, t, shape,
                    j == 0 ? (c.echo() ? COLOR_ECHO : COLOR_GOLD) : tint, alpha);
            if (j == 0 && pulse.resonant) {
                emitShapedWaveRing(out, pose, center.add(axis.scale(-0.08)), right, up,
                        radius * 1.14, width * 0.60, -rot * 0.8, t, WaveShape.STAR_6, COLOR_RESONANCE, alpha * 0.68F);
            }
        }

        // Two opposing sweeping crescent sonic arcs flanking the lead wave
        if (t < 0.85) {
            double ct = t / 0.85;
            double ease = 1.0 - (1.0 - ct) * (1.0 - ct);
            Vec3 mid = a.lerp(b, 0.14 + ease * 0.82);
            double nearScale = Mth.clamp((mid.length() - 0.15) / 0.95, 0.40, 1.0);
            double r = (0.55 + 1.35 * Math.sqrt(ease)) * nearScale;
            float ca = (float) ((1.0 - ct) * 0.82);
            double baseRot = pulse.seed * 0.002 + ct * 2.1;
            emitCrescentArc(out, pose, mid, right, up, r, 0.20 * nearScale, baseRot, 2.15, tint, ca);
            emitCrescentArc(out, pose, mid, right, up, r, 0.20 * nearScale, baseRot + Math.PI, 2.15, tint, ca);
        }

        int sparks = particles == ParticleStatus.ALL ? 5 : particles == ParticleStatus.DECREASED ? 2 : 0;
        for (int i = 0; i < sparks; ++i) {
            double ang = (Math.PI * 2.0 * i / sparks) + hashUnit(pulse.seed + i * 19L) * 0.45;
            double st = Mth.clamp(t * (1.05 + 0.25 * hashUnit(pulse.seed + i * 53L)), 0.0, 1.0);
            double spread = 0.25 + 1.15 * st;
            Vec3 p = a.lerp(b, Mth.clamp(0.10 + st * 0.82, 0.0, 1.0))
                    .add(right.scale(Math.cos(ang) * spread))
                    .add(up.scale(Math.sin(ang) * spread));
            emitVfxBillboard(out, pose, p, camera, 0.09, 0.055, c.echo() ? COLOR_ECHO : COLOR_GOLD,
                    (float) ((1.0 - st) * 0.88), MAT_SPARK);
        }
    }

    private static void renderRadialFieldVfx(VertexConsumer out, Matrix4f pose, Vec3 eye, Camera camera,
                                             Pulse pulse, double t, double maxRadius, ParticleStatus particles) {
        BandCue c = pulse.cue;
        Vec3 base = c.from().subtract(eye).add(0, -0.58, 0);
        int tint = c.echo() ? COLOR_ECHO : COLOR_CHORD;

        // Layer 1: Expanding 6-point rock starburst shockwave + vibrating sine-wave harmonic ripple
        double ease = 1.0 - (1.0 - t) * (1.0 - t);
        double outerR = 0.45 + (maxRadius - 0.45) * ease;
        emitShapedWaveRing(out, pose, base.add(0, 0.10, 0), EAST, SOUTH, outerR, 0.34 * (1.0 - 0.2 * t),
                t * 0.95, t, WaveShape.STAR_6, tint, (float) ((1.0 - t) * 0.94));

        if (t > 0.12) {
            double t2 = (t - 0.12) / 0.88;
            double ease2 = 1.0 - (1.0 - t2) * (1.0 - t2);
            emitShapedWaveRing(out, pose, base.add(0, 0.30, 0), EAST, SOUTH,
                    0.35 + (maxRadius * 0.85) * ease2, 0.22 * (1.0 - 0.25 * t2),
                    -t2 * 1.4, t, WaveShape.SINE_WAVE, c.echo() ? COLOR_ECHO : COLOR_GOLD, (float) ((1.0 - t2) * 0.78));
        }

        // Layer 2: Fluid 32-segment oscillating EQ soundwave wall!
        double wallH = (1.02 - 0.36 * t) * Math.sin(Math.min(1.0, t * 2.8) * Math.PI * 0.5);
        float wallAlpha = (float) ((1.0 - t) * (1.0 - t * 0.25) * 0.88);
        if (wallH > 0.08 && wallAlpha > 0.02F) {
            emitShapedSoundWall(out, pose, base.add(0, 0.04, 0), outerR * 0.94, wallH,
                    t * 0.65, t, WaveShape.SINE_WAVE, tint, wallAlpha);
        }

        if (pulse.resonant && t < 0.92) {
            double rt = t / 0.92;
            double rEase = 1.0 - (1.0 - rt) * (1.0 - rt);
            emitShapedWaveRing(out, pose, base.add(0, 0.20, 0), EAST, SOUTH,
                    0.6 + maxRadius * 1.08 * rEase, 0.20, -t * 1.1, t, WaveShape.STAR_5, COLOR_RESONANCE, (float) ((1.0 - rt) * 0.72));
        }

        int sparks = particles == ParticleStatus.ALL ? 7 : particles == ParticleStatus.DECREASED ? 3 : 0;
        for (int i = 0; i < sparks; ++i) {
            double ang = (Math.PI * 2.0 * i / sparks) + hashUnit(pulse.seed + i * 23L) * 0.3;
            double rad = 0.4 + (maxRadius * (0.75 + 0.30 * hashUnit(pulse.seed + i * 41L))) * ease;
            double h = 0.25 + 0.85 * Math.sin(t * Math.PI) * (0.6 + 0.6 * hashUnit(pulse.seed + i * 67L));
            Vec3 p = base.add(Math.cos(ang) * rad, h, Math.sin(ang) * rad);
            emitVfxBillboard(out, pose, p, camera, 0.11, 0.065, c.echo() ? COLOR_ECHO : COLOR_GOLD,
                    (float) ((1.0 - t) * 0.90), MAT_SPARK);
        }
    }

    private static void renderDashVfx(VertexConsumer out, Matrix4f pose, Vec3 eye, Camera camera,
                                      Pulse pulse, double t, boolean isSelf1P, ParticleStatus particles) {
        BandCue c = pulse.cue;
        Vec3 a = c.from().subtract(eye);
        Vec3 b = c.to().subtract(eye);
        Vec3 diff = b.subtract(a);
        if (diff.lengthSqr() < 0.02) return;
        Vec3 axis = diff.normalize();
        Vec3 right = axis.cross(Math.abs(axis.y) > 0.96 ? EAST : UP).normalize();
        Vec3 up = right.cross(axis).normalize();
        int tint = c.value() > 0 ? 0x6EFFDC : COLOR_SWEEP;

        // Launch thrust: paired sweeping musical crescents (NO stiff polygon!)
        if (t < 0.78) {
            double rt = t / 0.78;
            double rEase = 1.0 - (1.0 - rt) * (1.0 - rt);
            Vec3 ringCenter = a.add(0, -0.42, 0);
            if (!isSelf1P || ringCenter.lengthSqr() > 0.65) {
                double rad = 0.34 + 1.02 * rEase;
                double w = 0.24 * (1.0 - 0.3 * rt);
                float alpha = (float) ((1.0 - rt) * 0.92);
                emitCrescentArc(out, pose, ringCenter, right, up, rad, w, rt * 1.4, 2.35, tint, alpha);
                emitCrescentArc(out, pose, ringCenter, right, up, rad, w, rt * 1.4 + Math.PI, 2.35, tint, alpha);
            }
        }

        // 3 dancing S-curve sonic wind ribbons
        int lanes = particles == ParticleStatus.MINIMAL ? 1 : 3;
        for (int j = 0; j < lanes; ++j) {
            int offset = lanes == 1 ? 0 : j - 1;
            Vec3[] pts = new Vec3[12];
            for (int i = 0; i < pts.length; ++i) {
                double k = Mth.clamp(t * 1.35 - 0.34 + i * 0.036, 0.02, 1.0);
                double arc = Math.sin(k * Math.PI);
                double wiggle = Math.sin(k * Math.PI * 3.0 - t * 9.0 + j * 1.5) * 0.14 * arc;
                pts[i] = a.lerp(b, k)
                        .add(right.scale(offset * 0.44 * arc + wiggle))
                        .add(0, -0.58 + j * 0.16 + Math.cos(k * Math.PI * 2.0) * 0.08, 0);
            }
            emitRibbon(out, pose, pts, 0.13, tint, (float) ((1.0 - t) * 0.88), MAT_RIBBON);
        }
    }

    private static void renderSonicBoltVfx(VertexConsumer out, Matrix4f pose, Vec3 eye, Camera camera,
                                           Pulse pulse, double t, boolean isSelf1P, ParticleStatus particles) {
        BandCue c = pulse.cue;
        boolean harmonic = c.kind() == HARMONIC;
        boolean bent = harmonic && c.value() > 0 && !c.echo();
        int tint = c.echo() ? COLOR_ECHO : (bent ? COLOR_GOLD : (harmonic ? COLOR_HARMONIC : COLOR_SWEEP));

        Vec3[] pts = buildMelodyCurve(c, pulse.seed, t, isSelf1P, eye);
        if (pts == null) return;
        float ribbonAlpha = (float) ((1.0 - t * 0.88) * 0.94);
        emitRibbon(out, pose, pts, harmonic ? 0.16 : 0.13, tint, ribbonAlpha, MAT_RIBBON);

        // Impact sonic boom: 4-point musical star (HARMONIC / NOTE) or twin crescents!
        if (t > 0.42) {
            Vec3 b = c.to().subtract(eye);
            double impT = (t - 0.42) / 0.58;
            double ease = 1.0 - (1.0 - impT) * (1.0 - impT);
            float impAlpha = (float) ((1.0 - impT) * 0.95);
            Vec3 camUp = new Vec3(camera.getUpVector());
            Vec3 camRight = new Vec3(camera.getLeftVector()).scale(-1.0);

            if (harmonic) {
                // Sharp spinning 4-point musical supernova star + crossing crescent slash!
                emitShapedWaveRing(out, pose, b, camRight, camUp,
                        0.20 + 0.72 * ease, 0.16 * (1.0 - 0.3 * impT), impT * 1.4, t,
                        WaveShape.STAR_4, tint, impAlpha);
                emitCrescentArc(out, pose, b, camRight, camUp, 0.26 + 0.78 * ease, 0.15,
                        -impT * 2.4 + 0.5, 2.3, bent ? COLOR_GOLD : tint, impAlpha * 0.85F);
            } else {
                // Playful 5-point musical starburst for Sweep / Looper notes!
                emitShapedWaveRing(out, pose, b, camRight, camUp,
                        0.18 + 0.56 * ease, 0.14 * (1.0 - 0.3 * impT), impT * 1.6, t,
                        WaveShape.STAR_5, tint, impAlpha);
            }
            if (pulse.resonant) {
                emitShapedWaveRing(out, pose, b, camRight, camUp,
                        0.26 + 0.78 * ease, 0.10, -impT * 1.1, t, WaveShape.SINE_WAVE, COLOR_RESONANCE, impAlpha * 0.65F);
            }
            if (impT < 0.50) {
                float starA = (float) (1.0 - impT / 0.50);
                double starS = (harmonic ? 0.28 : 0.22) + 0.14 * impT;
                emitVfxBillboard(out, pose, b, camera, starS, starS, tint, starA, MAT_BURST_STAR);
            }
        }
    }

    private static void renderAccentVfx(VertexConsumer out, Matrix4f pose, Vec3 eye, Camera camera,
                                        Vec3 worldCenter, Vec3 dir, double t, boolean isSelf1P, ParticleStatus particles) {
        Vec3 center = worldCenter.subtract(eye);
        Vec3 right = dir.cross(Math.abs(dir.y) > 0.96 ? EAST : UP).normalize();
        Vec3 up = right.cross(dir).normalize();
        double ease = 1.0 - (1.0 - t) * (1.0 - t);
        double scale = isSelf1P ? 0.58 : 0.92;
        double radius = (0.18 + 0.60 * ease) * scale;
        float alpha = (float) ((1.0 - t) * (isSelf1P ? 0.72 : 0.94));

        // Crisp spinning 4-point golden rockstar supernova!
        emitShapedWaveRing(out, pose, center, right, up, radius, 0.13 * scale * (1.0 - 0.3 * t),
                t * 1.6, t, WaveShape.STAR_4, COLOR_GOLD, alpha);
    }

    private static void renderBendVfx(VertexConsumer out, Matrix4f pose, Vec3 eye, Camera camera,
                                      Vec3 worldCenter, Vec3 dir, double t, boolean isSelf1P, ParticleStatus particles) {
        Vec3 center = worldCenter.subtract(eye);
        Vec3 right = dir.cross(Math.abs(dir.y) > 0.96 ? EAST : UP).normalize();
        Vec3 up = right.cross(dir).normalize();
        double scale = isSelf1P ? 0.68 : 1.0;
        double ease = 1.0 - (1.0 - t) * (1.0 - t);

        // Live vibrating bent guitar-string sine wave!
        Vec3[] pts = new Vec3[13];
        for (int i = 0; i < pts.length; ++i) {
            double f = i / (double) (pts.length - 1);
            double x = (f - 0.5) * (1.20 + 0.48 * ease) * scale;
            double env = Math.sin(f * Math.PI);
            double pluck = Math.sin(f * Math.PI * 4.0 - t * 28.0) * 0.08 * (1.0 - t) * env;
            double bend = env * (0.30 + 0.18 * ease) * scale + pluck;
            pts[i] = center.add(right.scale(x)).add(up.scale(bend)).add(dir.scale(0.14 * ease));
        }
        float alpha = (float) ((1.0 - t) * (isSelf1P ? 0.80 : 0.94));
        emitRibbon(out, pose, pts, 0.10 * scale, COLOR_GOLD, alpha, MAT_RIBBON);
    }

    private static void renderPlayerCueVfx(VertexConsumer out, Matrix4f pose, Vec3 eye, Camera camera,
                                           Vec3 feetWorld, Pulse pulse, double t,
                                           boolean isSelf1P, ParticleStatus particles) {
        BandCue c = pulse.cue;
        double ease = 1.0 - (1.0 - t) * (1.0 - t);
        Vec3 base = feetWorld.subtract(eye);
        float alpha = (float) ((1.0 - t) * (isSelf1P ? 0.78 : 0.94));

        switch (c.kind()) {
            case RIFF -> {
                // Scalloped 6-petal harp-wave flower blooming underfoot!
                double yOff = isSelf1P ? 0.20 : 0.50;
                emitShapedWaveRing(out, pose, base.add(0, yOff, 0), EAST, SOUTH,
                        0.55 + 1.08 * ease, 0.18 * (1.0 - 0.3 * t), t * 1.1, t,
                        WaveShape.PETAL_6, COLOR_SWEEP, alpha);
                if (!isSelf1P) {
                    emitShapedWaveRing(out, pose, base.add(0, yOff + 0.45, 0), EAST, SOUTH,
                            0.42 + 0.85 * ease, 0.12, -t * 1.4, t, WaveShape.SINE_WAVE, COLOR_RESONANCE, alpha * 0.68F);
                }
            }
            case RECOVER -> {
                // Twin spiraling inward musical ribbons curling gracefully up around the player!
                int tint = c.echo() ? COLOR_ECHO : COLOR_SWEEP;
                double yOff = isSelf1P ? 0.18 : 0.35;
                for (int strand = 0; strand < 2; ++strand) {
                    Vec3[] pts = new Vec3[10];
                    double baseAng = strand * Math.PI + t * 4.5;
                    for (int i = 0; i < pts.length; ++i) {
                        double f = i / (double) (pts.length - 1);
                        double ang = baseAng + f * 2.4;
                        double r = Math.max(0.35, (1.35 - 0.78 * ease) * (1.05 - 0.2 * f));
                        pts[i] = base.add(Math.cos(ang) * r, yOff + f * 0.75 + t * 0.35, Math.sin(ang) * r);
                    }
                    emitRibbon(out, pose, pts, 0.11, tint, alpha * 0.90F, MAT_RIBBON);
                }
            }
            case SNAP -> {
                // Jagged sawtooth broken-chord shockwave!
                double yOff = isSelf1P ? 0.35 : 0.82;
                emitShapedWaveRing(out, pose, base.add(0, yOff, 0), EAST, SOUTH,
                        0.45 + 1.55 * ease, 0.24 * (1.0 - 0.25 * t), t * 2.4, t,
                        WaveShape.JAGGED_SNAP, COLOR_SNAP, alpha);
                int sparks = particles == ParticleStatus.ALL ? 5 : 2;
                for (int i = 0; i < sparks; ++i) {
                    double ang = (Math.PI * 2.0 * i / sparks) + hashUnit(pulse.seed + i * 13L) * 0.4;
                    double rad = 0.40 + 1.65 * ease;
                    Vec3 p = base.add(Math.cos(ang) * rad, yOff + 0.25 * Math.sin(t * Math.PI), Math.sin(ang) * rad);
                    emitVfxBillboard(out, pose, p, camera, 0.10, 0.06, COLOR_SNAP, alpha, MAT_SPARK);
                }
            }
            case RESOLVE -> {
                // Radiant 6-point golden-mint musical star-bloom!
                int tint = c.value() > 0 ? COLOR_GOLD : COLOR_SWEEP;
                double yOff = isSelf1P ? 0.22 : 0.52;
                emitShapedWaveRing(out, pose, base.add(0, yOff + 0.30 * t, 0), EAST, SOUTH,
                        0.45 + 1.25 * ease, 0.18 * (1.0 - 0.3 * t), t * 1.1, t,
                        WaveShape.STAR_6, tint, alpha);
            }
            case READY -> {
                // Twin sweeping mint crescents opening gracefully at foot level!
                double rad = 0.45 + 0.92 * ease;
                emitCrescentArc(out, pose, base.add(0, 0.14, 0), EAST, SOUTH, rad, 0.16, t * 1.8, 2.2, COLOR_SWEEP, alpha * 0.88F);
                emitCrescentArc(out, pose, base.add(0, 0.14, 0), EAST, SOUTH, rad, 0.16, t * 1.8 + Math.PI, 2.2, COLOR_SWEEP, alpha * 0.88F);
            }
            default -> {}
        }
    }

    // =========================================================================
    // PASS 2: DANCING PIXEL NOTES, STARBURSTS, EQ PULSES & SCULPTED SIGILS
    // =========================================================================

    private static void renderNotesPass(VertexConsumer out, Matrix4f pose, Level level, Vec3 eye,
                                        Camera camera, VisiblePulse vp, float partial, ParticleStatus particles) {
        Pulse pulse = vp.pulse;
        BandCue c = pulse.cue;
        double t = vp.t;
        boolean self1P = vp.self1P;
        boolean reduced = particles != ParticleStatus.ALL;

        switch (c.kind()) {
            case CHORD -> {
                Vec3 diff = c.to().subtract(c.from());
                double len = diff.length();
                if (len < 0.08) return;
                Vec3 axis = diff.scale(1.0 / len);
                Vec3 start = self1P ? c.from().add(axis.scale(Math.min(1.05, len * 0.28))).add(0, -0.10, 0) : c.from();
                Vec3 a = start.subtract(eye);
                Vec3 b = c.to().subtract(eye);
                Vec3 right = axis.cross(Math.abs(axis.y) > 0.96 ? EAST : UP).normalize();
                Vec3 up = right.cross(axis).normalize();
                int tint = c.echo() ? COLOR_ECHO : COLOR_CHORD;

                // Spinning 5-point starburst medallion flying along the chord front!
                if (t < 0.84) {
                    double st = t / 0.84;
                    double ease = 1.0 - (1.0 - st) * (1.0 - st);
                    Vec3 lead = a.lerp(b, 0.18 + ease * 0.72);
                    double ns = nearClamp(lead, self1P);
                    emitPlaneSigil(out, pose, lead, right, up, (0.35 + 0.90 * Math.sqrt(ease)) * ns,
                            st * 2.0, SIGIL_STAR5_U, SIGIL_STAR5_V,
                            c.echo() ? COLOR_ECHO : COLOR_GOLD, (float) ((1.0 - st) * 0.82));
                }

                // Lively dancing & rocking musical notes + star glyphs spiraling along the chord
                int count = particles == ParticleStatus.ALL ? 4 : particles == ParticleStatus.DECREASED ? 2 : 1;
                for (int i = 0; i < count; ++i) {
                    double localT = Mth.clamp((t - i * 0.07) / 0.88, 0.0, 1.0);
                    if (localT <= 0.0 || localT >= 1.0) continue;
                    double ang = (Math.PI * 2.0 * i / count) + hashUnit(pulse.seed + i * 29L) * 0.9 + localT * 1.8;
                    double spread = 0.36 + 0.95 * localT;
                    double travel = 0.16 + 0.78 * (1.0 - (1.0 - localT) * (1.0 - localT));
                    Vec3 pos = a.lerp(b, travel)
                            .add(right.scale(Math.cos(ang) * spread))
                            .add(up.scale(Math.sin(ang) * spread + 0.34 * localT));
                    int row = (i == 3) ? 16 : 0;
                    int tile = (i == 3) ? TILE_STAR5_SOLID : pickNoteTile(pulse.seed + i * 17L, i == 0 ? TILE_BEAMED : TILE_EIGHTH, TILE_SHARP);
                    float roll = (float) (Math.sin(localT * 10.0 + i * 1.7) * 0.26);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.24, localT) * nearClamp(pos, self1P),
                            roll, tile * 16, row, 16, 16,
                            (i % 2 == 0) ? tint : (c.echo() ? COLOR_ECHO : COLOR_GOLD), noteFade(localT) * 0.95F);
                }

                if (pulse.resonant && t < 0.90) {
                    double ft = t / 0.90;
                    Vec3 pos = a.lerp(b, 0.35 + 0.45 * ft).add(up.scale(0.45 + 0.40 * ft)).add(right.scale(0.35));
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.24, ft) * nearClamp(pos, self1P),
                            (float) Math.sin(ft * 9.0) * 0.18F, TILE_FORK * 16, 0, 16, 16, COLOR_RESONANCE, noteFade(ft) * 0.88F);
                }
            }
            case FIELD -> {
                Vec3 base = c.from().subtract(eye).add(0, -0.58, 0);
                int tint = c.echo() ? COLOR_ECHO : COLOR_CHORD;

                // Dual counter-rotating musical starburst sigils (6-point outer + 5-point inner)!
                double pop = t < 0.24 ? Mth.lerp(t / 0.24, 0.52, 1.08)
                        : t < 0.40 ? Mth.lerp((t - 0.24) / 0.16, 1.08, 1.0)
                        : 1.0 + (t - 0.40) * 0.08;
                double sigilR = vp.fieldRadius * 0.92 * pop;
                float sigilAlpha = (float) (Math.min(1.0, t * 5.0) * (1.0 - t) * (1.0 - t * 0.2) * 0.92);

                emitPlaneSigil(out, pose, base.add(0, 0.04, 0), EAST, SOUTH, sigilR,
                        t * 1.0, SIGIL_STAR6_U, SIGIL_STAR6_V, tint, sigilAlpha);
                emitPlaneSigil(out, pose, base.add(0, 0.06, 0), EAST, SOUTH, sigilR * 0.72,
                        -t * 1.45, SIGIL_STAR5_U, SIGIL_STAR5_V, c.echo() ? COLOR_ECHO : COLOR_GOLD, sigilAlpha * 0.90F);
                if (c.echo()) {
                    emitPlaneSigil(out, pose, base.add(0, 0.08, 0), EAST, SOUTH, sigilR * 0.52,
                            t * 2.0, SIGIL_LOOPER_U, SIGIL_LOOPER_V, COLOR_ECHO, sigilAlpha * 0.85F);
                }

                // 7 lively bouncing & gently rocking notes + stars bursting around the field!
                int count = particles == ParticleStatus.ALL ? 7 : particles == ParticleStatus.DECREASED ? 4 : 2;
                double ease = 1.0 - (1.0 - t) * (1.0 - t);
                for (int i = 0; i < count; ++i) {
                    double ang = (Math.PI * 2.0 * i / count) + hashUnit(pulse.seed + i * 31L) * 0.42;
                    double rad = 0.55 + (vp.fieldRadius * (0.62 + 0.34 * hashUnit(pulse.seed + i * 47L))) * ease;
                    double sway = Math.sin(t * Math.PI * 2.5 + i) * 0.16;
                    double lift = 0.30 + (1.10 + 0.55 * hashUnit(pulse.seed + i * 61L)) * t + Math.sin(t * Math.PI) * 0.22;
                    Vec3 pos = base.add(Math.cos(ang) * rad + sway, lift, Math.sin(ang) * rad);
                    int row = 0;
                    int tile;
                    int noteColor = (i % 2 == 0) ? tint : (c.echo() ? COLOR_ECHO : COLOR_GOLD);
                    if (i == 0 && pulse.resonant) {
                        tile = TILE_FORK;
                        noteColor = COLOR_RESONANCE;
                    } else if (i == 1) {
                        tile = TILE_STAR5_SOLID;
                        row = 16;
                    } else if (i == 2) {
                        tile = TILE_PICK;
                    } else {
                        tile = switch (i % 4) {
                            case 0 -> TILE_BEAMED;
                            case 1 -> TILE_SHARP;
                            case 2 -> TILE_SIXTEENTH;
                            default -> TILE_EIGHTH;
                        };
                    }
                    float roll = (row == 16) ? (float) (t * 4.5 + i) : (float) (Math.sin(t * 11.0 + i * 2.1) * 0.28);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.28, t), roll,
                            tile * 16, row, 16, 16, noteColor, noteFade(t) * 0.95F);
                }
            }
            case NOTE -> {
                Vec3[] pts = buildMelodyCurve(c, pulse.seed, t, self1P, eye);
                if (pts == null) return;
                int tint = c.echo() ? COLOR_ECHO : COLOR_SWEEP;

                // Gently rocking hero pixel musical note leading the dancing melody trail!
                if (t < 0.72) {
                    Vec3 head = pts[pts.length - 1];
                    int leadTile = (Math.floorMod(c.value(), 2) == 0) ? TILE_BEAMED : TILE_EIGHTH;
                    float headA = (float) (Math.min(1.0, t * 7.0) * (1.0 - Math.max(0.0, (t - 0.50) / 0.22)));
                    float roll = (float) (Math.sin(t * 14.0 + c.value()) * 0.25);
                    emitRolledBillboard(out, pose, head, camera, 0.28 * nearClamp(head, self1P), roll,
                            leadTile * 16, 0, 16, 16, tint, headA);
                }

                // Arrival: Spinning 4-point star (Sweep) or Vinyl Loop Swirl (Looper Echo) + bouncing mini notes!
                if (t > 0.42) {
                    Vec3 target = c.to().subtract(eye);
                    double impT = (t - 0.42) / 0.58;
                    Vec3 camR = new Vec3(camera.getLeftVector()).scale(-1.0);
                    Vec3 camU = new Vec3(camera.getUpVector());
                    if (c.echo()) {
                        emitPlaneSigil(out, pose, target, camR, camU, 0.35 + 0.55 * impT, impT * 2.6,
                                SIGIL_LOOPER_U, SIGIL_LOOPER_V, COLOR_ECHO, (float) ((1.0 - impT) * 0.90));
                    } else {
                        emitPlaneSigil(out, pose, target, camR, camU, 0.28 + 0.52 * impT, impT * 2.2,
                                SIGIL_STAR4_U, SIGIL_STAR4_V, tint, (float) ((1.0 - impT) * 0.88));
                    }
                    int pops = particles == ParticleStatus.ALL ? 2 : 1;
                    for (int i = 0; i < pops; ++i) {
                        double side = (i == 0 ? 1.0 : -1.0) * (0.20 + 0.44 * impT);
                        Vec3 p = target.add(camR.scale(side)).add(0, 0.16 + 0.56 * impT, 0);
                        int row = (i == 1) ? 16 : 0;
                        int tile = (i == 1) ? TILE_STAR4_RING : TILE_EIGHTH;
                        float roll = (float) (Math.sin(impT * 12.0 + i * 2.0) * 0.30);
                        emitRolledBillboard(out, pose, p, camera, notePopSize(0.22, impT), roll,
                                tile * 16, row, 16, 16, tint, noteFade(impT) * 0.92F);
                    }
                }
            }
            case HARMONIC -> {
                Vec3[] pts = buildMelodyCurve(c, pulse.seed, t, self1P, eye);
                if (pts == null) return;
                boolean bent = c.value() > 0 && !c.echo();
                int tint = c.echo() ? COLOR_ECHO : (bent ? COLOR_GOLD : COLOR_HARMONIC);

                if (t < 0.68) {
                    Vec3 head = pts[pts.length - 1];
                    int leadTile = bent ? TILE_SHARP : TILE_SIXTEENTH;
                    float roll = (float) (Math.sin(t * 15.0) * 0.24);
                    emitRolledBillboard(out, pose, head, camera, 0.29 * nearClamp(head, self1P), roll,
                            leadTile * 16, 0, 16, 16, tint, (float) (1.0 - t * 0.8));
                }

                if (t > 0.40) {
                    Vec3 target = c.to().subtract(eye);
                    double impT = (t - 0.40) / 0.60;
                    Vec3 camR = new Vec3(camera.getLeftVector()).scale(-1.0);
                    Vec3 camU = new Vec3(camera.getUpVector());

                    // Spinning supernova 4-pt star (bent) or oscillating sine-wave medallion (normal)
                    int su = c.echo() ? SIGIL_LOOPER_U : (bent ? SIGIL_STAR4_U : SIGIL_WAVE_U);
                    int sv = c.echo() ? SIGIL_LOOPER_V : (bent ? SIGIL_STAR4_V : SIGIL_WAVE_V);
                    emitPlaneSigil(out, pose, target, camR, camU, 0.38 + 0.58 * impT,
                            (bent ? 2.4 : -2.0) * impT, su, sv, tint, (float) ((1.0 - impT) * 0.90));

                    int eqFrame = ((int) (impT * 6.0)) % 3;
                    emitRolledBillboard(out, pose, target, camera, 0.34 + 0.14 * impT, 0.0F,
                            (TILE_EQ_BASE + eqFrame) * 16, 16, 16, 16, tint, (float) ((1.0 - impT) * 0.86));

                    if (!reduced) {
                        float roll = (float) (Math.sin(impT * 12.0) * 0.28);
                        emitRolledBillboard(out, pose, target.add(camR.scale(0.36 * (0.5 + impT))).add(0, 0.25 + 0.58 * impT, 0),
                                camera, notePopSize(0.24, impT), roll,
                                (bent ? TILE_STAR5_SOLID : TILE_CLEF) * 16, bent ? 16 : 0, 16, 16, tint, noteFade(impT));
                        if (pulse.resonant) {
                            emitRolledBillboard(out, pose, target.subtract(camR.scale(0.36 * (0.5 + impT))).add(0, 0.30 + 0.60 * impT, 0),
                                    camera, notePopSize(0.23, impT), -roll,
                                    TILE_FORK * 16, 0, 16, 16, COLOR_RESONANCE, noteFade(impT) * 0.88F);
                        }
                    }
                }
            }
            case DASH -> {
                Vec3 a = c.from().subtract(eye);
                Vec3 b = c.to().subtract(eye);
                Vec3 diff = b.subtract(a);
                if (diff.lengthSqr() < 0.02) return;
                Vec3 axis = diff.normalize();
                Vec3 right = axis.cross(Math.abs(axis.y) > 0.96 ? EAST : UP).normalize();
                Vec3 up = right.cross(axis).normalize();
                int tint = c.value() > 0 ? 0x6EFFDC : COLOR_SWEEP;

                // Dual sweeping crescents sigil at launch point
                if (t < 0.72 && (!self1P || a.lengthSqr() > 0.7)) {
                    double ct = t / 0.72;
                    emitPlaneSigil(out, pose, a.add(0, -0.40, 0), right, up, 0.45 + 0.85 * ct, ct * 2.2,
                            SIGIL_CRES_U, SIGIL_CRES_V, tint, (float) ((1.0 - ct) * 0.82));
                }

                // Dancing trailing notes & trill wave
                int notes = particles == ParticleStatus.ALL ? 4 : particles == ParticleStatus.DECREASED ? 2 : 1;
                for (int i = 0; i < notes; ++i) {
                    double k = Mth.clamp(t * 1.15 - 0.10 + i * 0.16, 0.05, 0.95);
                    double side = (i % 2 == 0 ? 1.0 : -1.0) * (0.35 + 0.34 * t);
                    Vec3 pos = a.lerp(b, k).add(right.scale(side)).add(0, -0.35 + 0.58 * t + Math.sin(t * 10.0 + i) * 0.08, 0);
                    int row = (i == 3) ? 16 : 0;
                    int tile = (i == 3) ? TILE_TRILL : (i % 2 == 0 ? TILE_BEAMED : TILE_EIGHTH);
                    float roll = (float) (Math.sin(t * 11.0 + i * 1.8) * 0.28);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.23, t) * nearClamp(pos, self1P), roll,
                            tile * 16, row, 16, 16, tint, noteFade(t) * 0.92F);
                }
            }
            case ACCENT -> {
                Vec3 anchor = resolveOwnerEye(level, c.owner(), c.from(), partial);
                Vec3 dir = resolveOwnerLook(level, c.owner(), pulse.lookDir, partial);
                Vec3 right = dir.cross(Math.abs(dir.y) > 0.96 ? EAST : UP).normalize();
                Vec3 up = right.cross(dir).normalize();
                Vec3 center = anchor.add(dir.scale(self1P ? 1.50 : 1.10)).add(0, self1P ? -0.18 : -0.05, 0).subtract(eye);
                double spread = (self1P ? 0.44 : 0.34) + 0.44 * t;
                double size = notePopSize(self1P ? 0.16 : 0.24, t);
                float alpha = noteFade(t) * (self1P ? 0.80F : 0.94F);

                // Snappy 4-point golden accent star right on the wave front (subtle in 1P)
                emitPlaneSigil(out, pose, center, right, up, (self1P ? 0.32 : 0.56) * (0.65 + 0.65 * t),
                        t * 2.2, SIGIL_STAR4_U, SIGIL_STAR4_V, COLOR_GOLD, alpha * (self1P ? 0.65F : 0.90F));

                float roll = (float) (Math.sin(t * 12.0) * 0.28);
                emitRolledBillboard(out, pose, center.add(right.scale(spread)).add(0, 0.24 * t, 0), camera,
                        size, roll, TILE_SHARP * 16, 0, 16, 16, COLOR_GOLD, alpha);
                emitRolledBillboard(out, pose, center.subtract(right.scale(spread)).add(0, 0.30 * t, 0), camera,
                        size, -roll, TILE_BEAMED * 16, 0, 16, 16, COLOR_GOLD, alpha);
            }
            case BEND -> {
                Vec3 anchor = resolveOwnerEye(level, c.owner(), c.from(), partial);
                Vec3 dir = resolveOwnerLook(level, c.owner(), pulse.lookDir, partial);
                Vec3 right = dir.cross(Math.abs(dir.y) > 0.96 ? EAST : UP).normalize();
                Vec3 up = right.cross(dir).normalize();
                Vec3 center = anchor.add(dir.scale(self1P ? 1.55 : 1.15)).add(0, self1P ? -0.34 : -0.18, 0).subtract(eye);
                double sweepX = (t - 0.5) * (self1P ? 0.92 : 1.24);
                double lift = Math.sin(t * Math.PI) * 0.38;
                Vec3 pos = center.add(right.scale(sweepX)).add(up.scale(lift));
                emitRolledBillboard(out, pose, pos, camera, notePopSize(self1P ? 0.17 : 0.25, t),
                        (float) ((t - 0.5) * 0.65), TILE_SHARP * 16, 0, 16, 16, COLOR_GOLD, noteFade(t) * (self1P ? 0.84F : 0.95F));
                if (!reduced) {
                    emitRolledBillboard(out, pose, center.add(up.scale(0.18 + 0.22 * t)), camera,
                            notePopSize(self1P ? 0.16 : 0.24, t), (float) (t * 0.5),
                            TILE_CRESCENT * 16, 16, 16, 16, COLOR_CHORD, noteFade(t) * 0.74F);
                }
            }
            case SHOT -> {
                if (particles == ParticleStatus.MINIMAL) return;
                Vec3 anchor = resolveOwnerEye(level, c.owner(), c.from(), partial);
                Vec3 dir = resolveOwnerLook(level, c.owner(), pulse.lookDir, partial);
                Vec3 right = dir.cross(Math.abs(dir.y) > 0.96 ? EAST : UP).normalize();
                double sideSign = (hashUnit(pulse.seed) > 0.25) ? 1.0 : -1.0;
                Vec3 pos = anchor.add(dir.scale(self1P ? 1.45 : 1.05))
                        .add(right.scale(sideSign * (self1P ? 0.44 : 0.30) + sideSign * 0.24 * t))
                        .add(0, (self1P ? -0.26 : -0.08) + 0.36 * t, 0)
                        .subtract(eye);
                int tint = c.value() >= 4 ? COLOR_GOLD : COLOR_SWEEP;
                boolean star = c.value() >= 4 && (pulse.seed & 3L) == 0L;
                int row = star ? 16 : 0;
                int tile = star ? TILE_STAR5_SOLID : ((c.value() >= 3 && (pulse.seed & 1L) == 0L) ? TILE_BEAMED : TILE_EIGHTH);
                float roll = (float) (Math.sin(t * 11.0 + pulse.seed) * 0.30);
                emitRolledBillboard(out, pose, pos, camera, notePopSize(self1P ? 0.13 : 0.20, t), roll,
                        tile * 16, row, 16, 16, tint, noteFade(t) * (self1P ? 0.76F : 0.90F));
            }
            case RIFF -> {
                Vec3 base = resolveOwnerFeet(level, c.owner(), c.from(), partial).subtract(eye);
                double pop = t < 0.28 ? Mth.lerp(t / 0.28, 0.55, 1.08) : 1.0;
                emitPlaneSigil(out, pose, base.add(0, 0.04, 0), EAST, SOUTH, 1.48 * pop, t * 1.2,
                        SIGIL_PETAL_U, SIGIL_PETAL_V, COLOR_SWEEP, (float) ((1.0 - t) * 0.90));
                int notes = reduced ? 2 : 3;
                for (int i = 0; i < notes; ++i) {
                    double ang = (Math.PI * 2.0 * i / notes) + t * 2.0;
                    Vec3 pos = base.add(Math.cos(ang) * (0.85 + 0.35 * t), (self1P ? 0.25 : 0.55) + 0.88 * t, Math.sin(ang) * (0.85 + 0.35 * t));
                    int tile = i == 0 ? TILE_CLEF : (i == 1 ? TILE_EIGHTH : TILE_SIXTEENTH);
                    float roll = (float) (Math.sin(t * 10.0 + i * 2.0) * 0.26);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.22, t) * nearClamp(pos, self1P), roll,
                            tile * 16, 0, 16, 16, COLOR_SWEEP, noteFade(t) * 0.90F);
                }
            }
            case RECOVER -> {
                Vec3 base = resolveOwnerFeet(level, c.owner(), c.from(), partial).subtract(eye);
                int tint = c.echo() ? COLOR_ECHO : COLOR_SWEEP;
                double r = Math.max(0.45, 1.35 - 0.80 * t);
                emitPlaneSigil(out, pose, base.add(0, 0.04, 0), EAST, SOUTH, r, -t * 2.0,
                        c.echo() ? SIGIL_LOOPER_U : SIGIL_PETAL_U,
                        c.echo() ? SIGIL_LOOPER_V : SIGIL_PETAL_V, tint, (float) ((1.0 - t) * 0.84));
                int notes = reduced ? 1 : 2;
                for (int i = 0; i < notes; ++i) {
                    double ang = (Math.PI * i) + pulse.seed * 0.01 + t * 2.4;
                    Vec3 pos = base.add(Math.cos(ang) * r, (self1P ? 0.25 : 0.50) + 0.80 * t, Math.sin(ang) * r);
                    float roll = (float) (Math.sin(t * 12.0 + i) * 0.26);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.20, t) * nearClamp(pos, self1P), roll,
                            (i == 0 ? TILE_EIGHTH : TILE_BEAMED) * 16, 0, 16, 16, tint, noteFade(t) * 0.90F);
                }
            }
            case SNAP -> {
                Vec3 base = resolveOwnerFeet(level, c.owner(), c.from(), partial).subtract(eye);
                double ease = 1.0 - (1.0 - t) * (1.0 - t);
                emitPlaneSigil(out, pose, base.add(0, 0.06, 0), EAST, SOUTH, 0.70 + 1.25 * ease, t * 2.5,
                        SIGIL_SNAP_U, SIGIL_SNAP_V, COLOR_SNAP, (float) ((1.0 - t) * 0.86));
                int shards = particles == ParticleStatus.ALL ? 4 : 2;
                for (int i = 0; i < shards; ++i) {
                    double ang = (Math.PI * 2.0 * i / shards) + hashUnit(pulse.seed + i * 19L) * 0.5;
                    double rad = 0.55 + 1.38 * ease;
                    double y = (self1P ? 0.45 : 0.95) + 0.32 * Math.sin(t * Math.PI) - 0.48 * t * t;
                    Vec3 pos = base.add(Math.cos(ang) * rad, y, Math.sin(ang) * rad);
                    // Tumbling cracked note shards!
                    float tumble = (float) ((i % 2 == 0 ? 1.0 : -1.0) * t * 7.5 + i);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.24, t) * nearClamp(pos, self1P), tumble,
                            TILE_SNAPPED * 16, 0, 16, 16, COLOR_SNAP, noteFade(t) * 0.95F);
                }
            }
            case RESOLVE -> {
                Vec3 base = resolveOwnerFeet(level, c.owner(), c.from(), partial).subtract(eye);
                int tint = c.value() > 0 ? COLOR_GOLD : COLOR_SWEEP;
                emitPlaneSigil(out, pose, base.add(0, 0.04, 0), EAST, SOUTH, 0.75 + 1.10 * t, t * 1.4,
                        c.value() > 0 ? SIGIL_STAR6_U : SIGIL_PETAL_U,
                        c.value() > 0 ? SIGIL_STAR6_V : SIGIL_PETAL_V, tint, (float) ((1.0 - t) * 0.88));
                int notes = reduced ? 2 : 4;
                for (int i = 0; i < notes; ++i) {
                    double ang = (Math.PI * 2.0 * i / notes) + t * 1.6;
                    double rad = 0.65 + 0.68 * t;
                    Vec3 pos = base.add(Math.cos(ang) * rad, (self1P ? 0.30 : 0.55) + 1.08 * t, Math.sin(ang) * rad);
                    int row = (i == 3) ? 16 : 0;
                    int tile = (i == 0 && pulse.resonant) ? TILE_FORK : (i == 3 ? TILE_STAR5_SOLID : (i % 2 == 0 ? TILE_BEAMED : TILE_CLEF));
                    int col = (tile == TILE_FORK && row == 0) ? COLOR_RESONANCE : tint;
                    float roll = (row == 16) ? (float) (t * 4.0) : (float) (Math.sin(t * 10.0 + i) * 0.25);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.23, t) * nearClamp(pos, self1P), roll,
                            tile * 16, row, 16, 16, col, noteFade(t) * 0.92F);
                }
            }
            case READY -> {
                Vec3 base = resolveOwnerFeet(level, c.owner(), c.from(), partial).subtract(eye);
                emitPlaneSigil(out, pose, base.add(0, 0.04, 0), EAST, SOUTH, 0.65 + 0.85 * t, t * 2.0,
                        SIGIL_CRES_U, SIGIL_CRES_V, COLOR_SWEEP, (float) ((1.0 - t) * 0.82));
                int notes = reduced ? 1 : 2;
                for (int i = 0; i < notes; ++i) {
                    double ang = (Math.PI * i) + 0.7 + t * 1.8;
                    double rad = 0.78 + 0.34 * t;
                    Vec3 pos = base.add(Math.cos(ang) * rad, 0.25 + 0.88 * t, Math.sin(ang) * rad);
                    int tile = i == 0 ? TILE_EIGHTH : TILE_PICK;
                    float roll = (float) (Math.sin(t * 11.0 + i * 2.0) * 0.26);
                    emitRolledBillboard(out, pose, pos, camera, notePopSize(0.21, t) * nearClamp(pos, self1P), roll,
                            tile * 16, 0, 16, 16, COLOR_SWEEP, noteFade(t) * 0.88F);
                }
            }
            default -> {}
        }
    }

    // =========================================================================
    // MUSICAL CONTOUR & CURVE HELPERS
    // =========================================================================

    /** Radial modulation r(theta) that transforms rings/walls into lively stars, waves, petals, or jagged snaps. */
    private static double shapeScale(WaveShape shape, double angle, double t) {
        return switch (shape) {
            case STAR_4 -> 0.76 + 0.42 * Math.pow(Math.abs(Math.cos(angle * 2.0)), 2.6);
            case STAR_5 -> 0.80 + 0.34 * Math.pow(0.5 + 0.5 * Math.cos(angle * 5.0), 1.55);
            case STAR_6 -> 0.84 + 0.28 * Math.pow(0.5 + 0.5 * Math.cos(angle * 6.0), 1.6);
            case SINE_WAVE -> 1.0 + 0.13 * Math.sin(angle * 6.0 - t * 11.0) + 0.05 * Math.cos(angle * 3.0 + t * 7.0);
            case PETAL_6 -> 0.90 + 0.16 * Math.abs(Math.sin(angle * 3.0));
            case JAGGED_SNAP -> {
                double saw = (((angle / (Math.PI * 2.0)) * 7.0) % 1.0 + 1.0) % 1.0;
                yield 0.82 + 0.32 * (1.0 - Math.abs(saw * 2.0 - 1.0));
            }
        };
    }

    /** Expressive S-curve melody trajectory for seeking notes & harmonic strikes. */
    private static Vec3[] buildMelodyCurve(BandCue c, long seed, double t, boolean isSelf1P, Vec3 eye) {
        boolean harmonic = c.kind() == HARMONIC;
        boolean bent = harmonic && c.value() > 0 && !c.echo();
        Vec3 startWorld = c.from();
        Vec3 endWorld = c.to();
        Vec3 diff = endWorld.subtract(startWorld);
        if (diff.lengthSqr() < 0.02) return null;
        Vec3 axis = diff.normalize();
        Vec3 right = axis.cross(Math.abs(axis.y) > 0.96 ? EAST : UP).normalize();
        if (isSelf1P) {
            startWorld = startWorld.add(axis.scale(0.55)).add(right.scale(0.22)).add(0, -0.22, 0);
        }
        Vec3 a = startWorld.subtract(eye);
        Vec3 b = endWorld.subtract(eye);
        double bendSide = harmonic
                ? (bent ? 0.56 : -0.44) * (hashUnit(seed) > 0.5 ? 1.0 : -1.0)
                : (c.value() - 1) * 0.86;
        double lift = harmonic ? 0.58 : 0.72;

        int samples = 13;
        Vec3[] pts = new Vec3[samples];
        double headK = Mth.clamp(t * 1.48, 0.08, 1.0);
        double tailK = Mth.clamp(headK - 0.46, 0.0, headK - 0.04);
        for (int i = 0; i < samples; ++i) {
            double f = i / (double) (samples - 1);
            double k = Mth.lerp(f, tailK, headK);
            double arc = Math.sin(k * Math.PI);
            // Playful musical treble wiggle along the trajectory
            double dance = Math.sin(k * Math.PI * 3.0 - t * 8.0) * (harmonic ? 0.12 : 0.16) * arc;
            pts[i] = a.lerp(b, k)
                    .add(right.scale(bendSide * arc + dance))
                    .add(0, lift * arc + Math.cos(k * Math.PI * 2.0) * 0.08 * arc, 0);
        }
        return pts;
    }

    private static double notePopSize(double baseHalf, double t) {
        double pop = t < 0.16 ? Mth.lerp(t / 0.16, 0.42, 1.18)
                : t < 0.30 ? Mth.lerp((t - 0.16) / 0.14, 1.18, 1.0)
                : Mth.lerp((t - 0.30) / 0.70, 1.0, 0.72);
        return baseHalf * pop;
    }

    private static float noteFade(double t) {
        double in = Math.min(1.0, t * 7.5);
        double out = t > 0.62 ? 1.0 - (t - 0.62) / 0.38 : 1.0;
        return (float) Mth.clamp(in * out, 0.0, 1.0);
    }

    private static double nearClamp(Vec3 relPos, boolean self1P) {
        if (!self1P) return 1.0;
        return Mth.clamp((relPos.length() - 0.35) / 1.05, 0.32, 1.0);
    }

    private static int pickNoteTile(long seed, int a, int b) {
        int r = (int) (Math.abs(seed) % 3L);
        return r == 0 ? a : (r == 1 ? b : TILE_SIXTEENTH);
    }

    private static Vec3 resolveOwnerFeet(Level level, int ownerId, Vec3 fallback, float partial) {
        Entity e = level.getEntity(ownerId);
        if (e == null || e.isRemoved()) return fallback;
        return new Vec3(
                Mth.lerp(partial, e.xOld, e.getX()),
                Mth.lerp(partial, e.yOld, e.getY()),
                Mth.lerp(partial, e.zOld, e.getZ()));
    }

    private static Vec3 resolveOwnerEye(Level level, int ownerId, Vec3 fallback, float partial) {
        Entity e = level.getEntity(ownerId);
        if (e == null || e.isRemoved()) return fallback;
        return resolveOwnerFeet(level, ownerId, fallback, partial).add(0, e.getEyeHeight(), 0);
    }

    private static Vec3 resolveOwnerLook(Level level, int ownerId, Vec3 fallback, float partial) {
        Entity e = level.getEntity(ownerId);
        if (e != null && !e.isRemoved()) return e.getViewVector(partial);
        return fallback.lengthSqr() > 1e-4 ? fallback.normalize() : SOUTH;
    }

    // --- Pass 2 Textured Sprite & Sigil Emitters (POSITION_TEX_COLOR) ---

    /** Camera-facing pixel sprite with playful musical roll/tilt! */
    private static void emitRolledBillboard(VertexConsumer out, Matrix4f pose, Vec3 center, Camera camera,
                                            double halfSize, float rollRad, int uPx, int vPx, int wPx, int hPx,
                                            int rgb, float alpha) {
        if (alpha <= 0.005F || halfSize <= 0.01) return;
        Vec3 camR = new Vec3(camera.getLeftVector()).scale(-halfSize);
        Vec3 camU = new Vec3(camera.getUpVector()).scale(halfSize);
        double c = Math.cos(rollRad);
        double s = Math.sin(rollRad);
        Vec3 right = camR.scale(c).add(camU.scale(s));
        Vec3 up = camU.scale(c).subtract(camR.scale(s));

        float u0 = uPx / NOTES_W, u1 = (uPx + wPx) / NOTES_W;
        float v0 = vPx / NOTES_H, v1 = (vPx + hPx) / NOTES_H;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);

        emitTexVertex(out, pose, center.subtract(right).subtract(up), u0, v1, r, g, b, a);
        emitTexVertex(out, pose, center.add(right).subtract(up), u1, v1, r, g, b, a);
        emitTexVertex(out, pose, center.add(right).add(up), u1, v0, r, g, b, a);
        emitTexVertex(out, pose, center.subtract(right).add(up), u0, v0, r, g, b, a);
    }

    /** Oriented 32x32 pixel sigil/starburst on any 3D plane (floor, shot-axis, or camera-facing). */
    private static void emitPlaneSigil(VertexConsumer out, Matrix4f pose, Vec3 center, Vec3 axisX, Vec3 axisY,
                                       double halfSize, double rotRad, int uPx, int vPx, int rgb, float alpha) {
        if (alpha <= 0.005F || halfSize <= 0.02) return;
        double c = Math.cos(rotRad) * halfSize;
        double s = Math.sin(rotRad) * halfSize;
        Vec3 rx = axisX.scale(c).add(axisY.scale(s));
        Vec3 ry = axisY.scale(c).subtract(axisX.scale(s));
        float u0 = uPx / NOTES_W, u1 = (uPx + 32) / NOTES_W;
        float v0 = vPx / NOTES_H, v1 = (vPx + 32) / NOTES_H;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);

        emitTexVertex(out, pose, center.subtract(rx).subtract(ry), u0, v1, r, g, b, a);
        emitTexVertex(out, pose, center.add(rx).subtract(ry), u1, v1, r, g, b, a);
        emitTexVertex(out, pose, center.add(rx).add(ry), u1, v0, r, g, b, a);
        emitTexVertex(out, pose, center.subtract(rx).add(ry), u0, v0, r, g, b, a);
    }

    private static void emitTexVertex(VertexConsumer out, Matrix4f pose, Vec3 pos,
                                      float u, float v, int r, int g, int b, int a) {
        out.vertex(pose, (float) pos.x, (float) pos.y, (float) pos.z)
                .uv(u, v)
                .color(r, g, b, a)
                .endVertex();
    }

    // --- Pass 1 Core Shader Geometry Emitters (POSITION_COLOR_TEX) ---

    /**
     * Smooth 32-segment sculpted musical contour ring (starburst, sine wave, harp petal, jagged snap).
     * Tiles shader U cleanly every 4 segments so pixel cells stay crisp and un-squished!
     */
    private static void emitShapedWaveRing(VertexConsumer out, Matrix4f pose, Vec3 center, Vec3 axisX, Vec3 axisY,
                                           double radius, double thickness, double rotOffset, double t,
                                           WaveShape shape, int rgb, float alpha) {
        if (alpha <= 0.005F || radius <= 0.02 || thickness <= 0.005) return;
        int segments = 32;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float uBase = MAT_RING * 2.0F;

        for (int i = 0; i < segments; ++i) {
            double theta0 = (Math.PI * 2.0 * i) / segments;
            double theta1 = (Math.PI * 2.0 * (i + 1)) / segments;
            double a0 = rotOffset + theta0;
            double a1 = rotOffset + theta1;

            double r0 = radius * shapeScale(shape, theta0, t);
            double r1 = radius * shapeScale(shape, theta1, t);
            double inR0 = Math.max(0.02, r0 - thickness * 0.55);
            double outR0 = r0 + thickness * 0.45;
            double inR1 = Math.max(0.02, r1 - thickness * 0.55);
            double outR1 = r1 + thickness * 0.45;

            Vec3 d0 = axisX.scale(Math.cos(a0)).add(axisY.scale(Math.sin(a0)));
            Vec3 d1 = axisX.scale(Math.cos(a1)).add(axisY.scale(Math.sin(a1)));

            int tileStep = i & 3;
            float u0 = uBase + (tileStep * 0.25F);
            float u1 = uBase + Math.min(0.999F, (tileStep + 1) * 0.25F);

            emitVfxVertex(out, pose, center.add(d0.scale(inR0)), r, g, b, a, u0, 0.0F);
            emitVfxVertex(out, pose, center.add(d1.scale(inR1)), r, g, b, a, u1, 0.0F);
            emitVfxVertex(out, pose, center.add(d1.scale(outR1)), r, g, b, a, u1, 1.0F);
            emitVfxVertex(out, pose, center.add(d0.scale(outR0)), r, g, b, a, u0, 1.0F);
        }
    }

    /** Fluid 32-segment oscillating EQ soundwave wall for FIELD power chords. */
    private static void emitShapedSoundWall(VertexConsumer out, Matrix4f pose, Vec3 baseCenter,
                                            double radius, double height, double rotOffset, double t,
                                            WaveShape shape, int rgb, float alpha) {
        if (alpha <= 0.005F || radius <= 0.05 || height <= 0.02) return;
        int segments = 32;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float uBase = MAT_WAVE_WALL * 2.0F;

        for (int i = 0; i < segments; ++i) {
            double theta0 = (Math.PI * 2.0 * i) / segments;
            double theta1 = (Math.PI * 2.0 * (i + 1)) / segments;
            double a0 = rotOffset + theta0;
            double a1 = rotOffset + theta1;

            double r0 = radius * shapeScale(shape, theta0, t);
            double r1 = radius * shapeScale(shape, theta1, t);
            double h0 = height * (0.82 + 0.28 * Math.abs(Math.sin(theta0 * 4.0 - t * 9.0)));
            double h1 = height * (0.82 + 0.28 * Math.abs(Math.sin(theta1 * 4.0 - t * 9.0)));

            Vec3 d0 = new Vec3(Math.cos(a0), 0, Math.sin(a0));
            Vec3 d1 = new Vec3(Math.cos(a1), 0, Math.sin(a1));

            int tileStep = i & 3;
            float u0 = uBase + (tileStep * 0.25F);
            float u1 = uBase + Math.min(0.999F, (tileStep + 1) * 0.25F);

            emitVfxVertex(out, pose, baseCenter.add(d0.scale(r0 * 0.94)), r, g, b, a, u0, 0.0F);
            emitVfxVertex(out, pose, baseCenter.add(d1.scale(r1 * 0.94)), r, g, b, a, u1, 0.0F);
            emitVfxVertex(out, pose, baseCenter.add(d1.scale(r1 * 1.05)).add(0, h1, 0), r, g, b, a, u1, 1.0F);
            emitVfxVertex(out, pose, baseCenter.add(d0.scale(r0 * 1.05)).add(0, h0, 0), r, g, b, a, u0, 1.0F);
        }
    }

    /** Sweeping musical crescent slash-arc with tapered pixel tips (uses MAT_CRESCENT). */
    private static void emitCrescentArc(VertexConsumer out, Matrix4f pose, Vec3 center, Vec3 axisX, Vec3 axisY,
                                        double radius, double thickness, double startAngle, double sweepRad,
                                        int rgb, float alpha) {
        if (alpha <= 0.005F || radius <= 0.02 || thickness <= 0.005) return;
        int segments = 14;
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float uBase = MAT_CRESCENT * 2.0F;

        for (int i = 0; i < segments; ++i) {
            float f0 = i / (float) segments;
            float f1 = (i + 1) / (float) segments;
            double a0 = startAngle + f0 * sweepRad;
            double a1 = startAngle + f1 * sweepRad;

            double t0 = thickness * Math.sin(f0 * Math.PI);
            double t1 = thickness * Math.sin(f1 * Math.PI);
            Vec3 d0 = axisX.scale(Math.cos(a0)).add(axisY.scale(Math.sin(a0)));
            Vec3 d1 = axisX.scale(Math.cos(a1)).add(axisY.scale(Math.sin(a1)));

            float u0 = uBase + f0 * 0.999F;
            float u1 = uBase + f1 * 0.999F;

            emitVfxVertex(out, pose, center.add(d0.scale(Math.max(0.02, radius - t0 * 0.5))), r, g, b, a, u0, 0.0F);
            emitVfxVertex(out, pose, center.add(d1.scale(Math.max(0.02, radius - t1 * 0.5))), r, g, b, a, u1, 0.0F);
            emitVfxVertex(out, pose, center.add(d1.scale(radius + t1 * 0.5)), r, g, b, a, u1, 1.0F);
            emitVfxVertex(out, pose, center.add(d0.scale(radius + t0 * 0.5)), r, g, b, a, u0, 1.0F);
        }
    }

    private static void emitRibbon(VertexConsumer out, Matrix4f pose, Vec3[] points, double width,
                                   int rgb, float alpha, int material) {
        if (alpha <= 0.005F || points.length < 2) return;
        int n = points.length;
        Vec3[] sides = new Vec3[n];
        Vec3 prevSide = null;
        for (int i = 0; i < n; ++i) {
            Vec3 tangent = i == 0 ? points[1].subtract(points[0])
                    : i == n - 1 ? points[n - 1].subtract(points[n - 2])
                    : points[i + 1].subtract(points[i - 1]);
            Vec3 side = tangent.cross(points[i]);
            if (side.lengthSqr() < 1e-8) side = prevSide != null ? prevSide : UP;
            else side = side.normalize();
            if (prevSide != null && side.dot(prevSide) < 0.0) side = side.scale(-1.0);
            sides[i] = side;
            prevSide = side;
        }

        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        float uBase = material * 2.0F;
        double halfW = width * 0.5;

        for (int i = 0; i < n - 1; ++i) {
            float f0 = i / (float) (n - 1);
            float f1 = (i + 1) / (float) (n - 1);
            float taper0 = (float) Math.min(1.0, Math.min(f0 * 4.5, (1.0 - f0) * 5.2));
            float taper1 = (float) Math.min(1.0, Math.min(f1 * 4.5, (1.0 - f1) * 5.2));
            int a0 = Mth.clamp((int) (alpha * taper0 * 255.0F), 0, 255);
            int a1 = Mth.clamp((int) (alpha * taper1 * 255.0F), 0, 255);
            if (a0 <= 1 && a1 <= 1) continue;

            Vec3 off0 = sides[i].scale(halfW * (0.35 + 0.65 * f0));
            Vec3 off1 = sides[i + 1].scale(halfW * (0.35 + 0.65 * f1));
            float u0 = uBase + f0 * 0.999F;
            float u1 = uBase + f1 * 0.999F;

            emitVfxVertex(out, pose, points[i].subtract(off0), r, g, b, a0, u0, 0.0F);
            emitVfxVertex(out, pose, points[i + 1].subtract(off1), r, g, b, a1, u1, 0.0F);
            emitVfxVertex(out, pose, points[i + 1].add(off1), r, g, b, a1, u1, 1.0F);
            emitVfxVertex(out, pose, points[i].add(off0), r, g, b, a0, u0, 1.0F);
        }
    }

    private static void emitVfxBillboard(VertexConsumer out, Matrix4f pose, Vec3 center, Camera camera,
                                         double halfW, double halfH, int rgb, float alpha, int material) {
        if (alpha <= 0.005F || halfW <= 1e-4) return;
        Vec3 right = new Vec3(camera.getLeftVector()).scale(-halfW);
        Vec3 up = new Vec3(camera.getUpVector()).scale(halfH);
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float u0 = material * 2.0F;
        float u1 = u0 + 1.0F;

        emitVfxVertex(out, pose, center.subtract(right).subtract(up), r, g, b, a, u0, 0.0F);
        emitVfxVertex(out, pose, center.add(right).subtract(up), r, g, b, a, u1, 0.0F);
        emitVfxVertex(out, pose, center.add(right).add(up), r, g, b, a, u1, 1.0F);
        emitVfxVertex(out, pose, center.subtract(right).add(up), r, g, b, a, u0, 1.0F);
    }

    private static void emitVfxVertex(VertexConsumer out, Matrix4f pose, Vec3 pos,
                                      int r, int g, int b, int a, float u, float v) {
        out.vertex(pose, (float) pos.x, (float) pos.y, (float) pos.z)
                .color(r, g, b, a)
                .uv(u, v)
                .endVertex();
    }

    private static double hashUnit(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        x = x ^ (x >>> 31);
        return ((x & 0xFFFFL) / 65535.0);
    }
}
