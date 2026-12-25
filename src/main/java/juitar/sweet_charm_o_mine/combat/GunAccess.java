package juitar.sweet_charm_o_mine.combat;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Re-enter GWR's normal ammo, durability and firing path without starting another use action. */
public interface GunAccess {
    boolean sweetCharm$fire(ItemStack stack, Player player);
}
