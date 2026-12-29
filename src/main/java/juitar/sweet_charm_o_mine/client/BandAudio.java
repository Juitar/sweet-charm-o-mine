package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.music.Backline;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.Arpeggio;
import juitar.sweet_charm_o_mine.combat.Groove;
import juitar.sweet_charm_o_mine.combat.Duet;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.network.BandPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.*;

import static juitar.sweet_charm_o_mine.music.Backline.Part.*;

/** Preloaded short sounds through Minecraft's sound engine. The render clock only staggers attacks within a tick. */
final class BandAudio {
    private record Pending(long at, Backline.Voice voice) {}
    private static final PriorityQueue<Pending> QUEUE = new PriorityQueue<>(Comparator.comparingLong(Pending::at));
    private static final List<Take> SOUNDING = new ArrayList<>();
    private static final Map<String, SoundEvent> EVENTS = new HashMap<>();
    private static final String[] LEADS = {"hie", "hig", "hia", "hib", "highg"};
    private static Backline band, solo;
    private static Backline.Song song;
    private static long start, stepped = -1, lastSpin = -1, lastArp = -1, riffEnd, now, playhead, bendUntil;
    private static int seed, spinIndex, echoIndex, soloRoot;
    private static boolean playing, recovered;
    private static long lastPulse = -1;
    private static final Random variation = new Random();

    private BandAudio() {}

    private static final class Take extends AbstractTickableSoundInstance {
        final Backline.Part part;
        int ticks;
        final float gain;
        int age;

        Take(Backline.Voice v, float level) {
            super(EVENTS.computeIfAbsent(v.sound(), k -> SoundEvent.createVariableRangeEvent(SweetCharm.resource("backline/" + k))),
                    v.part() == FX || v.part() == RIFF ? SoundSource.PLAYERS : SoundSource.RECORDS,
                    SoundInstance.createUnseededRandom());
            relative = true;
            attenuation = Attenuation.NONE;
            pitch = (float) v.pitch();
            gain = volume = (float)v.gain() * level;
            ticks = Math.max(2, (v.lengthMs() + 49) / 50);
            part = v.part();
        }

        @Override public void tick() {
            if (++age >= ticks) stop();
            else if (ticks - age <= 2 && ticks >= 5) volume = gain * (ticks - age) / 3f;
        }

        void release() { ticks = Math.min(ticks, age + 3); }
        void end() { stop(); }
    }

    private static void add(Backline.Voice v) {
        if (v.gain() > 0 && QUEUE.size() < 64) QUEUE.add(new Pending(System.nanoTime() + v.delayMs() * 1_000_000L, v));
    }

    static void pump() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || mc.level == null || QUEUE.isEmpty()) return;
        long nanos = System.nanoTime();
        var cfg = ClientConfig.getConfigData();
        while (!QUEUE.isEmpty() && QUEUE.peek().at() <= nanos) {
            Pending next = QUEUE.remove();
            if (nanos - next.at() > 250_000_000L) continue;
            Backline.Voice v = next.voice();
            int volume = v.part() == FX || v.part() == RIFF ? cfg.techniqueVolume : cfg.bandVolume;
            if (volume <= 0) continue;
            Take instance = new Take(v, volume / 100f);
            mc.getSoundManager().play(instance);
            SOUNDING.add(instance);
        }
    }

    private static void cut(java.util.function.Predicate<Backline.Part> match) {
        QUEUE.removeIf(p -> match.test(p.voice().part()));
        SOUNDING.removeIf(s -> {
            if (!match.test(s.part)) return false;
            s.end();
            Minecraft.getInstance().getSoundManager().stop(s);
            return true;
        });
    }

    static void clear() {
        cut(p -> true);
        band = solo = null;
        playing = recovered = false;
        riffEnd = bendUntil = 0;
        lastSpin = lastArp = stepped = -1;
        lastPulse = -1;
    }

    static void snapshot(BandPacket s) {
        boolean live = s.stage() >= 0;
        if (!live && playing) {
            cut(part -> part != FX && part != RIFF);
            release(RIFF);
        }
        if (!live) band = null;
        boolean restart = !playing || start != s.start() || seed != s.seed();
        if (restart) lastPulse = -1;
        var selected = s.backing().at(playhead);
        if (live && (restart || song != selected)) {
            // Let sounding strings decay, but don't carry a scheduled answer into the new arrangement.
            QUEUE.removeIf(q -> q.voice().part() != FX);
            solo = null;
            song = selected;
            start = s.start();
            seed = s.seed();
            band = new Backline(seed, song, BandAudio::add);
            if (restart) stepped = -1;
        }
        if (band != null) band.hold(ClientConfig.getConfigData().chord);
        playing = live;
        if (s.riffEnd() != riffEnd) {
            if (s.riffEnd() > now && ClientConfig.getConfigData().techniqueVolume > 0) release(LEAD);
            release(RIFF);
            riffEnd = s.riffEnd();
            solo = null;
            recovered = false;
            lastArp = -1;
        }
    }

    private static void release(Backline.Part part) {
        QUEUE.removeIf(q -> q.voice().part() == part);
        for (Take take : SOUNDING) if (take.part == part) take.release();
    }

    static int root() {
        if (band != null) return band.root(Math.max(0, playhead - start));
        Backline.Chord fixed = ClientConfig.getConfigData().chord;
        return fixed == Backline.Chord.AUTO ? soloRoot : fixed.semitones;
    }

    static void looper(boolean recording) {
        if (recording) fx("click", .54, .85, 0, 135);
        else {
            fx("click", .37, 1.22, 0, 114);
            fx("ghost", .25, 1.15, 61, 175);
        }
        pump();
    }

    static void tick(BandPacket s, long time, long inputTick, BeatGuide guide) {
        now = time;
        // Only the backing and shot cues look ahead. Debt and cooldowns use actual game time.
        playhead = inputTick;
        snapshot(s);
        var engine = Minecraft.getInstance().getSoundManager();
        SOUNDING.removeIf(v -> v.isStopped() || !engine.isActive(v));
        long elapsed = playhead - start;
        if (band != null && elapsed >= 0) {
            long step = elapsed / Groove.HALF;
            if (step > stepped) {
                stepped = step;
                if (elapsed % Groove.HALF <= 1) {
                    long t = step * Groove.HALF;
                    boolean riff = riffEnd > now && ClientConfig.getConfigData().techniqueVolume > 0;
                    band.step(t, s.stage(), s.spin(), riff, recovered);
                    recovered = false;
                    // Play the written pulse even after an early hit, a missed shot or a rest.
                    if (s.duet() != null) {
                        int hand = s.duet().pulseHand(start + t);
                        double gain = s.stage() <= 1 ? .30 : .21;
                        if (hand == Duet.MAIN) add(new Backline.Voice("click", gain, .83, 0, 126, PULSE));
                        if (hand == Duet.OFF) add(new Backline.Voice("hat", gain, 1.34, 0, 105, PULSE));
                    }
                }
            }
            if (guide != null && guide.clickDue(lastPulse)) {
                lastPulse = guide.pulseId();
                boolean picking = s.mode() == Groove.Mode.ALTERNATE;
                boolean hat = picking ? !Groove.downstroke(lastPulse - start) : (lastPulse - start) % Groove.BEAT == 0;
                add(new Backline.Voice(hat ? "hat" : "click", s.stage() <= 1 ? .27 : .16,
                        picking && !hat ? .83 : 1.24, 0, 109, PULSE));
            }
        }
        double rate = Backline.pitch(root());
        if (band == null && riffEnd > now) {
            // Without Groove the damage window supplies the clock. Never open a second clock over the band.
            long position = Arpeggio.DURATION - (riffEnd - now);
            long step = position / Groove.HALF;
            if (position >= 0 && position % Groove.HALF <= 1 && step > lastArp) {
                lastArp = step;
                if (solo == null) solo = new Backline((int)riffEnd, Backline.Song.MERSEY, BandAudio::add);
                solo.hold(Backline.Chord.forRoot(root()));
                solo.step(step * Groove.HALF, -1, 0, true, recovered);
                recovered = false;
            }
        }
        // A bend takes the first beat of the two-beat gesture. Picking answers on the second.
        if (s.spin() > 0 && now >= bendUntil) {
            boolean blue = s.spin() > 100;
            int heat = blue ? s.spin() - 100 : s.spin();
            int gap = heat < 30 ? 12 : heat < 70 ? 6 : 3;
            long position = band == null ? now : elapsed;
            if (Math.floorMod(position, gap) == 0 && lastSpin != now) {
                lastSpin = now;
                spinIndex = Math.floorMod(spinIndex + (variation.nextInt(3) == 0 ? -1 : 1), LEADS.length);
                String sample = heat > 80 && variation.nextInt(6) == 0 ? "hammer" : LEADS[spinIndex];
                double gain = .183 + .00054 * heat;
                if (position % Groove.BEAT == 0) gain *= 1.12;
                add(new Backline.Voice(sample, gain, rate * (blue ? 1.12246 : 1), 0, gap * 50 + 22, FX));
            }
        }
        pump();
    }

    private static void fx(String key, double gain, double rate, int offset, int ms) {
        add(new Backline.Voice(key, gain, rate, offset, ms, FX));
    }

    static void cue(BandCue cue, boolean own, double distanceGain) {
        if (cue.echo() && !ClientConfig.getConfigData().looperAudio) return;
        if (own && band == null && (riffEnd <= now || cue.kind() == BandCue.Kind.RIFF)) soloRoot = cue.root();
        boolean twelveString = own && band != null && song == Backline.Song.MERSEY;
        int n = own ? root() : cue.root();
        double r = Backline.pitch(n);
        double g = (cue.echo() ? .55 : 1) * distanceGain;
        int v = cue.value();
        if (own && !cue.echo() && band != null) {
            switch (cue.kind()) {
                case BEND, DOWNSTROKE, UPSTROKE, SHOT, CHORD, FIELD, RECOVER, DASH -> band.attack(playhead - start);
                default -> {}
            }
        }
        switch (cue.kind()) {
            case CHORD -> {
                fx("open" + variation.nextInt(6), .76 * g, r, 0, 1210);
                fx("kick", .31 * g, .97, 9, 324);
            }
            case FIELD -> {
                fx("heavy", .89 * g, r, 0, 1650);
                fx("crash", .39 * g, .98, 17, 1330);
                fx("bend", .36 * g, r, 138, 1820);
            }
            case READY -> fx("ready", .64 * g, r, 0, 563);
            case DASH -> fx(variation.nextBoolean() ? "up" : "down", .8 * g, r, 0, 726);
            case NOTE -> {
                int index = v + 1;
                if (cue.echo() && v == 0) {
                    echoIndex = Math.floorMod(echoIndex + (variation.nextBoolean() ? 1 : -1), LEADS.length);
                    index = echoIndex;
                }
                fx(LEADS[Math.floorMod(index, LEADS.length)], .48 * g, r, Math.max(0, v) * 86, 356);
            }
            // A muted touch responds to damage immediately. The first pitched note belongs to the band.
            case RIFF -> fx("snap", .193 * g, r, 0, 111);
            case RECOVER -> {
                if (own && riffEnd > now) recovered = true;
                else fx("answer", .375 * g, r, 0, 364);
            }
            case SNAP, RESOLVE -> {
                boolean snap = cue.kind() == BandCue.Kind.SNAP;
                if (snap) cut(part -> part == RIFF);
                else release(RIFF);
                riffEnd = 0;
                recovered = false;
                solo = null;
                if (snap) fx("snap", .545 * g, r, 0, 189);
                else if (band == null) fx("resolve", .39 * g, r, 0, 604);
            }
            case HARMONIC -> fx(v > 0 ? "pushe" : "curl", .46 * g, r, 0, 649);
            case DOWNSTROKE -> {
                fx("down", .52 * g, r, 0, 445);
                fx("chug", .23 * g, r, 0, 138);
            }
            case UPSTROKE -> fx("up", .54 * g, r, 0, 380);
            case BEND -> {
                if (own && !cue.echo()) {
                    release(LEAD);
                    // The half-second bend is musical phrasing, independent of input tolerance.
                    bendUntil = now + 10;
                }
                fx("bend", .314 * g, r, 0, 586);
            }
            case ACCENT -> {
                if (twelveString) fx("resolve", .37 * g, r, 0, 525);
                else fx("accent", .42 * g, r, 0, 670);
            }
            case SKULL -> { fx("flam", .43 * g, 1, 0, 350); fx("heavy", .57 * g, r, 75, 851); }
            case WARD -> fx("slidee", .60 * g, r, 0, 920);
            case RUSH -> fx("down", .58 * g, r, 0, 604);
            case SHOT -> {
                if (twelveString) fx("snap", .255 * g, r, 0, 142);
                else fx("chug", .31 * g, r, 83, 162);
            }
        }
        pump();
    }
}
