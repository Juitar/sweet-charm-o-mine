package juitar.sweet_charm_o_mine.combat;

import lykrast.gunswithoutroses.item.GunItem;
import lykrast.gunswithoutroses.item.IBullet;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Re-enter GWR's normal ammo, durability and firing path without starting another use action. */
public interface GunAccess {
    boolean sweetCharm$fire(ItemStack stack, Player player);

    void sweetCharm$shootBonus(Level level, Player player, ItemStack gun, ItemStack ammo, IBullet bullet);

    static double paperDamage(GunItem gun, ItemStack stack, ItemStack ammo) {
        double bullet = ammo.getItem() instanceof BulletPaperAccess access ? access.sweetCharm$paperDamage() : 5.0;
        double perShot = Math.max(0.0, bullet + gun.getBonusDamage(stack, null)) * gun.getDamageMultiplier(stack, null);
        int count = Math.max(1, gun.getProjectilesPerShot(stack, null));
        return perShot * count;
    }
}
