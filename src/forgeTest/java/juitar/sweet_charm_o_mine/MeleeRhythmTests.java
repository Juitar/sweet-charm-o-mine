package juitar.sweet_charm_o_mine;

import com.mojang.authlib.GameProfile;
import juitar.sweet_charm_o_mine.client.BeatGuide;
import juitar.sweet_charm_o_mine.combat.Groove;
import juitar.sweet_charm_o_mine.combat.MeleeRhythm;
import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.combat.Technique;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;
import static net.minecraft.world.InteractionHand.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class MeleeRhythmTests {
    // FakePlayer skips the normal tick and is unconditionally invulnerable. Drive only the
    // equipment, recovery and use ticks needed to exercise real Player.attack / hurt calls.
    private static final class Fighter extends FakePlayer {
        Fighter(GameTestHelper test, Item item, Item... charms) {
            super(test.getLevel(), new GameProfile(UUID.randomUUID(), "scom-melee"));
            setPos(test.absoluteVec(new Vec3(5.5, 2, 2)));
            setYRot(0);
            setXRot(0);
            var gear = CuriosApi.getCuriosInventory(this).orElseThrow(IllegalStateException::new);
            for (int i = 0; i < charms.length; ++i) gear.setEquippedCurio("gear", i, new ItemStack(charms[i]));
            hold(item);
            attackStrengthTicker = 50;
        }

        void hold(Item item) {
            getAttributes().removeAttributeModifiers(getMainHandItem().getAttributeModifiers(EquipmentSlot.MAINHAND));
            setItemInHand(MAIN_HAND, new ItemStack(item));
            getAttributes().addTransientAttributeModifiers(getMainHandItem().getAttributeModifiers(EquipmentSlot.MAINHAND));
            resetAttackStrengthTicker();
        }

        void step() {
            ++attackStrengthTicker;
            if (isUsingItem()) updateUsingItem(getUseItem());
            Performance.update(this);
        }

        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
    }

    private static LivingEntity target(GameTestHelper test) {
        var cow = test.spawn(EntityType.COW, 5, 2, 4);
        cow.setNoAi(true);
        cow.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
        cow.setHealth(200);
        return cow;
    }

    private static DamageSource incoming(LivingEntity attacker) {
        // Bypass the test player's 60-tick spawn protection, preserving shield and direction checks.
        return new DamageSource(attacker.damageSources().mobAttack(attacker).typeHolder(), attacker) {
            @Override public boolean is(TagKey<DamageType> tag) {
                return tag == DamageTypeTags.BYPASSES_INVULNERABILITY || super.is(tag);
            }
        };
    }

    @GameTest(template = "range", batch = "groove_melee")
    public static void weaponGridAndSwap(GameTestHelper test) {
        var p = new Fighter(test, Items.DIAMOND_SWORD, GROOVE.get(), DUNLOP_PICK.get(), RESONANCE_TUNING_FORK.get());
        Performance.update(p);
        var sword = Performance.state(p);
        test.assertTrue(sword.spacing() == 12 && sword.window() == 4 && sword.technique() == Technique.NONE,
                "Sword should follow attack speed without a gun technique: " + sword);
        p.hold(Items.DIAMOND_AXE);
        Performance.update(p);
        var axe = Performance.state(p);
        test.assertTrue(axe.spacing() == 20 && axe.next() == sword.start() + 20 && axe.start() == sword.start()
                && BeatGuide.pulseAt(axe, axe.next()) && !BeatGuide.pulseAt(axe, axe.next() + 4),
                "Axe cooldown, click or phase was quantized: " + axe);
        p.getAttribute(Attributes.ATTACK_SPEED).setBaseValue(5);
        Performance.update(p);
        test.assertTrue(Performance.state(p).spacing() == 10, "Live attack speed modifier ignored");
        p.hold(Items.TRIDENT);
        Performance.update(p);
        test.assertTrue(Performance.state(p).stage() == 0, "Melee trident missing");
        p.hold(Items.DIAMOND_PICKAXE);
        Performance.update(p);
        test.assertTrue(Performance.state(p).stage() < 0, "Mining activated Groove");
        test.succeed();
    }

    @GameTest(template = "range", batch = "groove_melee")
    public static void directSwingOnly(GameTestHelper test) {
        var p = new Fighter(test, Items.DIAMOND_SWORD, GROOVE.get());
        var cow = target(test);
        var nearby = target(test);
        p.setOnGround(true);
        Performance.update(p);
        var first = Performance.state(p);
        p.attack(cow);
        var hit = Performance.state(p);
        test.assertTrue(hit.good() && hit.next() == first.start() + 12 && Math.abs(cow.getHealth() - 192.3) < .001,
                "Expected a single +10% sword strike: " + cow.getHealth() + " / " + hit);
        test.assertTrue(Math.abs(nearby.getHealth() - 199) < .001, "Sweep was boosted or did not land");
        var weak = new Fighter(test, Items.DIAMOND_SWORD, GROOVE.get());
        weak.setItemInHand(OFF_HAND, new ItemStack(Items.SHIELD));
        weak.resetAttackStrengthTicker();
        weak.attack(target(test));
        test.assertTrue(!Performance.state(weak).good(), "Uncharged hit scored");
        var idle = new Fighter(test, Items.TRIDENT, GROOVE.get());
        Performance.update(idle);
        target(test).hurt(idle.damageSources().playerAttack(idle), 4);
        test.assertTrue(!Performance.state(idle).good(), "Incidental damage counted as a swing");
        var plain = new Fighter(test, Items.DIAMOND_SWORD);
        var normal = target(test);
        plain.attack(normal);
        test.assertTrue(normal.getHealth() == 193 && Performance.state(plain).stage() < 0, "Damage changed without Groove");
        test.succeed();
    }

    @GameTest(template = "range", batch = "groove_melee")
    public static void swordShieldThenGun(GameTestHelper test) {
        var p = new Fighter(test, Items.DIAMOND_SWORD, GROOVE.get());
        p.setItemInHand(OFF_HAND, new ItemStack(Items.SHIELD));
        var enemy = target(test);
        var attack = incoming(enemy);
        Performance.update(p);
        long start = Performance.state(p).start();
        p.startUsingItem(OFF_HAND);
        test.assertTrue(!Performance.state(p).good(), "Raising an empty shield scored");
        for (int i = 1; i <= 49; ++i) {
            int t = i;
            test.runAfterDelay(i, () -> {
                p.step();
                if (t == 4) test.assertTrue(!p.isDamageSourceBlocked(attack), "Vanilla startup was shortened");
                if (t == 6 || t == 12) {
                    enemy.setPos(p.position().add(0, 0, 2));
                    test.assertTrue(p.isDamageSourceBlocked(attack), "Incoming hit would not be blocked");
                    p.hurt(attack, 4);
                    var blocked = Performance.state(p);
                    test.assertTrue(blocked.good() && blocked.lastGrade() == start + 6 && blocked.next() == start + 12
                            && p.getHealth() == 20, "One guard should score once: " + blocked);
                }
                if (t == 12) p.stopUsingItem();
                if (t == 12 || t == 24 || t == 36 || t == 48) {
                    var victim = target(test);
                    p.attack(victim);
                    double expected = t < 48 ? 7.7 : 8.05;
                    test.assertTrue(Math.abs(200 - victim.getHealth() - expected) < .001,
                            "Block/swing streak failed at " + t + " / " + Performance.state(p));
                }
                if (t == 49) {
                    p.hold(GWRItems.diamondSniper.get());
                    Performance.update(p);
                    var gun = Performance.state(p);
                    test.assertTrue(gun.start() == start && gun.stage() == 1 && gun.next() > start + 48,
                            "Changing to a gun reset the bar or replayed a strike: " + gun);
                    test.succeed();
                }
            });
        }
    }

    @GameTest(template = "range", batch = "groove_melee")
    public static void guardNeedsFreshTimedRaise(GameTestHelper test) {
        var p = new Fighter(test, Items.SHIELD, GROOVE.get());
        var attack = incoming(target(test));
        Performance.update(p);
        p.startUsingItem(MAIN_HAND);
        for (int i = 1; i <= 25; ++i) {
            int t = i;
            test.runAfterDelay(i, () -> {
                p.step();
                if (t == 14 || t == 25) {
                    test.assertTrue(p.isDamageSourceBlocked(attack), "No real block on main-hand shield");
                    p.hurt(attack, 3);
                    test.assertTrue(!Performance.state(p).good(), "Late or off-beat raise scored at " + t);
                }
                if (t == 15) p.stopUsingItem();
                if (t == 18) p.startUsingItem(MAIN_HAND);
                if (t == 25) test.succeed();
            });
        }
    }

    @GameTest(template = "range", batch = "groove_melee")
    public static void guardAcrossBarBoundary(GameTestHelper test) {
        var clock = new Groove(0, 12, 4);
        for (int t = 0; t < 36; t += 12) clock.play(t);
        clock.raiseGuard(39);
        clock.advance(48);
        test.assertTrue(clock.level() == 0 && clock.block(49) && clock.level() == 1 && !clock.block(49),
                "Pending guard was credited too early, lost across a bar, or paid twice");
        test.assertTrue(clock.play(49), "Guard consumed the following downbeat");
        clock.raiseGuard(60);
        clock.releaseGuard();
        test.assertTrue(!clock.block(66), "A released shield scored");
        clock.advance(96);
        test.assertTrue(clock.level() == 0, "An unconfirmed raise protected the streak");
        test.succeed();
    }

    @GameTest(template = "range", batch = "groove_melee")
    public static void fastGuardAndRecoveringWeapon(GameTestHelper test) {
        var fast = new Groove(0, 6);
        fast.raiseGuard(0);
        fast.advance(10);
        test.assertTrue(fast.block(10) && fast.next() == 12 && !fast.block(11),
                "Fast guard paid twice or left a stale slot");
        for (int t = 12; t < 48; t += 6) fast.play(t);
        fast.advance(48);
        test.assertTrue(fast.level() == 1, "A cue elapsed during the confirmed block and cost a layer");

        var p = new Fighter(test, GWRItems.ironGun.get(), GROOVE.get());
        Performance.update(p);
        long start = Performance.state(p).start();
        p.hold(Items.DIAMOND_SWORD);
        Performance.update(p);
        var sword = Performance.state(p);
        test.assertTrue(sword.start() == start && sword.next() == start + 12 && sword.spacing() == 12,
                "Swapping from a gun showed a cue before the sword recovered: " + sword);
        for (int i = 1; i <= 12; ++i) {
            int t = i;
            test.runAfterDelay(i, () -> {
                p.step();
                var guide = BeatGuide.at(Performance.state(p), start + t, 0, MeleeRhythm.canPlay(p));
                test.assertTrue(guide.open() == (t >= 11), "Strong-hit window disagreed at " + t);
                if (t == 10) {
                    p.setItemInHand(OFF_HAND, new ItemStack(Items.SHIELD));
                    test.assertTrue(MeleeRhythm.canPlay(p), "Offhand guard should still be available");
                    p.setItemInHand(OFF_HAND, ItemStack.EMPTY);
                }
                if (t == 12) {
                    p.attack(target(test));
                    test.assertTrue(Performance.state(p).good(), "First recovered strike failed");
                    test.succeed();
                }
            });
        }
    }
}
