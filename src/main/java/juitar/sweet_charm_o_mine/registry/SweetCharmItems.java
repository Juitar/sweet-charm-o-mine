package juitar.sweet_charm_o_mine.registry;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.items.CurioItem;
import juitar.sweet_charm_o_mine.items.wearable.CombatItem;
import juitar.sweet_charm_o_mine.items.PocketItem;
import juitar.sweet_charm_o_mine.items.PocketType;
import juitar.sweet_charm_o_mine.items.wearable.AmmoChainItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;


@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public class SweetCharmItems {
    public static final DeferredRegister<Item> REG = DeferredRegister.create(ForgeRegistries.ITEMS, SweetCharm.MODID);
    private static final List<RegistryObject<? extends Item>> orderedItemsCreative = new ArrayList<>();

    // 子弹口袋
    public static final RegistryObject<PocketItem> COPPER_POCKET = initItem(() -> new PocketItem(PocketType.COPPER), "copper_pocket");
    public static final RegistryObject<PocketItem> IRON_POCKET = initItem(() -> new PocketItem(PocketType.IRON), "iron_pocket");
    public static final RegistryObject<PocketItem> GOLD_POCKET = initItem(() -> new PocketItem(PocketType.GOLD), "gold_pocket");
    public static final RegistryObject<PocketItem> DIAMOND_POCKET = initItem(() -> new PocketItem(PocketType.DIAMOND), "diamond_pocket");
    public static final RegistryObject<PocketItem> NETHERITE_POCKET = initItem(() -> new PocketItem(PocketType.NETHERITE), "netherite_pocket");
    // 饰品
    public static final RegistryObject<CurioItem> SNIPER_SCOPE = initItem(() -> new CombatItem(defP().stacksTo(1)), "sniper_scope");
    public static final RegistryObject<CurioItem> DUNLOP_PICK = initItem(() -> new CombatItem(defP().stacksTo(1)), "dunlop_pick");
    public static final RegistryObject<CurioItem> GUNPOWDER_BAG = initItem(() -> new CombatItem(defP().stacksTo(1)), "gunpowder_bag");
    public static final RegistryObject<CurioItem> SHELL = initItem(() -> new CombatItem(defP().stacksTo(1)), "shotgun_shells");
    public static final RegistryObject<CurioItem> MAGAZINE = initItem(() -> new CombatItem(defP().stacksTo(1)), "magazine");
    public static final RegistryObject<CurioItem> TABACCO_PIPE = initItem(() -> new CombatItem(defP().stacksTo(1)), "tobacco_pipe");
    public static final RegistryObject<CurioItem> BULLET_SHELL_CHARM = initItem(() -> new CombatItem(defP().stacksTo(1)), "bullet_shell_charm");
    public static final RegistryObject<CurioItem> AMMO_BELT = initItem(() -> new AmmoChainItem(defP().stacksTo(1)), "ammo_belt");
    public static final RegistryObject<CurioItem> SLIME_CHARM = initItem(() -> new CombatItem(defP().stacksTo(1)), "slime_charm");
    public static final RegistryObject<CurioItem> ENDER_HALO = initItem(() -> new CombatItem(defP().stacksTo(1)), "ender_halo");
    public static final RegistryObject<CurioItem> GHOST_POCKET_WATCH = initItem(() -> new CombatItem(defP().stacksTo(1)), "ghost_pocket_watch");
    public static final RegistryObject<CurioItem> LEAD_SINKER = initItem(() -> new CombatItem(defP().stacksTo(1)), "lead_sinker");
    public static final RegistryObject<CurioItem> COWBOY_HAT = initItem(() -> new CombatItem(defP().stacksTo(1)), "cowboy_hat");
    public static final RegistryObject<CurioItem> COLORFUL_COCKTAIL = initItem(() -> new CombatItem(defP().stacksTo(1)), "colorful_cocktail");
    public static final RegistryObject<CurioItem> PORTABLE_HIGH_VOLTAGE = initItem(() -> new CombatItem(defP().stacksTo(1)), "portable_high_voltage");
    public static final RegistryObject<CurioItem> SPURS = initItem(() -> new CombatItem(defP().stacksTo(1)), "spurs");
    public static final RegistryObject<CurioItem> GILDED_COIN = initItem(() -> new CombatItem(defP().stacksTo(1)), "gilded_coin");
    public static final RegistryObject<CurioItem> GROOVE = initItem(() -> new CombatItem(defP().stacksTo(1)), "groove");
    public static final RegistryObject<CurioItem> RESONANCE_TUNING_FORK = initItem(() -> new CombatItem(defP().stacksTo(1)), "resonance_tuning_fork");
    public static final RegistryObject<CurioItem> LOOPER_PEDAL = initItem(() -> new CombatItem(defP().stacksTo(1)), "looper_pedal");
    public static final RegistryObject<CurioItem> HELLS_BELL = initItem(() -> new CombatItem(defP().stacksTo(1)), "hells_bell");

    @SubscribeEvent
    public static void remapLegacyItems(MissingMappingsEvent event) {
        for (var mapping : event.getMappings(Registries.ITEM, SweetCharm.MODID)) {
            if ("satellite".equals(mapping.getKey().getPath())) mapping.remap(ENDER_HALO.get());
            if ("gunslingers_pocket_watch".equals(mapping.getKey().getPath())) mapping.remap(GHOST_POCKET_WATCH.get());
        }
    }
    
    public static Item.Properties defP() {
        return new Item.Properties();
    }
    public static void makeCreativeTab(RegisterEvent event) {
        event.register(Registries.CREATIVE_MODE_TAB, helper -> {
            helper.register(ResourceKey.create(Registries.CREATIVE_MODE_TAB, SweetCharm.resource("sweet_charm_o_mine")),
                    CreativeModeTab.builder()
                            .title(Component.translatable("itemGroup.sweet_charm_o_mine"))
                            .icon(() -> new ItemStack(COPPER_POCKET.get()))
                            .displayItems((parameters, output) -> orderedItemsCreative.forEach(i -> output.accept(i.get())))
                            .build());
        });
    }
    
    public static <I extends Item> RegistryObject<I> initItem(Supplier<I> item, String name) {
        RegistryObject<I> rego = REG.register(name, item);
        orderedItemsCreative.add(rego);
        return rego;
    }
}
