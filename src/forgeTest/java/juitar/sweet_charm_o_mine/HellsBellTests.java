package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.combat.HellsBell;
import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.combat.Solo;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.events.DamageEvents;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.mehvahdjukaar.dummmmmmy.common.TargetDummyEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.registries.ForgeRegistries;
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

    // Infinite-health dummies count damage inside setHealth. Their health bar never drops.
    private static float dummyDamage(TargetDummyEntity dummy) {
        try {
            var total = TargetDummyEntity.class.getDeclaredField("totalDamageTakenInCombat");
            total.setAccessible(true);
            return total.getFloat(dummy);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @GameTest(template = "range", batch = "bell_dummy")
    public static void trainingDummyCountsOnlyTheToll(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var dummy = new TargetDummyEntity(test.getLevel());
        test.setBlock(5, 1, 6, Blocks.STONE);
        dummy.setPos(test.absoluteVec(new Vec3(5.5, 2, 6.5)));
        test.getLevel().addFreshEntity(dummy);
        var bullet = new BulletEntity(test.getLevel(), p);
        hit(dummy, p.damageSources().thrown(bullet, p), 7);
        hit(dummy, p.damageSources().thrown(bullet, p), 5);
        test.runAfterDelay(39, () -> test.assertTrue(dummy.isAlive() && dummy.hasInfiniteHealth()
                && dummyDamage(dummy) == 0, "Dummy counted damage before the toll or was removed"));
        test.runAfterDelay(40, () -> {
            var entry = dummy.getLastEntry();
            test.assertTrue(dummyDamage(dummy) == 12, "Expected dummy to count 12 at the toll, got " + dummyDamage(dummy));
            test.assertTrue(dummy.getAnimationPosition(1) == 12, "Dummy did not register the combined impact");
            test.assertTrue(entry != null && entry.source().is(HellsBell.TOLL) && entry.damage() == 12,
                    "Dummy attributed the toll to a stale hit");
        });
        test.runAfterDelay(42, () -> {
            test.assertTrue(dummyDamage(dummy) == 12, "Dummy counted the same toll twice");
            dummy.discard();
            test.succeed();
        });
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
            test.assertTrue(ringing.getHealth() == 100 && ringing.hurtTime > 0, "Resonant toll paid early");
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
            test.assertTrue(victim.invulnerableTime > 0 && victim.invulnerableTime < 18,
                    "The toll restarted the original hit's immunity");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void eachHitSpendsArmorAndAbsorptionOnce(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var victim = target(test, 4);
        var reference = target(test, 7);
        for (var target : new LivingEntity[]{victim, reference}) {
            target.getAttribute(Attributes.ARMOR).setBaseValue(16);
            target.setAbsorptionAmount(2);
        }
        var other = shooter(test, GWRItems.ironGun.get());
        hit(reference, other.damageSources().playerAttack(other), 6);
        hit(reference, other.damageSources().playerAttack(other), 6);
        hit(victim, p.damageSources().playerAttack(p), 6);
        hit(victim, p.damageSources().playerAttack(p), 6);
        test.assertTrue(victim.getHealth() == 100 && victim.getAbsorptionAmount() == 0
                && reference.getHealth() < 100, "Absorption must be spent on impact");
        victim.setAbsorptionAmount(8);
        victim.getAttribute(Attributes.ARMOR).setBaseValue(32);
        test.runAfterDelay(40, () -> {
            test.assertTrue(Math.abs(victim.getHealth() - reference.getHealth()) < .001
                    && victim.getAbsorptionAmount() == 8, "Toll reapplied armor or spent fresh absorption");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void gunKeepsItsNativeImmunityAndImpactBehavior(GameTestHelper test) {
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
        test.assertTrue(mob.getHealth() == 100 && mob.hurtTime == 10 && mob.invulnerableTime == 20,
                "A GWR hit did not run the native hurt path");
        test.runAfterDelay(40, () -> {
            test.assertTrue(mob.getHealth() == 94 && mob.hurtTime == 0, "The stored GWR round never landed");
            test.succeed();
        });
    }

    // Isolate the global event counters from other tests firing live rounds in nearby structures.
    @GameTest(template = "range", batch = "bell_events")
    public static void eachHitKeepsItsEventsAndFinalAmount(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var mob = target(test, 4);
        int[] calls = new int[4];
        Consumer<LivingAttackEvent> attack = event -> {
            if (event.getEntity() == mob) calls[0]++;
        };
        Consumer<LivingHurtEvent> reduce = event -> {
            // An adaptive defense halves the second hit and quarters the third.
            if (event.getEntity() == mob) event.setAmount(event.getAmount() / (1 << calls[1]++));
        };
        Consumer<LivingDamageEvent> damage = event -> {
            if (event.getEntity() != mob) return;
            calls[2]++;
            if (event.getSource().getDirectEntity() instanceof BulletEntity) calls[3]++;
            event.setAmount(event.getAmount() + 1);
        };
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(EventPriority.NORMAL, false, LivingAttackEvent.class, attack);
        bus.addListener(EventPriority.NORMAL, false, LivingHurtEvent.class, reduce);
        bus.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, damage);
        var bullet = new BulletEntity(test.getLevel(), p);
        hit(mob, p.damageSources().thrown(bullet, p), 6);
        hit(mob, p.damageSources().playerAttack(p), 6);
        hit(mob, p.damageSources().indirectMagic(bullet, p), 6);
        boolean immediate = calls[0] == 3 && calls[1] == 3 && calls[2] == 3 && calls[3] == 2
                && mob.getHealth() == 100 && mob.getLastDamageSource().getDirectEntity() == bullet;
        test.runAfterDelay(40, () -> {
            bus.unregister(attack);
            bus.unregister(reduce);
            bus.unregister(damage);
            test.assertTrue(immediate, "Original event counts, source or health were wrong on impact");
            test.assertTrue(calls[0] == 3 && calls[1] == 3 && calls[2] == 3, "Unexpected attack/hurt/damage events: " + java.util.Arrays.toString(calls));
            test.assertTrue(mob.getHealth() == 86.5F && mob.invulnerableTime == 0 && mob.hurtTime == 0,
                    "Expected (6+1) + (3+1) + (1.5+1) damage without renewed immunity, HP=" + mob.getHealth());
            test.assertTrue(mob.getLastDamageSource().is(HellsBell.TOLL), "Missing bell attribution");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void legacyDamageStaysSeparateFromResolvedHits(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var victim = target(test, 4);
        // Older saves contain raw damage. It must still consume defenses once at its old deadline.
        var legacy = new CompoundTag();
        legacy.putUUID("Owner", p.getUUID());
        legacy.putLong("Due", test.getLevel().getGameTime() + 5);
        legacy.putDouble("Amount", 8);
        var pending = new ListTag();
        pending.add(legacy);
        victim.getPersistentData().put("scomHellsBell", pending);
        hit(victim, p.damageSources().playerAttack(p), 4);
        victim.setAbsorptionAmount(3);
        test.runAfterDelay(6, () -> test.assertTrue(victim.getHealth() == 95 && victim.getAbsorptionAmount() == 0,
                "Old raw damage did not settle separately through absorption"));
        test.runAfterDelay(40, () -> {
            test.assertTrue(victim.getHealth() == 91, "New hits merged with an unresolved pre-upgrade window");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell")
    public static void canceledAndFullyAbsorbedHitsLeaveNoDebt(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        var mob = target(test, 4);
        Consumer<LivingDamageEvent> cancel = event -> {
            if (event.getEntity() == mob) event.setCanceled(true);
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, cancel);
        try {
            hit(mob, p.damageSources().playerAttack(p), 9);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(cancel);
        }
        mob.setAbsorptionAmount(5);
        hit(mob, p.damageSources().playerAttack(p), 5);
        test.assertTrue(!mob.getPersistentData().contains("scomHellsBell") && mob.getHealth() == 100
                && mob.getAbsorptionAmount() == 0, "A canceled or absorbed hit opened a window");
        test.succeed();
    }

    @GameTest(template = "range", batch = "bell")
    public static void playerHealthWaitsButAbsorptionDoesNot(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), HELLS_BELL.get());
        // FakePlayer normally rejects every attack. Exercise the real Player.actuallyHurt override.
        var victim = new net.minecraftforge.common.util.FakePlayer(test.getLevel(),
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "bell-target")) {
            @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
            @Override public boolean hurt(DamageSource source, float amount) {
                actuallyHurt(source, amount);
                return true;
            }
        };
        victim.setAbsorptionAmount(2);
        victim.hurt(p.damageSources().playerAttack(p), 8);
        test.assertTrue(victim.getHealth() == 20 && victim.getAbsorptionAmount() == 0, "Player impact bypassed delay");
        test.runAfterDelay(40, () -> {
            HellsBell.tick(new LivingEvent.LivingTickEvent(victim));
            test.assertTrue(victim.getHealth() == 14, "Expected exactly six deferred player damage");
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "bell_cursium", timeoutTicks = 110)
    public static void cursiumHeadshotSpawnsHalberdAndKeepsItsDamage(GameTestHelper test) {
        if (!ModList.get().isLoaded("gwrexpansions") || !ModList.get().isLoaded("cataclysm")) {
            test.succeed();
            return;
        }
        var gun = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:cursium_sniper"));
        var ammo = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:golden_bullet"));
        var p = shooter(test, gun, HELLS_BELL.get());
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ammo, 8));
        var mob = target(test, 5);
        var shots = fire(test, p);
        test.assertTrue(shots.size() == 1, "Expected one Cursium round");
        var round = shots.get(0);
        round.setDamage(5);
        round.setPos(mob.getX(), mob.getEyeY(), mob.getZ() - 2);
        round.setDeltaMovement(0, 0, 4);
        float[] damage = {0, 0};
        Consumer<LivingDamageEvent> observe = event -> {
            if (event.getEntity() != mob || event.getSource().getEntity() != p) return;
            if (event.getSource().getDirectEntity() == round) damage[0] += event.getAmount();
            if (event.getSource().typeHolder().is(ResourceLocation.tryParse("cataclysm:maledictio_magicae")))
                damage[1] += event.getAmount();
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.class, observe);
        round.tick();
        var halberd = ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse("cataclysm:phantom_halberd"));
        boolean spawned = !test.getLevel().getEntities(mob, mob.getBoundingBox().inflate(1),
                e -> e.getType() == halberd).isEmpty();
        boolean delayed = mob.getHealth() == 100 && damage[0] > 5;
        boolean[] held = {false};
        test.runAfterDelay(39, () -> held[0] = mob.getHealth() == 100 && damage[1] > 0);
        test.runAfterDelay(95, () -> {
            MinecraftForge.EVENT_BUS.unregister(observe);
            test.assertTrue(spawned && delayed, "Missing Cursium headshot or phantom halberd");
            test.assertTrue(held[0], "Headshot or halberd missed the first window");
            test.assertTrue(Math.abs(mob.getHealth() - (100 - damage[0] - damage[1])) < .001,
                    "Cursium damage mismatch: bullet=" + damage[0] + ", halberd=" + damage[1] + ", hp=" + mob.getHealth());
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
