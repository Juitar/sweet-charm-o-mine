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
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.*;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.HELLS_BELL;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.PORTABLE_HIGH_VOLTAGE;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class HighVoltage {
    private static final Set<UUID> ACTIVE_SYNC = new HashSet<>();
    private static final Map<UUID, Map<Integer, Long>> SHOCK_COOLDOWN = new HashMap<>();

    private HighVoltage() {}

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
        for (var entity : level.getAllEntities()) {
            if (!(entity instanceof BulletEntity bullet) || bullet.isRemoved() || !bullet.isAlive()) continue;
            if (!(bullet.getOwner() instanceof Player owner) || !owner.isAlive() || owner.isSpectator()) continue;
            if (!PORTABLE_HIGH_VOLTAGE.get().isEquippedBy(owner)) continue;
            grouped.computeIfAbsent(owner, p -> new ArrayList<>()).add(bullet);
        }

        long now = level.getGameTime();
        Set<UUID> hadArcsThisTick = new HashSet<>();

        for (var entry : grouped.entrySet()) {
            Player owner = entry.getKey();
            List<BulletEntity> bullets = entry.getValue();
            if (bullets.isEmpty()) continue;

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
                int interval = Resonance.shorter(owner, arcInterval.count());
                Map<Integer, Long> cooldowns = SHOCK_COOLDOWN.computeIfAbsent(owner.getUUID(), k -> new HashMap<>());
                long retention = Math.max(200L, interval + 20L);
                cooldowns.values().removeIf(last -> now - last > retention);
                Integer[] order = new Integer[bullets.size()];
                for (int i = 0; i < order.length; i++) order[i] = i;
                if (order.length > 1) {
                    Arrays.sort(order, (a, b) -> Double.compare(
                            bullets.get(b).getDamage() * Math.min(compSizes[b], maxScale),
                            bullets.get(a).getDamage() * Math.min(compSizes[a], maxScale)));
                }
                for (int idx : order) {
                    int linked = Math.min(compSizes[idx], maxScale);
                    zapNearBulletPath(level, owner, bullets.get(idx), linked, shockRadius,
                            dmgScale, interval, now, cooldowns, links, shocks);
                }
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

    private record Edge(BulletEntity a, BulletEntity b, double distSqr) {}

    public static List<Edge> buildChains(ServerLevel level, List<BulletEntity> bullets, double rangeSqr, int maxLinks) {
        int n = bullets.size();
        record Candidate(int i, int j, int minId, int maxId, double distSqr) {}
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            BulletEntity bi = bullets.get(i);
            Vec3 pi = bi.position();
            int idI = bi.getId();
            for (int j = i + 1; j < n; j++) {
                BulletEntity bj = bullets.get(j);
                double d2 = pi.distanceToSqr(bj.position());
                if (d2 <= rangeSqr && d2 > 1e-4) {
                    int idJ = bj.getId();
                    if (idI <= idJ) {
                        candidates.add(new Candidate(i, j, idI, idJ, d2));
                    } else {
                        candidates.add(new Candidate(j, i, idJ, idI, d2));
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingLong((Candidate c) -> Math.round(c.distSqr * 1000.0D))
                .thenComparingInt(Candidate::minId)
                .thenComparingInt(Candidate::maxId));
        int[] degree = new int[n];
        List<Edge> chosen = new ArrayList<>();
        for (Candidate c : candidates) {
            if (chosen.size() >= maxLinks) break;
            if (degree[c.i] >= 2 || degree[c.j] >= 2) continue;
            BulletEntity a = bullets.get(c.i);
            BulletEntity b = bullets.get(c.j);
            if (!clearSight(level, a, b)) continue;
            degree[c.i]++;
            degree[c.j]++;
            chosen.add(new Edge(a, b, c.distSqr));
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

    private static void zapNearBulletPath(ServerLevel level, Player owner, BulletEntity bullet, int linkedBullets,
                                          double shockRadius, double dmgScale, int interval, long now,
                                          Map<Integer, Long> cooldowns, List<ArcPacket.Link> links,
                                          List<ArcPacket.Shock> shocks) {
        Vec3 p1 = bullet.position();
        Vec3 p0 = new Vec3(bullet.xOld, bullet.yOld, bullet.zOld);
        if (p0.lengthSqr() < 1e-6 || p0.distanceToSqr(p1) > 100.0) {
            p0 = p1;
        }
        AABB search = new AABB(p0, p1).inflate(shockRadius + 0.5D);
        float damage = (float) (bullet.getDamage() * dmgScale * linkedBullets);
        if (damage <= 0) return;

        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, search, e -> canShock(owner, e))) {
            AABB inflated = target.getBoundingBox().inflate(shockRadius);
            if (!inflated.contains(p0) && inflated.clip(p0, p1).isEmpty()) continue;

            Vec3 mid = target.getBoundingBox().getCenter();
            Vec3 nearest = closestPointOnSegment(mid, p0, p1);
            if (level.clip(new ClipContext(nearest, mid,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, bullet)).getType() != HitResult.Type.MISS) {
                continue;
            }
            Long last = cooldowns.get(target.getId());
            if (last != null && now - last < interval) continue;
            cooldowns.put(target.getId(), now);

            Vec3 prevMotion = target.getDeltaMovement();
            int prevInvuln = target.invulnerableTime;
            if (prevInvuln > 0 && !HELLS_BELL.get().isEquippedBy(owner)) target.invulnerableTime = 0;
            boolean hurt = target.hurt(level.damageSources().indirectMagic(bullet, owner), damage);
            if (hurt) {
                target.setDeltaMovement(prevMotion);
                shocks.add(new ArcPacket.Shock(target.getId(), mid));
                links.add(new ArcPacket.Link(bullet.getId(), target.getId(), nearest, mid));
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mid.x, mid.y, mid.z, 4, 0.15, 0.2, 0.15, 0.08);
            } else {
                target.invulnerableTime = prevInvuln;
            }
        }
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
