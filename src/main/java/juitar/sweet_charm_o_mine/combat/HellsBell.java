package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.config.CombatConfig;
import juitar.sweet_charm_o_mine.network.BellPacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.Map;
import java.util.WeakHashMap;

import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.HELLS_BELL;

/** The target keeps one fixed window per attacker, including across saves and chunk unloads. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class HellsBell {
    public static final ResourceKey<DamageType> TOLL =
            ResourceKey.create(Registries.DAMAGE_TYPE, SweetCharm.resource("hells_bell"));
    public static final int TOLL_RED = 0xFF3B4A;
    private static final double FORK_DELAY = 1.66;
    private static final double FORK_DAMAGE = 1.06;
    private static final String KEY = "scomHellsBell";
    private static final Map<ServerPlayer, Long> LAST_SOUND = new WeakHashMap<>();

    private HellsBell() {}

    public interface Settlement {
        void sweetCharm$settleBell(DamageSource source, float amount);
    }

    /** Only the health write is deferred. Forge and the victim have already resolved this hit. */
    public static void applyHealth(LivingEntity target, DamageSource source, float remaining) {
        float amount = target.getHealth() - remaining;
        if (!(source.getEntity() instanceof ServerPlayer owner) || owner == target || !target.isAlive()
                || !(amount > 0) || !Float.isFinite(amount) || source.is(TOLL) || source.is(Arpeggio.DEFERRED)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !HELLS_BELL.get().isEquippedBy(owner)) {
            target.setHealth(remaining);
            return;
        }

        long now = target.level().getGameTime();
        var data = target.getPersistentData();
        var pending = data.getList(KEY, Tag.TAG_COMPOUND);
        CompoundTag window = null;
        for (int i = 0; i < pending.size(); i++) {
            var entry = pending.getCompound(i);
            // A hit on the boundary may arrive before the victim's tick has paid the old window.
            if (entry.getBoolean("Final") && entry.getLong("Due") > now
                    && owner.getUUID().equals(entry.getUUID("Owner"))) {
                window = entry;
                break;
            }
        }
        if (window == null) {
            window = new CompoundTag();
            window.putUUID("Owner", owner.getUUID());
            window.putBoolean("Final", true);
            int duration = CombatConfig.bellDelay.count();
            // Lock both bonuses on the first hit, including across a gear swap or a chunk reload.
            if (Resonance.bonus(owner) > 0) {
                duration = (int) Math.round(duration * FORK_DELAY);
                window.putBoolean("Resonant", true);
            }
            window.putInt("Duration", duration);
            window.putLong("Due", now + duration);
            pending.add(window);
            data.put(KEY, pending);
        }
        window.putDouble("Amount", window.getDouble("Amount") + amount);
        // Coalesce a whole shotgun volley into one visual update at the target's next tick.
        window.putBoolean("Changed", true);
    }

    @SubscribeEvent
    public static void tick(LivingEvent.LivingTickEvent event) {
        LivingEntity target = event.getEntity();
        if (!(target.level() instanceof ServerLevel level)) return;
        var data = target.getPersistentData();
        if (!data.contains(KEY)) return;
        var pending = data.getList(KEY, Tag.TAG_COMPOUND);
        long now = level.getGameTime();
        for (int i = 0; i < pending.size() && target.isAlive();) {
            var entry = pending.getCompound(i);
            long due = entry.getLong("Due");
            if (due > now) {
                if (entry.getBoolean("Changed")) {
                    entry.remove("Changed");
                    var owner = level.getServer().getPlayerList().getPlayer(entry.getUUID("Owner"));
                    if (owner != null && owner.level() == level) {
                        int remaining = (int) (due - now);
                        int duration = Math.max(remaining, entry.getInt("Duration"));
                        SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> owner),
                                new BellPacket(target.getId(), due, duration, remaining, entry.getFloat("Amount")));
                    }
                }
                i++;
                continue;
            }
            pending.remove(i);
            var owner = level.getServer().getPlayerList().getPlayer(entry.getUUID("Owner"));
            double multiplier = entry.getBoolean("Resonant") ? FORK_DAMAGE : 1;
            float total = (float) Math.min(entry.getDouble("Amount") * multiplier, Float.MAX_VALUE);
            if (total > 0) toll(level, target, owner, total, due, entry.getBoolean("Final"));
        }
        if (pending.isEmpty() || !target.isAlive()) data.remove(KEY);
    }

    private static void toll(ServerLevel level, LivingEntity target, ServerPlayer owner, float amount, long due, boolean resolved) {
        var type = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TOLL);
        // Keep kill credit without pretending the player swung again or a projectile hit twice.
        var source = new DamageSource(type, null, owner);
        if (resolved) {
            if (target.isSpectator() || target instanceof Player player && player.getAbilities().invulnerable) return;
            ((Settlement) target).sweetCharm$settleBell(source, amount);
        } else if (!target.hurt(source, amount)) {
            // Only pre-upgrade saves contain raw damage that still needs mitigation.
            return;
        }
        long now = level.getGameTime();
        if (owner != null) {
            // A sound can be shared by nearby tolls, but each target needs its own impact.
            if (owner.level() == level) {
                SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> owner),
                        new BellPacket(target.getId(), due, 0, 0, amount));
            }
            if (now - LAST_SOUND.getOrDefault(owner, -10L) < 4) return;
            LAST_SOUND.put(owner, now);
        }
        level.playSound(null, target.getX(), target.getY(.5), target.getZ(),
                SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, .52F, .58F);
    }
}
