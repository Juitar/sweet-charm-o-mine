package juitar.sweet_charm_o_mine.combat;

import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;

/** All projectiles from the same trigger keep the same receipt, including pellets that land on different ticks. */
final class BandVolley {
    static final String ID = "scomBandId", TIME = "scomBandTick", TIMED = "scomOnBeat", STYLE = "scomTechnique";
    final long tick;
    final double spread;
    private final Technique technique;
    private final boolean onBeat, record;
    private final double multiplier;
    private long id;
    private double total;

    BandVolley(long tick, Technique technique, boolean onBeat, int stage, boolean accent, double wait, boolean record) {
        this.tick = tick;
        this.technique = technique;
        this.onBeat = onBeat;
        this.record = record;
        spread = onBeat && stage >= 2 ? 1 - grooveSpread.fraction() : 1;
        multiplier = onBeat ? wait * Performance.damageFactor(stage, accent) : 1;
    }

    void apply(BulletEntity bullet) {
        if (stamp(bullet)) {
            bullet.setDamage(bullet.getDamage() * multiplier);
            total += bullet.getDamage();
        }
    }

    void apply(AbstractArrow round) {
        if (stamp(round)) {
            round.setBaseDamage(round.getBaseDamage() * multiplier);
            total += round.getBaseDamage();
        }
    }

    private boolean stamp(Projectile bullet) {
        var data = bullet.getPersistentData();
        if (data.contains(ID)) return false;
        if (id == 0) id = bullet.getUUID().getLeastSignificantBits();
        data.putLong(ID, id);
        data.putLong(TIME, tick);
        data.putByte(STYLE, (byte) technique.ordinal());
        if (onBeat) data.putBoolean(TIMED, true);
        return true;
    }

    void finish(ServerPlayer p) {
        if (record && total > 0) Looper.recordMusic(p, Looper.EffectType.NOTE, total * looperNote.fraction(), onBeat ? 1 : 0);
    }
}
