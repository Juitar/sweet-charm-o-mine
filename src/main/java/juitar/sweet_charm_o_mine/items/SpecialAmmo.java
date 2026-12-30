package juitar.sweet_charm_o_mine.items;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** GWRE uses plain items for these two guns. Keep them out of the normal bullet selector. */
public final class SpecialAmmo {
    public static final ResourceLocation SKULL = ResourceLocation.fromNamespaceAndPath("gwrexpansions", "skull");
    public static final ResourceLocation CORE = ResourceLocation.fromNamespaceAndPath("gwrexpansions", "obsidian_core");

    private SpecialAmmo() {}

    static boolean isSpecial(ItemStack stack) {
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return SKULL.equals(key) || CORE.equals(key);
    }

    static ItemStack template(ResourceLocation id) {
        var item = ForgeRegistries.ITEMS.getValue(id);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    public static ItemStack fallback(Player player, ItemStack original, ResourceLocation id) {
        if (!original.isEmpty() && id.equals(ForgeRegistries.ITEMS.getKey(original.getItem()))) return original;
        ItemStack ammo = template(id);
        return !ammo.isEmpty() && BulletManager.getBulletCount(player, ammo) > 0 ? ammo : original;
    }

    // Only the fallback is a detached stack. A real inventory or offhand stack keeps GWRE's normal cost.
    public static void consume(Player player, ItemStack stack, int amount) {
        if (player.getOffhandItem() == stack || player.getInventory().items.contains(stack)) {
            stack.shrink(amount);
        } else {
            BulletManager.consumeBullets(player, stack, amount);
        }
    }

    public static int pocketSkulls(Player player) {
        var skull = template(SKULL);
        return skull.isEmpty() ? 0 : BulletManager.getBulletCount(player, skull);
    }

    public static boolean consumeSkulls(Player player, int amount, int inPocket) {
        var skull = template(SKULL);
        int fromPocket = Math.min(amount, inPocket);
        int remaining = amount - fromPocket;
        var inventory = player.getInventory();
        int available = player.getOffhandItem().is(skull.getItem()) ? player.getOffhandItem().getCount() : 0;
        for (var stack : inventory.items) {
            if (stack.is(skull.getItem())) available += stack.getCount();
        }
        if (available < remaining || !BulletManager.consumeBullets(player, skull, fromPocket)) return false;
        for (var stack : inventory.items) {
            if (remaining == 0) break;
            if (stack.is(skull.getItem())) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        if (remaining > 0) player.getOffhandItem().shrink(remaining);
        return true;
    }
}
