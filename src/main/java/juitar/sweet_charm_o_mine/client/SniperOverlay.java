package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class SniperOverlay {
    private static float scale = 0.5F;

    @SubscribeEvent
    public static void hideHands(RenderHandEvent event) {
        if (ClientData.isCurrentlyZooming()) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onRenderGuiOverlay(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.SPYGLASS.id())) return;
        Minecraft mc = Minecraft.getInstance();
        if (!ClientData.isCurrentlyZooming() || mc.player == null || mc.player.isScoping()
                || !mc.options.getCameraType().isFirstPerson()) {
            scale = 0.5F;
            return;
        }
        scale = Mth.lerp(Math.min(1F, 0.5F * mc.getDeltaFrameTime()), scale, 1.125F);
        mc.gui.renderSpyglassOverlay(event.getGuiGraphics(), scale);
    }
}
