package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.combat.Technique;
import juitar.sweet_charm_o_mine.network.BandInput;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;

/** Predict vanilla's hand order for a fresh Use press. Actual item use still decides which gun fired. */
public final class BeatUse {
    private BeatUse() {}

    public static BandInput.Action press(Player player, boolean duet) {
        var lead = Technique.leadHand(player);
        if (!player.getCooldowns().isOnCooldown(player.getItemInHand(lead).getItem())) return BandInput.Action.PRESS;
        if (duet && !player.getCooldowns().isOnCooldown(player.getOffhandItem().getItem())) return BandInput.Action.OFF_PRESS;
        return null;
    }

    // PASS skips the cooling gun's packet but lets Minecraft continue to the other hand.
    public static InteractionResult filter(Player player, InteractionHand hand) {
        return player.getItemInHand(hand).getItem() instanceof GunItem gun && player.getCooldowns().isOnCooldown(gun)
                ? InteractionResult.PASS : null;
    }
}
