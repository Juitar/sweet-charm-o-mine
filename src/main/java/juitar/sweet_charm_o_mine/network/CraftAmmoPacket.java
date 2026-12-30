package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.items.PocketContainer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record CraftAmmoPacket(int menuId, ResourceLocation recipe, boolean bulk) {
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(menuId);
        buffer.writeResourceLocation(recipe);
        buffer.writeBoolean(bulk);
    }

    public static CraftAmmoPacket decode(FriendlyByteBuf buffer) {
        return new CraftAmmoPacket(buffer.readVarInt(), buffer.readResourceLocation(), buffer.readBoolean());
    }

    public static void handle(CraftAmmoPacket packet, Supplier<NetworkEvent.Context> context) {
        var player = context.get().getSender();
        if (player != null && player.containerMenu instanceof PocketContainer menu && menu.containerId == packet.menuId) {
            menu.craftAmmo(player, packet.recipe, packet.bulk);
        }
        context.get().setPacketHandled(true);
    }
}
