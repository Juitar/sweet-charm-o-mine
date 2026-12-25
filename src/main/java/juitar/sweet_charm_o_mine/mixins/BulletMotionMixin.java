package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.FlightRange;
import juitar.sweet_charm_o_mine.combat.Orbit;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.ENDER_HALO;

@Mixin(BulletEntity.class)
public abstract class BulletMotionMixin extends Projectile implements Orbit, FlightRange {
    @Unique private static final double SWEET_CHARM_GRAVITY_FACTOR = .7;
    @Unique private static final EntityDataAccessor<Integer> SWEET_CHARM_SLOT =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.INT);
    @Unique private static final EntityDataAccessor<Float> SWEET_CHARM_LIFT =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.FLOAT);
    @Unique private static final EntityDataAccessor<Float> SWEET_CHARM_ORBIT_HEIGHT =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.FLOAT);
    @Unique private static final EntityDataAccessor<Float> SWEET_CHARM_RANGE =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.FLOAT);
    @Unique private double sweetCharm$left = -1;
    @Unique private float sweetCharm$lastRange = -1;
    @Unique private double sweetCharm$bounceDistance;
    @Unique private double sweetCharm$orbitVelocity;
    @Unique private int sweetCharm$pending = -1;
    @Unique private Vec3 sweetCharm$fullMotion;
    @Unique private Vec3 sweetCharm$traceMotion;
    @Unique private boolean sweetCharm$bounced;

    protected BulletMotionMixin(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void sweetCharm$defineSlot(CallbackInfo ci) {
        entityData.define(SWEET_CHARM_SLOT, -1);
        entityData.define(SWEET_CHARM_LIFT, 0F);
        entityData.define(SWEET_CHARM_ORBIT_HEIGHT, 0F);
        entityData.define(SWEET_CHARM_RANGE, -1F);
    }

    @Override
    public void sweetCharm$setFlightRange(double distance) {
        sweetCharm$left = distance;
        getPersistentData().putDouble("scomFlightLeft", distance);
        entityData.set(SWEET_CHARM_RANGE, (float) distance);
    }

    // GWR normally drops projectiles under 0.1 blocks/tick or after 100 ticks.
    // Let slow rounds reach their cap while retaining a timeout for obstructed shots.
    @ModifyConstant(method = "tick", constant = @Constant(doubleValue = 0.01D))
    private double sweetCharm$minimumSpeedSquared(double original) {
        return sweetCharm$left < 0 ? original : 1e-8;
    }

    @ModifyConstant(method = "tick", constant = @Constant(intValue = 100))
    private int sweetCharm$maxFlightTicks(int original) {
        return sweetCharm$left < 0 ? original : (int) Math.ceil(original / sinkerSpeed.fraction());
    }

    @Override
    public int sweetCharm$slot() {
        return entityData.get(SWEET_CHARM_SLOT);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void sweetCharm$flight(CallbackInfo ci) {
        int slot = sweetCharm$slot();
        if (slot >= 0) {
            ci.cancel();
            if (!(getOwner() instanceof Player owner) || !owner.isAlive() || owner.isRemoved()
                    || owner.isSpectator() || owner.level() != level() || slot >= orbitCapacity.count()
                    || !level().isClientSide && !ENDER_HALO.get().isEquippedBy(owner)) {
                if (!level().isClientSide) discard();
                return;
            }
            super.tick();
            sweetCharm$orbitTick(owner, Orbit.position(owner, slot));
            return;
        }
        if (level().isClientSide) {
            // Predict between spawn and real bounces without sending a distance packet every tick.
            float range = entityData.get(SWEET_CHARM_RANGE);
            if (range != sweetCharm$lastRange) {
                sweetCharm$lastRange = range;
                sweetCharm$left = range;
            }
            if (sweetCharm$left == 0) ci.cancel();
            else if (sweetCharm$left > 0) setDeltaMovement(FlightRange.clip(getDeltaMovement(), sweetCharm$left));
            return;
        }
        if (getPersistentData().getBoolean("scomInOrbit")) {
            discard(); // A saved or unloaded ring cannot outlive its player session.
            ci.cancel();
            return;
        }
        sweetCharm$bounced = false;
        sweetCharm$pending = -1;
        sweetCharm$fullMotion = null;
        if (entityData.get(SWEET_CHARM_LIFT) == 0F && getPersistentData().contains("scomHopLift")) {
            entityData.set(SWEET_CHARM_LIFT, getPersistentData().getFloat("scomHopLift"));
        }
        if (sweetCharm$left >= 0) {
            // Apply the same cap to all collision traces, including repeated piercing checks.
            // Resolve orbit eligibility only after the final segment survives its collisions.
            if (sweetCharm$left == 0) {
                sweetCharm$rangeEnd();
                ci.cancel();
            } else if (getDeltaMovement().lengthSqr() > sweetCharm$left * sweetCharm$left) {
                sweetCharm$fullMotion = getDeltaMovement();
                sweetCharm$traceMotion = FlightRange.clip(sweetCharm$fullMotion, sweetCharm$left);
            }
            return;
        }
        if (!getPersistentData().getBoolean("scomEnderHalo") || !(getOwner() instanceof Player owner)) return;
        double part = Orbit.crossing(position().subtract(owner.getEyePosition()), getDeltaMovement(), captureRange.get());
        if (part < 0) return;
        getPersistentData().remove("scomEnderHalo");
        if (!ENDER_HALO.get().isEquippedBy(owner)) return;
        sweetCharm$pending = Orbit.freeSlot(owner);
        if (sweetCharm$pending < 0) return;
        // Clip only collision detection. Hits inside the range still take priority over capture.
        if (part == 0) {
            sweetCharm$capture(owner);
            ci.cancel();
        } else {
            sweetCharm$fullMotion = getDeltaMovement();
            sweetCharm$traceMotion = sweetCharm$fullMotion.scale(part);
        }
    }

    @Unique
    private void sweetCharm$orbitTick(Player owner, Vec3 ring) {
        float height = entityData.get(SWEET_CHARM_ORBIT_HEIGHT);
        if (level().isClientSide) {
            setPos(ring.add(0, height, 0));
            return;
        }
        // Don't sweep the shield through a teleport or let a round fall away over a cliff.
        if (position().distanceToSqr(ring.add(0, height, 0)) > 36) {
            sweetCharm$orbitVelocity = 0;
            entityData.set(SWEET_CHARM_ORBIT_HEIGHT, 0F);
            setPos(ring);
            return;
        }
        Vec3 next = ring;
        BlockHitResult surface = null;
        float lift = entityData.get(SWEET_CHARM_LIFT);
        if (lift > 0 && !noPhysics && getPersistentData().getInt("scomBounces") > 0) {
            double y = ring.y + height + sweetCharm$orbitVelocity;
            sweetCharm$orbitVelocity -= SWEET_CHARM_GRAVITY_FACTOR * lift;
            next = new Vec3(ring.x, Math.max(owner.getY() - .5, y), ring.z);
            BlockHitResult block = level().clip(new ClipContext(position(), next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (block.getType() == HitResult.Type.BLOCK && !block.isInside()
                    && block.getDirection().getAxis().isVertical()
                    && Orbit.visible(owner, block.getLocation().add(0, block.getDirection().getStepY() * .001, 0))) {
                surface = block;
                next = block.getLocation();
            } else if (y < owner.getY() - .5 || block.getType() == HitResult.Type.BLOCK) {
                // No reachable floor. Keep the original orbit without manufacturing a block hit.
                next = ring;
                sweetCharm$orbitVelocity = 0;
            }
        }
        setDeltaMovement(next.subtract(position()));
        var hit = Orbit.contact(owner, this, next);
        if (hit != null && !ForgeEventFactory.onProjectileImpact(this, hit)) {
            onHit(hit);
            discard(); // Even a piercing round is spent by the first shield contact.
            return;
        }
        if (surface != null && !ForgeEventFactory.onProjectileImpact(this, surface)) {
            // Reuse the normal ammo callbacks and bounce counter exactly once per real impact.
            onHit(surface);
            if (isRemoved()) return;
            sweetCharm$orbitVelocity = getDeltaMovement().y;
        } else {
            setPos(next);
        }
        entityData.set(SWEET_CHARM_ORBIT_HEIGHT, (float) (getY() - ring.y));
    }

    @Inject(method = "getHitResult", at = @At("HEAD"), remap = false)
    private void sweetCharm$limitTrace(CallbackInfoReturnable<HitResult> cir) {
        if (sweetCharm$fullMotion != null) setDeltaMovement(sweetCharm$traceMotion);
    }

    @Inject(method = "getHitResult", at = @At("RETURN"), remap = false)
    private void sweetCharm$restoreSpeed(CallbackInfoReturnable<HitResult> cir) {
        if (sweetCharm$fullMotion != null) setDeltaMovement(sweetCharm$fullMotion);
    }

    // Projectile.onHit has already dispatched onHitBlock and the ammo's onBlockHit exactly once.
    // Only suppress GWR's final removal, including for piercing ammo that overrides its predicate.
    @Inject(method = "onHit", at = @At(value = "INVOKE", remap = false,
            target = "Llykrast/gunswithoutroses/entity/BulletEntity;shouldDespawnOnHit(Lnet/minecraft/world/phys/HitResult;)Z"),
            cancellable = true)
    private void sweetCharm$bounce(HitResult hit, CallbackInfo ci) {
        if (!(level() instanceof ServerLevel server) || !(hit instanceof BlockHitResult block)
                || block.isInside() || noPhysics || isRemoved()) return;
        float lift = entityData.get(SWEET_CHARM_LIFT);
        int left = getPersistentData().getInt("scomBounces");
        if (lift <= 0 || left <= 0) return;
        Direction face = block.getDirection();
        Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
        Vec3 speed = getDeltaMovement();
        double toward = speed.dot(normal);
        if (toward >= 0) return;
        // Only the floor supplies lift. A wall or ceiling mirrors the normal component.
        if (sweetCharm$left >= 0 && sweetCharm$slot() < 0) {
            sweetCharm$bounceDistance = position().distanceTo(hit.getLocation());
        }
        setPos(hit.getLocation().add(normal.scale(0.001)));
        setDeltaMovement(face == Direction.UP ? new Vec3(speed.x, lift, speed.z)
                : speed.subtract(normal.scale(2 * toward)));
        getPersistentData().putInt("scomBounces", left - 1);
        if (sweetCharm$slot() < 0) {
            if (sweetCharm$pending >= 0) getPersistentData().putBoolean("scomEnderHalo", true);
            sweetCharm$bounced = true;
            hasImpulse = true;
            server.getChunkSource().broadcast(this, new ClientboundTeleportEntityPacket(this));
        }
        server.sendParticles(ParticleTypes.ITEM_SLIME, getX(), getY(), getZ(), 4, .08, .08, .08, .03);
        ci.cancel();
    }

    @Inject(method = "move()V", at = @At("TAIL"), remap = false)
    private void sweetCharm$gravity(CallbackInfo ci) {
        float lift = entityData.get(SWEET_CHARM_LIFT);
        // Four ticks per arc on level ground. The final hop must still come back down.
        if (lift > 0 && !noPhysics && !isRemoved()) {
            setDeltaMovement(getDeltaMovement().add(0, -SWEET_CHARM_GRAVITY_FACTOR * lift, 0));
        }
    }

    @Inject(method = "move()V", at = @At("HEAD"), cancellable = true, remap = false)
    private void sweetCharm$endSegment(CallbackInfo ci) {
        if (sweetCharm$left >= 0 && !isRemoved()) {
            Vec3 motion = getDeltaMovement();
            double travelled = sweetCharm$bounced ? sweetCharm$bounceDistance : motion.length();
            double before = sweetCharm$left;
            sweetCharm$left = FlightRange.spend(before, travelled);
            if (sweetCharm$left == 0) {
                if (!sweetCharm$bounced) setPos(position().add(FlightRange.clip(motion, before)));
                if (!level().isClientSide) sweetCharm$rangeEnd();
                ci.cancel();
                return;
            }
            if (!level().isClientSide) {
                if (sweetCharm$bounced) sweetCharm$setFlightRange(sweetCharm$left);
                else getPersistentData().putDouble("scomFlightLeft", sweetCharm$left);
            }
        }
        if (sweetCharm$bounced) ci.cancel();
        else if (sweetCharm$pending >= 0 && !isRemoved() && getOwner() instanceof Player owner) {
            sweetCharm$capture(owner);
            ci.cancel();
        }
    }

    @Unique
    private void sweetCharm$rangeEnd() {
        sweetCharm$left = -1;
        getPersistentData().remove("scomFlightLeft");
        if (getPersistentData().getBoolean("scomEnderHalo") && getOwner() instanceof Player owner
                && ENDER_HALO.get().isEquippedBy(owner)) {
            sweetCharm$pending = Orbit.freeSlot(owner);
            if (sweetCharm$pending >= 0) {
                getPersistentData().remove("scomEnderHalo");
                sweetCharm$capture(owner);
                return;
            }
        }
        discard();
    }

    @Unique
    private void sweetCharm$capture(Player owner) {
        entityData.set(SWEET_CHARM_SLOT, sweetCharm$pending);
        getPersistentData().putBoolean("scomInOrbit", true);
        // Only a successful capture refreshes a gummy round, even if it spent every field bounce.
        if (entityData.get(SWEET_CHARM_LIFT) > 0) {
            getPersistentData().putInt("scomBounces", maxHops.count());
        }
        setDeltaMovement(Vec3.ZERO);
        setPos(Orbit.position(owner, sweetCharm$pending));
        sweetCharm$pending = -1;
        sweetCharm$fullMotion = null;
        hasImpulse = true;
    }
}
