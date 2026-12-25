package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.items.AmmoResolver;
import juitar.sweet_charm_o_mine.combat.ShotEffects;
import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.combat.GunAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.LivingEntity;
import lykrast.gunswithoutroses.item.BurstGunItem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 拦截 BurstGunItem.use() 中的 player.getProjectile() 预检，
 * 让 burst 类枪械在开始使用前也能检测 Curios 子弹口袋。
 */
@Mixin(BurstGunItem.class)
public class BurstGunItemMixin {

    @Redirect(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getProjectile(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack redirectGetProjectileInUse(Player player, ItemStack weapon) {
        return AmmoResolver.resolveAmmoPreview(weapon, player);
    }

    @Redirect(method = "onUseTick", at = @At(value = "INVOKE", remap = false,
            target = "Llykrast/gunswithoutroses/item/BurstGunItem;findAmmoAndPlayerShoot(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;)Z"))
    private boolean sweetCharm$burst(BurstGunItem gun, ItemStack stack, Player player, Level level) {
        boolean fired = ((GunAccess) gun).sweetCharm$fire(stack, player);
        if (fired) CowboyHat.burstShot(player, stack);
        return fired;
    }

    @Redirect(method = "releaseUsing", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/Item;I)V"))
    private void sweetCharm$release(ItemCooldowns cooldowns, Item item, int delay,
                                    ItemStack stack, Level level, LivingEntity user, int ticks) {
        sweetCharm$finish(cooldowns, item, delay, stack, level, user);
    }

    @Redirect(method = "finishUsingItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/Item;I)V"))
    private void sweetCharm$finish(ItemCooldowns cooldowns, Item item, int delay,
                                   ItemStack stack, Level level, LivingEntity user) {
        Player player = (Player) user;
        if (!CowboyHat.finishBurst(player, stack)) cooldowns.addCooldown(item, ShotEffects.cooldown(player, delay));
    }
}
