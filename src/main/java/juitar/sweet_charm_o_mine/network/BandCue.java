package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.BandClient;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import java.util.function.Supplier;

public record BandCue(int owner, Kind kind, Vec3 from, Vec3 to, int value, boolean echo, int root) {
    public enum Kind { CHORD, FIELD, READY, DASH, NOTE, RIFF, RECOVER, SNAP, RESOLVE, HARMONIC,
        BEND, ACCENT, SKULL, WARD, RUSH, SHOT, DOWNSTROKE, UPSTROKE }

    public static void send(ServerPlayer player, Kind kind, Vec3 from, Vec3 to, int value, boolean echo) {
        if (player instanceof FakePlayer) return;
        var packet = new BandCue(player.getId(), kind, from, to, value, echo,
                juitar.sweet_charm_o_mine.combat.Performance.root(player));
        var channel = SweetCharmNetwork.CHANNEL;
        if (kind == Kind.SHOT || kind == Kind.READY || kind == Kind.ACCENT || kind == Kind.RECOVER
                || kind == Kind.RIFF || kind == Kind.SNAP || kind == Kind.RESOLVE) {
            channel.send(PacketDistributor.PLAYER.with(() -> player), packet);
        } else {
            channel.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), packet);
        }
    }
    public static void local(ServerPlayer player, Kind kind, int value) {
        send(player, kind, player.position(), player.position(), value, false);
    }
    public void encode(FriendlyByteBuf b) {
        b.writeVarInt(owner); b.writeEnum(kind);
        b.writeDouble(from.x).writeDouble(from.y).writeDouble(from.z);
        b.writeDouble(to.x).writeDouble(to.y).writeDouble(to.z);
        b.writeVarInt(value); b.writeBoolean(echo); b.writeByte(root);
    }
    public static BandCue decode(FriendlyByteBuf b) {
        return new BandCue(b.readVarInt(), b.readEnum(Kind.class),
                new Vec3(b.readDouble(), b.readDouble(), b.readDouble()),
                new Vec3(b.readDouble(), b.readDouble(), b.readDouble()), b.readVarInt(), b.readBoolean(), b.readByte());
    }
    public void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BandClient.receive(this));
        context.get().setPacketHandled(true);
    }
}
