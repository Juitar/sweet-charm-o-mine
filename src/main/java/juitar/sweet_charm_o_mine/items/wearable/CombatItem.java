package juitar.sweet_charm_o_mine.items.wearable;

import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.items.CurioItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.math.BigDecimal;
import java.util.List;

public final class CombatItem extends CurioItem {
    public CombatItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String id = getTooltipItemName();
        String key = "tooltip.sweet_charm_o_mine." + id;
        Object[] values = CombatConfig.ALL.stream().filter(field -> field.group.equals(id))
                .map(field -> BigDecimal.valueOf(field.get()).stripTrailingZeros().toPlainString()).toArray();
        tooltip.add(Component.translatable(key + ".desc", values).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(key + ".detail", values).withStyle(ChatFormatting.DARK_AQUA));
        if ("ender_halo".equals(id) && CombatConfig.maxHops.count() > 0) {
            tooltip.add(Component.translatable(key + ".gummy", CombatConfig.maxHops.count())
                    .withStyle(ChatFormatting.GREEN));
        }
    }
}
