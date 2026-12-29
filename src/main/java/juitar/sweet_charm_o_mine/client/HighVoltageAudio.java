package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/** One spatial current per listener, even when multiple players have overlapping chains. */
final class HighVoltageAudio {
    private static final SoundEvent DISCHARGE = SoundEvent.createVariableRangeEvent(SweetCharm.resource("arc_discharge"));
    private static final SoundEvent CURRENT = SoundEvent.createVariableRangeEvent(SweetCharm.resource("arc_current"));
    private static final int MIN_INTERVAL = 4;
    static final double RANGE_SQR = 16 * 16;
    private static Vec3 pending;
    private static boolean hit;
    private static int cooldown;
    private static Current loop;

    private HighVoltageAudio() {}

    static Vec3 closestPoint(Vec3 listener, Vec3 a, Vec3 b) {
        Vec3 delta = b.subtract(a);
        double lengthSqr = delta.lengthSqr();
        if (lengthSqr < 1e-8) return a;
        double t = listener.subtract(a).dot(delta) / lengthSqr;
        return a.add(delta.scale(Math.max(0, Math.min(1, t))));
    }

    // Coalesce packets arriving in the same tick. A nearby confirmed hit takes priority.
    static void discharge(Vec3 listener, Vec3 point, boolean shock) {
        if (cooldown > 1 || hit && !shock) return;
        double distance = listener.distanceToSqr(point);
        if (distance >= RANGE_SQR || pending != null && hit == shock && distance >= listener.distanceToSqr(pending)) return;
        pending = point;
        hit = shock;
    }

    static void tick(Minecraft mc, Vec3 nearest) {
        var sounds = mc.getSoundManager();
        if (cooldown > 0) cooldown--;
        if (pending != null && cooldown == 0) {
            float pitch = .96F + mc.level.random.nextFloat() * .08F;
            sounds.play(new SimpleSoundInstance(DISCHARGE, SoundSource.PLAYERS, hit ? .68F : .52F,
                    pitch, SoundInstance.createUnseededRandom(), pending.x, pending.y, pending.z));
            cooldown = MIN_INTERVAL;
        }
        pending = null;
        hit = false;
        if (loop != null && (loop.isStopped() || !sounds.isActive(loop))) loop = null;
        if (loop != null) loop.target = nearest;
        else if (nearest != null && mc.options.getSoundSourceVolume(SoundSource.PLAYERS) > 0
                && mc.options.getSoundSourceVolume(SoundSource.MASTER) > 0) {
            loop = new Current(nearest);
            sounds.play(loop);
        }
    }

    static void clear() {
        if (loop != null) {
            loop.silence();
            Minecraft.getInstance().getSoundManager().stop(loop);
        }
        loop = null;
        pending = null;
        hit = false;
        cooldown = 0;
    }

    private static final class Current extends AbstractTickableSoundInstance {
        private Vec3 target;

        Current(Vec3 point) {
            super(CURRENT, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            looping = true;
            volume = .045F;
            target = point;
            x = point.x;
            y = point.y;
            z = point.z;
        }

        private void silence() {
            volume = 0;
            stop();
        }

        @Override public void tick() {
            if (this != loop) {
                silence();
            } else if (target == null) {
                if (volume <= .06F) silence();
                else volume -= .06F;
            } else {
                volume = Math.min(.17F, volume + .045F);
                x += (target.x - x) * .5;
                y += (target.y - y) * .5;
                z += (target.z - z) * .5;
            }
        }
    }
}
