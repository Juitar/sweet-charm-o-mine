package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.combat.GildedCoin;
import juitar.sweet_charm_o_mine.combat.Looper;
import juitar.sweet_charm_o_mine.combat.Orbit;
import juitar.sweet_charm_o_mine.combat.SlimeBounces;
import juitar.sweet_charm_o_mine.combat.Spurs;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import static juitar.sweet_charm_o_mine.CombatTests.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public final class CoinImpactTests {
    private static class Probe extends BulletEntity {
        int calls;
        Vec3 contact;
        Probe(ServerPlayer owner) {
            super(owner.level(), owner);
            setItem(new ItemStack(GWRItems.explosiveBullet.get()));
            setDamage(4);
            GildedCoin.apply(this, owner);
        }

        @Override protected void onHitBlock(BlockHitResult hit) {
            calls++;
            if (position().distanceToSqr(hit.getLocation()) < 1e-8) contact = hit.getLocation();
            super.onHitBlock(hit);
        }
    }

    private static Arrow incoming(GameTestHelper test, Vec3 at) {
        var mob = test.spawn(EntityType.SKELETON, 1, 2, 9);
        mob.setNoAi(true);
        var arrow = new Arrow(test.getLevel(), mob);
        arrow.setPos(at);
        test.getLevel().addFreshEntity(arrow);
        return arrow;
    }

    @GameTest(template = "range", batch = "coin_impacts")
    public static void coinNativeBlockAndItemCallbacks(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GILDED_COIN.get(), LOOPER_PEDAL.get());
        var round = new Probe(p);
        Vec3 start = test.absoluteVec(new Vec3(5.5, 2.3, 2.5));
        round.setPos(start);
        round.setDeltaMovement(0, 0, 6);
        test.getLevel().addFreshEntity(round);
        var arrow = incoming(test, start.add(0, 0, 3));
        var cow = test.spawn(EntityType.COW, 6, 2, 4);
        round.tick();
        test.assertTrue(round.isRemoved() && arrow.isRemoved(), "Interception left a projectile alive");
        test.assertTrue(round.calls == 1 && round.contact != null
                && round.contact.z > start.z + 1 && round.contact.z < start.z + 3,
                "Expected exactly one entity onHitBlock at the interception point, got " + round.calls);
        test.assertTrue(Math.abs(cow.getHealth() - (cow.getMaxHealth() - 3)) < .01,
                "Expected exactly one explosive item callback");
        test.assertTrue(Looper.recordedCount(p) == 1, "Impact was not recorded once");
        var next = incoming(test, start.add(0, 0, 4));
        test.assertTrue(GildedCoin.interceptSegment(round, start, start.add(0, 0, 6)) == 0
                && round.calls == 1 && !next.isRemoved(), "A spent round intercepted twice");
        test.succeed();
    }

    @GameTest(template = "range", batch = "coin_impacts")
    public static void coinSpursInterception(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GILDED_COIN.get(), SPURS.get());
        var round = new Probe(p);
        round.setPos(p.getEyePosition());
        round.setDeltaMovement(0, 0, 2);
        var arrow = incoming(test, round.position().add(0, 0, 3));
        Spurs.resolveHitscan(p, round);
        test.assertTrue(arrow.isRemoved() && round.isRemoved() && round.calls == 1 && round.contact != null,
                "Instant interception bypassed the native bullet impact");
        test.succeed();
    }

    @GameTest(template = "range", batch = "coin_impacts")
    public static void coinRingIncomingImpact(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GILDED_COIN.get(), ENDER_HALO.get());
        p.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var round = new Probe(p);
        round.setPos(p.getEyePosition());
        round.getPersistentData().putBoolean("scomEnderHalo", true);
        test.getLevel().addFreshEntity(round);
        double range = CombatConfig.captureRange.get();
        try {
            CombatConfig.captureRange.set(6);
            round.setDeltaMovement(0, 8, 0);
            round.tick();
        } finally {
            CombatConfig.captureRange.set(range);
        }
        test.assertTrue(((Orbit) round).sweetCharm$slot() >= 0, "Round did not enter orbit");
        var start = round.position().add(0, 0, -2);
        var arrow = incoming(test, start);
        test.assertTrue(GildedCoin.interceptIncoming(arrow, start, start.add(0, 0, 4))
                && arrow.isRemoved() && round.isRemoved() && round.calls == 1 && round.contact != null,
                "Incoming sweep skipped the ring bullet's entity impact");
        test.succeed();
    }

    @GameTest(template = "range", batch = "coin_impacts")
    public static void onlyInterceptorDetonates(GameTestHelper test) {
        var p = shooter(test, GWRItems.ironGun.get(), GILDED_COIN.get());
        var enemy = shooter(test, GWRItems.ironGun.get());
        var mine = new Probe(p);
        var theirs = new Probe(enemy);
        Vec3 from = p.getEyePosition();
        mine.setPos(from);
        theirs.setPos(from.add(0, 0, 3));
        mine.setDeltaMovement(0, 0, 5);
        theirs.setDeltaMovement(0, 0, -3);
        test.getLevel().addFreshEntity(mine);
        test.getLevel().addFreshEntity(theirs);
        mine.tick();
        test.assertTrue(mine.isRemoved() && theirs.isRemoved() && mine.calls == 1 && theirs.calls == 0,
                "Enemy projectile must be discarded silently while our bullet triggers once");
        test.succeed();
    }

    @GameTest(template = "range", batch = "coin_impacts")
    public static void coinLavapowerImpact(GameTestHelper test) {
        if (!ModList.get().isLoaded("gwrexpansions") || !ModList.get().isLoaded("cataclysm")) {
            test.succeed();
            return;
        }
        var p = shooter(test, GWRItems.ironGun.get(), GILDED_COIN.get(), SLIME_CHARM.get());
        var lava = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:lavapower_bullet"));
        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, new ItemStack(lava, 8));
        var round = fire(test, p).get(0);
        round.setPos(test.absoluteVec(new Vec3(5.5, 2.35, 3.5)));
        var arrow = incoming(test, round.position().add(0, 0, 2.5));
        round.setDeltaMovement(0, 0, 4);
        round.tick();
        var nbt = new CompoundTag();
        round.addAdditionalSaveData(nbt);
        test.assertTrue(round.isRemoved() && arrow.isRemoved() && SlimeBounces.activeCount(p) == 0,
                "The gummy round bounced or survived an interception");
        int expected = CombatTests.expectedJets(nbt);
        var area = round.getBoundingBox().inflate(6);
        test.runAfterDelay(6, () -> {
            int jets = test.getLevel().getEntities((net.minecraft.world.entity.Entity) null, area,
                    CombatTests::isFlameJet).size();
            test.assertTrue(expected > 0 && jets == expected, "Expected one lava impact, got " + jets + " jets");
            test.succeed();
        });
    }
}
