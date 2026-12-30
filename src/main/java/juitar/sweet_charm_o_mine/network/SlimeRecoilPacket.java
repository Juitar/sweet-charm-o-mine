package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.SlimeCharmRenderer;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

public record SlimeRecoilPacket(int wearer) {
    public static void onVolley(ServerPlayer player) {
        if (player instanceof FakePlayer || !SweetCharmItems.SLIME_CHARM.get().isVisibleOn(player)) return;
        SweetCharmNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new SlimeRecoilPacket(player.getId()));
    }

    void encode(FriendlyByteBuf out) {
        out.writeVarInt(wearer);
    }

    static SlimeRecoilPacket decode(FriendlyByteBuf in) {
        return new SlimeRecoilPacket(in.readVarInt());
    }

    void handle(Supplier<NetworkEvent.Context> context) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> SlimeCharmRenderer.recoil(wearer));
        context.get().setPacketHandled(true);
    }
}
