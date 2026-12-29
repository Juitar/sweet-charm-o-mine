package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.Orbit;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class OrbitRenderMixin {
    @Inject(method = "getRenderOffset", at = @At("RETURN"), cancellable = true)
    private void sweetCharm$orbitOffset(Entity entity, float partial, CallbackInfoReturnable<Vec3> cir) {
        if (!(entity instanceof Orbit orbit) || orbit.sweetCharm$slot() < 0
                || !(entity.level().getEntity(orbit.sweetCharm$haloOwnerId()) instanceof Player owner)) return;
        // Replace only the rendered position. Network corrections must not tug the ring off its arc.
        Vec3 center = sweetCharm$interpolated(owner, partial).add(0, owner.getBbHeight() * .5, 0);
        Vec3 arc = Orbit.offset(entity.level().getGameTime() - 1, orbit.sweetCharm$slot(), partial);
        cir.setReturnValue(cir.getReturnValue().add(center).add(arc).add(0, orbit.sweetCharm$renderHeight(partial), 0)
                .subtract(sweetCharm$interpolated(entity, partial)));
    }

    @Unique
    private static Vec3 sweetCharm$interpolated(Entity entity, float partial) {
        return new Vec3(Mth.lerp(partial, entity.xOld, entity.getX()),
                Mth.lerp(partial, entity.yOld, entity.getY()), Mth.lerp(partial, entity.zOld, entity.getZ()));
    }
}
