package juitar.sweet_charm_o_mine;

import juitar.sweet_charm_o_mine.items.*;
import lykrast.gunswithoutroses.registry.GWRItems;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.List;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@GameTestHolder(SweetCharm.MODID)
@PrefixGameTestTemplate(false)
public class AmmoCraftingTests {
    private static PocketContainer open(FakePlayer player, Item item) {
        var pocket = new ItemStack(item);
        CuriosApi.getCuriosInventory(player).orElseThrow(IllegalStateException::new).setEquippedCurio("bulletpocket", 0, pocket);
        var menu = new PocketContainer(1, player.getInventory(), pocket);
        player.containerMenu = menu;
        return menu;
    }

    private static AmmoCrafting.Formula find(GameTestHelper test, Item ammo) {
        return AmmoCrafting.recipes(test.getLevel()).stream().filter(f -> f.output().is(ammo)).findFirst()
                .orElseThrow(() -> new AssertionError("Missing pocket recipe for " + ammo));
    }

    @GameTest(template = "range", batch = "pocket_crafting")
    public static void ingredientPriorityAndStaleCraft(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        var menu = open(player, DIAMOND_POCKET.get());
        var iron = find(test, GWRItems.ironBullet.get());
        var inv = player.getInventory();
        inv.setItem(9, new ItemStack(Items.IRON_INGOT, 3).setHoverName(net.minecraft.network.chat.Component.literal("Trophy")));
        inv.setItem(10, new ItemStack(Items.IRON_INGOT, 3));
        inv.setItem(11, new ItemStack(Items.GUNPOWDER, 2));
        juitar.sweet_charm_o_mine.items.BulletManager.addBullets(player, iron.output().copyWithCount(1));
        test.assertTrue(menu.craftAmmo(player, iron.id(), true) == 0 && inv.getItem(11).getCount() == 2,
                "Stale craft spent ingredients");
        test.assertTrue(menu.craftAmmo(player, iron.id(), false) == 32 && inv.getItem(10).isEmpty()
                && inv.getItem(9).getCount() == 3, "Ordinary ingredients were not preferred");
        test.assertTrue(menu.craftAmmo(player, iron.id(), true) == 32 && inv.getItem(9).isEmpty()
                && PocketItem.getAmmoCount(menu.getPocketStack(), iron.output()) == 65, "Changed vanilla material eligibility");
        test.succeed();
    }

    @GameTest(template = "range", batch = "pocket_crafting")
    public static void makeAndConvert(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        var menu = open(player, DIAMOND_POCKET.get());
        var iron = find(test, GWRItems.ironBullet.get());
        var blaze = find(test, GWRItems.blazeBullet.get());
        player.getInventory().setItem(11, new ItemStack(Items.IRON_INGOT, 3));
        player.getInventory().setItem(12, new ItemStack(Items.GUNPOWDER));
        player.getInventory().setItem(13, new ItemStack(Items.BLAZE_POWDER, 8));
        test.assertTrue(menu.craftAmmo(player, iron.id(), false) == 32, "3 ingots + 1 powder must yield 32");
        test.assertTrue(player.getInventory().getItem(11).isEmpty() && player.getInventory().getItem(12).isEmpty(),
                "Did not deduct both materials");
        test.assertTrue(menu.craftAmmo(player, iron.id(), false) == 0, "Repeated request created free bullets");
        test.assertTrue(menu.craftAmmo(player, blaze.id(), true) == 40 && player.getInventory().getItem(13).getCount() == 3,
                "Bulk conversion should spend 30 pocket rounds and 5 blaze powder");
        test.assertTrue(PocketItem.getAmmoCount(menu.getPocketStack(), iron.output()) == 2
                && PocketItem.getAmmoCount(menu.getPocketStack(), blaze.output()) == 40
                && player.getOffhandItem().getCount() == 48, "Wrong output or offhand consumed");
        var original = player.level().getRecipeManager().byKey(iron.id()).orElseThrow();
        test.assertTrue(original.getIngredients().size() == 5, "Modified the workbench recipe");
        test.succeed();
    }

    @GameTest(template = "range", batch = "pocket_crafting")
    public static void tierAndCapacity(GameTestHelper test) {
        var player = CombatTests.shooter(test, GWRItems.ironGun.get());
        var iron = find(test, GWRItems.ironBullet.get());
        var inv = player.getInventory();
        inv.setItem(10, new ItemStack(Items.IRON_INGOT, 9));
        inv.setItem(11, new ItemStack(Items.GUNPOWDER, 3));
        var gold = open(player, GOLD_POCKET.get());
        test.assertTrue(gold.craftAmmo(player, iron.id(), true) == 0, "Gold tier accepted a crafting request");
        var menu = open(player, NETHERITE_POCKET.get());
        for (int i = 1; i < menu.pocketSize(); i++) menu.getSlot(i).set(iron.output().copyWithCount(64));
        menu.getSlot(0).set(iron.output().copyWithCount(31));
        test.assertTrue(menu.craftAmmo(player, iron.id(), true) == 32 && menu.getSlot(0).getItem().getCount() == 63,
                "Did not respect whole batches and remaining capacity");
        test.assertTrue(menu.craftAmmo(player, iron.id(), false) == 0 && inv.getItem(10).getCount() == 6
                && inv.getItem(11).getCount() == 2, "Consumed materials on a full pocket");
        menu.getSlot(0).set(ItemStack.EMPTY);
        test.assertTrue(menu.craftAmmo(player, SweetCharm.resource("iron_pocket"), false) == 0, "Accepted a non-ammo recipe");
        open(player, DIAMOND_POCKET.get());
        test.assertTrue(menu.craftAmmo(player, iron.id(), false) == 0, "Stale menu accepted request");
        test.succeed();
    }

    @GameTest(template = "range", batch = "pocket_crafting")
    public static void dynamicRecipe(GameTestHelper test) {
        var output = new ItemStack(GWRItems.ironBullet.get(), 2);
        var iron = Ingredient.of(Items.IRON_INGOT);
        var any = Ingredient.of(Items.IRON_INGOT, Items.COPPER_INGOT);
        var example = new ShapelessRecipe(SweetCharm.resource("test_only"), "", CraftingBookCategory.MISC,
                output, NonNullList.of(Ingredient.EMPTY, any, iron));
        var formula = AmmoCrafting.derive(example, test.getLevel().registryAccess());
        test.assertTrue(formula != null && formula.output().getCount() == 8, "Singleton batch conversion missing");
        var supplies = List.of(ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT, 3), new ItemStack(Items.COPPER_INGOT, 3));
        var plan = AmmoCrafting.plan(formula, supplies, 1, true);
        test.assertTrue(plan.batches() == 1 && plan.slots().get(0).getCount() == 8
                && plan.slots().get(1).isEmpty() && plan.slots().get(2).isEmpty(), "Overlapping ingredient assignment failed");
        test.assertTrue(AmmoCrafting.plan(formula, supplies.subList(0, 2), 1, true).batches() == 0,
                "Counted the same ingots for both ingredients");
        if (ModList.get().isLoaded("gwrexpansions") && ModList.get().isLoaded("bosses_of_mass_destruction")) {
            test.assertTrue(find(test, ForgeRegistries.ITEMS.getValue(SpecialAmmo.CORE)).output().getCount() == 8
                    && find(test, ForgeRegistries.ITEMS.getValue(SpecialAmmo.SKULL)).output().getCount() == 16,
                    "Missing shaped special ammunition recipes");
        }
        test.succeed();
    }
}
