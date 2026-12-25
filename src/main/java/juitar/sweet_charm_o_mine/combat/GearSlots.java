package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class GearSlots {
    private static final UUID ID = UUID.fromString("6c1f1462-9314-435a-a249-038615fc35c7");

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) apply(player);
    }

    @SubscribeEvent
    public static void update(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer player
                && player.tickCount % 10 == 0) apply(player);
    }

    public static void apply(ServerPlayer player) {
        // Change only our own contribution. Curios handles resizing, displaced stacks and client sync.
        CuriosApi.getCuriosInventory(player).ifPresent(inventory -> inventory.getStacksHandler("gear").ifPresent(slots -> {
            double delta = CombatConfig.gearSlots.count() - CombatConfig.gearSlots.initial;
            AttributeModifier current = slots.getModifiers().get(ID);
            if (current == null ? delta == 0 : current.getAmount() == delta) return;
            if (current != null) slots.removeModifier(ID);
            // Keep expanded slots through deserialization, before the first login/tick callback.
            if (delta != 0) slots.addPermanentModifier(new AttributeModifier(ID, "Sweet Charm gear slots",
                    delta, AttributeModifier.Operation.ADDITION));
            slots.update();
        }));
    }
}
