package juitar.sweet_charm_o_mine.items;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public class BulletManager {
    public static final String DEDICATED_POCKET_SLOT = "bulletpocket";
    
    /**
     * 检查玩家是否佩戴了子弹口袋
     */
    public static boolean hasEquippedPocket(Player player) {
        return !getEquippedPockets(player).isEmpty();
    }
    
    /**
     * 获取玩家优先使用的子弹口袋
     */
    public static Optional<ItemStack> getEquippedPocket(Player player) {
        List<ItemStack> pockets = getEquippedPockets(player);
        return pockets.isEmpty() ? Optional.empty() : Optional.of(pockets.get(0));
    }

    /**
     * 获取玩家佩戴的所有子弹口袋。专用bulletpocket槽优先，其余Curios槽作为同一弹药池继续查询。
     */
    public static List<ItemStack> getEquippedPockets(Player player) {
        return CuriosApi.getCuriosInventory(player).map(handler -> {
            List<ItemStack> pockets = new ArrayList<>();
            var curios = handler.getCurios();
            addPockets(pockets, curios.get(DEDICATED_POCKET_SLOT));

            List<String> slotIds = new ArrayList<>(curios.keySet());
            slotIds.remove(DEDICATED_POCKET_SLOT);
            Collections.sort(slotIds);
            for (String slotId : slotIds) {
                addPockets(pockets, curios.get(slotId));
            }

            return pockets;
        }).orElseGet(ArrayList::new);
    }

    private static void addPockets(List<ItemStack> pockets, ICurioStacksHandler stacksHandler) {
        if (stacksHandler == null) {
            return;
        }

        for (int i = 0; i < stacksHandler.getSlots(); i++) {
            ItemStack stack = stacksHandler.getStacks().getStackInSlot(i);
            if (stack.getItem() instanceof PocketItem) {
                pockets.add(stack);
            }
        }
    }

    public static List<PocketItem.AmmoEntry> getDistinctAmmoEntries(Player player) {
        List<PocketItem.AmmoEntry> entries = new ArrayList<>();
        for (ItemStack pocket : getEquippedPockets(player)) {
            for (PocketItem.AmmoEntry pocketEntry : PocketItem.getDistinctAmmoEntries(pocket)) {
                PocketItem.AmmoEntry existing = null;
                for (PocketItem.AmmoEntry entry : entries) {
                    if (ItemStack.isSameItemSameTags(entry.stack(), pocketEntry.stack())) {
                        existing = entry;
                        break;
                    }
                }

                if (existing == null) {
                    entries.add(new PocketItem.AmmoEntry(pocketEntry.stack().copy(), pocketEntry.count()));
                } else {
                    existing.addCount(pocketEntry.count());
                }
            }
        }
        return entries;
    }

    public static ItemStack getSelectedAmmoTemplate(Player player) {
        List<ItemStack> pockets = getEquippedPockets(player);
        for (ItemStack pocket : pockets) {
            ItemStack selected = PocketItem.getSelectedAmmoTemplate(pocket);
            if (!selected.isEmpty() && getBulletCount(player, selected) > 0) {
                return selected;
            }
        }
        return ItemStack.EMPTY;
    }

    public static Optional<ItemStack> getActivePocket(Player player) {
        List<ItemStack> pockets = getEquippedPockets(player);
        ItemStack selected = getSelectedAmmoTemplate(player);
        for (ItemStack pocket : pockets) {
            if (selected.isEmpty() ? !PocketItem.resolveSelectedAmmo(pocket, false).isEmpty()
                    : PocketItem.getAmmoCount(pocket, selected) > 0) {
                return Optional.of(pocket);
            }
        }

        return pockets.isEmpty() ? Optional.empty() : Optional.of(pockets.get(0));
    }

    public static Optional<ItemStack> getAdjacentPocket(Player player, ItemStack currentPocket, int direction) {
        List<ItemStack> pockets = getManageablePockets(player, currentPocket);
        if (pockets.isEmpty()) {
            return Optional.empty();
        }
        if (pockets.size() == 1 || currentPocket.isEmpty()) {
            return Optional.of(pockets.get(0));
        }

        int currentIndex = -1;
        for (int i = 0; i < pockets.size(); i++) {
            if (pockets.get(i) == currentPocket) {
                currentIndex = i;
                break;
            }
        }

        int nextIndex = currentIndex < 0
                ? 0
                : Math.floorMod(currentIndex + (direction < 0 ? -1 : 1), pockets.size());
        return Optional.of(pockets.get(nextIndex));
    }

    public static int getManageablePocketCount(Player player, ItemStack currentPocket) {
        return getManageablePockets(player, currentPocket).size();
    }

    private static List<ItemStack> getManageablePockets(Player player, ItemStack currentPocket) {
        List<ItemStack> pockets = new ArrayList<>(getEquippedPockets(player));
        addManageablePocket(pockets, player.getMainHandItem());
        addManageablePocket(pockets, player.getOffhandItem());
        addManageablePocket(pockets, currentPocket);
        return pockets;
    }

    private static void addManageablePocket(List<ItemStack> pockets, ItemStack stack) {
        if (!stack.isEmpty() && stack.getItem() instanceof PocketItem && !containsPocketReference(pockets, stack)) {
            pockets.add(stack);
        }
    }

    private static boolean containsPocketReference(List<ItemStack> pockets, ItemStack target) {
        for (ItemStack pocket : pockets) {
            if (pocket == target) {
                return true;
            }
        }
        return false;
    }

    public static ItemStack cycleSelectedAmmo(Player player, int direction) {
        ItemStack next = PocketItem.cycleAmmo(getDistinctAmmoEntries(player), getSelectedAmmoTemplate(player), direction);
        setSelectedAmmoTemplate(getEquippedPockets(player), next);
        return next;
    }

    private static void setSelectedAmmoTemplate(List<ItemStack> pockets, ItemStack ammoStack) {
        for (ItemStack pocket : pockets) {
            PocketItem.setSelectedAmmoTemplate(pocket, ammoStack);
        }
    }

    public static ItemStack normalizeSelectedAmmo(Player player) {
        List<ItemStack> pockets = getEquippedPockets(player);
        ItemStack selected = getSelectedAmmoTemplate(player);
        if (!selected.isEmpty()) {
            setSelectedAmmoTemplate(pockets, selected);
        }
        return selected;
    }
    
    // Keep empty slots in place. Auto-collection must not rearrange a manually organized pocket.
    private static List<ItemStack> getPocketItems(ItemStack pocket) {
        List<ItemStack> items = new ArrayList<>();
        CompoundTag tag = pocket.getTag();
        if (tag != null) {
            ListTag contents = tag.getList("Inventory", Tag.TAG_COMPOUND);
            for (int i = 0; i < contents.size(); i++) items.add(ItemStack.of(contents.getCompound(i)));
        }
        return items;
    }

    private static void savePocketItems(ItemStack pocket, List<ItemStack> items) {
        ListTag contents = new ListTag();
        for (ItemStack item : items) contents.add(item.save(new CompoundTag()));
        pocket.getOrCreateTag().put("Inventory", contents);
    }

    // GWRE checks its special ammunition by item even when a skull or core was renamed.
    private static boolean matches(ItemStack stack, ItemStack template) {
        return !stack.isEmpty() && stack.is(template.getItem())
                && (ItemStack.isSameItemSameTags(stack, template) || SpecialAmmo.isSpecial(template));
    }

    public static boolean consumeBullets(Player player, ItemStack bulletType, int amount) {
        if (amount < 0 || getBulletCount(player, bulletType) < amount) return false;
        int remaining = amount;
        for (ItemStack pocket : getEquippedPockets(player)) {
            if (remaining == 0) break;
            List<ItemStack> items = getPocketItems(pocket);
            int before = remaining;
            for (ItemStack stack : items) {
                if (remaining == 0) break;
                if (!matches(stack, bulletType)) continue;
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
            if (remaining < before) savePocketItems(pocket, items);
        }
        return remaining == 0;
    }

    public static int addBullets(Player player, ItemStack bulletStack) {
        if (!PocketUpgrades.canStore(bulletStack)) return 0;
        var deposit = new Deposit(getEquippedPockets(player));
        int moved = deposit.insert(bulletStack, bulletStack.getCount());
        deposit.save();
        return moved;
    }

    /** Decode each pocket once for a whole inventory sweep, then save only changed pockets. */
    static final class Deposit {
        private final List<ItemStack> pockets;
        private final List<List<ItemStack>> contents;
        private final boolean[] changed;

        Deposit(List<ItemStack> pockets) {
            this.pockets = pockets;
            this.contents = pockets.stream().map(BulletManager::getPocketItems).toList();
            this.changed = new boolean[pockets.size()];
        }

        int insert(ItemStack ammo, int amount) {
            int left = amount;
            for (int p = 0; p < pockets.size() && left > 0; p++) {
                for (ItemStack stack : contents.get(p)) {
                    if (left == 0) break;
                    if (!ItemStack.isSameItemSameTags(stack, ammo)) continue;
                    int moved = Math.min(left, stack.getMaxStackSize() - stack.getCount());
                    if (moved <= 0) continue;
                    stack.grow(moved);
                    left -= moved;
                    changed[p] = true;
                }
            }
            for (int p = 0; p < pockets.size() && left > 0; p++) {
                var items = contents.get(p);
                int size = ((PocketItem) pockets.get(p).getItem()).getSlotCount();
                for (int i = 0; i < size && left > 0; i++) {
                    if (i < items.size() && !items.get(i).isEmpty()) continue;
                    int moved = Math.min(left, ammo.getMaxStackSize());
                    var split = ammo.copyWithCount(moved);
                    if (i == items.size()) items.add(split);
                    else items.set(i, split);
                    left -= moved;
                    changed[p] = true;
                }
            }
            return amount - left;
        }

        void save() {
            for (int p = 0; p < pockets.size(); p++) {
                if (changed[p]) savePocketItems(pockets.get(p), contents.get(p));
            }
        }
    }

    public static int getBulletCount(Player player, ItemStack bulletType) {
        int count = 0;
        for (ItemStack pocket : getEquippedPockets(player)) {
            for (ItemStack stack : getPocketItems(pocket)) {
                if (matches(stack, bulletType)) count += stack.getCount();
            }
        }
        return count;
    }
}
