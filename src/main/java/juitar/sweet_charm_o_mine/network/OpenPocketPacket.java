package juitar.sweet_charm_o_mine.network;

import juitar.sweet_charm_o_mine.items.BulletManager;
import juitar.sweet_charm_o_mine.items.PocketContainer;
import juitar.sweet_charm_o_mine.items.PocketItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkHooks;

import java.util.function.Supplier;

public class OpenPocketPacket {
    public static void encode(OpenPocketPacket packet, FriendlyByteBuf buf) {
    }

    public static OpenPocketPacket decode(FriendlyByteBuf buf) {
        return new OpenPocketPacket();
    }

    public static void handle(OpenPocketPacket packet, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player == null) return;

            BulletManager.getActivePocket(player).ifPresent(pocketStack -> openPocket(player, pocketStack));
        });
        context.setPacketHandled(true);
    }

    public static void openPocket(ServerPlayer player, ItemStack pocketStack) {
        if (!player.isAlive() || player.isSpectator() || !(pocketStack.getItem() instanceof PocketItem)) return;
        if (player.isUsingItem()) player.stopUsingItem();
        boolean hasSwitcher = BulletManager.getManageablePocketCount(player, pocketStack) > 1;
        NetworkHooks.openScreen(player, new SimpleMenuProvider(
                (windowId, playerInventory, p) -> new PocketContainer(windowId, playerInventory, pocketStack, hasSwitcher),
                pocketStack.getHoverName()
        ), buf -> {
            buf.writeItem(PocketItem.createMenuDataStack(pocketStack));
            buf.writeBoolean(hasSwitcher);
        });
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS,
                0.85F, 1.0F + player.getRandom().nextFloat() * 0.12F);
    }
}
