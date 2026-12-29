package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.combat.HellsBell;
import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.combat.Solo;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.events.DamageEvents;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.function.Consumer;

import static juitar.sweet_charm_o_mine.CombatTests.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class HellsBellTests {
    private static LivingEntity target(GameTestHelper test, int x) {
        var mob = test.spawn(EntityType.IRON_GOLEM, x, 2, 5);
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        return mob;
    }

    private static void hit(LivingEntity victim, DamageSource source, float amount) {
        victim.invulnerableTime = 0;
        victim.hurt(source, amount);
        victim.setDeltaMovement(Vec3.ZERO);
    }

    @GameTest(template = "range", batch = "bell")
    public static void fixedWindowAcrossDamageTypes(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var victim = target(test, 4);
        var bullet = new BulletEntity(test.getLevel(), p);
        var resonance = test.getLevel().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(Solo.RESONANCE);
        test.assertTrue(CombatConfig.bellDelay.initial == 40 && CombatConfig.bellDelay.count() == 40,
                "Expected a 40-tick default and active bell interval");
        hit(victim, p.damageSources().thrown(bullet, p), 2);
        hit(victim, p.damageSources().playerAttack(p), 4);
        hit(victim, p.damageSources().indirectMagic(bullet, p), 3);
        hit(victim, p.damageSources().explosion(p, p), 5);
        test.runAfterDelay(20, () -> test.assertTrue(victim.getHealth() == 100,
                "The bell still paid at the old 20-tick deadline"));
        test.runAfterDelay(39, () -> {
            hit(victim, new DamageSource(resonance, p), 6);
            test.assertTrue(victim.getHealth() == 100, "Paid a hit before the toll");
        });
        test.runAfterDelay(40, () -> {
            test.assertTrue(victim.getHealth() == 80, "Mixed damage was lost or refreshed: " + victim.getHealth());
            hit(victim, p.damageSources().playerAttack(p), 1);
            test.assertTrue(victim.getHealth() == 80, "Next burst did not start a fresh window");
        });
        test.runAfterDelay(79, () -> test.assertTrue(victim.getHealth() == 80, "Second toll paid early"));
        test.runAfterDelay(80, () -> {
            test.assertTrue(victim.getHealth() == 79, "A toll was captured again or overlapped the next window");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell_fork")
    public static void forkSnapshotsDelayAndOneDamageBonus(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get(), RESONANCE_TUNING_FORK.get());
        var ringing = target(test, 3);
        var normal = target(test, 7);
        var bullet = new BulletEntity(test.getLevel(), p);
        var gear = CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new);
        ringing.hurt(p.damageSources().thrown(bullet, p), 15);
        gear.setEquippedCurio("gear", 1, ItemStack.EMPTY);
        normal.hurt(p.damageSources().playerAttack(p), 10);
        test.runAfterDelay(39, () -> {
            ringing.hurt(p.damageSources().playerAttack(p), 5);
            gear.setEquippedCurio("gear", 1, new ItemStack(RESONANCE_TUNING_FORK.get()));
            normal.hurt(p.damageSources().playerAttack(p), 5);
        });
        test.runAfterDelay(40, () -> test.assertTrue(normal.getHealth() == 85 && ringing.getHealth() == 100,
                "Equipping the fork mid-window changed a pending toll"));
        test.runAfterDelay(65, () -> {
            ringing.hurt(p.damageSources().thrown(bullet, p), 5);
            test.assertTrue(ringing.getHealth() == 100 && ringing.hurtTime == 0, "Resonant toll paid early");
        });
        test.runAfterDelay(66, () -> {
            var source = ringing.getLastDamageSource();
            test.assertTrue(ringing.getHealth() == 73.5F, "Expected one 25 × 1.06 toll at tick 66");
            test.assertTrue(source != null && source.is(HellsBell.TOLL) && !source.is(DamageTypeTags.IS_PROJECTILE)
                    && source.getDirectEntity() == null, "Toll must use its own non-projectile damage source");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void windowsBelongToEachAttackerAndVictim(GameTestHelper test) {
        var a = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var b = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var one = target(test, 3);
        var two = target(test, 7);
        hit(one, a.damageSources().playerAttack(a), 7);
        test.runAfterDelay(9, () -> {
            hit(one, b.damageSources().playerAttack(b), 3);
            hit(two, a.damageSources().playerAttack(a), 5);
            CuriosApi.getCuriosInventory(a).orElseThrow(IllegalStateException::new)
                    .setEquippedCurio("gear", 0, ItemStack.EMPTY);
            hit(one, a.damageSources().playerAttack(a), 1);
            test.assertTrue(one.getHealth() == 99, "Unequipped attacks must land immediately");
        });
        test.runAfterDelay(40, () -> test.assertTrue(one.getHealth() == 92 && two.getHealth() == 100,
                "Another player or target shared the first deadline"));
        test.runAfterDelay(49, () -> {
            test.assertTrue(one.getHealth() == 89 && two.getHealth() == 95, "Unequipping erased a pending toll");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void changingDelayOnlyAffectsNewWindows(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var victim = target(test, 4);
        double previous = CombatConfig.bellDelay.get();
        try {
            CombatConfig.bellDelay.set(5);
            hit(victim, p.damageSources().playerAttack(p), 5);
        } finally {
            CombatConfig.bellDelay.set(previous);
        }
        test.runAfterDelay(3, () -> {
            hit(victim, p.damageSources().playerAttack(p), 2);
            test.assertTrue(victim.getHealth() == 100, "A config change paid an active window early");
        });
        test.runAfterDelay(7, () -> {
            test.assertTrue(victim.getHealth() == 93, "Active window lost its original deadline");
            // The only real attack was the 7-point toll. A weaker immediate hit is still on cooldown.
            var other = shooter(test, GWRItems.ironGun.get());
            victim.hurt(other.damageSources().playerAttack(other), 4);
            test.assertTrue(victim.getHealth() == 93 && victim.invulnerableTime > 0,
                    "The toll did not start normal hurt immunity");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void mitigationAndAbsorptionApplyOnce(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var victim = target(test, 4);
        var reference = target(test, 7);
        for (var target : new LivingEntity[]{victim, reference}) {
            target.getAttribute(Attributes.ARMOR).setBaseValue(16);
            target.setAbsorptionAmount(2);
        }
        var other = shooter(test, GWRItems.ironGun.get());
        hit(reference, other.damageSources().playerAttack(other), 12);
        hit(victim, p.damageSources().playerAttack(p), 6);
        hit(victim, p.damageSources().playerAttack(p), 6);
        test.assertTrue(victim.getHealth() == 100 && victim.getAbsorptionAmount() == 2
                && reference.getHealth() < 100, "A stored hit spent absorption before the bell");
        test.runAfterDelay(40, () -> {
            test.assertTrue(Math.abs(victim.getHealth() - reference.getHealth()) < .001
                    && victim.getAbsorptionAmount() == 0, "Defenses must see one combined hit");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void gunDoesNotClearAnExistingHurtTimer(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var mob = target(test, 5);
        mob.hurtTime = 4;
        mob.invulnerableTime = 14;
        // Pin the collision, but run GWR's real tick and onHitEntity, including its immunity write.
        var bullet = new BulletEntity(test.getLevel(), p) {
            @Override protected EntityHitResult getHitResult() {
                return new EntityHitResult(mob);
            }
        };
        bullet.setItem(new ItemStack(GWRItems.ironBullet.get()));
        bullet.setDamage(6);
        bullet.setPos(mob.getX(), mob.getY() + .7, mob.getZ() - 2);
        bullet.setDeltaMovement(0, 0, 4);
        bullet.tick();
        test.assertTrue(mob.getPersistentData().contains("scomHellsBell"), "GWR impact did not start a bell window");
        test.assertTrue(mob.getHealth() == 100 && mob.hurtTime == 4 && mob.invulnerableTime == 14,
                "A GWR round erased or refreshed the existing hurt timers");
        test.runAfterDelay(40, () -> {
            test.assertTrue(mob.getHealth() == 94 && mob.hurtTime > 0, "The stored GWR round never landed");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void adaptiveDefenseOnlySeesTheToll(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var mob = target(test, 4);
        int[] calls = new int[3];
        Consumer<LivingAttackEvent> attack = event -> {
            if (event.getEntity() == mob) calls[0]++;
        };
        Consumer<LivingHurtEvent> reduce = event -> {
            // An adaptive defense halves the second hit and would quarter a third.
            if (event.getEntity() == mob) event.setAmount(event.getAmount() / (1 << calls[1]++));
        };
        Consumer<LivingDamageEvent> damage = event -> {
            if (event.getEntity() == mob) calls[2]++;
        };
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.NORMAL, false, LivingAttackEvent.class, attack);
        bus.addListener(EventPriority.NORMAL, false, LivingHurtEvent.class, reduce);
        bus.addListener(EventPriority.NORMAL, false, LivingDamageEvent.class, damage);
        var bullet = new BulletEntity(test.getLevel(), p);
        mob.hurt(p.damageSources().thrown(bullet, p), 6);
        mob.hurt(p.damageSources().playerAttack(p), 6);
        boolean quietAtStart = mob.hurtTime == 0 && mob.invulnerableTime == 0 && mob.getLastDamageSource() == null;
        boolean[] quietBeforeToll = {false};
        test.runAfterDelay(39, () -> {
            mob.hurt(p.damageSources().indirectMagic(bullet, p), 6);
            quietBeforeToll[0] = calls[0] == 0 && calls[1] == 0 && calls[2] == 0 && mob.getHealth() == 100
                    && mob.hurtTime == 0 && mob.invulnerableTime == 0 && mob.getLastDamageSource() == null;
        });
        test.runAfterDelay(40, () -> {
            bus.unregister(attack);
            bus.unregister(reduce);
            bus.unregister(damage);
            test.assertTrue(quietAtStart && quietBeforeToll[0], "A stored hit triggered damage or hurt timers");
            test.assertTrue(calls[0] == 1 && calls[1] == 1 && calls[2] == 1,
                    "Expected exactly one attack, hurt and damage event at the toll");
            test.assertTrue(mob.getHealth() == 82 && mob.invulnerableTime > 0 && mob.hurtTime > 0,
                    "The 18-point toll must start normal hurt time and immunity exactly once");
            test.assertTrue(mob.getLastDamageSource() != null && mob.getLastDamageSource().is(HellsBell.TOLL),
                    "Missing bell attribution in the damage history");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void lethalTollHonorsTotemAndDeathHooks(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var saved = target(test, 3);
        var killed = target(test, 7);
        saved.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        int[] deaths = {0};
        // The totem's regeneration can heal immediately in the rest of this same entity tick.
        float[] healthAtToll = {0};
        Consumer<LivingEvent.LivingTickEvent> afterToll = event -> {
            if (event.getEntity() == saved && saved.getOffhandItem().isEmpty()) healthAtToll[0] = saved.getHealth();
        };
        Consumer<LivingDeathEvent> death = event -> {
            if (event.getEntity() == killed && event.getSource().is(HellsBell.TOLL)) deaths[0]++;
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, LivingDeathEvent.class, death);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOW, false, LivingEvent.LivingTickEvent.class, afterToll);
        hit(saved, p.damageSources().playerAttack(p), 120);
        hit(killed, p.damageSources().playerAttack(p), 120);
        test.runAfterDelay(40, () -> {
            MinecraftForge.EVENT_BUS.unregister(death);
            MinecraftForge.EVENT_BUS.unregister(afterToll);
            test.assertTrue(saved.isAlive() && healthAtToll[0] == 1 && saved.getOffhandItem().isEmpty(),
                    "Expected totem revival at 1 HP, got " + healthAtToll[0] + " before regeneration, "
                            + saved.getHealth() + " after, offhand=" + saved.getOffhandItem());
            test.assertTrue(killed.isDeadOrDying() && deaths[0] == 1,
                    "The toll must use the normal death path exactly once");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void pelletEffectsStayOnTheRealVolley(GameTestHelper test) {
        var p = shooter(test, GWRItems.diamondShotgun.get(), DUNLOP_PICK.get(), HELLS_BELL.get());
        DamageEvents.applyDamageEffects(new LivingDamageEvent(p, p.damageSources().generic(), 10));
        Performance.update(p);
        var mob = target(test, 5);
        var shots = fire(test, p);
        test.assertTrue(shots.size() > 1, "Expected actual shotgun pellets");
        for (var b : shots) {
            hit(mob, p.damageSources().thrown(b, p), 1);
            b.discard();
        }
        test.assertTrue(Performance.state(p).debt() == 4 && mob.getHealth() == 100,
                "Delayed damage lost the volley or counted each pellet separately for Arpeggio");
        test.runAfterDelay(40, () -> {
            test.assertTrue(Performance.state(p).debt() == 4 && mob.getHealth() == 100 - shots.size(),
                    "Bell lost a pellet or counted the same recovery twice");
            test.succeed();
        });
    }
}
