package juitar.sweet_charm_o_mine;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import juitar.sweet_charm_o_mine.network.CombatSettingsPacket;
import lykrast.gunswithoutroses.entity.PiercingBulletEntity;
import net.minecraft.network.FriendlyByteBuf;
import juitar.sweet_charm_o_mine.combat.CombatMath;
import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.combat.GearSlots;
import juitar.sweet_charm_o_mine.combat.Orbit;
import juitar.sweet_charm_o_mine.combat.Powder;
import juitar.sweet_charm_o_mine.combat.Solo;
import juitar.sweet_charm_o_mine.combat.SoloThreats;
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
    private static FakePlayer shooter(GameTestHelper test, Item gun, Item... gear) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "scom-test"));
        player.setPos(test.absoluteVec(new Vec3(5.5, 1, 2)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(gun));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(GWRItems.ironBullet.get(), 48));
        var inventory = CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new);
        for (int i = 0; i < gear.length; i++) inventory.setEquippedCurio("gear", i, new ItemStack(gear[i]));
        return player;
    }

    private static List<BulletEntity> fire(GameTestHelper test, FakePlayer player) {
        ItemStack stack = player.getMainHandItem();
        test.assertTrue(((GunAccess) stack.getItem()).sweetCharm$fire(stack, player), "Failed to fire");
        return test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(2),
                shot -> shot.getOwner() == player);
    }

    @GameTest(template = "range")
    public static void pelletDamageAndHeadshots(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SHELL.get(), SNIPER_SCOPE.get());
        var bullets = fire(test, player);
        test.assertTrue(bullets.size() == 2, "Expected two bullets, got " + bullets.size());
        for (var bullet : bullets) {
            test.assertTrue(Math.abs(bullet.getDamage() - 3.6) < 1e-5, "Wrong pellet multiplier");
            test.assertTrue(bullet.getHeadshotMultiplier() == 1.5, "Ordinary gun missing headshots");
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
        test.assertTrue(Math.abs(ShotEffects.saveRate(GWRItems.ironGun.get(), player.getMainHandItem(), player) - .2) < 1e-5,
                "Wrong default independent roll");
        test.assertTrue(CombatMath.saving(0, 0, 1, .85) == .85, "Cap bypassed");
        int saves = 0;
        player.getRandom().setSeed(42);
        for (int i = 0; i < 32; i++) {
            int ammo = player.getOffhandItem().getCount();
            var volley = fire(test, player);
            boolean saved = player.getOffhandItem().getCount() == ammo;
            test.assertTrue(volley.size() == (saved ? 3 : 2), "Bonus must be exactly one independent projectile");
            if (saved) saves++;
            volley.forEach(BulletEntity::discard);
        }
        test.assertTrue(saves > 0 && saves < 32, "Seed did not exercise both outcomes");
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
        test.assertTrue(Math.abs(a.getHealth() - 4) < 1e-4 && Math.abs(b.getHealth() - 2.2) < 1e-4,
                "Expected 6 then 7.8 damage, health was " + a.getHealth() + ", " + b.getHealth());
        test.assertTrue(c.getHealth() == c.getMaxHealth() && bullet.isRemoved(), "Wall did not stop the bullet");
        test.succeed();
    }

    private static void graze(GameTestHelper test, FakePlayer player) {
        double base = CombatConfig.soloGrazeBase.get(), max = CombatConfig.soloGrazeMax.get();
        var enemy = test.spawn(EntityType.SKELETON, 2, 1, 3);
        enemy.setNoAi(true);
        var bullet = new BulletEntity(test.getLevel(), enemy);
        bullet.setDamage(8);
        Vec3 center = player.getBoundingBox().getCenter();
        try {
            CombatConfig.soloGrazeBase.set(100);
            CombatConfig.soloGrazeMax.set(100);
            SoloThreats.pass(player, bullet, enemy, center.add(-3, 0, 0), center.add(3, 0, 0));
            test.assertTrue(!Solo.ready(player), "A direct hit counted as a graze");
            SoloThreats.pass(player, bullet, enemy, center.add(-3, 0, 1), center.add(-.5, 0, 1));
            test.assertTrue(!Solo.ready(player), "An incoming shot triggered before it passed");
            SoloThreats.pass(player, bullet, enemy, center.add(-.5, 0, 1), center.add(3, 0, 1));
            test.assertTrue(Solo.ready(player), "A clean near miss failed to arm Solo");
        } finally {
            CombatConfig.soloGrazeBase.set(base);
            CombatConfig.soloGrazeMax.set(max);
            enemy.discard();
        }
    }

    @GameTest(template = "range")
    public static void soloDamageInterrupts(GameTestHelper test) {
        var player = shooter(test, GWRItems.diamondSniper.get(), DUNLOP_PICK.get());
        var source = player.damageSources().generic();
        graze(test, player);
        Solo.damaged(new LivingDamageEvent(player, source, 0));
        test.assertTrue(Solo.ready(player), "A fully blocked attack cleared Solo");
        Solo.damaged(new LivingDamageEvent(player, source, 1));
        test.assertTrue(!Solo.ready(player), "Damage did not clear a banked Solo");
        var firing = shooter(test, GWRItems.diamondSniper.get(), DUNLOP_PICK.get());
        graze(test, firing);
        fire(test, firing).forEach(Entity::discard);
        test.assertTrue(!Solo.ready(firing), "A shot did not spend Solo");
        Solo.damaged(new LivingDamageEvent(firing, source, 1));
        test.runAfterDelay(2, () -> {
            Solo.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, firing));
            test.assertTrue(firing.getOffhandItem().getCount() == 47, "Interrupted Solo kept firing");
            test.succeed();
        });
    }

    @GameTest(template = "range")
    public static void soloUsesRealAmmo(GameTestHelper test) {
        var player = shooter(test, GWRItems.diamondSniper.get(), DUNLOP_PICK.get());
        var main = player.getMainHandItem();
        double oldBudget = CombatConfig.soloBudget.get();
        try {
            graze(test, player);
            CombatConfig.soloBudget.set(48);
            fire(test, player).forEach(Entity::discard);
        } finally {
            CombatConfig.soloBudget.set(oldBudget);
        }
        for (int i = 1; i <= 4; i++) {
            int step = i;
            test.runAfterDelay(i, () -> {
                Solo.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
                if (step == 4) {
                    test.assertTrue(player.getOffhandItem().getCount() == 45, "Solo must fire exactly two additional shots");
                    test.assertTrue(main.getDamageValue() == 3, "Solo must consume durability");
                    test.succeed();
                }
            });
        }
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
        test.assertTrue(shot.getPierce() == 5, "Native piercing count was replaced");
        var a = test.spawn(EntityType.COW, 5, 1, 4);
        var b = test.spawn(EntityType.COW, 5, 1, 6);
        shot.setPos(test.absoluteVec(new Vec3(5.5, 2.1, 2)));
        shot.setDeltaMovement(0, 0, 6);
        shot.tick();
        test.assertTrue(Math.abs(a.getHealth() - 4) < 1e-4 && Math.abs(b.getHealth() - 2.2) < 1e-4,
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
        test.assertTrue(player.getOffhandItem().getCount() == 38, "Expected ten rounds in 48 ticks");
        test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(2),
                shot -> shot.getOwner() == player).forEach(Entity::discard);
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
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            CombatConfig.pelletDamage.set(72.5);
            new CombatSettingsPacket(CombatConfig.snapshot()).encode(buffer);
            var values = CombatSettingsPacket.decode(buffer).values();
            test.assertTrue(java.util.Arrays.equals(values, CombatConfig.snapshot()), "Config packet changed values");
            CombatConfig.pelletDamage.set(multiplier);
            CombatConfig.setRemote(values);
            CombatConfig.pelletDamage.set(12);
            test.assertTrue(CombatConfig.pelletDamage.get() == 72.5, "Remote values must be read-only");
        } finally {
            CombatConfig.setRemote(null);
            CombatConfig.pelletDamage.set(multiplier);
            buffer.release();
        }
        test.assertTrue(CombatConfig.pelletDamage.get() == multiplier, "Server values leaked into local config");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void soloAndChargeMath(GameTestHelper test) {
        test.assertTrue(CombatConfig.ALL.size() == 47, "Unexpected config layout");
        test.assertTrue(CombatMath.soloChance(.1, 12, 1.5, 16, .01, .12)
                > CombatMath.soloChance(1, 4, 1.5, 16, .01, .12), "Danger did not improve Solo chance");
        test.assertTrue(CombatMath.soloShots(2, 40, 12, 0) == 12, "Missing Solo cap");
        test.assertTrue(CombatMath.soloShots(16, 40, 12, .4) == 3, "Missing stochastic remainder");
        test.assertTrue(CombatMath.soloShots(16, 40, 12, .7) == 2, "Remainder always rounded up");
        test.assertTrue(CombatMath.chargeLevel(1, 2, 4) == 1 && CombatMath.chargeLevel(42, 2, 4) == 4,
                "Invalid powder charge");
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
    public static void slimeGroundHops(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        var bullet = fire(test, player).get(0);
        double damage = bullet.getDamage();
        double lift = bullet.getDeltaMovement().length() * .24;
        test.assertTrue(bullet.getPersistentData().getInt("scomBounces") == 8, "Expected eight hops");
        for (int z = 2; z <= 10; z++) test.setBlock(new BlockPos(5, 1, z), Blocks.STONE);
        bullet.setPos(test.absoluteVec(new Vec3(5.5, 2.2, 2.2)));
        bullet.setDeltaMovement(0, 0, .2);
        bullet.tick();
        test.assertTrue(bullet.getDeltaMovement().y < 0, "A level shot never began to fall");
        int hops = 0;
        for (int tick = 0; tick < 50 && !bullet.isRemoved(); tick++) {
            bullet.tick();
            int left = bullet.getPersistentData().getInt("scomBounces");
            if (left == 8 - hops) continue;
            hops++;
            test.assertTrue(left == 8 - hops && Math.abs(bullet.getDeltaMovement().y - lift) < 1e-5,
                    "Hop height compounded or the impact was processed twice");
            test.assertTrue(bullet.getDamage() == damage && Math.abs(bullet.getDeltaMovement().z - .2) < 1e-5,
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

    @GameTest(template = "range")
    public static void slimeWallAndCeiling(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), SLIME_CHARM.get());
        var bullet = fire(test, player).get(0);
        double damage = bullet.getDamage();
        double lift = bullet.getDeltaMovement().length() * .24;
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
        for (int i = 1; i <= delay * 6; i++) {
            player.tickCount++;
            CowboyHat.tick(tick);
            test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == Math.min(5, i / delay),
                    "Wrong reserve accumulation or cap");
            test.assertTrue(!player.getCooldowns().isOnCooldown(gun), "Earning reserves blocked firing");
        }
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        gun.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == 5, "Dry fire spent a reserve");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(GWRItems.ironBullet.get(), 48));
        for (int i = 1; i <= 6; i++) {
            gun.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
            test.assertTrue(player.getCooldowns().isOnCooldown(gun) == (i == 6), "Incorrect cooldown on shot " + i);
            test.assertTrue(CowboyHat.count(player, InteractionHand.MAIN_HAND) == Math.max(0, 5 - i),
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
        for (int i = 0; i < 5 * delay; i++) {
            player.tickCount++;
            CowboyHat.tick(tick);
        }
        for (int used = 0; used <= 5 + delay; used++) {
            player.tickCount++;
            gun.onUseTick(test.getLevel(), player, stack, gun.getUseDuration(stack) - used);
            CowboyHat.tick(tick);
            int expected = used < 6 ? used + 1 : used == 5 + delay ? 7 : 6;
            test.assertTrue(player.getOffhandItem().getCount() == 48 - expected, "Gatling cadence at " + used);
        }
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
            test.assertTrue(((Orbit) rounds.get(0)).sweetCharm$slot() == 0
                    && !rounds.get(0).getPersistentData().contains("scomFlightLeft"), "Round did not enter orbit");
            test.assertTrue(Math.abs(rounds.get(0).getDamage() - 3.6 * 1.3) < 1e-5, "Orbit changed sinker damage");
            test.assertTrue(rounds.get(1).isRemoved(), "A full ring let the excess round fly on");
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
            var packet = new WatchPacket(3, timer, new Vec3(5, 3, 5), false, true);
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
        double old = CombatConfig.watchCooldownSeconds.get();
        try {
            CombatConfig.watchCooldownSeconds.set(0);
            int ammo = player.getOffhandItem().getCount();
            var shots = fire(test, player);
            test.assertTrue(shots.size() == 2 && player.getOffhandItem().getCount() == ammo - 1,
                    "The first volley should use one round and produce exactly one echo");
            var ghost = shots.stream().filter(b -> b.getPersistentData().contains("scomGhostScale")).findFirst().orElseThrow();
            var original = shots.get(0) == ghost ? shots.get(1) : shots.get(0);
            test.assertTrue(Math.abs(ghost.getDamage() - original.getDamage() * CombatConfig.watchDamage.fraction()) < .001
                    && ghost.getPersistentData().getInt("scomBounces") == CombatConfig.maxHops.count(),
                    "Incorrect ghost damage or lost gummy effect");
            shots.forEach(Entity::discard);
        } finally {
            CombatConfig.watchCooldownSeconds.set(old);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void enderHaloContact(GameTestHelper test) {
        var player = shooter(test, GWRItems.ironGun.get(), ENDER_HALO.get(), BULLET_SHELL_CHARM.get());
        // range.nbt places its stone floor one block above the structure block.
        player.setPos(test.absoluteVec(new Vec3(5.5, 2, 5.5)));
        double old = CombatConfig.captureRange.get();
        var bullet = fire(test, player).get(0);
        try {
            CombatConfig.captureRange.set(3);
            bullet.setDeltaMovement(0, 0, 5);
            test.setBlock(new BlockPos(5, 3, 9), Blocks.STONE);
            bullet.tick();
        } finally {
            CombatConfig.captureRange.set(old);
        }
        test.assertTrue(((Orbit) bullet).sweetCharm$slot() == 0 && !bullet.isRemoved(), "Wall beyond range preempted capture");
        test.assertTrue(!bullet.getPersistentData().contains("scomBounces"), "Capture gave a normal round bounces");
        test.assertTrue(Math.abs(bullet.position().distanceTo(player.getBoundingBox().getCenter()) - 2) < .01, "Bad radius");
        var cow = test.spawn(EntityType.COW, 5, 1, 5);
        cow.setPos(bullet.getX(), player.getY(), bullet.getZ());
        for (int i = 0; i < 110; i++) bullet.tick();
        test.assertTrue(!bullet.isRemoved() && cow.getHealth() == cow.getMaxHealth(), "Shield expired or hit a passive mob");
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
        try {
            CombatConfig.maxHops.set(3);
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
        for (var bullet : bullets) {
            bullet.setDeltaMovement(0, 15, 0);
            bullet.tick();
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
        try {
            CombatConfig.orbitCapacity.set(1);
            for (var bullet : bullets) {
                bullet.getPersistentData().putInt("scomBounces", 0);
                bullet.setDeltaMovement(0, 15, 0);
                bullet.tick();
            }
            test.assertTrue(((Orbit) bullets.get(0)).sweetCharm$slot() == 0
                    && ((Orbit) bullets.get(1)).sweetCharm$slot() == -1, "Capacity must not reset per pellet");
            test.assertTrue(bullets.get(1).getY() > player.getY() + 12, "Excess round should continue");
            test.assertTrue(bullets.get(1).getPersistentData().getInt("scomBounces") == 0,
                    "A full ring must not refresh uncaptured rounds");
            CuriosApi.getCuriosInventory(player).ifPresent(inv -> inv.setEquippedCurio("gear", 0, ItemStack.EMPTY));
            bullets.get(0).tick();
            test.assertTrue(bullets.get(0).isRemoved(), "Unequip left an orbiting round");
            bullets.get(1).discard();
        } finally {
            CombatConfig.orbitCapacity.set(old);
        }
        test.succeed();
    }
}
