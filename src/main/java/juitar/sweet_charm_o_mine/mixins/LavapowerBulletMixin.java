package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.BounceImpact;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "juitar.gwrexpansions.entity.cataclysm.LavapowerBulletEntity", remap = false)
public abstract class LavapowerBulletMixin implements BounceImpact {
    @Shadow(remap = false) private boolean impactTriggered;

    @Override
    public void sweetCharm$rearmImpact() {
        impactTriggered = false;
    }
}
