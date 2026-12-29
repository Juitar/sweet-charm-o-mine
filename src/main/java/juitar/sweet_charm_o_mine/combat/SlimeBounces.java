package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import static juitar.sweet_charm_o_mine.config.CombatConfig.maxActiveBounces;

/** Tracks active Slime Gummy bouncing bullets per player with O(1) FIFO eviction. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class SlimeBounces {
    private static final Map<UUID, ArrayDeque<BulletEntity>> ACTIVE = new HashMap<>();

    private SlimeBounces() {}

    public static void register(Player owner, BulletEntity bullet) {
        if (owner == null || owner.level().isClientSide) return;
        ArrayDeque<BulletEntity> deque = ACTIVE.computeIfAbsent(owner.getUUID(), unused -> new ArrayDeque<>());
        prune(owner, deque);
        int cap = Math.max(1, maxActiveBounces.count());
        while (deque.size() >= cap) {
            BulletEntity oldest = deque.pollFirst();
            if (oldest != null && oldest != bullet && !oldest.isRemoved()) {
                oldest.discard();
            }
        }
        deque.addLast(bullet);
    }

    public static void unregister(Player owner, BulletEntity bullet) {
        if (owner == null) return;
        ArrayDeque<BulletEntity> deque = ACTIVE.get(owner.getUUID());
        if (deque == null) return;
        deque.remove(bullet);
        if (deque.isEmpty()) ACTIVE.remove(owner.getUUID());
    }

    public static int activeCount(Player owner) {
        ArrayDeque<BulletEntity> deque = ACTIVE.get(owner.getUUID());
        if (deque == null) return 0;
        prune(owner, deque);
        return deque.size();
    }

    private static void prune(Player owner, ArrayDeque<BulletEntity> deque) {
        Iterator<BulletEntity> it = deque.iterator();
        while (it.hasNext()) {
            BulletEntity b = it.next();
            if (b.isRemoved() || !b.isAlive() || b.level() != owner.level()
                    || b.getPersistentData().getBoolean("scomInOrbit")
                    || b.getPersistentData().getInt("scomBounces") <= 0) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) return;
        ACTIVE.values().forEach(deque -> deque.removeIf(b -> b.level() == event.getLevel()));
        ACTIVE.values().removeIf(ArrayDeque::isEmpty);
    }
}
