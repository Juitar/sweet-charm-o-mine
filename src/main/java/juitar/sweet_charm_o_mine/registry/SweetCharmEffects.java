package juitar.sweet_charm_o_mine.registry;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class SweetCharmEffects {
    public static final DeferredRegister<MobEffect> REG =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, SweetCharm.MODID);

    public static final RegistryObject<MobEffect> TOBACCO_HAZE =
            REG.register("tobacco_haze", () -> new MobEffect(MobEffectCategory.BENEFICIAL, 0xC8965A) {});

    private SweetCharmEffects() {}
}
