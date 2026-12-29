package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.BulletHitAccess;
import juitar.sweet_charm_o_mine.combat.Cocktail;
import juitar.sweet_charm_o_mine.combat.GildedCoin;
import juitar.sweet_charm_o_mine.combat.ResonantVolley;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Predicate;

@Mixin(value = BulletEntity.class, remap = false)
public abstract class BulletEntityMixin implements BulletHitAccess {
    @Shadow protected abstract void processCollision();
    @Shadow protected abstract ParticleOptions getTrailParticle();
    @Shadow(remap = true) protected abstract void onHitBlock(BlockHitResult hit);
    @Unique private Vec3 sweetCharm$traceStart;
    @Unique private Vec3 sweetCharm$traceStep;
    @Unique private Vec3 sweetCharm$impactSpeed;
    @Unique private Vec3 sweetCharm$traceEnd;
    @Unique private boolean sweetCharm$continue;
    @Unique private boolean sweetCharm$checking;
    @Unique private ResonantVolley.Impact sweetCharm$resonance;

    @Override public void sweetCharm$bindImpact(ResonantVolley.Impact impact) { sweetCharm$resonance = impact; }
    @Override public ResonantVolley.Impact sweetCharm$impact() { return sweetCharm$resonance; }

    @Override
    public void sweetCharm$blockImpact(BlockHitResult hit) {
        // Phasing rounds ignore walls in flight, but an interception does spend the round.
        var bullet = (BulletEntity) (Object) this;
        boolean phasing = bullet.noPhysics;
        bullet.noPhysics = false;
        try {
            onHitBlock(hit);
        } finally {
            bullet.noPhysics = phasing;
        }
    }

    @Inject(method = "hasHeadshot", at = @At("RETURN"))
    private void sweetCharm$rememberHeadshot(Entity target, CallbackInfoReturnable<Boolean> result) {
        if (sweetCharm$resonance != null && result.getReturnValueZ()) sweetCharm$resonance.headshot(target.getId());
    }

    @Override
    public ParticleOptions sweetCharm$trail() {
        return getTrailParticle();
    }

    @Override
    public Vec3 sweetCharm$trace(Vec3 travel) {
        BulletEntity bullet = (BulletEntity) (Object) this;
        sweetCharm$traceStart = bullet.position();
        sweetCharm$impactSpeed = bullet.getDeltaMovement();
        sweetCharm$traceEnd = sweetCharm$traceStart.add(travel);
        bullet.setDeltaMovement(travel);
        try {
            // Virtual dispatch is essential: phase, piercing and coin rounds own their collision logic.
            processCollision();
            return sweetCharm$traceEnd;
        } finally {
            sweetCharm$traceStart = sweetCharm$traceStep = sweetCharm$impactSpeed = sweetCharm$traceEnd = null;
        }
    }

    @Inject(method = "getHitResult", at = @At("HEAD"))
    private void sweetCharm$repeatRay(CallbackInfoReturnable<HitResult> cir) {
        if (sweetCharm$traceStart == null) return;
        BulletEntity bullet = (BulletEntity) (Object) this;
        // Preserve a shorter range imposed by the weapon before its first collision query.
        if (sweetCharm$traceStep == null) sweetCharm$traceStep = bullet.getDeltaMovement();
        else {
            bullet.setPos(sweetCharm$traceStart);
            bullet.setDeltaMovement(sweetCharm$traceStep);
        }
    }

    @Inject(method = "getHitResult", at = @At("RETURN"))
    private void sweetCharm$impactContext(CallbackInfoReturnable<HitResult> cir) {
        if (sweetCharm$traceStart == null) return;
        BulletEntity bullet = (BulletEntity) (Object) this;
        HitResult hit = cir.getReturnValue();
        sweetCharm$traceEnd = hit.getLocation();
        if (hit.getType() == HitResult.Type.MISS || bullet.noPhysics && hit.getType() == HitResult.Type.BLOCK) {
            sweetCharm$traceEnd = sweetCharm$traceStart.add(sweetCharm$traceStep);
            return;
        }
        // Splash, headshots and secondary shots read the actual entity position and launch speed.
        bullet.setPos(sweetCharm$traceEnd.subtract(sweetCharm$traceStep.normalize().scale(.0001)));
        bullet.setDeltaMovement(sweetCharm$impactSpeed);
    }

    @Redirect(method = "getHitResult", at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Lnet/minecraft/world/phys/EntityHitResult;"))
    private EntityHitResult sweetCharm$expandedHit(Level level, Entity projectile, Vec3 start, Vec3 end,
                                                   AABB searchBox, Predicate<Entity> filter) {
        BulletEntity bullet = (BulletEntity) (Object) this;
        double bonus = GildedCoin.radiusBonus(bullet);
        float scale = Cocktail.sizeScale(bullet);
        if (bonus > 0 || Math.abs(scale - 1.0F) > 1e-4F) {
            return GildedCoin.findEntityHit(level, projectile, start, end, searchBox, filter, bonus, scale);
        }
        return ProjectileUtil.getEntityHitResult(level, projectile, start, end, searchBox, filter);
    }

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
