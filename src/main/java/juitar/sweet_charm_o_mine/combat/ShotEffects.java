package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.entity.PiercingBulletEntity;
import lykrast.gunswithoutroses.item.GunItem;
import lykrast.gunswithoutroses.registry.GWRAttributes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class ShotEffects {
    private static final TagKey<Item> SHOTGUN = TagKey.create(Registries.ITEM, new ResourceLocation("gunswithoutroses", "gun/shotgun"));
    private static final ThreadLocal<ShotEffects> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<Map<Player, Double>> REMAINDERS = ThreadLocal.withInitial(WeakHashMap::new);
    private final Player player;
    private final boolean shells, shotgun, scope, pipe, powder, pierce, slime, enderHalo, sinker;
    private final int saved;
    private final List<BulletEntity> watchRounds;

    private ShotEffects(Player player, ItemStack stack, boolean free) {
        this.player = player;
        watchRounds = !player.level().isClientSide && GHOST_POCKET_WATCH.get().isEquippedBy(player) ? new ArrayList<>() : null;
        shells = SHELL.get().isEquippedBy(player);
        shotgun = stack.is(SHOTGUN);
        scope = SNIPER_SCOPE.get().isEquippedBy(player);
        pipe = TABACCO_PIPE.get().isEquippedBy(player);
        powder = GUNPOWDER_BAG.get().isEquippedBy(player);
        pierce = BULLET_SHELL_CHARM.get().isEquippedBy(player);
        slime = SLIME_CHARM.get().isEquippedBy(player);
        enderHalo = ENDER_HALO.get().isEquippedBy(player);
        sinker = LEAD_SINKER.get().isEquippedBy(player);
        saved = free && !player.getAbilities().instabuild && MAGAZINE.get().isEquippedBy(player) ? savedExtra.count() : 0;
    }

    public static void volley(Player player, ItemStack gun, boolean free, Runnable shoot) {
        ShotEffects previous = CURRENT.get();
        ShotEffects shot = new ShotEffects(player, gun, free);
        CURRENT.set(shot);
        try {
            shoot.run();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
        if (shot.watchRounds != null) PocketWatch.mirror(player, gun, shot.watchRounds);
        Solo.onFire(player, gun);
    }

    public static int count(LivingEntity shooter, int original) {
        ShotEffects shot = CURRENT.get();
        if (shot == null || shooter != shot.player) return original;
        return CombatMath.projectiles(original, shot.shotgun, shot.shells ? pelletFactor.count() : 1,
                shot.shells ? shotgunExtra.count() : 0, shot.saved);
    }

    public static double saveRate(GunItem gun, ItemStack stack, Player player) {
        double cost = player.getAttribute(GWRAttributes.chanceUseAmmo.get()) == null ? 1
                : player.getAttributeValue(GWRAttributes.chanceUseAmmo.get());
        return CombatMath.saving(gun.getInverseChanceFreeShot(stack), cost, saveChance.fraction(), saveLimit.fraction());
    }

    public static double delayFactor(LivingEntity shooter) {
        return SNIPER_SCOPE.get().isEquippedBy(shooter) ? 1 + delayPenalty.fraction() : 1;
    }

    // Carry fractional ticks across actual cooldowns instead of rounding fast guns up or down every shot.
    public static int cooldown(Player player, int original) {
        double factor = delayFactor(player);
        if (factor == 1) return original;
        Map<Player, Double> carry = REMAINDERS.get();
        double delay = original * factor + carry.getOrDefault(player, 0.0);
        int ticks = (int) Math.floor(delay + 1e-8);
        carry.put(player, delay - ticks);
        return ticks;
    }

    @SubscribeEvent
    public static void projectile(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || !(event.getEntity() instanceof BulletEntity bullet)) return;
        // Restored rounds and watch echoes already have their launch speed and damage modifiers.
        if (bullet.getPersistentData().contains("scomFlightLeft")) {
            ((FlightRange) bullet).sweetCharm$setFlightRange(bullet.getPersistentData().getDouble("scomFlightLeft"));
            return;
        }
        ShotEffects shot = CURRENT.get();
        if (shot == null || bullet.getOwner() != shot.player || bullet.getPersistentData().contains("scomGhostScale")) return;
        if (shot.watchRounds != null) shot.watchRounds.add(bullet);
        if (shot.sinker) {
            bullet.setDamage(bullet.getDamage() * (1 + sinkerDamageBonus.fraction()));
            bullet.setDeltaMovement(bullet.getDeltaMovement().scale(sinkerSpeed.fraction()));
            ((FlightRange) bullet).sweetCharm$setFlightRange(sinkerRange.get());
        }
        if (shot.slime && maxHops.count() > 0 && !bullet.noPhysics) {
            // Sample once so falling faster never amplifies the next hop.
            float lift = (float) (bullet.getDeltaMovement().length() * hopLift.fraction());
            if (lift > 0) {
                bullet.getPersistentData().putInt("scomBounces", maxHops.count());
                bullet.getPersistentData().putFloat("scomHopLift", lift);
            }
        }
        if (shot.enderHalo) bullet.getPersistentData().putBoolean("scomEnderHalo", true);
        if (shot.shells && !shot.shotgun) bullet.setDamage(bullet.getDamage() * pelletDamage.fraction());
        if (shot.scope) bullet.setHeadshotMultiplier(CombatMath.headshot(bullet.getHeadshotMultiplier(),
                headshot.get(), headshotExtra.get()));
        if (shot.pipe && burnSeconds.count() > 0) bullet.getPersistentData().putInt("scomBurn", burnSeconds.count());
        if (shot.powder) bullet.getPersistentData().putBoolean("scomPowder", true);
        if (shot.pierce && pierceCount.count() > 0) {
            if (bullet instanceof PiercingBulletEntity piercing) {
                piercing.setPierce(piercing.getPierce() + pierceCount.count());
            } else {
                bullet.getPersistentData().putInt("scomPierce", pierceCount.count());
            }
            bullet.getPersistentData().putDouble("scomGain", bullet.getDamage() * pierceBonus.fraction());
        }
    }
}
