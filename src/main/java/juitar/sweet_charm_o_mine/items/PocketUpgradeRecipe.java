package juitar.sweet_charm_o_mine.items;

import com.google.gson.JsonObject;
import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Retain the shaped recipe book and network format while carrying pocket contents through crafting. */
public final class PocketUpgradeRecipe extends ShapedRecipe {
    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(ForgeRegistries.RECIPE_SERIALIZERS, SweetCharm.MODID);
    private static final RegistryObject<Serializer> UPGRADE = SERIALIZERS.register("pocket_upgrade", Serializer::new);

    private PocketUpgradeRecipe(ShapedRecipe shape) {
        super(shape.getId(), shape.getGroup(), shape.category(), shape.getWidth(), shape.getHeight(),
                shape.getIngredients(), shape.getResultItem(RegistryAccess.EMPTY), shape.showNotification());
    }

    @Override
    public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        ItemStack result = super.assemble(grid, registries);
        for (int slot = 0; slot < grid.getContainerSize(); slot++) {
            ItemStack source = grid.getItem(slot);
            if (source.getItem() instanceof PocketItem && source.hasTag()) {
                result.setTag(source.getTag().copy());
                result.removeTagKey("ResolvedAmmo");
                break;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return UPGRADE.get();
    }

    private static final class Serializer implements RecipeSerializer<PocketUpgradeRecipe> {
        @Override
        public PocketUpgradeRecipe fromJson(ResourceLocation id, JsonObject json) {
            return new PocketUpgradeRecipe(SHAPED_RECIPE.fromJson(id, json));
        }

        @Override
        public PocketUpgradeRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buffer) {
            return new PocketUpgradeRecipe(SHAPED_RECIPE.fromNetwork(id, buffer));
        }

        @Override
        public void toNetwork(FriendlyByteBuf buffer, PocketUpgradeRecipe recipe) {
            SHAPED_RECIPE.toNetwork(buffer, recipe);
        }
    }
}
