package juitar.sweet_charm_o_mine.mixins;

import juitar.sweet_charm_o_mine.combat.HellsBell;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class BellHitMixin implements HellsBell.Settlement {
    @Shadow private DamageSource lastDamageSource;
    @Shadow private long lastDamageStamp;
    @Shadow protected Player lastHurtByPlayer;
    @Shadow protected int lastHurtByPlayerTime;
    @Shadow protected abstract SoundEvent getDeathSound();
    @Shadow protected abstract float getSoundVolume();
    @Shadow protected abstract boolean checkTotemDeathProtection(DamageSource source);

    @Redirect(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V"))
    private void sweetCharm$deferHealth(LivingEntity target, float remaining, DamageSource source, float incoming) {
        HellsBell.applyHealth(target, source, remaining);
    }

    // The original hits have already dispatched damage events, spent absorption and started hurt time.
    // Only the delayed health loss and the lethal branch of LivingEntity.hurt belong here.
    @Override
    public void sweetCharm$settleBell(DamageSource source, float amount) {
        LivingEntity target = (LivingEntity) (Object) this;
        lastDamageSource = source;
        lastDamageStamp = target.level().getGameTime();
        if (source.getEntity() instanceof Player owner) {
            lastHurtByPlayer = owner;
            lastHurtByPlayerTime = 100;
        }
        // Match vanilla's write order. Entities such as Target Dummy read this tick's
        // combat entry inside setHealth, including for nonlethal and infinite-health hits.
        target.getCombatTracker().recordDamage(source, amount);
        target.setHealth(target.getHealth() - amount);
        if (!target.isDeadOrDying() || checkTotemDeathProtection(source)) return;
        SoundEvent sound = getDeathSound();
        if (sound != null) target.playSound(sound, getSoundVolume(), target.getVoicePitch());
        target.die(source);
    }
}
