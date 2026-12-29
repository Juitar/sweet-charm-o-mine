package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.TracerRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record TracerPacket(Vec3 start, Vec3 end, int color, ParticleOptions trail) {
    public void encode(FriendlyByteBuf out) {
        out.writeDouble(start.x);
        out.writeDouble(start.y);
        out.writeDouble(start.z);
        out.writeDouble(end.x);
        out.writeDouble(end.y);
        out.writeDouble(end.z);
        out.writeInt(color);
        out.writeId(BuiltInRegistries.PARTICLE_TYPE, trail.getType());
        trail.writeToNetwork(out);
    }

    public static TracerPacket decode(FriendlyByteBuf in) {
        Vec3 s = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
        Vec3 e = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
        return new TracerPacket(s, e, in.readInt(), readTrail(in, in.readById(BuiltInRegistries.PARTICLE_TYPE)));
    }

    private static <T extends ParticleOptions> T readTrail(FriendlyByteBuf in, ParticleType<T> type) {
        return type.getDeserializer().fromNetwork(type, in);
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> TracerRenderer.receive(this));
        context.get().setPacketHandled(true);
    }
}
