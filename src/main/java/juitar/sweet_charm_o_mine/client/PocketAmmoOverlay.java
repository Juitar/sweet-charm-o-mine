package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.items.BulletManager;
import juitar.sweet_charm_o_mine.items.PocketItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public class PocketAmmoOverlay {
    private static final ResourceLocation WIDGETS = SweetCharm.resource("textures/gui/pocket_widgets.png");
    private static final long VISIBLE_MS = 2200L;
    private static final int STEP = 29;
    private static long shownAt = -VISIBLE_MS;
    private static int direction;

    public static void show(int step) {
        shownAt = Util.getMillis();
        direction = step < 0 ? -1 : 1;
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        long age = Util.getMillis() - shownAt;
        if (age >= VISIBLE_MS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.options.hideGui) return;

        var entries = BulletManager.getDistinctAmmoEntries(mc.player);
        if (entries.isEmpty()) return;
        ItemStack selected = BulletManager.getSelectedAmmoTemplate(mc.player);
        int index = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (ItemStack.isSameItemSameTags(entries.get(i).stack(), selected)) {
                index = i;
                break;
            }
        }

        var position = ClientConfig.getAmmoOverlayPosition();
        boolean left = position == ClientConfig.OverlayPosition.LEFT_CENTER
                || position == ClientConfig.OverlayPosition.LEFT_LOWER;
        boolean lower = position == ClientConfig.OverlayPosition.LEFT_LOWER
                || position == ClientConfig.OverlayPosition.RIGHT_LOWER;
        float scale = Mth.clamp(ClientConfig.getConfigData().ammoOverlayScale, 0.75F, 1.5F);
        GuiGraphics graphics = event.getGuiGraphics();
        int inset = Math.round(20 * scale) + 8;
        int x = left ? inset : graphics.guiWidth() - (lower ? 66 : inset);
        int y = lower ? graphics.guiHeight() - 86 : graphics.guiHeight() / 2;
        int margin = Math.round(42 * scale) + 3;
        y = Mth.clamp(y, margin, graphics.guiHeight() - margin);
        float t = Mth.clamp(age / 240F, 0, 1);
        drawSelector(graphics, mc.font, entries, index, x, y, left, scale, direction, t);
    }

    static void drawSelector(GuiGraphics g, Font font, List<PocketItem.AmmoEntry> entries, int index,
            int x, int y, boolean left, float scale, int step, float t) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        int size = entries.size();
        float remaining = 1 - t * t * (3 - 2 * t);
        // Only draw distinct neighbours. With two types the upper and lower slots trade places.
        int min = size > 2 ? -2 : size == 2 && index == 0 ? -1 : 0;
        int max = size > 2 ? 2 : size == 2 && index == 1 ? 1 : 0;
        if (size == 2) step = index == 1 ? 1 : -1;
        for (int offset = min; offset <= max; offset++) {
            float position = offset - (size == 1 ? 0 : remaining * step);
            float visibility = Mth.clamp((1.45F - Math.abs(position)) / 0.45F, 0, 1);
            if (visibility == 0) continue;
            g.pose().pushPose();
            g.pose().translate(0, Math.round(position * STEP), 0);
            g.pose().scale(visibility, visibility, 1);
            if (offset == 0) {
                g.blit(WIDGETS, -20, -16, 0, 0, 40, 32, 128, 64);
            } else {
                g.blit(WIDGETS, -12, -12, 40, 0, 24, 24, 128, 64);
            }
            var entry = entries.get(Math.floorMod(index - offset, size));
            g.renderItem(entry.stack(), -8, -8);
            g.pose().popPose();
        }
        var selected = entries.get(index);
        int available = (int) ((left ? g.guiWidth() - x : x) / scale) - 28;
        drawLabel(g, font, selected, left, available);
        g.pose().popPose();
    }

    private static void drawLabel(GuiGraphics g, Font font, PocketItem.AmmoEntry entry, boolean left, int available) {
        String count = Integer.toString(entry.count());
        int numberWidth = font.width(count);
        int nameWidth = Mth.clamp(available - numberWidth - 18, 0, 112);
        var name = Language.getInstance().getVisualOrder(font.substrByWidth(entry.stack().getHoverName(), nameWidth));
        int width = font.width(name) + numberWidth + 18;
        int x = left ? 22 : -22 - width;
        g.fill(x + 2, -9, x + width - 2, 9, 0xFF12141F);
        g.fill(x, -7, x + width, 7, 0xFF12141F);
        g.fill(x + 1, -8, x + width - 1, 8, 0xFF282938);
        g.fill(x + 2, -8, x + width - 2, -7, 0xFF535563);
        g.drawString(font, name, x + 5, -4, 0xFFF7E4, false);
        g.drawString(font, count, x + width - 5 - numberWidth, -4, 0xFFD16B, true);
    }
}
