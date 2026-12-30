package juitar.sweet_charm_o_mine.items;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.item.IBullet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class PocketUpgrades {
    // A stack deliberately taken out stays out. Newly merged rounds are still eligible.
    private static final Map<ItemStack, Integer> WITHDRAWN = new WeakHashMap<>();

    private PocketUpgrades() {}

    public static boolean canStore(ItemStack stack) {
        if (stack.isEmpty() || stack.getItem() instanceof PocketItem) return false;
        if (stack.getItem() instanceof IBullet bullet) {
            return bullet.hasAmmo(stack) && !bullet.hasDelegate(stack, null);
        }
        return SpecialAmmo.isSpecial(stack);
    }

    // A pickup while the screen is open is already present before the next click.
    // Only actual withdrawals and previously protected rounds follow the cursor.
    static final class Transfer {
        private final ItemStack[] before;
        private final int[] reserved;

        private static ItemStack at(PocketContainer menu, int i) {
            return i == menu.slots.size() ? menu.getCarried() : menu.getSlot(i).getItem();
        }

        Transfer(PocketContainer menu) {
            before = new ItemStack[menu.slots.size() + 1];
            reserved = new int[before.length];
            for (int i = 0; i < before.length; i++) {
                var stack = at(menu, i);
                before[i] = canStore(stack) ? stack.copy() : ItemStack.EMPTY;
                reserved[i] = i < menu.pocketSize() ? before[i].getCount()
                        : Math.min(before[i].getCount(), WITHDRAWN.getOrDefault(stack, 0));
            }
        }

        void finish(PocketContainer menu) {
            int[] gained = new int[before.length];
            for (int i = 0; i < before.length; i++) {
                var now = at(menu, i);
                int kept = ItemStack.isSameItemSameTags(before[i], now)
                        ? Math.min(before[i].getCount(), now.getCount()) : 0;
                int stayed = Math.min(kept, reserved[i]);
                reserved[i] -= stayed;
                if (i < menu.pocketSize() || !canStore(now)) continue;
                gained[i] = now.getCount() - kept;
                if (stayed > 0) WITHDRAWN.put(now, stayed);
                else WITHDRAWN.remove(now);
            }
            for (int i = menu.pocketSize(); i < gained.length; i++) {
                if (gained[i] == 0) continue;
                var now = at(menu, i);
                for (int from = 0; from < reserved.length && gained[i] > 0; from++) {
                    if (reserved[from] == 0 || !ItemStack.isSameItemSameTags(before[from], now)) continue;
                    int moved = Math.min(gained[i], reserved[from]);
                    WITHDRAWN.merge(now, moved, Integer::sum);
                    gained[i] -= moved;
                    reserved[from] -= moved;
                }
            }
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player
                && player.tickCount % 5 == 0) collect(player);
    }

    public static void collect(ServerPlayer player) {
        if (player.isSpectator() || !player.isAlive() || player.containerMenu instanceof PocketContainer) return;
        var pockets = BulletManager.getEquippedPockets(player);
        pockets.removeIf(stack -> !((PocketItem) stack.getItem()).getPocketType().autoCollects());
        if (pockets.isEmpty()) return;

        var inventory = player.getInventory();
        BulletManager.Deposit deposit = null;
        boolean changed = false;
        for (int i = 0; i < inventory.items.size(); i++) {
            ItemStack stack = inventory.items.get(i);
            if (!canStore(stack)) continue;
            int reserved = WITHDRAWN.getOrDefault(stack, 0);
            if (stack.getCount() <= reserved) {
                if (stack.getCount() < reserved) WITHDRAWN.put(stack, stack.getCount());
                continue;
            }
            if (deposit == null) deposit = new BulletManager.Deposit(pockets);
            int moved = deposit.insert(stack, stack.getCount() - reserved);
            if (moved > 0) {
                stack.shrink(moved);
                if (stack.isEmpty()) inventory.items.set(i, ItemStack.EMPTY);
                changed = true;
            }
        }
        if (changed) {
            deposit.save();
            inventory.setChanged();
        }
    }
}
