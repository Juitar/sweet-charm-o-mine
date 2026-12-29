package juitar.sweet_charm_o_mine.items.wearable;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.items.CurioItem;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.LinkedHashSet;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.GROOVE;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.RESONANCE_TUNING_FORK;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public class CombatItem extends CurioItem {
    public static final String BEAT_KEY = "key.sweet_charm_o_mine.beat";
    private static final String RESONANCE = "tooltip.sweet_charm_o_mine.resonance";

    public CombatItem(Properties properties) {
        super(properties);
    }

    private String resonanceKey() {
        return "tooltip.sweet_charm_o_mine." + getTooltipItemName() + ".resonance";
    }

    public String flavorKey() {
        return "tooltip.sweet_charm_o_mine." + getTooltipItemName() + ".flavor";
    }

    private boolean hasResonanceHint() {
        return (this == GROOVE.get() ? CombatConfig.resonanceWindow.count() : CombatConfig.resonanceBonus.get()) > 0
                && Language.getInstance().has(resonanceKey());
    }

    // CurioItem supplies the short description. Only the viewer knows which gear can resonate.
    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        Player player = event.getEntity();
        if (player == null || !(event.getItemStack().getItem() instanceof CombatItem item)) return;
        Component hint;
        String label = RESONANCE;
        if (item == RESONANCE_TUNING_FORK.get()) {
            var gear = new LinkedHashSet<CombatItem>();
            CuriosApi.getCuriosInventory(player).ifPresent(inventory -> {
                var slots = inventory.getEquippedCurios();
                for (int i = 0; i < slots.getSlots(); i++) {
                    if (slots.getStackInSlot(i).getItem() instanceof CombatItem equipped && equipped.hasResonanceHint())
                        gear.add(equipped);
                }
            });
            if (gear.isEmpty()) return;
            if (!item.isEquippedBy(player)) label += ".preview";
            var names = Component.empty();
            int shown = 0;
            for (var equipped : gear) {
                if (shown == 3) break;
                if (shown > 0) names.append(Component.translatable(RESONANCE + ".separator"));
                names.append(equipped.getDescription());
                shown++;
            }
            hint = gear.size() > shown ? Component.translatable(RESONANCE + ".more", names, gear.size() - shown) : names;
        } else {
            if (!item.hasResonanceHint() || !RESONANCE_TUNING_FORK.get().isEquippedBy(player)) return;
            hint = Component.translatable(item.resonanceKey());
        }
        event.getToolTip().add(Component.translatable(label, hint).withStyle(ChatFormatting.AQUA));
    }
}
