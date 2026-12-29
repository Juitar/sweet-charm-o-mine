package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.GunAccess;
import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.combat.ShotEffects;
import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.items.AmmoResolver;
import juitar.sweet_charm_o_mine.registry.SweetCharmEffects;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import lykrast.gunswithoutroses.item.GunItem;
import lykrast.gunswithoutroses.item.IBullet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemCooldowns;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

@Mixin(GunItem.class)
public abstract class GunItemMixin implements GunAccess {
    @Shadow(remap = false)
    protected abstract void shoot(Level level, Player player, ItemStack gun, ItemStack ammo, IBullet bullet, boolean free);

    @Shadow(remap = false)
    protected abstract boolean findAmmoAndPlayerShoot(ItemStack gun, Player player, Level level);

    @Override
    public boolean sweetCharm$fire(ItemStack stack, Player player) {
        return findAmmoAndPlayerShoot(stack, player, player.level());
    }

    @Override
    public void sweetCharm$shootBonus(Level level, Player player, ItemStack gun, ItemStack ammo, IBullet bullet) {
        ShotEffects.volley((GunItem) (Object) this, level, player, gun, ammo, true,
                () -> shoot(level, player, gun, ammo, bullet, true));
    }

    @Redirect(method = "findAmmoAndPlayerShoot", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getProjectile(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack redirectGetProjectile(Player player, ItemStack weapon) {
        return player.level().isClientSide ? AmmoResolver.resolveAmmoPreview(weapon, player)
                : AmmoResolver.resolveAmmoForShot(weapon, player);
    }

    @Redirect(method = "findAmmoAndPlayerShoot", remap = false, at = @At(value = "INVOKE",
            target = "Llykrast/gunswithoutroses/item/GunItem;shoot(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;Llykrast/gunswithoutroses/item/IBullet;Z)V"))
    private void sweetCharm$volley(GunItem gun, Level level, Player player, ItemStack stack, ItemStack ammo,
                                   IBullet bullet, boolean free) {
        ShotEffects.volley(gun, level, player, stack, ammo, free, () -> shoot(level, player, stack, ammo, bullet, free));
    }

    @Inject(method = "shouldConsumeAmmo", at = @At("HEAD"), cancellable = true, remap = false)
    private void sweetCharm$save(ItemStack stack, LivingEntity shooter, CallbackInfoReturnable<Boolean> cir) {
        if (Performance.saveAmmo(shooter, stack)) {
            cir.setReturnValue(false);
        } else if (shooter instanceof Player player && SweetCharmItems.MAGAZINE.get().isEquippedBy(player)) {
            double chance = ShotEffects.saveRate((GunItem) (Object) this, stack, player);
            cir.setReturnValue(player.getRandom().nextDouble() >= chance);
        }
    }

    @Inject(method = "getProjectilesPerShot", at = @At("RETURN"), cancellable = true, remap = false)
    private void sweetCharm$count(ItemStack gun, LivingEntity shooter, CallbackInfoReturnable<Integer> cir) {
        cir.setReturnValue(ShotEffects.count(shooter, cir.getReturnValueI()));
    }

    @Redirect(method = "findAmmoAndPlayerShoot", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;hurtAndBreak(ILnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V"))
    private <T extends LivingEntity> void sweetCharm$saveDurability(ItemStack stack, int amount, T entity, Consumer<T> onBroken) {
        if (entity instanceof Player player && ShotEffects.consumeMagazineDurabilitySave(player)) {
            return;
        }
        stack.hurtAndBreak(amount, entity, onBroken);
    }

    @Inject(method = "getInaccuracy", at = @At("RETURN"), cancellable = true, remap = false)
    private void sweetCharm$pipeInaccuracy(ItemStack stack, LivingEntity shooter, CallbackInfoReturnable<Double> cir) {
        if (shooter == null) return;
        double base = cir.getReturnValueD();
        if (shooter.hasEffect(SweetCharmEffects.TOBACCO_HAZE.get())) base += CombatConfig.pipeInaccuracyPenalty.get();
        cir.setReturnValue(base * ShotEffects.spread(shooter, stack));
    }

    @Redirect(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemCooldowns;addCooldown(Lnet/minecraft/world/item/Item;I)V"))
    private void sweetCharm$cooldown(ItemCooldowns cooldowns, Item item, int delay,
                                     Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!CowboyHat.skip(player, stack)) {
            cooldowns.addCooldown(item, Performance.shotCooldown(player, stack, ShotEffects.cooldown(player, delay)));
        }
    }
}
