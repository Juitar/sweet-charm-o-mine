package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.items.AmmoResolver;
import juitar.sweet_charm_o_mine.items.BulletManager;
import juitar.sweet_charm_o_mine.items.PocketContainer;
import juitar.sweet_charm_o_mine.items.PocketItem;
import juitar.sweet_charm_o_mine.items.PocketUpgrades;
import juitar.sweet_charm_o_mine.items.SpecialAmmo;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.registry.GWRDamage;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class PocketTests {
    private static ItemStack equip(Player player, Item type) {
        var stack = new ItemStack(type);
        CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new).setEquippedCurio("bulletpocket", 0, stack);
        return stack;
    }

    @GameTest(template = "range")
    public static void dependenciesPresent(GameTestHelper test) {
        String profile = System.getProperty("scom.compat", "");
        if (!profile.isEmpty()) {
            var mods = ModList.get();
            boolean expansion = !profile.equals("minimum");
            test.assertTrue(mods.isLoaded("gwrexpansions") == expansion
                    && (!expansion || mods.isLoaded("cataclysm"))
                    && mods.isLoaded("bosses_of_mass_destruction") == profile.endsWith("Bomd"),
                    "Missing or unexpected optional dependency for " + profile);
        }
        test.succeed();
    }

    @GameTest(template = "range")
    public static void pocketFollowsSlotOrder(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        var bag = equip(player, COPPER_POCKET.get());
        boolean expansion = ModList.get().isLoaded("gwrexpansions");
        var first = new ItemStack(expansion ? ForgeRegistries.ITEMS.getValue(
                ResourceLocation.tryParse("gwrexpansions:diamond_bullet")) : GWRItems.ironBullet.get(), 4);
        var second = new ItemStack(expansion ? ForgeRegistries.ITEMS.getValue(
                ResourceLocation.tryParse("gwrexpansions:cursium_bullet")) : GWRItems.blazeBullet.get(), 2);
        BulletManager.addBullets(player, first);
        AmmoResolver.resolveAmmoPreview(player.getMainHandItem(), player);
        BulletManager.addBullets(player, second);
        var menu = new PocketContainer(1, player.getInventory(), bag);
        player.containerMenu = menu;
        menu.clicked(1, 0, ClickType.PICKUP, player);
        menu.clicked(0, 0, ClickType.PICKUP, player);
        menu.clicked(1, 0, ClickType.PICKUP, player);
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;

        var shot = CombatTests.fire(test, player).get(0);
        test.assertTrue(shot.getItem().is(second.getItem()) && PocketItem.getAmmoCount(bag, second) == 1
                && PocketItem.getAmmoCount(bag, first) == 4, "Shot ignored the new front pocket slot");
        shot.discard();
        test.assertTrue(BulletManager.cycleSelectedAmmo(player, 1).is(first.getItem()),
                "Cycling did not advance from the default round");
        CombatTests.fire(test, player);
        test.assertTrue(PocketItem.getAmmoCount(bag, first) == 3 && PocketItem.getAmmoCount(bag, second) == 1,
                "Manual ammo choice did not override slot order");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void pocketDefaultDoesNotPinAmmo(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        var bag = equip(player, COPPER_POCKET.get());
        var iron = new ItemStack(GWRItems.ironBullet.get());
        var blaze = new ItemStack(GWRItems.blazeBullet.get());
        var menu = new PocketContainer(1, player.getInventory(), bag);
        menu.getSlot(1).set(iron.copy());
        menu.getSlot(2).set(blaze.copy());
        menu.getSlot(3).set(iron.copyWithCount(4));
        menu.removed(player);
        bag.getOrCreateTag().put("SelectedAmmo", blaze.save(new CompoundTag()));

        CombatTests.fire(test, player);
        test.assertTrue(PocketItem.getAmmoCount(bag, iron) == 4 && PocketItem.getAmmoCount(bag, blaze) == 1,
                "Legacy selection overrode the first non-empty slot");
        CombatTests.fire(test, player);
        test.assertTrue(PocketItem.getAmmoCount(bag, iron) == 4 && PocketItem.getAmmoCount(bag, blaze) == 0,
                "Automatic choice skipped the next slot for a later stack of the same type");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void stalePocketDuringFire(GameTestHelper test) {
        var gun = GWRItems.diamondGatling.get();
        var player = CombatTests.shooter(test, gun);
        var bag = equip(player, DIAMOND_POCKET.get());
        var ammo = new ItemStack(GWRItems.ironBullet.get(), 12);
        BulletManager.addBullets(player, ammo);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        var stack = player.getMainHandItem();
        gun.use(test.getLevel(), player, InteractionHand.MAIN_HAND);
        var menu = new PocketContainer(1, player.getInventory(), bag);
        player.containerMenu = menu;
        // A gatling shot can conserve ammo. Stop at the first actual debit.
        for (int i = 0; i < 80 && PocketItem.getAmmoCount(bag, ammo) == 12; i++) {
            gun.onUseTick(test.getLevel(), player, stack, stack.getUseDuration() - i);
        }
        player.stopUsingItem();
        test.assertTrue(PocketItem.getAmmoCount(bag, ammo) == 11, "Gatling did not spend one round");
        test.assertTrue(menu.quickMoveStack(player, 0).isEmpty() && menu.getSlot(0).getItem().getCount() == 11,
                "A stale click withdrew the original twelve rounds");
        menu.quickMoveStack(player, 0);
        test.assertTrue(player.getInventory().countItem(ammo.getItem()) == 11 && PocketItem.getAmmoCount(bag, ammo) == 0,
                "Resynced inventory failed conservation");
        BulletManager.addBullets(player, ammo.copyWithCount(5));
        menu.clicked(0, 0, ClickType.PICKUP, player);
        test.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(0).getItem().getCount() == 5,
                "Stale click overwrote an outside deposit");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void detachedPocket(GameTestHelper test) {
        var player = CombatTests.shooter(test, DIAMOND_POCKET.get());
        var bag = player.getMainHandItem();
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        var menu = new PocketContainer(1, player.getInventory(), bag);
        player.containerMenu = menu;
        var ammo = new ItemStack(GWRItems.ironBullet.get(), 12);
        menu.getSlot(0).set(ammo.copy());
        menu.clicked(menu.pocketSize() + 27, 0, ClickType.PICKUP, player);
        test.assertTrue(player.getMainHandItem() == bag && menu.stillValid(player), "Moved the open pocket");
        player.setItemInHand(InteractionHand.MAIN_HAND, bag.copy());
        menu.clicked(0, 0, ClickType.PICKUP, player);
        test.assertTrue(!menu.stillValid(player) && menu.getCarried().isEmpty()
                && menu.quickMoveStack(player, 0).isEmpty() && !player.getInventory().contains(ammo)
                && PocketItem.getAmmoCount(player.getMainHandItem(), ammo) == 12, "Detached pocket paid twice");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void onlyProtectWithdrawnRounds(GameTestHelper test) {
        for (int mode = 0; mode < 3; mode++) {
            var player = CombatTests.shooter(test, GWRItems.ironGun.get());
            var bag = equip(player, GOLD_POCKET.get());
            var ammo = new ItemStack(GWRItems.ironBullet.get(), 7);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            BulletManager.addBullets(player, ammo);
            var menu = new PocketContainer(1, player.getInventory(), bag);
            player.containerMenu = menu;
            player.getInventory().setItem(11, ammo.copyWithCount(16));
            menu.clicked(0, 0, mode == 0 ? ClickType.QUICK_MOVE : ClickType.PICKUP, player);
            if (mode == 1) menu.clicked(menu.pocketSize() + 2, 0, ClickType.PICKUP, player);
            menu.removed(player);
            player.containerMenu = player.inventoryMenu;
            PocketUpgrades.collect(player);
            test.assertTrue(PocketItem.getAmmoCount(bag, ammo) == 16 && player.getInventory().countItem(ammo.getItem()) == 7,
                    "Merged pickup and manual withdrawal were not separated");
        }
        test.assertTrue(!COPPER_POCKET.get().isFireResistant() && !DIAMOND_POCKET.get().isFireResistant()
                && NETHERITE_POCKET.get().isFireResistant(), "Fire resistance ignored pocket tier");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void upgradeKeepsAmmo(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        var source = equip(player, COPPER_POCKET.get());
        var ammo = new ItemStack(GWRItems.blazeBullet.get(), 17);
        BulletManager.addBullets(player, ammo);
        PocketItem.setSelectedAmmoTemplate(source, ammo);
        var level = test.getLevel();
        var recipes = level.getRecipeManager();
        var expected = new Item[]{IRON_POCKET.get(), GOLD_POCKET.get(), DIAMOND_POCKET.get()};
        var ingredients = new Item[]{Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND};
        for (int i = 0; i < expected.length; i++) {
            var grid = new TransientCraftingContainer(player.inventoryMenu, 3, 3);
            for (int j = 0; j < 9; j++) grid.setItem(j, j == 4 ? source : new ItemStack(ingredients[i]));
            var next = recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow()
                    .assemble(grid, level.registryAccess());
            test.assertTrue(next.is(expected[i]) && next.getTag() != source.getTag()
                    && PocketItem.getAmmoCount(next, ammo) == 17, "Upgrade lost or shared ammo data");
            source = next;
        }
        var smithing = new SimpleContainer(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                source, new ItemStack(Items.NETHERITE_INGOT));
        var result = recipes.getRecipeFor(RecipeType.SMITHING, smithing, level).orElseThrow()
                .assemble(smithing, level.registryAccess());
        test.assertTrue(result.is(NETHERITE_POCKET.get()) && PocketItem.getAmmoCount(result, ammo) == 17
                && PocketItem.getSelectedAmmoTemplate(result).is(ammo.getItem()), "Smithing lost ammo or selection");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void autoCollect(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        var inventory = player.getInventory();
        var iron = new ItemStack(GWRItems.ironBullet.get(), 15);
        iron.getOrCreateTag().putInt("variant", 7);
        inventory.setItem(12, iron.copy());
        inventory.setItem(3, new ItemStack(GWRItems.blazeBullet.get(), 6));
        inventory.setItem(4, new ItemStack(Items.DIRT));
        equip(player, IRON_POCKET.get());
        PocketUpgrades.collect(player);
        test.assertTrue(inventory.getItem(12).getCount() == 15, "Iron pocket collected ammo");
        var pocket = equip(player, GOLD_POCKET.get());
        PocketUpgrades.collect(player);
        test.assertTrue(inventory.getItem(12).isEmpty() && inventory.getItem(3).isEmpty()
                && inventory.getItem(4).is(Items.DIRT) && player.getOffhandItem().getCount() == 48,
                "Wrong inventory slots collected");
        test.assertTrue(PocketItem.getAmmoCount(pocket, iron) == 15 && PocketItem.getDistinctAmmoEntries(pocket).size() == 2,
                "Lost ammo or item tags");
        var menu = new PocketContainer(1, inventory, pocket);
        player.containerMenu = menu;
        menu.quickMoveStack(player, 0);
        PocketUpgrades.collect(player);
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        PocketUpgrades.collect(player);
        test.assertTrue(PocketItem.getDistinctAmmoEntries(pocket).size() == 1, "Reabsorbed manual withdrawal");
        var next = new PocketContainer(2, inventory, pocket);
        test.assertTrue(next.getSlot(1).hasItem() && next.getSlot(0).getItem().isEmpty(), "Withdrawal moved other slots");
        next.removed(player);
        inventory.setItem(15, new ItemStack(GWRItems.ironBullet.get(), 5));
        PocketUpgrades.collect(player);
        var updated = new PocketContainer(3, inventory, pocket);
        test.assertTrue(updated.getSlot(1).getItem().is(GWRItems.ironBullet.get())
                && updated.getSlot(0).getItem().is(GWRItems.ironBullet.get())
                && PocketItem.getAmmoCount(pocket, iron) == 15, "Auto-collection rearranged or merged different ammo");
        updated.removed(player);
        test.succeed();
    }

    @GameTest(template = "range")
    public static void partialCollect(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        var pocket = equip(player, DIAMOND_POCKET.get());
        var ammo = new ItemStack(GWRItems.ironBullet.get());
        int max = ammo.getMaxStackSize();
        int slots = DIAMOND_POCKET.get().getSlotCount();
        for (int i = 0; i < slots; i++) BulletManager.addBullets(player, ammo.copyWithCount(i == slots - 1 ? max - 3 : max));
        player.getInventory().setItem(10, ammo.copyWithCount(11));
        PocketUpgrades.collect(player);
        PocketUpgrades.collect(player);
        test.assertTrue(PocketItem.getAmmoCount(pocket, ammo) == slots * max
                && player.getInventory().getItem(10).getCount() == 8, "Full pocket lost or duplicated ammo");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void netheritePocketDoesNotDropAmmo(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        equip(player, NETHERITE_POCKET.get());
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(GWRItems.blazeBullet.get(), 8));
        var bullet = CombatTests.fire(test, player).get(0);
        var monster = test.spawn(EntityType.ZOMBIE, 5, 2, 6);
        monster.hurt(GWRDamage.gunDamage(test.getLevel().registryAccess(), bullet, player), 100);
        test.assertTrue(!monster.isAlive(), "Test shot did not kill the monster");
        test.assertTrue(test.getLevel().getEntitiesOfClass(ItemEntity.class, monster.getBoundingBox().inflate(2),
                drop -> PocketUpgrades.canStore(drop.getItem())).isEmpty(), "Netherite pocket added ammunition to loot");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void gwreSpecialAmmo(GameTestHelper test) {
        if (!ModList.get().isLoaded("gwrexpansions") || !ModList.get().isLoaded("bosses_of_mass_destruction")) {
            test.succeed();
            return;
        }
        var skull = new ItemStack(ForgeRegistries.ITEMS.getValue(SpecialAmmo.SKULL));
        var core = new ItemStack(ForgeRegistries.ITEMS.getValue(SpecialAmmo.CORE));
        var launcher = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:obsidian_launcher"));
        var crusher = ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse("gwrexpansions:skullcrusher_pulverizer"));
        var player = CombatTests.shooter(test, launcher);
        var pocket = equip(player, NETHERITE_POCKET.get());
        player.getInventory().setItem(9, skull.copyWithCount(3).setHoverName(Component.literal("Named skull")));
        player.getInventory().setItem(10, core.copyWithCount(2));
        PocketUpgrades.collect(player);
        test.assertTrue(BulletManager.getBulletCount(player, core) == 2 && SpecialAmmo.pocketSkulls(player) == 3
                && PocketItem.getDistinctAmmoEntries(pocket).isEmpty(), "Special ammo missing or entered ordinary selector");
        test.assertTrue(launcher.use(test.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction()
                && BulletManager.getBulletCount(player, core) == 1, "Launcher failed to spend one core");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(crusher));
        test.assertTrue(crusher.use(test.getLevel(), player, InteractionHand.MAIN_HAND).getResult().consumesAction(),
                "Skullcrusher failed to start");
        var gun = player.getMainHandItem();
        // Skullcrusher can conserve ammo during sustained fire. Wait for the first paid shot.
        player.getRandom().setSeed(42);
        for (int used = 1; used <= 100 && SpecialAmmo.pocketSkulls(player) == 3; used++) {
            crusher.onUseTick(test.getLevel(), player, gun, gun.getUseDuration() - used);
        }
        test.assertTrue(SpecialAmmo.pocketSkulls(player) == 2, "Skullcrusher did not spend a skull");
        var fragment = test.getLevel().getEntitiesOfClass(BulletEntity.class, player.getBoundingBox().inflate(3),
                bullet -> bullet.getOwner() == player).get(0);
        var monster = test.spawn(EntityType.ZOMBIE, 5, 2, 6);
        monster.hurt(GWRDamage.gunDamage(test.getLevel().registryAccess(), fragment, player), 100);
        test.assertTrue(!monster.isAlive() && test.getLevel().getEntitiesOfClass(ItemEntity.class,
                monster.getBoundingBox().inflate(2), drop -> drop.getItem().is(skull.getItem())).isEmpty(),
                "Bone fragment kill should not refund skulls");
        test.succeed();
    }

    @GameTest(template = "range")
    public static void skullcrusherPowerShot(GameTestHelper test) throws ReflectiveOperationException {
        if (!ModList.get().isLoaded("bosses_of_mass_destruction") || !ModList.get().isLoaded("gwrexpansions")) {
            test.succeed();
            return;
        }
        Class<?> skill;
        try {
            skill = Class.forName("juitar.gwrexpansions.item.BOMD.SkullcrusherPowerShot");
        } catch (ClassNotFoundException absent) {
            test.assertTrue(!System.getProperty("scom.compat", "").equals("devBomd"), "Missing developer Power Shot");
            test.succeed();
            return;
        }
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        equip(player, NETHERITE_POCKET.get());
        var skull = new ItemStack(ForgeRegistries.ITEMS.getValue(SpecialAmmo.SKULL));
        player.getInventory().setItem(9, skull.copyWithCount(2).setHoverName(Component.literal("Named skull")));
        PocketUpgrades.collect(player);
        var count = skill.getDeclaredMethod("countSkulls", Player.class);
        var consume = skill.getDeclaredMethod("consumeSkulls", Player.class, int.class);
        consume.setAccessible(true);
        player.setItemInHand(InteractionHand.OFF_HAND, skull.copy());
        test.assertTrue((int) count.invoke(null, player) == 3 && !(boolean) consume.invoke(null, player, 4)
                && (int) count.invoke(null, player) == 3 && (boolean) consume.invoke(null, player, 3)
                && (int) count.invoke(null, player) == 0, "Mixed skull payment was not atomic");
        test.succeed();
    }
}
