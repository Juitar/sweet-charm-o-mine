package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.GildedCoin;
import juitar.sweet_charm_o_mine.combat.SoloThreats;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class SoloThreatMixin {
    // ServerLevel has already recorded xOld/yOld/zOld and run the real collision checks.
    @Inject(method = "tickNonPassenger", at = @At("RETURN"))
    private void sweetCharm$finishedAttack(Entity entity, CallbackInfo ci) {
        if (entity instanceof Projectile shot) {
            // Shots that crossed an orbit without hitting anything have no ProjectileImpactEvent.
            if (!GildedCoin.interceptIncoming(shot, new Vec3(shot.xOld, shot.yOld, shot.zOld), shot.position())) {
                SoloThreats.afterFlight(shot);
            }
        } else if (entity instanceof Mob mob && mob.swinging && mob.swingTime == -1) SoloThreats.swing(mob);
    }
}
