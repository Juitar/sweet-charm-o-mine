package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.LooperEffects;
import juitar.sweet_charm_o_mine.combat.LooperTimer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record LooperPacket(LooperTimer timer, int recordedCount, boolean cue) {
    public void encode(FriendlyByteBuf out) {
        out.writeEnum(timer.phase());
        out.writeLong(timer.start());
        out.writeVarInt(timer.ticks());
        out.writeVarInt(recordedCount);
        out.writeBoolean(cue);
    }

    public static LooperPacket decode(FriendlyByteBuf in) {
        return new LooperPacket(
                new LooperTimer(in.readEnum(LooperTimer.Phase.class), in.readLong(), in.readVarInt()),
                in.readVarInt(),
                in.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> LooperEffects.receive(this));
        context.get().setPacketHandled(true);
    }
}
