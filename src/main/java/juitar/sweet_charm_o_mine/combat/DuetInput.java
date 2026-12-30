package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.items.AmmoResolver;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** A press authorizes one main-hand use. Only a real, on-beat shot can start its partner. */
final class DuetInput {
    record Hit(int stage, double multiplier, long recoverBy) {}

    private ItemStack pressed, partner, firing, scored;
    private long edge, useTick;
    private int selected;
    private Hit hit;
    private boolean replying;

    private static boolean ready(ServerPlayer p) {
        return !p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem())
                && !p.getCooldowns().isOnCooldown(p.getOffhandItem().getItem());
    }

    void press(ServerPlayer p, long now) {
        pressed = ready(p) ? p.getMainHandItem() : null;
        partner = p.getOffhandItem();
        selected = p.getInventory().selected;
        edge = now;
    }

    void use(ServerPlayer p, ItemStack stack, long now) {
        if (replying) return;
        hit = null;
        scored = null;
        firing = pressed == stack && stack == p.getMainHandItem() && partner == p.getOffhandItem()
                && selected == p.getInventory().selected && now - edge <= 1 && ready(p) ? stack : null;
        useTick = now;
        pressed = null;
    }

    boolean matches(Groove clock, ItemStack stack, long now) {
        return reply(stack, now) != null || firing == stack && useTick == now && hit == null
                && clock.inTime(edge) && clock.inTime(now);
    }

    Hit reply(ItemStack stack, long now) {
        return replying && stack == partner && now == useTick ? hit : null;
    }

    private static double damage(ServerPlayer p, ItemStack stack) {
        return GunAccess.paperDamage((GunItem) stack.getItem(), stack, AmmoResolver.resolveAmmoPreview(stack, p));
    }

    Hit confirm(ServerPlayer p, Groove clock, int stage, double bonus, double delay) {
        double scale = clock.duet().scale(delay, Technique.delay(p, partner), damage(p, firing), damage(p, partner));
        scored = firing;
        return hit = new Hit(stage, scale * bonus, clock.next() - clock.window());
    }

    void finish(ServerPlayer p, ItemStack stack, boolean consumed) {
        if (replying || firing != stack) return;
        firing = null;
        try {
            if (!consumed || hit == null || useTick != p.level().getGameTime() || !p.isAlive()
                    || selected != p.getInventory().selected || p.getMainHandItem() != stack
                    || partner != p.getOffhandItem() || partner.isEmpty()
                    || p.getCooldowns().isOnCooldown(partner.getItem())) return;
            // Re-enter vanilla once, after the main hand has paid its own ammo and wear.
            replying = true;
            scored = partner;
            p.gameMode.useItem(p, p.level(), partner, InteractionHand.OFF_HAND);
        } finally {
            replying = false;
            hit = null;
            scored = null;
        }
    }

    int cooldown(ItemStack stack, long now, int delay) {
        if (scored != stack || useTick != now || hit == null) return delay;
        scored = null;
        return (int) Math.max(1, hit.recoverBy - now);
    }
}
