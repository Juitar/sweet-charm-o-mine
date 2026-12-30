package juitar.sweet_charm_o_mine.items;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** A pocket-only view of the current crafting recipes. Never mutates the recipe manager. */
public final class AmmoCrafting {
    private AmmoCrafting() {}

    public record Material(Ingredient ingredient, int original, int needed) {}
    public record Formula(ResourceLocation id, ItemStack output, List<Material> materials, ShapelessRecipe cost) {}
    public record Plan(int batches, boolean full, List<ItemStack> slots) {}

    public static List<Formula> recipes(Level level) {
        List<Formula> result = new ArrayList<>();
        for (var recipe : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            var formula = derive(recipe, level.registryAccess());
            if (formula != null) result.add(formula);
        }
        return result;
    }

    public static Formula derive(Recipe<?> recipe, RegistryAccess registries) {
        // Special recipes may depend on placement, tool damage, NBT or a custom assemble callback.
        if (recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class) return null;
        ItemStack result = recipe.getResultItem(registries);
        if (!PocketUpgrades.canStore(result) || recipe.isIncomplete() || recipe.isSpecial()) return null;
        List<Ingredient> types = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        int main = 0;
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            if (!ingredient.isSimple() || ingredient.test(result) || ingredient.getItems().length == 0) return null;
            for (var candidate : ingredient.getItems()) {
                if (candidate.isEmpty() || candidate.hasCraftingRemainingItem() || candidate.getItem() instanceof PocketItem) return null;
            }
            int index = 0;
            while (index < types.size() && !types.get(index).getStackingIds().equals(ingredient.getStackingIds())) index++;
            if (index == types.size()) {
                types.add(ingredient);
                counts.add(0);
            }
            counts.set(index, counts.get(index) + 1);
            if (counts.get(index) > counts.get(main)) main = index;
        }
        if (types.isEmpty()) return null;
        // Never round a unique catalyst down to zero. Use a three-for-four batch for singletons.
        boolean bundle = counts.get(main) == 1;
        ItemStack output = result.copyWithCount(result.getCount() * (bundle ? 4 : 1));
        List<Material> materials = new ArrayList<>();
        NonNullList<Ingredient> costs = NonNullList.create();
        for (int i = 0; i < types.size(); i++) {
            int original = counts.get(i);
            int needed = bundle ? 3 : original;
            if (!bundle && i == main) needed -= Math.max(1, Math.round(original / 4F));
            materials.add(new Material(types.get(i), bundle ? 4 : original, needed));
            for (int n = 0; n < needed; n++) costs.add(types.get(i));
        }
        var cost = new ShapelessRecipe(recipe.getId(), "", CraftingBookCategory.MISC, output, costs);
        return new Formula(recipe.getId(), output, List.copyOf(materials), cost);
    }

    // Keep vanilla ingredient eligibility, but spend ordinary materials first.
    private static boolean special(ItemStack stack) {
        return stack.hasCustomHoverName() || stack.isEnchanted() || stack.isDamaged();
    }

    /** Use the game's ingredient matcher for overlapping tags. Only complete batches reach the live slots. */
    public static Plan plan(Formula formula, List<ItemStack> source, int pocketSize, boolean bulk) {
        // Share untouched stacks for previews; replace, never shrink, a stack from the live menu.
        List<ItemStack> slots = new ArrayList<>(source);
        var stock = new StackedContents();
        for (ItemStack stack : source) {
            if (!stack.isEmpty() && !(stack.getItem() instanceof PocketItem)) stock.accountStack(stack);
        }
        int[] used = new int[slots.size()];
        var assignment = new IntArrayList();
        var output = formula.output();
        int batches = 0;
        do {
            assignment.clear();
            if (!stock.canCraft(formula.cost(), assignment)) break;
            Arrays.fill(used, 0);
            for (int k = 0; k < assignment.size(); k++) {
                int item = assignment.getInt(k);
                int best = -1;
                // Empty small pocket stacks first so converted rounds can fit in a full pocket.
                for (int i = 0; i < slots.size(); i++) {
                    ItemStack stack = slots.get(i);
                    if (stack.getCount() <= used[i] || StackedContents.getStackingIndex(stack) != item) continue;
                    if (best < 0 || (special(slots.get(best)) && !special(stack))
                            || (special(slots.get(best)) == special(stack) && i < pocketSize
                            && stack.getCount() - used[i] < slots.get(best).getCount() - used[best])) best = i;
                }
                if (best < 0) return new Plan(batches, false, slots);
                used[best]++;
            }
            int free = 0;
            for (int i = 0; i < pocketSize; i++) {
                var stack = slots.get(i);
                if (stack.getCount() == used[i]) free += output.getMaxStackSize();
                else if (ItemStack.isSameItemSameTags(stack, output)) free += output.getMaxStackSize() - stack.getCount();
            }
            if (free < output.getCount()) return new Plan(batches, true, slots);
            for (int i = 0; i < used.length; i++) {
                if (used[i] == 0) continue;
                ItemStack stack = slots.get(i);
                int key = StackedContents.getStackingIndex(stack);
                stock.contents.put(key, stock.contents.get(key) - used[i]);
                slots.set(i, stack.getCount() == used[i] ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - used[i]));
            }
            int left = output.getCount();
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (int i = 0; i < pocketSize && left > 0; i++) {
                    ItemStack stack = slots.get(i);
                    if (pass == 0 ? !ItemStack.isSameItemSameTags(stack, output) : !stack.isEmpty()) continue;
                    int amount = Math.min(left, output.getMaxStackSize() - stack.getCount());
                    slots.set(i, output.copyWithCount(stack.getCount() + amount));
                    left -= amount;
                }
            }
            batches++;
        } while (bulk);
        return new Plan(batches, false, slots);
    }
}
