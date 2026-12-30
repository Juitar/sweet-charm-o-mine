package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.ArcPacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.*;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.PORTABLE_HIGH_VOLTAGE;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class HighVoltage {
    private static final Set<UUID> ACTIVE_SYNC = new HashSet<>();
    private static final Map<UUID, Map<Integer, Long>> SHOCK_COOLDOWN = new HashMap<>();

    private static final Map<ServerLevel, Set<BulletEntity>> BULLETS = new IdentityHashMap<>();

    // Some rounds are discarded during collision (or never spawned for Spurs). Keep only
    // their actual swept segment until this level's END, never a speculative full velocity.
    private record Segment(Vec3 from, Vec3 to) {}
    private static final Map<ServerLevel, Map<BulletEntity, Segment>> IMPACTS = new IdentityHashMap<>();
    private static final Map<BulletEntity, Set<Integer>> DISCHARGED = new WeakHashMap<>();

    public static void impact(BulletEntity bullet, Vec3 from, Vec3 to) {
        if (!(bullet.level() instanceof ServerLevel level) || !(bullet.getOwner() instanceof Player owner)
                || arcDamage.get() <= 0 || !PORTABLE_HIGH_VOLTAGE.get().isEquippedBy(owner)) return;
        IMPACTS.computeIfAbsent(level, ignored -> new LinkedHashMap<>()).put(bullet, new Segment(from, to));
    }

    private HighVoltage() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void joined(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof BulletEntity bullet) {
            BULLETS.computeIfAbsent(level, ignored -> new LinkedHashSet<>()).add(bullet);
        }
    }

    @SubscribeEvent
    public static void left(EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof BulletEntity bullet) {
            var bullets = BULLETS.get(level);
            if (bullets != null) bullets.remove(bullet);
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BULLETS.remove(level);
            IMPACTS.remove(level);
            DISCHARGED.keySet().removeIf(b -> b.level() == level);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        ACTIVE_SYNC.remove(id);
        SHOCK_COOLDOWN.remove(id);
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        double range = arcRange.get();
        double rangeSqr = range * range;
        double shockRadius = arcShockRadius.get();
        int maxLinks = arcMaxLinks.count();
        int maxScale = Math.max(1, arcMaxScaleBullets.count());
        double dmgScale = arcDamage.fraction();

        Map<Player, List<BulletEntity>> grouped = new LinkedHashMap<>();
        var impacts = IMPACTS.remove(level);
        var active = BULLETS.get(level);
        if (active != null) {
            // Another join listener can still cancel after ours.
            active.removeIf(b -> b.isRemoved() || !b.isAddedToWorld());
            Map<Player, Boolean> equipped = new IdentityHashMap<>();
            for (var bullet : active) {
                if (!(bullet.getOwner() instanceof Player owner) || !owner.isAlive() || owner.isSpectator()) continue;
                if (!equipped.computeIfAbsent(owner, p -> PORTABLE_HIGH_VOLTAGE.get().isEquippedBy(p))) continue;
                grouped.computeIfAbsent(owner, p -> new ArrayList<>()).add(bullet);
            }
        }

        Map<Player, List<BulletEntity>> spent = new LinkedHashMap<>();
        if (impacts != null) {
            for (var bullet : impacts.keySet()) {
                // Surviving piercing and bouncing rounds already have a live path below.
                if (!bullet.isRemoved() || !(bullet.getOwner() instanceof Player owner)
                        || !owner.isAlive() || owner.isSpectator() || owner.level() != level) continue;
                spent.computeIfAbsent(owner, ignored -> new ArrayList<>()).add(bullet);
                grouped.computeIfAbsent(owner, ignored -> new ArrayList<>());
            }
        }

        long now = level.getGameTime();
        Set<UUID> hadArcsThisTick = new HashSet<>();

        for (var entry : grouped.entrySet()) {
            Player owner = entry.getKey();
            List<BulletEntity> bullets = entry.getValue();

            List<Edge> edges = bullets.size() >= 2
                    ? buildChains(level, bullets, rangeSqr, maxLinks)
                    : List.of();

            int[] compSizes = componentSizes(bullets, edges);
            List<ArcPacket.Link> links = new ArrayList<>(edges.size());
            for (Edge edge : edges) {
                links.add(new ArcPacket.Link(edge.a.getId(), edge.b.getId(), edge.a.position(), edge.b.position()));
            }

            List<ArcPacket.Shock> shocks = new ArrayList<>();
            if (dmgScale > 0 && shockRadius > 0) {
                var cooldowns = SHOCK_COOLDOWN.computeIfAbsent(owner.getUUID(), k -> new HashMap<>());
                long retention = Math.max(200L, arcInterval.count() + 20L);
                cooldowns.values().removeIf(last -> now - last > retention);
                Map<LivingEntity, List<Contact>> contacts = new LinkedHashMap<>();
                for (int i = 0; i < bullets.size(); i++) {
                    BulletEntity bullet = bullets.get(i);
                    Vec3 end = bullet.position();
                    Vec3 start = new Vec3(bullet.xOld, bullet.yOld, bullet.zOld);
                    // Reject teleports, but retain the path of genuinely fast projectiles.
                    if (start.lengthSqr() < 1e-6 || start.distanceToSqr(end) >
                            Math.max(100, bullet.getDeltaMovement().lengthSqr() * 1.25)) start = end;
                    collect(level, owner, bullet, start, end, Math.min(compSizes[i], maxScale), shockRadius, contacts);
                }
                for (var bullet : spent.getOrDefault(owner, List.of())) {
                    Segment segment = impacts.get(bullet);
                    collect(level, owner, bullet, segment.from, segment.to, 1, shockRadius, contacts);
                }
                double resonance = Resonance.bonus(owner);
                contacts.forEach((target, hits) -> discharge(level, owner, target, hits, now, cooldowns,
                        dmgScale, maxScale, resonance, links, shocks));
            }

            if (links.isEmpty() && shocks.isEmpty()) continue;
            hadArcsThisTick.add(owner.getUUID());
            sendArcs(owner, links, shocks);
        }

        // Clear arcs on clients for players whose chains ended this tick.
        for (ServerPlayer player : level.players()) {
            UUID id = player.getUUID();
            if (!hadArcsThisTick.contains(id) && ACTIVE_SYNC.remove(id)) {
                sendArcs(player, List.of(), List.of());
            }
        }
        ACTIVE_SYNC.addAll(hadArcsThisTick);
    }

    record Edge(BulletEntity a, BulletEntity b, double distSqr) {}

    private record Candidate(int i, int j, int minId, int maxId, long distanceKey, double distSqr) {}
    private static final Comparator<Candidate> NEAREST = Comparator.comparingLong(Candidate::distanceKey)
            .thenComparingInt(Candidate::minId).thenComparingInt(Candidate::maxId);

    public static List<Edge> buildChains(ServerLevel level, List<BulletEntity> bullets, double rangeSqr, int maxLinks) {
        if (maxLinks <= 0 || bullets.size() < 2) return List.of();
        BulletEntity[] sorted = bullets.toArray(BulletEntity[]::new);
        Arrays.sort(sorted, Comparator.comparingDouble(BulletEntity::getX));
        int[] degree = new int[sorted.length];
        List<Edge> chosen = new ArrayList<>();
        int batchSize = Math.max(32, maxLinks * 4);
        Candidate cursor = null;
        // Sorted batches preserve the original greedy order, even when walls block the nearest pairs.
        while (chosen.size() < maxLinks) {
            var nearest = new PriorityQueue<Candidate>(NEAREST.reversed());
            double cutoff = rangeSqr;
            for (int i = 0; i < sorted.length; i++) {
                if (degree[i] >= 2) continue;
                var a = sorted[i];
                for (int j = i + 1; j < sorted.length; j++) {
                    var b = sorted[j];
                    double dx = b.getX() - a.getX();
                    if (dx * dx > cutoff) break;
                    if (degree[j] >= 2) continue;
                    double d2 = a.position().distanceToSqr(b.position());
                    if (d2 > cutoff || d2 <= 1e-4) continue;
                    int lo = a.getId() < b.getId() ? i : j;
                    int hi = lo == i ? j : i;
                    var c = new Candidate(lo, hi, sorted[lo].getId(), sorted[hi].getId(), Math.round(d2 * 1000), d2);
                    if (cursor != null && NEAREST.compare(c, cursor) <= 0) continue;
                    if (nearest.size() == batchSize) {
                        if (NEAREST.compare(c, nearest.element()) >= 0) continue;
                        nearest.remove();
                    }
                    nearest.add(c);
                    if (nearest.size() == batchSize) {
                        // Keep the entire rounding bucket so equal distances still break ties by entity ID.
                        cutoff = Math.min(rangeSqr, (nearest.element().distanceKey + 1) / 1000.0);
                    }
                }
            }
            var batch = nearest.toArray(Candidate[]::new);
            Arrays.sort(batch, NEAREST);
            for (var c : batch) {
                if (degree[c.i] >= 2 || degree[c.j] >= 2) continue;
                var a = sorted[c.i];
                var b = sorted[c.j];
                if (!clearSight(level, a, b)) continue;
                degree[c.i]++;
                degree[c.j]++;
                chosen.add(new Edge(a, b, c.distSqr));
                if (chosen.size() == maxLinks) return chosen;
            }
            if (batch.length < batchSize) break;
            cursor = batch[batch.length - 1];
            // Limit memory even when most pairs are obstructed.
            batchSize = Math.min(4096, batchSize * 2);
        }
        return chosen;
    }

    private static int[] componentSizes(List<BulletEntity> bullets, List<Edge> edges) {
        int n = bullets.size();
        int[] parent = new int[n];
        int[] size = new int[n];
        Map<BulletEntity, Integer> index = new IdentityHashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            parent[i] = i;
            size[i] = 1;
            index.put(bullets.get(i), i);
        }
        for (Edge edge : edges) {
            Integer ia = index.get(edge.a);
            Integer ib = index.get(edge.b);
            if (ia == null || ib == null) continue;
            int ra = find(parent, ia);
            int rb = find(parent, ib);
            if (ra == rb) continue;
            if (size[ra] < size[rb]) {
                parent[ra] = rb;
                size[rb] += size[ra];
            } else {
                parent[rb] = ra;
                size[ra] += size[rb];
            }
        }
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = size[find(parent, i)];
        }
        return out;
    }

    private static int find(int[] parent, int x) {
        while (parent[x] != x) {
            parent[x] = parent[parent[x]];
            x = parent[x];
        }
        return x;
    }

    private static boolean clearSight(ServerLevel level, BulletEntity a, BulletEntity b) {
        return level.clip(new ClipContext(a.position(), b.position(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, a)).getType() == HitResult.Type.MISS;
    }

    private static Vec3 closestPointOnSegment(Vec3 p, Vec3 a, Vec3 b) {
        Vec3 ab = b.subtract(a);
        double lenSqr = ab.lengthSqr();
        if (lenSqr < 1e-8) return a;
        double t = Math.max(0.0, Math.min(1.0, p.subtract(a).dot(ab) / lenSqr));
        return a.add(ab.scale(t));
    }

    private record Contact(BulletEntity bullet, Vec3 point, int linked) {
        double pulseDamage() {
            // Lingering fields get faster with density, so do not reapply the full volley.
            return bullet.getDamage() * (0.5 + 0.125 * (linked - 1));
        }
    }

    static int pulseInterval(int base, int linked, double resonance) {
        // Default 8/7/6/5/4 ticks. Larger custom networks cannot go below half the base.
        int ticks = (int) Math.round(base * (1 - Math.min(4, linked - 1) / 8.0));
        return Resonance.shorter(Math.max(1, ticks), resonance);
    }

    private static void collect(ServerLevel level, Player owner, BulletEntity bullet, Vec3 from, Vec3 to,
                                int linked, double radius, Map<LivingEntity, List<Contact>> contacts) {
        if (!(bullet.getDamage() > 0) || !Double.isFinite(bullet.getDamage())) return;
        AABB search = new AABB(from, to).inflate(radius + 0.5);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, search, e -> canShock(owner, e))) {
            AABB inflated = target.getBoundingBox().inflate(radius);
            if (!inflated.contains(from) && inflated.clip(from, to).isEmpty()) continue;
            Vec3 mid = target.getBoundingBox().getCenter();
            Vec3 nearest = closestPointOnSegment(mid, from, to);
            if (level.clip(new ClipContext(nearest, mid, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bullet))
                    .getType() != HitResult.Type.MISS) continue;
            contacts.computeIfAbsent(target, ignored -> new ArrayList<>()).add(new Contact(bullet, nearest, linked));
        }
    }

    private static void discharge(ServerLevel level, Player owner, LivingEntity target, List<Contact> hits,
                                  long now, Map<Integer, Long> cooldowns, double scale, int cap, double resonance,
                                  List<ArcPacket.Link> links, List<ArcPacket.Shock> shocks) {
        int id = target.getId();
        Long last = cooldowns.get(id);
        if (!target.isAlive() || last != null && last == now) return;

        // A new round contributes once per victim, even during a field's cooldown. Merge a volley
        // into one hit and sum real pellet damage instead of multiplying the strongest by its peers.
        hits.sort(Comparator.comparingDouble((Contact hit) -> hit.bullet.getDamage()).reversed());
        Contact source = null;
        double damage = 0;
        int count = 0;
        for (Contact hit : hits) {
            if (DISCHARGED.getOrDefault(hit.bullet, Set.of()).contains(id)) continue;
            if (source == null) source = hit;
            damage += hit.bullet.getDamage();
            if (++count == cap) break;
        }
        if (source == null) {
            for (Contact hit : hits) {
                if (last != null && now - last < pulseInterval(arcInterval.count(), hit.linked, resonance)) continue;
                if (hit.pulseDamage() > damage) {
                    source = hit;
                    damage = hit.pulseDamage();
                }
            }
        }
        if (source == null) return;
        Vec3 motion = target.getDeltaMovement();
        int immune = target.invulnerableTime;
        boolean hurt;
        try {
            if (immune > 0) target.invulnerableTime = 0;
            hurt = target.hurt(level.damageSources().indirectMagic(source.bullet, owner), (float) (damage * scale));
        } finally {
            target.invulnerableTime = immune;
        }
        if (!hurt) return;
        target.setDeltaMovement(motion);
        cooldowns.put(id, now);
        // Mark even the over-cap pellets so they cannot trickle out as fresh volleys next tick.
        for (Contact hit : hits) {
            if (!hit.bullet.isRemoved()) DISCHARGED.computeIfAbsent(hit.bullet, ignored -> new HashSet<>()).add(id);
        }
        Vec3 mid = target.getBoundingBox().getCenter();
        shocks.add(new ArcPacket.Shock(id, mid));
        links.add(new ArcPacket.Link(source.bullet.getId(), id, source.point, mid));
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mid.x, mid.y, mid.z, 4, 0.15, 0.2, 0.15, 0.08);
    }

    private static boolean canShock(Player owner, LivingEntity target) {
        if (target == owner || !target.isAlive() || !target.isPickable()) return false;
        if (Orbit.hostile(owner, target)) return true;
        return target instanceof Player other && !owner.isAlliedTo(other) && owner.canHarmPlayer(other);
    }

    private static void sendArcs(Player owner, List<ArcPacket.Link> links, List<ArcPacket.Shock> shocks) {
        if (owner instanceof ServerPlayer server && !(server instanceof FakePlayer)) {
            SweetCharmNetwork.CHANNEL.send(
                    PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> server),
                    new ArcPacket(server.getId(), links, shocks));
        }
    }
}
