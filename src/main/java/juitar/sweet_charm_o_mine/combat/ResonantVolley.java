package juitar.sweet_charm_o_mine.combat;

import lykrast.gunswithoutroses.entity.BulletEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

/** One per real trigger. Only the original rounds share it, never a ghost, fragment or replay. */
public final class ResonantVolley {
    private final boolean scope, pierce, slime, cocktail;
    private final Map<Integer, Integer> firstPellet;
    private final Set<Integer> pushed;
    private static final Map<ServerPlayer, Mix> MIXES = new WeakHashMap<>();

    ResonantVolley(boolean scope, boolean pierce, boolean slime, boolean shells, boolean cocktail) {
        this.scope = scope;
        this.pierce = pierce;
        this.slime = slime;
        this.cocktail = cocktail;
        firstPellet = shells ? new HashMap<>() : null;
        pushed = shells ? new HashSet<>() : null;
    }

    // These are properties of an individual round. A piercing pellet can touch several targets.
    public final class Impact {
        private Integer firstTarget, head;
        private boolean bounced;

        public void headshot(int target) { head = target; }
        public void bounce() { bounced = true; }

        public void hit(ServerPlayer p, BulletEntity round, LivingEntity victim) {
            if (p == victim || !p.isAlive() || p.isSpectator() || p.isAlliedTo(victim)
                    || victim.isAlliedTo(p) || Looper.isReplaying() || Resonance.bonus(p) <= 0) return;
            int id = victim.getId();
            if (scope && head != null && head == id && SNIPER_SCOPE.get().isEquippedBy(p))
                victim.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60), p);
            if (pierce && BULLET_SHELL_CHARM.get().isEquippedBy(p)) {
                if (firstTarget == null) firstTarget = id;
                else if (firstTarget != id) victim.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60), p);
            }
            if (slime && bounced && SLIME_CHARM.get().isEquippedBy(p))
                victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40), p);
            if (firstPellet != null && SHELL.get().isEquippedBy(p)) {
                Integer previous = firstPellet.putIfAbsent(id, round.getId());
                if (previous != null && previous != round.getId() && pushed.add(id)) {
                    Vec3 v = round.getDeltaMovement();
                    if (v.horizontalDistanceSqr() > 1e-8) victim.knockback(.45, -v.x, -v.z);
                }
            }
            if (cocktail && round.getPersistentData().getBoolean(Cocktail.CONVERTED_TAG)
                    && COLORFUL_COCKTAIL.get().isEquippedBy(p) && !round.getItem().isEmpty())
                MIXES.computeIfAbsent(p, ignored -> new Mix()).add(p, round.getItem().getItem());
        }
    }

    private static final class Mix {
        private final Map<Item, Long> recent = new HashMap<>();
        private long ready;

        void add(ServerPlayer p, Item ammo) {
            long now = p.level().getGameTime();
            if (now < ready) return;
            recent.values().removeIf(t -> now - t >= 100);
            recent.put(ammo, now);
            if (recent.size() < 3) return;
            recent.clear();
            ready = now + 100;
            p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60));
        }
    }
}
