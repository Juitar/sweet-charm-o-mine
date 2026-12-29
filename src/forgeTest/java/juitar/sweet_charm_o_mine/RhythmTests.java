package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.client.BeatGuide;
import juitar.sweet_charm_o_mine.client.BeatUse;
import juitar.sweet_charm_o_mine.combat.*;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.BandInput;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.item.GunItem;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.List;

import static juitar.sweet_charm_o_mine.CombatTests.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;
import static net.minecraft.world.InteractionHand.*;

/** Exercise vanilla use and cooldown handling as well as the existing direct-volley fixtures. */
@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class RhythmTests {
    private static final BandInput PRESS = new BandInput(BandInput.Action.PRESS, 0, 0);
    private static final BandInput OFF_PRESS = new BandInput(BandInput.Action.OFF_PRESS, 0, 0);
    private static final BandInput BEND = new BandInput(BandInput.Action.BEND, 0, 0);

    private static void use(FakePlayer p, InteractionHand hand) {
        p.gameMode.useItem(p, p.level(), p.getItemInHand(hand), hand);
    }

    private static List<BulletEntity> rounds(FakePlayer p) {
        return p.level().getEntitiesOfClass(BulletEntity.class, p.getBoundingBox().inflate(3), b -> b.getOwner() == p);
    }

    private static void tick(FakePlayer p) {
        // Fake players aren't part of the live player tick list.
        p.getCooldowns().tick();
        Performance.update(p);
    }

    @GameTest(template = "range", batch = "sniper_cadence", timeoutTicks = 200)
    public static void everyLoadedSniperUsesItsOwnCooldown(GameTestHelper test) {
        var tag = ItemTags.create(ResourceLocation.tryParse("gunswithoutroses:gun/sniper"));
        var runs = new ArrayList<FakePlayer>();
        for (var item : ForgeRegistries.ITEMS) {
            if (!(item instanceof GunItem) || !item.getDefaultInstance().is(tag)) continue;
            for (int variant = 0; variant < 3; variant++) {
                var p = switch (variant) {
                    case 0 -> shooter(test, item, GROOVE.get());
                    case 1 -> shooter(test, item, GROOVE.get(), RESONANCE_TUNING_FORK.get());
                    default -> shooter(test, item, GROOVE.get(), RESONANCE_TUNING_FORK.get(), SNIPER_SCOPE.get());
                };
                Performance.update(p);
                var band = Performance.state(p);
                test.assertTrue(!band.continuous() && band.spacing() >= Technique.delay(p, p.getMainHandItem()),
                        "Sniper cannot play the scheduled grid: " + item);
                runs.add(p);
            }
            SweetCharm.LOG.info("Checking sniper cadence with plain, fork, fork + scope: {}", ForgeRegistries.ITEMS.getKey(item));
        }
        test.assertTrue(runs.size() >= 3, "No loaded sniper was exercised");
        for (int i = 1; i <= 144; i++) {
            int t = i;
            test.runAfterDelay(t, () -> {
                for (var p : runs) {
                    tick(p);
                    var band = Performance.state(p);
                    long now = band.start() + t;
                    var guide = BeatGuide.at(band, now, 0);
                    boolean cooling = p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem());
                    test.assertTrue(!cooling || !guide.open() && !BeatGuide.pulseAt(band, now),
                            "HUD or click led a cooling " + p.getMainHandItem() + " at tick " + t + " / " + band);
                    // Start late, then alternate centered shots and the earliest legal press.
                    boolean trigger = t == band.window() || t > band.window() && (now == band.next()
                            || (p.getMainHandItem().getDamageValue() & 1) == 1 && guide.open());
                    if (trigger) {
                        test.assertTrue(guide.open() && !cooling,
                                "Missing cue for " + p.getMainHandItem() + " at tick " + t);
                        Performance.input(p, PRESS);
                        use(p, MAIN_HAND);
                    }
                    var bullets = rounds(p);
                    test.assertTrue(trigger == !bullets.isEmpty(), "Detached shot on " + p.getMainHandItem() + " at " + t);
                    for (var b : bullets) {
                        test.assertTrue(b.getPersistentData().getBoolean("scomOnBeat"),
                                "Cue and volley disagreed on " + p.getMainHandItem() + " at tick " + t);
                        b.discard();
                    }
                    if (t == 144) {
                        test.assertTrue(Performance.state(p).stage() == 3 && p.getMainHandItem().getDamageValue() >= 4,
                                "Sniper broke its streak: " + p.getMainHandItem() + " / " + Performance.state(p));
                    }
                }
            });
        }
        test.runAfterDelay(145, test::succeed);
    }

    @GameTest(template = "range", batch = "sniper_cadence", timeoutTicks = 150)
    public static void repeatedLateSniperShotsFollowActualRecovery(GameTestHelper test) {
        var id = ResourceLocation.tryParse("gwrexpansions:cursium_sniper");
        var gun = ForgeRegistries.ITEMS.containsKey(id) ? ForgeRegistries.ITEMS.getValue(id) : GWRItems.diamondSniper.get();
        var p = shooter(test, gun, GROOVE.get());
        Performance.update(p);
        var initial = Performance.state(p);
        test.assertTrue(initial.spacing() == 24, "Expected a 24 tick sniper for drift regression");
        SweetCharm.LOG.info("Checking consecutive late shots on {}", ForgeRegistries.ITEMS.getKey(gun));
        for (int i = 1; i <= 130; i++) {
            int t = i;
            test.runAfterDelay(t, () -> {
                tick(p);
                var band = Performance.state(p);
                long now = p.level().getGameTime();
                var guide = BeatGuide.forPlayer(band, BeatGuide.inputTick(now, 0, 0), .99f, p);
                if (t > 2) {
                    int ready = ((t - 3) / 26 + 1) * 26;
                    long expected = initial.start() + ready;
                    test.assertTrue(band.next() == expected + Groove.inputLead(0) && band.readyAt() == expected && band.start() == initial.start(),
                            "Late recovery rounded to an unrelated grid at " + t + " / " + band);
                    test.assertTrue(guide.open() == (t >= ready) && guide.clickDue(expected - 24) == (t >= ready)
                            && (guide.distance(0) == 0) == (t >= ready), "Marker or click led recovery at " + t);
                }
                if (t % 26 == 2) {
                    Performance.input(p, PRESS);
                    use(p, MAIN_HAND);
                    var bullets = rounds(p);
                    test.assertTrue(!bullets.isEmpty() && bullets.stream().allMatch(b -> b.getPersistentData()
                            .getBoolean("scomOnBeat")), "Late shot rejected at " + t);
                    bullets.forEach(Entity::discard);
                }
                if (t == 130) {
                    test.assertTrue(band.stage() == 2, "Late shots lost the streak");
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "range", batch = "sniper_cadence")
    public static void clientRecoverySurvivesRoundTrip(GameTestHelper test) {
        var gun = GWRItems.diamondSniper.get();
        for (int latency : new int[]{0, 100, 150, 200}) {
            var server = shooter(test, gun, GROOVE.get());
            var local = shooter(test, gun, GROOVE.get());
            server.latency = latency;
            Performance.update(server);
            Performance.input(server, PRESS);
            use(server, MAIN_HAND);
            rounds(server).forEach(Entity::discard);
            Performance.update(server);
            var band = Performance.state(server);
            long sent = server.level().getGameTime();
            int lead = Groove.inputLead(latency);
            test.assertTrue(band.readyAt() == sent + 24, "Network prediction changed the real cooldown");
            // Vanilla starts a complete item timer when its confirmation arrives at the client.
            local.getCooldowns().addCooldown(gun, 24);
            var recovery = new BeatGuide.Recovery();
            test.assertTrue(band.next() == sent + 24 + lead,
                    "Network transit consumed the playable window at " + latency);
            for (int elapsed = 0; elapsed <= 24; ++elapsed) {
                long arrival = BeatGuide.inputTick(sent, elapsed, latency);
                var cue = recovery.guide(band, arrival, .99f, local);
                test.assertTrue(cue.target() == sent + 24 + lead && cue.pulseId() == sent + 24
                                && cue.open() == (elapsed == 24) && cue.clickDue(sent) == (elapsed == 24)
                                && (cue.distance(0) == 0) == (elapsed == 24),
                        "Client recovery lost or anticipated a click at " + latency + " ms / " + elapsed);
                local.getCooldowns().tick();
            }
            long localTarget = sent + 24 + lead;
            var edge = recovery.guide(band, localTarget + band.window(), 0, local);
            var expired = recovery.guide(band, localTarget + band.window() + 1, 0, local);
            test.assertTrue(edge.open() && edge.target() == localTarget && !edge.clickDue(sent + 24)
                            && !expired.open() && expired.pulseId() > edge.pulseId(),
                    "Client expired the calibrated cue early or replayed it");
            for (int i = 1; i <= 24 + lead; i++) {
                int t = i;
                test.runAfterDelay(t, () -> {
                    tick(server);
                    if (t != 24 + lead) return;
                    Performance.input(server, PRESS);
                    use(server, MAIN_HAND);
                    var bullets = rounds(server);
                    test.assertTrue(bullets.size() == 1 && bullets.get(0).getPersistentData().getBoolean("scomOnBeat"),
                            "Server rejected the first usable click at " + latency + " ms");
                    bullets.forEach(Entity::discard);
                });
            }
        }
        test.runAfterDelay(29, test::succeed);
    }

    @GameTest(template = "range")
    public static void sniperLateThenEarly(GameTestHelper test) {
        var plain = shooter(test, GWRItems.diamondSniper.get(), GROOVE.get());
        var fork = shooter(test, GWRItems.diamondSniper.get(), GROOVE.get(), RESONANCE_TUNING_FORK.get());
        for (var p : List.of(plain, fork)) {
            Performance.update(p);
            int w = p == plain ? 3 : 4;
            long start = Performance.state(p).start();
            int initial = p.getOffhandItem().getCount();
            for (int i = 1; i <= 48 + w; ++i) {
                int t = i;
                test.runAfterDelay(t, () -> {
                    tick(p);
                    var band = Performance.state(p);
                    boolean fired = t == w || t == 24 + w || t == 48 + w;
                    if (t > w) {
                        long expected = start + (t <= 24 + w ? 24 : 48) + w;
                        test.assertTrue(band.next() == expected + Groove.inputLead(0) && band.readyAt() == expected && band.start() == start
                                && band.correction() == w + Groove.inputLead(0), "Cooldown drifted off the score at " + t + ": " + band);
                        var local = BeatGuide.forPlayer(band, BeatGuide.inputTick(start + t, 0, 0), 0, p);
                        test.assertTrue(local.open() == fired && local.clickDue(expected - 24) == fired,
                                "Early HUD or click at " + t);
                    }
                    if (fired || t == 24 - w || t == 24 || t == 48) {
                        test.assertTrue(rounds(p).isEmpty(), "A released tap fired itself at " + t);
                        Performance.input(p, PRESS);
                        use(p, MAIN_HAND);
                    }
                    var shots = rounds(p);
                    test.assertTrue(shots.size() == (fired ? 1 : 0), "Unexpected shot at " + t + ", fork=" + (p == fork));
                    if (fired) {
                        test.assertTrue(shots.get(0).getPersistentData().getBoolean("scomOnBeat")
                                && p.getCooldowns().isOnCooldown(GWRItems.diamondSniper.get()),
                                "Lost the beat or bypassed the real cooldown");
                        shots.forEach(Entity::discard);
                    }
                    if (t == 48 + w) test.assertTrue(Performance.state(p).stage() == 1
                            && p.getOffhandItem().getCount() == initial - 3 && p.getMainHandItem().getDamageValue() == 3,
                            "Calibrated shots lost a layer, ammo or durability");
                });
            }
        }
        test.runAfterDelay(53, test::succeed);
    }

    @GameTest(template = "range")
    public static void localRecoveryDelaysTheMarkerAndClick(GameTestHelper test) {
        var gun = GWRItems.diamondSniper.get();
        var p = shooter(test, gun, GROOVE.get(), RESONANCE_TUNING_FORK.get());
        Performance.update(p);
        // Freeze a ready server snapshot. The local copy is still cooling, as can
        // happen after a predicted shot is confirmed a couple of frames later.
        var packet = Performance.state(p);
        long cue = packet.next();
        p.getCooldowns().addCooldown(gun, 3);
        var recovery = new BeatGuide.Recovery();
        for (int t = 0; t <= 3; t++) {
            var raw = BeatGuide.at(packet, cue + t, .99f);
            var actual = recovery.guide(packet, cue + t, .99f, p);
            test.assertTrue(raw.open() && raw.distance(0) == 0 && Performance.cooldownTicks(p, gun) == 3 - t,
                    "Recovery fixture must have an independently ready server");
            test.assertTrue(actual.target() == cue + 3 && actual.pulseId() == cue && actual.open() == (t == 3)
                            && (actual.distance(0) == 0) == (t == 3) && actual.clickDue(cue - 1) == (t == 3)
                            && !actual.clickDue(cue) && actual.distance(1) > raw.distance(1),
                    "Closing marker or click disagreed with local cooldown at " + t);
            p.getCooldowns().tick();
        }
        var next = cue + packet.spacing();
        p.getCooldowns().addCooldown(gun, 4);
        test.assertTrue(recovery.guide(packet, next - 2, 0, p).target() == next + 2,
                "The next shot reused the previous deadline");
        p.getCooldowns().removeCooldown(gun);
        test.assertTrue(recovery.guide(packet, next - 1, 0, p).target() == next,
                "Early recovery pulled the next cue forward");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void localRecoveryChecksOnlyTheCuedHands(GameTestHelper test) {
        var sniper = GWRItems.diamondSniper.get();
        var shotgun = GWRItems.diamondShotgun.get();
        var p = duet(test, sniper, shotgun);
        var packet = Performance.state(p);
        long start = packet.start();
        p.getCooldowns().addCooldown(sniper, 4);
        var recovery = new BeatGuide.Recovery();
        var lead = recovery.guide(packet, start, .9f, p);
        test.assertTrue(lead.duet().hands() == Duet.MAIN && !lead.open() && lead.distance(0) == 0
                        && lead.target() == start && lead.distance(1) == BeatGuide.at(packet, start, .9f).distance(1),
                "Ready offhand advertised a blocked main shot");
        var off = recovery.guide(packet, start + 12, 0, p);
        test.assertTrue(off.duet().hands() == Duet.OFF && off.open() && BeatGuide.pulseAt(packet, start + 12),
                "Cooling main hand hid an independent offhand shot");
        p.getCooldowns().addCooldown(shotgun, 1);
        var blocked = recovery.guide(packet, start + 12, .99f, p);
        test.assertTrue(!blocked.open() && blocked.distance(0) == 0 && !blocked.clickDue(start)
                && BeatGuide.pulseAt(packet, start + 12),
                "Offhand cue ignored its own cooldown");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void coolingPressNeverQueuesAUse(GameTestHelper test) {
        var gun = GWRItems.diamondSniper.get();
        for (int scenario = 0; scenario < 6; scenario++) {
            var p = shooter(test, gun, GROOVE.get());
            Performance.update(p);
            p.getCooldowns().addCooldown(gun, 2);
            if (scenario != 0) Performance.input(p, PRESS);
            if (scenario != 1) use(p, MAIN_HAND);
            switch (scenario) {
                case 2 -> p.setItemInHand(MAIN_HAND, new ItemStack(gun));
                case 3 -> p.setItemInHand(OFF_HAND, ItemStack.EMPTY);
                case 4 -> CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new)
                        .setEquippedCurio("gear", 0, ItemStack.EMPTY);
                case 5 -> p.setItemInHand(OFF_HAND, new ItemStack(GWRItems.ironGun.get()));
            }
            tick(p);
            tick(p);
            test.assertTrue(rounds(p).isEmpty() && p.getMainHandItem().getDamageValue() == 0,
                    "Orphaned press fired in scenario " + scenario);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void blockedSlotsKeepTheSongAndCombo(GameTestHelper test) {
        var clock = new Groove(0, 24);
        for (int t = 0; t < 96; t += 24) test.assertTrue(clock.play(t), "Lost setup shot");
        clock.advance(93);
        clock.deferUntil(99, false);
        test.assertTrue(clock.next() == 99 && !clock.inTime(98) && clock.inTime(99),
                "A small overrun must wait for recovery, without skipping a whole eighth");
        clock.deferUntil(100, false);
        test.assertTrue(clock.next() == 102 && clock.level() == 2 && clock.start() == 0,
                "A blocked slot shifted the song, spoiled the combo or left the grid");
        clock.play(102);
        clock.deferUntil(145, true);
        clock.advance(145);
        test.assertTrue(clock.level() == 1, "Holding fire could preserve a combo indefinitely");
        var p = shooter(test, GWRItems.diamondSniper.get(), GROOVE.get());
        Performance.update(p);
        var first = Performance.state(p);
        p.getCooldowns().addCooldown(p.getMainHandItem().getItem(), 31);
        Performance.update(p);
        var shifted = Performance.state(p);
        test.assertTrue(shifted.next() == first.start() + 36 && shifted.spacing() == 24
                && shifted.start() == first.start() && shifted.seed() == first.seed()
                && !BeatGuide.at(shifted, first.start() + 24, 0).open(), "Real weapon cooldown ignored");
        test.succeed();
    }

    private static FakePlayer duet(GameTestHelper test, GunItem lead, GunItem partner) {
        var p = shooter(test, lead, DUNLOP_PICK.get(), GROOVE.get(), LOOPER_PEDAL.get());
        p.getInventory().setItem(8, p.getOffhandItem());
        p.setItemInHand(OFF_HAND, new ItemStack(partner));
        Performance.update(p);
        return p;
    }

    private static void verifyVolley(GameTestHelper test, FakePlayer p, Technique style, boolean timed) {
        var shots = rounds(p);
        test.assertTrue(!shots.isEmpty(), "Missing " + style + " volley at "
                + (p.level().getGameTime() - Performance.state(p).start()) + " " + Performance.state(p).duet()
                + " offhand cooldown " + p.getCooldowns().getCooldownPercent(p.getOffhandItem().getItem(), 0));
        for (var b : shots) {
            var tag = b.getPersistentData();
            test.assertTrue(tag.getByte("scomTechnique") == style.ordinal()
                    && tag.getBoolean("scomOnBeat") == timed, "Wrong hand or pulse on " + style + ": " + tag);
            b.discard();
        }
    }

    @GameTest(template = "range")
    public static void mixedHandsShareOnlyTheBeat(GameTestHelper test) {
        var p = duet(test, GWRItems.diamondSniper.get(), GWRItems.diamondShotgun.get());
        var first = Performance.state(p);
        test.assertTrue(first.duet() != null && first.duet().hands() == Duet.MAIN, "Missing main beat");
        var hit = new LivingDamageEvent(p, p.damageSources().generic(), 8);
        Arpeggio.intercept(p, hit);
        test.assertTrue(hit.getAmount() == 4, "Offhand shotgun lost the riff");
        for (int i = 0; i <= 72; ++i) {
            int t = i;
            test.runAfterDelay(t, () -> {
                if (t > 0) tick(p);
                if (t % 12 != 0) return;
                boolean main = t % 24 == 0;
                var band = Performance.state(p);
                test.assertTrue(band.next() == first.start() + t && band.seed() == first.seed()
                        && band.backing().equals(first.backing()), "Duet lost the beat at " + t);
                // Exercise Use for the first pair, then use the dedicated offhand key for later replies.
                if (t <= 12) {
                    var action = BeatUse.press(p, true);
                    test.assertTrue(action == (main ? BandInput.Action.PRESS : BandInput.Action.OFF_PRESS)
                            && BeatUse.filter(p, MAIN_HAND) == (main ? null : InteractionResult.PASS)
                            && BeatUse.filter(p, OFF_HAND) == null, "Use selected or blocked the wrong gun at " + t);
                    Performance.input(p, new BandInput(action, 0, 0));
                } else {
                    Performance.input(p, main ? PRESS : OFF_PRESS);
                }
                use(p, main ? MAIN_HAND : OFF_HAND);
                verifyVolley(test, p, main ? Technique.POWER_CHORD : Technique.ARPEGGIO, true);
                if (t == 12) test.assertTrue(BeatUse.press(p, true) == null
                        && BeatUse.filter(p, OFF_HAND) == InteractionResult.PASS, "Both cooling guns accepted another tap");
                test.assertTrue(p.getMainHandItem().getDamageValue() == 1 + t / 24
                        && p.getOffhandItem().getDamageValue() == (t + 12) / 24, "Wrong barrel at " + t);
            });
        }
        test.runAfterDelay(73, test::succeed);
    }

    @GameTest(template = "range")
    public static void dualPulseNeedsFireAndDoesNotTransfer(GameTestHelper test) {
        var p = duet(test, GWRItems.diamondSniper.get(), GWRItems.ironGun.get());
        Performance.input(p, BEND);
        test.assertTrue(!Performance.state(p).good() && rounds(p).isEmpty(), "Left tap fabricated a shot or grade");
        use(p, OFF_HAND);
        verifyVolley(test, p, Technique.SWEEP, false);
        for (int i = 0; i < CombatConfig.sweepHits.count(); i++) Solo.onGraze(p);
        var state = Performance.state(p);
        test.assertTrue(state.technique() == Technique.SWEEP && state.charge() >= state.required(),
                "Ready offhand dash was inaccessible");
        p.setOnGround(false);
        Performance.input(p, new BandInput(BandInput.Action.DASH, 1, 0));
        test.assertTrue(Performance.state(p).charge() == 0 && p.getDeltaMovement().horizontalDistance() > 1,
                "Offhand Sweep did not dash");
        p.setItemInHand(OFF_HAND, new ItemStack(GWRItems.goldGun.get()));
        Performance.update(p);
        use(p, MAIN_HAND);
        verifyVolley(test, p, Technique.POWER_CHORD, false);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void offhandAloneNeedsAFreshTap(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondSniper.get(), DUNLOP_PICK.get(), GROOVE.get());
        var sniper = p.getMainHandItem();
        p.getInventory().setItem(8, p.getOffhandItem());
        p.setItemInHand(MAIN_HAND, ItemStack.EMPTY);
        p.setItemInHand(OFF_HAND, sniper);
        p.getCooldowns().addCooldown(sniper.getItem(), 2);
        Performance.update(p);
        test.assertTrue(!Performance.state(p).continuous(), "One offhand gun entered duet mode");
        Performance.input(p, PRESS);
        use(p, OFF_HAND);
        test.runAfterDelay(1, () -> {
            tick(p);
            test.assertTrue(rounds(p).isEmpty(), "Offhand fired before cooldown");
        });
        test.runAfterDelay(2, () -> {
            tick(p);
            test.assertTrue(rounds(p).isEmpty(), "Released offhand press fired after recovery");
            Performance.input(p, PRESS);
            use(p, OFF_HAND);
            verifyVolley(test, p, Technique.POWER_CHORD, true);
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void duetReturnsToTheBandAfterLateShots(GameTestHelper test) {
        var p = duet(test, GWRItems.diamondSniper.get(), GWRItems.diamondShotgun.get());
        long start = Performance.state(p).start();
        int window = Performance.state(p).window();
        // Press at the late edge, then return to center, then try both edges in succession.
        int[] taps = {window, 12 + window, 24, 36, 48 + window, 60 + window, 72 - window, 84 - window, 96};
        for (int i = 1; i <= 96; ++i) {
            int t = i;
            test.runAfterDelay(t, () -> {
                tick(p);
                for (int j = 0; j < taps.length; ++j) {
                    if (t != taps[j]) continue;
                    boolean main = j % 2 == 0;
                    var hand = main ? MAIN_HAND : OFF_HAND;
                    var state = Performance.state(p);
                    var guide = BeatGuide.forPlayer(state, start + t, 0, p);
                    test.assertTrue(guide.open() && guide.target() == start + 12L * j
                            && !p.getCooldowns().isOnCooldown(p.getItemInHand(hand).getItem()),
                            "A legal tap jammed or shifted at " + t + " " + state.duet());
                    Performance.input(p, main ? PRESS : OFF_PRESS);
                    use(p, hand);
                    verifyVolley(test, p, main ? Technique.POWER_CHORD : Technique.ARPEGGIO, true);
                    test.assertTrue(Performance.state(p).next() == start + 12L * (j + 1),
                            "Volley changed the following beat");
                }
            });
        }
        test.runAfterDelay(97, test::succeed);
    }

    @GameTest(template = "range")
    public static void duetSkipsOnlyTheExternallyBlockedSlot(GameTestHelper test) {
        var p = duet(test, GWRItems.diamondSniper.get(), GWRItems.diamondShotgun.get());
        var start = Performance.state(p).start();
        Performance.input(p, PRESS);
        use(p, MAIN_HAND);
        rounds(p).forEach(Entity::discard);
        p.getCooldowns().addCooldown(p.getMainHandItem().getItem(), 36);
        Performance.update(p);
        var grid = Performance.state(p).duet();
        test.assertTrue(grid.main() == start + 48 && grid.off() == start + 12, "Cooldown shifted the other hand");
        for (int i = 1; i <= 48; i++) {
            int t = i;
            test.runAfterDelay(t, () -> {
                tick(p);
                if (t == 12 || t == 36) {
                    Performance.input(p, OFF_PRESS);
                    use(p, OFF_HAND);
                    verifyVolley(test, p, Technique.ARPEGGIO, true);
                    test.assertTrue(Performance.state(p).duet().main() == start + 48, "Reply moved the main beat");
                } else if (t == 24) {
                    Performance.input(p, PRESS);
                    use(p, MAIN_HAND);
                    test.assertTrue(rounds(p).isEmpty(), "Played before ready");
                } else if (t == 48) {
                    test.assertTrue(rounds(p).isEmpty() && Performance.state(p).stage() == 1,
                            "Blocked beat fired automatically or broke the streak");
                    Performance.input(p, PRESS);
                    use(p, MAIN_HAND);
                    verifyVolley(test, p, Technique.POWER_CHORD, true);
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "range")
    public static void wrongHandCannotClaimTheBeat(GameTestHelper test) {
        for (var input : List.of(PRESS, OFF_PRESS)) {
            var p = duet(test, GWRItems.diamondSniper.get(), GWRItems.diamondShotgun.get());
            var first = Performance.state(p);
            Performance.input(p, input);
            test.assertTrue(rounds(p).isEmpty(), "Press packet fired without a vanilla use");
            use(p, OFF_HAND);
            verifyVolley(test, p, Technique.ARPEGGIO, false);
            test.assertTrue(!Performance.state(p).good() && Performance.state(p).next() == first.next(),
                    "Wrong hand consumed the downbeat");
            Performance.input(p, PRESS);
            use(p, MAIN_HAND);
            verifyVolley(test, p, Technique.POWER_CHORD, true);
        }
        var p = duet(test, GWRItems.diamondSniper.get(), GWRItems.diamondShotgun.get());
        Performance.input(p, OFF_PRESS);
        use(p, MAIN_HAND);
        verifyVolley(test, p, Technique.POWER_CHORD, false);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void identicalGunsShareTheVanillaCooldown(GameTestHelper test) {
        var gun = GWRItems.diamondSniper.get();
        var p = duet(test, gun, gun);
        Performance.input(p, PRESS);
        use(p, MAIN_HAND);
        use(p, OFF_HAND);
        test.assertTrue(Performance.state(p).duet() == null && rounds(p).size() == 1
                && p.getMainHandItem().getDamageValue() == 1 && p.getOffhandItem().getDamageValue() == 0,
                "The same item cannot have two independent cooldowns");
        verifyVolley(test, p, Technique.POWER_CHORD, true);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void tidalPairRetainsItsOwnAlternation(GameTestHelper test) {
        var flow = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:tidal_flow"));
        var ebb = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:tidal_ebb"));
        if (flow instanceof GunItem a && ebb instanceof GunItem b) {
            var p = duet(test, a, b);
            var start = Performance.state(p);
            test.assertTrue(start.mode() == Groove.Mode.ALTERNATE && start.duet() == null
                    && start.spacing() == Groove.PHRASE && start.technique() == Technique.SWEEP,
                    "Native pair was turned into a double-shot chord or lost Sweep");
            Performance.input(p, PRESS);
            use(p, MAIN_HAND);
            test.assertTrue(rounds(p).size() == 1 && p.getCooldowns().isOnCooldown(a) != p.getCooldowns().isOnCooldown(b),
                    "The right button alone must fire only one barrel");
            verifyVolley(test, p, Technique.SWEEP, false);
            for (int i = 1; i <= 92; i++) {
                int t = i;
                test.runAfterDelay(t, () -> {
                    tick(p);
                    // Skip the cue at tick 48, then tap two ticks early for 72.
                    if (t == 24 || t == 70) {
                        Performance.input(p, BEND);
                        test.assertTrue(Performance.state(p).good() && rounds(p).isEmpty(), "Attack fired a round");
                    }
                    if (t % 4 != 0) return;
                    use(p, p.getCooldowns().isOnCooldown(a) ? OFF_HAND : MAIN_HAND);
                    test.assertTrue(rounds(p).size() == 1, "Wrong barrel count at " + t);
                    verifyVolley(test, p, Technique.SWEEP, t >= 24 && t < 48 || t >= 72);
                    if (t % 8 == 4) test.assertTrue(p.getMainHandItem().getDamageValue() == p.getOffhandItem().getDamageValue(),
                            "Tidal pair stopped alternating at " + t);
                    if (t == 92) test.succeed();
                });
            }
            return;
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void alternatePickingRequiresBothWeaponsAndFreshFire(GameTestHelper test) {
        var flow = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:tidal_flow"));
        var ebb = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:tidal_ebb"));
        if (!(flow instanceof GunItem a && ebb instanceof GunItem b)) {
            test.succeed();
            return;
        }
        var p = duet(test, b, a);
        test.assertTrue(Performance.state(p).mode() == Groove.Mode.ALTERNATE, "Reversed pair lost alternate picking");
        Performance.input(p, BEND);
        test.assertTrue(!Performance.state(p).good() && rounds(p).isEmpty(), "Idle tap scored");
        use(p, MAIN_HAND);
        verifyVolley(test, p, Technique.SWEEP, true);
        long first = Performance.state(p).lastGrade();
        test.runAfterDelay(24, () -> {
            for (int i = 0; i < 24; ++i) p.getCooldowns().tick();
            Performance.input(p, BEND);
            test.assertTrue(Performance.state(p).lastGrade() == first, "One shot sustained two beat inputs");
            p.setItemInHand(OFF_HAND, new ItemStack(GWRItems.ironGun.get()));
            Performance.update(p);
            test.assertTrue(Performance.state(p).duet() != null && !Performance.state(p).continuous(),
                    "Unrelated gun kept the alternating mode");
            use(p, OFF_HAND);
            verifyVolley(test, p, Technique.SWEEP, false);
            test.succeed();
        });
    }
}
