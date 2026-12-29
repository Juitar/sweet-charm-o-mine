package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.combat.Performance;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Only rising edges, never an asserted hit, damage, equipment state or client timestamp. */
public record BandInput(Action action, int forward, int left) {
    public enum Action { PRESS, BEND, DASH, OFF_PRESS }

    public void encode(FriendlyByteBuf out) {
        out.writeEnum(action);
        out.writeByte(forward);
        out.writeByte(left);
    }
    public static BandInput decode(FriendlyByteBuf in) {
        return new BandInput(in.readEnum(Action.class), Integer.signum(in.readByte()), Integer.signum(in.readByte()));
    }
    public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        if (ctx.getSender() != null) Performance.input(ctx.getSender(), this);
        ctx.setPacketHandled(true);
    }
}
