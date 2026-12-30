package juitar.sweet_charm_o_mine.items.wearable;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.Arpeggio;
import juitar.sweet_charm_o_mine.combat.Resonance;
import juitar.sweet_charm_o_mine.combat.Technique;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.items.CurioItem;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;

import java.math.BigDecimal;
import java.util.LinkedHashSet;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.BULLET_SHELL_CHARM;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.DUNLOP_PICK;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.GROOVE;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.RESONANCE_TUNING_FORK;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.SLIME_CHARM;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public class CombatItem extends CurioItem {
    public static final String BEAT_KEY = "key.sweet_charm_o_mine.beat";
    public static final String SNIPER_ZOOM_KEY = "key.sweet_charm_o_mine.toggle_sniper_zoom";
    private static final String RESONANCE = "tooltip.sweet_charm_o_mine.resonance";
    private static final String PICK = "tooltip.sweet_charm_o_mine.dunlop_pick.";

    public CombatItem(Properties properties) {
        super(properties);
    }

    // Read the synced settings on hover so the hint follows server overrides.
    @Override
    protected Object[] descriptionArgs(String name) {
        return switch (name) {
            case "sniper_scope" -> new Object[]{Component.keybind(SNIPER_ZOOM_KEY)};
            case "cowboy_hat" -> new Object[]{reserveCapacity.count()};
            case "bullet_shell_charm" -> new Object[]{pierceCount.count(), number(pierceBonus.get())};
            case "slime_charm" -> new Object[]{maxHops.count()};
            case "ender_halo" -> new Object[]{number(captureRange.get()), orbitCapacity.count()};
            case "lead_sinker" -> new Object[]{number(sinkerDamageBonus.get()), number(sinkerSpeed.get()),
                    number(sinkerRange.get())};
            case "shotgun_shells" -> new Object[]{shotgunExtra.count(), pelletFactor.count(), number(pelletDamage.get())};
            case "ghost_pocket_watch" -> new Object[]{watchCooldownSeconds.count(), watchDurationSeconds.count()};
            case "magazine" -> new Object[]{number(saveChance.get()), number(magazineCooldownReduction.get())};
            case "spurs" -> new Object[]{number(spursRange.get())};
            case "hells_bell" -> new Object[]{number(bellDelay.count() / 20.0)};
            default -> super.descriptionArgs(name);
        };
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private String resonanceKey() {
        return "tooltip.sweet_charm_o_mine." + getTooltipItemName() + ".resonance";
    }

    public String flavorKey() {
        return "tooltip.sweet_charm_o_mine." + getTooltipItemName() + ".flavor";
    }

    @Override
    protected boolean effectDisabled() {
        return this == BULLET_SHELL_CHARM.get() && pierceCount.count() == 0
                || this == SLIME_CHARM.get() && maxHops.count() == 0;
    }

    private boolean hasResonanceHint() {
        if (effectDisabled()) return false;
        return (this == GROOVE.get() ? CombatConfig.resonanceWindow.count() : CombatConfig.resonanceBonus.get()) > 0
                && Language.getInstance().has(resonanceKey());
    }

    @SubscribeEvent
    public static void gunTechnique(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        if (!(stack.getItem() instanceof GunItem) || !DUNLOP_PICK.get().isEquippedBy(event.getEntity())) return;

        // Use the hovered gun, including pack tag overrides, independently of either hand.
        var technique = Technique.of(stack);
        String key = PICK + technique.name().toLowerCase(java.util.Locale.ROOT);
        var effect = switch (technique) {
            case POWER_CHORD -> pickHitsPerChord.count() > 0
                    ? Component.translatable(key + ".effect", pickHitsPerChord.count())
                    : Component.translatable(key + ".directional");
            case SWEEP -> Component.translatable(key + ".effect", sweepHits.count(), Component.keybind("key.jump"));
            case ARPEGGIO -> Component.translatable(key + ".effect", Arpeggio.DURATION / 20);
            case SHRED -> Component.translatable(key + ".effect");
            case NONE -> null;
        };
        if (effect == null) return;
        event.getToolTip().add(Component.translatable(key).withStyle(ChatFormatting.GOLD)
                .append("  ").append(effect.withStyle(ChatFormatting.GRAY)));
    }

    // Only the viewer knows which gear can resonate.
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
            hint = item == BULLET_SHELL_CHARM.get()
                    ? Component.translatable(item.resonanceKey(), Resonance.PIERCE_BONUS_PERCENT)
                    : Component.translatable(item.resonanceKey());
        }
        event.getToolTip().add(Component.translatable(label, hint).withStyle(ChatFormatting.AQUA));
    }
}
