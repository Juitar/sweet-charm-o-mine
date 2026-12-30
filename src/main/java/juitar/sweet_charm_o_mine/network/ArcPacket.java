package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.HighVoltageRenderer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public record ArcPacket(int ownerId, List<Link> links, List<Shock> shocks) {
    public record Link(int entityA, int entityB, Vec3 posA, Vec3 posB) {}
    public record Shock(int targetId, Vec3 pos) {}

    public void encode(FriendlyByteBuf out) {
        out.writeVarInt(ownerId);
        out.writeVarInt(links.size());
        for (Link link : links) {
            out.writeVarInt(link.entityA);
            out.writeVarInt(link.entityB);
            out.writeDouble(link.posA.x);
            out.writeDouble(link.posA.y);
            out.writeDouble(link.posA.z);
            out.writeDouble(link.posB.x);
            out.writeDouble(link.posB.y);
            out.writeDouble(link.posB.z);
        }
        out.writeVarInt(shocks.size());
        for (Shock shock : shocks) {
            out.writeVarInt(shock.targetId);
            out.writeDouble(shock.pos.x);
            out.writeDouble(shock.pos.y);
            out.writeDouble(shock.pos.z);
        }
    }

    // Links include both bullet pairs and shocks. Bound by wire size, not the chain limit.
    private static int readCount(FriendlyByteBuf in, int minimumBytes) {
        int count = in.readVarInt();
        if (count < 0 || count > in.readableBytes() / minimumBytes) {
            throw new io.netty.handler.codec.DecoderException("Invalid arc count " + count);
        }
        return count;
    }

    public static ArcPacket decode(FriendlyByteBuf in) {
        int owner = in.readVarInt();
        int linkCount = readCount(in, 2 + 6 * Double.BYTES);
        List<Link> links = new ArrayList<>(linkCount);
        for (int i = 0; i < linkCount; i++) {
            int entityA = in.readVarInt();
            int entityB = in.readVarInt();
            Vec3 posA = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
            Vec3 posB = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
            links.add(new Link(entityA, entityB, posA, posB));
        }
        int shockCount = readCount(in, 1 + 3 * Double.BYTES);
        List<Shock> shocks = new ArrayList<>(shockCount);
        for (int i = 0; i < shockCount; i++) {
            int targetId = in.readVarInt();
            Vec3 pos = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
            shocks.add(new Shock(targetId, pos));
        }
        return new ArcPacket(owner, links, shocks);
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> HighVoltageRenderer.receive(this));
        context.get().setPacketHandled(true);
    }
}
