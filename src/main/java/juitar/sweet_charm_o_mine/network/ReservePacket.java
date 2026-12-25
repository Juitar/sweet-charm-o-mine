package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.ReserveHud;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record ReservePacket(int slot, int item, int count, boolean skipped) {
    public void encode(FriendlyByteBuf out) {
        out.writeByte(slot);
        out.writeVarInt(item);
        out.writeVarInt(count);
        out.writeBoolean(skipped);
    }

    public static ReservePacket decode(FriendlyByteBuf in) {
        return new ReservePacket(in.readByte(), in.readVarInt(), in.readVarInt(), in.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        ReserveHud.receive(this);
        context.get().setPacketHandled(true);
    }
}
