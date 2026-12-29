package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.BounceImpact;
import lykrast.gunswithoutroses.entity.BulletEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = {
        "juitar.gwrexpansions.entity.meetyourfight.DuskfallPiercingBulletEntity",
        "juitar.gwrexpansions.entity.alexscaves.MagneticBulletEntity"
}, remap = false)
public abstract class DelegatingBulletMixin implements BounceImpact {
    @Shadow(remap = false) private BulletEntity effectDelegate;

    @Override
    public void sweetCharm$rearmImpact() {
        if (effectDelegate instanceof BounceImpact ammo) ammo.sweetCharm$rearmImpact();
    }
}
