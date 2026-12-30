package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.BounceImpact;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

@Pseudo
@Mixin(targets = "juitar.gwrexpansions.entity.cataclysm.LavapowerBulletEntity", remap = false)
public abstract class LavapowerBulletMixin implements BounceImpact {
    // Earlier GWRE builds have no one-shot impact guard. A required @Shadow would
    // prevent their projectile class from loading before any shots are fired.
    @Unique
    private static final VarHandle sweetCharm$impactFlag = sweetCharm$findImpactFlag();

    @Unique
    private static VarHandle sweetCharm$findImpactFlag() {
        // This method runs in the transformed projectile class, with private access.
        var lookup = MethodHandles.lookup();
        try {
            return lookup.findVarHandle(lookup.lookupClass(), "impactTriggered", boolean.class);
        } catch (NoSuchFieldException | IllegalAccessException ignored) {
            return null;
        }
    }

    @Override
    public void sweetCharm$rearmImpact() {
        if (sweetCharm$impactFlag != null) sweetCharm$impactFlag.set(this, false);
    }
}
