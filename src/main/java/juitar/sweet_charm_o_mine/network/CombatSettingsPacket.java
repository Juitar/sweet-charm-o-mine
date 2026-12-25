package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public record CombatSettingsPacket(double[] values) {
    public void encode(FriendlyByteBuf buffer) {
        for (double value : values) buffer.writeDouble(value);
    }

    public static CombatSettingsPacket decode(FriendlyByteBuf buffer) {
        double[] settings = new double[CombatConfig.ALL.size()];
        for (int i = 0; i < settings.length; i++) settings[i] = buffer.readDouble();
        return new CombatSettingsPacket(settings);
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        // The integrated server already shares its config with the host.
        if (!context.get().getNetworkManager().isMemoryConnection()) CombatConfig.setRemote(values);
        context.get().setPacketHandled(true);
    }

    private static void send(ServerPlayer player) {
        SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new CombatSettingsPacket(CombatConfig.snapshot()));
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) send(player);
    }

    public static void reload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == CombatConfig.SPEC) broadcast();
    }

    public static void broadcast() {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(CombatSettingsPacket::send));
    }
}
