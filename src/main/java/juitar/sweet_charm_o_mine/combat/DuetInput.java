package juitar.sweet_charm_o_mine.combat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Bind one key edge to the matching vanilla use request. A packet alone never fires or earns credit. */
final class DuetInput {
    private ItemStack pressed, firing, scored;
    private long recoverBy;
    private long edge, useTick;
    private int selected;

    void press(ServerPlayer player, InteractionHand hand, long now) {
        ItemStack gun = player.getItemInHand(hand);
        pressed = player.getCooldowns().isOnCooldown(gun.getItem()) ? null : gun;
        selected = player.getInventory().selected;
        edge = now;
        firing = null;
    }

    void use(ServerPlayer player, ItemStack stack, long now) {
        scored = null;
        firing = pressed == stack && selected == player.getInventory().selected && now - edge <= 1
                && !player.getCooldowns().isOnCooldown(stack.getItem()) ? stack : null;
        useTick = now;
        pressed = null;
    }

    boolean matches(Groove clock, ItemStack stack, boolean main, long now) {
        return firing == stack && useTick == now && clock.duet().hands() == (main ? Duet.MAIN : Duet.OFF)
                && clock.inTime(edge) && clock.inTime(now);
    }

    void finish(Groove clock, boolean main, boolean timed) {
        // Only the ordinary GunItem.use cooldown for this successful volley can be
        // shortened. Do not touch timers installed by abilities or other mods.
        scored = timed ? firing : null;
        firing = null;
        if (timed) {
            Duet next = clock.duet();
            recoverBy = (main ? next.mainSlot() : next.offSlot()) - clock.window();
        }
    }

    int cooldown(ItemStack stack, long now, int delay) {
        if (scored != stack || useTick != now) return delay;
        scored = null;
        return (int) Math.min(delay, Math.max(1, recoverBy - now));
    }
}
