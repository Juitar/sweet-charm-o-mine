package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.ReservePacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import lykrast.gunswithoutroses.item.GatlingItem;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.EnumMap;
import java.util.Map;
import java.util.WeakHashMap;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.COWBOY_HAT;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class CowboyHat {
    // Integrated servers have separate authoritative and predicted hands.
    private static final ThreadLocal<Map<Player, EnumMap<InteractionHand, CowboyHat>>> HELD =
            ThreadLocal.withInitial(WeakHashMap::new);
    private final ShotReserve reserve = new ShotReserve();
    private final ItemStack stack;
    private final int slot;
    private boolean burstFired, nextGatlingShot;
    private int gatlingOffset;

    private CowboyHat(Player player, InteractionHand hand) {
        stack = player.getItemInHand(hand);
        slot = slot(player, hand);
    }

    private static int slot(Player player, InteractionHand hand) {
        return hand == InteractionHand.OFF_HAND ? -1 : player.getInventory().selected;
    }

    private boolean matches(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        // Slot updates can replace the client copy when durability changes.
        return slot == slot(player, hand) && !held.isEmpty() &&
                (stack == held || player.level().isClientSide && held.is(stack.getItem()));
    }

    private void send(Player player, boolean skipped) {
        if (player instanceof ServerPlayer server && !(server instanceof FakePlayer)) {
            SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> server),
                    new ReservePacket(slot, Item.getId(stack.getItem()), reserve.count(), skipped));
        }
    }

    public static void receive(Player player, ReservePacket packet) {
        InteractionHand hand = packet.slot() < 0 ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (slot(player, hand) != packet.slot() || !player.getItemInHand(hand).is(Item.byId(packet.item()))) return;
        CowboyHat state = heldState(player, hand);
        state.reserve.sync(packet.count());
        // A shot may reach the server just as another reserve completes.
        if (packet.skipped() && player.getCooldowns().isOnCooldown(state.stack.getItem())) {
            player.getCooldowns().removeCooldown(state.stack.getItem());
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        HELD.get().remove(event.getEntity());
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Player player = event.player;
        var hands = HELD.get().get(player);
        if (player.level().isClientSide && hands == null) return;
        if (!player.isAlive() || player.isSpectator() || !COWBOY_HAT.get().isEquippedBy(player)) {
            HELD.get().remove(player);
            return;
        }
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack held = player.getItemInHand(hand);
            if (player.level().isClientSide) {
                CowboyHat state = hands.get(hand);
                if (state != null && !state.matches(player, hand)) hands.remove(hand);
                continue;
            }
            if (!(held.getItem() instanceof GunItem gun)) {
                if (hands != null) hands.remove(hand);
                continue;
            }
            CowboyHat state = heldState(player, hand);
            double delay = gun instanceof GatlingItem gatling ? gatling.getFireDelayFractional(held, player)
                    : gun.getFireDelay(held, player);
            int before = state.reserve.count();
            double interval = delay * ShotEffects.delayFactor(player) / (1 + Resonance.bonus(player));
            state.reserve.tick(player.tickCount, interval, reserveCapacity.count());
            if (before != state.reserve.count()) state.send(player, false);
        }
    }

    private static CowboyHat get(Player player, ItemStack gun) {
        if (gun.isEmpty() || !player.isAlive() || player.isSpectator() || !COWBOY_HAT.get().isEquippedBy(player)) return null;
        InteractionHand hand = gun == player.getMainHandItem() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (gun != player.getItemInHand(hand)) return null;
        return heldState(player, hand);
    }

    private static CowboyHat heldState(Player player, InteractionHand hand) {
        var hands = HELD.get().computeIfAbsent(player, p -> new EnumMap<>(InteractionHand.class));
        CowboyHat state = hands.get(hand);
        if (state == null || !state.matches(player, hand)) {
            state = new CowboyHat(player, hand);
            hands.put(hand, state);
            state.send(player, false);
        }
        return state;
    }

    public static int count(Player player, InteractionHand hand) {
        var hands = HELD.get().get(player);
        var state = hands == null ? null : hands.get(hand);
        return state != null && state.matches(player, hand) ? state.reserve.count() : 0;
    }

    private boolean spend(Player player, boolean cooldown) {
        if (!reserve.spend()) return false;
        send(player, cooldown);
        return true;
    }

    /** Only invoked in GWR's successful use path, never for each spawned projectile. */
    public static boolean skip(Player player, ItemStack gun) {
        CowboyHat state = get(player, gun);
        if (state == null) return false;
        state.reserve.pause(player.tickCount, reservePause.count());
        return state.spend(player, true);
    }

    public static void burstShot(Player player, ItemStack gun) {
        CowboyHat state = get(player, gun);
        if (state != null) {
            state.burstFired = true;
            state.reserve.pause(player.tickCount, reservePause.count());
        }
    }

    public static boolean finishBurst(Player player, ItemStack gun) {
        CowboyHat state = get(player, gun);
        if (state == null || !state.burstFired) return false;
        state.burstFired = false;
        return state.spend(player, true);
    }

    // Gatlings use elapsed hold time instead of ItemCooldowns. Resume that clock
    // at the first ordinary shot after the reserves, without changing spin-up skills.
    public static boolean gatlingTick(Player player, ItemStack gun, int used) {
        CowboyHat state = get(player, gun);
        if (state == null) return false;
        if (used == 0) {
            state.gatlingOffset = 0;
            state.nextGatlingShot = false;
        }
        if (state.reserve.count() == 0 && !state.nextGatlingShot) return false;
        if (((GunAccess) gun.getItem()).sweetCharm$fire(gun, player)) {
            state.reserve.pause(player.tickCount, reservePause.count());
            state.nextGatlingShot = state.spend(player, false);
            state.gatlingOffset = used;
        } else state.nextGatlingShot = false;
        return true;
    }

    public static int gatlingOffset(Player player, ItemStack gun) {
        CowboyHat state = get(player, gun);
        return state == null ? 0 : state.gatlingOffset;
    }

    public static void gatlingShot(Player player, ItemStack gun) {
        CowboyHat state = get(player, gun);
        if (state != null) state.reserve.pause(player.tickCount, reservePause.count());
    }
}
