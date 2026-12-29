package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.combat.Groove;
import juitar.sweet_charm_o_mine.combat.Duet;
import juitar.sweet_charm_o_mine.combat.MeleeRhythm;
import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.combat.Technique;
import juitar.sweet_charm_o_mine.network.BandPacket;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/** A view of the server's unspent cues. Render interpolation never changes a judgement. */
public record BeatGuide(long target, int spacing, double remaining, boolean open, Feedback feedback, Duet duet,
                        double scoreRemaining, long pulseId) {
    public enum Feedback { NONE, HIT, MISS }

    public static long inputTick(long serverTick, int elapsed, int latencyMs) {
        return serverTick + Math.max(0, elapsed) + Groove.inputLead(latencyMs);
    }

    /** Receiving a packet on either side of a client tick is normal. Re-anchoring
     * for that one-tick difference makes consecutive beats audibly long and short. */
    public static long duetSample(long predicted, long measured) {
        return Math.abs(predicted - measured) <= 1 ? predicted : measured;
    }

    /** Solo cues follow recovery. Duet clicks are played by the backing track. */
    public boolean clickDue(long lastPulse) {
        return duet == null && open && remaining <= 0 && pulseId > lastPulse;
    }

    public static boolean pulseAt(BandPacket band, long tick) {
        if (band.duet() != null) return band.duet().pulseHand(tick) != 0;
        var guide = at(band, tick, 0);
        return guide != null && guide.open && guide.target == tick;
    }

    public static BeatGuide at(BandPacket band, long tick, float partial) {
        return at(band, tick, partial, true);
    }

    /** The projected server tick and the local item timer need not reach zero on the same frame.
     * Track the local deadline per cue, including the frame on which vanilla removes the timer. */
    public static final class Recovery {
        private Item gun;
        private long start, pulse, localReady;

        public void clear() {
            gun = null;
            localReady = 0;
        }

        public BeatGuide guide(BandPacket band, long tick, float partial, Player player) {
            var cue = at(band, tick, partial, MeleeRhythm.canPlay(player));
            if (cue == null || band.continuous()) {
                clear();
                return cue;
            }
            if (cue.duet != null) {
                clear();
                var hand = cue.duet.hands() == Duet.MAIN ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
                if (!cue.open || !player.getCooldowns().isOnCooldown(player.getItemInHand(hand).getItem())) return cue;
                return new BeatGuide(cue.target, cue.spacing, cue.remaining, false, cue.feedback, cue.duet,
                        cue.scoreRemaining, cue.pulseId);
            }
            var hand = Technique.leadHand(player);
            var item = player.getItemInHand(hand).getItem();
            if (!(item instanceof GunItem)) {
                clear();
                return cue;
            }
            if (gun != item || start != band.start() || pulse != cue.pulseId) {
                gun = item;
                start = band.start();
                pulse = cue.pulseId;
                localReady = 0;
            }
            int wait = Performance.cooldownTicks(player, item);
            localReady = wait > 0 ? tick + wait : Math.min(localReady, tick);
            long target = Math.max(cue.target, localReady);
            if (target == cue.target && wait == 0) return cue;
            double remaining = target - tick - partial;
            if (wait > 0) remaining = Math.max(1, remaining);
            return new BeatGuide(target, cue.spacing, remaining, wait == 0 && cue.open, cue.feedback, null,
                    remaining, cue.pulseId);
        }
    }

    public static BeatGuide forPlayer(BandPacket band, long tick, float partial, Player player) {
        return new Recovery().guide(band, tick, partial, player);
    }

    public static BeatGuide at(BandPacket band, long tick, float partial, boolean ready) {
        int interval = band.spacing();
        if (band.stage() < 0 || interval <= 0) return null;

        // A late snapshot can span several missed slots. Never rewind past one already consumed early.
        long earliest = tick - band.window();
        Duet duet = band.duet() == null ? null : band.duet().at(tick, band.window());
        long slot = duet == null ? band.next() : duet.next();
        if (duet == null && slot < earliest) {
            slot = earliest + Math.floorMod(slot - band.correction() - earliest, interval);
        }
        long unlock = duet != null ? duet.ready() : band.readyAt();
        boolean open = ready && tick >= unlock && slot - tick <= band.window();
        // With a six-tick weapon, a late hit can be only two ticks away from the next valid window.
        long age = tick - band.lastGrade();
        Feedback flash = !open && age >= 0 && age < 3
                ? (band.good() ? Feedback.HIT : Feedback.MISS) : Feedback.NONE;
        double remaining = slot - tick - partial;
        long score = duet != null ? duet.scoreTick() : slot == band.next() ? slot - band.correction() : slot;
        return new BeatGuide(slot, interval, remaining, open, flash, duet, remaining, score);
    }

    /** Show at least one more approach before the current one lands, even for slow guns. */
    public int horizon() { return duet != null ? Math.max(18, duet.mainDelay() + Groove.HALF) : Math.max(18, spacing + Groove.HALF); }

    public Duet cue(int index) {
        Duet d = duet;
        for (int i = 0; i < index; ++i) d = d.after();
        return d;
    }

    /** Reuse the mirrored gold/blue chevrons. Stroke direction follows the target,
     * never the most recent volley or the time the button was pressed. */
    public int marker(BandPacket band, int index) {
        if (duet != null) return cue(index).hands();
        if (band.mode() != Groove.Mode.ALTERNATE) return 0;
        return Groove.downstroke(target + offset(index) - band.start()) ? Duet.MAIN : Duet.OFF;
    }

    /** Only a true two-gun pattern separates the lanes. Alternating strokes stay mirrored. */
    public boolean onSide(int marker, int side) {
        return duet == null || marker == (side > 0 ? Duet.MAIN : Duet.OFF);
    }

    private long offset(int index) {
        return duet == null ? (long) index * spacing : cue(index).next() - duet.next();
    }

    public double distance(int index) {
        return Math.max(0, index == 0 ? remaining : scoreRemaining + offset(index)) / horizon();
    }

    public boolean accent(BandPacket band, int index) {
        long musical = duet != null ? cue(index).scoreTick() : pulseId + offset(index);
        return band.stage() == Groove.MAX_LEVEL
                && Math.floorMod(musical - band.start(), Groove.BAR) == 0;
    }
}
