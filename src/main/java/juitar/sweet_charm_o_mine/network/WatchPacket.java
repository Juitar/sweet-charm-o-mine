package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.client.WatchEffects;
import juitar.sweet_charm_o_mine.combat.WatchTimer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.Objects;
import java.util.function.Supplier;

public record WatchPacket(int owner, WatchTimer timer, Vec3 anchor, ItemStack gun, boolean fired) {
    public WatchPacket {
        gun = renderCopy(owner, gun);
    }

    public static ItemStack renderCopy(int owner, ItemStack source) {
        if (source == null || source.isEmpty()) return ItemStack.EMPTY;
        ItemStack gun = source.copyWithCount(1);
        // GeckoLib's renderer indexes controllers by stack NBT, even in third person.
        // Keep a separate, bounded key per owner across shots, tracking sync and swaps.
        // Removing the tag alone would alias a real gun with ID zero.
        gun.getOrCreateTag().putLong("GeckoLibID", Long.MIN_VALUE + Integer.toUnsignedLong(owner));
        return gun;
    }

    public void encode(FriendlyByteBuf out) {
        out.writeVarInt(owner);
        out.writeEnum(timer.phase());
        out.writeLong(timer.start());
        out.writeVarInt(timer.ticks());
        out.writeDouble(anchor.x);
        out.writeDouble(anchor.y);
        out.writeDouble(anchor.z);
        out.writeItem(gun);
        out.writeBoolean(fired);
    }

    public static WatchPacket decode(FriendlyByteBuf in) {
        return new WatchPacket(in.readVarInt(),
                new WatchTimer(in.readEnum(WatchTimer.Phase.class), in.readLong(), in.readVarInt()),
                new Vec3(in.readDouble(), in.readDouble(), in.readDouble()), in.readItem(), in.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        WatchEffects.receive(this);
        context.get().setPacketHandled(true);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof WatchPacket other)) return false;
        return owner == other.owner
                && fired == other.fired
                && Objects.equals(timer, other.timer)
                && Objects.equals(anchor, other.anchor)
                && ItemStack.matches(gun, other.gun);
    }

    @Override
    public int hashCode() {
        return Objects.hash(owner, timer, anchor, gun.getItem(), gun.getCount(), gun.getTag(), fired);
    }
}
