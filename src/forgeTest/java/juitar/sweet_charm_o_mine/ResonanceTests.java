package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.client.BeatGuide;
import juitar.sweet_charm_o_mine.combat.*;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.events.DamageEvents;
import juitar.sweet_charm_o_mine.network.BandInput;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.KeybindContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;

import static juitar.sweet_charm_o_mine.CombatTests.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class ResonanceTests {
    @GameTest(template = "range", batch = "gear_tooltips")
    public static void pickHintsFollowHoveredGun(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get());
        var slots = CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new);
        String prefix = "tooltip.sweet_charm_o_mine.dunlop_pick.";
        // GWR's own appendHoverText reads Screen.hasShiftDown(), which is client-only.
        Function<ItemStack, List<Component>> hints = stack ->
                ForgeEventFactory.onItemTooltip(stack, player, new ArrayList<>(List.of(stack.getHoverName())),
                                TooltipFlag.Default.NORMAL).getToolTip().stream()
                        .filter(c -> c.getContents() instanceof TranslatableContents t && t.getKey().startsWith(prefix))
                        .toList();
        var sniper = new ItemStack(GWRItems.diamondSniper.get());
        test.assertTrue(hints.apply(sniper).isEmpty(), "Gun showed a technique without the pick");
        slots.setEquippedCurio("gear", 0, new ItemStack(DUNLOP_PICK.get()));
        test.assertTrue(hints.apply(player.getOffhandItem()).isEmpty(), "Ammo showed a gun technique");
        var guns = new LinkedHashMap<String, ItemStack>();
        guns.put("power_chord", sniper);
        guns.put("sweep", new ItemStack(GWRItems.diamondGatling.get()));
        guns.put("arpeggio", new ItemStack(GWRItems.diamondShotgun.get()));
        var gatling = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:ignitium_gatling"));
        if (gatling != null && gatling != Items.AIR) guns.put("shred", new ItemStack(gatling));
        guns.forEach((name, stack) -> {
            var lines = hints.apply(stack);
            test.assertTrue(lines.size() == 1 && lines.get(0).getContents() instanceof TranslatableContents t
                    && t.getKey().equals(prefix + name) && !lines.get(0).getString().contains(prefix)
                    && !lines.get(0).getString().contains("$s"), "Wrong hovered gun hint for " + name + ": " + lines);
        });
        int every = CombatConfig.pickHitsPerChord.count();
        try {
            CombatConfig.pickHitsPerChord.set(0);
            var line = hints.apply(sniper).get(0);
            test.assertTrue(line.getSiblings().stream().anyMatch(c -> c.getContents() instanceof TranslatableContents t
                    && t.getKey().equals(prefix + "power_chord.directional")), "Disabled radial wave still advertised");
        } finally {
            CombatConfig.pickHitsPerChord.set(every);
        }
        slots.setEquippedCurio("gear", 0, ItemStack.EMPTY);
        test.assertTrue(hints.apply(sniper).isEmpty(), "Gun kept a technique after removing the pick");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void shortGearHintsFollowEquipment(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GROOVE.get(), TABACCO_PIPE.get(), TABACCO_PIPE.get(), SHELL.get());
        var scope = new ItemStack(SNIPER_SCOPE.get());
        test.assertTrue(scope.getTooltipLines(p, TooltipFlag.Default.NORMAL).stream().anyMatch(line ->
                        line.getContents() instanceof TranslatableContents text
                                && text.getKey().equals("tooltip.sweet_charm_o_mine.sniper_scope.desc")
                                && text.getArgs().length == 1 && text.getArgs()[0] instanceof Component key
                                && key.getContents() instanceof KeybindContents binding
                                && binding.getName().equals("key.sweet_charm_o_mine.toggle_sniper_zoom")),
                "Scope tooltip must use the rebindable zoom key even before equipping");
        var slots = CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new);
        var fork = new ItemStack(RESONANCE_TUNING_FORK.get());
        var pick = new ItemStack(DUNLOP_PICK.get());
        var beat = new ItemStack(GROOVE.get());
        Function<ItemStack, List<String>> hints = stack ->
                stack.getTooltipLines(p, TooltipFlag.Default.NORMAL).stream()
                        .filter(c -> c.getContents() instanceof TranslatableContents t
                                && t.getKey().startsWith("tooltip.sweet_charm_o_mine."))
                        .map(c -> c.getString()).toList();
        test.assertTrue(hints.apply(beat).size() == 1 && hints.apply(pick).size() == 1,
                "Base gear should give one short description");
        var list = hints.apply(fork);
        String pipeName = TABACCO_PIPE.get().getDescription().getString();
        test.assertTrue(list.size() == 2 && list.get(1).contains(beat.getHoverName().getString())
                        && list.get(1).contains(pipeName) && list.get(1).indexOf(pipeName) == list.get(1).lastIndexOf(pipeName)
                        && list.get(1).contains(SHELL.get().getDescription().getString()),
                "Fork should preview unique compatible gear: " + list);
        var pocket = new ItemStack(COPPER_POCKET.get());
        var pocketHints = hints.apply(pocket);
        slots.setEquippedCurio("gear", 2, fork);
        test.assertTrue(hints.apply(pick).size() == 2 && hints.apply(beat).size() == 2
                        && hints.apply(new ItemStack(SHELL.get())).size() == 2
                        && hints.apply(new ItemStack(AMMO_BELT.get())).size() == 2
                        && hints.apply(pocket).equals(pocketHints),
                "Only compatible gear should show the extra hint while wearing a fork");
        slots.setEquippedCurio("gear", 2, ItemStack.EMPTY);
        test.assertTrue(hints.apply(pick).size() == 1, "Unequipping left a stale bonus");
        test.succeed();
    }

    @GameTest(template = "range", batch = "gear_tooltips")
    public static void gearHintsFollowSettings(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get());
        Function<ItemStack, List<String>> hints = stack -> stack.getTooltipLines(p, TooltipFlag.Default.NORMAL)
                .stream().filter(c -> c.getContents() instanceof TranslatableContents t
                        && t.getKey().startsWith("tooltip.sweet_charm_o_mine."))
                .map(c -> c.getString()).toList();
        var charm = new ItemStack(BULLET_SHELL_CHARM.get());
        var hat = new ItemStack(COWBOY_HAT.get());
        int capacity = CombatConfig.reserveCapacity.count();
        int count = CombatConfig.pierceCount.count();
        double bonus = CombatConfig.pierceBonus.get();
        double range = CombatConfig.spursRange.get();
        try {
            CombatConfig.spursRange.set(42.5);
            var spurs = hints.apply(new ItemStack(SPURS.get()));
            test.assertTrue(spurs.size() == 1 && spurs.get(0).contains("42.5"), "Spurs hint ignored range: " + spurs);
            CombatConfig.reserveCapacity.set(7);
            CombatConfig.pierceCount.set(4);
            CombatConfig.pierceBonus.set(12.5);
            var reserve = hints.apply(hat);
            var pierce = hints.apply(charm);
            test.assertTrue(reserve.size() == 1 && reserve.get(0).contains("7")
                            && pierce.size() == 1 && pierce.get(0).contains("4") && pierce.get(0).contains("12.5%"),
                    "Gear hints ignored live limits or fractional percentages: " + reserve + pierce);
            CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new)
                    .setEquippedCurio("gear", 0, new ItemStack(RESONANCE_TUNING_FORK.get()));
            var resonant = hints.apply(charm);
            test.assertTrue(resonant.size() == 2 && resonant.get(1).contains("10%"), "Missing fork pierce boost");
            CombatConfig.pierceCount.set(0);
            var disabled = hints.apply(charm);
            test.assertTrue(disabled.size() == 1 && !disabled.get(0).equals(pierce.get(0))
                    && !disabled.get(0).contains("tooltip."), "Disabled piercing still advertised a bonus");
        } finally {
            CombatConfig.spursRange.set(range);
            CombatConfig.reserveCapacity.set(capacity);
            CombatConfig.pierceCount.set(count);
            CombatConfig.pierceBonus.set(bonus);
        }
        test.succeed();
    }

    @GameTest(template = "range", batch = "groove_window")
    public static void adjustWindowDuringPerformance(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondSniper.get(), GROOVE.get());
        int original = CombatConfig.grooveWindow.count();
        try {
            Performance.update(p);
            var first = Performance.state(p);
            test.assertTrue(first.window() == 3, "Default timing window must be three ticks per side");
            Performance.input(p, new BandInput(BandInput.Action.PRESS, 0, 0));
            fire(test, p).forEach(Entity::discard);
            long next = Performance.state(p).next();
            for (int width : new int[]{1, 5, 2, 3}) {
                CombatConfig.grooveWindow.set(width);
                Performance.update(p);
                var band = Performance.state(p);
                test.assertTrue(band.window() == width && band.start() == first.start() && band.next() == next
                        && band.seed() == first.seed() && band.good(), "Changed timing replayed a shot or restarted the song");
                for (int side : new int[]{-1, 1}) {
                    test.assertTrue(BeatGuide.at(band, next + side * width, 0).open()
                            && !BeatGuide.at(band, next + side * (width + 1), 0).open(), "Wrong HUD edge for " + width);
                }
            }
            CombatConfig.grooveWindow.set(0);
            CombatConfig.grooveWindow.set(6);
            test.assertTrue(CombatConfig.grooveWindow.count() == 3, "Out-of-range timing value was accepted");
            var duet = new Groove(0, 24, 1);
            duet.pair(0, 24, 28, 1);
            duet.pair(3, 24, 28, 3);
            test.assertTrue(duet.play(3) && duet.next() == 24, "Widening used the old duet window for one tick");
        } finally {
            CombatConfig.grooveWindow.set(original);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void widthRespectsGridAndBars(GameTestHelper test) {
        var fast = new Groove(0, 6, 7);
        test.assertTrue(fast.window() == 2 && !fast.inTime(3), "Six-tick gun lost its off-beat gap");
        test.assertTrue(fast.nearBeat(5) && !fast.nearBeat(6), "The dash should follow full musical beats");
        var switched = new Groove(0, 12, 4);
        for (int i = 0; i < 12; ++i) switched.play(i * 12L);
        switched.retime(141, 30, 4);
        test.assertTrue(switched.level() == 3 && switched.next() == 150, "Switching reopened a completed bar");
        var clock = new Groove(0, 18, 4);
        for (int i = 0; i <= 9; ++i) {
            long t = i * 18L + 4;
            test.assertTrue(clock.play(t), "Dropped the last legal tick at " + t);
        }
        test.assertTrue(clock.level() == 3 && clock.next() == 180, "Late shots spoiled a completed bar");
        clock.retime(174, 18, 3);
        clock.retime(176, 18, 4);
        test.assertTrue(clock.play(176) && !clock.play(176), "Fork duplicated or missed the early boundary");
        clock.retime(176, 6, 4);
        test.assertTrue(clock.next() > 180 && clock.window() == 2, "A switch replayed a claimed target");
        var bend = new Groove(0, Groove.PHRASE, 4);
        test.assertTrue(bend.play(4) && bend.play(20) && !bend.play(43), "Gatling bend width is incorrect");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void forkMovesGuideWithoutRestart(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GROOVE.get());
        var gear = CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new);
        Performance.update(p);
        var before = Performance.state(p);
        long edge = before.next() + 4;
        test.assertTrue(before.window() == 3 && BeatGuide.at(before, edge - 1, 0).open()
                && !BeatGuide.at(before, edge, 0).open(), "Incorrect default window");
        gear.setEquippedCurio("gear", 1, new ItemStack(RESONANCE_TUNING_FORK.get()));
        gear.setEquippedCurio("gear", 2, new ItemStack(RESONANCE_TUNING_FORK.get()));
        Performance.update(p);
        var wide = Performance.state(p);
        test.assertTrue(wide.window() == 4 && wide.next() == before.next() && wide.seed() == before.seed()
                        && BeatGuide.at(wide, edge, .95f).open() && !BeatGuide.at(wide, edge + 1, 0).open(),
                "Fork stacked, restarted the song or left the HUD behind");
        test.runAfterDelay(4, () -> {
            Performance.input(p, new BandInput(BandInput.Action.PRESS, 0, 0));
            var shot = fire(test, p).get(0);
            test.assertTrue(shot.getPersistentData().getBoolean("scomOnBeat"), "Fourth tick did not earn a timed volley");
            shot.discard();
            long next = Performance.state(p).next();
            gear.setEquippedCurio("gear", 1, ItemStack.EMPTY);
            gear.setEquippedCurio("gear", 2, ItemStack.EMPTY);
            Performance.update(p);
            var removed = Performance.state(p);
            test.assertTrue(removed.start() == before.start() && removed.next() == next && removed.window() == 3,
                    "Removing the fork rewound a consumed slot or retained extra time");
            var held = fire(test, p).get(0);
            test.assertTrue(!held.getPersistentData().getBoolean("scomOnBeat"), "Fork bypassed fresh press");
            held.discard();
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void forkDoesNotBuffBullets(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), RESONANCE_TUNING_FORK.get(), SHELL.get(), SNIPER_SCOPE.get());
        var pellets = fire(test, p);
        test.assertTrue(pellets.size() == 2 && Math.abs(ShotEffects.delayFactor(p) - 1.16) < 1e-6,
                "Fork should ease the scope penalty and leave pellet count alone");
        for (var pellet : pellets) {
            test.assertTrue(Math.abs(pellet.getDamage() - 3.6) < 1e-5
                            && Math.abs(pellet.getHeadshotMultiplier() - 1.25) < 1e-5,
                    "Fork modified direct bullet or headshot damage");
            pellet.discard();
        }
        var other = shooter(test, GWRItems.ironGun.get(), SNIPER_SCOPE.get());
        test.assertTrue(Math.abs(ShotEffects.delayFactor(other) - 1.2) < 1e-6, "Resonance leaked to another player");
        var solo = shooter(test, GWRItems.ironGun.get(), RESONANCE_TUNING_FORK.get());
        var ordinary = fire(test, solo);
        test.assertTrue(ordinary.size() == 1 && ordinary.get(0).getDamage() == 6
                        && ShotEffects.delayFactor(solo) == 1 && Performance.state(solo).stage() == -1,
                "A fork on its own changed a shot or enabled the band");
        ordinary.forEach(Entity::discard);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void forkKeepsHalfDebtAndShortensOnlyRecovery(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondShotgun.get(), DUNLOP_PICK.get(), RESONANCE_TUNING_FORK.get());
        var initial = new LivingDamageEvent(p, p.damageSources().generic(), 10);
        DamageEvents.applyDamageEffects(initial);
        Performance.update(p);
        long now = p.level().getGameTime();
        var active = Performance.state(p);
        test.assertTrue(initial.getAmount() == 5 && active.debt() == 5 && active.riffEnd() == now + 100,
                "Fork altered the debt or riff length");
        var broken = new LivingDamageEvent(p, p.damageSources().generic(), 4);
        DamageEvents.applyDamageEffects(broken);
        var cooldown = Performance.state(p);
        test.assertTrue(broken.getAmount() == 9 && cooldown.cooldownTicks() == 48 && cooldown.cooldownEnd() == now + 48,
                "Broken riff lost damage or used the wrong cooldown");
        CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new).setEquippedCurio("gear", 1, ItemStack.EMPTY);
        Performance.update(p);
        test.assertTrue(Performance.state(p).cooldownTicks() == 48, "Riff cooldown changed after it started");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void sharedTimersAndHealing(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GHOST_POCKET_WATCH.get(), TABACCO_PIPE.get(),
                RESONANCE_TUNING_FORK.get(), RESONANCE_TUNING_FORK.get());
        p.setHealth(10);
        PocketWatch.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p));
        test.assertTrue(PocketWatch.state(p).ticks() == 360, "Watch did not charge in 18 seconds");
        TobaccoPipe.onWearerDamaged(p);
        for (int i = 0; i < CombatConfig.pipeBuffSeconds.count() * 20; ++i) TobaccoPipe.tickPlayer(p);
        test.assertTrue(Math.abs(p.getHealth() - 12.4) < .01, "Pipe did not receive exactly one healing bonus");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void widerChordAndGrazeLeaveProjectilesAlone(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondSniper.get(), DUNLOP_PICK.get());
        p.setPos(test.absoluteVec(new Vec3(5.5, 2, 2)));
        var enemy = test.spawn(EntityType.SKELETON, 5, 2, 8);
        enemy.setNoAi(true);
        enemy.setPos(p.position().add(0, 0, 6.35));
        float before = enemy.getHealth();
        Solo.chord(test.getLevel(), p, p.position(), 1, 4, true, false);
        test.assertTrue(enemy.getHealth() == before, "Control should be beyond the normal chord radius");
        var gear = CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new);
        gear.setEquippedCurio("gear", 1, new ItemStack(RESONANCE_TUNING_FORK.get()));
        Solo.chord(test.getLevel(), p, p.position(), 1, 4, true, false);
        test.assertTrue(enemy.getHealth() < before, "Resonant chord did not reach a target just outside base range");
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GWRItems.ironGun.get()));
        gear.setEquippedCurio("gear", 1, ItemStack.EMPTY);
        Performance.update(p);
        var arrow = new Arrow(test.getLevel(), enemy);
        Vec3 beside = p.getBoundingBox().getCenter().add(p.getBbWidth() / 2.0 + 1.65, 0, 0);
        Vec3 from = beside.add(0, 0, 2), to = beside.add(0, 0, -2);
        SoloThreats.pass(p, arrow, enemy, from, to);
        test.assertTrue(Performance.state(p).charge() == 0, "Unmodified graze radius is too wide");
        gear.setEquippedCurio("gear", 1, new ItemStack(RESONANCE_TUNING_FORK.get()));
        SoloThreats.pass(p, arrow, enemy, from, to);
        SoloThreats.pass(p, arrow, enemy, from, to);
        test.assertTrue(Performance.state(p).charge() == 2 && !arrow.isRemoved(),
                "One resonant graze should give two charges without consuming the arrow");
        arrow.discard();
        enemy.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void reserveAndMagazineOnlyImproveTheirOwnEffects(GameTestHelper test) {
        var gun = GWRItems.ironGun.get();
        var p = shooter(test, gun, MAGAZINE.get(), COWBOY_HAT.get(), RESONANCE_TUNING_FORK.get());
        var stack = p.getMainHandItem();
        test.assertTrue(Math.abs(ShotEffects.saveRate(gun, stack, p) - .24) < 1e-6, "Incorrect ammo saving bonus");
        ShotEffects.volley(p, stack, true, () -> {});
        test.assertTrue(Math.abs(ShotEffects.consumeMagazineCooldownFactor(p) - .7) < 1e-6
                        && ShotEffects.consumeMagazineCooldownFactor(p) == 1,
                "Saved ammo should reduce one cooldown only");
        var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p);
        int interval = (int) Math.ceil(gun.getFireDelay(stack, p) / 1.2);
        for (int i = 1; i < interval; ++i) {
            ++p.tickCount;
            CowboyHat.tick(tick);
        }
        test.assertTrue(CowboyHat.count(p, InteractionHand.MAIN_HAND) == 0, "Reserve gained too early");
        ++p.tickCount;
        CowboyHat.tick(tick);
        test.assertTrue(CowboyHat.count(p, InteractionHand.MAIN_HAND) == 1, "Faster reserve interval was ignored");
        test.succeed();
    }

    @GameTest(template = "range", timeoutTicks = 140)
    public static void shorterLooperKeepsItsTake(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), LOOPER_PEDAL.get(), RESONANCE_TUNING_FORK.get());
        fire(test, p).forEach(Entity::discard);
        test.assertTrue(Looper.state(p).ticks() == 100 && Looper.recordedCount(p) == 1,
                "Fork modified what the pedal recorded");
        test.runAfterDelay(100, () -> {
            Looper.update(p);
            var cooldown = Looper.state(p);
            test.assertTrue(cooldown.phase() == LooperTimer.Phase.COOLDOWN && cooldown.ticks() == 192,
                    "Looper should cool down in 9.6 seconds without rounding to seconds");
            test.succeed();
        });
    }
}
