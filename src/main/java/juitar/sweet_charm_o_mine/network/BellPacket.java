package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.BellRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Only sent to the attacker. A remaining time of zero confirms a successful toll. */
public record BellPacket(int target, long due, int duration, int remaining, float damage) {
    void encode(FriendlyByteBuf out) {
        out.writeVarInt(target).writeVarLong(due).writeVarInt(duration).writeVarInt(remaining).writeFloat(damage);
    }

    static BellPacket decode(FriendlyByteBuf in) {
        return new BellPacket(in.readVarInt(), in.readVarLong(), in.readVarInt(), in.readVarInt(), in.readFloat());
    }

    void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BellRenderer.receive(this));
        context.get().setPacketHandled(true);
    }
}
