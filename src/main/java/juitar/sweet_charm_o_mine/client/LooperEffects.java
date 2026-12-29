package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.LooperTimer;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.network.LooperPacket;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static juitar.sweet_charm_o_mine.combat.LooperTimer.Phase.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class LooperEffects {
    private static final long POP_MS = 240L;
    private static final long RING_MS = 240L;
    private static final long PIP_FLASH_MS = 220L;
    private static final long ECHO_PULSE_MS = 180L;

    private static final int COLOR_GOLD = 0xFFCE58;
    private static final int COLOR_CRIMSON = 0xFF4A53;
    private static final int COLOR_VIOLET = 0xB89EFF;
    private static final int COLOR_MINT = 0x57FCD8;

    private static LooperTimer local = LooperTimer.OFF;
    private static int recordedCount;
    private static float smoothedFill;
    private static long lastFrameNanos;
    private static long popAtMs;
    private static long ringAtMs;
    private static int ringColor = COLOR_GOLD;
    private static int freshPip = -1;
    private static long freshPipAtMs;
    private static long echoPulseMs;

    private LooperEffects() {}

    public static void registerModelProperty() {
        ItemProperties.register(SweetCharmItems.LOOPER_PEDAL.get(), SweetCharm.resource("looper_phase"),
                (stack, level, entity, seed) -> entity != null && entity != Minecraft.getInstance().player ? 0F
                        : local.phase() == REPLAYING ? 2F : local.phase() == RECORDING ? 1F : 0F);
    }

    public static void receive(LooperPacket packet) {
        LooperTimer.Phase prev = local.phase();
        int prevCount = recordedCount;
        local = packet.timer();
        recordedCount = packet.recordedCount();
        long nowMs = System.nanoTime() / 1_000_000L;

        if (local.phase() != prev) {
            lastFrameNanos = 0L;
            popAtMs = nowMs;
            if (local.phase() == RECORDING || local.phase() == REPLAYING || local.phase() == READY) {
                ringAtMs = nowMs;
                ringColor = switch (local.phase()) {
                    case RECORDING -> COLOR_CRIMSON;
                    case REPLAYING -> COLOR_VIOLET;
                    default -> COLOR_GOLD;
                };
            }
        }
        if (local.phase() == RECORDING && recordedCount > prevCount) {
            freshPip = Math.min(8, recordedCount) - 1;
            freshPipAtMs = nowMs;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!packet.cue() || mc.player == null || !ClientConfig.getConfigData().looperAudio) return;
        if (local.phase() == RECORDING && prev != RECORDING) {
            BandAudio.looper(true);
        } else if (local.phase() == REPLAYING && prev != REPLAYING) {
            BandAudio.looper(false);
        }
    }

    static void onCue(BandCue cue) {
        if (cue.echo() && local.phase() == REPLAYING) {
            echoPulseMs = System.nanoTime() / 1_000_000L;
        }
    }

    public static void clear() {
        local = LooperTimer.OFF;
        recordedCount = 0;
        smoothedFill = 0.0F;
        lastFrameNanos = 0L;
        popAtMs = ringAtMs = freshPipAtMs = echoPulseMs = 0L;
        freshPip = -1;
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    static boolean visible(Player player) {
        return local.phase() != OFF && SweetCharmItems.LOOPER_PEDAL.get().isEquippedBy(player);
    }

    static void draw(BandSprites g, BandHudLayout.Dock dock, long tick, float partial, boolean resonant) {
        long nowNs = System.nanoTime();
        long ms = nowNs / 1_000_000L;
        float sec = nowNs * 1e-9F;
        double elapsed = local.progress(tick, partial);
        int phase = switch (local.phase()) {
            case READY -> 0;
            case RECORDING -> 1;
            case REPLAYING -> 2;
            case COOLDOWN -> 3;
            default -> -1;
        };
        if (phase < 0) return;

        boolean running = phase == 1 || phase == 2;
        float target = (float) (running ? 1.0 - elapsed : elapsed);
        float dt = (nowNs - lastFrameNanos) / 1_000_000_000.0F;
        if (lastFrameNanos == 0L || dt > 0.25F || target <= 0.0F || target >= 1.0F) {
            smoothedFill = target;
        } else {
            float velocity = 20.0F / Math.max(1, local.ticks());
            float predicted = smoothedFill + (running ? -1.0F : 1.0F) * velocity * dt;
            smoothedFill = Mth.clamp(Mth.lerp(Math.min(1.0F, dt * 12.0F), predicted, target), 0.0F, 1.0F);
        }
        lastFrameNanos = nowNs;

        // Enclosure stays locked to the hotbar alignment; only footswitch & OLED waveform animate.
        g.at(dock.x(), dock.pedalY(), dock.scale());

        // 1. Sculpted crimson-iron stompbox enclosure (32x11)
        g.draw(0, 0, 0, 34, 32, 11);

        // 2. Subtle periodic diagonal metallic sheen when READY
        if (phase == 0) {
            float sheenCycle = (sec * 0.32F) % 1.0F;
            if (sheenCycle < 0.18F) {
                float sheenA = (float) Math.sin((sheenCycle / 0.18F) * Math.PI) * 0.38F;
                g.draw(0, 0, 34, 34, 32, 11, false, sheenA);
            }
        }

        // 3. Expanding mini sonic ring centered on the footswitch upon phase change or echo pulse
        float ringT = BeatHud.decay(ms, ringAtMs, RING_MS);
        if (ringT > 0.0F) {
            BeatHud.drawMiniRing(g, 4.5F, 5.5F, 1.0F - ringT, ringColor, 0.90F);
        }
        float echoT = BeatHud.decay(ms, echoPulseMs, ECHO_PULSE_MS);
        if (echoT > 0.0F) {
            BeatHud.drawMiniRing(g, 4.5F, 5.5F, 1.0F - echoT, COLOR_MINT, 0.72F);
        }

        // 4. Beveled Footswitch Cap (5x5 at (2, 3)) with elastic pop & REC pulse
        float pop = BeatHud.decay(ms, popAtMs, POP_MS);
        float extraY = pop * pop * 0.75F + echoT * 0.45F;
        float swScale = 1.0F + pop * pop * 0.16F + echoT * 0.10F;
        float swAlpha = phase == 1 && (ms / 190L) % 2L != 0L ? 0.62F : 1.0F;
        g.drawCentered(4.5F, 5.5F - extraY, 68 + phase * 6, 34, 5, 5, swScale, 0xFFFFFF, swAlpha);

        // 5. Recessed OLED Waveform Display (20x5 at (10, 2)) with seamless UV scrolling!
        float fillW = 20.0F * smoothedFill;
        if (phase == 0) {
            // Calm amber standby hum across full OLED width
            float scroll = (sec * 7.0F) % 20.0F;
            g.draw(10, 2, scroll, 46, 20.0F, 5, false, 0.85F);
        } else if (phase == 1) {
            // Energetic scrolling crimson recording waveform
            float scroll = (sec * 24.0F) % 20.0F;
            g.draw(10, 2, scroll, 52, fillW, 5);
        } else if (phase == 2) {
            // Luminous scrolling violet-mint harmonic replay waveform
            float scroll = (sec * 28.0F) % 20.0F;
            float playA = 0.92F + echoT * 0.08F;
            g.draw(10, 2, scroll, 58, fillW, 5, false, playA);
        } else {
            // Smooth dark-slate cooldown recharge fill
            float scroll = (sec * 6.0F) % 20.0F;
            g.draw(10, 2, scroll, 64, fillW, 5);
        }

        // 6. Recorded event pip rail along bottom of OLED (y = 8)
        if (running && recordedCount > 0) {
            int dots = Math.min(8, recordedCount);
            float pipFlash = BeatHud.decay(ms, freshPipAtMs, PIP_FLASH_MS);
            for (int i = 0; i < dots; ++i) {
                boolean isFresh = phase == 1 && i == freshPip && pipFlash > 0.0F;
                int dotU = isFresh ? 110 : (phase == 1 ? 104 : 107);
                float dy = isFresh ? 8.0F - pipFlash * 0.6F : 8.0F;
                g.draw(11 + 2.3F * i, dy, dotU, 34, 2, 1);
            }
        }

        // 7. Resonance Tuning Fork corner indicator (subtle silver-cyan LED when equipped)
        if (resonant) {
            float forkA = 0.65F + 0.35F * (float) Math.sin(sec * 6.5F);
            g.draw(29, 1, 98, 34, 2, 1, false, forkA);
        }

        g.endPart();
    }
}
