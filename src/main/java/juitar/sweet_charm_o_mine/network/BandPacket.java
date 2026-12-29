package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.BandClient;
import juitar.sweet_charm_o_mine.combat.Duet;
import juitar.sweet_charm_o_mine.combat.Groove;
import juitar.sweet_charm_o_mine.combat.Technique;
import juitar.sweet_charm_o_mine.music.Backline.Song;
import juitar.sweet_charm_o_mine.music.SongChange;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** Owner-only snapshot. Absolute level time lets the HUD and the band run without per-beat packets. */
public record BandPacket(long start, int seed, int stage, long next, int spacing, int window, Groove.Mode mode,
                         Technique technique, int charge, int required, float debt, float original,
                         long riffEnd, long cooldownEnd, int cooldownTicks, long lastGrade, boolean good, int spin,
                         SongChange backing, Duet duet, long readyAt, int correction) {
    public static final BandPacket OFF = new BandPacket(0, 0, -1, 0, 0, 0, Groove.Mode.TAP, Technique.NONE,
            0, 0, 0, 0, 0, 0, 0, 0, false, 0, SongChange.settled(Song.ARENA), null, 0, 0);

    public boolean continuous() { return mode != Groove.Mode.TAP; }

    public void encode(FriendlyByteBuf b) {
        b.writeLong(start); b.writeInt(seed); b.writeByte(stage); b.writeLong(next);
        b.writeVarInt(spacing); b.writeByte(window); b.writeEnum(mode); b.writeEnum(technique);
        b.writeVarInt(charge); b.writeVarInt(required); b.writeFloat(debt); b.writeFloat(original);
        b.writeLong(riffEnd); b.writeLong(cooldownEnd); b.writeVarInt(cooldownTicks);
        b.writeLong(lastGrade); b.writeBoolean(good); b.writeByte(spin);
        b.writeEnum(backing.current()); b.writeEnum(backing.next());
        if (backing.current() != backing.next()) b.writeLong(backing.at());
        b.writeBoolean(duet != null);
        if (duet != null) {
            b.writeVarInt((int) (duet.mainSlot() - next)); b.writeVarInt(duet.mainDelay());
            b.writeVarInt((int) (duet.offSlot() - next)); b.writeVarInt(duet.offDelay());
            b.writeVarLong(duet.mainReady()); b.writeVarLong(duet.offReady());
        } else b.writeVarLong(readyAt);
        b.writeVarInt(correction);
    }
    public static BandPacket decode(FriendlyByteBuf b) {
        long start = b.readLong();
        int seed = b.readInt(), stage = b.readByte();
        long next = b.readLong();
        int spacing = b.readVarInt(), window = b.readUnsignedByte();
        var mode = b.readEnum(Groove.Mode.class);
        var technique = b.readEnum(Technique.class);
        int charge = b.readVarInt(), required = b.readVarInt();
        float debt = b.readFloat(), original = b.readFloat();
        long riff = b.readLong(), cooldown = b.readLong();
        int cooldownTicks = b.readVarInt();
        long grade = b.readLong();
        boolean good = b.readBoolean();
        int spin = b.readUnsignedByte();
        var backing = decodeBacking(b);
        var duet = b.readBoolean() ? new Duet(next + b.readVarInt(), b.readVarInt(), next + b.readVarInt(),
                b.readVarInt(), b.readVarLong(), b.readVarLong()) : null;
        return new BandPacket(start, seed, stage, next, spacing, window, mode, technique, charge, required, debt,
                original, riff, cooldown, cooldownTicks, grade, good, spin, backing, duet,
                duet == null ? b.readVarLong() : duet.ready(), b.readVarInt());
    }
    private static SongChange decodeBacking(FriendlyByteBuf b) {
        Song current = b.readEnum(Song.class), next = b.readEnum(Song.class);
        return new SongChange(current, next, current == next ? 0 : b.readLong());
    }

    // Stamp only changed snapshots. Putting the sample in the equality check would force a packet every tick.
    public record Sync(long serverTick, BandPacket state) {
        public void encode(FriendlyByteBuf out) {
            out.writeVarLong(serverTick);
            state.encode(out);
        }

        public static Sync decode(FriendlyByteBuf in) {
            return new Sync(in.readVarLong(), BandPacket.decode(in));
        }

        public void handle(Supplier<NetworkEvent.Context> context) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> BandClient.receive(this));
            context.get().setPacketHandled(true);
        }
    }
}
