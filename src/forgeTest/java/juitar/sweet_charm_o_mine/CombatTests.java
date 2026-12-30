package juitar.sweet_charm_o_mine;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import juitar.sweet_charm_o_mine.network.CombatSettingsPacket;
import juitar.sweet_charm_o_mine.network.TracerPacket;
import juitar.sweet_charm_o_mine.combat.BulletHitAccess;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.ArrayList;
import java.util.function.Consumer;
import lykrast.gunswithoutroses.entity.PiercingBulletEntity;
import net.minecraft.network.FriendlyByteBuf;
import juitar.sweet_charm_o_mine.combat.BulletScale;
import juitar.sweet_charm_o_mine.combat.Cocktail;
import juitar.sweet_charm_o_mine.combat.CombatMath;
import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.combat.GearSlots;
import juitar.sweet_charm_o_mine.combat.GildedCoin;
import juitar.sweet_charm_o_mine.combat.HighVoltage;
import juitar.sweet_charm_o_mine.combat.Looper;
import juitar.sweet_charm_o_mine.combat.LooperTimer;
import juitar.sweet_charm_o_mine.combat.Orbit;
import juitar.sweet_charm_o_mine.combat.PocketWatch;
import juitar.sweet_charm_o_mine.combat.Powder;
import juitar.sweet_charm_o_mine.combat.SlimeBounces;
import juitar.sweet_charm_o_mine.combat.Solo;
import juitar.sweet_charm_o_mine.combat.SoloThreats;
import juitar.sweet_charm_o_mine.combat.Spurs;
import juitar.sweet_charm_o_mine.combat.TobaccoPipe;
import juitar.sweet_charm_o_mine.registry.SweetCharmEffects;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import juitar.sweet_charm_o_mine.combat.WatchTimer;
import juitar.sweet_charm_o_mine.network.WatchPacket;
import juitar.sweet_charm_o_mine.items.PocketItem;
import juitar.sweet_charm_o_mine.items.wearable.AmmoChainItem;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.TickEvent;
import juitar.sweet_charm_o_mine.combat.GunAccess;
import juitar.sweet_charm_o_mine.combat.ShotEffects;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.List;
import java.util.UUID;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class CombatTests {
    static FakePlayer shooter(GameTestHelper test, Item gun, Item... gear) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "scom-test"));
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(gun));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(GWRItems.ironBullet.get(), 48));
        var inventory = CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new);
        for (int i = 0; i < gear.length; i++) inventory.setEquippedCurio("gear", i, new ItemStack(gear[i]));
        return player;
    }

    static List<BulletEntity> fire(GameTestHelper test, FakePlayer player) {
        ItemStack stack = player.getMainHandItem();
        test.assertTrue(((GunAccess) stack.getItem()).sweetCharm$fire(stack, player), "Failed to fire");
        return test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(2),
                shot -> shot.getOwner() == player);
    }

    @GameTest(template = "range")
    public static void rejectInvalidPacketSizes(GameTestHelper test) {
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeVarInt(1);
            buffer.writeVarInt(32);
            try {
                juitar.sweet_charm_o_mine.network.ArcPacket.decode(buffer);
                test.fail("Accepted an incomplete arc list");
            } catch (io.netty.handler.codec.DecoderException expected) {
                buffer.clear();
            }
            for (double value : CombatConfig.snapshot()) buffer.writeDouble(value);
            buffer.writeVarInt(CombatConfig.ALL_LISTS.size() + 1);
            try {
                CombatSettingsPacket.decode(buffer);
                test.fail("Accepted the wrong settings schema");
            } catch (io.netty.handler.codec.DecoderException expected) {
                test.succeed();
            }
        } finally {
            buffer.release();
        }
    }

    @GameTest(template = "range")
    public static void pelletDamageAndHeadshots(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SHELL.get(), SNIPER_SCOPE.get());
        var bullets = fire(test, player);
        test.assertTrue(bullets.size() == 2, "Expected two bullets, got " + bullets.size());
        for (var bullet : bullets) {
            test.assertTrue(Math.abs(bullet.getDamage() - 3.6) < 1e-5, "Wrong pellet multiplier");
            test.assertTrue(Math.abs(bullet.getHeadshotMultiplier() - 1.25) < 1e-5, "Ordinary gun missing +25% headshot multiplier");
            bullet.discard();
        }
        test.assertTrue(player.getOffhandItem().getCount() == 47, "Second pellet consumed ammo");
        int cooldown = 0;
        for (int i = 0; i < 5; i++) cooldown += ShotEffects.cooldown(player, 2);
        test.assertTrue(cooldown == 12, "Fractional fire delay was lost");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void shotgunAndSniper(GameTestHelper test) {
        var shotgun = shooter(test, GWRItems.diamondShotgun.get(), SHELL.get());
        var pellets = fire(test, shotgun);
        test.assertTrue(pellets.size() == 6, "Shotgun must receive exactly two additional pellets");
        for (var pellet : pellets) {
            test.assertTrue(Math.abs(pellet.getDamage() - 3.6) < 1e-5, "Shotgun damage was reduced");
            pellet.discard();
        }
        var sniper = shooter(test, GWRItems.diamondSniper.get(), SNIPER_SCOPE.get());
        var bullet = fire(test, sniper).get(0);
        test.assertTrue(bullet.getHeadshotMultiplier() == 1.75, "Native sniper bonus missing");
        bullet.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void magazine(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), MAGAZINE.get(), SHELL.get());
        ItemStack gun = player.getMainHandItem();
        test.assertTrue(Math.abs(ShotEffects.saveRate(GWRItems.ironGun.get(), gun, player) - .2) < 1e-5,
                "Wrong default independent roll");
        test.assertTrue(CombatMath.saving(0, 0, 1, .85) == .85, "Cap bypassed");
        int saves = 0;
        int spentDurability = 0;
        int savedCooldownSum = 0;
        int normalCooldownSum = 0;
        player.getRandom().setSeed(42);
        for (int i = 0; i < 32; i++) {
            int ammo = player.getOffhandItem().getCount();
            int durBefore = gun.getDamageValue();
            var volley = fire(test, player);
            boolean saved = player.getOffhandItem().getCount() == ammo;
            int durDelta = gun.getDamageValue() - durBefore;
            int cd = ShotEffects.cooldown(player, 20);
            test.assertTrue(volley.size() == 2, "Saved shot must NOT spawn extra bonus bullets, got " + volley.size());
            if (saved) {
                saves++;
                test.assertTrue(durDelta == 0, "Saved shot should skip durability loss, lost " + durDelta);
                savedCooldownSum += cd;
            } else {
                spentDurability += durDelta;
                normalCooldownSum += cd;
            }
            volley.forEach(BulletEntity::discard);
        }
        test.assertTrue(saves > 0 && saves < 32, "Seed did not exercise both outcomes");
        test.assertTrue(spentDurability == (32 - saves), "Non-saved shots should consume 1 durability each");
        test.assertTrue(savedCooldownSum / (double) saves < normalCooldownSum / (double) (32 - saves),
                "Saved shots should reduce cooldown");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void penetrationStopsAtWall(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), BULLET_SHELL_CHARM.get());
        var a = test.spawn(EntityType.COW, 5, 1, 4);
        var b = test.spawn(EntityType.COW, 5, 1, 6);
        var c = test.spawn(EntityType.COW, 5, 1, 9);
        test.setBlock(new BlockPos(5, 2, 7), Blocks.STONE);
        var bullet = fire(test, player).get(0);
        bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.1, 2)));
        bullet.setDeltaMovement(0, 0, 9);
        bullet.tick();
        test.assertTrue(Math.abs(a.getHealth() - 4) < 1e-4 && Math.abs(b.getHealth() - 2.8) < 1e-4,
                "Expected 6 then 7.2 damage, health was " + a.getHealth() + ", " + b.getHealth());
        test.assertTrue(c.getHealth() == c.getMaxHealth() && bullet.isRemoved(), "Wall did not stop the bullet");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void dunlopPickPowerChord(GameTestHelper test) {
        var level = test.getLevel();
        var player = shooter(test, GWRItems.diamondSniper.get(), DUNLOP_PICK.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var rear = test.spawn(EntityType.SKELETON, 5, 2, 2);
        rear.setNoAi(true);
        var enemyArrow = new Arrow(level, rear);
        enemyArrow.setPos(player.position().add(1.5, 1, 0));
        level.addFreshEntity(enemyArrow);
        float old = rear.getHealth();
        for (int i = 1; i <= 4; ++i) {
            var front = test.spawn(EntityType.ZOMBIE, 5, 2, 8);
            front.setNoAi(true);
            float before = front.getHealth();
            var rounds = fire(test, player);
            var primary = rounds.get(0);
            front.hurt(level.damageSources().indirectMagic(primary, player), 1);
            juitar.sweet_charm_o_mine.combat.Performance.update(player);
            test.assertTrue(front.getHealth() < before - 1.1f, "Chord did not add damage on shot " + i);
            test.assertTrue((rear.getHealth() < old) == (i == 4), "Only fourth chord should hit behind the performer");
            test.assertTrue(enemyArrow.isAlive(), "Power chord must preserve enemy projectiles");
            rounds.forEach(Entity::discard);
            front.discard();
        }
        enemyArrow.discard();
        rear.discard();
        Solo.clear(player);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void tobaccoPipeScorchAndDamagedSmokeBuff(GameTestHelper test) {
        var level = test.getLevel();
        var player = shooter(test, GWRItems.ironGun.get(), TABACCO_PIPE.get());
        var blaze = test.spawn(EntityType.BLAZE, 5, 2, 5);
        blaze.setNoAi(true);

        var firstShot = fire(test, player).get(0);
        firstShot.setPos(blaze.getBoundingBox().getCenter());
        blaze.hurt(level.damageSources().indirectMagic(firstShot, player), 4.0F);
        test.assertTrue(TobaccoPipe.isScorched(blaze), "Fire-immune blaze was not scorched by Tobacco Pipe");
        firstShot.discard();

        double baseInacc = GWRItems.ironGun.get().getInaccuracy(player.getMainHandItem(), player);
        player.setHealth(12.0F);
        TobaccoPipe.clearCooldown(player);
        double oldFlat = CombatConfig.pipeHealFlat.get();
        double oldPct = CombatConfig.pipeHealPercent.get();
        try {
            CombatConfig.pipeHealFlat.set(2.0);
            CombatConfig.pipeHealPercent.set(10.0); // +2.0 HP on 20 max HP -> total +4.0 HP
            float hpBefore = player.getHealth();
            TobaccoPipe.onWearerDamaged(player);
            test.assertTrue(player.hasEffect(SweetCharmEffects.TOBACCO_HAZE.get()),
                    "Tobacco Pipe failed to apply Pipe Haze buff on damage");
            test.assertTrue(Math.abs(player.getHealth() - hpBefore) < 0.01F,
                    "Tobacco Pipe heal must be gradual, not instant: delta=" + (player.getHealth() - hpBefore));

            int duration = CombatConfig.pipeBuffSeconds.count() * 20;
            int half = duration / 2;
            for (int i = 0; i < half; i++) {
                TobaccoPipe.tickPlayer(player);
            }
            float hpMid = player.getHealth();
            test.assertTrue(hpMid > hpBefore + 1.0F && hpMid < hpBefore + 3.5F,
                    "Expected partial heal at half duration, got delta=" + (hpMid - hpBefore));

            // Second damaged call within cooldown must NOT queue another heal.
            TobaccoPipe.onWearerDamaged(player);
            for (int i = half; i < duration; i++) {
                TobaccoPipe.tickPlayer(player);
            }
            test.assertTrue(Math.abs((player.getHealth() - hpBefore) - 4.0F) < 0.1F,
                    "Expected +4.0 total heal over duration (flat + percent, no cooldown bypass), got "
                            + (player.getHealth() - hpBefore));

            double hazeInacc = GWRItems.ironGun.get().getInaccuracy(player.getMainHandItem(), player);
            test.assertTrue(hazeInacc > baseInacc + 1.0,
                    "Pipe Haze should increase gun inaccuracy: " + baseInacc + " -> " + hazeInacc);

            // Firing during Pipe Haze should boost bullet damage.
            var boosted = fire(test, player).get(0);
            test.assertTrue(boosted.getDamage() > 6.0 * 1.15,
                    "Pipe Haze should boost bullet damage, got " + boosted.getDamage());
            boosted.discard();
        } finally {
            CombatConfig.pipeHealFlat.set(oldFlat);
            CombatConfig.pipeHealPercent.set(oldPct);
            TobaccoPipe.clearCooldown(player);
            blaze.discard();
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void beltAndPocket(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), AMMO_BELT.get(), SHELL.get());
        var inventory = CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new);
        ItemStack pocket = new ItemStack(COPPER_POCKET.get());
        ItemStack iron = new ItemStack(GWRItems.ironBullet.get(), 8);
        ItemStack blaze = new ItemStack(GWRItems.blazeBullet.get(), 8);
        ListTag contents = new ListTag();
        contents.add(iron.save(new CompoundTag()));
        contents.add(blaze.save(new CompoundTag()));
        pocket.getOrCreateTag().put("Inventory", contents);
        inventory.setEquippedCurio("bulletpocket", 0, pocket);
        var belt = AmmoChainItem.getEquippedChain(player).orElseThrow();
        AmmoChainItem.saveChain(belt, player.getMainHandItem(), List.of(blaze, iron), new int[] {1, 1});
        var first = fire(test, player);
        test.assertTrue(first.size() == 2 && first.get(0).getItem().is(blaze.getItem()), "Wrong belt opening round");
        first.forEach(Entity::discard);
        var second = fire(test, player);
        test.assertTrue(second.get(0).getItem().is(iron.getItem()), "Extra pellet advanced belt");
        second.forEach(Entity::discard);
        test.assertTrue(PocketItem.getAmmoCount(pocket, blaze) == 7 && PocketItem.getAmmoCount(pocket, iron) == 7,
                "Wrong pocket consumption");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void burningPowder(GameTestHelper test) {
        var level = test.getLevel();
        var player = shooter(test, GWRItems.ironGun.get(), TABACCO_PIPE.get(), GUNPOWDER_BAG.get());
        level.addNewPlayer(player);
        var target = test.spawn(EntityType.IRON_GOLEM, 5, 1, 5);
        target.setNoAi(true);
        var bullet = fire(test, player).get(0);
        bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.1, 2)));
        bullet.setDeltaMovement(0, 0, 5);
        bullet.tick();
        test.assertTrue(target.isOnFire() && target.getHealth() < 93, "Ignition and first-hit bonus missing");
        var nearby = test.spawn(EntityType.IRON_GOLEM, 7, 1, 5);
        nearby.setNoAi(true);
        test.runAfterDelay(14, () -> Powder.attach(player, nearby));
        test.runAfterDelay(18, () -> test.assertTrue(nearby.getHealth() == 100, "Premature detonation"));
        test.runAfterDelay(22, () -> test.assertTrue(nearby.getHealth() < 96, "Nearby charge failed to chain"));
        test.runAfterDelay(27, () -> {
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            test.assertTrue(target.getHealth() < 80 && nearby.getHealth() < 93, "Missing fire repeat");
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void nativePiercingAmmo(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), BULLET_SHELL_CHARM.get());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(GWRItems.amethystBullet.get(), 6));
        var shot = (PiercingBulletEntity) fire(test, player).get(0);
        test.assertTrue(shot.getPierce() == 4, "Native piercing count was replaced");
        var a = test.spawn(EntityType.COW, 5, 1, 4);
        var b = test.spawn(EntityType.COW, 5, 1, 6);
        shot.setPos(test.absoluteVec(new Vec3(5.5, 2.1, 2)));
        shot.setDeltaMovement(0, 0, 6);
        shot.tick();
        test.assertTrue(Math.abs(a.getHealth() - 4) < 1e-4 && Math.abs(b.getHealth() - 2.8) < 1e-4,
                "Native piercing ammo lost the charm bonus");
        shot.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void scopedGatling(GameTestHelper test) {
        var player = shooter(test, GWRItems.diamondGatling.get(), SNIPER_SCOPE.get());
        ItemStack gun = player.getMainHandItem();
        for (int i = 1; i <= 48; i++) {
            gun.getItem().onUseTick(test.getLevel(), player, gun, gun.getUseDuration() - i);
        }
        var fired = test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(2),
                shot -> shot.getOwner() == player);
        test.assertTrue(fired.size() == 10, "Expected ten rounds in 48 ticks, got " + fired.size());
        fired.forEach(Entity::discard);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void powderFuseIsBounded(GameTestHelper test) {
        var level = test.getLevel();
        var player = shooter(test, GWRItems.ironGun.get(), GUNPOWDER_BAG.get());
        level.addNewPlayer(player);
        var mob = test.spawn(EntityType.IRON_GOLEM, 5, 1, 6);
        mob.setNoAi(true);
        for (int i = 0; i < 50; i++) Powder.attach(player, mob);
        test.runAfterDelay(40, () -> test.assertTrue(mob.getHealth() == 100, "Stacking did not extend fuse"));
        test.runAfterDelay(46, () -> {
            level.removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
            test.assertTrue(mob.getHealth() == 90, "Full charge should detonate once for ten damage");
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void combatConfigRoundTrip(GameTestHelper test) {
        double multiplier = CombatConfig.pelletDamage.get();
        int window = CombatConfig.grooveWindow.count();
        boolean hitFriendly = CombatConfig.orbitHitFriendly.get();
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CombatConfig.pelletDamage.set(72.5);
            CombatConfig.grooveWindow.set(5);
            CombatConfig.orbitHitFriendly.set(false);
            new CombatSettingsPacket(CombatConfig.snapshot()).encode(buffer);
            var packet = CombatSettingsPacket.decode(buffer);
            var values = packet.values();
            var bools = packet.bools();
            test.assertTrue(java.util.Arrays.equals(values, CombatConfig.snapshot()), "Config packet changed values");
            test.assertTrue(java.util.Arrays.equals(bools, CombatConfig.boolSnapshot()), "Config packet changed bools");
            CombatConfig.pelletDamage.set(multiplier);
            CombatConfig.grooveWindow.set(window);
            CombatConfig.orbitHitFriendly.set(true);
            CombatConfig.setRemote(values, packet.lists(), bools);
            CombatConfig.pelletDamage.set(12);
            CombatConfig.grooveWindow.set(1);
            CombatConfig.orbitHitFriendly.set(true);
            test.assertTrue(CombatConfig.pelletDamage.get() == 72.5, "Remote values must be read-only");
            test.assertTrue(CombatConfig.grooveWindow.count() == 5, "Remote timing window changed on the client");
            test.assertTrue(!CombatConfig.orbitHitFriendly.get(), "Remote bools must be read-only");
        } finally {
            CombatConfig.setRemote(null);
            CombatConfig.pelletDamage.set(multiplier);
            CombatConfig.grooveWindow.set(window);
            CombatConfig.orbitHitFriendly.set(hitFriendly);
            buffer.release();
        }
        test.assertTrue(CombatConfig.pelletDamage.get() == multiplier, "Server values leaked into local config");
        test.assertTrue(CombatConfig.orbitHitFriendly.get() == hitFriendly, "Server bools leaked into local config");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void soloAndChargeMath(GameTestHelper test) {
        test.assertTrue(CombatConfig.ALL.size() == 88 && CombatConfig.ALL.get(85) == CombatConfig.resonanceBonus
                        && CombatConfig.ALL.get(86) == CombatConfig.resonanceWindow && CombatConfig.ALL.get(87) == CombatConfig.bellDelay,
                "Unexpected fork or bell setting order in the combat snapshot: " + CombatConfig.ALL.size());
        test.assertTrue(CombatMath.chargeLevel(1, 2, 4) == 1 && CombatMath.chargeLevel(42, 2, 4) == 4,
                "Invalid powder charge");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void slimeActiveBounceCapEvictsOldest(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        double oldCap = CombatConfig.maxActiveBounces.get();
        try {
            CombatConfig.maxActiveBounces.set(4); // min allowed value
            var spawned = new ArrayList<BulletEntity>();
            for (int i = 0; i < 5; i++) {
                var all = fire(test, player);
                for (var b : all) {
                    if (!spawned.contains(b)) spawned.add(b);
                }
            }
            test.assertTrue(spawned.size() == 5, "Expected 5 distinct bullets fired, got " + spawned.size());
            test.assertTrue(spawned.get(0).isRemoved(), "Oldest bouncing bullet should be evicted when cap (4) is exceeded");
            for (int i = 1; i < 5; i++) {
                test.assertTrue(!spawned.get(i).isRemoved(), "Newest bouncing bullet " + i + " should survive");
            }
            test.assertTrue(SlimeBounces.activeCount(player) == 4,
                    "Expected 4 active bouncing bullets, got " + SlimeBounces.activeCount(player));
            for (int i = 1; i < 5; i++) spawned.get(i).discard();
        } finally {
            CombatConfig.maxActiveBounces.set(oldCap);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void configurableGear(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get(), ENDER_HALO.get(),
                SHELL.get(), SNIPER_SCOPE.get());
        var inventory = CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new);
        var gear = inventory.getStacksHandler("gear").orElseThrow();
        test.assertTrue(gear.getSlots() == 4 && inventory.isEquipped(SNIPER_SCOPE.get()), "Fourth Gear slot unavailable");
        double old = CombatConfig.gearSlots.get();
        try {
            CombatConfig.gearSlots.set(6);
            GearSlots.apply(player);
            GearSlots.apply(player);
            test.assertTrue(gear.getSlots() == 6, "Growing slots duplicated or ignored");
            test.assertTrue(!gear.getPermanentModifiers().isEmpty(), "Expanded slots must survive a world reload");
            CombatConfig.gearSlots.set(2);
            GearSlots.apply(player);
            test.assertTrue(gear.getSlots() == 2 && inventory.isEquipped(ENDER_HALO.get()), "Invalid Gear shrink");
            test.assertTrue(inventory.getStacksHandler("bulletpocket").orElseThrow().getSlots() == 1, "Changed pocket slots");
        } finally {
            CombatConfig.gearSlots.set(old);
            GearSlots.apply(player);
        }
        test.assertTrue(gear.getSlots() == 4, "Default size was not restored");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void gummyLaunchSpeed(GameTestHelper test) {
        for (Item gun : List.of(GWRItems.ironGun.get(), GWRItems.diamondSniper.get(), GWRItems.diamondShotgun.get())) {
            var player = shooter(test, gun, SLIME_CHARM.get());
            var shots = fire(test, player);
            test.assertTrue(!shots.isEmpty(), "Gun produced no gummy rounds");
            for (var bullet : shots) {
                test.assertTrue(Math.abs(bullet.getDeltaMovement().length() - .55) < 1e-5
                        && Math.abs(bullet.getPersistentData().getFloat("scomHopLift") - .6) < 1e-5,
                        "Gummy arc depended on weapon speed: " + gun);
                bullet.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void gummyIgnoresAmmoDamping(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        if (ModList.get().isLoaded("gwrexpansions")) {
            var slime = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:slime_bullet"));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(slime, 8));
        }
        var bullet = fire(test, player).get(0);
        test.setBlock(new BlockPos(5, 1, 5), Blocks.STONE);
        for (int i = 0; i < 8; ++i) {
            bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.15, 5.1)));
            bullet.setDeltaMovement(0, -.4, .5);
            bullet.tick();
            test.assertTrue(!bullet.isRemoved() && bullet.getDeltaMovement().distanceTo(new Vec3(0, .6, .5)) < 1e-5,
                    "Ammo callback changed the hop at bounce " + i);
        }
        bullet.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void slimeGroundHops(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        var bullet = fire(test, player).get(0);
        double damage = bullet.getDamage();
        double lift = .6;
        test.assertTrue(bullet.getPersistentData().getInt("scomBounces") == 8, "Expected eight hops");
        for (int z = 2; z <= 10; z++) test.setBlock(new BlockPos(5, 1, z), Blocks.STONE);
        bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.2, 2.2)));
        bullet.setDeltaMovement(0, 0, .06);
        bullet.tick();
        test.assertTrue(bullet.getDeltaMovement().y < 0, "A level shot never began to fall");
        int hops = 0;
        double apex = 0;
        for (int tick = 0; tick < 135 && !bullet.isRemoved(); tick++) {
            bullet.tick();
            apex = Math.max(apex, bullet.getY() - test.absolutePos(new BlockPos(5, 2, 2)).getY());
            int left = bullet.getPersistentData().getInt("scomBounces");
            if (left == 8 - hops) continue;
            if (hops > 0) test.assertTrue(Math.abs(apex - 1.981) < .005, "Hop apex drifted: " + apex);
            apex = 0;
            hops++;
            test.assertTrue(left == 8 - hops && Math.abs(bullet.getDeltaMovement().y - lift) < 1e-5,
                    "Hop height compounded or the impact was processed twice");
            test.assertTrue(bullet.getDamage() == damage && Math.abs(bullet.getDeltaMovement().z - .06) < 1e-5,
                    "Hop altered damage or horizontal speed");
        }
        test.assertTrue(hops == 8 && bullet.isRemoved(), "Spent round ignored the floor");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void slimeBlockEffects(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        var bullet = fire(test, player).get(0);
        bullet.setItem(new ItemStack(GWRItems.explosiveBullet.get()));
        bullet.setDamage(4);
        for (int z : new int[]{3, 8}) {
            var target = new BlockPos(5, 1, z);
            test.setBlock(target, Blocks.TARGET);
            var cow = test.spawn(EntityType.COW, 6, 2, z);
            bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.3, z + .5)));
            bullet.setDeltaMovement(0, -1, 0);
            bullet.tick();
            test.assertTrue(test.getBlockState(target).getValue(BlockStateProperties.POWER) > 0,
                    "Landing skipped the target block callback");
            test.assertTrue(!bullet.isRemoved() && Math.abs(cow.getHealth() - (cow.getMaxHealth() - 3)) < .01,
                    "Each landing must trigger exactly one explosive ammo callback");
        }
        bullet.discard();
        test.succeed();
    }

    static int expectedJets(CompoundTag state) {
        // The original X/+ pattern counts jets per arm. The newer radial wave stores a total.
        return state.getInt("JetCount") * (state.contains("WaveRadius") ? 1 : 4);
    }

    static boolean isFlameJet(Entity entity) {
        return entity.getClass().getSimpleName().equals("Flame_Jet_Entity");
    }

    @GameTest(template = "range", batch = "lava", timeoutTicks = 140)
    public static void gummyLavapowerImpacts(GameTestHelper test) {
        if (!ModList.get().isLoaded("gwrexpansions") || !ModList.get().isLoaded("cataclysm")) {
            test.succeed();
            return;
        }
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        var lava = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:lavapower_bullet"));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(lava, 8));
        var bullet = fire(test, player).get(0);
        var state = new CompoundTag();
        bullet.addAdditionalSaveData(state);
        int expected = expectedJets(state);
        test.assertTrue(expected > 0, "Expected lava ammo with flame jets enabled");
        var origin = test.absoluteVec(new Vec3(5.5, 2.3, 5.5));
        bullet.setPos(origin);
        bullet.setDeltaMovement(0, -1, 0);
        var area = bullet.getBoundingBox().inflate(6);
        var seen = new java.util.HashSet<Integer>();
        // Let the actual projectile fall back onto the same floor. GWRE merges nearby impacts
        // for two ticks before spawning its jets, some of which outlive the next landing.
        for (int i = 0; i <= 8; i++) {
            int landing = i + 1;
            test.runAfterDelay(6 + 13 * i, () -> {
                var jets = test.getLevel().getEntities((Entity) null, area,
                        CombatTests::isFlameJet);
                long fresh = jets.stream().filter(e -> seen.add(e.getId())).count();
                test.assertTrue(fresh == expected,
                        "Landing " + landing + " spawned " + fresh + " new lava jets, expected " + expected);
                test.assertTrue(bullet.isRemoved() == (landing == 9), "Wrong lifetime at landing " + landing);
                if (landing == 9) test.succeed();
            });
        }
    }

    @GameTest(template = "range")
    public static void slimeWallAndCeiling(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        var bullet = fire(test, player).get(0);
        double damage = bullet.getDamage();
        double lift = .6;
        var target = new BlockPos(5, 3, 5);
        test.setBlock(target, Blocks.STONE);
        Vec3 center = Vec3.atCenterOf(test.absolutePos(target));
        Direction[] faces = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST,
                Direction.DOWN, Direction.UP, Direction.NORTH, Direction.DOWN, Direction.WEST};
        for (int i = 0; i < faces.length; i++) {
            Direction face = faces[i];
            Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
            Vec3 tangent = face.getAxis().isVertical() ? new Vec3(.25, 0, .1) : new Vec3(0, .25, 0);
            bullet.setPos(center.add(normal.scale(1.5)));
            bullet.setDeltaMovement(tangent.subtract(normal.scale(2)));
            bullet.tick();
            if (i == 8) {
                test.assertTrue(bullet.isRemoved(), "Ninth impact exceeded the shared bounce limit");
                break;
            }
            Vec3 expected = tangent.add(normal.scale(face == Direction.UP ? lift : 2));
            test.assertTrue(!bullet.isRemoved() && bullet.getDeltaMovement().distanceTo(expected) < 1e-5,
                    "Incorrect outgoing velocity at " + face);
            test.assertTrue(bullet.getPersistentData().getInt("scomBounces") == 7 - i
                    && bullet.getDamage() == damage, "Bad bounce budget or damage at " + face);
            test.assertTrue(bullet.position().subtract(center).dot(normal) > .5,
                    "Projectile stuck in the hit face " + face);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void cowboySixShots(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), COWBOY_HAT.get(), SHELL.get());
        var gun = GWRItems.ironGun.get();
        int delay = gun.getFireDelay(player.getMainHandItem(), player);
        var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player);
        for (int i = 1; i <= delay * 4; i++) {
            player.tickCount++;
            CowboyHat.tick(tick);
            test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == Math.min(3, i / delay),
                    "Wrong reserve accumulation or cap");
            test.assertTrue(!player.getCooldowns().isOnCooldown(gun), "Earning reserves blocked firing");
        }
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        gun.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == 3, "Dry fire spent a reserve");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(GWRItems.ironBullet.get(), 48));
        for (int i = 1; i <= 4; i++) {
            gun.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
            test.assertTrue(player.getCooldowns().isOnCooldown(gun) == (i == 4), "Incorrect cooldown on shot " + i);
            test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == Math.max(0, 3 - i),
                    "Multiple pellets spent extra reserves");
            test.assertTrue(player.getOffhandItem().getCount() == 48 - i, "Reserve changed ammunition use");
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void cowboyPauseAndSwap(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), COWBOY_HAT.get());
        var gun = GWRItems.ironGun.get();
        int delay = gun.getFireDelay(player.getMainHandItem(), player);
        var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player);
        for (int i = 0; i < delay * 3 - 1; i++) {
            player.tickCount++;
            CowboyHat.tick(tick);
        }
        gun.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        for (int i = 1; i <= 12; i++) {
            player.tickCount++;
            if (i == 4) gun.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
            CowboyHat.tick(tick);
            test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == (i < 4 ? 1 : 0),
                    "Firing did not refresh the eight-tick pause");
        }
        player.tickCount++;
        CowboyHat.tick(tick);
        test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == 1, "Partial progress was reset");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(gun));
        CowboyHat.tick(tick);
        test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == 0, "Another gun inherited reserves");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void cowboyGatling(GameTestHelper test) {
        var player = shooter(test, GWRItems.diamondGatling.get(), COWBOY_HAT.get());
        var stack = player.getMainHandItem();
        var gun = GWRItems.diamondGatling.get();
        int delay = gun.getFireDelay(stack, player);
        var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player);
        for (int i = 0; i < 3 * delay; i++) {
            player.tickCount++;
            CowboyHat.tick(tick);
        }
        for (int used = 0; used <= 3 + delay; used++) {
            player.tickCount++;
            gun.onUseTick(test.getLevel(), player, stack, gun.getUseDuration(stack) - used);
            CowboyHat.tick(tick);
            int expected = used < 4 ? used + 1 : used == 3 + delay ? 5 : 4;
            int fired = test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(2),
                    shot -> shot.getOwner() == player).size();
            test.assertTrue(fired == expected, "Gatling cadence at " + used + " (fired=" + fired + ")");
        }
        test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(2),
                shot -> shot.getOwner() == player).forEach(Entity::discard);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void sinkerSpeedAndGhost(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), LEAD_SINKER.get(), GHOST_POCKET_WATCH.get());
        double cooldown = CombatConfig.watchCooldownSeconds.get(), speed = CombatConfig.sinkerSpeed.get();
        double range = CombatConfig.sinkerRange.get(), bonus = CombatConfig.sinkerDamageBonus.get();
        try {
            CombatConfig.watchCooldownSeconds.set(0);
            CombatConfig.sinkerSpeed.set(20);
            CombatConfig.sinkerRange.set(4.5);
            CombatConfig.sinkerDamageBonus.set(45);
            ShotEffects.volley(player, player.getMainHandItem(), false, () -> {
                var bullet = new BulletEntity(test.getLevel(), player);
                bullet.setDeltaMovement(0, 0, 4);
                bullet.setDamage(10);
                test.getLevel().addFreshEntity(bullet);
            });
            var shots = test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(2),
                    b -> b.getOwner() == player);
            test.assertTrue(shots.size() == 2, "Missing watch shot");
            for (var bullet : shots) {
                test.assertTrue(Math.abs(bullet.getDeltaMovement().length() - .8) < 1e-6
                        && bullet.getPersistentData().getDouble("scomFlightLeft") == 4.5,
                        "Speed or range not applied exactly once");
                double scale = bullet.getPersistentData().contains("scomGhostScale") ? CombatConfig.watchDamage.fraction() : 1;
                test.assertTrue(Math.abs(bullet.getDamage() - 14.5 * scale) < 1e-5, "Incorrect sinker or ghost damage");
                bullet.discard();
            }
        } finally {
            CombatConfig.watchCooldownSeconds.set(cooldown);
            CombatConfig.sinkerSpeed.set(speed);
            CombatConfig.sinkerRange.set(range);
            CombatConfig.sinkerDamageBonus.set(bonus);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void sinkerClipsLastSegment(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), LEAD_SINKER.get());
        var bullet = fire(test, player).get(0);
        Vec3 origin = test.absoluteVec(new Vec3(2.5, 2.5, 1.5));
        bullet.setPos(origin);
        var target = new BlockPos(8, 2, 10);
        test.setBlock(target, Blocks.TARGET);
        // Turn after six blocks to keep the entire 14-block path inside the fixture.
        bullet.setDeltaMovement(6, 0, 0);
        bullet.tick();
        bullet.setDeltaMovement(0, 0, 5);
        bullet.tick();
        test.assertTrue(!bullet.isRemoved() && bullet.getPersistentData().getDouble("scomFlightLeft") == 3,
                "Incorrect remaining distance");
        player.setPos(player.position().add(0, 0, 3));
        bullet.tick();
        test.assertTrue(bullet.isRemoved() && bullet.position().distanceTo(origin.add(6, 0, 8)) < 1e-6,
                "The round followed the shooter or overshot its endpoint");
        test.assertTrue(test.getBlockState(target).getValue(BlockStateProperties.POWER) == 0,
                "A block beyond the limit received an impact");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void sinkerHaloCapacity(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), LEAD_SINKER.get(), ENDER_HALO.get(), SHELL.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        double cap = CombatConfig.orbitCapacity.get(), range = CombatConfig.captureRange.get();
        try {
            CombatConfig.orbitCapacity.set(1);
            CombatConfig.captureRange.set(12);
            var rounds = fire(test, player);
            for (var round : rounds) {
                test.assertTrue(Math.abs(round.getDamage() - 3.6 * 1.3) < 1e-5, "Wrong sinker pellet damage");
                round.setDeltaMovement(0, 12, 0);
                round.tick();
                test.assertTrue(((Orbit) round).sweetCharm$slot() < 0 && round.getPersistentData().getDouble("scomFlightLeft") == 2,
                        "At the normal halo threshold a sinker should have two blocks left");
                round.setDeltaMovement(0, 2, 0);
                round.tick();
            }
            test.assertTrue(rounds.get(0).isRemoved(),
                    "FIFO ring should discard the oldest round when a new sinker round enters");
            test.assertTrue(((Orbit) rounds.get(1)).sweetCharm$slot() == 0
                    && !rounds.get(1).getPersistentData().contains("scomFlightLeft"),
                    "Second round did not replace oldest round in orbit");
            test.assertTrue(Math.abs(rounds.get(1).getDamage() - 3.6 * 1.3) < 1e-5, "Orbit changed sinker damage");
            rounds.forEach(Entity::discard);
        } finally {
            CombatConfig.orbitCapacity.set(cap);
            CombatConfig.captureRange.set(range);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void sinkerBounceAndCapture(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), LEAD_SINKER.get(), SLIME_CHARM.get(), ENDER_HALO.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var bullet = fire(test, player).get(0);
        test.setBlock(new BlockPos(5, 1, 5), Blocks.TARGET);
        bullet.setPos(test.absoluteVec(new Vec3(5.5, 4, 5.5)));
        bullet.setDeltaMovement(0, -12, 0);
        bullet.tick();
        var data = bullet.getPersistentData();
        test.assertTrue(Math.abs(data.getDouble("scomFlightLeft") - 12) < 1e-6 && data.getInt("scomBounces") == 7,
                "Charge only the two blocks to the floor, not the whole tick or the collision nudge");
        bullet.setDeltaMovement(0, 12, 0);
        bullet.tick();
        test.assertTrue(((Orbit) bullet).sweetCharm$slot() == 0 && data.getInt("scomBounces") == 8,
                "The bounce path should count toward capture and entry should refresh hops");
        bullet.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void watchTiming(GameTestHelper test) {
        var timer = WatchTimer.equip(100, 20);
        test.assertTrue(timer.advance(499, 20).fire(499, 8) == timer, "Cooldown ended before 400 ticks");
        timer = timer.advance(500, 20);
        test.assertTrue(timer.phase() == WatchTimer.Phase.READY && timer.advance(2000, 20) == timer, "Ready expired");
        timer = timer.fire(2000, 8);
        test.assertTrue(timer.ticks() == 160 && timer.advance(2159, 20).fire(2159, 8) == timer,
                "An extra shot extended the ghost");
        var next = timer.advance(2160, 20);
        test.assertTrue(next.phase() == WatchTimer.Phase.CHARGING && next.start() == 2160
                && next.advance(2560, 20).phase() == WatchTimer.Phase.READY, "Cooldown overlapped ghost time");
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var packet = new WatchPacket(3, timer, new Vec3(5, 3, 5), new ItemStack(GWRItems.ironGun.get()), true);
            packet.encode(buf);
            test.assertTrue(WatchPacket.decode(buf).equals(packet), "Watch state did not survive network sync");
        } finally {
            buf.release();
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void watchMirrorsOnce(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), GHOST_POCKET_WATCH.get(), SLIME_CHARM.get());
        Vec3 startPos = player.position();
        double old = CombatConfig.watchCooldownSeconds.get();
        try {
            CombatConfig.watchCooldownSeconds.set(0);
            int ammo = player.getOffhandItem().getCount();
            var shots = fire(test, player);
            test.assertTrue(shots.size() == 2 && player.getOffhandItem().getCount() == ammo - 1,
                    "The first main-hand volley should use one round and produce exactly one echo");
            var ghost = shots.stream().filter(b -> b.getPersistentData().contains("scomGhostScale")).findFirst().orElseThrow();
            var original = shots.get(0) == ghost ? shots.get(1) : shots.get(0);
            test.assertTrue(Math.abs(ghost.getDamage() - original.getDamage() * CombatConfig.watchDamage.fraction()) < .001
                    && ghost.getPersistentData().getInt("scomBounces") == CombatConfig.maxHops.count(),
                    "Incorrect ghost damage or lost gummy effect");
            shots.forEach(Entity::discard);

            // Swapping to a different main-hand weapon must NOT be mirrored by the bound ghost.
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(GWRItems.diamondSniper.get()));
            var swapped = fire(test, player);
            test.assertTrue(swapped.size() == 1, "Ghost should only mirror its bound weapon");
            swapped.forEach(Entity::discard);

            // Move away and take non-lethal damage -> player rewinds to startPos and ghost ends into cooldown.
            player.setPos(startPos.add(4, 0, 0));
            CombatConfig.watchCooldownSeconds.set(20);
            float hpBefore = player.getHealth();
            PocketWatch.onDamaged(new LivingDamageEvent(player, player.damageSources().generic(), 2.0F));
            test.assertTrue(player.position().distanceTo(startPos) < 0.01,
                    "Damaged player did not rewind to ghost position");
            test.assertTrue(PocketWatch.state(player).phase() == WatchTimer.Phase.CHARGING,
                    "Ghost should vanish and enter cooldown after rewind");
            test.assertTrue(player.getHealth() == hpBefore, "onDamaged handler should not cancel damage");
        } finally {
            CombatConfig.watchCooldownSeconds.set(old);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void haloReturnAndInterpolation(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        double previous = CombatConfig.endermiteChance.get();
        double oldRange = CombatConfig.captureRange.get();
        try {
            test.assertTrue(Math.abs(oldRange - 32.0) < 1e-6, "Default captureRange should be 32, got " + oldRange);
            CombatConfig.endermiteChance.set(100);
            // The GameTest cavern has a deepslate ceiling at y=-35 (~21 blocks above eye level),
            // so test vertical capture mechanics at 12 blocks after verifying the 32-block default.
            CombatConfig.captureRange.set(12);
            var round = fire(test, player).get(0);
            round.setDeltaMovement(0, 10, 0);
            round.tick();
            test.assertTrue(((Orbit) round).sweetCharm$slot() < 0,
                    "10 blocks should NOT capture when captureRange is 12");
            round.setDeltaMovement(0, 5, 0);
            round.tick();
            test.assertTrue(((Orbit) round).sweetCharm$haloOwnerId() == player.getId(), "Missing client orbit owner");
            var mites = test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Endermite.class,
                    player.getBoundingBox().inflate(3));
            test.assertTrue(mites.size() == 1, "Expected one mite per guaranteed return");
            mites.forEach(Entity::discard);
            round.tick();
            test.assertTrue(test.getLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Endermite.class,
                    player.getBoundingBox().inflate(3)).isEmpty(), "Rolled again during orbit");
            round.discard();
            for (int i = 0; i < 40; i++) {
                Vec3 mid = Orbit.offset(i, 0, .5);
                test.assertTrue(Math.abs(mid.length() - 2) < 1e-7
                        && Math.abs(mid.distanceTo(Orbit.offset(i, 0, 0)) - mid.distanceTo(Orbit.offset(i+1, 0, 0))) < 1e-7,
                        "Orbit juddered at tick " + i);
            }
        } finally {
            CombatConfig.endermiteChance.set(previous);
            CombatConfig.captureRange.set(oldRange);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void enderHaloContact(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get(), BULLET_SHELL_CHARM.get());
        // range.nbt places its stone floor one block above the structure block.
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        test.assertTrue(CombatConfig.orbitHitFriendly.get(), "orbitHitFriendly should default to true");
        double old = CombatConfig.captureRange.get();
        boolean oldFriendly = CombatConfig.orbitHitFriendly.get();
        var bullet = fire(test, player).get(0);
        try {
            CombatConfig.captureRange.set(3);
            CombatConfig.orbitHitFriendly.set(false);
            bullet.setDeltaMovement(0, 0, 5);
            test.setBlock(new BlockPos(5, 3, 9), Blocks.STONE);
            bullet.tick();
            test.assertTrue(((Orbit) bullet).sweetCharm$slot() == 0 && !bullet.isRemoved(), "Wall beyond range preempted capture");
            test.assertTrue(!bullet.getPersistentData().contains("scomBounces"), "Capture gave a normal round bounces");
            test.assertTrue(Math.abs(bullet.position().distanceTo(player.getBoundingBox().getCenter()) - 2) < .01, "Bad radius");
            var cow = test.spawn(EntityType.COW, 5, 1, 5);
            cow.setPos(bullet.getX(), player.getY(), bullet.getZ());
            for (int i = 0; i < 110; i++) bullet.tick();
            test.assertTrue(!bullet.isRemoved() && cow.getHealth() == cow.getMaxHealth(), "Shield expired or hit a passive mob when disabled");
            var zombie = test.spawn(EntityType.ZOMBIE, 5, 1, 5);
            zombie.setPos(bullet.getX(), player.getY(), bullet.getZ());
            player.setPos(player.position().add(.2, 0, 0));
            test.assertTrue(Orbit.hostile(player, zombie), "Zombie was not hostile");
            test.assertTrue(Orbit.visible(player, bullet.position()) && player.hasLineOfSight(zombie), "Contact was occluded");
            test.assertTrue(Orbit.contact(player, bullet, Orbit.position(player, 0)) != null,
                    "Missing contact at " + bullet.position() + " vs " + zombie.getBoundingBox());
            bullet.tick();
            test.assertTrue(bullet.isRemoved(), "Contact must spend one round");
            test.assertTrue(zombie.getHealth() < zombie.getMaxHealth(), "Contact dealt no damage");
        } finally {
            CombatConfig.captureRange.set(old);
            CombatConfig.orbitHitFriendly.set(oldFriendly);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void enderHaloHitsFriendlyByDefault(GameTestHelper test) {
        test.assertTrue(CombatConfig.orbitHitFriendly.get(), "orbitHitFriendly should default to true");
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        double old = CombatConfig.captureRange.get();
        var bullet = fire(test, player).get(0);
        try {
            CombatConfig.captureRange.set(3);
            bullet.setDeltaMovement(0, 0, 5);
            bullet.tick();
        } finally {
            CombatConfig.captureRange.set(old);
        }
        test.assertTrue(((Orbit) bullet).sweetCharm$slot() == 0 && !bullet.isRemoved(), "Bullet did not enter orbit");
        var cow = test.spawn(EntityType.COW, 5, 1, 5);
        cow.setPos(bullet.getX(), player.getY(), bullet.getZ());
        bullet.tick();
        test.assertTrue(bullet.isRemoved(), "Friendly contact must spend orbiting round");
        test.assertTrue(cow.getHealth() < cow.getMaxHealth(), "Ender Halo should damage friendly mob by default");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void bounceBeforeCapture(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get(), SLIME_CHARM.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var bullet = fire(test, player).get(0);
        double old = CombatConfig.captureRange.get();
        try {
            CombatConfig.captureRange.set(3);
            test.setBlock(new BlockPos(5, 1, 6), Blocks.STONE);
            bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.25, 5.5)));
            bullet.setDeltaMovement(0, -1, 4);
            bullet.tick();
            test.assertTrue(((Orbit) bullet).sweetCharm$slot() < 0 && bullet.getDeltaMovement().y > 0,
                    "A nearer floor must trigger a hop before capture");
            test.assertTrue(bullet.getPersistentData().getInt("scomBounces") == CombatConfig.maxHops.count() - 1,
                    "A pending capture refreshed the budget before the round entered orbit");
            bullet.tick();
            test.assertTrue(((Orbit) bullet).sweetCharm$slot() == 0 && !bullet.isRemoved(),
                    "Hopping round should enter orbit after crossing the range");
            test.assertTrue(bullet.getPersistentData().getInt("scomBounces") == CombatConfig.maxHops.count(),
                    "Capture did not restore a partially spent bounce budget");
            bullet.discard();
        } finally {
            CombatConfig.captureRange.set(old);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void gummyOrbitRefreshesOnce(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get(), SLIME_CHARM.get());
        player.setPos(test.absoluteVec(new Vec3(5.25, 2, 5.25)));
        double old = CombatConfig.maxHops.get();
        double oldRange = CombatConfig.captureRange.get();
        try {
            CombatConfig.maxHops.set(3);
            CombatConfig.captureRange.set(12); // Clear GameTest cavern deepslate ceiling at y=-35.
            var bullet = fire(test, player).get(0);
            var data = bullet.getPersistentData();
            data.putInt("scomBounces", 0);
            bullet.setDeltaMovement(0, 15, 0);
            bullet.tick();
            test.assertTrue(((Orbit) bullet).sweetCharm$slot() == 0 && data.getInt("scomBounces") == 3,
                    "An exhausted round must receive the configured budget on capture");
            // Manual ticks hold world time fixed, so the round stays above the same target block.
            var target = BlockPos.containing(bullet.getX(), player.getY() - .5, bullet.getZ());
            test.getLevel().setBlockAndUpdate(target, Blocks.TARGET.defaultBlockState());
            int left = 3;
            for (int i = 0; i < 60; i++) {
                bullet.tick();
                int now = data.getInt("scomBounces");
                test.assertTrue(!bullet.isRemoved() && (now == left || now == left - 1),
                        "Orbit reset the counter or spent more than one bounce per tick");
                if (now < left) {
                    test.assertTrue(Math.abs(bullet.getY() - player.getY()) < .01,
                            "Orbit spent a bounce without landing");
                    left = now;
                }
            }
            test.assertTrue(test.getLevel().getBlockState(target).getValue(BlockStateProperties.POWER) > 0,
                    "Orbital landing skipped the block callback");
            test.assertTrue(left == 0 && bullet.position().distanceTo(Orbit.position(player, 0)) < 1e-5,
                    "Spent rounds should stay in level orbit without refilling");
            bullet.discard();
        } finally {
            CombatConfig.maxHops.set(old);
            CombatConfig.captureRange.set(oldRange);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void enderHaloShieldBlockedByWall(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var bullet = fire(test, player).get(0);
        var zombie = test.spawn(EntityType.ZOMBIE, 5, 2, 8);
        bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.9, 8.5)));
        test.setBlock(new BlockPos(5, 2, 7), Blocks.STONE);
        test.setBlock(new BlockPos(5, 3, 7), Blocks.STONE);
        test.assertTrue(Orbit.contact(player, bullet, bullet.position()) == null, "Shield hit through wall");
        test.setBlock(new BlockPos(5, 2, 7), Blocks.AIR);
        test.setBlock(new BlockPos(5, 3, 7), Blocks.AIR);
        var contact = Orbit.contact(player, bullet, bullet.position());
        test.assertTrue(contact != null && contact.getEntity() == zombie, "Shield did not re-arm after removing wall");
        bullet.discard();
        test.succeed();
    }

    @GameTest(template = "range")
    public static void enderHaloFollowsPlayer(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get(), SHELL.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var bullets = fire(test, player);
        double oldRange = CombatConfig.captureRange.get();
        try {
            CombatConfig.captureRange.set(12); // Clear GameTest cavern deepslate ceiling at y=-35.
            for (var bullet : bullets) {
                bullet.setDeltaMovement(0, 15, 0);
                bullet.tick();
            }
        } finally {
            CombatConfig.captureRange.set(oldRange);
        }
        test.assertTrue(Math.abs(bullets.get(0).distanceTo(bullets.get(1)) - 4) < .01,
                "The first two rounds should occupy opposite slots");
        Vec3 start = bullets.get(0).position().subtract(player.getBoundingBox().getCenter());
        player.setPos(player.position().add(1, 0, 0));
        test.runAfterDelay(6, () -> {
            Vec3 offset = bullets.get(0).position().subtract(player.getBoundingBox().getCenter());
            test.assertTrue(Math.abs(offset.length() - 2) < .01 && Math.abs(offset.y) < .01
                    && offset.distanceTo(start) > .5, "Ring failed to rotate and follow a moving player");
            bullets.forEach(Entity::discard);
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void enderHaloCapAndUnequip(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get(), SHELL.get(), SLIME_CHARM.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var bullets = fire(test, player);
        double old = CombatConfig.orbitCapacity.get();
        double oldRange = CombatConfig.captureRange.get();
        try {
            CombatConfig.orbitCapacity.set(1);
            CombatConfig.captureRange.set(12); // Clear GameTest cavern deepslate ceiling at y=-35.
            for (var bullet : bullets) {
                bullet.getPersistentData().putInt("scomBounces", 0);
                bullet.setDeltaMovement(0, 15, 0);
                bullet.tick();
            }
            test.assertTrue(bullets.get(0).isRemoved() && ((Orbit) bullets.get(0)).sweetCharm$slot() == 0,
                    "Oldest orbiting round should be replaced (FIFO)");
            test.assertTrue(((Orbit) bullets.get(1)).sweetCharm$slot() == 0 && !bullets.get(1).isRemoved(),
                    "New round should take the evicted slot in orbit");
            test.assertTrue(bullets.get(1).getPersistentData().getInt("scomBounces") == CombatConfig.maxHops.count(),
                    "Newly captured round should refill its bounce budget");
            CuriosApi.getCuriosInventory(player).ifPresent(inv -> inv.setEquippedCurio("gear", 0, ItemStack.EMPTY));
            bullets.get(1).tick();
            test.assertTrue(bullets.get(1).isRemoved(), "Unequip left an orbiting round");
        } finally {
            CombatConfig.orbitCapacity.set(old);
            CombatConfig.captureRange.set(oldRange);
        }
        test.succeed();
    }

    @GameTest(template = "range", batch = "cocktail")
    public static void colorfulCocktailRandomizesBulletSpeedAndSize(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), COLORFUL_COCKTAIL.get());
        double oldSizeMin = CombatConfig.cocktailSizeMin.get();
        double oldSizeMax = CombatConfig.cocktailSizeMax.get();
        try {
            CombatConfig.cocktailSizeMin.set(150);
            CombatConfig.cocktailSizeMax.set(150);
            var volley = fire(test, player);
            test.assertTrue(volley.size() == 1, "Cocktail must NOT spawn extra projectiles, got " + volley.size());
            var bullet = volley.get(0);
            test.assertTrue(bullet.getPersistentData().getBoolean(Cocktail.CONVERTED_TAG),
                    "Cocktail failed to mark converted bullet");
            float scale = ((BulletScale) bullet).sweetCharm$visualScale();
            test.assertTrue(Math.abs(scale - 1.5F) < 1e-4F, "Expected randomized visual scale 1.5, got " + scale);
            bullet.discard();

            // Non-BulletEntity projectiles (e.g. ObsidianCoreEntity / AbstractArrow) must NOT be converted.
            var arrow = new Arrow(test.getLevel(), player);
            arrow.setPos(player.getEyePosition());
            arrow.setDeltaMovement(0, 0, 2);
            test.getLevel().addFreshEntity(arrow);
            test.assertTrue(!arrow.isRemoved(), "Cocktail must not intercept non-BulletEntity projectiles");
            arrow.discard();
        } finally {
            CombatConfig.cocktailSizeMin.set(oldSizeMin);
            CombatConfig.cocktailSizeMax.set(oldSizeMax);
        }
        test.succeed();
    }

    private static void voltageTick(GameTestHelper test) {
        HighVoltage.tick(new TickEvent.LevelTickEvent(net.minecraftforge.fml.LogicalSide.SERVER,
                TickEvent.Phase.END, test.getLevel(), () -> false));
    }

    @GameTest(template = "range", batch = "voltage")
    public static void voltageFreshRoundsAndRepeatedField(GameTestHelper test) {
        var owner = shooter(test, GWRItems.ironGun.get(), PORTABLE_HIGH_VOLTAGE.get());
        var mob = test.spawn(EntityType.HUSK, 5, 2, 5);
        mob.setNoAi(true);
        mob.invulnerableTime = 13;
        Vec3 center = mob.getBoundingBox().getCenter();
        var rounds = new ArrayList<BulletEntity>();
        for (int i = 0; i < 6; i++) {
            var b = new BulletEntity(test.getLevel(), owner);
            b.setDamage(i + 1);
            b.setPos(center.add(-1 + i * .25, 0, 1.6));
            b.setOldPosAndRot();
            b.setDeltaMovement(.12, 0, 0);
            test.getLevel().addFreshEntity(b);
            rounds.add(b);
        }
        float hp = mob.getHealth();
        voltageTick(test);
        test.assertTrue(mob.invulnerableTime == 13, "Shock replaced an unrelated immunity timer");
        test.assertTrue(Math.abs(hp - mob.getHealth() - 5) < .01, "Should sum 25% of 6+5+4+3+2");
        test.runAfterDelay(1, () -> {
            var b = new BulletEntity(test.getLevel(), owner);
            b.setDamage(8);
            b.setPos(center.add(0, 0, -1.5));
            b.setOldPosAndRot();
            test.getLevel().addFreshEntity(b);
            voltageTick(test);
            b.discard();
            test.assertTrue(Math.abs(hp - mob.getHealth() - 7) < .01, "Fresh round was gated by the previous volley");
        });
        test.runAfterDelay(4, () -> {
            voltageTick(test);
            test.assertTrue(Math.abs(hp - mob.getHealth() - 7) < .01, "Excess pellets or early pulse");
        });
        test.runAfterDelay(5, () -> {
            voltageTick(test);
            test.assertTrue(Math.abs(hp - mob.getHealth() - 8.5) < .01, "Expected one 25% repeat after four ticks");
            rounds.forEach(Entity::discard);
            test.succeed();
        });
    }

    @GameTest(template = "range", batch = "voltage")
    public static void voltageFinalSegmentStopsAtWall(GameTestHelper test) {
        var owner = shooter(test, GWRItems.ironGun.get(), PORTABLE_HIGH_VOLTAGE.get());
        var nearby = test.spawn(EntityType.HUSK, 4, 2, 5);
        var behind = test.spawn(EntityType.HUSK, 8, 2, 5);
        nearby.setNoAi(true);
        behind.setNoAi(true);
        for (int y = 1; y <= 4; y++) test.setBlock(new BlockPos(7, y, 5), Blocks.STONE);
        var b = new BulletEntity(test.getLevel(), owner);
        b.setPos(test.absoluteVec(new Vec3(1.5, 2.9, 5.5)));
        b.setOldPosAndRot();
        b.setDeltaMovement(9, 0, 0);
        b.setDamage(8);
        // Move the first victim off the direct line but keep it inside the shock radius.
        nearby.setPos(nearby.position().add(0, 0, 1.5));
        test.getLevel().addFreshEntity(b);
        b.tick();
        test.assertTrue(b.isRemoved(), "The test round did not hit the wall");
        voltageTick(test);
        test.assertTrue(Math.abs(nearby.getMaxHealth() - nearby.getHealth() - 2) < .01,
                "Final flight segment disappeared with the round");
        test.assertTrue(behind.getHealth() == behind.getMaxHealth(), "Shock reached through the wall");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void portableHighVoltageShocksHostile(GameTestHelper test) {
        test.assertTrue(CombatConfig.arcInterval.initial == 8,
                "Expected an 8-tick base pulse interval, got " + CombatConfig.arcInterval.initial);
        var player = shooter(test, GWRItems.ironGun.get(), PORTABLE_HIGH_VOLTAGE.get());
        var z1 = test.spawn(EntityType.ZOMBIE, 5, 2, 5);
        z1.setNoAi(true);
        double oldCap = CombatConfig.arcMaxScaleBullets.get();
        double oldInterval = CombatConfig.arcInterval.get();
        try {
            CombatConfig.arcMaxScaleBullets.set(3);

            // 1. Single bullet passing near z1 deals 1x (25% of 10 = 2.5).
            var b1 = new BulletEntity(test.getLevel(), player);
            b1.setDamage(10);
            Vec3 c1 = z1.getBoundingBox().getCenter();
            b1.xOld = c1.x - 1.5;
            b1.yOld = c1.y;
            b1.zOld = c1.z;
            b1.setPos(c1.x + 1.5, c1.y, c1.z);
            test.getLevel().addFreshEntity(b1);

            float hp1 = z1.getHealth();
            voltageTick(test);
            float singleDmg = hp1 - z1.getHealth();
            test.assertTrue(Math.abs(singleDmg - 2.5F) < 0.05F,
                    "Single bullet path shock expected 2.5 damage, got " + singleDmg);

            float hpAfterFirst = z1.getHealth();
            voltageTick(test);
            test.assertTrue(z1.getHealth() == hpAfterFirst,
                    "Built-in per-target cooldown should block immediate repeat shock");

            b1.discard();
            z1.discard();

            // 2. Four linked bullets (> cap of 3) scale damage to cap (3 * 2.5 = 7.5).
            var z2 = test.spawn(EntityType.ZOMBIE, 5, 2, 8);
            z2.setNoAi(true);
            Vec3 c2 = z2.getBoundingBox().getCenter();
            var chain = new ArrayList<BulletEntity>();
            for (int i = 0; i < 4; i++) {
                var b = new BulletEntity(test.getLevel(), player);
                b.setDamage(10);
                double ox = (i - 1.5) * 1.0;
                b.xOld = c2.x + ox;
                b.yOld = c2.y;
                b.zOld = c2.z;
                b.setPos(c2.x + ox, c2.y, c2.z);
                test.getLevel().addFreshEntity(b);
                chain.add(b);
            }
            float hp2 = z2.getHealth();
            voltageTick(test);
            float cappedDmg = hp2 - z2.getHealth();
            test.assertTrue(Math.abs(cappedDmg - 7.5F) < 0.05F,
                    "Capped 4-bullet chain shock expected 7.5 damage (cap=3), got " + cappedDmg);

            chain.forEach(Entity::discard);
            z2.discard();
        } finally {
            CombatConfig.arcMaxScaleBullets.set(oldCap);
            CombatConfig.arcInterval.set(oldInterval);
        }
        test.succeed();
    }

    @GameTest(template = "range", batch = "spurs")
    public static void spursDiamondFragmentsFly(GameTestHelper test) {
        if (!ModList.get().isLoaded("gwrexpansions")) {
            test.succeed();
            return;
        }
        var diamond = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:diamond_bullet"));
        var fragment = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:diamond_bullet_shrapnel"));
        var player = shooter(test, GWRItems.ironGun.get(), SPURS.get());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(diamond, 8));
        var target = test.spawn(EntityType.ZOMBIE, 5, 2, 5);
        target.setNoAi(true);
        test.setBlock(new BlockPos(5, 3, 8), Blocks.TARGET);
        for (boolean hitMob : new boolean[]{true, false}) {
            fire(test, player);
            if (hitMob) {
                test.assertTrue(target.getHealth() < target.getMaxHealth() && target.isAlive(),
                        "Diamond primary failed to hit immediately");
                target.discard();
            } else {
                test.assertTrue(test.getBlockState(new BlockPos(5, 3, 8)).getValue(BlockStateProperties.POWER) > 0,
                        "Diamond primary failed to reach the block immediately");
            }
            var rounds = test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(10),
                    b -> b.getOwner() == player);
            test.assertTrue(rounds.size() >= 2 && rounds.size() <= 4, "Expected 2-4 live fragments, got " + rounds.size());
            for (var round : rounds) {
                test.assertTrue(round.getItem().is(fragment) && round instanceof PiercingBulletEntity piercing
                        && piercing.getPierce() == 2 && round.isAddedToWorld() && !round.isRemoved()
                        && round.getDeltaMovement().length() < 1.2, "Lost native diamond fragment state");
                // Aim into open space so the random fragment direction cannot point back into the wall.
                round.setDeltaMovement(0, 0, -1);
                Vec3 start = round.position();
                round.tick();
                test.assertTrue(!round.isRemoved() && round.position().distanceTo(start.add(0, 0, -1)) < .001,
                        "Fragment was resolved as another ray or failed to move");
                round.discard();
            }
        }
        test.succeed();
    }

    @GameTest(template = "range", batch = "spurs")
    public static void spursRecoilRecovery(GameTestHelper test) {
        var gun = GWRItems.ironGun.get();
        var player = shooter(test, gun, SPURS.get());
        var stack = player.getMainHandItem();
        var ammo = player.getOffhandItem();
        player.setDeltaMovement(Vec3.ZERO);
        Spurs.applyRecoil(gun, player, stack, ammo);
        double first = -player.getDeltaMovement().z;
        test.assertTrue(first > .1 && first < .25, "Incorrect reduced opening impulse " + first);
        Spurs.applyRecoil(gun, player, stack, ammo);
        test.assertTrue(-player.getDeltaMovement().z == first, "Stacked recoil in the same tick");
        player.tickCount += 2;
        Spurs.applyRecoil(gun, player, stack, ammo);
        double extra = -player.getDeltaMovement().z - first;
        test.assertTrue(extra > 0 && extra < first * .2, "Repeated shot did not taper with speed");
        player.tickCount += 10;
        player.setDeltaMovement(Vec3.ZERO);
        Spurs.applyRecoil(gun, player, stack, ammo);
        test.assertTrue(Math.abs(player.getDeltaMovement().z + first) < 1e-6, "Recoil never recovered");
        player.tickCount += 10;
        var external = new Vec3(.2, .4, -2);
        player.setDeltaMovement(external);
        Spurs.applyRecoil(gun, player, stack, ammo);
        test.assertTrue(player.getDeltaMovement().equals(external), "Modified unrelated movement above the limit");
        test.succeed();
    }

    @GameTest(template = "range", batch = "spurs")
    public static void spursIgnitiumSustainedFire(GameTestHelper test) {
        if (!ModList.get().isLoaded("gwrexpansions") || !ModList.get().isLoaded("cataclysm")) {
            test.succeed();
            return;
        }
        var gun = (lykrast.gunswithoutroses.item.GatlingItem) ForgeRegistries.ITEMS.getValue(
                ResourceLocation.tryParse("gwrexpansions:ignitium_gatling"));
        for (boolean soul : new boolean[]{false, true}) {
            var player = shooter(test, gun, SPURS.get());
            var stack = player.getMainHandItem();
            // The public gun has fixed cadence. Newer versions spin up during actual use.
            player.setXRot(90);
            player.setDeltaMovement(Vec3.ZERO);
            var warmup = shooter(test, gun);
            var warmStack = warmup.getMainHandItem();
            if (soul) warmStack.getOrCreateTag().putInt("IgnitiumBlueFireTicks", 200);
            test.assertTrue(gun.use(test.getLevel(), warmup, InteractionHand.MAIN_HAND).getResult().consumesAction(),
                    "Ignitium did not start");
            for (int i = 0; i < 60; i++) {
                warmup.tickCount++;
                gun.onUseTick(test.getLevel(), warmup, warmStack, gun.getUseDuration(warmStack) - i);
            }
            double delay = gun.getFireDelayFractional(warmStack, warmup);
            test.assertTrue(warmup.getOffhandItem().getCount() < 48 && delay >= 1 && delay < 10,
                    "Expected rapid sustained fire, got delay " + delay);
            stack.setTag(warmStack.getTag() == null ? null : warmStack.getTag().copy());
            warmup.stopUsingItem();
            test.assertTrue(Math.abs(gun.getFireDelayFractional(stack, player) - delay) < .001,
                    "Spurs changed Ignitium cadence");
            double next = 0;
            int shots = 0;
            for (int tick = 0; tick < 100; tick++) {
                player.tickCount++;
                if (tick < next) continue;
                next += delay;
                if (shots > 0) player.setDeltaMovement(0, -.12, 0);
                player.setOnGround(shots == 0);
                Spurs.applyRecoil(gun, player, stack, player.getOffhandItem());
                test.assertTrue(shots == 0 ? player.getDeltaMovement().y > 0 : player.getDeltaMovement().y == -.12,
                        "Repeated Ignitium recoil boosted the player in midair");
                shots++;
            }
            test.assertTrue(shots >= Math.floor(100 / delay), "Insufficient consecutive shots");
        }
        test.succeed();
    }

    @GameTest(template = "range", batch = "spurs")
    public static void spursMirrorsPiercingRounds(GameTestHelper test) {
        checkPiercingMirror(test, false);
        checkPiercingMirror(test, true);
        test.succeed();
    }

    private static void checkPiercingMirror(GameTestHelper test, boolean fork) {
        var player = shooter(test, GWRItems.ironGun.get(), SPURS.get(), GHOST_POCKET_WATCH.get());
        if (fork) CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new)
                .setEquippedCurio("gear", 2, new ItemStack(RESONANCE_TUNING_FORK.get()));
        // Aim both rays through the bodies. Random gun spread can otherwise miss the rear target.
        player.getAttribute(lykrast.gunswithoutroses.registry.GWRAttributes.spread.get()).setBaseValue(0);
        player.setXRot(4);
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(GWRItems.amethystBullet.get(), 8));
        var first = test.spawn(EntityType.ZOMBIE, 5, 2, 4);
        var second = test.spawn(EntityType.ZOMBIE, 5, 2, 7);
        first.setNoAi(true);
        second.setNoAi(true);
        var impacts = new ArrayList<BulletEntity>();
        var targets = new ArrayList<Entity>();
        Consumer<ProjectileImpactEvent> observe = e -> {
            if (e.getProjectile() instanceof BulletEntity round && round.getOwner() == player
                    && e.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit) {
                impacts.add(round);
                targets.add(hit.getEntity());
            }
        };
        double cooldown = CombatConfig.watchCooldownSeconds.get();
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, ProjectileImpactEvent.class, observe);
        try {
            CombatConfig.watchCooldownSeconds.set(0);
            fire(test, player);
            long echoes = impacts.stream().filter(b -> b.getPersistentData().contains("scomGhostScale")).count();
            test.assertTrue(impacts.size() == 4 && echoes == 2 && first.getHealth() < first.getMaxHealth()
                    && second.getHealth() < second.getMaxHealth(), "Expected one native and one ghost hit per target, got "
                    + impacts.size() + " hits with " + echoes + " echoes, fork=" + fork);
            for (Entity target : List.of(first, second)) {
                int direct = 0, mirrored = 0;
                for (int i = 0; i < targets.size(); ++i) {
                    if (targets.get(i) != target) continue;
                    if (impacts.get(i).getPersistentData().contains("scomGhostScale")) ++mirrored;
                    else ++direct;
                }
                test.assertTrue(direct == 1 && mirrored == 1, "Incorrect piercing hit distribution, fork=" + fork);
            }
        } finally {
            CombatConfig.watchCooldownSeconds.set(cooldown);
            MinecraftForge.EVENT_BUS.unregister(observe);
            first.discard();
            second.discard();
        }
    }

    @GameTest(template = "range", batch = "spurs")
    public static void spursUsesWeaponCollision(GameTestHelper test) {
        var owner = shooter(test, GWRItems.ironGun.get(), SPURS.get(), SLIME_CHARM.get(), ENDER_HALO.get());
        var custom = new BulletEntity(test.getLevel(), owner) {
            int calls;
            @Override protected void processCollision() {
                calls++;
                test.assertTrue(Math.abs(getDeltaMovement().length() - CombatConfig.spursRange.get()) < .001,
                        "Weapon did not receive the hitscan segment");
                super.processCollision();
            }
        };
        custom.setItem(new ItemStack(GWRItems.explosiveBullet.get()));
        custom.setDamage(4);
        custom.setDeltaMovement(0, 0, 2);
        test.setBlock(new BlockPos(5, 3, 8), Blocks.TARGET);
        var cow = test.spawn(EntityType.COW, 6, 3, 8);
        ShotEffects.volley(owner, owner.getMainHandItem(), false, () -> test.getLevel().addFreshEntity(custom));
        test.assertTrue(custom.calls == 1 && custom.isRemoved() && !custom.isAddedToWorld(),
                "Spurs bypassed native collision or published a spent bullet");
        test.assertTrue(test.getBlockState(new BlockPos(5, 3, 8)).getValue(BlockStateProperties.POWER) > 0
                && Math.abs(cow.getHealth() - cow.getMaxHealth() + 3) < .01, "Missing native block splash");
        test.succeed();
    }

    @GameTest(template = "range", batch = "spurs")
    public static void spursGwreConversions(GameTestHelper test) {
        if (!ModList.get().isLoaded("gwrexpansions") || !ModList.get().isLoaded("cataclysm")) {
            test.succeed();
            return;
        }
        for (int x = 3; x <= 7; x++) for (int y = 2; y <= 5; y++) {
            test.setBlock(new BlockPos(x, y, 6), Blocks.STONE);
        }
        String tidal = ForgeRegistries.ITEMS.containsKey(ResourceLocation.tryParse("gwrexpansions:tidal_flow"))
                ? "tidal_flow" : "tidal_pistol";
        checkConversion(test, tidal, "gwrexpansions:golden_bullet", "tidal_bullet");
        checkConversion(test, "cursium_sniper", "gwrexpansions:golden_bullet", "cursium_bullet");
        checkConversion(test, "netherite_monster_shotgun", "gwrexpansions:golden_bullet", "lavapower_bullet");
        checkConversion(test, "ceraunus_burst", "gunswithoutroses:iron_bullet", "ceraunus_water_bullet");
        checkConversion(test, "ceraunus_burst", "gwrexpansions:golden_bullet", "ceraunus_storm_bullet");
        checkConversion(test, "ceraunus_burst", "gwrexpansions:diamond_bullet", "ceraunus_lightning_bullet");
        var zombie = test.spawn(EntityType.ZOMBIE, 5, 2, 4);
        zombie.setNoAi(true);
        checkConversion(test, "ignitium_gatling", "gwrexpansions:golden_bullet", "ignitium_bullet");
        test.assertTrue(zombie.getHealth() < zombie.getMaxHealth() && zombie.getActiveEffects().stream().anyMatch(e ->
                ForgeRegistries.MOB_EFFECTS.getKey(e.getEffect()).getPath().contains("blazing_brand")),
                "Converted Ignitium shot lost its brand");
        test.succeed();
    }

    private static void checkConversion(GameTestHelper test, String gun, String ammo, String expected) {
        var player = shooter(test, ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:" + gun)),
                SPURS.get(), ENDER_HALO.get(), SLIME_CHARM.get());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(ammo)), 8));
        var impacts = new ArrayList<BulletEntity>();
        Consumer<ProjectileImpactEvent> observer = event -> {
            if (event.getProjectile() instanceof BulletEntity b && b.getOwner() == player) impacts.add(b);
        };
        MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, ProjectileImpactEvent.class, observer);
        try {
            fire(test, player);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(observer);
        }
        test.assertTrue(!impacts.isEmpty(), "No immediate impact for " + gun + " with " + ammo);
        for (var round : impacts) {
            var type = ForgeRegistries.ENTITY_TYPES.getKey(round.getType());
            test.assertTrue(type.toString().equals("gwrexpansions:" + expected) && !round.isAddedToWorld()
                    && round.isRemoved(), "Unexpected projectile for " + gun + ": " + type);
            var trail = ((BulletHitAccess) round).sweetCharm$trail();
            var buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                new TracerPacket(player.position(), round.position(), 0, trail).encode(buffer);
                var decoded = TracerPacket.decode(buffer);
                test.assertTrue(trail != ParticleTypes.SMOKE && decoded.trail().getType() == trail.getType()
                        && buffer.readableBytes() == 0, "Lost converted trail for " + expected);
            } finally {
                buffer.release();
            }
        }
    }

    @GameTest(template = "range", batch = "spurs")
    public static void spursHitscanRecoilAndMountCancel(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SPURS.get(), ENDER_HALO.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 2)));
        player.setXRot(0);
        player.setYRot(0);
        player.yRotO = 0;
        player.setYHeadRot(0);
        player.yHeadRotO = 0; // looking +Z

        var zombie = test.spawn(EntityType.ZOMBIE, 5, 2, 7);
        zombie.setNoAi(true);
        float hpBefore = zombie.getHealth();

        // Standing shot: hitscan hits immediately, no bullet lingers, and recoil pushes player backward (-Z).
        player.setDeltaMovement(Vec3.ZERO);
        var spawned = fire(test, player);
        test.assertTrue(zombie.getHealth() < hpBefore, "Spurs hitscan failed to damage target immediately");
        test.assertTrue(spawned.stream().allMatch(Entity::isRemoved), "Spurs hitscan bullet should not linger in world");
        test.assertTrue(player.getDeltaMovement().z < -0.1, "Spurs failed to apply backward recoil when on foot");

        // Higher paper damage gun (shotgun) produces stronger recoil than iron gun.
        double ironRecoil = Spurs.recoilMagnitude((lykrast.gunswithoutroses.item.GunItem) GWRItems.ironGun.get(),
                new ItemStack(GWRItems.ironGun.get()), new ItemStack(GWRItems.ironBullet.get()));
        double shotgunRecoil = Spurs.recoilMagnitude((lykrast.gunswithoutroses.item.GunItem) GWRItems.diamondShotgun.get(),
                new ItemStack(GWRItems.diamondShotgun.get()), new ItemStack(GWRItems.ironBullet.get()));
        test.assertTrue(shotgunRecoil > ironRecoil, "Shotgun paper damage recoil should exceed iron gun recoil");

        // Riding a mount cancels recoil on shooter.
        var horse = test.spawn(EntityType.HORSE, 5, 2, 2);
        horse.setNoAi(true);
        player.startRiding(horse, true);
        player.setDeltaMovement(Vec3.ZERO);
        fire(test, player);
        test.assertTrue(player.getDeltaMovement().lengthSqr() < 1e-6, "Riding should cancel Spurs recoil");
        player.stopRiding();
        horse.discard();

        // With Lead Sinker + Spurs: range cap is preserved (target beyond sinkerRange is untouched).
        double oldRange = CombatConfig.sinkerRange.get();
        try {
            CombatConfig.sinkerRange.set(3);
            CuriosApi.getCuriosInventory(player).ifPresent(inv ->
                    inv.setEquippedCurio("gear", 2, new ItemStack(LEAD_SINKER.get())));
            float hpMid = zombie.getHealth();
            fire(test, player);
            test.assertTrue(zombie.getHealth() == hpMid, "Spurs + Lead Sinker should respect Lead Sinker range cap");
        } finally {
            CombatConfig.sinkerRange.set(oldRange);
        }
        zombie.discard();
        test.succeed();
    }

    @GameTest(template = "range", batch = "coin")
    public static void gildedHaloSweepsIncomingArrows(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var enemy = shooter(test, GWRItems.ironGun.get());
        double oldRange = CombatConfig.captureRange.get();
        var round = fire(test, player).get(0);
        try {
            CombatConfig.captureRange.set(12); // Clear GameTest cavern deepslate ceiling at y=-35.
            round.setDeltaMovement(0, 15, 0);
            round.tick();
        } finally {
            CombatConfig.captureRange.set(oldRange);
        }
        var inventory = CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new);
        inventory.setEquippedCurio("gear", 1, new ItemStack(GILDED_COIN.get()));
        round.tick();
        Vec3 center = player.getBoundingBox().getCenter();
        Vec3 radial = round.position().subtract(center).normalize();
        Vec3 start = center.add(radial.scale(4)).add(0, .7, 0);
        Vec3 travel = radial.scale(-4);
        var friendly = movingArrow(test, player, start, travel);
        test.assertTrue(!friendly.isRemoved(), "Ring destroyed its owner's arrow");
        friendly.discard();
        var gap = movingArrow(test, enemy, center.subtract(radial.scale(4)), travel.reverse());
        test.assertTrue(!gap.isRemoved(), "A single round shielded an empty slot");
        gap.discard();
        var pearl = new ThrownEnderpearl(test.getLevel(), enemy);
        pearl.setPos(start);
        pearl.setDeltaMovement(travel);
        test.getLevel().addFreshEntity(pearl);
        test.getLevel().tickNonPassenger(pearl);
        test.assertTrue(!pearl.isRemoved(), "Ring intercepted a protected projectile");
        pearl.discard();
        var fast = movingArrow(test, enemy, start, travel);
        test.assertTrue(fast.isRemoved() && round.isRemoved(),
                "Fast head-height arrow interception must destroy both projectiles");
        var unprotected = movingArrow(test, enemy, start, travel);
        test.assertTrue(!unprotected.isRemoved(), "Spent ring still blocked arrows");
        unprotected.discard();
        test.succeed();
    }

    private static Arrow movingArrow(GameTestHelper test, FakePlayer shooter, Vec3 start, Vec3 velocity) {
        var arrow = new Arrow(test.getLevel(), shooter);
        arrow.setPos(start);
        arrow.setDeltaMovement(velocity);
        test.getLevel().addFreshEntity(arrow);
        test.getLevel().tickNonPassenger(arrow);
        return arrow;
    }

    @GameTest(template = "range", batch = "coin")
    public static void gildedHaloInterceptsBeforeDamage(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get(), GILDED_COIN.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        var enemy = shooter(test, GWRItems.ironGun.get());
        var round = fire(test, player).get(0);
        double oldRange = CombatConfig.captureRange.get();
        try {
            CombatConfig.captureRange.set(12); // Clear GameTest cavern deepslate ceiling at y=-35.
            round.setDeltaMovement(0, 15, 0);
            round.tick();
        } finally {
            CombatConfig.captureRange.set(oldRange);
        }
        var victim = test.spawn(EntityType.COW, 5, 2, 5);
        victim.setPos(player.position());
        Vec3 center = player.getBoundingBox().getCenter();
        Vec3 radial = round.position().subtract(center).normalize();
        Vec3 start = center.add(radial.scale(4));
        var arrow = movingArrow(test, enemy, start, radial.scale(-5));
        test.assertTrue(arrow.isRemoved() && round.isRemoved() && victim.getHealth() == victim.getMaxHealth(),
                "Incoming arrow interception must consume both projectiles before dealing damage");
        movingArrow(test, enemy, start, radial.scale(-5));
        test.assertTrue(victim.getHealth() < victim.getMaxHealth(), "Control arrow never hit the victim");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void gildedCoinInterceptsAndRespectsWhitelist(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), GILDED_COIN.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 2)));
        player.setXRot(0);
        player.setYRot(0);
        player.yRotO = 0;
        player.setYHeadRot(0);
        player.yHeadRotO = 0;

        var skeleton = test.spawn(EntityType.SKELETON, 5, 2, 8);
        skeleton.setNoAi(true);

        var bullet = fire(test, player).get(0);
        test.assertTrue(GildedCoin.radiusBonus(bullet) > 0.05, "Gilded Coin failed to apply hitbox bonus");

        // The arrow disappears without impact. Our bullet spends its impact at the interception.
        var arrow = new Arrow(test.getLevel(), skeleton);
        arrow.setPos(bullet.position().add(0, 0, 1.0));
        test.getLevel().addFreshEntity(arrow);

        // Place a whitelisted ender pearl right beside it -> must NOT be destroyed!
        var pearl = new ThrownEnderpearl(test.getLevel(), skeleton);
        pearl.setPos(bullet.position().add(0, 0, 1.5));
        test.getLevel().addFreshEntity(pearl);

        int destroyed = GildedCoin.interceptSegment(bullet, bullet.position(), bullet.position().add(0, 0, 3.0));
        test.assertTrue(destroyed == 1, "Expected exactly 1 non-whitelisted projectile destroyed, got " + destroyed);
        test.assertTrue(arrow.isRemoved(), "Enemy arrow was not destroyed by Gilded Coin");
        test.assertTrue(!pearl.isRemoved(), "Whitelisted ender pearl must not be destroyed by Gilded Coin");
        test.assertTrue(bullet.isRemoved(), "Gilded Coin interception must consume the intercepting bullet itself");

        pearl.discard();
        skeleton.discard();
        test.succeed();
    }

    @GameTest(template = "range", batch = "looper")
    public static void looperPedalRecordsAndReplaysSpecialEffects(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), LOOPER_PEDAL.get(), DUNLOP_PICK.get());
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 2)));
        player.setXRot(0);
        player.setYRot(0);
        player.yRotO = 0;
        player.setYHeadRot(0);
        player.yHeadRotO = 0;

        double oldRec = CombatConfig.looperRecordSeconds.get();
        double oldCd = CombatConfig.looperCooldownSeconds.get();
        try {
            CombatConfig.looperRecordSeconds.set(1);
            CombatConfig.looperCooldownSeconds.set(5);

            // A normal shot starts the take. Chords retain a separate event at the same offset.
            var normal = fire(test, player);
            test.assertTrue(Looper.state(player).phase() == LooperTimer.Phase.RECORDING
                    && Looper.recordedCount(player) == 1, "Looper failed to record a plain volley");
            normal.forEach(Entity::discard);

            // Triggering a Power Chord DOES record into Looper.
            var target = test.spawn(EntityType.ZOMBIE, 5, 2, 6);
            target.setBaby(false);
            target.setNoAi(true);
            Vec3 targetHome = target.position();
            Solo.unleashPowerChord(test.getLevel(), player, target.getBoundingBox().getCenter(), 1.0, 0, false);
            test.assertTrue(Looper.state(player).phase() == LooperTimer.Phase.RECORDING
                    && Looper.recordedCount(player) == 2, "Looper failed to record Power Chord special effect");

            // Keep the NoAi zombie on the crosshair instead of letting knockback push it off the test platform.
            target.setDeltaMovement(Vec3.ZERO);
            target.setPos(targetHome.x, targetHome.y, targetHome.z);
            float hpBeforeReplay = target.getHealth();
            // After 1s (20 ticks), replay triggers the recorded Power Chord at crosshair without spawning bullets.
            test.runAfterDelay(21, () -> {
                try {
                    Looper.update(player);
                    var spawnedBullets = test.getLevel().getEntitiesOfClass(BulletEntity.class,
                            player.getBoundingBox().inflate(12),
                            b -> b.getOwner() == player);
                    test.assertTrue(spawnedBullets.isEmpty(), "Looper must NOT spawn extra flying bullets");
                    test.assertTrue(target.getHealth() < hpBeforeReplay,
                            "Replayed Power Chord did not hit target along crosshair (hp="
                                    + target.getHealth() + "/" + hpBeforeReplay
                                    + " targetPos=" + target.position() + " eye=" + player.getEyePosition()
                                    + " aim=" + Looper.replayTarget(player)
                                    + " phase=" + Looper.state(player).phase() + ")");
                    test.assertTrue(Looper.state(player).phase() == LooperTimer.Phase.COOLDOWN,
                            "Looper should enter COOLDOWN after replay finishes");
                    target.discard();
                    Solo.clear(player);
                    test.succeed();
                } finally {
                    CombatConfig.looperRecordSeconds.set(oldRec);
                    CombatConfig.looperCooldownSeconds.set(oldCd);
                }
            });
        } catch (Throwable t) {
            CombatConfig.looperRecordSeconds.set(oldRec);
            CombatConfig.looperCooldownSeconds.set(oldCd);
            throw t;
        }
    }
}
