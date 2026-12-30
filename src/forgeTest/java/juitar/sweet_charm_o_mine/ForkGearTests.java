package juitar.sweet_charm_o_mine;

import io.netty.buffer.Unpooled;
import juitar.sweet_charm_o_mine.combat.*;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.events.DamageEvents;
import juitar.sweet_charm_o_mine.items.AmmoResolver;
import juitar.sweet_charm_o_mine.items.wearable.AmmoChainItem;
import juitar.sweet_charm_o_mine.network.WatchPacket;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

import static juitar.sweet_charm_o_mine.CombatTests.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public final class ForkGearTests {
    @GameTest(template = "range", batch = "fork_watch")
    public static void swapOnceAndMirrorAtNewAnchor(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GHOST_POCKET_WATCH.get(), RESONANCE_TUNING_FORK.get());
        var start = p.position();
        var away = start.add(3, 0, 0);
        double previous = CombatConfig.watchCooldownSeconds.get();
        try {
            CombatConfig.watchCooldownSeconds.set(0);
            var first = fire(test, p);
            Vec3 muzzle = first.stream().filter(b -> b.getPersistentData().contains("scomGhostScale"))
                    .findFirst().orElseThrow().position().subtract(start);
            first.forEach(Entity::discard);
            var timer = PocketWatch.state(p);
            CombatConfig.watchCooldownSeconds.set(20);
            p.setPos(away);
            PocketWatch.onDamaged(new LivingDamageEvent(p, p.damageSources().generic(), p.getHealth()));
            test.assertTrue(p.position().equals(away), "A lethal hit consumed the swap");
            var damage = new LivingDamageEvent(p, p.damageSources().generic(), 2);
            BlockPos origin = BlockPos.containing(start);
            var oldBlock = test.getLevel().getBlockState(origin);
            test.getLevel().setBlockAndUpdate(origin, Blocks.STONE.defaultBlockState());
            PocketWatch.onDamaged(damage);
            test.assertTrue(p.position().equals(away) && PocketWatch.state(p).equals(timer),
                    "An obstructed destination consumed a swap or put the player inside a wall");
            test.getLevel().setBlockAndUpdate(origin, oldBlock);
            PocketWatch.onDamaged(damage);
            test.assertTrue(p.position().distanceTo(start) < .001 && PocketWatch.state(p).equals(timer)
                    && damage.getAmount() == 2, "Swap changed the timer or absorbed damage");
            p.setPos(start.add(0, 0, 2));
            fire(test, p).forEach(Entity::discard);
            var echoes = test.getLevel().getEntitiesOfClass(BulletEntity.class, p.getBoundingBox().inflate(7),
                    b -> b.getOwner() == p && b.getPersistentData().contains("scomGhostScale"));
            test.assertTrue(echoes.size() == 1 && echoes.get(0).position().distanceTo(away.add(muzzle)) < .001,
                    "Mirrored round did not start at the old wearer position");
            echoes.forEach(Entity::discard);
            PocketWatch.onDamaged(new LivingDamageEvent(p, p.damageSources().generic(), 0));
            test.assertTrue(PocketWatch.state(p).equals(timer), "Zero damage dismissed the ghost");
            PocketWatch.onDamaged(damage);
            var cooldown = PocketWatch.state(p);
            test.assertTrue(p.position().equals(start.add(0, 0, 2)) && damage.getAmount() == 2
                    && cooldown.phase() == WatchTimer.Phase.CHARGING && cooldown.ticks() == 360
                    && cooldown.start() == p.level().getGameTime(), "Second hit should dismiss without another swap");
            var shots = fire(test, p);
            test.assertTrue(shots.size() == 1 && !shots.get(0).getPersistentData().contains("scomGhostScale"),
                    "Dismissed ghost fired during cooldown");
            shots.forEach(Entity::discard);
        } finally {
            CombatConfig.watchCooldownSeconds.set(previous);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void magazineRepairNeedsTwoRealSaves(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), MAGAZINE.get(), SHELL.get(), RESONANCE_TUNING_FORK.get());
        var gun = p.getMainHandItem();
        gun.setDamageValue(8);
        var ammo = GWRItems.ironBullet.get();
        Runnable volley = () -> {
            for (int i = 0; i < 2; i++) {
                var round = ammo.createProjectile(test.getLevel(), new ItemStack(ammo), p);
                test.getLevel().addFreshEntity(round);
                round.discard();
            }
        };
        ShotEffects.volley(p, gun, true, volley);
        ShotEffects.volley(p, gun, false, volley);
        ShotEffects.volley(p, gun, true, volley);
        test.assertTrue(gun.getDamageValue() == 8, "An extra pellet or non-consecutive save repaired the gun");
        ShotEffects.volley(p, gun, true, volley);
        ShotEffects.volley(p, gun, true, volley);
        test.assertTrue(gun.getDamageValue() == 7, "A pair of saves must repair exactly one durability");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void ghostControllerIsSeparateAndStable(GameTestHelper test) {
        var gun = new ItemStack(GWRItems.ironGun.get());
        var timer = WatchTimer.equip(0, 0).fire(1, 8);
        for (long id : new long[]{0, 42, Long.MAX_VALUE}) {
            gun.getOrCreateTag().putLong("GeckoLibID", id);
            gun.getOrCreateTag().putString("skin", "midnight");
            var packet = new WatchPacket(27, timer, Vec3.ZERO, gun, true);
            var followup = new WatchPacket(27, timer, new Vec3(1, 2, 3), gun, false);
            var other = new WatchPacket(28, timer, Vec3.ZERO, gun, true);
            long ghost = packet.gun().getTag().getLong("GeckoLibID");
            var buf = new FriendlyByteBuf(Unpooled.buffer());
            try {
                packet.encode(buf);
                test.assertTrue(WatchPacket.decode(buf).equals(packet) && ghost < 0 && ghost != id
                        && gun.getTag().getLong("GeckoLibID") == id && packet.gun().getTag().getString("skin").equals("midnight")
                        && followup.gun().getTag().getLong("GeckoLibID") == ghost
                        && other.gun().getTag().getLong("GeckoLibID") != ghost,
                        "Ghost controller alias, dropped appearance data or unstable network identity");
            } finally { buf.release(); }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void halfStrengthPowder(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GUNPOWDER_BAG.get(), RESONANCE_TUNING_FORK.get());
        var inside = test.spawn(EntityType.HUSK, 4, 2, 6);
        var outside = test.spawn(EntityType.HUSK, 7, 2, 6);
        var center = inside.getBoundingBox().getCenter().add(2.1, 0, 0);
        outside.setPos(inside.position().add(4.4, 0, 0));
        Powder.triggerLooperBlast(test.getLevel(), p, center, 1, 1);
        test.assertTrue(inside.getHealth() < inside.getMaxHealth() && outside.getHealth() == outside.getMaxHealth(),
                "A two-block blast must reach 2.1 blocks but stop before 2.3");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void beltChangesAndPreviews(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), AMMO_BELT.get(), RESONANCE_TUNING_FORK.get());
        var gun = p.getMainHandItem();
        var blaze = new ItemStack(GWRItems.blazeBullet.get(), 4);
        p.getInventory().setItem(9, blaze);
        AmmoChainItem.saveChain(AmmoChainItem.getEquippedChain(p).orElseThrow(), gun,
                List.of(p.getOffhandItem(), blaze), new int[]{2, 1});
        fire(test, p).forEach(Entity::discard);
        fire(test, p).forEach(Entity::discard);
        AmmoResolver.resolveAmmoPreview(gun, p);
        test.assertTrue(!p.hasEffect(MobEffects.MOVEMENT_SPEED), "Preview or identical rounds granted speed");
        fire(test, p).forEach(Entity::discard);
        test.assertTrue(p.hasEffect(MobEffects.MOVEMENT_SPEED) && blaze.getCount() == 3
                && p.getOffhandItem().getCount() == 46, "Actual belt change lost its buff or changed consumption");
        test.succeed();
    }

    private static void impact(FakePlayer p, BulletEntity b, LivingEntity victim) {
        DamageEvents.applyDamageEffects(new LivingDamageEvent(victim, p.damageSources().thrown(b, p), 2));
    }

    @GameTest(template = "range")
    public static void forkBoostsOnlyPierceDamage(GameTestHelper test) {
        test.assertTrue(CombatConfig.pierceCount.initial == 2 && CombatConfig.pierceBonus.initial == 20,
                "Unexpected Bullet Shell Charm defaults");
        for (boolean fork : new boolean[]{false, true}) {
            var p = fork ? shooter(test, GWRItems.ironGun.get(), BULLET_SHELL_CHARM.get(), RESONANCE_TUNING_FORK.get())
                    : shooter(test, GWRItems.ironGun.get(), BULLET_SHELL_CHARM.get());
            int x = fork ? 7 : 3;
            var targets = new LivingEntity[4];
            for (int i = 0; i < targets.length; i++) targets[i] = test.spawn(EntityType.COW, x, 1, 3 + 2 * i);
            var shot = fire(test, p).get(0);
            shot.setPos(test.absoluteVec(new Vec3(x + .5, 2.1, 1)));
            shot.setDeltaMovement(0, 0, 9);
            shot.tick();
            for (int i = 0; i < targets.length; i++) {
                var target = targets[i];
                double damage = target.getMaxHealth() - target.getHealth();
                double expected = i == 3 ? 0 : 6 * (1 + i * (fork ? .30 : .20));
                test.assertTrue(Math.abs(damage - expected) < 1e-4 && !target.hasEffect(MobEffects.WEAKNESS),
                        "Piercing hit " + (i + 1) + " with fork=" + fork + " dealt " + damage + ", expected " + expected);
            }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void separatePelletsAndPierceTargets(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), RESONANCE_TUNING_FORK.get(), SHELL.get(), BULLET_SHELL_CHARM.get());
        var a = test.spawn(EntityType.COW, 4, 2, 7);
        var b = test.spawn(EntityType.COW, 7, 2, 7);
        var rounds = fire(test, p);
        impact(p, rounds.get(0), a);
        impact(p, rounds.get(0), a);
        test.assertTrue(!a.hasEffect(MobEffects.WEAKNESS) && a.getDeltaMovement().horizontalDistance() < .01,
                "One pellet counted twice");
        impact(p, rounds.get(0), b);
        test.assertTrue(!b.hasEffect(MobEffects.WEAKNESS), "Piercing still applied weakness");
        impact(p, rounds.get(1), a);
        var knockback = a.getDeltaMovement();
        impact(p, rounds.get(1), a);
        test.assertTrue(knockback.horizontalDistance() > .3 && knockback.equals(a.getDeltaMovement()),
                "Two pellets should shove once per victim per trigger");
        rounds.forEach(Entity::discard);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void realHeadshotAndRebound(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), RESONANCE_TUNING_FORK.get(), SNIPER_SCOPE.get());
        var target = test.spawn(EntityType.IRON_GOLEM, 5, 1, 6);
        var shot = fire(test, p).get(0);
        shot.setPos(target.getEyePosition().add(0, .02, -3));
        shot.setDeltaMovement(0, 0, 5);
        shot.tick();
        test.assertTrue(target.hasEffect(MobEffects.GLOWING), "Native GWR headshot did not mark the target");
        var jumper = shooter(test, GWRItems.ironGun.get(), RESONANCE_TUNING_FORK.get(), SLIME_CHARM.get());
        var bounce = fire(test, jumper).get(0);
        impact(jumper, bounce, target);
        test.assertTrue(!target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Fresh round slowed before bouncing");
        test.setBlock(new BlockPos(5, 1, 3), Blocks.STONE);
        bounce.setPos(test.absoluteVec(new Vec3(5.5, 2.2, 3.1)));
        bounce.setDeltaMovement(0, -.5, .1);
        bounce.tick();
        impact(jumper, bounce, target);
        test.assertTrue(target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "Ricochet did not slow");
        bounce.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void anchorAndSpursNeedFooting(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), RESONANCE_TUNING_FORK.get(), LEAD_SINKER.get(), SPURS.get());
        p.setShiftKeyDown(true);
        p.setOnGround(true);
        var push = new LivingKnockBackEvent(p, 1, 0, 1);
        Resonance.brace(push);
        fire(test, p);
        test.assertTrue(push.getStrength() == .5 && p.getDeltaMovement().lengthSqr() == 0,
                "Grounded brace failed to absorb recoil or reduce incoming knockback");
        p.setOnGround(false);
        p.tickCount += 12;
        push = new LivingKnockBackEvent(p, 1, 0, 1);
        Resonance.brace(push);
        fire(test, p);
        test.assertTrue(push.getStrength() == 1 && p.getDeltaMovement().lengthSqr() > 0,
                "Airborne sneaking should not brace");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void returnAndInterceptionAreRateLimited(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), RESONANCE_TUNING_FORK.get(), ENDER_HALO.get(), GILDED_COIN.get());
        p.setHealth(10);
        var level = test.getLevel();
        Orbit.returned(level, p, p.position(), p.getEyePosition());
        test.assertTrue(p.hasEffect(MobEffects.DAMAGE_RESISTANCE), "Returning bullet did not give resistance");
        p.removeEffect(MobEffects.DAMAGE_RESISTANCE);
        p.getPersistentData().remove("scomHaloSound");
        Orbit.returned(level, p, p.position(), p.getEyePosition());
        test.assertTrue(!p.hasEffect(MobEffects.DAMAGE_RESISTANCE), "Additional arrivals refreshed resistance");
        var mob = test.spawn(EntityType.SKELETON, 4, 2, 6);
        for (int i = 0; i < 2; i++) {
            var shot = fire(test, p).get(0);
            var arrow = new Arrow(level, mob);
            arrow.setPos(shot.position().add(0, 0, 2));
            level.addFreshEntity(arrow);
            test.assertTrue(GildedCoin.interceptSegment(shot, shot.position(), shot.position().add(0, 0, 4)) == 1,
                    "Failed to intercept arrow");
        }
        test.assertTrue(p.getHealth() == 11, "Repeated interceptions stacked healing");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void cocktailNeedsThreeDifferentAmmoTypes(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), COLORFUL_COCKTAIL.get(), RESONANCE_TUNING_FORK.get());
        var mob = test.spawn(EntityType.HUSK, 5, 2, 6);
        // Choose the projectile before it spawns. Changing its item afterwards does not
        // change the projectile class or the impact handlers installed at spawn.
        var original = CombatConfig.cocktailBlacklist.get();
        var pool = Cocktail.eligibleBullets();
        try {
            for (var item : List.of(GWRItems.ironBullet.get(), GWRItems.ironBullet.get(),
                    GWRItems.blazeBullet.get(), GWRItems.amethystBullet.get())) {
                var blocked = new ArrayList<>(original);
                for (var other : pool) {
                    if (other != item) blocked.add(ForgeRegistries.ITEMS.getKey(other).toString());
                }
                CombatConfig.cocktailBlacklist.set(blocked);
                var shot = fire(test, p).get(0);
                test.assertTrue(shot.getPersistentData().getBoolean(Cocktail.CONVERTED_TAG)
                        && shot.getItem().is(item), "Unexpected cocktail round for " + item);
                test.assertTrue(!p.hasEffect(MobEffects.REGENERATION), "Duplicate cocktail type counted twice");
                impact(p, shot, mob);
                shot.discard();
            }
        } finally {
            CombatConfig.cocktailBlacklist.set(original);
        }
        test.assertTrue(p.hasEffect(MobEffects.REGENERATION), "Three different cocktail types gave no regeneration");
        test.succeed();
    }
}
