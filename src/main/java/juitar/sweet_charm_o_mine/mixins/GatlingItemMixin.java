package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.items.AmmoResolver;
import juitar.sweet_charm_o_mine.combat.ShotEffects;
import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.combat.GunAccess;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.world.entity.LivingEntity;
import lykrast.gunswithoutroses.item.GatlingItem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 拦截 GatlingItem.use() 中的 player.getProjectile() 调用，
 * 让加特林在判断"是否有弹药"时也能检测到 Curios 子弹口袋。
 *
 * GatlingItem 覆写了 use()，在里面独立调用 player.getProjectile()
 * 来判断是否有弹药，该调用不经过 findAmmoAndPlayerShoot，
 * 因此 GunItemMixin 的 @Redirect 无法覆盖到这里。
 */
@Mixin(GatlingItem.class)
public class GatlingItemMixin {

    @Inject(method = "onUseTick", at = @At("HEAD"), cancellable = true)
    private void sweetCharm$reserves(Level level, LivingEntity user, ItemStack stack, int ticks, CallbackInfo ci) {
        if (user instanceof Player player && CowboyHat.gatlingTick(player, stack, stack.getUseDuration() - ticks)) {
            ci.cancel();
        }
    }

    @Redirect(method = "onUseTick", at = @At(value = "INVOKE",
            target = "Llykrast/gunswithoutroses/item/GatlingItem;getUseDuration(Lnet/minecraft/world/item/ItemStack;)I"))
    private int sweetCharm$elapsed(GatlingItem gun, ItemStack stack, Level level, LivingEntity user, ItemStack held, int ticks) {
        return gun.getUseDuration(stack) - CowboyHat.gatlingOffset((Player) user, held);
    }

    @Redirect(method = "onUseTick", at = @At(value = "INVOKE", remap = false,
            target = "Llykrast/gunswithoutroses/item/GatlingItem;findAmmoAndPlayerShoot(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;)Z"))
    private boolean sweetCharm$fired(GatlingItem gun, ItemStack stack, Player player, Level level) {
        boolean fired = ((GunAccess) gun).sweetCharm$fire(stack, player);
        if (fired) CowboyHat.gatlingShot(player, stack);
        return fired;
    }

    @Redirect(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getProjectile(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack redirectGetProjectileInUse(Player player, ItemStack weapon) {
        return AmmoResolver.resolveAmmoPreview(weapon, player);
    }

    @Redirect(method = "onUseTick", at = @At(value = "INVOKE", remap = false,
            target = "Llykrast/gunswithoutroses/item/GatlingItem;getFireDelayFractional(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;)D"))
    private double sweetCharm$delay(GatlingItem gun, ItemStack stack, LivingEntity user) {
        return gun.getFireDelayFractional(stack, user) * ShotEffects.delayFactor(user);
    }
}
