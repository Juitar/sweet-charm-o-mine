package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.PipeSmoke;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Only the server knows which pursuers actually lost the wearer. */
public record PipeSmokePacket(int owner, int ticks, boolean resonant, int[] targets) {
    public static final int MAX_TARGETS = 64;

    void encode(FriendlyByteBuf out) {
        out.writeVarInt(owner).writeVarInt(ticks).writeBoolean(resonant);
        out.writeVarIntArray(targets);
    }

    static PipeSmokePacket decode(FriendlyByteBuf in) {
        return new PipeSmokePacket(in.readVarInt(), in.readVarInt(), in.readBoolean(), in.readVarIntArray(MAX_TARGETS));
    }

    void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> PipeSmoke.receive(this));
        context.get().setPacketHandled(true);
    }
}
