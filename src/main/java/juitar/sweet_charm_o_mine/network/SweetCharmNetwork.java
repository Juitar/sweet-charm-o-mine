package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public class SweetCharmNetwork {
    // Version 28 adds the shoulder slime's per-volley recoil cue.
    private static final String PROTOCOL_VERSION = "28";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(SweetCharm.MODID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int packetId = 0;

    public static void register() {
        CHANNEL.messageBuilder(PipeSmokePacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PipeSmokePacket::encode).decoder(PipeSmokePacket::decode)
                .consumerMainThread(PipeSmokePacket::handle).add();
        CHANNEL.messageBuilder(Arrangement.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER)
                .encoder(Arrangement::encode).decoder(Arrangement::decode)
                .consumerMainThread(Arrangement::handle).add();
        CHANNEL.messageBuilder(BandInput.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER)
                .encoder(BandInput::encode).decoder(BandInput::decode)
                .consumerMainThread(BandInput::handle).add();
        CHANNEL.messageBuilder(BandPacket.Sync.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BandPacket.Sync::encode).decoder(BandPacket.Sync::decode)
                .consumerMainThread(BandPacket.Sync::handle).add();
        CHANNEL.messageBuilder(BandCue.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BandCue::encode).decoder(BandCue::decode)
                .consumerMainThread(BandCue::handle).add();

        CHANNEL.messageBuilder(ReservePacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ReservePacket::encode)
                .decoder(ReservePacket::decode)
                .consumerMainThread(ReservePacket::handle)
                .add();

        CHANNEL.messageBuilder(WatchPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WatchPacket::encode)
                .decoder(WatchPacket::decode)
                .consumerMainThread(WatchPacket::handle)
                .add();

        CHANNEL.messageBuilder(CombatSettingsPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(CombatSettingsPacket::encode)
                .decoder(CombatSettingsPacket::decode)
                .consumerMainThread(CombatSettingsPacket::handle)
                .add();

        CHANNEL.messageBuilder(ArcPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(ArcPacket::encode)
                .decoder(ArcPacket::decode)
                .consumerMainThread(ArcPacket::handle)
                .add();

        CHANNEL.messageBuilder(TracerPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TracerPacket::encode)
                .decoder(TracerPacket::decode)
                .consumerMainThread(TracerPacket::handle)
                .add();

        CHANNEL.messageBuilder(LooperPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LooperPacket::encode)
                .decoder(LooperPacket::decode)
                .consumerMainThread(LooperPacket::handle)
                .add();

        CHANNEL.messageBuilder(OpenPocketPacket.class, nextId())
                .encoder(OpenPocketPacket::encode)
                .decoder(OpenPocketPacket::decode)
                .consumerMainThread(OpenPocketPacket::handle)
                .add();

        CHANNEL.messageBuilder(CyclePocketAmmoPacket.class, nextId())
                .encoder(CyclePocketAmmoPacket::encode)
                .decoder(CyclePocketAmmoPacket::decode)
                .consumerMainThread(CyclePocketAmmoPacket::handle)
                .add();

        CHANNEL.messageBuilder(SwitchPocketPacket.class, nextId())
                .encoder(SwitchPocketPacket::encode)
                .decoder(SwitchPocketPacket::decode)
                .consumerMainThread(SwitchPocketPacket::handle)
                .add();

        CHANNEL.messageBuilder(BellPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(BellPacket::encode).decoder(BellPacket::decode)
                .consumerMainThread(BellPacket::handle).add();
        CHANNEL.messageBuilder(CraftAmmoPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER)
                .encoder(CraftAmmoPacket::encode).decoder(CraftAmmoPacket::decode)
                .consumerMainThread(CraftAmmoPacket::handle).add();
        CHANNEL.messageBuilder(SlimeRecoilPacket.class, nextId(), net.minecraftforge.network.NetworkDirection.PLAY_TO_CLIENT)
                .encoder(SlimeRecoilPacket::encode).decoder(SlimeRecoilPacket::decode)
                .consumerMainThread(SlimeRecoilPacket::handle).add();
    }

    private static int nextId() {
        return packetId++;
    }
}
