package juitar.sweet_charm_o_mine.items;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import javax.annotation.Nullable;
import java.util.List;

public class CurioItem extends Item implements ICurioItem {
    public CurioItem(Properties properties) {
        super(properties);
    }

    public boolean isEquippedBy(@Nullable LivingEntity entity) {
        return entity != null && CuriosApi.getCuriosInventory(entity)
                .map(inventory -> inventory.isEquipped(this)).orElse(false);
    }

    /** Curios renders a cosmetic in preference to the normal slot, even when the latter is hidden. */
    public boolean isVisibleOn(LivingEntity wearer) {
        if (wearer.isInvisible()) return false;
        return CuriosApi.getCuriosInventory(wearer).map(inventory -> {
            for (var handler : inventory.getCurios().values()) {
                var renders = handler.getRenders();
                for (int i = 0; i < handler.getSlots(); i++) {
                    ItemStack shown = handler.getCosmeticStacks().getStackInSlot(i);
                    if (shown.isEmpty()) {
                        if (i >= renders.size() || !renders.get(i)) continue;
                        shown = handler.getStacks().getStackInSlot(i);
                    }
                    if (shown.is(this)) return true;
                }
            }
            return false;
        }).orElse(false);
    }

    @NotNull
    @Override
    public ICurio.SoundInfo getEquipSound(SlotContext slotContext, ItemStack stack) {
        return new ICurio.SoundInfo(SoundEvents.ARMOR_EQUIP_CHAIN, 1.0f, 1.0f);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String name = getTooltipItemName();
        String key = "tooltip.sweet_charm_o_mine." + name;
        if (effectDisabled()) {
            tooltip.add(Component.translatable(key + ".disabled").withStyle(ChatFormatting.GRAY));
            return;
        }
        tooltip.add(Component.translatable(key + ".desc", descriptionArgs(name)).withStyle(ChatFormatting.GRAY));
    }

    protected Object[] descriptionArgs(String name) {
        return new Object[0];
    }

    protected boolean effectDisabled() {
        return false;
    }

    protected String getTooltipItemName() {
        return BuiltInRegistries.ITEM.getKey(this).getPath();
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return true;
    }
}
