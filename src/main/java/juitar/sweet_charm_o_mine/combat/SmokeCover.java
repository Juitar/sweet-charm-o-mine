package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.network.PipeSmokePacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.PacketDistributor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** Each puff breaks only existing pursuits. The mob can immediately pick another target. */
final class SmokeCover {
    private record Pursuit(Mob mob, ServerPlayer wearer) {}
    private static final Map<ServerLevel, Map<Pursuit, Long>> LOST = new IdentityHashMap<>();

    private SmokeCover() {}

    static void exhale(ServerPlayer player, double range, int ticks, boolean resonant) {
        ServerLevel level = player.serverLevel();
        long until = level.getGameTime() + ticks;
        var pursuers = level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(range),
                m -> m.isAlive() && m.distanceToSqr(player) <= range * range && pursuing(m, player));
        if (resonant && !pursuers.isEmpty()) player.clearFire();
        for (Mob mob : pursuers) {
            LOST.computeIfAbsent(level, k -> new HashMap<>()).merge(new Pursuit(mob, player), until, Long::max);
            forget(mob, player);
        }
        if (!(player instanceof FakePlayer)) {
            int[] ids = pursuers.stream().limit(PipeSmokePacket.MAX_TARGETS).mapToInt(Mob::getId).toArray();
            SweetCharmNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                    new PipeSmokePacket(player.getId(), ticks, resonant, ids));
        }
    }

    static boolean blocks(LivingEntity attacker, LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || !(attacker instanceof Mob mob)) return false;
        var lost = LOST.get(player.serverLevel());
        return lost != null && lost.getOrDefault(new Pursuit(mob, player), 0L) > player.level().getGameTime();
    }

    static void tick(ServerLevel level, long now) {
        var lost = LOST.get(level);
        if (lost == null) return;
        lost.entrySet().removeIf(entry -> {
            var mob = entry.getKey().mob();
            var player = entry.getKey().wearer();
            if (now >= entry.getValue() || !mob.isAlive() || !player.isAlive()
                    || mob.level() != level || player.level() != level) return true;
            // Some Brain behaviours write attack memories without a Forge target event.
            if (pursuing(mob, player)) forget(mob, player);
            return false;
        });
        if (lost.isEmpty()) LOST.remove(level);
    }

    static void clear(ServerPlayer player) {
        var lost = LOST.get(player.serverLevel());
        if (lost != null) lost.keySet().removeIf(pair -> pair.wearer() == player);
    }

    static void unload(ServerLevel level) {
        LOST.remove(level);
    }

    private static boolean remembers(Mob mob, MemoryModuleType<LivingEntity> type, ServerPlayer player) {
        var brain = mob.getBrain();
        return brain.hasMemoryValue(type) && brain.getMemory(type).orElse(null) == player;
    }

    private static boolean pursuing(Mob mob, ServerPlayer player) {
        return mob.getTarget() == player || remembers(mob, MemoryModuleType.ATTACK_TARGET, player);
    }

    private static void forget(Mob mob, ServerPlayer player) {
        if (mob.getTarget() == player) mob.setTarget(null);
        if (mob.getLastHurtByMob() == player) mob.setLastHurtByMob(null);
        var brain = mob.getBrain();
        if (remembers(mob, MemoryModuleType.ATTACK_TARGET, player)) brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
        if (remembers(mob, MemoryModuleType.HURT_BY_ENTITY, player)) brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
        if (brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)
                && player.getUUID().equals(brain.getMemory(MemoryModuleType.ANGRY_AT).orElse(null)))
            brain.eraseMemory(MemoryModuleType.ANGRY_AT);
        if (brain.hasMemoryValue(MemoryModuleType.WALK_TARGET)
                && brain.getMemory(MemoryModuleType.WALK_TARGET).orElseThrow().getTarget() instanceof EntityTracker tracker
                && tracker.getEntity() == player) brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        if (mob instanceof NeutralMob neutral && player.getUUID().equals(neutral.getPersistentAngerTarget())) {
            neutral.setPersistentAngerTarget(null);
            neutral.setRemainingPersistentAngerTime(0);
        }
        if (mob.getTarget() == null && !brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) {
            mob.getNavigation().stop();
            mob.setAggressive(false);
        }
    }
}
