package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.combat.Technique;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

/** A fresh tap can claim a duet only when both guns are ready. Held Use keeps vanilla hand order. */
public final class BeatUse {
    private BeatUse() {}

    public static boolean canPress(Player player, boolean duet) {
        var lead = Technique.leadHand(player);
        return !player.getCooldowns().isOnCooldown(player.getItemInHand(lead).getItem())
                && (!duet || !player.getCooldowns().isOnCooldown(player.getOffhandItem().getItem()));
    }

    // PASS skips the cooling gun's packet but lets Minecraft continue to the other hand.
    public static InteractionResult filter(Player player, InteractionHand hand) {
        return player.getItemInHand(hand).getItem() instanceof GunItem gun && player.getCooldowns().isOnCooldown(gun)
                ? InteractionResult.PASS : null;
    }
}
