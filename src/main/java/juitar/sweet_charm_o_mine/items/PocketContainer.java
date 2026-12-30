package juitar.sweet_charm_o_mine.items;

import juitar.sweet_charm_o_mine.registry.SweetCharmContainers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import java.util.List;

public class PocketContainer extends AbstractContainerMenu {
    private final PocketInventory pocketInventory;
    private final ItemStack pocketStack;
    private final boolean hasSwitcher;
    private final boolean clientSide;
    private boolean handlingClick;

    public PocketContainer(int windowId, Inventory playerInventory, ItemStack pocketStack) {
        this(windowId, playerInventory, pocketStack, false);
    }

    public PocketContainer(int windowId, Inventory playerInventory, ItemStack pocketStack, boolean hasSwitcher) {
        super(SweetCharmContainers.POCKET_CONTAINER.get(), windowId);
        this.pocketStack = pocketStack;
        this.hasSwitcher = hasSwitcher;
        this.clientSide = playerInventory.player.level().isClientSide;
        
        PocketType type = ((PocketItem) pocketStack.getItem()).getPocketType();
        int expectedSize = type.getRows() * type.getColumns();
        this.pocketInventory = new PocketInventory(pocketStack, expectedSize);

        // 添加子弹口袋槽位 - 调整Y坐标偏移来匹配纹理
        int rows = type.getRows();
        int cols = type.getColumns();
        
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                this.addSlot(new Slot(pocketInventory, row * cols + col, 
                    8 + col * 18, 20 + row * 18) { // 从18改为20，向下偏移2像素
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return PocketUpgrades.canStore(stack);
                    }
                });
            }
        }

        // 添加玩家背包槽位
        int yOffset = 18 + rows * 18 + 14;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 
                    8 + col * 18, yOffset + row * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        // 防止子弹口袋被放入背包槽位（当GUI打开时）
                        return !(stack.getItem() instanceof PocketItem && ItemStack.isSameItemSameTags(stack, pocketStack));
                    }
                });
            }
        }

        // 添加玩家快捷栏
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, yOffset + 58) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    // 防止子弹口袋被放入快捷栏槽位（当GUI打开时）
                    return !(stack.getItem() instanceof PocketItem && ItemStack.isSameItemSameTags(stack, pocketStack));
                }
            });
        }
    }

    // Only the server owns the actual stack. The client receives a display copy.
    private boolean ready(Player player) {
        if (clientSide) return true;
        if (player.containerMenu != this || !stillValid(player)) return false;
        if (!pocketInventory.refresh()) return true;
        // Don't replay a click against a slot changed by another consumer.
        broadcastFullState();
        return false;
    }

    @Override
    public void broadcastChanges() {
        if (!clientSide) pocketInventory.refresh();
        super.broadcastChanges();
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        if (!ready(player)) return;
        if (type == ClickType.SWAP && (button >= 0 && button < 9 || button == 40)
                && player.getInventory().getItem(button) == pocketStack) return;
        if (slot >= 0 && slot < slots.size() && slots.get(slot).getItem() == pocketStack) return;
        var before = clientSide ? null : new PocketUpgrades.Transfer(this);
        handlingClick = true;
        try {
            super.clicked(slot, button, type, player);
        } finally {
            handlingClick = false;
            if (before != null) before.finish(this);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size() || !ready(player)) return ItemStack.EMPTY;
        var before = clientSide || handlingClick ? null : new PocketUpgrades.Transfer(this);
        var result = transfer(index);
        if (before != null) before.finish(this);
        return result;
    }

    private ItemStack transfer(int index) {
        ItemStack itemstack = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        
        if (slot != null && slot.hasItem()) {
            ItemStack itemstack1 = slot.getItem();
            itemstack = itemstack1.copy();
            
            int pocketSlots = pocketInventory.getContainerSize();
            
            // 防止子弹袋被移动
            if (itemstack1.getItem() instanceof PocketItem) {
                return ItemStack.EMPTY;
            }
            
            if (index < pocketSlots) {
                // 从口袋移动到背包
                if (!this.moveItemStackTo(itemstack1, pocketSlots, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else {
                // 从背包移动到口袋
                if (!this.moveItemStackTo(itemstack1, 0, pocketSlots, false)) {
                    return ItemStack.EMPTY;
                }
            }

            if (itemstack1.isEmpty()) {
                slot.set(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }

        return itemstack;
    }

    @Override
    public boolean stillValid(Player player) {
        return clientSide || player.isAlive() && !player.isSpectator() && pocketInventory.stillValid(player);
    }

    public PocketType getPocketType() {
        if (pocketStack.getItem() instanceof PocketItem pocketItem) {
            return pocketItem.getPocketType();
        }
        return PocketType.COPPER;
    }

    public ItemStack getPocketStack() {
        return pocketStack;
    }

    public boolean hasSwitcher() {
        return hasSwitcher;
    }

    public int pocketSize() {
        return pocketInventory.getContainerSize();
    }

    public List<ItemStack> supplies() {
        return slots.stream().map(Slot::getItem).toList();
    }

    public int craftAmmo(ServerPlayer player, ResourceLocation id, boolean bulk) {
        if (!ready(player) || !getPocketType().canCraftAmmo() || !getCarried().isEmpty()) return 0;
        var recipe = player.level().getRecipeManager().byKey(id).orElse(null);
        if (recipe == null) return 0;
        var formula = AmmoCrafting.derive(recipe, player.level().registryAccess());
        if (formula == null) return 0;
        var plan = AmmoCrafting.plan(formula, supplies(), pocketSize(), bulk);
        if (plan.batches() == 0) return 0;
        for (int i = pocketSize(); i < slots.size(); i++) {
            var slot = slots.get(i);
            if (!ItemStack.matches(slot.getItem(), plan.slots().get(i))) slot.set(plan.slots().get(i));
        }
        pocketInventory.replace(plan.slots());
        broadcastChanges();
        player.playNotifySound(SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.PLAYERS, 0.55F, 1.25F);
        return plan.batches() * formula.output().getCount();
    }

    @Override
    public void removed(Player player) {
        var before = clientSide || getCarried().isEmpty() ? null : new PocketUpgrades.Transfer(this);
        super.removed(player);
        if (before != null) before.finish(this);
    }

    // 内部类：基于GunsWithoutRoses的BulletBagContainer实现
    private static class PocketInventory extends SimpleContainer {
        private static final String TAG = "Inventory";
        private final ItemStack stack;
        private boolean updating;
        private ListTag snapshot;

        public PocketInventory(ItemStack stack, int expectedSize) {
            super(expectedSize);
            this.stack = stack;
            refresh();
        }

        // External ammo consumers may mutate the same ListTag in place.
        boolean refresh() {
            var tag = stack.getTag();
            ListTag current = tag == null ? new ListTag() : tag.getList(TAG, Tag.TAG_COMPOUND);
            if (current.equals(snapshot)) return false;
            updating = true;
            try {
                for (int i = 0; i < getContainerSize(); i++) {
                    setItem(i, i < current.size() ? ItemStack.of(current.getCompound(i)) : ItemStack.EMPTY);
                }
                snapshot = current.copy();
            } finally {
                updating = false;
            }
            return true;
        }

        void replace(List<ItemStack> items) {
            updating = true;
            try {
                for (int i = 0; i < getContainerSize(); i++) setItem(i, items.get(i));
            } finally {
                updating = false;
            }
            setChanged();
        }

        @Override
        public boolean canPlaceItem(int index, ItemStack stack) {
            return PocketUpgrades.canStore(stack);
        }

        @Override
        public boolean stillValid(Player player) {
            return !stack.isEmpty() && (player.getMainHandItem() == stack || player.getOffhandItem() == stack
                    || BulletManager.getEquippedPockets(player).stream().anyMatch(pocket -> pocket == stack));
        }

        @Override
        public void setChanged() {
            if (updating) return;
            super.setChanged();
            // 保存到NBT
            ListTag list = new ListTag();
            for (int i = 0; i < getContainerSize(); i++) {
                list.add(getItem(i).save(new CompoundTag()));
            }
            stack.getOrCreateTag().put(TAG, list);
            snapshot = list.copy();
        }
    }
}
