package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.network.BandCue;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.network.BandCue.Kind.*;

/** Sample actual landed damage once per two beats. More pellets or a faster barrel never create extra procs. */
final class Shred {
    private final Map<Integer, Double> damage = new HashMap<>();
    private long until = -1;
    private boolean bent;
    private int lastCooldown;
    private long ward, dash;

    void add(ServerPlayer player, LivingEntity victim, float amount, boolean enhanced) {
        long now = player.level().getGameTime();
        finish(player, now);
        if (until < 0) until = now + Groove.PHRASE;
        damage.merge(victim.getId(), (double) Math.min(amount, victim.getHealth()), Double::sum);
        bent |= enhanced;
    }

    void finish(ServerPlayer p, long now) {
        if (until < 0 || now < until) return;
        LivingEntity winner = null;
        double best = 0;
        for (var entry : damage.entrySet()) {
            if (entry.getValue() > best && p.level().getEntity(entry.getKey()) instanceof LivingEntity e
                    && e.isAlive() && !p.isAlliedTo(e) && e.distanceToSqr(p) <= 96 * 96
                    && Orbit.visible(p, e.getBoundingBox().getCenter())) {
                winner = e;
                best = entry.getValue();
            }
        }
        boolean enhanced = bent;
        reset();
        if (winner != null) {
            double harmonic = best * (enhanced ? bendPercent : shredPercent).fraction();
            Solo.harmonic(p, winner, Resonance.stronger(p, harmonic), enhanced);
        }
    }

    void reset() {
        until = -1;
        damage.clear();
        bent = false;
    }

    // These optional signals are outputs of GWRE, never commands. Nothing here alters heat, R or dash physics.
    void observe(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        lastCooldown = tag == null ? 0 : tag.getInt("PowerShotCooldown");
        ward = tag == null ? 0 : tag.getLong("IgnitiumWardStart");
        dash = tag == null ? 0 : tag.getLong("IgnitiumDash");
    }

    void gestures(ServerPlayer p, ItemStack stack, Performance band) {
        int before = lastCooldown;
        long prevWard = ward, prevDash = dash;
        observe(stack);
        BandCue.Kind gesture = lastCooldown > before ? SKULL : ward > prevWard ? WARD : dash > prevDash ? RUSH : null;
        if (gesture == null) return;
        boolean onBeat = band.gesture(p);
        bent |= onBeat && until >= 0;
        BandCue.send(p, gesture, p.getEyePosition(), p.getEyePosition().add(p.getLookAngle().scale(3)), onBeat ? 1 : 0, false);
    }

    static int spin(ItemStack stack, long timeFiring) {
        if (timeFiring < 0) return 0;
        CompoundTag tag = stack.getTag();
        boolean soul = tag != null && tag.getInt("IgnitiumBlueFireTicks") > 0;
        long percent = timeFiring;
        if (tag != null && tag.contains("IgnitiumSpinTicks")) percent = tag.getInt("IgnitiumSpinTicks") * 100L / (soul ? 40 : 60);
        else if (tag != null && tag.contains("ConsecutiveShootTime")) percent = tag.getInt("ConsecutiveShootTime");
        // Quantize the ramp so a spinning gun does not need a packet on every tick.
        return (soul ? 100 : 0) + (int) Math.max(1, Math.min(100, percent / 10 * 10));
    }
}
