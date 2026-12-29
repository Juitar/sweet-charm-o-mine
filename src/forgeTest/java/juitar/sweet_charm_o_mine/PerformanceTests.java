package juitar.sweet_charm_o_mine;

import io.netty.buffer.Unpooled;
import juitar.sweet_charm_o_mine.combat.*;
import juitar.sweet_charm_o_mine.music.Backline;
import juitar.sweet_charm_o_mine.music.SongChange;
import juitar.sweet_charm_o_mine.music.Backline.Song;
import juitar.sweet_charm_o_mine.network.Arrangement;
import juitar.sweet_charm_o_mine.network.BandInput;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static juitar.sweet_charm_o_mine.CombatTests.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class PerformanceTests {
    @GameTest(template = "range")
    public static void everyStyleFollowsTheChordAndSeed(GameTestHelper test) {
        var styles = new HashSet<List<Backline.Voice>>();
        var sounds = new HashSet<String>();
        for (var style : Backline.Song.values()) {
            for (int seed = 1; seed <= 8; seed++) {
                var first = new ArrayList<Backline.Voice>();
                var other = new ArrayList<Backline.Voice>();
                var a = new Backline(seed, style, first::add);
                var b = new Backline(seed, style, other::add);
                for (long t = 0; t < Groove.BAR * 8; t += Groove.HALF) {
                    if (t % Groove.BEAT == 0) { a.attack(t); b.attack(t); }
                    a.step(t, 4, 0);
                    b.step(t, 4, 0);
                    test.assertTrue(a.root(t) == b.root(t), "Unstable chord " + style);
                }
                test.assertTrue(!first.isEmpty() && first.equals(other), "Same inputs lost sync");
                for (var v : first) {
                    sounds.add(v.sound());
                    test.assertTrue(v.pitch() >= .5 && v.pitch() <= 2 && v.gain() > 0 && v.gain() <= 1
                            && v.lengthMs() > 0 && v.delayMs() >= 0, "Bad voice " + v);
                }
                test.assertTrue(styles.add(List.copyOf(first)), "Two styles or seeds produced the same take");
                for (var chord : Backline.Chord.values()) {
                    a.hold(chord);
                    if (chord != Backline.Chord.AUTO) {
                        for (int t = 0; t < 192; t += 6) {
                            test.assertTrue(a.root(t) == chord.semitones, "Manual chord lost during phrase");
                        }
                    }
                    var choice = new Arrangement(Arrangement.Style.valueOf(style.name()), chord);
                    var buf = new FriendlyByteBuf(Unpooled.buffer());
                    choice.encode(buf);
                    test.assertTrue(Arrangement.decode(buf).equals(choice), "Arrangement codec lost a chord");
                    buf.release();
                }
            }
        }
        for (String key : sounds) {
            test.assertTrue(PerformanceTests.class.getResource("/assets/sweet_charm_o_mine/sounds/backline/" + key + ".ogg") != null,
                    "Missing backing clip " + key);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void layerEntrances(GameTestHelper test) {
        var events = new ArrayList<Backline.Voice>();
        var score = new Backline(105, Backline.Song.ARENA, events::add);
        for (int layer = 0; layer <= 4; layer++) {
            events.clear();
            score.step(layer * Groove.BAR, layer, 0);
            var parts = events.stream().map(Backline.Voice::part).toList();
            test.assertTrue(!parts.contains(Backline.Part.PULSE), "Backing leaked a second metronome at layer " + layer);
            test.assertTrue(parts.contains(Backline.Part.DRUMS) == (layer >= 1), "Kick entrance changed");
            test.assertTrue(events.stream().anyMatch(v -> v.sound().matches("d[0-9]+")) == (layer >= 2), "Drum kit entrance");
            test.assertTrue(parts.contains(Backline.Part.BASS) == (layer >= 3), "Bass entrance");
            test.assertTrue(parts.contains(Backline.Part.RHYTHM) == (layer == 4), "Guitar entrance");
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void autoMusicFollowsGunWithoutGivingPickEffects(GameTestHelper test) {
        var auto = Arrangement.DEFAULT.song();
        test.assertTrue(auto.resolve(Technique.POWER_CHORD) == Song.ARENA && auto.resolve(Technique.SWEEP) == Song.BOOGIE
                && auto.resolve(Technique.ARPEGGIO) == Song.MERSEY && auto.resolve(Technique.SHRED) == Song.STREET,
                "The four techniques lost their default music");
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        Arrangement.DEFAULT.encode(buf);
        test.assertTrue(Arrangement.decode(buf).equals(Arrangement.DEFAULT), "Lost automatic choice");
        buf.release();
        var p = shooter(test, GWRItems.ironGun.get(), GROOVE.get());
        Performance.update(p);
        var first = Performance.state(p);
        test.assertTrue(first.technique() == Technique.NONE && first.backing().current() == Song.BOOGIE,
                "Standalone Groove should follow a fast gun without granting Sweep");
        p.setItemInHand(InteractionHand.MAIN_HAND, GWRItems.diamondShotgun.get().getDefaultInstance());
        Performance.update(p);
        var next = Performance.state(p);
        test.assertTrue(next.start() == first.start() && next.seed() == first.seed()
                && next.backing().current() == Song.MERSEY && next.technique() == Technique.NONE, "Shotgun transition");
        test.assertTrue(Arrangement.Style.STREET.resolve(Technique.SWEEP) == Song.STREET, "Manual choice was overridden");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void changeStyleOnDownbeat(GameTestHelper test) {
        var clock = new Groove(10, 12);
        for (int t = 10; t < 58; t += 12) clock.play(t);
        clock.advance(58);
        var arena = SongChange.settled(Song.ARENA);
        var change = arena.select(Song.BOOGIE, 60, clock);
        test.assertTrue(change.at(105) == Song.ARENA && change.at(106) == Song.BOOGIE, "Swap split a bar");
        test.assertTrue(change.select(Song.ARENA, 67, clock).equals(arena), "Reverting the gun left a pending swap");
        var latest = change.select(Song.MERSEY, 89, clock);
        test.assertTrue(latest.at(105) == Song.ARENA && latest.at(106) == Song.MERSEY
                && latest.select(Song.MERSEY, 106, clock).equals(SongChange.settled(Song.MERSEY)),
                "Rapid weapon changes must queue only the last selection");
        test.assertTrue(clock.level() == 1 && clock.start() == 10 && clock.next() == 58, "Music moved the combat clock");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void recoveryPlaysInsideTheArrangement(GameTestHelper test) {
        for (var song : Song.values()) {
            var original = new ArrayList<Backline.Voice>();
            var live = new ArrayList<Backline.Voice>();
            var track = new Backline(230, song, original::add);
            var pick = new Backline(230, song, live::add);
            var section = java.util.EnumSet.of(Backline.Part.PULSE, Backline.Part.DRUMS, Backline.Part.BASS);
            int notes = 0;
            for (int t = 0; t < 4 * Groove.BAR; t += Groove.HALF) {
                original.clear();
                live.clear();
                track.step(t, 4, 0);
                boolean active = t >= 41 && t < 41 + Arpeggio.DURATION;
                pick.step(t, 4, 0, active, t == 66 || t == 90);
                test.assertTrue(original.stream().filter(v -> section.contains(v.part())).toList()
                        .equals(live.stream().filter(v -> section.contains(v.part())).toList()), "Riff changed backing " + song);
                test.assertTrue(track.root(t) == pick.root(t), "Riff reharmonized the band");
                for (var v : live) {
                    if (v.part() != Backline.Part.RIFF) continue;
                    notes++;
                    test.assertTrue(active, "Riff leaked outside the window");
                    int course = switch (v.sound()) {
                        case "arp0" -> -5;
                        case "arp1" -> 0;
                        case "arp2" -> 7;
                        case "arp3" -> 12;
                        case "answer" -> 19;
                        default -> throw new AssertionError(v.sound());
                    };
                    int interval = Math.floorMod(course + (int)Math.round(12 * Math.log(v.pitch()) / Math.log(2))
                            - track.root(t), 12);
                    test.assertTrue(interval == 0 || interval == 7 || song == Song.MERSEY && interval == 4
                            || song == Song.BOOGIE && interval == 9, "Wrong chord tone " + song);
                    if (song == Song.BOOGIE && t % Groove.BEAT != 0) {
                        test.assertTrue(original.stream().anyMatch(d -> d.sound().equals("hat")
                                && d.delayMs() + 5 == v.delayMs()), "Pick missed the shuffle");
                    }
                }
            }
            test.assertTrue(notes >= 12 && notes <= 17, "Missing or doubled notes " + song);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void standalonePickAndFixedChords(GameTestHelper test) {
        var events = new ArrayList<Backline.Voice>();
        var pick = new Backline(103, Song.MERSEY, events::add);
        for (int t = 0; t < Arpeggio.DURATION; t += Groove.HALF) {
            events.clear();
            pick.hold(Backline.Chord.D5);
            pick.step(t, -1, 0, true, false);
            pick.hold(Backline.Chord.A5);
            pick.step(t, -1, 0, true, false);
            test.assertTrue(events.size() == 2 && events.stream().allMatch(v -> v.part() == Backline.Part.RIFF),
                    "Standalone pick opened a second band");
            test.assertTrue(events.get(0).sound().equals(events.get(1).sound())
                    && Math.abs(events.get(1).pitch() / events.get(0).pitch() - Backline.pitch(7)) < 1e-6,
                    "Held chord did not transpose the same string");
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void stylesHaveSeparateRhythmSections(GameTestHelper test) {
        var patterns = new HashSet<List<String>>();
        for (Song song : Song.values()) {
            var events = new ArrayList<Backline.Voice>();
            var score = new Backline(303, song, events::add);
            score.hold(Backline.Chord.E5);
            for (int layer = 1; layer <= 4; ++layer) {
                var pattern = new ArrayList<String>();
                for (int i = 0; i < 8; ++i) {
                    events.clear();
                    score.step(layer * Groove.BAR + i * Groove.HALF, layer, 0);
                    test.assertTrue(events.stream().noneMatch(v -> v.part() == Backline.Part.PULSE),
                            "Backing bypassed weapon recovery in " + song);
                    for (var v : events) {
                        if (v.part() == Backline.Part.DRUMS) pattern.add(i + "-" + v.sound());
                        test.assertTrue(layer >= 2 || v.part() == Backline.Part.PULSE || v.part() == Backline.Part.DRUMS,
                                "An instrument jumped the count-in");
                    }
                }
                if (layer == 1) test.assertTrue(patterns.add(pattern), "Same opening drums in two styles");
            }
            events.clear();
            for (int i = 0; i < 16; ++i) score.step((32 + i) * Groove.HALF, 4, 100, false);
            test.assertTrue(events.stream().noneMatch(v -> v.part() == Backline.Part.LEAD), "Solo fights the rotor");
            events.clear();
            for (int i = 0; i < 16; ++i) score.step((48 + i) * Groove.HALF, 4, 0, true);
            test.assertTrue(events.stream().noneMatch(v -> v.part() == Backline.Part.LEAD), "Solo masks recovery riff");
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void launcherCoreIsTaggedButArrowsStayVanilla(GameTestHelper test) {
        var launcher = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:obsidian_launcher"));
        boolean loaded = launcher != null && launcher != Items.AIR;
        var player = shooter(test, loaded ? launcher : GWRItems.diamondSniper.get(), DUNLOP_PICK.get(), GROOVE.get());
        var level = test.getLevel();
        var arrow = new Arrow(level, player);
        double base = arrow.getBaseDamage();
        level.addFreshEntity(arrow);
        test.assertTrue(arrow.getBaseDamage() == base && !arrow.getPersistentData().contains("scomBandId"), "Vanilla arrow changed");
        arrow.discard();
        if (loaded) {
            player.getAbilities().instabuild = true;
            var stack = player.getMainHandItem();
            Performance.update(player);
            Performance.input(player, new BandInput(BandInput.Action.PRESS, 0, 0));
            launcher.use(level, player, InteractionHand.MAIN_HAND);
            for (int i = 0; i < 6; ++i) launcher.inventoryTick(stack, level, player, 0, true);
            var rounds = level.getEntitiesOfClass(AbstractArrow.class, player.getBoundingBox().inflate(4), e -> e.getOwner() == player);
            test.assertTrue(rounds.size() == 1 && rounds.get(0).getPersistentData().getByte("scomTechnique") == Technique.POWER_CHORD.ordinal(),
                    "The actual launcher core missed the power chord route");
            rounds.forEach(Entity::discard);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void echoCannotHealOrOverdraw(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondShotgun.get(), DUNLOP_PICK.get(), LOOPER_PEDAL.get());
        Arpeggio.intercept(p, new LivingDamageEvent(p, p.damageSources().generic(), 5));
        float health = p.getHealth();
        float removed = Arpeggio.recover(p, 10, true);
        test.assertTrue(removed == 2.5f && p.getHealth() == health && Looper.recordedCount(p) == 0,
                "Echo exceeded the outstanding balance or recorded itself");
        test.assertTrue(Arpeggio.recover(p, 1, true) == 0, "Echo paid twice");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void powerChordLineOfSight(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondSniper.get(), DUNLOP_PICK.get());
        var enemy = test.spawn(EntityType.ZOMBIE, 5, 2, 6);
        enemy.setNoAi(true);
        float hp = enemy.getHealth();
        for (int y = 2; y <= 4; ++y) test.setBlock(5, y, 4, net.minecraft.world.level.block.Blocks.STONE);
        Solo.unleashPowerChord(p.serverLevel(), p, enemy.getBoundingBox().getCenter(), 1, 1, false);
        test.assertTrue(enemy.getHealth() == hp, "A wall should block the wave");
        enemy.discard();
        test.succeed();
    }
}
