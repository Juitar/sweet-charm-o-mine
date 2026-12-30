package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.network.SlimeRecoilPacket;
import juitar.sweet_charm_o_mine.registry.SweetCharmEffects;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.entity.PiercingBulletEntity;
import lykrast.gunswithoutroses.item.GunItem;
import lykrast.gunswithoutroses.registry.GWRAttributes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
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
    private static final TagKey<EntityType<?>> LAUNCHER_ROUNDS = TagKey.create(Registries.ENTITY_TYPE,
            SweetCharm.resource("launcher_rounds"));
    private static final ThreadLocal<ShotEffects> CURRENT = new ThreadLocal<>();
    private static final ThreadLocal<Map<Player, Double>> REMAINDERS = ThreadLocal.withInitial(WeakHashMap::new);
    private static final ThreadLocal<Integer> BONUS_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final Map<Player, Boolean> MAGAZINE_DURABILITY_SAVE = new WeakHashMap<>();
    private static final Map<Player, Boolean> MAGAZINE_COOLDOWN_SAVE = new WeakHashMap<>();
    private static final Map<ServerPlayer, ItemStack> SAVED_ONCE = new WeakHashMap<>();

    private final Player player;
    private final GunItem gun;
    private final ItemStack gunStack;
    private final boolean shells, shotgun, scope, pipe, powder, pierce, slime, enderHalo, sinker, spurs, gildedCoin, cocktail;
    private final boolean pipeHaze;
    private final double pierceGain;
    private final List<BulletEntity> watchRounds;
    private final List<BulletEntity> spursQueue;
    private final BandVolley performance;
    private final ResonantVolley resonance;
    private int spawned;

    private ShotEffects(GunItem gun, Player player, ItemStack stack, boolean free) {
        this.player = player;
        this.gun = gun;
        this.gunStack = stack;
        performance = player instanceof ServerPlayer server ? Performance.begin(server, stack) : null;
        watchRounds = !player.level().isClientSide && GHOST_POCKET_WATCH.get().isEquippedBy(player) ? new ArrayList<>() : null;
        shells = SHELL.get().isEquippedBy(player);
        shotgun = stack.is(SHOTGUN);
        scope = SNIPER_SCOPE.get().isEquippedBy(player);
        pipe = TABACCO_PIPE.get().isEquippedBy(player);
        pipeHaze = player.hasEffect(SweetCharmEffects.TOBACCO_HAZE.get());
        powder = GUNPOWDER_BAG.get().isEquippedBy(player);
        pierce = BULLET_SHELL_CHARM.get().isEquippedBy(player);
        slime = SLIME_CHARM.get().isEquippedBy(player);
        enderHalo = ENDER_HALO.get().isEquippedBy(player);
        sinker = LEAD_SINKER.get().isEquippedBy(player);
        spurs = SPURS.get().isEquippedBy(player);
        gildedCoin = GILDED_COIN.get().isEquippedBy(player);
        cocktail = COLORFUL_COCKTAIL.get().isEquippedBy(player);
        boolean resonant = player instanceof ServerPlayer && (scope || pierce || slime || shells || cocktail)
                && !isBonusShot() && !Looper.isReplaying() && Resonance.bonus(player) > 0;
        pierceGain = (pierceBonus.get() + (resonant ? Resonance.PIERCE_BONUS_PERCENT : 0)) / 100.0;
        resonance = resonant && (scope || slime || shells || cocktail)
                ? new ResonantVolley(scope, slime, shells, cocktail) : null;
        spursQueue = !player.level().isClientSide && spurs ? new ArrayList<>() : null;
        if (!player.level().isClientSide && !isBonusShot()) {
            boolean magSave = free && !player.getAbilities().instabuild && MAGAZINE.get().isEquippedBy(player);
            if (magSave) {
                MAGAZINE_DURABILITY_SAVE.put(player, Boolean.TRUE);
                MAGAZINE_COOLDOWN_SAVE.put(player, Boolean.TRUE);
            } else {
                MAGAZINE_DURABILITY_SAVE.remove(player);
                MAGAZINE_COOLDOWN_SAVE.remove(player);
            }
        }
    }

    public static void runBonus(Runnable action) {
        BONUS_DEPTH.set(BONUS_DEPTH.get() + 1);
        try {
            action.run();
        } finally {
            int next = BONUS_DEPTH.get() - 1;
            if (next <= 0) BONUS_DEPTH.remove();
            else BONUS_DEPTH.set(next);
        }
    }

    public static boolean isBonusShot() {
        return BONUS_DEPTH.get() > 0;
    }

    public static boolean consumeMagazineDurabilitySave(Player player) {
        return Boolean.TRUE.equals(MAGAZINE_DURABILITY_SAVE.remove(player));
    }

    public static double consumeMagazineCooldownFactor(Player player) {
        if (Boolean.TRUE.equals(MAGAZINE_COOLDOWN_SAVE.remove(player))) {
            return Math.max(0.1D, 1.0D - Resonance.stronger(player, magazineCooldownReduction.fraction()));
        }
        return 1.0D;
    }

    public static void volley(Player player, ItemStack stack, boolean free, Runnable shoot) {
        GunItem gun = stack.getItem() instanceof GunItem g ? g : null;
        volley(gun, player.level(), player, stack, ItemStack.EMPTY, free, shoot);
    }

    public static void volley(GunItem gun, Level level, Player player, ItemStack stack, ItemStack ammo,
                              boolean free, Runnable shoot) {
        ShotEffects previous = CURRENT.get();
        ShotEffects shot = new ShotEffects(gun, player, stack, free);
        CURRENT.set(shot);
        try {
            shoot.run();
        } finally {
            if (previous == null) CURRENT.remove();
            else CURRENT.set(previous);
        }
        if (shot.performance != null && shot.spawned > 0) shot.performance.finish((ServerPlayer) player);
        if (shot.spawned > 0 && !isBonusShot() && !Looper.isReplaying() && player instanceof ServerPlayer server) {
            SlimeRecoilPacket.onVolley(server);
            ItemStack previousSave = SAVED_ONCE.remove(server);
            if (free && MAGAZINE_COOLDOWN_SAVE.containsKey(player) && Resonance.bonus(server) > 0
                    && (saveChance.get() > 0 || magazineCooldownReduction.get() > 0)) {
                if (previousSave != stack) SAVED_ONCE.put(server, stack);
                else if (stack.isDamaged()) stack.setDamageValue(stack.getDamageValue() - 1);
                Resonance.savedShot(server);
            }
        }
        if (gun != null && shot.spawned > 0 && shot.spurs) {
            Spurs.applyRecoil(gun, player, stack, ammo);
        }
        if (shot.watchRounds != null) PocketWatch.mirror(player, stack, shot.watchRounds, shot.spurs);
        if (shot.spursQueue != null) Spurs.flush(player, shot.spursQueue);
    }

    public static double spread(LivingEntity shooter, ItemStack stack) {
        ShotEffects shot = CURRENT.get();
        if (shot != null && shot.player == shooter) return shot.performance == null ? 1 : shot.performance.spread;
        return Performance.activeSpread(shooter, stack);
    }

    public static int count(LivingEntity shooter, int original) {
        ShotEffects shot = CURRENT.get();
        if (shot == null || shooter != shot.player) return original;
        return CombatMath.projectiles(original, shot.shotgun, shot.shells ? pelletFactor.count() : 1,
                shot.shells ? shotgunExtra.count() : 0, 0);
    }

    public static double saveRate(GunItem gun, ItemStack stack, Player player) {
        double cost = player.getAttribute(GWRAttributes.chanceUseAmmo.get()) == null ? 1
                : player.getAttributeValue(GWRAttributes.chanceUseAmmo.get());
        double bonus = Math.min(1, Resonance.stronger(player, saveChance.fraction()));
        return CombatMath.saving(gun.getInverseChanceFreeShot(stack), cost, bonus, saveLimit.fraction());
    }

    public static double delayFactor(LivingEntity shooter) {
        return SNIPER_SCOPE.get().isEquippedBy(shooter) ? 1 + delayPenalty.fraction() * (1 - Resonance.bonus(shooter)) : 1;
    }

    // Carry fractional ticks across actual cooldowns instead of rounding fast guns up or down every shot.
    public static int cooldown(Player player, int original) {
        double factor = delayFactor(player) * consumeMagazineCooldownFactor(player);
        if (factor == 1) return original;
        Map<Player, Double> carry = REMAINDERS.get();
        double delay = original * factor + carry.getOrDefault(player, 0.0);
        int ticks = (int) Math.floor(delay + 1e-8);
        carry.put(player, delay - ticks);
        return ticks;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void projectile(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!(event.getEntity() instanceof BulletEntity bullet)) {
            if (!event.loadedFromDisk() && event.getEntity() instanceof AbstractArrow round
                    && round.getType().is(LAUNCHER_ROUNDS) && round.getOwner() instanceof ServerPlayer owner
                    && !round.getPersistentData().contains(BandVolley.ID)) {
                // A launcher may create an arrow-backed core after its firing animation. Leave ordinary arrows alone.
                var shot = CURRENT.get();
                BandVolley volley = shot != null && shot.player == owner ? shot.performance
                        : Performance.begin(owner, owner.getMainHandItem());
                if (volley != null) {
                    volley.apply(round);
                    if (shot != null && shot.player == owner) shot.spawned++;
                    else volley.finish(owner);
                }
            }
            return;
        }
        var data = bullet.getPersistentData();
        if (data.contains("scomFlightLeft")) {
            ((FlightRange) bullet).sweetCharm$setFlightRange(data.getDouble("scomFlightLeft"));
        }
        if (data.contains(Cocktail.SCALE_TAG) && bullet instanceof BulletScale scaled) {
            scaled.sweetCharm$setVisualScale(Cocktail.sizeScale(bullet));
        }
        if (event.loadedFromDisk() || !(bullet.getOwner() instanceof Player owner)) return;
        ShotEffects shot = CURRENT.get();
        boolean shrapnel = Spurs.isShrapnel(bullet);

        // Colorful Cocktail converts every player BulletEntity once (never touching ObsidianCoreEntity/AbstractArrow).
        if (!shrapnel && !data.getBoolean(Cocktail.CONVERTED_TAG) && !data.contains("scomGhostScale")
                && !data.contains("scomFlightLeft") && COLORFUL_COCKTAIL.get().isEquippedBy(owner)) {
            GunItem gun = shot != null && owner == shot.player ? shot.gun : null;
            ItemStack gunStack = shot != null && owner == shot.player ? shot.gunStack : ItemStack.EMPTY;
            BulletEntity converted = Cocktail.convert((ServerLevel) event.getLevel(), owner, bullet, gun, gunStack);
            if (converted != null) {
                event.setCanceled(true);
                bullet.discard();
                event.getLevel().addFreshEntity(converted);
                return;
            }
        }

        if (shrapnel || shot == null || owner != shot.player || data.contains("scomGhostScale")
                || data.contains("scomFlightLeft")) {
            if (shot == null && owner instanceof ServerPlayer server && !shrapnel
                    && !data.contains("scomGhostScale") && !data.contains("scomFlightLeft")) {
                Performance.customBullet(server, bullet);
            }
            // Impact-spawned diamond fragments fly naturally as projectiles.
            if (!shrapnel && !bullet.isRemoved() && SPURS.get().isEquippedBy(owner)) {
                event.setCanceled(true);
                Spurs.resolveHitscan(owner, bullet);
            }
            return;
        }

        shot.spawned++;
        if (shot.resonance != null)
            ((BulletHitAccess) bullet).sweetCharm$bindImpact(shot.resonance.new Impact());
        if (shot.pipeHaze && pipeBuffDamageBonus.get() > 0) {
            bullet.setDamage(bullet.getDamage() * (1.0 + pipeBuffDamageBonus.fraction()));
        }
        if (shot.watchRounds != null) shot.watchRounds.add(bullet);
        if (shot.gildedCoin) GildedCoin.apply(bullet, shot.player);

        if (shot.spurs) {
            // Spurs turns bullets into hitscan: keep Lead Sinker's damage & range limit, skip all trajectory warps.
            if (shot.sinker) {
                bullet.setDamage(bullet.getDamage() * (1 + sinkerDamageBonus.fraction()));
                bullet.getPersistentData().putDouble("scomSinkerHitscanRange", sinkerRange.get());
            }
        } else {
            if (shot.slime && maxHops.count() > 0 && !bullet.noPhysics) {
                // Preserve aim, but decouple the arc from weapon speed and the incoming fall.
                bullet.setDeltaMovement(FlightRange.clip(bullet.getDeltaMovement(), hopSpeed.get()));
                bullet.getPersistentData().putInt("scomBounces", maxHops.count());
                bullet.getPersistentData().putFloat("scomHopLift", (float) (2.5 * hopLift.fraction()));
                SlimeBounces.register(shot.player, bullet);
            }
            if (shot.sinker) {
                bullet.setDamage(bullet.getDamage() * (1 + sinkerDamageBonus.fraction()));
                bullet.setDeltaMovement(bullet.getDeltaMovement().scale(sinkerSpeed.fraction()));
                ((FlightRange) bullet).sweetCharm$setFlightRange(sinkerRange.get());
            }
            if (shot.enderHalo) {
                bullet.getPersistentData().putBoolean("scomEnderHalo", true);
            }
        }

        if (shot.shells && !shot.shotgun) bullet.setDamage(bullet.getDamage() * pelletDamage.fraction());
        if (shot.performance != null) shot.performance.apply(bullet);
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
            bullet.getPersistentData().putDouble("scomGain", bullet.getDamage() * shot.pierceGain);
        }

        if (shot.spursQueue != null) {
            // Keep the gun's fully converted object, but never publish an already-spent projectile.
            event.setCanceled(true);
            shot.spursQueue.add(bullet);
        }
    }
}
