package juitar.sweet_charm_o_mine.mixins;

import lykrast.gunswithoutroses.entity.PiercingBulletEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Amethyst rounds already handle hit filtering, collision loops, and despawning themselves.
@Mixin(value = PiercingBulletEntity.class, remap = false)
public abstract class PiercingBulletMixin {
    @Inject(method = "shouldDespawnOnHit", at = @At("HEAD"))
    private void sweetCharm$gain(HitResult hit, CallbackInfoReturnable<Boolean> cir) {
        if (hit instanceof EntityHitResult entity && entity.getEntity() instanceof LivingEntity) {
            PiercingBulletEntity bullet = (PiercingBulletEntity) (Object) this;
            double gain = bullet.getPersistentData().getDouble("scomGain");
            if (gain > 0) bullet.setDamage(bullet.getDamage() + gain);
        }
    }
}
