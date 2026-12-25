package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class SniperZoomManager {
    @SubscribeEvent
    public static void update(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean zoom = player != null && player.isAlive() && !player.isSpectator() && player.isCrouching()
                && mc.options.getCameraType().isFirstPerson() && !player.isScoping()
                && ClientData.getCurrentZoomMode() != ClientData.ZoomMode.OFF
                && player.getMainHandItem().getItem() instanceof GunItem
                && SweetCharmItems.SNIPER_SCOPE.get().isEquippedBy(player);
        if (player != null && zoom != ClientData.isCurrentlyZooming()) {
            player.playSound(zoom ? SoundEvents.SPYGLASS_USE : SoundEvents.SPYGLASS_STOP_USING, 1, 1);
        }
        ClientData.setCurrentlyZooming(zoom);
    }
}
