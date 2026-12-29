package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.systems.RenderSystem;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.client.ArpeggioHearts.Sheet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;

/** Both stacked renderers draw inside PLAYER_HEALTH.Pre, then cancel vanilla (so there is no Post). */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class StackedHearts {
    private static final Sheet[] sources = new Sheet[20];
    private static final int[] us = new int[20], vs = new int[20], ys = new int[20];
    private static int left, baseline, health, held;
    private static GuiGraphics recording;

    private StackedHearts() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void begin(RenderGuiOverlayEvent.Pre event) {
        if (event.getOverlay() != VanillaGuiOverlay.PLAYER_HEALTH.type()) return;
        recording = null;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.player != mc.getCameraEntity() || mc.options.hideGui
                || mc.gameMode == null || !mc.gameMode.canHurtPlayer()) return;
        health = (int) Math.ceil(mc.player.getHealth());
        held = BandClient.heldHealth(mc.player, health);
        if (held == 0) return;
        Arrays.fill(sources, null);
        left = Integer.MIN_VALUE;
        recording = event.getGuiGraphics();
    }

    /** Standard GUI sheet and Overflowing Bars' colored overlay. */
    public static void blit(GuiGraphics graphics, ResourceLocation id, int x, int y, int u, int v) {
        if (recording != graphics) return;
        if (Sheet.VANILLA.source.equals(id)) vanilla(x, y, u, v);
        else if (Sheet.OVERFLOW.source.equals(id) && (v == 27 || v == 36) && (u == 0 || u == 9))
            record(Sheet.OVERFLOW, x, y, u, v);
    }

    /** Colorful Hearts emits its own quads. Only sample the fill, never its glint or absorption layer. */
    public static void colored(int x, int y, float u0, float v0) {
        if (recording == null) return;
        var manager = Minecraft.getInstance().getTextureManager();
        int bound = RenderSystem.getShaderTexture(0);
        int u = Math.round(u0 * 256), v = Math.round(v0 * 256);
        var normal = manager.getTexture(Sheet.VANILLA.source, null);
        if (normal != null && bound == normal.getId()) {
            vanilla(x, y, u, v);
        } else if ((v == 0 || v == 36) && u >= 0 && u < 72 && u % 9 == 0) {
            var masks = manager.getTexture(Sheet.COLORFUL.source, null);
            if (masks != null && bound == masks.getId()) record(Sheet.COLORFUL, x, y, u, v);
        }
    }

    private static void vanilla(int x, int y, int u, int v) {
        if (v != 0 && v != 45) return;
        // Normalize damage-flash UVs. The gold heart pair starts at 160.
        if (u >= 52 && u < 160 && (u - 52) % 9 == 0) {
            int base = 52 + (u - 52) / 36 * 36;
            record(Sheet.VANILLA, x, y, base + (u - base) % 18, v);
        } else if (u == 178 || u == 187) record(Sheet.VANILLA, x, y, u, v);
    }

    // The renderers visit slots left to right. A foreground half can have a different sprite sheet
    // from the background half. Retain each half's last fill, including regeneration / low-HP motion.
    private static void record(Sheet sheet, int x, int y, int u, int v) {
        if (left == Integer.MIN_VALUE) {
            left = x;
            baseline = y;
        }
        int dx = x - left;
        if (dx < 0 || dx >= 80 || dx % 8 != 0 || Math.abs(y - baseline) > 4) return;
        int slot = dx / 4;
        int origin = sheet == Sheet.VANILLA ? 52 : 0;
        int half = (u - origin) % 18 == 9 ? 1 : 0;
        for (int i = slot; i < slot + 2 - half; i++) {
            if (!BandHudLayout.heldInRow(health, held, i)) continue;
            sources[i] = sheet;
            us[i] = u - half * 9;
            vs[i] = v;
            ys[i] = y;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void finish(RenderGuiOverlayEvent.Pre event) {
        if (recording == null || event.getOverlay() != VanillaGuiOverlay.PLAYER_HEALTH.type()) return;
        GuiGraphics graphics = recording;
        recording = null;
        if (!event.isCanceled() || left == Integer.MIN_VALUE) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1, 1, 1, .86f);
        try {
            for (int i = 0; i < 20; i++) {
                if (sources[i] == null) continue;
                boolean both = i % 2 == 0 && sources[i] == sources[i + 1] && us[i] == us[i + 1]
                        && vs[i] == vs[i + 1];
                int u = us[i] + (!both && i % 2 == 0 ? 9 : 0);
                int v = vs[i] + (i % 2 == 1 ? ArpeggioHearts.RIGHT_V : 0);
                var texture = ArpeggioHearts.texture(sources[i], false);
                if (!texture.equals(sources[i].source))
                    graphics.blit(texture, left + (i / 2) * 8, ys[i], u, v, 9, 9);
                if (both) i++;
            }
            // Ten icons cannot encode more than a full row. Keep the total beside the row counter.
            if (held > 20) {
                RenderSystem.setShaderColor(1, 1, 1, 1);
                var font = Minecraft.getInstance().font;
                String count = "−" + (held / 2) + (held % 2 == 0 ? "" : ".5") + "♥";
                graphics.drawString(font, count, left - 22 - font.width(count), baseline + 1, 0xFFDBADFF);
            }
        } finally {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
        }
    }
}
