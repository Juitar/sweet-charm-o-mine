package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.combat.Looper;
import juitar.sweet_charm_o_mine.combat.TobaccoPipe;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.events.DamageEvents;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static juitar.sweet_charm_o_mine.CombatTests.shooter;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public final class PipeTests {
    @GameTest(template = "range", batch = "pipe_smoke")
    public static void onlyCurrentPursuersLoseTheWearer(GameTestHelper test) {
        var wearer = shooter(test, GWRItems.ironGun.get(), TABACCO_PIPE.get());
        var other = shooter(test, GWRItems.ironGun.get());
        var mob = test.spawn(EntityType.HUSK, 5, 2, 6);
        var distant = test.spawn(EntityType.HUSK, 5, 2, 7);
        var bystander = test.spawn(EntityType.HUSK, 6, 2, 5);
        mob.setNoAi(true);
        distant.setNoAi(true);
        bystander.setNoAi(true);
        mob.setTarget(wearer);
        mob.setLastHurtByMob(wearer);
        mob.setAggressive(true);
        distant.setPos(wearer.position().add(6, 0, 6));
        distant.setTarget(wearer);
        bystander.setTarget(other);
        DamageEvents.applyDamageEffects(new LivingDamageEvent(wearer, test.getLevel().damageSources().mobAttack(mob), 2));
        test.assertTrue(mob.getTarget() == null && !mob.isAggressive() && mob.getLastHurtByMob() == null,
                "Damage did not break active pursuit");
        test.assertTrue(distant.getTarget() == wearer && bystander.getTarget() == other, "Smoke affected unrelated mobs");
        bystander.setTarget(wearer);
        TobaccoPipe.onWearerDamaged(wearer);
        test.assertTrue(bystander.getTarget() == wearer, "New attacker was blocked or a second hit bypassed cooldown");
        mob.setTarget(other);
        mob.setTarget(wearer);
        test.assertTrue(mob.getTarget() == other, "Blocked retarget cleared another player's target");
        test.runAfterDelay(39, () -> {
            mob.setTarget(wearer);
            test.assertTrue(mob.getTarget() == other, "Smoke ended early");
        });
        test.runAfterDelay(40, () -> {
            mob.setTarget(wearer);
            test.assertTrue(mob.getTarget() == wearer, "The mob stayed locked out after two seconds");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "pipe_smoke")
    public static void forkExtendsOnlyOneWindow(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), TABACCO_PIPE.get(),
                RESONANCE_TUNING_FORK.get(), RESONANCE_TUNING_FORK.get());
        var mob = test.spawn(EntityType.ZOMBIFIED_PIGLIN, 5, 2, 6);
        mob.setNoAi(true);
        mob.setTarget(p);
        mob.setPersistentAngerTarget(p.getUUID());
        mob.setRemainingPersistentAngerTime(200);
        p.setSecondsOnFire(5);
        TobaccoPipe.onWearerDamaged(p);
        test.assertTrue(!p.isOnFire(), "Resonant smoke failed to put out the wearer after breaking pursuit");
        test.assertTrue(mob.getTarget() == null && mob.getPersistentAngerTarget() == null
                && mob.getRemainingPersistentAngerTime() == 0, "Neutral mob kept its anger");
        var gear = CuriosApi.getCuriosInventory(p).orElseThrow(IllegalStateException::new);
        gear.setEquippedCurio("gear", 1, ItemStack.EMPTY);
        gear.setEquippedCurio("gear", 2, ItemStack.EMPTY);
        test.runAfterDelay(47, () -> {
            mob.setTarget(p);
            test.assertTrue(mob.getTarget() == null, "Fork did not preserve 48 ticks of cover");
        });
        test.runAfterDelay(48, () -> {
            mob.setTarget(p);
            test.assertTrue(mob.getTarget() == p, "Duplicate forks stacked");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "pipe_smoke")
    public static void smokeClearsBrainTargetsAndPursuit(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), TABACCO_PIPE.get());
        var mob = test.spawn(EntityType.PIGLIN, 5, 2, 6);
        mob.setNoAi(true);
        var brain = mob.getBrain();
        brain.setMemory(MemoryModuleType.ATTACK_TARGET, p);
        brain.setMemory(MemoryModuleType.ANGRY_AT, p.getUUID());
        brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(p, 1, 1));
        TobaccoPipe.onWearerDamaged(p);
        test.assertTrue(!brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                && !brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)
                && !brain.hasMemoryValue(MemoryModuleType.WALK_TARGET), "Brain retained the wearer");
        brain.setMemory(MemoryModuleType.ATTACK_TARGET, p);
        test.runAfterDelay(2, () -> {
            test.assertTrue(!brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET), "Direct Brain write bypassed smoke");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "pipe_smoke", timeoutTicks = 160)
    public static void looperPuffUsesCurrentPursuers(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), TABACCO_PIPE.get(), LOOPER_PEDAL.get());
        TobaccoPipe.onWearerDamaged(p);
        test.assertTrue(Looper.recordedCount(p) == 1, "Original puff not recorded");
        test.runAfterDelay(Looper.state(p).ticks(), () -> {
            var mob = test.spawn(EntityType.HUSK, 5, 2, 6);
            mob.setTarget(p);
            Looper.update(p);
            test.assertTrue(mob.getTarget() == null && Looper.recordedCount(p) == 0,
                    "Echo missed a current pursuer or recorded itself");
            test.assertTrue(TobaccoPipe.smokeTicks(CombatConfig.resonanceBonus.fraction(), .5) == 24,
                    "Scaled cover did not include the fork bonus");
            test.succeed();
        });
    }
}
