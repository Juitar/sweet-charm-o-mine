package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.SweetCharm;
import io.netty.handler.codec.DecoderException;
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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public record CombatSettingsPacket(double[] values, List<List<String>> lists, boolean[] bools) {
    public CombatSettingsPacket(double[] values) {
        this(values, CombatConfig.listSnapshot(), CombatConfig.boolSnapshot());
    }

    public void encode(FriendlyByteBuf buffer) {
        for (double value : values) buffer.writeDouble(value);
        buffer.writeVarInt(lists.size());
        for (List<String> list : lists) {
            buffer.writeVarInt(list.size());
            for (String entry : list) buffer.writeUtf(entry);
        }
        buffer.writeVarInt(bools.length);
        for (boolean flag : bools) buffer.writeBoolean(flag);
    }

    public static CombatSettingsPacket decode(FriendlyByteBuf buffer) {
        double[] settings = new double[CombatConfig.ALL.size()];
        for (int i = 0; i < settings.length; i++) settings[i] = buffer.readDouble();
        int listCount = buffer.readVarInt();
        if (listCount != CombatConfig.ALL_LISTS.size()) throw new DecoderException("Unexpected setting list count");
        List<List<String>> decodedLists = new ArrayList<>(listCount);
        for (int i = 0; i < listCount; i++) {
            int size = buffer.readVarInt();
            if (size < 0 || size > buffer.readableBytes()) throw new DecoderException("Invalid setting list length");
            List<String> entries = new ArrayList<>(size);
            for (int j = 0; j < size; j++) entries.add(buffer.readUtf());
            decodedLists.add(List.copyOf(entries));
        }
        int boolCount = buffer.readVarInt();
        if (boolCount != CombatConfig.ALL_BOOLS.size() || boolCount > buffer.readableBytes()) {
            throw new DecoderException("Unexpected setting flag count");
        }
        boolean[] decodedBools = new boolean[boolCount];
        for (int i = 0; i < boolCount; i++) decodedBools[i] = buffer.readBoolean();
        return new CombatSettingsPacket(settings, List.copyOf(decodedLists), decodedBools);
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        // The integrated server already shares its config with the host.
        if (!context.get().getNetworkManager().isMemoryConnection()) CombatConfig.setRemote(values, lists, bools);
        context.get().setPacketHandled(true);
    }

    private static void send(ServerPlayer player) {
        SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new CombatSettingsPacket(CombatConfig.snapshot(), CombatConfig.listSnapshot(), CombatConfig.boolSnapshot()));
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) send(player);
    }

    public static void load(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == CombatConfig.SPEC) CombatConfig.refresh();
    }

    public static void reload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == CombatConfig.SPEC) {
            CombatConfig.refresh();
            broadcast();
        }
    }

    public static void broadcast() {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) server.execute(() -> server.getPlayerList().getPlayers().forEach(CombatSettingsPacket::send));
    }
}
