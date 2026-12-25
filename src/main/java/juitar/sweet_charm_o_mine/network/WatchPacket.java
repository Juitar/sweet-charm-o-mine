package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.WatchEffects;
import juitar.sweet_charm_o_mine.combat.WatchTimer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record WatchPacket(int owner, WatchTimer timer, Vec3 anchor, boolean offhand, boolean fired) {
    public void encode(FriendlyByteBuf out) {
        out.writeVarInt(owner);
        out.writeEnum(timer.phase());
        out.writeLong(timer.start());
        out.writeVarInt(timer.ticks());
        out.writeDouble(anchor.x);
        out.writeDouble(anchor.y);
        out.writeDouble(anchor.z);
        out.writeBoolean(offhand);
        out.writeBoolean(fired);
    }

    public static WatchPacket decode(FriendlyByteBuf in) {
        return new WatchPacket(in.readVarInt(),
                new WatchTimer(in.readEnum(WatchTimer.Phase.class), in.readLong(), in.readVarInt()),
                new Vec3(in.readDouble(), in.readDouble(), in.readDouble()), in.readBoolean(), in.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        WatchEffects.receive(this);
        context.get().setPacketHandled(true);
    }
}
