package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.ReservePacket;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.Map;

import static juitar.sweet_charm_o_mine.client.CharmHudLayout.ATLAS;
import static juitar.sweet_charm_o_mine.client.CharmHudLayout.ATLAS_H;
import static juitar.sweet_charm_o_mine.client.CharmHudLayout.ATLAS_W;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.COWBOY_HAT;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.RESONANCE_TUNING_FORK;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class ReserveHud {
    private static final int MAX_PER_ROW = 10;
    private static final long POP_MS = 230L;
    private static final long PUFF_MS = 180L;

    private static final class HandAnim {
        int lastCount = -1;
        int popSlot = -1;
        long popAtMs;
        boolean resonant;
        int puffSlot = -1;
        long puffAtMs;
    }

    private static final Map<InteractionHand, HandAnim> ANIMS = new EnumMap<>(InteractionHand.class);

    public static void receive(ReservePacket packet) {
        var player = Minecraft.getInstance().player;
        if (player != null) CowboyHat.receive(player, packet);
    }

    public static void clear() {
        ANIMS.clear();
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) clear();
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || mc.options.hideGui
                || mc.screen != null || !ClientConfig.getConfigData().reserveHud
                || !COWBOY_HAT.get().isEquippedBy(player)) return;

        GuiGraphics g = event.getGuiGraphics();
        int cap = Math.max(1, CombatConfig.reserveCapacity.count());
        long nowMs = System.nanoTime() / 1_000_000L;
        int y = CharmHudLayout.cowboyBottomY(g.guiHeight());

        for (InteractionHand hand : InteractionHand.values()) {
            if (!(player.getItemInHand(hand).getItem() instanceof GunItem)) {
                ANIMS.remove(hand);
                continue;
            }
            int ready = Mth.clamp(CowboyHat.count(player, hand), 0, cap);
            HandAnim anim = ANIMS.computeIfAbsent(hand, unused -> new HandAnim());
            if (anim.lastCount >= 0 && ready != anim.lastCount) {
                if (ready > anim.lastCount) {
                    anim.popSlot = ready - 1;
                    anim.popAtMs = nowMs;
                    anim.resonant = CombatConfig.resonanceBonus.get() > 0 && RESONANCE_TUNING_FORK.get().isEquippedBy(player);
                } else {
                    anim.puffSlot = anim.lastCount - 1;
                    anim.puffAtMs = nowMs;
                }
            }
            anim.lastCount = ready;

            int rows = (cap + MAX_PER_ROW - 1) / MAX_PER_ROW;
            for (int r = 0; r < rows; r++) {
                int start = r * MAX_PER_ROW;
                int count = Math.min(MAX_PER_ROW, cap - start);
                int totalW = 5 + count * 7 + 5;
                int x = CharmHudLayout.cowboyX(g.guiWidth(), totalW);

                // Left leather endcap (0, 0, 5, 11)
                g.blit(ATLAS, x, y, 0, 0, 5, 11, ATLAS_W, ATLAS_H);
                int cx = x + 5;

                for (int i = 0; i < count; i++, cx += 7) {
                    int slot = start + i;
                    boolean loaded = slot < ready;
                    boolean isPopping = loaded && slot == anim.popSlot && nowMs - anim.popAtMs < POP_MS;
                    int yOffset = 0;
                    int u;
                    if (isPopping) {
                        float t = 1.0F - (nowMs - anim.popAtMs) / (float) POP_MS;
                        yOffset = t > 0.35F ? -1 : 0;
                        u = 28;
                    } else {
                        u = loaded ? 20 : 12;
                    }
                    g.blit(ATLAS, cx, y + yOffset, u, 0, 7, 11, ATLAS_W, ATLAS_H);
                    if (isPopping && anim.resonant) {
                        int line = y + yOffset + 2 + (int) ((nowMs - anim.popAtMs) * 7 / POP_MS);
                        g.fill(cx + 2, line, cx + 5, line + 1, 0xFFBCFCFF);
                        g.fill(cx + 2, line - 1, cx + 5, line, 0x955CE4EE);
                    }

                    if (slot == anim.puffSlot && nowMs - anim.puffAtMs < PUFF_MS) {
                        int frame = Math.min(2, (int) ((nowMs - anim.puffAtMs) * 3L / PUFF_MS));
                        g.blit(ATLAS, cx - 1, y + 1, 36 + frame * 10, 0, 9, 9, ATLAS_W, ATLAS_H);
                    }
                }

                // Right leather endcap (6, 0, 5, 11)
                g.blit(ATLAS, cx, y, 6, 0, 5, 11, ATLAS_W, ATLAS_H);
                y -= 12;
            }
            y -= 2;
        }
    }
}
