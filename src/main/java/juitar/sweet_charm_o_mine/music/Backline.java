package juitar.sweet_charm_o_mine.music;

import juitar.sweet_charm_o_mine.combat.Groove;

import java.util.SplittableRandom;
import java.util.function.Consumer;

import static juitar.sweet_charm_o_mine.music.Backline.Part.*;

/** One shared performance clock. Harmony and each instrument have independent deterministic random streams. */
public final class Backline {
    public enum Song { BOOGIE, ARENA, STREET, MERSEY }
    public enum Chord {
        AUTO(0), E5(0), G5(3), A5(5), D5(-2);
        public final int semitones;
        Chord(int semitones) { this.semitones = semitones; }
        public static Chord forRoot(int n) {
            return switch (n) { case 3 -> G5; case 5 -> A5; case -2 -> D5; default -> E5; };
        }
    }
    public enum Part { PULSE, DRUMS, BASS, RHYTHM, LEAD, RIFF, FX }
    public record Voice(String sound, double gain, double pitch, int delayMs, int lengthMs, Part part) {}
    private final int seed;
    private final Song song;
    private final Consumer<Voice> player;
    private static final int[] OPEN = {-5, 0, 7, 12};
    private static final int[] MAJOR = {0, 4, 7, 12};
    private final int[] roots = new int[32];
    private long phrase = -1, lastLead = -1000, lastHit = -1000;
    private int hook, pickup, formerStage;
    private Chord chord = Chord.AUTO;
    private double heat, guitarLevel = 1;

    public Backline(int seed, Song song, Consumer<Voice> player) {
        this.seed = seed;
        this.song = song;
        this.player = player;
    }

    public Song song() { return song; }
    public void hold(Chord value) { chord = value == null ? Chord.AUTO : value; }

    private SplittableRandom roll(long index, int lane) {
        return new SplittableRandom((index * 0x9E3779B97F4A7C15L) ^ ((long)seed * 0xBF58476D1CE4E5B9L)
                ^ (lane * 0x94D049BB133111EBL) ^ song.ordinal());
    }

    private static int pick(SplittableRandom r, int... choices) { return choices[r.nextInt(choices.length)]; }

    private static int contrast(SplittableRandom r, int avoid, int... choices) {
        int at = r.nextInt(choices.length);
        for (int i = 0; i < choices.length; i++) {
            int n = choices[(at + i) % choices.length];
            if (n != avoid) return n;
        }
        return 0;
    }

    // Generate four bars of harmony, not an ordered riff. Changing a drum fill never moves a chord.
    private void generate(long index) {
        phrase = index;
        var r = roll(index, 0);
        hook = r.nextInt(4);
        pickup = pick(r, 5, 6, 7);
        int home = switch (song) {
            case ARENA -> pick(r, 0, 0, 5);
            case BOOGIE -> pick(r, 0, 0, 0, 5);
            case MERSEY -> pick(r, 3, 3, -2, 5);
            case STREET -> pick(r, -2, 0, 0);
        };
        int previous = home;
        for (int bar = 0; bar < 4; ++bar) {
            int base = bar == 0 ? home : switch (song) {
                case ARENA -> contrast(r, previous, 0, -2, -2, 5, 3);
                case BOOGIE -> bar == 2 ? home : contrast(r, previous, 5, 5, 0, 3, -2);
                case MERSEY -> contrast(r, previous, 3, -2, 5, -2, 0);
                case STREET -> bar == 1 ? home : contrast(r, previous, 0, -2, 3, 3, 5);
            };
            int answer = contrast(r, base, 5, -2, 3, home);
            int turn = switch (song) {
                case ARENA -> bar == 3 ? 4 : bar == 1 ? 6 : 8;
                case BOOGIE -> bar == 3 ? 6 : bar == 1 && hook < 2 ? 4 : 8;
                case MERSEY -> bar == 0 && hook == 0 ? 8 : pick(r, 4, 4, 6);
                case STREET -> bar % 2 == 1 ? pickup : 8;
            };
            for (int i = 0; i < 8; ++i) roots[8 * bar + i] = i < turn ? base : answer;
            previous = base;
        }
    }

    public int root(long tick) {
        long eighth = Math.max(0, tick) / Groove.HALF;
        if (phrase != eighth / 32) generate(eighth / 32);
        return chord == Chord.AUTO ? roots[(int)(eighth % 32)] : chord.semitones;
    }

    public static double pitch(int semitones) { return Math.pow(2, semitones / 12.0); }

    private void play(String sample, double gain, double rate, int delay, int duration, Part part) {
        double level = part == RHYTHM || part == LEAD ? guitarLevel : 1;
        player.accept(new Voice(sample, gain * level, rate, delay, duration, part));
    }

    private void bass(SplittableRandom r, int n, int delay, int gate, double gain) {
        // Fold passing tones into the bass guitar's register. All native takes retain their own tuning.
        int note = Math.floorMod(n + 3, 12) - 3;
        boolean hold = gate >= 325;
        String sample = switch (note) {
            case -2 -> "lowd";
            case 3 -> hold ? (r.nextBoolean() ? "lowg2" : "lowg") : "shortg";
            case 5 -> hold ? (r.nextBoolean() ? "lowa" : "lowa2") : "shorta";
            case 7 -> "shortb";
            default -> hold ? (r.nextBoolean() ? "lowe" : "lowe2") : (r.nextBoolean() ? "shorte" : "shorte2");
        };
        double rate = switch (note) { case -2, 3, 5, 7 -> 1; default -> pitch(note); };
        play(sample, .292 * gain, rate, delay, gate, BASS);
        if (hold && song != Song.MERSEY) {
            play("b" + pick(r, 0, 2, 4, 7), .119 * gain, pitch(note), delay + 5, 256, BASS);
        }
    }

    private void strum(SplittableRandom r, int n, int delay, int duration, double strength) {
        String sample = (duration < 540 ? "rake" : "open") + r.nextInt(6);
        double rate = pitch(n);
        if (duration <= 650 && (n == 3 || n == 5) && r.nextBoolean()) {
            sample = n == 3 ? "g" : r.nextBoolean() ? "a" : "a2";
            rate = 1;
        }
        play(sample, .54 * strength, rate, delay, duration, RHYTHM);
    }

    public void attack(long tick) {
        heat = Math.min(1, heat + .18);
        lastHit = tick;
    }

    public void step(long tick, int stage, int spin) { step(tick, stage, spin, false); }

    public void step(long tick, int stage, int spin, boolean riff) {
        step(tick, stage, spin, riff, false);
    }

    /** The pick plays on the band's eighths. Stage -1 is the unaccompanied pick, without a click. */
    public void step(long tick, int stage, int spin, boolean riff, boolean recovered) {
        int n = root(tick);
        int pos = (int)(tick / Groove.HALF % 8);
        long bar = tick / Groove.BAR;
        boolean lift = stage > formerStage;
        formerStage = stage;
        // Only BeatGuide knows when a weapon can fire. The backing keeps time silently at stage zero.
        if (stage >= 0 && pos % 2 == 0 && tick - lastHit > 25) heat *= .77;
        if (stage < 1 && !riff) return;
        var s = new Step(tick, bar, n, pos, stage, lift, riff, spin > 0);
        if (riff) arpeggiate(s, recovered);
        if (stage < 1) return;
        guitarLevel = spin > 0 ? .64 : riff ? .82 : 1;
        switch (song) {
            case ARENA -> arena(s);
            case BOOGIE -> boogie(s);
            case MERSEY -> mersey(s);
            case STREET -> street(s);
        }
    }

    private final class Step {
        final long tick, bar;
        final int n, pos, stage, lag;
        final boolean lift, busy, riff, beat, half, end;
        final SplittableRandom kit, low, guitar, lead;
        Step(long tick, long bar, int n, int pos, int stage, boolean lift, boolean riff, boolean spinning) {
            this.tick = tick; this.bar = bar; this.n = n; this.pos = pos; this.stage = stage;
            this.lift = lift; this.busy = riff || spinning; this.riff = riff;
            beat = pos % 2 == 0; half = pos % 4 == 0; end = bar % 4 == 3;
            kit = roll(tick, 1); guitar = roll(tick, 2); low = roll(tick, 3); lead = roll(tick, 4);
            lag = switch (song) {
                case BOOGIE -> (beat ? 0 : 86 + 3 * hook) + kit.nextInt(7);
                case MERSEY -> kit.nextInt(4, 13);
                case ARENA -> beat ? 8 : 14;
                case STREET -> 5;
            };
        }

        boolean sixth() { return pos == 2 || pos == 6 && hook != 0 || pos == 4 && hook == 3; }
        boolean streetStop() { return pos == 7 && (end || (hook + bar) % 4 == 2); }

        boolean reply(int gap) {
            if (busy || tick - lastLead < gap) return false;
            lastLead = tick;
            return true;
        }
    }

    /** Voice the current chord one string at a time, leaving the kit and bass random streams untouched. */
    private void arpeggiate(Step s, boolean recovered) {
        if (song == Song.STREET && s.streetStop()) return;
        if (song == Song.ARENA && s.pos % 4 == 3 && !recovered) return;
        // Reconstruct this half-bar from the band's seed, even when damage interrupts it midway.
        var hand = roll(s.tick / (Groove.BAR / 2), 5);
        boolean major = song == Song.MERSEY && chord == Chord.AUTO;
        int[] strings = major ? MAJOR : OPEN;
        int direction = hand.nextBoolean() ? 1 : -1;
        int string = direction > 0 ? (major ? 0 : 1) : strings.length - 1;
        for (int i = 0; i < s.pos % 4; i++) {
            if (string == 0 || string == strings.length - 1) direction = string == 0 ? 1 : -1;
            int skip = string + 2 * direction;
            string = skip >= 0 && skip < strings.length && hand.nextInt(4) == 0 ? skip : string + direction;
        }
        int degree = strings[string];
        if (song == Song.BOOGIE && s.sixth() && degree == 7) degree = 9;
        if (recovered) degree = degree == 12 ? 19 : degree < 4 ? 7 : 12;
        int gate = switch (song) {
            case MERSEY -> s.beat ? 560 : 425;
            case BOOGIE -> s.beat ? 386 : 217;
            case ARENA -> s.half ? 693 : 451;
            case STREET -> s.beat ? 272 : 189;
        };
        // Native takes B2, E3, B3, E4 and B4. Transpose the closest course, never the entire phrase.
        int nativeNote = degree < 0 ? -5 : degree == 0 ? 0 : degree <= 9 ? 7 : degree;
        String sample = switch (nativeNote) {
            case -5 -> "arp0";
            case 0 -> "arp1";
            case 7 -> "arp2";
            case 12 -> "arp3";
            default -> "answer";
        };
        double gain = (recovered ? .57 : s.half ? .46 : s.beat ? .407 : .352) * hand.nextDouble(.94, 1.06);
        play(sample, gain, pitch(s.n + degree - nativeNote), s.lag + 5, gate, RIFF);
    }

    /** The roomy half-bar kit belongs to Arena alone. Leave the spaces between the big chord hits open. */
    private void arena(Step s) {
        int i = s.pos, n = s.n;
        var k = s.kit;
        if (s.half) {
            play("boots", s.stage == 1 ? .46 : .29, .93, 8, 520, DRUMS);
            if (s.stage == 1) play("kick", .24, .91, 2, 350, DRUMS);
        } else if (s.beat) {
            play("clap", s.stage == 1 ? .55 : .37, .93 + k.nextDouble(.07), 14, 492, DRUMS);
            if (s.stage == 1) play("slap", .26, .89, 5, 268, DRUMS);
        }
        if (s.stage == 1 && i == 7) play("boots", .28, .99, 7, 234, DRUMS);
        if (s.stage < 2) return;
        if (s.half) {
            int take = i == 0 ? pick(k, 1, 3, 5, 9, 11) : pick(k, 0, 2, 4, 8, 10);
            if (i == 0 && (s.lift || s.bar % 4 == 0)) take = 7;
            else if (i == 4 && s.end) take = 6;
            else if (i == 4 && heat > .65 && k.nextDouble() < .32) take = 12;
            play("d" + take, s.lift ? .62 : .735, 1, 0, 1212, DRUMS);
            if (take == 7) play("crash", .27, .963, 7, 1530, DRUMS);
        }
        if (i == 3 && (hook == 2 || s.bar % 2 == 1)) play("kick", .27, .97, 10, 286, DRUMS);
        if (s.stage == 2 && i == 7) bass(s.low, n, 16, 228, .54);
        if (s.stage < 3) return;
        if (s.half) bass(s.low, n, 13, 530, s.lift ? .84 : 1.13);
        else if (s.beat || i == pickup) bass(s.low, n, 15, 246, .86);
        if (s.stage == 3 && i == 7) strum(s.guitar, n, 12, 216, .52);
        if (s.stage < 4) return;
        if (i == 0) strum(s.guitar, n, 6, hook == 0 ? 925 : 1510, 1.09);
        else if (i == 4 && (s.end || hook == 2)) strum(s.guitar, n, 11, 915, .95);
        else if (i == 6 && (s.bar % 2 == 1 || hook == 1)) strum(s.guitar, n, 9, 517, .92);
        else if (i == pickup && !s.end && i != 6) strum(s.guitar, n, 17, 244, .72);
        if (i == 4 && !s.end && (s.bar % 2 == 0 || s.tick - lastHit < 13) && s.reply(58)) {
            boolean bend = s.lead.nextInt(4) != 0;
            String note = bend ? "bend" : "pushe";
            int length = bend ? 1740 : 684;
            play(note, .31, pitch(n), 24, length, LEAD);
            play(note, .069, pitch(n) * .998, 293, length, LEAD);
        }
    }

    /** A late offbeat, alternating fifth/sixth double stops and walking bass make the shuffle audible. */
    private void boogie(Step s) {
        int i = s.pos, n = s.n;
        int lag = s.lag;
        if (s.half) play("kick", s.stage == 1 ? .45 : .53, 1.035, 3, 341, DRUMS);
        else if (s.beat) play(s.stage == 1 ? "slap" : "skin", .42, 1.115, 12, 273, DRUMS);
        if (!s.beat || s.stage >= 2) {
            play(s.beat ? "wash" : "hat", s.beat ? .25 : .43, s.beat ? 1.13 : .97, lag, 186, DRUMS);
        }
        if (s.stage < 2) return;
        if (i == 3 || i == 7 && (hook % 2 == 0 || s.end)) play("thump", .34, 1.04, lag, 183, DRUMS);
        if (i == 5 && s.kit.nextDouble() < .63) play("ghost", .24, 1.02, lag + 11, 167, DRUMS);
        if (i == 7 && s.end) play("tom", .37, 1.11, lag, 213, DRUMS);
        if (i == 0 && s.lift) play("open", .19, 1.07, 9, 325, DRUMS);
        if (s.stage == 2 && i == 7) bass(s.low, n, lag + 4, 160, .6);
        if (s.stage < 3) return;
        if (s.beat) {
            int delta = switch (i) {
                case 2 -> (hook + s.bar) % 2 == 0 ? 4 : 7;
                case 4 -> hook == 3 ? 9 : 7;
                case 6 -> pick(s.low, 9, 9, 10);
                default -> 0;
            };
            bass(s.low, n + delta, lag + 9, 337, .94);
        } else if (i == 7 || i == 3 && s.low.nextBoolean()) {
            bass(s.low, n + pick(s.low, 0, 7, 7, 9), lag + 8, 169, .71);
        }
        if (s.stage == 3 && i == 7) play("chick", .31, pitch(n), lag, 174, RHYTHM);
        if (s.stage < 4) return;
        if (s.beat) {
            play(s.sixth() ? "sixth" : "fifth", i == 0 ? .71 : .644, pitch(n), lag + 8, 373, RHYTHM);
            if (i == 0 && s.bar % 2 == 0 || i == 4 && s.end) {
                strum(s.guitar, n, lag + 17, 303, .59);
            }
        } else if (i != 5 || s.guitar.nextDouble() < .72) {
            boolean up = i == 3 || i == 7 || (i == 5 && hook == 1);
            play(up ? "chick" : "heel", up ? .578 : .454, pitch(n), lag + 6, 192, RHYTHM);
        }
        boolean answering = s.bar % 2 == 1;
        if (i == (answering ? 5 : hook == 2 ? 3 : 1) && (!answering || heat > .64) && s.reply(34)) {
            String shot = answering ? (s.lead.nextBoolean() ? "hammer" : "pushe")
                    : s.lead.nextBoolean() ? "curl" : "slidee";
            play(shot, .294, pitch(n), lag + 5, 488, LEAD);
            if (!answering || s.lead.nextBoolean()) {
                play(s.lead.nextBoolean() ? "hie" : "hia", .211, pitch(n), lag + 399, 335, LEAD);
            }
        }
    }

    /** Clean twelve-string courses, ringing upstrokes and a moving bass around a light backbeat. */
    private void mersey(Step s) {
        int i = s.pos, n = s.n;
        int lag = s.lag;
        if (i == 0 || i == 4 || i == 3 && s.stage >= 2) {
            play("kick", i == 3 ? .26 : .395, 1.11, 2, 257, DRUMS);
        }
        if (i == 2 || i == 6) {
            play("clap", .23, 1.12, 19, 288, DRUMS);
            play(s.stage == 1 ? "slap" : "skin", .35, 1.236, 6, 227, DRUMS);
        }
        if (!s.beat) play(i == 7 ? "jingle" : "tamb", i == 7 ? .33 : .234, 1.015, lag, 312, DRUMS);
        if (s.stage < 2) return;
        if (s.beat) play("hat", .3, 1.07, lag, 150, DRUMS);
        if (i == 5 && s.kit.nextBoolean()) play("ghost", .142, 1.08, lag + 2, 138, DRUMS);
        if (i == 7 && s.end) play("flam", .2, 1.24, 5, 285, DRUMS);
        if (i == 0 && s.lift) play("wash", .31, .94, 7, 276, DRUMS);
        if (s.stage == 2 && (i == 6 || i == 7)) bass(s.low, n + (i == 6 ? 0 : 7), lag, 228, .51);
        if (s.stage < 3) return;
        if (s.beat || i == 3 || i == 7 || (i == 5 && hook == 1)) {
            int interval = s.busy && !s.riff ? (i == 2 ? 7 : 0) : switch (i) {
                case 2 -> hook == 2 ? 7 : 4;
                case 3, 5 -> pick(s.low, 7, 9, 7);
                case 7 -> pick(s.low, 2, 4, 7);
                default -> 0;
            };
            bass(s.low, n + interval, 9, s.half ? 467 : 264, s.half ? .93 : .76);
        }
        if (s.stage == 3 && i == 7 && !s.riff) play("course", .27, pitch(n), 12, 271, RHYTHM);
        if (s.stage < 4) return;
        double rate = pitch(n);
        if (s.busy && !s.riff) {
            if (s.half) play("string", .44, rate, 9, 544, RHYTHM);
            return;
        }
        if (i == 0 || i == 4 && (s.end || hook % 2 == 1)) {
            play("chime", .47, rate, 12, i == 0 ? 1160 : 805, RHYTHM);
        } else if (i == 3 || i == 7 || i == 5 && hook == 2) {
            // These two upstrokes were recorded on G and A, respectively.
            boolean brush = s.guitar.nextBoolean();
            play(brush ? "brush" : "glint", .339, pitch(n - (brush ? 5 : 3)), 7, 238, RHYTHM);
        }
        if (!s.riff && i != 7 && (i != 3 || hook == 0)) {
            int degree = s.half ? 0 : s.beat ? 12 : (i == 5 && hook == 3 ? 4 : 7);
            String note = switch (degree) { case 7 -> "course"; case 12 -> "octave"; default -> "string"; };
            play(note, s.half ? .305 : .379, pitch(n + (degree == 4 ? 4 : 0)), lag + 11, s.half ? 576 : 357, RHYTHM);
        }
        if ((i == 5 || i == 1 && s.bar % 2 == 1) && s.reply(43)) {
            int lift = s.lead.nextBoolean() ? 2 : 4;
            play("course", .29, pitch(n + lift), 23, 280, LEAD);
            play("octave", .24, rate, 318, 310, LEAD);
        }
    }

    /** Double-time snare and gated sixteenths. Let the Gatling take the lead when its rotor is running. */
    private void street(Step s) {
        int i = s.pos, n = s.n;
        int pattern = (int)((hook + s.bar) % 4);
        boolean stop = s.streetStop();
        if (s.beat) {
            play("thump", .488, .982, 1, 284, DRUMS);
            if (s.stage >= 2) play("kick", .244, 1.064, 4, 243, DRUMS);
        } else if (!stop) {
            play(s.stage == 1 ? "slap" : "skin", .39, 1.03, 5, 263, DRUMS);
        }
        if (s.stage < 2) return;
        if (!stop) play(s.half ? "wash" : "hat", s.half ? .346 : .32, .98, 7, 203, DRUMS);
        boolean doubleKick = !stop && (s.half || i == 2 && pattern >= 2 || i == 5 && heat > .62 && pattern != 0
                || i == 3 && pattern == 1 || i == 6 && pattern == 0);
        if (doubleKick) play("kick", .37, 1.074, 151 + s.kit.nextInt(5), 158, DRUMS);
        if (i == 0 && (s.lift || s.bar % 2 == 0)) play("crash", .227, 1.04, 4, 1080, DRUMS);
        if (i == 6 && s.end) {
            play("tom", .41, 1.04, 143, 226, DRUMS);
            play("tom", .36, .84, 294, 298, DRUMS);
        }
        if (s.stage == 2 && i == 6) bass(s.low, n, 5, 222, .64);
        if (s.stage < 3 || stop) return;
        bass(s.low, i == 7 && hook == 0 ? n + 7 : n, 6, s.beat ? 264 : 184, s.beat ? 1 : .71);
        if (s.stage == 3 && i == 7) play("grind", .28, pitch(n), 7, 175, RHYTHM);
        if (s.stage < 4) return;
        boolean accent = i == pickup && s.bar % 2 == 1 || i == 0 && s.bar % 2 == 0
                || i == 4 && pattern == 3 || i == 2 && pattern == 1;
        if (accent) {
            play("stack", .571, pitch(n), 5, i == 0 ? 586 : 364, RHYTHM);
        } else if (!(i == 1 && s.bar % 2 == 0)) {
            play("grind", s.beat ? .48 : .388, pitch(n), 5, doubleKick ? 138 : 217, RHYTHM);
            if (i == 3 && pattern == 0 || i == 6 && pattern == 2) strum(s.guitar, n, 11, 229, .65);
            if (doubleKick || (i == 3 && s.guitar.nextBoolean())) {
                play("chug", .316, pitch(n), 154, 137, RHYTHM);
            }
        }
        if (i == (pattern < 2 ? 4 : 5) && (s.bar % 2 == 0 || heat > .65) && s.reply(38)) {
            play(s.lead.nextBoolean() ? "hammer" : "pushe", .264, pitch(n), 7, 317, LEAD);
            play(s.lead.nextBoolean() ? "hib" : "hig", .23, pitch(n), 307, 238, LEAD);
            if (pattern % 2 == 0) {
                play(s.lead.nextBoolean() ? "hia" : "hie", .22, pitch(n), 454, 243, LEAD);
            }
        }
    }
}
