package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.systems.RenderSystem;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.items.wearable.CombatItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class CharmFlavorTooltip {
    private static final String HINT_KEY = "tooltip.sweet_charm_o_mine.flavor.hint";
    private static final String SHIFT_KEY = "tooltip.sweet_charm_o_mine.shift";
    private static final int MAX_WIDTH = 180;
    private static final Style FLAVOR_STYLE = Style.EMPTY.withItalic(true).withColor(0xD8C39E);

    private CharmFlavorTooltip() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void appendFlavor(ItemTooltipEvent event) {
        if (!(event.getItemStack().getItem() instanceof CombatItem item)) return;
        String key = item.flavorKey();
        if (!Language.getInstance().has(key)) return;

        var tooltip = event.getToolTip();
        if (isShiftHeld()) {
            String raw = Language.getInstance().getOrDefault(key);
            Font font = Minecraft.getInstance().font;
            if (font != null) {
                for (var line : font.getSplitter().splitLines(raw, MAX_WIDTH, FLAVOR_STYLE)) {
                    tooltip.add(Component.literal(line.getString()).withStyle(FLAVOR_STYLE));
                }
            } else {
                tooltip.add(Component.literal(raw).withStyle(FLAVOR_STYLE));
            }
        } else {
            Component shift = Component.translatable(SHIFT_KEY).withStyle(ChatFormatting.GRAY);
            tooltip.add(Component.translatable(HINT_KEY, shift).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static boolean isShiftHeld() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getWindow() != null && RenderSystem.isOnRenderThread() && Screen.hasShiftDown();
    }
}
