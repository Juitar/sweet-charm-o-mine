package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.PocketWatch;
import juitar.sweet_charm_o_mine.combat.WatchTimer;
import juitar.sweet_charm_o_mine.network.WatchPacket;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;

import static juitar.sweet_charm_o_mine.combat.WatchTimer.Phase.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class WatchEffects {
    private static final ResourceLocation ECHO = SweetCharm.resource("textures/gui/watch_echo.png");
    private static final SoundEvent BELL = SoundEvent.createVariableRangeEvent(SweetCharm.resource("watch_bell"));
    private static final SoundEvent TICK = SoundEvent.createVariableRangeEvent(SweetCharm.resource("watch_tick"));
    private static final Map<Integer, Ghost> GHOSTS = new HashMap<>();
    private static WatchTimer local = WatchTimer.OFF;
    private static Ticking ticking;
    private record Ghost(WatchPacket packet, long lastShot) {}

    public static void registerModelProperty() {
        ItemProperties.register(SweetCharmItems.GHOST_POCKET_WATCH.get(), SweetCharm.resource("watch_phase"),
                (stack, level, entity, seed) -> entity != null && entity != Minecraft.getInstance().player ? 0
                        : local.phase() == ACTIVE ? 2 : local.phase() == READY ? 1 : 0);
    }

    public static void receive(WatchPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var timer = packet.timer();
        if (timer.phase() == ACTIVE) {
            GHOSTS.put(packet.owner(), new Ghost(packet, packet.fired() ? mc.level.getGameTime() : -100));
            if (packet.fired()) {
                Vec3 point = packet.anchor();
                mc.level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, point.x, point.y, point.z, 0, .015, 0);
            }
        } else GHOSTS.remove(packet.owner());
        if (mc.player.getId() != packet.owner() || local.equals(timer)) return;
        clearSounds();
        local = timer;
        if (timer.phase() == ACTIVE && packet.fired() && ClientConfig.getConfigData().watchBell) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(BELL, 1, .65F));
        }
    }

    private static final class Ticking extends AbstractTickableSoundInstance {
        Ticking() {
            super(TICK, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            looping = true;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = .6F;
        }

        @Override public void tick() {
            if (this != ticking) stop();
        }
    }

    private static void clearSounds() {
        if (ticking != null) Minecraft.getInstance().getSoundManager().stop(ticking);
        ticking = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || !mc.player.isAlive()) {
            clear();
            return;
        }
        long now = mc.level.getGameTime();
        GHOSTS.values().removeIf(ghost -> now >= ghost.packet.timer().start() + ghost.packet.timer().ticks());
        boolean audible = local.phase() == ACTIVE && now < local.start() + local.ticks()
                && ClientConfig.getConfigData().watchTicking;
        if (!audible) clearSounds();
        else if (ticking == null) {
            ticking = new Ticking();
            mc.getSoundManager().play(ticking);
        }
    }

    private static void clear() {
        local = WatchTimer.OFF;
        GHOSTS.clear();
        clearSounds();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (local.phase() == OFF || !ClientConfig.getConfigData().watchHud
                || mc.level == null || mc.player == null || mc.options.hideGui || mc.screen != null) return;
        var g = event.getGuiGraphics();
        int x = g.guiWidth() - 28, y = g.guiHeight() - 32;
        long now = mc.level.getGameTime();
        boolean ready = local.phase() == READY, active = local.phase() == ACTIVE;
        double turn = local.progress(now, event.getPartialTick()) * 60;
        int gold = 0xFFFFD782, mint = 0xFF8BFFEB;
        for (int i = 0; i < 60; i++) {
            boolean lit = active ? i >= turn : ready || i < turn;
            int color = lit ? active || ready ? mint : gold : 0xAA786B60;
            if (ready && (now + i) % 30 < 5) color = 0xFFFFFFFF;
            ray(g, x, y, i, i % 5 == 0 ? 17 : 19, i % 15 == 0 ? 21 : 19, color);
        }
        if (ready || active) {
            int bob = ready ? (int) Math.round(Math.sin(now * .22)) : 0;
            g.blit(ECHO, x - 12, y - 7 + bob, 24, 14, 0, 0, 36, 21, 36, 21);
        } else {
            ray(g, x, y, 50, 1, 9, 0xFFB67F42);
        }
        if (!ready) {
            ray(g, x, y, turn, 0, 16, active ? 0xFFFFFFFF : gold);
            g.fill(x - 1, y - 1, x + 2, y + 2, active ? mint : gold);
        }
    }

    private static void ray(GuiGraphics g, int x, int y, double mark, int first, int last, int color) {
        double angle = mark * Math.PI / 30;
        double sx = Math.sin(angle), sy = -Math.cos(angle);
        for (int i = first; i <= last; i++) {
            int u = x + (int) Math.round(i * sx), v = y + (int) Math.round(i * sy);
            g.fill(u, v, u + 1, v + 1, color);
        }
    }

    @SubscribeEvent
    public static void world(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || GHOSTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 camera = event.getCamera().getPosition();
        var pose = event.getPoseStack();
        var buffers = mc.renderBuffers().bufferSource();
        MultiBufferSource tinted = layer -> new VertexConsumerWrapper(buffers.getBuffer(layer)) {
            @Override public VertexConsumer color(int red, int green, int blue, int alpha) {
                parent.color(red * 2 / 5, green, blue * 9 / 10, alpha * 3 / 4);
                return this;
            }
        };
        for (Ghost ghost : GHOSTS.values()) {
            var packet = ghost.packet;
            if (!(mc.level.getEntity(packet.owner()) instanceof Player owner) || !owner.isAlive()) continue;
            Vec3 pos = packet.anchor().subtract(camera);
            if (pos.lengthSqr() < .5 || pos.lengthSqr() > 96 * 96) continue;
            var gun = packet.offhand() ? owner.getOffhandItem() : owner.getMainHandItem();
            if (!(gun.getItem() instanceof GunItem)) continue;
            var direction = PocketWatch.aim(owner).subtract(packet.anchor());
            float kick = Math.max(0, 1 - (mc.level.getGameTime() - ghost.lastShot + event.getPartialTick()) / 3F);
            pose.pushPose();
            pose.translate(pos.x, pos.y, pos.z);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(-direction.z, direction.x)));
            pose.mulPose(Axis.ZP.rotation((float) Math.atan2(direction.y, direction.horizontalDistance()) + .18F * kick));
            pose.translate(-.12 * kick, 0, 0);
            pose.scale(.85F, .85F, .85F);
            mc.getItemRenderer().renderStatic(gun, ItemDisplayContext.FIXED, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, tinted, mc.level, packet.owner());
            pose.popPose();
        }
    }
}
