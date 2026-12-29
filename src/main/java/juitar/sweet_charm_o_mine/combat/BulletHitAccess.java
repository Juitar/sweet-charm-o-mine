package juitar.sweet_charm_o_mine.combat;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public interface BulletHitAccess {
    void sweetCharm$bindImpact(ResonantVolley.Impact impact);
    ResonantVolley.Impact sweetCharm$impact();

    Vec3 sweetCharm$trace(Vec3 travel);

    /** Dispatch the entity override, which normally calls the ammo item, without running bounce logic. */
    void sweetCharm$blockImpact(BlockHitResult hit);

    ParticleOptions sweetCharm$trail();
}
