package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.ArcPacket;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.io.IOException;
import java.util.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class HighVoltageRenderer {
    private static final int MAT_BOLT = 0;
    private static final int MAT_TENDRIL = 1;
    private static final int MAT_STAR = 2;
    private static final int MAT_HALO = 3;
    private static final int MAT_RING = 4;

    private static final int COLOR_BOLT = 0x2EAFFF;
    private static final int COLOR_TENDRIL = 0x5E88FF;
    private static final int COLOR_NODE = 0x62E6FF;
    private static final int COLOR_SHOCK = 0x8AF4FF;

    private static final long START_NANOS = System.nanoTime();
    private static final double SNAP_LERP_SEC = 0.050;
    private static final double FADE_IN_SEC = 0.020;
    private static final double FADE_OUT_SEC = 0.095;
    private static final double SAFETY_EXPIRE_SEC = 0.250;
    private static final double SHOCK_RING_SEC = 0.220;
    private static final double SHOCK_STAR_SEC = 0.130;
    private static final double TILE_LEN = 1.0;

    private static ShaderInstance arcShader;

    private static final RenderStateShard.TransparencyStateShard PREMULTIPLIED =
            new RenderStateShard.TransparencyStateShard("scom_hv_premultiplied",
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

    private static final RenderType ARC_RENDER_TYPE = ArcRenderTypes.create();

    private static final class ArcRenderTypes extends RenderStateShard {
        private ArcRenderTypes() {
            super("scom_arc_states", () -> {}, () -> {});
        }

        private static RenderType create() {
            return RenderType.create(
                    "scom_high_voltage_arc",
                    DefaultVertexFormat.POSITION_COLOR_TEX,
                    VertexFormat.Mode.QUADS,
                    8192,
                    false,
                    false,
                    RenderType.CompositeState.builder()
                            .setShaderState(new ShaderStateShard(() -> arcShader))
                            .setTransparencyState(PREMULTIPLIED)
                            .setCullState(NO_CULL)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setWriteMaskState(COLOR_WRITE)
                            .setOutputState(WEATHER_TARGET)
                            .createCompositeState(false));
        }
    }

    private static final class TrackedArc {
        final int entityA;
        final int entityB;
        final long seed;
        final boolean impact;
        final long bornNanos;
        long lastPacketNanos;
        long removedNanos;
        boolean fadingOut;
        Vec3 prevSnapA;
        Vec3 prevSnapB;
        Vec3 snapA;
        Vec3 snapB;
        Vec3 lastResolvedA;
        Vec3 lastResolvedB;

        TrackedArc(ArcPacket.Link link, long nowNanos, boolean impact) {
            this.impact = impact;
            this.entityA = link.entityA();
            this.entityB = link.entityB();
            this.seed = pairKey(entityA, entityB) * 0x9E3779B97F4A7C15L;
            this.bornNanos = nowNanos;
            this.lastPacketNanos = nowNanos;
            this.prevSnapA = link.posA();
            this.prevSnapB = link.posB();
            this.snapA = link.posA();
            this.snapB = link.posB();
            this.lastResolvedA = link.posA();
            this.lastResolvedB = link.posB();
        }

        void update(ArcPacket.Link link, long nowNanos) {
            this.prevSnapA = this.snapA;
            this.prevSnapB = this.snapB;
            this.snapA = link.posA();
            this.snapB = link.posB();
            this.lastPacketNanos = nowNanos;
            this.fadingOut = false;
            this.removedNanos = 0L;
        }
    }

    private static final class ShockBurst {
        final int targetId;
        final Vec3 fallbackPos;
        final long bornNanos;
        final double seed;

        ShockBurst(ArcPacket.Shock shock, long nowNanos) {
            this.targetId = shock.targetId();
            this.fallbackPos = shock.pos();
            this.bornNanos = nowNanos;
            this.seed = (shock.targetId() * 31L ^ nowNanos) * 0.001;
        }
    }

    private static final Map<Integer, Map<Long, TrackedArc>> OWNER_ARCS = new HashMap<>();
    private static final List<ShockBurst> SHOCK_BURSTS = new ArrayList<>();

    private HighVoltageRenderer() {}

    public static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                            SweetCharm.resource("high_voltage_arc"), DefaultVertexFormat.POSITION_COLOR_TEX),
                    shader -> arcShader = shader);
        } catch (IOException e) {
            throw new RuntimeException("Failed to register high_voltage_arc core shader", e);
        }
    }

    private static long pairKey(int entityA, int entityB) {
        int lo = Math.min(entityA, entityB);
        int hi = Math.max(entityA, entityB);
        return ((long) lo << 32) | (hi & 0xFFFFFFFFL);
    }

    public static void receive(ArcPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long nowNanos = System.nanoTime();
        Vec3 listener = mc.gameRenderer.getMainCamera().getPosition();

        Set<Integer> targets = packet.shocks().isEmpty() ? Set.of() : new HashSet<>();
        if (!packet.shocks().isEmpty()) {
            for (ArcPacket.Shock shock : packet.shocks()) {
                targets.add(shock.targetId());
                HighVoltageAudio.discharge(listener, shock.pos(), true);
                if (SHOCK_BURSTS.size() >= 48) SHOCK_BURSTS.remove(0);
                SHOCK_BURSTS.add(new ShockBurst(shock, nowNanos));
            }
        }

        if (packet.links().isEmpty()) {
            Map<Long, TrackedArc> existing = OWNER_ARCS.get(packet.ownerId());
            if (existing != null) {
                for (TrackedArc arc : existing.values()) {
                    if (!arc.fadingOut) {
                        arc.fadingOut = true;
                        arc.removedNanos = nowNanos;
                    }
                }
            }
            return;
        }

        Map<Long, TrackedArc> arcs = OWNER_ARCS.computeIfAbsent(packet.ownerId(), k -> new HashMap<>());
        Set<Long> seen = new HashSet<>(packet.links().size() * 2);
        for (ArcPacket.Link link : packet.links()) {
            long key = pairKey(link.entityA(), link.entityB());
            seen.add(key);
            TrackedArc arc = arcs.get(key);
            if (arc == null || arc.fadingOut) {
                HighVoltageAudio.discharge(listener, HighVoltageAudio.closestPoint(listener, link.posA(), link.posB()), false);
                arcs.put(key, new TrackedArc(link, nowNanos, targets.contains(link.entityB())));
            } else {
                arc.update(link, nowNanos);
            }
        }
        for (Map.Entry<Long, TrackedArc> entry : arcs.entrySet()) {
            if (!seen.contains(entry.getKey())) {
                TrackedArc arc = entry.getValue();
                if (!arc.fadingOut) {
                    arc.fadingOut = true;
                    arc.removedNanos = nowNanos;
                }
            }
        }
    }

    public static void clear() {
        HighVoltageAudio.clear();
        OWNER_ARCS.clear();
        SHOCK_BURSTS.clear();
    }

    @SubscribeEvent
    public static void audioTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) return;
        // Audio stays independent of the frustum, shader availability and particle settings.
        Vec3 listener = mc.gameRenderer.getMainCamera().getPosition();
        long now = System.nanoTime();
        Vec3 nearest = null;
        double best = HighVoltageAudio.RANGE_SQR;
        for (var arcs : OWNER_ARCS.values()) {
            for (TrackedArc arc : arcs.values()) {
                if (arc.fadingOut || (now - arc.lastPacketNanos) * 1e-9 > SAFETY_EXPIRE_SEC) continue;
                Vec3 point = HighVoltageAudio.closestPoint(listener, arc.snapA, arc.snapB);
                double distance = listener.distanceToSqr(point);
                if (distance < best) {
                    nearest = point;
                    best = distance;
                }
            }
        }
        HighVoltageAudio.tick(mc, nearest);
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_WEATHER) return;
        if (arcShader == null) return;
        if (OWNER_ARCS.isEmpty() && SHOCK_BURSTS.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;

        long nowNanos = System.nanoTime();
        double timeSec = (nowNanos - START_NANOS) * 1e-9;
        float partialTick = event.getPartialTick();
        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        Frustum frustum = event.getFrustum();
        ParticleStatus particles = mc.options.particles().get();

        // The weather pass can inherit a different global model-view or projection in modded
        // renderers. Supply the level's own camera transform once, without changing shared state.
        arcShader.safeGetUniform("ArcView").set(event.getPoseStack().last().pose());
        arcShader.safeGetUniform("ArcProjection").set(event.getProjectionMatrix());
        Matrix4f pose = new Matrix4f();

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer consumer = null;
        Set<Integer> drawnNodes = new HashSet<>();

        Iterator<Map.Entry<Integer, Map<Long, TrackedArc>>> ownerIt = OWNER_ARCS.entrySet().iterator();
        while (ownerIt.hasNext()) {
            var owner = ownerIt.next();
            Map<Long, TrackedArc> arcs = owner.getValue();
            boolean resonant = particles != ParticleStatus.MINIMAL && CombatConfig.resonanceBonus.get() > 0
                    && level.getEntity(owner.getKey()) instanceof Player player
                    && SweetCharmItems.RESONANCE_TUNING_FORK.get().isEquippedBy(player);
            Iterator<TrackedArc> arcIt = arcs.values().iterator();
            while (arcIt.hasNext()) {
                TrackedArc arc = arcIt.next();
                double sincePacket = (nowNanos - arc.lastPacketNanos) * 1e-9;
                if (!arc.fadingOut && sincePacket > SAFETY_EXPIRE_SEC) {
                    arc.fadingOut = true;
                    arc.removedNanos = arc.lastPacketNanos + (long) (SAFETY_EXPIRE_SEC * 1e9);
                }

                float alpha;
                if (arc.fadingOut) {
                    double fadeAge = (nowNanos - arc.removedNanos) * 1e-9;
                    if (fadeAge >= FADE_OUT_SEC) {
                        arcIt.remove();
                        continue;
                    }
                    alpha = (float) (1.0 - fadeAge / FADE_OUT_SEC);
                } else {
                    double age = (nowNanos - arc.bornNanos) * 1e-9;
                    alpha = arc.impact ? 1F : (float) Mth.clamp(age / FADE_IN_SEC, 0.0, 1.0);
                }

                double snapT = Mth.clamp(sincePacket / SNAP_LERP_SEC, 0.0, 1.0);
                // A path hit starts at the closest point when it fired. Chasing the projectile
                // here would stretch the flash several blocks beyond the victim in one frame.
                Vec3 worldA = arc.impact ? arc.snapA : resolveEndpoint(level, arc.entityA, arc.prevSnapA, arc.snapA, arc.lastResolvedA,
                        snapT, partialTick, arc.fadingOut);
                Vec3 worldB = resolveEndpoint(level, arc.entityB, arc.prevSnapB, arc.snapB, arc.lastResolvedB,
                        snapT, partialTick, arc.fadingOut);
                arc.lastResolvedA = worldA;
                arc.lastResolvedB = worldB;

                double len = worldA.distanceTo(worldB);
                if (len < 1e-3) continue;

                AABB bounds = new AABB(worldA, worldB).inflate(0.65);
                if (!frustum.isVisible(bounds)) continue;

                if (consumer == null) consumer = buffers.getBuffer(ARC_RENDER_TYPE);

                Vec3 relA = worldA.subtract(camPos);
                Vec3 relB = worldB.subtract(camPos);
                double midDist = relA.add(relB).scale(0.5).length();
                double nearScale = Mth.clamp((midDist - 0.15) / 0.85, 0.45, 1.0);

                // Layer 1: primary stepped pixel bolt
                emitBoltRibbon(consumer, pose, relA, relB, len, timeSec, arc.seed,
                        (arc.impact ? 0.35 : 0.28) * nearScale, 0.22, COLOR_BOLT, alpha, MAT_BOLT, 0.0);

                // Layer 2: secondary out-of-phase crackle tendril
                boolean drawTendril = particles == ParticleStatus.ALL
                        || (particles == ParticleStatus.DECREASED && midDist < 24.0);
                if (drawTendril) {
                    emitBoltRibbon(consumer, pose, relA, relB, len, timeSec * 1.18, arc.seed ^ 0x517CC1B727220A95L,
                            0.16 * nearScale, 0.30, COLOR_TENDRIL, alpha * 0.90F, MAT_TENDRIL, 1.9);
                    if (resonant && midDist < 24 && len > 0.45) {
                        Vec3 offset = relB.subtract(relA).cross(relA).normalize()
                                .scale(Math.min(0.38, len * 0.16) * ((arc.seed & 1) == 0 ? 1 : -1));
                        Vec3 tip = relA.lerp(relB, 0.43).add(offset);
                        emitBoltRibbon(consumer, pose, relA, tip, relA.distanceTo(tip), timeSec, arc.seed ^ 37,
                                0.11 * nearScale, 0.19, 0xB6FCFF, alpha * 0.85F, MAT_TENDRIL, 0.5);
                    }
                }

                // Layer 3: deduplicated bullet node halo + contact spark star
                if (drawnNodes.add(arc.entityA)) {
                    emitNodeSprites(consumer, pose, relA, camera, nearScale, alpha);
                }
                if (drawnNodes.add(arc.entityB)) {
                    emitNodeSprites(consumer, pose, relB, camera, nearScale, alpha);
                }
            }
            if (arcs.isEmpty()) ownerIt.remove();
        }

        // Layer 4: shock impact bursts (8-sided expanding ring + contact flash star)
        Iterator<ShockBurst> shockIt = SHOCK_BURSTS.iterator();
        while (shockIt.hasNext()) {
            ShockBurst burst = shockIt.next();
            double age = (nowNanos - burst.bornNanos) * 1e-9;
            if (age >= SHOCK_RING_SEC) {
                shockIt.remove();
                continue;
            }
            Vec3 center = burst.fallbackPos;
            Entity target = level.getEntity(burst.targetId);
            if (target != null && !target.isRemoved()) {
                center = interpolated(target, partialTick).add(0, target.getBbHeight() * 0.5, 0);
            }
            AABB bounds = new AABB(center, center).inflate(1.5);
            if (!frustum.isVisible(bounds)) continue;

            if (consumer == null) consumer = buffers.getBuffer(ARC_RENDER_TYPE);

            Vec3 relCenter = center.subtract(camPos);
            double dist = relCenter.length();
            double nearScale = Mth.clamp((dist - 0.15) / 0.85, 0.35, 1.0);

            float ringProgress = (float) Mth.clamp(age / SHOCK_RING_SEC, 0.0, 1.0);
            float easeOut = 1.0F - (1.0F - ringProgress) * (1.0F - ringProgress);
            double radius = (0.35 + 0.85 * easeOut) * nearScale;
            float ringAlpha = (1.0F - ringProgress) * (1.0F - ringProgress * 0.35F);
            emitOctagonRing(consumer, pose, relCenter, radius, 0.18 * nearScale * (1.0 - 0.3 * ringProgress),
                    burst.seed + timeSec * 1.6, COLOR_SHOCK, ringAlpha);

            if (age < SHOCK_STAR_SEC) {
                // A center flash can be entirely inside the mob. Trace the visible sides as well.
                double reach = target == null ? 0.48 : Mth.clamp(target.getBbWidth() * .65, .45, 1.5);
                Vec3 lateral = new Vec3(camera.getLeftVector()).scale(reach * nearScale);
                double height = Math.min(0.72, reach) * nearScale;
                for (int sign = -1; sign <= 1; sign += 2) {
                    Vec3 side = relCenter.add(lateral.scale(sign));
                    Vec3 top = side.add(0, height, 0);
                    Vec3 bottom = side.add(0, -height, 0);
                    emitBoltRibbon(consumer, pose, top, bottom, 2 * height, timeSec,
                            burst.targetId * 31L + sign, .19 * nearScale, .48, COLOR_BOLT, ringAlpha, MAT_BOLT, sign);
                }
                float starT = (float) (age / SHOCK_STAR_SEC);
                float starAlpha = 1.0F - starT;
                double starHalf = (0.34 + 0.22 * starT) * nearScale;
                emitBillboardQuad(consumer, pose, relCenter, camera, starHalf, COLOR_SHOCK, starAlpha, MAT_STAR);
            }
        }

        if (consumer != null) {
            buffers.endBatch(ARC_RENDER_TYPE);
        }
    }

    private static Vec3 resolveEndpoint(Level level, int entityId, Vec3 prevSnap, Vec3 snap, Vec3 lastResolved,
                                        double snapT, float partialTick, boolean fadingOut) {
        if (!fadingOut) {
            Entity entity = level.getEntity(entityId);
            if (entity != null && !entity.isRemoved() && entity.isAlive()) {
                Vec3 origin = interpolated(entity, partialTick);
                if (entity instanceof BulletEntity bullet) {
                    // Includes OrbitRenderMixin and any offset applied by the active projectile renderer.
                    var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(bullet);
                    origin = origin.add(renderer.getRenderOffset(bullet, partialTick));
                }
                return origin.add(0, entity.getBbHeight() * 0.5, 0);
            }
            return prevSnap.lerp(snap, snapT);
        }
        return lastResolved != null ? lastResolved : snap;
    }

    private static Vec3 interpolated(Entity entity, float partialTick) {
        return new Vec3(
                Mth.lerp(partialTick, entity.xOld, entity.getX()),
                Mth.lerp(partialTick, entity.yOld, entity.getY()),
                Mth.lerp(partialTick, entity.zOld, entity.getZ()));
    }

    private static void emitBoltRibbon(VertexConsumer consumer, Matrix4f pose, Vec3 relA, Vec3 relB,
                                       double len, double timeSec, long seed, double width, double ampScale,
                                       int rgb, float alpha, int material, double phaseOffset) {
        if (alpha <= 0.004F) return;
        int steps = Mth.clamp((int) Math.ceil(len * 2.4), 6, 16);
        Vec3 diff = relB.subtract(relA);
        Vec3 dir = diff.scale(1.0 / len);
        Vec3 up = Math.abs(dir.y) > 0.94 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 basis1 = dir.cross(up).normalize();
        Vec3 basis2 = dir.cross(basis1).normalize();

        double maxAmp = Math.min(0.26, len * ampScale * 0.35);
        double kinkFrame = timeSec * 18.0; // Smooth 18 Hz interpolated kinks
        long kinkIdx = (long) Math.floor(kinkFrame);
        double kinkFrac = kinkFrame - kinkIdx;
        double smooth = kinkFrac * kinkFrac * (3.0 - 2.0 * kinkFrac);

        Vec3[] points = new Vec3[steps + 1];
        double[] cumDist = new double[steps + 1];
        points[0] = relA;
        cumDist[0] = 0.0;

        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            double envelope = Math.sin(Math.PI * t);
            double wave1 = Math.sin(t * Math.PI * 3.0 - timeSec * 22.0 + phaseOffset) * 0.42;
            double wave2 = Math.cos(t * Math.PI * 5.0 + timeSec * 17.0 - phaseOffset) * 0.38;

            double n1a = hashSigned(seed + i * 13L + kinkIdx * 37L);
            double n1b = hashSigned(seed + i * 13L + (kinkIdx + 1L) * 37L);
            double n2a = hashSigned(seed + i * 29L + kinkIdx * 53L + 7L);
            double n2b = hashSigned(seed + i * 29L + (kinkIdx + 1L) * 53L + 7L);

            double o1 = (wave1 + Mth.lerp(smooth, n1a, n1b) * 0.85) * maxAmp * envelope;
            double o2 = (wave2 + Mth.lerp(smooth, n2a, n2b) * 0.85) * maxAmp * envelope;

            Vec3 p = relA.add(diff.scale(t)).add(basis1.scale(o1)).add(basis2.scale(o2));
            points[i] = p;
            cumDist[i] = cumDist[i - 1] + p.distanceTo(points[i - 1]);
        }
        points[steps] = relB;
        cumDist[steps] = cumDist[steps - 1] + relB.distanceTo(points[steps - 1]);

        double halfW = width * 0.5;
        Vec3[] sides = new Vec3[steps + 1];
        Vec3 prevSide = null;
        for (int i = 0; i <= steps; i++) {
            Vec3 tangent;
            if (i == 0) tangent = points[1].subtract(points[0]);
            else if (i == steps) tangent = points[steps].subtract(points[steps - 1]);
            else tangent = points[i + 1].subtract(points[i - 1]);

            Vec3 side = tangent.cross(points[i]);
            if (side.lengthSqr() < 1e-8) {
                side = prevSide != null ? prevSide : basis1;
            } else {
                side = side.normalize();
            }
            if (prevSide != null && side.dot(prevSide) < 0.0) {
                side = side.scale(-1.0);
            }
            sides[i] = side;
            prevSide = side;
        }

        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float uBase = material * 2.0F;

        for (int i = 0; i < steps; i++) {
            Vec3 p0 = points[i];
            Vec3 p1 = points[i + 1];
            Vec3 s0 = sides[i];
            Vec3 s1 = sides[i + 1];
            double d0 = cumDist[i] / TILE_LEN;
            double d1 = cumDist[i + 1] / TILE_LEN;
            if (d1 <= d0 + 1e-6) continue;

            // Split quads across tile boundaries so UV0.x stays strictly inside [material*2, material*2+1].
            double cur = d0;
            while (cur < d1 - 1e-6) {
                double tileStart = Math.floor(cur);
                double next = Math.min(d1, tileStart + 1.0);
                double f0 = (cur - d0) / (d1 - d0);
                double f1 = (next - d0) / (d1 - d0);

                float u0 = uBase + (float) Mth.clamp(cur - tileStart, 0.0, 0.9999);
                float u1 = uBase + (float) Mth.clamp(next - tileStart, 0.0, 0.9999);
                if (u1 <= u0 + 1e-5F) {
                    cur = next + 1e-5;
                    continue;
                }

                Vec3 qa = p0.lerp(p1, f0);
                Vec3 qb = p0.lerp(p1, f1);
                Vec3 sa = s0.lerp(s1, f0);
                if (sa.lengthSqr() > 1e-8) sa = sa.normalize();
                else sa = s0;
                Vec3 sb = s0.lerp(s1, f1);
                if (sb.lengthSqr() > 1e-8) sb = sb.normalize();
                else sb = s1;

                Vec3 offA = sa.scale(halfW);
                Vec3 offB = sb.scale(halfW);

                emitVertex(consumer, pose, qa.subtract(offA), r, g, b, a, u0, 0.0F);
                emitVertex(consumer, pose, qb.subtract(offB), r, g, b, a, u1, 0.0F);
                emitVertex(consumer, pose, qb.add(offB), r, g, b, a, u1, 1.0F);
                emitVertex(consumer, pose, qa.add(offA), r, g, b, a, u0, 1.0F);

                cur = next;
            }
        }
    }

    private static void emitNodeSprites(VertexConsumer consumer, Matrix4f pose, Vec3 relPos,
                                        Camera camera, double scale, float alpha) {
        double dist = relPos.length();
        double fpScale = dist < 0.8 ? Mth.clamp(dist / 0.8, 0.25, 1.0) : 1.0;
        double finalScale = scale * fpScale;
        emitBillboardQuad(consumer, pose, relPos, camera, 0.22 * finalScale, COLOR_NODE, alpha * 0.85F, MAT_HALO);
        emitBillboardQuad(consumer, pose, relPos, camera, 0.20 * finalScale, COLOR_NODE, alpha, MAT_STAR);
    }

    private static void emitBillboardQuad(VertexConsumer consumer, Matrix4f pose, Vec3 relCenter,
                                          Camera camera, double halfSize, int rgb, float alpha, int material) {
        if (alpha <= 0.004F || halfSize <= 1e-4) return;
        Vec3 right = new Vec3(camera.getLeftVector()).scale(-halfSize);
        Vec3 up = new Vec3(camera.getUpVector()).scale(halfSize);

        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float u0 = material * 2.0F;
        float u1 = u0 + 1.0F;

        emitVertex(consumer, pose, relCenter.subtract(right).subtract(up), r, g, b, a, u0, 0.0F);
        emitVertex(consumer, pose, relCenter.add(right).subtract(up), r, g, b, a, u1, 0.0F);
        emitVertex(consumer, pose, relCenter.add(right).add(up), r, g, b, a, u1, 1.0F);
        emitVertex(consumer, pose, relCenter.subtract(right).add(up), r, g, b, a, u0, 1.0F);
    }

    private static void emitOctagonRing(VertexConsumer consumer, Matrix4f pose, Vec3 relCenter,
                                        double radius, double thickness, double angleOffset,
                                        int rgb, float alpha) {
        if (alpha <= 0.004F || radius <= 1e-4) return;
        int segments = 8;
        double inner = Math.max(0.01, radius - thickness * 0.5);
        double outer = radius + thickness * 0.5;
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        int a = Mth.clamp((int) (alpha * 255.0F), 0, 255);
        float u0 = MAT_RING * 2.0F;
        float u1 = u0 + 1.0F;

        for (int i = 0; i < segments; i++) {
            double a0 = angleOffset + (Math.PI * 2.0 * i) / segments;
            double a1 = angleOffset + (Math.PI * 2.0 * (i + 1)) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);

            Vec3 in0 = relCenter.add(c0 * inner, 0.0, s0 * inner);
            Vec3 out0 = relCenter.add(c0 * outer, 0.0, s0 * outer);
            Vec3 out1 = relCenter.add(c1 * outer, 0.0, s1 * outer);
            Vec3 in1 = relCenter.add(c1 * inner, 0.0, s1 * inner);

            emitVertex(consumer, pose, in0, r, g, b, a, u0, 0.0F);
            emitVertex(consumer, pose, in1, r, g, b, a, u1, 0.0F);
            emitVertex(consumer, pose, out1, r, g, b, a, u1, 1.0F);
            emitVertex(consumer, pose, out0, r, g, b, a, u0, 1.0F);
        }
    }

    private static void emitVertex(VertexConsumer consumer, Matrix4f pose, Vec3 pos,
                                   int r, int g, int b, int a, float u, float v) {
        consumer.vertex(pose, (float) pos.x, (float) pos.y, (float) pos.z)
                .color(r, g, b, a)
                .uv(u, v)
                .endVertex();
    }

    private static double hashSigned(long x) {
        x = (x ^ (x >>> 30)) * 0xbf58476d1ce4e5b9L;
        x = (x ^ (x >>> 27)) * 0x94d049bb133111ebL;
        x = x ^ (x >>> 31);
        return ((x & 0xFFFFL) / 32767.5D) - 1.0D;
    }
}
