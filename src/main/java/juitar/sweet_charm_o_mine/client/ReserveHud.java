package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.CowboyHat;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.ReservePacket;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.COWBOY_HAT;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class ReserveHud {
    public static void receive(ReservePacket packet) {
        var player = Minecraft.getInstance().player;
        if (player != null) CowboyHat.receive(player, packet);
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        var player = mc.player;
        if (player == null || !player.isAlive() || player.isSpectator() || mc.options.hideGui
                || !ClientConfig.getConfigData().reserveHud || !COWBOY_HAT.get().isEquippedBy(player)) return;
        var g = event.getGuiGraphics();
        int cap = CombatConfig.reserveCapacity.count();
        int y = g.guiHeight() / 2 + 14;
        for (var hand : InteractionHand.values()) {
            if (!(player.getItemInHand(hand).getItem() instanceof GunItem)) continue;
            int ready = CowboyHat.count(player, hand);
            int x = g.guiWidth() / 2 - (cap * 4 - 1) / 2;
            for (int i = 0; i < cap; i++, x += 4) {
                g.fill(x, y, x + 3, y + 4, 0xAA231611);
                g.fill(x + 1, y, x + 2, y + 3, i < ready ? 0xFFFFD26E : 0xA68B8176);
                if (i < ready) g.fill(x, y + 3, x + 3, y + 4, 0xFFCD8232);
            }
            y += 6;
        }
    }
}
