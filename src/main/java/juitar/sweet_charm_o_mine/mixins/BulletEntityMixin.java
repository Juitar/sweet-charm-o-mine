package juitar.sweet_charm_o_mine.mixins;

import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BulletEntity.class, remap = false)
public abstract class BulletEntityMixin {
    @Shadow protected abstract void processCollision();
    @Unique private boolean sweetCharm$continue;
    @Unique private boolean sweetCharm$checking;

    @Inject(method = "lambda$getHitResult$0", at = @At("RETURN"), cancellable = true)
    private static void sweetCharm$skip(BulletEntity bullet, Entity candidate, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) return;
        CompoundTag data = bullet.getPersistentData();
        if (((data.contains("scomBounces") || data.contains("scomGhostScale")) && candidate == bullet.getOwner())
                || (data.contains("scomHits") && data.getCompound("scomHits").contains(candidate.getStringUUID()))) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "shouldDespawnOnHit", at = @At("HEAD"), cancellable = true)
    private void sweetCharm$pierce(HitResult hit, CallbackInfoReturnable<Boolean> cir) {
        if (!(hit instanceof EntityHitResult entity) || !(entity.getEntity() instanceof LivingEntity target)) return;
        BulletEntity bullet = (BulletEntity) (Object) this;
        CompoundTag data = bullet.getPersistentData();
        int left = data.getInt("scomPierce");
        if (left <= 0) return;

        CompoundTag hits = data.getCompound("scomHits");
        hits.putBoolean(target.getStringUUID(), true);
        data.put("scomHits", hits);
        data.putInt("scomPierce", left - 1);
        bullet.setDamage(bullet.getDamage() + data.getDouble("scomGain"));
        sweetCharm$continue = true;
        cir.setReturnValue(false);
    }

    // GWR moves the entire velocity vector after collision. Re-check this same segment, including
    // its block hit, so neither a second target nor a wall right behind the first can be skipped.
    @Inject(method = "processCollision", at = @At("RETURN"))
    private void sweetCharm$finishSegment(CallbackInfo ci) {
        if (sweetCharm$checking || !sweetCharm$continue) return;
        sweetCharm$checking = true;
        try {
            while (sweetCharm$continue && !((BulletEntity) (Object) this).isRemoved()) {
                sweetCharm$continue = false;
                processCollision();
            }
        } finally {
            sweetCharm$checking = false;
        }
    }
}
