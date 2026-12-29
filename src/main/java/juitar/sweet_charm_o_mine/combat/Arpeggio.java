package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.BandCue;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraftforge.event.entity.living.LivingDamageEvent;

import static juitar.sweet_charm_o_mine.network.BandCue.Kind.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.DUNLOP_PICK;

/** Post-mitigation damage, stored on the player so logout, a weapon swap or removing a charm cannot erase it. */
public final class Arpeggio {
    public static final int DURATION = 100;
    public static final ResourceKey<DamageType> DEFERRED =
            ResourceKey.create(Registries.DAMAGE_TYPE, SweetCharm.resource("deferred"));
    private static final String KEY = "scomArpeggio";

    private Arpeggio() {}

    static CompoundTag state(ServerPlayer p) {
        return p.getPersistentData().getCompound(KEY);
    }

    public static void intercept(ServerPlayer p, LivingDamageEvent event) {
        if (!p.isAlive() || p.isSpectator() || event.getAmount() <= 0 || event.getSource().is(DEFERRED)
                || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        long now = p.level().getGameTime();
        CompoundTag tag = state(p);
        if (tag.getLong("End") > 0) {
            event.setAmount(event.getAmount() + tag.getFloat("Debt"));
            finish(p, tag, now, true);
            return;
        }
        if (now < tag.getLong("Cooldown") || !DUNLOP_PICK.get().isEquippedBy(p)) return;
        if (Technique.of(p.getMainHandItem()) != Technique.ARPEGGIO
                && Technique.of(p.getOffhandItem()) != Technique.ARPEGGIO) return;
        float debt = event.getAmount() * .5F;
        event.setAmount(event.getAmount() - debt);
        tag.putFloat("Debt", debt);
        tag.putFloat("Full", debt);
        tag.putLong("End", now + DURATION);
        p.getPersistentData().put(KEY, tag);
        BandCue.local(p, RIFF, 0);
    }

    public static float recover(ServerPlayer p, float amount, boolean echo) {
        CompoundTag tag = state(p);
        float removed = Math.min(tag.getFloat("Debt"), amount);
        if (tag.getLong("End") <= p.level().getGameTime() || removed <= 0) {
            if (echo) BandCue.send(p, RECOVER, p.position(), p.position(), Math.round(amount), true);
            return 0;
        }
        tag.putFloat("Debt", tag.getFloat("Debt") - removed);
        BandCue.send(p, RECOVER, p.position(), p.position(), Math.round(amount), echo);
        if (!echo) Looper.recordMusic(p, Looper.EffectType.RECOVERY, removed, 0);
        return removed;
    }

    public static void update(ServerPlayer p) {
        if (!p.getPersistentData().contains(KEY)) return;
        CompoundTag tag = state(p);
        long now = p.level().getGameTime();
        if (!p.isAlive()) {
            p.getPersistentData().remove(KEY);
        } else if (tag.getLong("End") == 0) {
            if (now >= tag.getLong("Cooldown")) p.getPersistentData().remove(KEY);
        } else if (now >= tag.getLong("End")) {
            float due = tag.getFloat("Debt");
            if (due > 0) {
                if (p.isCreative() || p.isSpectator()) return;
                // The first hit already passed armor, resistance and absorption. Don't charge any twice.
                var source = new DamageSource(p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                        .getHolderOrThrow(DEFERRED));
                float absorption = p.getAbsorptionAmount();
                p.setAbsorptionAmount(0);
                try {
                    // Spawn protection after reconnect can reject hurt(). Keep the debt until it is paid.
                    if (!p.hurt(source, due)) return;
                } finally {
                    if (p.isAlive()) p.setAbsorptionAmount(Math.max(absorption, p.getAbsorptionAmount()));
                }
            }
            finish(p, tag, now, false);
        }
    }

    private static void finish(ServerPlayer p, CompoundTag tag, long now, boolean broken) {
        boolean cleared = tag.getFloat("Debt") <= 0;
        tag.remove("End");
        tag.remove("Debt");
        tag.remove("Full");
        int ticks = Resonance.shorter(p, CombatConfig.pickCooldownTicks.count());
        tag.putInt("CooldownTicks", ticks);
        tag.putLong("Cooldown", now + ticks);
        BandCue.local(p, broken ? SNAP : RESOLVE, cleared ? 1 : 0);
    }
}
