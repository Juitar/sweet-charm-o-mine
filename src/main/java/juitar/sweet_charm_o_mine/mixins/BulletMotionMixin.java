package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.BounceImpact;
import juitar.sweet_charm_o_mine.combat.BulletHitAccess;
import juitar.sweet_charm_o_mine.combat.BulletScale;
import juitar.sweet_charm_o_mine.combat.Cocktail;
import juitar.sweet_charm_o_mine.combat.FlightRange;
import juitar.sweet_charm_o_mine.combat.GildedCoin;
import juitar.sweet_charm_o_mine.combat.HellsBell;
import juitar.sweet_charm_o_mine.combat.Looper;
import juitar.sweet_charm_o_mine.combat.Orbit;
import juitar.sweet_charm_o_mine.combat.SlimeBounces;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.ENDER_HALO;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.HELLS_BELL;

@Mixin(BulletEntity.class)
public abstract class BulletMotionMixin extends Projectile implements Orbit, FlightRange, BulletScale {
    @Unique private static final double SWEET_CHARM_GRAVITY_FACTOR = .18;
    @Unique private static final EntityDataAccessor<Integer> SWEET_CHARM_OWNER =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.INT);
    @Unique private float sweetCharm$previousHeight;
    @Unique private float sweetCharm$currentHeight;
    @Unique private static final EntityDataAccessor<Integer> SWEET_CHARM_SLOT =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.INT);
    @Unique private static final EntityDataAccessor<Float> SWEET_CHARM_LIFT =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.FLOAT);
    @Unique private static final EntityDataAccessor<Float> SWEET_CHARM_ORBIT_HEIGHT =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.FLOAT);
    @Unique private static final EntityDataAccessor<Float> SWEET_CHARM_RANGE =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.FLOAT);
    @Unique private static final EntityDataAccessor<Float> SWEET_CHARM_SCALE =
            SynchedEntityData.defineId(BulletEntity.class, EntityDataSerializers.FLOAT);
    @Unique private double sweetCharm$left = -1;
    @Unique private float sweetCharm$lastRange = -1;
    @Unique private double sweetCharm$bounceDistance;
    @Unique private double sweetCharm$orbitVelocity;
    @Unique private boolean sweetCharm$wantCapture;
    @Unique private long sweetCharm$lastBounceTick = Long.MIN_VALUE;
    @Unique private int sweetCharm$rapidBounces;
    @Unique private Vec3 sweetCharm$fullMotion;
    @Unique private Vec3 sweetCharm$traceMotion;
    @Unique private Vec3 sweetCharm$incoming;
    @Unique private boolean sweetCharm$bounced;

    protected BulletMotionMixin(EntityType<? extends Projectile> type, Level level) {
        super(type, level);
    }

    // GWR clears the victim's immunity *before* hurt(). A stored round must leave an
    // unrelated hit's remaining immunity alone, including when several pellets arrive together.
    @Redirect(method = "onHitEntity", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, ordinal = 0,
            target = "Lnet/minecraft/world/entity/Entity;invulnerableTime:I"))
    private void sweetCharm$keepHurtTimer(Entity target, int value) {
        if (target.invulnerableTime > 0 && target instanceof LivingEntity && getOwner() instanceof ServerPlayer owner
                && target != owner && HELLS_BELL.get().isEquippedBy(owner)) return;
        target.invulnerableTime = value;
    }

    // Intercept GWR at the call site too: a modded mob may run its own adaptive defense
    // before calling super.hurt(). Players must still pass through the server's PvP checks.
    @Redirect(method = "onHitEntity", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean sweetCharm$storeRound(Entity target, DamageSource source, float amount) {
        if (target instanceof LivingEntity living && !(target instanceof Player)
                && HellsBell.collect(living, source, amount)) return true;
        return target.hurt(source, amount);
    }

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    private void sweetCharm$defineSlot(CallbackInfo ci) {
        entityData.define(SWEET_CHARM_SLOT, -1);
        entityData.define(SWEET_CHARM_OWNER, -1);
        entityData.define(SWEET_CHARM_LIFT, 0F);
        entityData.define(SWEET_CHARM_ORBIT_HEIGHT, 0F);
        entityData.define(SWEET_CHARM_RANGE, -1F);
        entityData.define(SWEET_CHARM_SCALE, 1F);
    }

    @Override
    public float sweetCharm$visualScale() {
        return entityData.get(SWEET_CHARM_SCALE);
    }

    @Override
    public void sweetCharm$setVisualScale(float scale) {
        entityData.set(SWEET_CHARM_SCALE, Math.max(0.25F, scale));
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
        if (entityData.get(SWEET_CHARM_LIFT) > 0) return -1; // Vertical shots can stop at the apex.
        return sweetCharm$left < 0 ? original : 1e-8;
    }

    @ModifyConstant(method = "tick", constant = @Constant(intValue = 100))
    private int sweetCharm$maxFlightTicks(int original) {
        int limit = sweetCharm$left < 0 ? original : (int) Math.ceil(original / sinkerSpeed.fraction());
        return entityData.get(SWEET_CHARM_LIFT) > 0 ? Math.max(limit, Math.min(160, 40 + 12 * maxHops.count())) : limit;
    }

    @Override
    public int sweetCharm$slot() {
        return entityData.get(SWEET_CHARM_SLOT);
    }

    @Override
    public int sweetCharm$haloOwnerId() {
        return entityData.get(SWEET_CHARM_OWNER);
    }

    @Override
    public double sweetCharm$renderHeight(float partialTick) {
        return sweetCharm$previousHeight + (sweetCharm$currentHeight - sweetCharm$previousHeight) * partialTick;
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void sweetCharm$flight(CallbackInfo ci) {
        int slot = sweetCharm$slot();
        if (slot >= 0) {
            ci.cancel();
            // GWR uses Forge's generic spawn packet, which does not supply Projectile's owner ID.
            var shooter = level().isClientSide ? level().getEntity(sweetCharm$haloOwnerId()) : getOwner();
            if (!(shooter instanceof Player owner) || !owner.isAlive() || owner.isRemoved()
                    || owner.isSpectator() || owner.level() != level() || slot >= orbitCapacity.count()
                    || !level().isClientSide && !ENDER_HALO.get().isEquippedBy(owner)) {
                if (!level().isClientSide) {
                    if (shooter instanceof Player p) Orbit.release(p, (BulletEntity) (Object) this);
                    discard();
                }
                return;
            }
            super.tick();
            sweetCharm$orbitTick(owner, Orbit.position(owner, slot));
            return;
        }
        if (level().isClientSide) {
            if (sweetCharm$haloOwnerId() >= 0) {
                level().addParticle(ParticleTypes.REVERSE_PORTAL, getX(), getY(), getZ(), 0, .015, 0);
            }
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
        if (sweetCharm$haloOwnerId() < 0 && getPersistentData().getBoolean("scomEnderHalo")
                && getOwner() instanceof Player shooter) entityData.set(SWEET_CHARM_OWNER, shooter.getId());
        if (Math.abs(sweetCharm$visualScale() - 1.0F) < 1e-4F && getPersistentData().contains(Cocktail.SCALE_TAG)) {
            sweetCharm$setVisualScale(Cocktail.sizeScale((BulletEntity) (Object) this));
        }
        sweetCharm$bounced = false;
        sweetCharm$wantCapture = false;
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
        if (!getPersistentData().getBoolean("scomEnderHalo")
                || !(getOwner() instanceof Player owner)) return;
        double part = Orbit.crossing(position().subtract(owner.getEyePosition()), getDeltaMovement(), captureRange.get());
        if (part < 0) return;
        getPersistentData().remove("scomEnderHalo");
        if (!ENDER_HALO.get().isEquippedBy(owner)) {
            entityData.set(SWEET_CHARM_OWNER, -1);
            return;
        }
        sweetCharm$wantCapture = true;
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
            sweetCharm$previousHeight = sweetCharm$currentHeight;
            sweetCharm$currentHeight = height;
            setPos(ring.add(0, height, 0));
            if ((tickCount + getId()) % 3 == 0) {
                level().addParticle(ParticleTypes.PORTAL, getX(), getY(), getZ(),
                        (random.nextDouble() - .5) * .16, .08, (random.nextDouble() - .5) * .16);
            }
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
        var round = (BulletEntity) (Object) this;
        GildedCoin.syncOrbit(round, owner);
        GildedCoin.interceptSegment(round, position(), next);
        if (isRemoved()) return;
        var hit = Orbit.contact(owner, this, next);
        if (hit != null && !ForgeEventFactory.onProjectileImpact(this, hit)) {
            onHit(hit);
            Orbit.release(owner, round);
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

    @Inject(method = "tick", at = @At(value = "INVOKE",
            target = "Llykrast/gunswithoutroses/entity/BulletEntity;processCollision()V", remap = false),
            cancellable = true)
    private void sweetCharm$interceptProjectiles(CallbackInfo ci) {
        if (level().isClientSide || isRemoved()) return;
        Vec3 motion = sweetCharm$fullMotion != null ? sweetCharm$traceMotion : getDeltaMovement();
        GildedCoin.interceptSegment((BulletEntity) (Object) this, position(), position().add(motion));
        if (isRemoved()) ci.cancel();
    }

    @Inject(method = "getHitResult", at = @At("HEAD"), remap = false)
    private void sweetCharm$limitTrace(CallbackInfoReturnable<HitResult> cir) {
        if (sweetCharm$fullMotion != null) setDeltaMovement(sweetCharm$traceMotion);
    }

    @Inject(method = "getHitResult", at = @At("RETURN"), remap = false)
    private void sweetCharm$restoreSpeed(CallbackInfoReturnable<HitResult> cir) {
        if (sweetCharm$fullMotion != null) setDeltaMovement(sweetCharm$fullMotion);
    }

    @Inject(method = "onHit", at = @At("HEAD"))
    private void sweetCharm$rememberImpact(HitResult hit, CallbackInfo ci) {
        // Some ammo (including GWRE slime) changes speed and direction in its block callback.
        if (hit instanceof BlockHitResult block) {
            if (entityData.get(SWEET_CHARM_LIFT) > 0) sweetCharm$incoming = getDeltaMovement();
            if (!block.isInside() && level() instanceof ServerLevel && getOwner() instanceof ServerPlayer sp) {
                Looper.recordBlockHit(sp, (BulletEntity) (Object) this, block);
            }
        }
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
        Vec3 speed = sweetCharm$incoming;
        double toward = speed.dot(normal);
        if (toward >= 0) return;

        long now = server.getGameTime();
        boolean sameTick = now == sweetCharm$lastBounceTick;
        if (now - sweetCharm$lastBounceTick <= 1L) sweetCharm$rapidBounces++;
        else sweetCharm$rapidBounces = 0;

        // Prevent stuck corner jitter and runaway micro-bounce packet spam.
        if ((face != Direction.UP && speed.lengthSqr() < 0.015D)
                || (sweetCharm$rapidBounces >= 4 && speed.lengthSqr() < 0.08D)) {
            getPersistentData().putInt("scomBounces", 0);
            if (getOwner() instanceof Player owner) SlimeBounces.unregister(owner, (BulletEntity) (Object) this);
            return;
        }

        // Only the floor supplies lift. A wall or ceiling mirrors the normal component.
        if (sweetCharm$left >= 0 && sweetCharm$slot() < 0) {
            sweetCharm$bounceDistance = position().distanceTo(hit.getLocation());
        }
        setPos(hit.getLocation().add(normal.scale(0.001)));
        setDeltaMovement(face == Direction.UP ? new Vec3(speed.x, lift, speed.z)
                : speed.subtract(normal.scale(2 * toward)));
        getPersistentData().putInt("scomBounces", left - 1);
        var impact = ((BulletHitAccess) this).sweetCharm$impact();
        if (impact != null) impact.bounce();
        if (left - 1 <= 0 && getOwner() instanceof Player owner) {
            SlimeBounces.unregister(owner, (BulletEntity) (Object) this);
        }
        // The native callback already ran. Only a real rebound earns another impact.
        if (this instanceof BounceImpact ammo) ammo.sweetCharm$rearmImpact();
        sweetCharm$lastBounceTick = now;
        if (sweetCharm$slot() < 0) {
            if (sweetCharm$wantCapture) getPersistentData().putBoolean("scomEnderHalo", true);
            sweetCharm$bounced = true;
            hasImpulse = true;
            if (!sameTick && sweetCharm$rapidBounces <= 1) {
                server.getChunkSource().broadcast(this, new ClientboundTeleportEntityPacket(this));
            }
        }
        if (!sameTick && sweetCharm$rapidBounces <= 1) {
            server.sendParticles(ParticleTypes.ITEM_SLIME, getX(), getY(), getZ(), 4, .08, .08, .08, .03);
        }
        ci.cancel();
    }

    @Inject(method = "move()V", at = @At("TAIL"), remap = false)
    private void sweetCharm$gravity(CallbackInfo ci) {
        float lift = entityData.get(SWEET_CHARM_LIFT);
        // About twelve ticks per arc on level ground. The final hop must still come back down.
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
        else if (sweetCharm$wantCapture && !isRemoved() && getOwner() instanceof Player owner) {
            sweetCharm$capture(owner);
            ci.cancel();
        }
    }

    @Unique
    private void sweetCharm$rangeEnd() {
        sweetCharm$left = -1;
        sweetCharm$fullMotion = null;
        getPersistentData().remove("scomFlightLeft");
        if (getPersistentData().getBoolean("scomEnderHalo")
                && getOwner() instanceof Player owner
                && ENDER_HALO.get().isEquippedBy(owner)) {
            getPersistentData().remove("scomEnderHalo");
            sweetCharm$capture(owner);
            return;
        }
        if (getOwner() instanceof Player owner) SlimeBounces.unregister(owner, (BulletEntity) (Object) this);
        discard();
    }

    @Unique
    private void sweetCharm$capture(Player owner) {
        Vec3 from = sweetCharm$fullMotion != null ? position().add(sweetCharm$traceMotion) : position();
        BulletEntity self = (BulletEntity) (Object) this;
        SlimeBounces.unregister(owner, self);
        int slot = Orbit.claimSlot(owner, self);
        entityData.set(SWEET_CHARM_OWNER, owner.getId());
        entityData.set(SWEET_CHARM_SLOT, slot);
        getPersistentData().putBoolean("scomInOrbit", true);
        GildedCoin.syncOrbit(self, owner);
        // Only a successful capture refreshes a gummy round, even if it spent every field bounce.
        if (entityData.get(SWEET_CHARM_LIFT) > 0) {
            getPersistentData().putInt("scomBounces", maxHops.count());
        }
        setDeltaMovement(Vec3.ZERO);
        setPos(Orbit.position(owner, slot));
        Orbit.returned((ServerLevel) level(), owner, from, position());
        sweetCharm$wantCapture = false;
        sweetCharm$fullMotion = null;
        hasImpulse = true;
    }
}
