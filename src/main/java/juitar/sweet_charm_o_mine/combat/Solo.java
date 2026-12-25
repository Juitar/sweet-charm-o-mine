package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.item.BurstGunItem;
import lykrast.gunswithoutroses.item.GatlingItem;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class Solo {
    private static final Map<Player, Solo> ACTIVE = new WeakHashMap<>();
    private static final Set<Player> READY = Collections.newSetFromMap(new WeakHashMap<>());
    private final ItemStack stack;
    private final InteractionHand hand;
    private final long start;
    private int remaining;
    private long next;

    private Solo(ItemStack stack, InteractionHand hand, int shots, long now) {
        this.stack = stack;
        this.hand = hand;
        remaining = shots;
        start = now;
        next = now + soloInterval.count();
    }

    public static boolean ready(Player player) { return READY.contains(player); }

    static void arm(ServerPlayer player) {
        if (ACTIVE.containsKey(player) || !READY.add(player)) return;
        if (!(player instanceof FakePlayer)) {
            player.playNotifySound(SoundEvents.NOTE_BLOCK_GUITAR.value(), SoundSource.PLAYERS, .7F, 1.5F);
            player.displayClientMessage(Component.translatable("message.sweet_charm_o_mine.solo_ready"), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void damaged(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getAmount() > 0)) return;
        SoloThreats.hurt(player);
        boolean lost = READY.remove(player);
        if ((ACTIVE.remove(player) != null || lost) && !(player instanceof FakePlayer)) {
            player.displayClientMessage(Component.translatable("message.sweet_charm_o_mine.solo_broken"), true);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        READY.remove(event.getEntity());
        ACTIVE.remove(event.getEntity());
        SoloThreats.clear(event.getEntity());
    }

    public static void onFire(Player player, ItemStack stack) {
        if (!(player instanceof ServerPlayer) || !READY.contains(player) || ACTIVE.containsKey(player)
                || !DUNLOP_PICK.get().isEquippedBy(player) || !(stack.getItem() instanceof GunItem gun)) return;
        InteractionHand hand = stack == player.getMainHandItem() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (stack != player.getItemInHand(hand)) return;
        double delay = gun instanceof GatlingItem gatling ? gatling.getFireDelayFractional(stack, player)
                : gun.getFireDelay(stack, player);
        delay *= ShotEffects.delayFactor(player);
        if (gun instanceof BurstGunItem burst) {
            delay = (delay + burst.getUseDuration(stack) + 1) / Math.max(1, burst.getBurstSize(stack));
        }
        READY.remove(player);
        int shots = CombatMath.soloShots(delay, soloBudget.count(), soloMax.count(), player.getRandom().nextDouble());
        if (shots > 0) ACTIVE.put(player, new Solo(stack, hand, shots, player.level().getGameTime()));
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (READY.contains(player) && (!player.isAlive() || player.isSpectator()
                || !DUNLOP_PICK.get().isEquippedBy(player) || soloGrazeMax.get() <= 0)) READY.remove(player);
        Solo solo = ACTIVE.get(player);
        if (solo == null) return;
        long now = player.level().getGameTime();
        if (!player.isAlive() || player.isSpectator() || solo.stack.isEmpty() || soloGrazeMax.get() <= 0
                || player.getItemInHand(solo.hand) != solo.stack || !DUNLOP_PICK.get().isEquippedBy(player)
                || now < solo.start) {
            ACTIVE.remove(player);
        } else if (now >= solo.next) {
            // Keep the entry active while firing so bonus shots cannot recursively start a Solo.
            if (!((GunAccess) solo.stack.getItem()).sweetCharm$fire(solo.stack, player) || --solo.remaining <= 0) {
                ACTIVE.remove(player);
            } else {
                solo.next = now + soloInterval.count();
            }
        }
    }
}
