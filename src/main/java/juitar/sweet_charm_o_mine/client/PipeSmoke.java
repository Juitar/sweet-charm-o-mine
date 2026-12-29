package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.PipeSmokePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;

/** Vanilla campfire smoke, with a short lifetime near the camera. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class PipeSmoke {
    private record Puff(PipeSmokePacket cue, long start, Vec3 mouth, Vec3 look) {}
    private static final ArrayDeque<Puff> ACTIVE = new ArrayDeque<>();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final Vec3 UP = new Vec3(0, 1, 0);

    private PipeSmoke() {}

    public static void receive(PipeSmokePacket cue) {
        var level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(cue.owner()) instanceof LivingEntity owner)) return;
        if (ACTIVE.size() >= 24) ACTIVE.removeFirst();
        ACTIVE.addLast(new Puff(cue, level.getGameTime(), owner.getEyePosition().add(0, -.16, 0), owner.getLookAngle()));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (e.getLevel().isClientSide()) ACTIVE.clear();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.isPaused() || mc.level == null || mc.player == null) return;
        var quality = mc.options.particles().get();
        int budget = quality == ParticleStatus.ALL ? 120 : quality == ParticleStatus.DECREASED ? 50 : 12;
        var it = ACTIVE.iterator();
        while (it.hasNext()) {
            var puff = it.next();
            var cue = puff.cue();
            int age = (int) (mc.level.getGameTime() - puff.start());
            if (age < 0 || age >= Math.max(8, cue.ticks()) || mc.level.getEntity(cue.owner()) == null) {
                it.remove();
                continue;
            }
            if (budget <= 0 || mc.player.distanceToSqr(puff.mouth()) > 48 * 48) continue;
            boolean local = mc.getCameraEntity() == mc.player && mc.player.getId() == cue.owner()
                    && mc.options.getCameraType().isFirstPerson();
            if (age == 0 && quality != ParticleStatus.MINIMAL) {
                Vec3 forward = puff.look();
                Vec3 side = side(forward), up = side.cross(forward);
                Vec3 center = puff.mouth().add(forward.scale(local ? 1.12 : .44)).subtract(up.scale(local ? .24 : 0));
                for (int i = 0; i < 14 && budget > 0; i++, budget--) {
                    Vec3 r = radial(side, up, i * Math.PI / 7);
                    smoke(center.add(r.scale(local ? .32 : .19)), forward.scale(.15).add(r.scale(.016)),
                            local ? .115 : .27, 11 + RANDOM.nextInt(5));
                    if (cue.resonant() && i % 2 == 0) {
                        Vec3 pt = center.add(r.scale(.37));
                        mc.level.addParticle(ParticleTypes.GLOW, pt.x, pt.y, pt.z, r.x * .03, r.y * .03, r.z * .03);
                    }
                }
            }
            for (int id : cue.targets()) {
                if (budget <= 0) break;
                if (!(mc.level.getEntity(id) instanceof LivingEntity mob) || !mob.isAlive()) continue;
                Vec3 eye = mob.getEyePosition();
                Vec3 dir = eye.subtract(puff.mouth()).normalize();
                if (age <= 6 && quality != ParticleStatus.MINIMAL && (!local || age >= 2)) {
                    Vec3 origin = puff.mouth().add(dir.scale(local ? 1.05 : .36)).add(0, local ? -.26 : 0, 0);
                    double f = Math.min(1, age / 5.25);
                    Vec3 front = origin.lerp(eye.subtract(dir.scale(.35)), f);
                    Vec3 side = side(dir);
                    int n = Math.min(budget, cue.targets().length > 3 ? 2 : 6);
                    for (int i = 0; i < n; i++) {
                        Vec3 r = radial(side, UP, f * 4.8 + i * Math.PI + jitter(.85));
                        Vec3 pt = front.add(r.scale(.07 + .16 * f)).add(dir.scale(jitter(.22)));
                        smoke(pt, r.scale(.014).add(0, .012, 0), (.3 + .21 * f) * (local ? .4 : 1), 9 + RANDOM.nextInt(5));
                    }
                    budget -= n;
                }
                if (age < 4 || age >= cue.ticks() - 3) continue;
                if (age == 7 && cue.resonant()) mc.level.addParticle(ParticleTypes.NOTE, eye.x, eye.y + .58, eye.z, .39, 0, 0);
                Vec3 face = Vec3.directionFromRotation(0, mob.yHeadRot);
                Vec3 across = side(face);
                Vec3 mask = eye.add(face.scale(Math.min(.75, mob.getBbWidth() * .58)));
                int n = Math.min(budget, age < 10 ? 6 : age % 2 == 0 ? 3 : 2);
                for (int i = 0; i < n; i++) {
                    double u = n == 6 ? (i - 2.5) * .13 + jitter(.035) : jitter(.39);
                    Vec3 pt = mask.add(across.scale(u)).add(face.scale(jitter(.075))).add(0, jitter(.095), 0);
                    Vec3 drift = across.scale(u * .05).add(0, .008 + age * .00025, 0);
                    smoke(pt, drift, (age < 10 ? .54 : .41) + jitter(.08),
                            Math.min(cue.ticks() - age + 1, 10 + RANDOM.nextInt(6)));
                }
                budget -= n;
            }
        }
    }

    private static Vec3 side(Vec3 dir) {
        return dir.cross(Math.abs(dir.y) > .99 ? new Vec3(1, 0, 0) : UP).normalize();
    }

    private static Vec3 radial(Vec3 side, Vec3 up, double angle) {
        return side.scale(Math.cos(angle)).add(up.scale(Math.sin(angle)));
    }

    private static double jitter(double width) {
        return (RANDOM.nextDouble() * 2 - 1) * width;
    }

    private static void smoke(Vec3 pt, Vec3 velocity, double size, int ticks) {
        var mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(pt) < .36) return;
        var particle = mc.particleEngine.createParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                pt.x, pt.y, pt.z, velocity.x, velocity.y, velocity.z);
        if (particle == null) return;
        particle.scale((float) size);
        particle.setLifetime(ticks);
        particle.setParticleSpeed(velocity.x, velocity.y, velocity.z);
    }
}
