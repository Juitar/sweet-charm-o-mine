package juitar.sweet_charm_o_mine.client;

import net.minecraft.util.Mth;

/** The shoulder is the pivot. Times are game ticks, offsets are player-model pixels. */
final class SlimeMotion {
    record Pose(float width, float height, float lift, float back, float eyes) {
        Pose blend(Pose to, float amount) {
            if (amount <= 0) return this;
            if (amount >= 1) return to;
            return new Pose(Mth.lerp(amount, width, to.width), Mth.lerp(amount, height, to.height),
                    Mth.lerp(amount, lift, to.lift), Mth.lerp(amount, back, to.back), Mth.lerp(amount, eyes, to.eyes));
        }
    }

    private record Key(float tick, Pose pose) {
        Key(float tick, float width, float height, float lift) {
            this(tick, new Pose(width, height, lift, 0, 1));
        }
    }

    private static final Key REST = new Key(0, 1, 1, 0);
    private static final Key[] IDLE = {
            REST, new Key(6, .99F, 1.02F, 0), new Key(12, .974F, 1.055F, 0),
            new Key(18, .99F, 1.02F, 0), new Key(24, 1, 1, 0), new Key(30, 1.012F, .978F, 0),
            new Key(36, 1.022F, .958F, 0), new Key(42, 1.012F, .978F, 0), new Key(48, REST.pose)
    };
    private static final Key[] RUN = {
            new Key(0, 1.085F, .85F, 0), new Key(1, 1.035F, .94F, 0), new Key(3, .96F, 1.08F, .095F),
            new Key(4, .95F, 1.1F, .14F), new Key(5, .966F, 1.06F, .1F),
            new Key(7, 1.045F, .91F, 0), new Key(8, 1.085F, .85F, 0)
    };
    private static final Key[] JUMP = {
            REST, new Key(2, 1.09F, .85F, 0), new Key(4, .957F, 1.1F, 0),
            new Key(6, .905F, 1.2F, .09F), new Key(8, .935F, 1.13F, .23F), new Key(9, .955F, 1.09F, .27F)
    };
    private static final Key[] LAND = {
            new Key(0, .955F, 1.09F, .27F), new Key(1, .96F, 1.08F, 0),
            new Key(3, 1.205F, .62F, 0), new Key(4, 1.15F, .74F, 0),
            new Key(6, .935F, 1.13F, 0), new Key(7, .947F, 1.1F, .025F),
            new Key(9, 1.035F, .93F, 0), new Key(11, .99F, 1.02F, 0), new Key(13, REST.pose)
    };
    private static final Key[] RECOIL = {
            REST, new Key(1, new Pose(1.065F, .885F, 0, .26F, 1)),
            new Key(2, new Pose(.974F, 1.065F, .05F, .14F, 1)),
            new Key(3.5F, new Pose(1.02F, .965F, 0, -.08F, 1)),
            new Key(5, new Pose(.99F, 1.02F, 0, .025F, 1)), new Key(7, REST.pose)
    };

    private static Pose sample(Key[] keys, float time) {
        for (int i = 1; i < keys.length; i++) {
            Key next = keys[i], prev = keys[i - 1];
            if (time <= next.tick) return prev.pose.blend(next.pose, (time - prev.tick) / (next.tick - prev.tick));
        }
        return keys[keys.length - 1].pose;
    }

    private int takeoff = -1, landing = -1, shot = -1, lastSeen = -1;

    void fire(int tick) {
        shot = tick;
    }

    Pose animate(int tick, float partial, float movement, boolean airborne, boolean grounded) {
        // Never replay a landing from before an unequip, a long cull or a flight.
        if (tick - lastSeen > 3 || (!airborne && !grounded)) takeoff = landing = -1;
        lastSeen = tick;
        if (airborne && takeoff < 0) {
            takeoff = tick;
            landing = -1;
        } else if (grounded && takeoff >= 0) {
            if (tick - takeoff >= 3) landing = tick;
            takeoff = -1;
        }

        float idle = tick % 48 + partial;
        Pose pose = sample(IDLE, idle).blend(sample(RUN, idle % 8), Mth.clamp(movement * 1.5F, 0, 1));
        float eyes = 1 - .84F * Mth.clamp(Math.min(idle - 16, 20 - idle), 0, 1);
        if (takeoff >= 0) {
            pose = sample(JUMP, tick - takeoff + partial);
            eyes = 1;
        } else if (landing >= 0 && tick - landing < 13) {
            float t = tick - landing + partial;
            pose = sample(LAND, t).blend(pose, (t - 10) / 3);
            eyes = 1 - .82F * Mth.clamp(Math.min(t - 1, 5 - t), 0, 1);
        }
        if (shot >= 0 && tick - shot < 7) {
            Pose kick = sample(RECOIL, tick - shot + partial);
            return new Pose(pose.width * kick.width, pose.height * kick.height, pose.lift + kick.lift, kick.back, eyes);
        }
        return new Pose(pose.width, pose.height, pose.lift, 0, eyes);
    }
}
