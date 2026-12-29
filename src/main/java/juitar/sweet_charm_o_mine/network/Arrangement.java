package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.combat.Technique;
import juitar.sweet_charm_o_mine.music.Backline;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/** The two controls are musical only. Remote listeners hear the performer's harmony, never a client damage claim. */
public record Arrangement(Style song, Backline.Chord chord) {
    // Preserve the names stored by earlier configs. AUTO follows the gun even without the pick.
    public enum Style {
        AUTO, ARENA, BOOGIE, MERSEY, STREET;

        public Backline.Song resolve(Technique technique) {
            if (this != AUTO) return Backline.Song.valueOf(name());
            return switch (technique) {
                case POWER_CHORD, NONE -> Backline.Song.ARENA;
                case SWEEP -> Backline.Song.BOOGIE;
                case ARPEGGIO -> Backline.Song.MERSEY;
                case SHRED -> Backline.Song.STREET;
            };
        }
    }

    public static final Arrangement DEFAULT = new Arrangement(Style.AUTO, Backline.Chord.AUTO);
    private static final Map<ServerPlayer, Arrangement> CHOICES = new WeakHashMap<>();

    public static Arrangement of(ServerPlayer p) { return CHOICES.getOrDefault(p, DEFAULT); }

    public void encode(FriendlyByteBuf b) {
        b.writeEnum(song);
        b.writeEnum(chord);
    }
    public static Arrangement decode(FriendlyByteBuf b) {
        return new Arrangement(b.readEnum(Style.class), b.readEnum(Backline.Chord.class));
    }
    public void handle(Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        if (ctx.getSender() != null) CHOICES.put(ctx.getSender(), this);
        ctx.setPacketHandled(true);
    }
}
