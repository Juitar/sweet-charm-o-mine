package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.PocketWatch;
import juitar.sweet_charm_o_mine.combat.WatchTimer;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.WatchPacket;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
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
import net.minecraft.world.item.ItemStack;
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

import static juitar.sweet_charm_o_mine.client.CharmHudLayout.ATLAS;
import static juitar.sweet_charm_o_mine.client.CharmHudLayout.ATLAS_H;
import static juitar.sweet_charm_o_mine.client.CharmHudLayout.ATLAS_W;
import static juitar.sweet_charm_o_mine.combat.WatchTimer.Phase.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class WatchEffects {
    // Keep this sheet static. GeckoLib can expose an animated item texture as just one 16x16 frame.
    private static final ResourceLocation DIALS = SweetCharm.resource("textures/gui/watch_dials.png");
    private static final int DIAL_SIZE = 7;
    private static final int DIAL_FRAMES = 20;
    private static final ResourceLocation ECHO = SweetCharm.resource("textures/gui/watch_echo.png");
    private static final SoundEvent BELL = SoundEvent.createVariableRangeEvent(SweetCharm.resource("watch_bell"));
    private static final SoundEvent TICK = SoundEvent.createVariableRangeEvent(SweetCharm.resource("watch_tick"));
    private static final Map<Integer, Ghost> GHOSTS = new HashMap<>();
    private static final long POP_MS = 240L;
    private static WatchTimer local = WatchTimer.OFF;
    private static long popAtMs;
    private static Ticking ticking;
    private static final class Ghost {
        final WatchPacket packet;
        final long lastShot;
        private long sampledAt = Long.MIN_VALUE;
        private ItemStack display;

        Ghost(WatchPacket packet, long lastShot) {
            this.packet = packet;
            this.lastShot = lastShot;
            this.display = packet.gun();
        }

        ItemStack model(Player owner, long tick) {
            // A gun can switch from firing to idle without another watch packet.
            // Sample only visible animated guns, at most once per tick, always into a private stack.
            if (tick != sampledAt) {
                sampledAt = tick;
                ItemStack held = owner.getMainHandItem();
                if (!display.isEmpty() && held.is(display.getItem()) && held.hasTag()
                        && held.getTag().contains("GeckoLibID")) {
                    display = WatchPacket.renderCopy(packet.owner(), held);
                }
            }
            return display;
        }
    }

    public static void registerModelProperty() {
        ItemProperties.register(SweetCharmItems.GHOST_POCKET_WATCH.get(), SweetCharm.resource("watch_phase"),
                (stack, level, entity, seed) -> entity != null && entity != Minecraft.getInstance().player ? 0
                        : local.phase() == ACTIVE ? 2 : local.phase() == READY ? 1 : 0);
    }

    // Atlas animations run on a global clock. In inventory slots, replace only the hands
    // and dial with the frame for the wearer's actual timer, leaving the aura animated.
    static boolean renderDial(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        if (local.phase() != CHARGING && local.phase() != ACTIVE) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return false;
        double progress = local.progress(mc.level.getGameTime(), mc.getFrameTime());
        int frame = (int) Math.round(progress * DIAL_FRAMES) % DIAL_FRAMES;
        int row = local.phase() == ACTIVE ? 1 : 0;
        graphics.blit(DIALS, x + 3, y + 6, 200, frame * DIAL_SIZE, row * DIAL_SIZE,
                DIAL_SIZE, DIAL_SIZE, DIAL_FRAMES * DIAL_SIZE, 2 * DIAL_SIZE);
        return false;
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
        WatchTimer.Phase prev = local.phase();
        clearSounds();
        local = timer;
        if (prev != timer.phase() && (timer.phase() == READY || timer.phase() == ACTIVE)) {
            popAtMs = System.nanoTime() / 1_000_000L;
        }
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
        GuiGraphics g = event.getGuiGraphics();
        long now = mc.level.getGameTime();
        long nowMs = System.nanoTime() / 1_000_000L;
        boolean ready = local.phase() == READY;
        boolean active = local.phase() == ACTIVE;
        boolean soul = ready || active;
        // The timer snapshots the bonus at the start of charging, even if the fork is swapped later.
        boolean accelerated = local.phase() == CHARGING && local.ticks() < CombatConfig.watchCooldownSeconds.count() * 20;
        double progress = local.progress(now, event.getPartialTick());

        float scale = 1.0F;
        if (nowMs - popAtMs < POP_MS) {
            float t = 1.0F - (nowMs - popAtMs) / (float) POP_MS;
            scale = 1.0F + t * t * 0.14F;
        }

        int w = 44;
        int h = 48;
        int centerX = g.guiWidth() - 28;
        int centerY = g.guiHeight() - 32;

        g.pose().pushPose();
        g.pose().translate(centerX, centerY, 0);
        g.pose().scale(scale, scale, 1.0F);
        g.pose().translate(-w * 0.5F, -h * 0.5F, 0);

        // Antique brass or soul-lit pocket watch bezel (44x48)
        int frameU = soul ? 46 : 0;
        g.blit(ATLAS, 0, 0, frameU, 80, w, h, ATLAS_W, ATLAS_H);

        // 12 jewel pips around the dial face centered at (22, 27), radius 13
        int cx = 22;
        int cy = 27;
        int litCount = ready ? 12 : active ? (int) Math.ceil((1.0 - progress) * 12.0) : (int) Math.floor(progress * 12.0);
        for (int i = 0; i < 12; i++) {
            if (i >= litCount) continue;
            double angle = Math.toRadians(i * 30.0 - 90.0);
            int px = cx + (int) Math.round(Math.cos(angle) * 13.0) - 2;
            int py = cy + (int) Math.round(Math.sin(angle) * 13.0) - 2;
            int pipU = soul || accelerated ? 98 : 92;
            if (accelerated && i == litCount - 1) pipU = 104;
            if (ready && ((nowMs / 120L) + i) % 12L < 2L) pipU = 104;
            g.blit(ATLAS, px, py, pipU, 80, 5, 5, ATLAS_W, ATLAS_H);
        }

        if (soul) {
            int bob = ready ? (int) Math.round(Math.sin(nowMs * 0.006)) : 0;
            g.blit(ECHO, cx - 11, cy - 6 + bob, 22, 13, 0, 0, 36, 21, 36, 21);
        }

        // Clean pixel watch hand while charging or active
        if (!ready) {
            double turn = progress * 60.0;
            ray(g, cx, cy, turn, 0, 9, accelerated ? 0xFFB5F8FF : active ? 0xFF94F9DD : 0xFFF1CE7D);
            g.blit(ATLAS, cx - 2, cy - 2, 110, 80, 5, 5, ATLAS_W, ATLAS_H);
        }

        g.pose().popPose();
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
            var gun = ghost.model(owner, mc.level.getGameTime());
            if (gun.isEmpty()) continue;
            var direction = PocketWatch.aim(owner).subtract(packet.anchor());
            if (direction.lengthSqr() < 1e-6) direction = owner.getLookAngle();
            float kick = Math.max(0, 1 - (mc.level.getGameTime() - ghost.lastShot + event.getPartialTick()) / 3F);
            float yaw = (float) Math.atan2(-direction.x, -direction.z);
            float pitch = (float) Math.atan2(direction.y, direction.horizontalDistance());
            pose.pushPose();
            pose.translate(pos.x, pos.y, pos.z);
            pose.mulPose(Axis.YP.rotation(yaw));
            pose.mulPose(Axis.XP.rotation(pitch + .18F * kick));
            pose.translate(0, 0, .12 * kick);
            mc.getItemRenderer().renderStatic(gun, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, LightTexture.FULL_BRIGHT,
                    OverlayTexture.NO_OVERLAY, pose, tinted, mc.level, packet.owner());
            pose.popPose();
        }
    }
}
