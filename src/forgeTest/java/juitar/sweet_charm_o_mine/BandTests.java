package juitar.sweet_charm_o_mine;

import io.netty.buffer.Unpooled;
import juitar.sweet_charm_o_mine.client.BeatGuide;
import juitar.sweet_charm_o_mine.client.BeatHudMode;
import juitar.sweet_charm_o_mine.client.BandHudLayout;
import juitar.sweet_charm_o_mine.combat.*;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.events.DamageEvents;
import juitar.sweet_charm_o_mine.music.Backline;
import juitar.sweet_charm_o_mine.music.SongChange;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.network.BandInput;
import juitar.sweet_charm_o_mine.network.BandPacket;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

import static juitar.sweet_charm_o_mine.CombatTests.*;
import static juitar.sweet_charm_o_mine.network.BandInput.Action.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class BandTests {
    @GameTest(template = "range")
    public static void stackedArpeggioWrapsAtTheHealthBoundary(GameTestHelper test) {
        for (int hp = 1; hp <= 100; hp++) {
            for (int debt = 0; debt <= hp; debt++) {
                int marked = 0;
                for (int slot = 0; slot < 20; slot++) {
                    boolean expected = false;
                    for (int unit = slot; unit < hp; unit += 20) expected |= unit >= hp - debt;
                    boolean actual = BandHudLayout.heldInRow(hp, debt, slot);
                    if (actual != expected) test.fail("Incorrect held slot " + slot + " at " + hp + " HP, " + debt + " held");
                    if (actual) marked++;
                }
                test.assertTrue(marked == Math.min(20, debt), "Duplicate layer or missing half-heart");
            }
        }
        test.assertTrue(!BandHudLayout.heldInRow(23, 5, 20), "Never paint the absorption row");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void arpeggioMarksOnlyVisibleHealth(GameTestHelper test) {
        test.assertTrue(BandHudLayout.heldHealth(23, 5) == 5, "Debt must cross the ten-heart boundary");
        test.assertTrue(BandHudLayout.heldHealth(15, 4) == 4, "An odd current HP must keep both partial hearts");
        test.assertTrue(BandHudLayout.heldHealth(15.2f, 1.4f) == 2, "Round both displayed endpoints");
        test.assertTrue(BandHudLayout.heldHealth(15, .2f) == 1, "A fractional debt should remain visible");
        test.assertTrue(BandHudLayout.heldHealth(3, 12) == 3, "Lethal debt cannot tint empty slots");
        test.assertTrue(BandHudLayout.heldHealth(20, 0) == 0 && BandHudLayout.heldHealth(0, 3) == 0,
                "No stale hearts after recovery or death");
        for (int hp = 1; hp <= 80; hp++) {
            for (int debt = 1; debt <= hp; debt++) {
                test.assertTrue(BandHudLayout.heldHealth(hp, debt) == debt, "Wrong half-heart count");
            }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void grooveGrid(GameTestHelper test) {
        test.assertTrue(Groove.spacing(16, false) == 18 && Groove.spacing(20, false) == 24
                && Groove.spacing(24, false) == 24 && Groove.spacing(1.6, true) == 24, "Weapon grid mismatch");
        test.assertTrue(Groove.compensation(13, 18, .2) == 1.2, "Wait bonus must be capped");
        var grid = new Groove(0, 12);
        for (int i = 0; i < 16; i++) {
            test.assertTrue(grid.play(12L * i + (i % 2 == 0 ? -2 : 2)), "Boundary shot lost at " + i);
        }
        grid.advance(190);
        test.assertTrue(grid.level() == 4 && grid.accent(), "Full band did not unlock the downbeat");
        test.assertTrue(grid.play(192) && !grid.play(192), "One slot was awarded twice");
        grid.advance(240);
        test.assertTrue(grid.level() == 3, "A missed bar should release a single instrument");
        grid.play(240);
        grid.retime(240, 6);
        test.assertTrue(!grid.play(240), "Switching weapons replayed a consumed slot");
        test.succeed();
    }

    private static BandPacket guidePacket(Groove clock, long grade, boolean good) {
        return new BandPacket(clock.start(), 0, clock.level(), clock.next(), clock.spacing(), clock.window(), Groove.Mode.TAP, Technique.NONE,
                0, 0, 0, 0, 0, 0, 0, grade, good, 0, SongChange.settled(Backline.Song.ARENA), clock.duet(),
                clock.readyAt(), clock.correction());
    }

    @GameTest(template = "range", batch = "groove_window")
    public static void calibrationKeepsTheScoreAndCanRecover(GameTestHelper test) {
        var clock = new Groove(100, 24);
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            long fired = 102;
            for (int i = 0; i < 16; i++) {
                long nominal = 100 + i * 24L;
                test.assertTrue(clock.play(fired), "Lost a shot at " + fired);
                // The same two-tick offset must not be added again after each shot.
                clock.deferUntil(fired + 24, false);
                var snapshot = guidePacket(clock, fired, true);
                snapshot.encode(wire);
                var band = BandPacket.decode(wire);
                test.assertTrue(band.equals(snapshot) && band.next() == nominal + 26
                        && !BeatGuide.at(band, nominal + 24, 0).open()
                        && !BeatGuide.pulseAt(band, nominal + 24)
                        && BeatGuide.at(band, nominal + 26, 0).open()
                        && BeatGuide.pulseAt(band, nominal + 26), "Cue drifted or opened before recovery: " + band);
                fired += 24;
            }
            clock.advance(fired - 2);
            var full = guidePacket(clock, fired - 24, true);
            test.assertTrue(clock.level() == 4 && clock.accent() && BeatGuide.at(full, fired, 0).accent(full, 0),
                    "The delayed downbeat lost its accent");
            clock.deferUntil(fired - 5, false);
            test.assertTrue(clock.next() == fired - 2 && clock.correction() == 0 && clock.inTime(fired - 3),
                    "A shorter cooldown did not return to the original grid");
            var duet = new Groove(100, 24);
            duet.pair(100, 24, 28, 3);
            duet.fitPair(102, 100, false);
            var sync = new BandPacket.Sync(100, guidePacket(duet, -1, false));
            sync.encode(wire);
            var decoded = BandPacket.Sync.decode(wire);
            test.assertTrue(decoded.equals(sync) && !BeatGuide.at(decoded.state(), 101, 0).open()
                    && BeatGuide.at(decoded.state(), 102, 0).open() && duet.play(102)
                    && duet.duet().main() == 124 && duet.duet().off() == 112,
                    "Late main hand moved the reply or opened early");
        } finally {
            wire.release();
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void alternateStrokeTracksTheSongEvenAfterRests(GameTestHelper test) {
        test.assertTrue(Groove.Mode.ALTERNATE.interval(6) == 24 && Groove.Mode.SUSTAIN.interval(6) == 24,
                "Both sustained gestures need two full beats");
        var wire = new FriendlyByteBuf(Unpooled.buffer());
        var packet = new BandPacket(100, 4, 2, 100, 24, 3, Groove.Mode.ALTERNATE, Technique.SWEEP,
                0, 0, 0, 0, 0, 0, 0, -1, false, 0, SongChange.settled(Backline.Song.BOOGIE), null, 0, 0);
        packet.encode(wire);
        var state = BandPacket.decode(wire);
        wire.release();
        test.assertTrue(state.equals(packet) && state.continuous(), "Lost alternate picking in transit");
        for (int i = 0; i < 8; i++) {
            long beat = state.start() + 24L * i;
            var guide = BeatGuide.at(state, beat - 3, 0);
            test.assertTrue(guide.open() && guide.target() == beat
                    && guide.marker(state, 0) == (i % 2 == 0 ? Duet.MAIN : Duet.OFF)
                    && guide.marker(state, 1) == (i % 2 == 0 ? Duet.OFF : Duet.MAIN)
                    && Groove.downstroke(beat - state.start()) == (i % 2 == 0)
                    && BeatGuide.pulseAt(state, beat) && !BeatGuide.pulseAt(state, beat + 12)
                    && !BeatGuide.at(state, beat + 12, 0).open(),
                    "Gold/blue cadence slipped at " + i);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void duetAnswersOnTheMainGrid(GameTestHelper test) {
        for (int[] delays : new int[][]{{24, 20, 24, 24}, {24, 28, 24, 24}, {24, 32, 24, 48}, {24, 10, 24, 12},
                {28, 24, 24, 24}, {32, 20, 48, 24}, {30, 36, 48, 48}, {6, 6, 12, 12}, {12, 24, 12, 24}}) {
            var grid = new Groove(100, 24);
            grid.pair(100, delays[0], delays[1], 4);
            var stale = guidePacket(grid, -1, false);
            int gap = Math.min(delays[2], delays[3]) / 2;
            var wire = new FriendlyByteBuf(Unpooled.buffer());
            try {
                for (int t = 0; t <= 192; t++) {
                    grid.pair(100 + t, delays[0], delays[1], 4);
                    var state = guidePacket(grid, -1, false);
                    state.encode(wire);
                    var packet = BandPacket.decode(wire);
                    test.assertTrue(packet.equals(state), "Lost a hand on the wire");
                    var guide = BeatGuide.at(packet, 100 + t, 0);
                    boolean main = t % delays[2] == 0, off = t % delays[3] == gap;
                    test.assertTrue(!(main && off) && guide.open() == grid.inTime(100 + t)
                            && BeatGuide.pulseAt(packet, 100 + t) == (main || off), "Bad window at " + t);
                    if (main || off) {
                        var old = BeatGuide.at(stale, 100 + t, 0);
                        test.assertTrue(guide.target() == 100 + t && guide.duet().equals(old.duet())
                                && guide.marker(packet, 0) == (main ? Duet.MAIN : Duet.OFF)
                                && grid.play(100 + t), "Wrong hand at " + t);
                    }
                }
                test.assertTrue(grid.level() == 4 && grid.start() == 100, "Lost bar or phase");
            } finally {
                wire.release();
            }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void duetNeverMergesOrCrossesHands(GameTestHelper test) {
        var grid = new Groove(100, 24);
        grid.pair(100, 24, 20, 3);
        grid.fitPair(103, 0, false);
        var packet = guidePacket(grid, -1, false);
        test.assertTrue(!BeatGuide.at(packet, 102, 0).open() && grid.play(103)
                && grid.next() == 112 && grid.duet().hands() == Duet.OFF, "Late main stole a reply");
        grid.fitPair(127, 138, false);
        test.assertTrue(grid.next() == 124 && grid.duet().hands() == Duet.MAIN
                && grid.duet().after().next() == 136, "A cooldown moved the score");
        var locked = guidePacket(grid, -1, false);
        test.assertTrue(BeatGuide.pulseAt(locked, 124) && !BeatGuide.at(locked, 124, 0).open()
                && !BeatGuide.pulseAt(locked, 127) && grid.play(127), "Late recovery repeated the pulse");
        test.assertTrue(grid.next() == 136 && grid.play(138) && grid.play(145),
                "A legal early or late shot moved the next window");
        var spent = guidePacket(grid, 145, true);
        test.assertTrue(spent.duet().pulseHand(148) == Duet.MAIN && BeatGuide.pulseAt(spent, 148)
                && !BeatGuide.at(spent, 148, 0).open(), "An early shot erased or reopened the downbeat");
        grid.advance(181);
        test.assertTrue(grid.next() == 184 && grid.duet().hands() == Duet.OFF,
                "A missed note moved the pattern");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void metronomePlacementsShareTheSameHands(GameTestHelper test) {
        test.assertTrue(BeatHudMode.BOTH.lower && BeatHudMode.BOTH.crosshair
                && BeatHudMode.LOWER_ONLY.lower && !BeatHudMode.LOWER_ONLY.crosshair
                && !BeatHudMode.CROSSHAIR_ONLY.lower && BeatHudMode.CROSSHAIR_ONLY.crosshair
                && !BeatHudMode.OFF.lower && !BeatHudMode.OFF.crosshair, "Invalid metronome display options");
        var grid = new Groove(100, 24);
        var solo = BeatGuide.at(guidePacket(grid, -1, false), 100, 0);
        test.assertTrue(solo.onSide(0, -1) && solo.onSide(0, 1), "Single cue lost its mirror");
        grid.pair(100, 24, 20, 3);
        grid.fitPair(103, 0, false);
        var packet = guidePacket(grid, -1, false);
        var guide = BeatGuide.at(packet, 102, .5F);
        int lead = guide.marker(packet, 0), reply = guide.marker(packet, 1);
        test.assertTrue(!guide.open() && guide.distance(0) == 0 && guide.onSide(lead, 1) && !guide.onSide(lead, -1)
                && guide.onSide(reply, -1) && !guide.onSide(reply, 1), "Cooling hand moved the beat or crossed lanes");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void rhythmRowClearsSightAndArmor(GameTestHelper test) {
        var standard = BandHudLayout.beat(427, 240, 59, 49, true, 1, 0);
        test.assertTrue(standard.x() == 213 && standard.y() == 190, "Rhythm row left its approved hotbar anchor");
        for (int height : new int[]{240, 360, 480, 720}) {
            for (float scale : new float[]{.75f, 1f, 1.35f, 1.5f}) {
                for (int lift : new int[]{0, 12, 48}) {
                    for (int[] layout : new int[][]{{49, 49}, {59, 49}, {77, 59}, {59, 81}, {121, 49}, {49, 135}}) {
                        var beat = BandHudLayout.beat(427, height, layout[0], layout[1], false, scale, lift);
                        int left = beat.x() - (int) Math.ceil(BandHudLayout.BEAT_HALF_WIDTH * beat.scale());
                        int right = beat.x() * 2 - left;
                        int top = beat.y() - (int) Math.ceil(5 * beat.scale());
                        int bottom = beat.y() * 2 - top;
                        test.assertTrue(top >= height / 2 + 24 && left >= 0 && right < 427,
                                "Cue crossed the sight or viewport");
                        test.assertTrue((left > 213 || bottom < height - layout[0] + 10)
                                        && (right < 213 || bottom < height - layout[1] + 10),
                                "Cue covered the armor, health or mount row");
                        test.assertTrue(height - beat.reservedHeight() + 9 < top, "Selected name covers beat cues");
                    }
                }
            }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void pedalAndPickStayOutsideHotbar(GameTestHelper test) {
        for (int width : new int[]{320, 330, 384, 394, 401, 402, 427, 640, 960}) {
            for (float scale : new float[]{.75f, 1f, 1.35f, 1.5f}) {
                for (int offset : new int[]{0, 20, 120}) {
                    for (int mask = 1; mask <= 3; ++mask) {
                        boolean pedal = (mask & 1) != 0, pick = (mask & 2) != 0;
                        var dock = BandHudLayout.dock(width, 240, pedal && pick, scale, offset, Math.min(80, offset));
                        int limit = width / 2 - 120;
                        float pedalEdge = dock.x() + BandHudLayout.PEDAL_WIDTH * dock.scale();
                        float pickEdge = dock.pickX() + BandHudLayout.PICK_WIDTH * dock.scale();
                        test.assertTrue(dock.x() >= 2 && (!pedal || pedalEdge < limit) && (!pick || pickEdge < limit),
                                "Bottom-left HUD covered the offhand slot");
                        test.assertTrue(dock.pickY() - 4 * dock.scale() > 135 && dock.pedalY() + 11 * dock.scale() < 240,
                                "Indicators left the bottom-left safe area");
                        if (pedal && pick) test.assertTrue(pedalEdge < dock.pickX()
                                || dock.pickY() + 4 * dock.scale() < dock.pedalY(), "Pick overlaps Looper");
                    }
                }
            }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void looperStaysPutWhenPickAppears(GameTestHelper test) {
        for (int width : new int[]{320, 394, 401, 402, 427, 640}) {
            for (float scale : new float[]{.75f, 1f, 1.17f, 1.35f, 1.5f}) {
                for (int inset : new int[]{0, 20, 120}) {
                    var solo = BandHudLayout.dock(width, 240, false, scale, inset, 0);
                    var pair = BandHudLayout.dock(width, 240, true, scale, inset, 0);
                    test.assertTrue(solo.x() == pair.x() && solo.pedalY() == pair.pedalY()
                                    && solo.scale() == pair.scale(),
                            "A temporary Pick gauge moved or resized the Looper");
                }
            }
        }
        var narrow = BandHudLayout.dock(394, 240, true, 1, 0, 0);
        var standard = BandHudLayout.dock(427, 240, true, 1, 0, 0);
        test.assertTrue(narrow.x() == 7 && narrow.pickX() == 7 && narrow.pickY() < narrow.pedalY(),
                "Stack above the pedal when its neighbor would intrude on the offhand");
        test.assertTrue(standard.x() == 7 && standard.pickX() == 44 && standard.pedalY() == 223,
                "Regular windows should keep the approved side-by-side placement");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void beatGuideFollowsWeaponSlots(GameTestHelper test) {
        test.assertTrue(BeatGuide.at(BandPacket.OFF, 88, 0) == null, "Disabled guide still visible");
        for (int window = 1; window <= 7; ++window) {
            verifyGuideGrid(test, window);
        }
        test.succeed();
    }

    private static void verifyGuideGrid(GameTestHelper test, int window) {
        for (int spacing : new int[]{6, 12, 18, Groove.PHRASE, 36, 60}) {
            var clock = new Groove(31, spacing, window);
            var old = guidePacket(clock, -1000, false);
            for (long tick = 31; tick < 31 + Groove.BAR * 5; ++tick) {
                clock.advance(tick);
                var frame = BeatGuide.at(old, tick, 0);
                var late = BeatGuide.at(old, tick, .99f);
                test.assertTrue(frame.target() == clock.next() && frame.open() == clock.inTime(tick)
                        && late.open() == frame.open(), "Visual window left the server grid at " + tick + "/" + spacing);
                test.assertTrue(late.distance(0) <= frame.distance(0) && frame.distance(0) < 1,
                        "Arrow bounced or disappeared before its slot");
                if (clock.next() == tick) {
                    test.assertTrue(frame.distance(0) == 0 && frame.distance(1) < 1, "No advance warning of next shot");
                }
            }
        }
    }

    @GameTest(template = "range")
    public static void inputAndClickFollowThePlayableSlot(GameTestHelper test) {
        test.assertTrue(Groove.inputLead(0) == 1 && Groove.inputLead(100) == 2
                        && Groove.inputLead(1000) == 4, "Input lead is outside the client prediction budget");
        test.assertTrue(BeatGuide.inputTick(400, 8, 100) == 410 && BeatGuide.inputTick(510, 0, 0) == 511,
                "Prediction did not rebase at the server snapshot");
        long pulse = 400;
        for (int i = 1; i <= 32; ++i) {
            long expected = 400 + Groove.BEAT * i;
            pulse = BeatGuide.duetSample(pulse + Groove.BEAT, expected + (i % 3 - 1));
            test.assertTrue(pulse == expected, "A jittery sync moved a duet pulse");
        }
        test.assertTrue(BeatGuide.duetSample(400, 403) == 403 && BeatGuide.duetSample(400, 398) == 398,
                "A real clock change failed to re-anchor the duet");
        var clock = new Groove(100, 24);
        clock.deferUntil(131, false);
        var shifted = guidePacket(clock, -1000, false);
        test.assertTrue(!BeatGuide.pulseAt(shifted, 112) && !BeatGuide.pulseAt(shifted, 124)
                        && BeatGuide.pulseAt(shifted, 136), "Click still sounded on an unplayable slot");
        for (int latency : new int[]{0, 50, 100, 150, 200}) {
            int lead = Groove.inputLead(latency);
            for (long local = 128; local <= 140; ++local) {
                var guide = BeatGuide.at(shifted, local + lead, .9f);
                test.assertTrue(guide.open() == clock.inTime(local + lead), "HUD did not predict the arrival tick");
            }
        }
        test.assertTrue(clock.play(133), "Early edge of the shifted slot was lost");
        var early = guidePacket(clock, 133, true);
        test.assertTrue(!BeatGuide.pulseAt(early, 136) && BeatGuide.pulseAt(early, 160)
                && !BeatGuide.pulseAt(early, 142), "An already played cue clicked again");
        test.assertTrue(!BeatGuide.at(early, 160, 0, false).clickDue(136)
                && BeatGuide.at(early, 161, 0, true).clickDue(136)
                && !BeatGuide.at(early, 162, 0, true).clickDue(160),
                "Client-side recovery must release exactly one click inside the window");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void beatGuideDoesNotReissueSpentSlots(GameTestHelper test) {
        var clock = new Groove(80, 12);
        clock.play(80);
        var original = guidePacket(clock, 80, true);
        var before = BeatGuide.at(original, 90, .25f);
        test.assertTrue(before.open() && clock.play(90), "Early input should be inside the window");
        var early = guidePacket(clock, 90, true);
        var after = BeatGuide.at(early, 90, .25f);
        test.assertTrue(after.target() == 104 && !after.open() && after.feedback() == BeatGuide.Feedback.HIT
                && after.distance(0) == before.distance(1), "An early hit replayed or jumped the next marker");
        test.assertTrue(!clock.play(95), "The next marker should still be out of range");
        var miss = BeatGuide.at(guidePacket(clock, 95, false), 95, .5f);
        test.assertTrue(miss.feedback() == BeatGuide.Feedback.MISS && miss.target() == 104, "Bad shot stole a slot");
        clock.retime(95, Groove.PHRASE);
        var next = BeatGuide.at(guidePacket(clock, 95, false), 98, 0);
        test.assertTrue(next.target() == clock.next() && next.spacing() == Groove.PHRASE
                && next.feedback() == BeatGuide.Feedback.NONE, "Swap retained old shot spacing or grade flash");
        var fast = new Groove(80, Groove.HALF);
        test.assertTrue(fast.play(82), "Late six-tick shot rejected");
        var current = BeatGuide.at(guidePacket(fast, 82, true), 84, 0);
        test.assertTrue(current.open() && current.feedback() == BeatGuide.Feedback.NONE,
                "The previous hit flash covered the next slot");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void grooveSoloRequiresFreshInput(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GROOVE.get());
        Performance.update(p);
        Performance.input(p, new BandInput(PRESS, 0, 0));
        var first = fire(test, p).get(0);
        double boosted = first.getDamage();
        first.discard();
        var held = fire(test, p).get(0);
        test.assertTrue(boosted > held.getDamage() && !held.getPersistentData().getBoolean("scomOnBeat"),
                "Holding use should not inherit a press");
        held.discard();
        var snapshot = Performance.state(p);
        test.assertTrue(snapshot.good() && snapshot.technique() == Technique.NONE, "Solo Groove depends on the pick");
        test.runAfterDelay(snapshot.spacing(), () -> {
            var auto = fire(test, p).get(0);
            test.assertTrue(!auto.getPersistentData().getBoolean("scomOnBeat") && auto.getDamage() < boosted,
                    "Automatic shot on the exact next beat gained a bonus");
            auto.discard();
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void sweepAirDirections(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), DUNLOP_PICK.get());
        p.setOnGround(false);
        p.setYRot(0);
        for (int forward = -1; forward <= 1; ++forward) {
            for (int left = -1; left <= 1; ++left) {
                p.setXRot(left < 0 ? -85 : 85);
                for (int i = 0; i < CombatConfig.sweepHits.count(); ++i) Solo.onGraze(p);
                p.setDeltaMovement(0, -.24, 0);
                Performance.input(p, new BandInput(DASH, forward, left));
                Vec3 expected = new Vec3(left, 0, forward == 0 && left == 0 ? 1 : forward).normalize().scale(1.35);
                test.assertTrue(Performance.state(p).charge() == 0
                        && p.getDeltaMovement().distanceToSqr(expected.add(0, -.24, 0)) < 1e-10,
                        "Wrong air dash direction, speed or vertical motion at " + forward + ", " + left);
            }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void sweepAndNotes(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), DUNLOP_PICK.get(), GROOVE.get(), LOOPER_PEDAL.get());
        var target = test.spawn(EntityType.ZOMBIE, 5, 2, 7);
        target.setNoAi(true);
        p.setXRot(-82);
        for (int i = 1; i <= CombatConfig.sweepHits.count(); ++i) {
            var b = fire(test, p).get(0);
            Performance.hit(p, b, target, 1);
            Performance.hit(p, b, target, 1);
            test.assertTrue(Performance.state(p).charge() == i, "A piercing round charged twice");
            b.discard();
        }
        test.assertTrue(Looper.state(p).ticks() == 96, "Groove take should end after two whole bars");
        float health = target.getHealth();
        var dash = new BandInput(DASH, 1, 1);
        int recorded = Looper.recordedCount(p);
        p.setOnGround(true);
        p.setDeltaMovement(Vec3.ZERO);
        Performance.input(p, dash);
        test.assertTrue(Performance.state(p).charge() == CombatConfig.sweepHits.count()
                && p.getDeltaMovement().equals(Vec3.ZERO) && target.getHealth() == health
                && Looper.recordedCount(p) == recorded, "A grounded dash spent charge or played notes");
        p.setOnGround(false);
        p.setDeltaMovement(0, -.21, 0);
        double oldY = p.getDeltaMovement().y;
        Performance.input(p, dash);
        test.assertTrue(Performance.state(p).charge() == 0 && p.getDeltaMovement().horizontalDistance() > 1
                && p.getDeltaMovement().y == oldY, "Sweep must be a single horizontal dash");
        test.assertTrue(target.getHealth() < health && Looper.recordedCount(p) >= 2, "Sweep notes failed to attack or record");
        float after = target.getHealth();
        p.setDeltaMovement(Vec3.ZERO);
        Performance.input(p, dash);
        test.assertTrue(target.getHealth() == after && p.getDeltaMovement().equals(Vec3.ZERO), "Spent sweep repeated");
        target.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void riffOnlyPaysOncePerRound(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondShotgun.get(), DUNLOP_PICK.get(), GROOVE.get(), LOOPER_PEDAL.get());
        var event = new LivingDamageEvent(p, p.damageSources().generic(), 10);
        DamageEvents.applyDamageEffects(event);
        Performance.update(p);
        var s = Performance.state(p);
        test.assertTrue(event.getAmount() == 5 && s.original() == 5 && s.debt() == 5
                && s.riffEnd() == p.level().getGameTime() + 100, "Riff must hold exactly half for five seconds");
        var target = test.spawn(EntityType.ZOMBIE, 5, 2, 7);
        Performance.input(p, new BandInput(PRESS, 0, 0));
        var pellets = fire(test, p);
        test.assertTrue(pellets.size() > 1, "Expected actual shotgun pellets");
        pellets.forEach(b -> { Performance.hit(p, b, target, 1); b.discard(); });
        test.assertTrue(Performance.state(p).debt() == 3 && Looper.recordedCount(p) == 1, "One timed volley should save two");
        fire(test, p).forEach(b -> { Performance.hit(p, b, target, 1); b.discard(); });
        test.assertTrue(Performance.state(p).debt() == 2, "One untimed volley should save one");
        var retry = new LivingDamageEvent(p, p.damageSources().generic(), 4);
        DamageEvents.applyDamageEffects(retry);
        test.assertTrue(retry.getAmount() == 6 && Performance.state(p).riffEnd() == 0
                && Performance.state(p).cooldownEnd() > p.level().getGameTime(), "Second hit did not collect the balance");
        float hp = p.getHealth();
        test.assertTrue(Arpeggio.recover(p, 3, true) == 0 && p.getHealth() == hp, "An echo cannot create health");
        var cooldown = new LivingDamageEvent(p, p.damageSources().generic(), 4);
        DamageEvents.applyDamageEffects(cooldown);
        test.assertTrue(cooldown.getAmount() == 4, "Riff restarted during cooldown");
        target.discard();
        test.succeed();
    }

    @GameTest(template = "range", timeoutTicks = 130)
    public static void riffPersistsAcrossUnequip(GameTestHelper test) {
        // FakePlayer is permanently invulnerable and never ticks down spawn protection.
        // Exercise Player.actuallyHurt, including Forge mitigation and the LivingDamageEvent re-entry.
        var p = new net.minecraftforge.common.util.FakePlayer(test.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "riff-wearer")) {
            @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return false; }
            @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
                actuallyHurt(source, amount);
                return true;
            }
        };
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(GWRItems.diamondShotgun.get()));
        CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new)
                .setEquippedCurio("gear", 0, new ItemStack(DUNLOP_PICK.get()));
        var hit = new LivingDamageEvent(p, p.damageSources().generic(), 8);
        DamageEvents.applyDamageEffects(hit);
        float hp = p.getHealth();
        CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new).setEquippedCurio("gear", 0, ItemStack.EMPTY);
        p.setAbsorptionAmount(2);
        test.runAfterDelay(99, () -> {
            Performance.update(p);
            test.assertTrue(p.getHealth() == hp && Performance.state(p).debt() == 4, "Riff applied damage ticks or was erased");
        });
        test.runAfterDelay(100, () -> {
            Performance.update(p);
            test.assertTrue(p.getHealth() == hp - 4 && p.getAbsorptionAmount() == 2,
                    "Debt should settle once, even after unequipping. Actual hp=" + p.getHealth());
            Performance.update(p);
            test.assertTrue(p.getHealth() == hp - 4, "Double settlement");
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void looperStandaloneAndBonusGuard(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), LOOPER_PEDAL.get());
        ShotEffects.runBonus(() -> fire(test, p).forEach(Entity::discard));
        test.assertTrue(Looper.recordedCount(p) == 0, "A bonus projectile opened a take");
        fire(test, p).forEach(Entity::discard);
        test.assertTrue(Looper.recordedCount(p) == 1 && Looper.state(p).ticks() == 100, "Standalone take length wrong");
        Looper.runReplaying(() -> Looper.recordMusic(p, Looper.EffectType.HARMONIC, 5, 1));
        test.assertTrue(Looper.recordedCount(p) == 1, "Replay recursively recorded a note");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void gatlingUsesLeftHandPulse(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondGatling.get(), GROOVE.get());
        p.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
        Performance.update(p);
        Performance.input(p, new BandInput(BEND, 0, 0));
        test.assertTrue(!Performance.state(p).good(), "Bending without a live feed was accepted");
        var shot = fire(test, p).get(0);
        test.assertTrue(!shot.getPersistentData().getBoolean("scomOnBeat"), "Holding fire auto-played the beat");
        shot.discard();
        Performance.input(p, new BandInput(BEND, 0, 0));
        var next = fire(test, p).get(0);
        test.assertTrue(Performance.state(p).good() && next.getPersistentData().getBoolean("scomOnBeat"),
                "Left attack did not emphasize an active Gatling phrase");
        next.discard();
        test.runAfterDelay(24, () -> {
            var held = fire(test, p).get(0);
            test.assertTrue(!held.getPersistentData().getBoolean("scomOnBeat"), "Sustain survived its two beats");
            held.discard();
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void shredUsesLiveGatlings(GameTestHelper test) {
        var level = test.getLevel();
        var checks = new java.util.ArrayList<Runnable>();
        for (var id : new String[]{"ignitium_gatling", "skullcrusher_pulverizer"}) {
            var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:" + id));
            if (item == null || item == net.minecraft.world.item.Items.AIR) continue;
            var p = shooter(test, item, DUNLOP_PICK.get(), LOOPER_PEDAL.get());
            p.getAbilities().instabuild = true;
            var gun = p.getMainHandItem();
            p.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
            Performance.update(p);
            java.util.List<lykrast.gunswithoutroses.entity.BulletEntity> shots = java.util.List.of();
            for (int use = 1; shots.isEmpty() && use <= 60; ++use) {
                item.onUseTick(level, p, gun, gun.getUseDuration() - use);
                shots = level.getEntitiesOfClass(lykrast.gunswithoutroses.entity.BulletEntity.class,
                        p.getBoundingBox().inflate(4), b -> b.getOwner() == p);
            }
            test.assertTrue(!shots.isEmpty(), id + " did not actually fire");
            var target = test.spawn(EntityType.ZOMBIE, 5, 2, 7);
            target.setNoAi(true);
            float hp = target.getHealth();
            for (var b : shots) {
                test.assertTrue(b.getPersistentData().getByte("scomTechnique") == Technique.SHRED.ordinal(),
                        id + " did not route the live projectile");
                Performance.hit(p, b, target, 4);
                b.discard();
            }
            Performance.update(p);
            test.assertTrue(Performance.state(p).spin() > 0 && Looper.recordedCount(p) == 0,
                    id + " should spin but not record raw pellets");
            checks.add(() -> {
                Performance.update(p);
                test.assertTrue(target.getHealth() < hp && Looper.recordedCount(p) == 1, id + " harmonic missing");
                target.discard();
            });
        }
        if (net.minecraftforge.fml.ModList.get().isLoaded("gwrexpansions")) {
            int expected = net.minecraftforge.fml.ModList.get().isLoaded("bosses_of_mass_destruction") ? 2 : 1;
            test.assertTrue(checks.size() == expected, "Expected " + expected + " live GWRE Gatlings");
        }
        test.runAfterDelay(24, () -> {
            checks.forEach(Runnable::run);
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void tagRoutingAndPacketRoundTrip(GameTestHelper test) {
        test.assertTrue(Technique.of(new ItemStack(GWRItems.diamondGatling.get())) == Technique.SWEEP
                && Technique.of(new ItemStack(GWRItems.diamondShotgun.get())) == Technique.ARPEGGIO
                && Technique.of(new ItemStack(GWRItems.diamondSniper.get())) == Technique.POWER_CHORD, "GWR item tag routing");
        for (var id : new String[] {"skullcrusher_pulverizer", "ignitium_gatling"}) {
            var item = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:" + id));
            if (item != null && item != net.minecraft.world.item.Items.AIR) {
                test.assertTrue(Technique.of(new ItemStack(item)) == Technique.SHRED, "Missing Shred override " + id);
            }
        }
        var b = new FriendlyByteBuf(Unpooled.buffer());
        var packet = new BandPacket(100, -29, 4, 148, 24, 3, Groove.Mode.SUSTAIN, Technique.SHRED, 2, 4, 2.5f, 4, 211, 0, 48, 140, true, 200,
                new SongChange(Backline.Song.ARENA, Backline.Song.STREET, 148), null, 0, 0);
        packet.encode(b);
        test.assertTrue(packet.equals(BandPacket.decode(b)), "Band packet lost phase or spin");
        var cue = new BandCue(55, BandCue.Kind.FIELD, Vec3.ZERO, new Vec3(1, 2, 3), 4, true, -2);
        cue.encode(b);
        test.assertTrue(cue.equals(BandCue.decode(b)), "Echo cue mismatch");
        new BandInput(DASH, 32, -18).encode(b);
        test.assertTrue(BandInput.decode(b).equals(new BandInput(DASH, 1, -1)), "Invalid dash magnitude");
        b.release();
        test.succeed();
    }
}
