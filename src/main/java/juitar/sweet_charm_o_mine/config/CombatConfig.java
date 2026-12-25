package juitar.sweet_charm_o_mine.config;

import juitar.sweet_charm_o_mine.SweetCharm;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** One definition drives TOML validation, Cloth fields, server snapshots and tooltips. */
public final class CombatConfig {
    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    private static final List<Setting> SETTINGS = new ArrayList<>();
    private static volatile double[] remote;

    public static final class Setting {
        public final String group, key;
        public final double min, max, initial;
        public final boolean integer;
        private final int index;
        private final ForgeConfigSpec.ConfigValue<? extends Number> value;

        private Setting(String group, String key, double initial, double min, double max, boolean integer, String hint) {
            this.group = group;
            this.key = key;
            this.initial = initial;
            this.min = min;
            this.max = max;
            this.integer = integer;
            index = SETTINGS.size();
            BUILDER.push(group).comment(hint);
            value = integer ? BUILDER.defineInRange(key, (int) initial, (int) min, (int) max)
                    : BUILDER.defineInRange(key, initial, min, max);
            BUILDER.pop();
            SETTINGS.add(this);
        }

        public double get() {
            double[] server = remote;
            return server == null ? local() : server[index];
        }

        private double local() {
            return SPEC.isLoaded() ? value.get().doubleValue() : initial;
        }

        public int count() { return (int) get(); }
        public double fraction() { return get() / 100.0; }

        public void set(double number) {
            if (remote != null || !Double.isFinite(number) || number < min || number > max) return;
            if (value instanceof ForgeConfigSpec.IntValue i) i.set((int) number);
            else if (value instanceof ForgeConfigSpec.DoubleValue d) d.set(number);
        }
    }

    public static final Setting gearSlots = new Setting("gear", "gearSlots", 4, 1, 32, true,
            "Number of Gear slots before external modifiers. Reducing this returns items from removed slots via Curios.");
    public static final Setting maxHops = new Setting("slime_charm", "maxHops", 8, 0, 20, true,
            "Floors, walls and ceilings share this limit. Entering orbit refills it once. Zero disables bouncing and added gravity.");
    public static final Setting hopLift = new Setting("slime_charm", "hopLift", 24, 1, 100, false,
            "Upward speed on ground impact (% of launch speed). Walls and ceilings reflect the incoming velocity.");
    public static final Setting captureRange = new Setting("ender_halo", "captureRange", 12, 2, 96, false,
            "Capture a surviving projectile this many blocks from its owner. Full rings let shots continue.");
    public static final Setting orbitCapacity = new Setting("ender_halo", "orbitCapacity", 12, 1, 32, true,
            "Maximum number of live orbiting rounds per player.");
    public static final Setting orbitRadius = new Setting("ender_halo", "orbitRadius", 2, 0.75, 6, false,
            "Radius of the horizontal ring (blocks).");
    public static final Setting orbitPeriod = new Setting("ender_halo", "orbitPeriod", 40, 10, 200, true,
            "Ticks per full rotation. Each projectile is spent on contact with a hostile creature.");
    public static final Setting soloGrazeBase = new Setting("dunlop_pick", "soloGrazeBase", 1, 0, 100, false,
            "Minimum Solo chance (%) at the edge of a near miss. Limited by soloGrazeMax.");
    public static final Setting soloBudget = new Setting("dunlop_pick", "soloBudget", 40, 1, 400, true,
            "Solo shot budget (ticks). Divide by the actual fire delay to get bonus shots. Fractional shots are rolled once.");
    public static final Setting soloMax = new Setting("dunlop_pick", "soloMax", 12, 1, 100, true,
            "Maximum bonus shots. Limits a single Solo. Bonus shots use normal ammo and durability.");
    public static final Setting soloInterval = new Setting("dunlop_pick", "soloInterval", 1, 1, 20, true,
            "Bonus shot spacing (ticks). Tracks your aim. Switching weapons or removing the pick ends the Solo.");
    public static final Setting soloGrazeMax = new Setting("dunlop_pick", "soloGrazeMax", 12, 0, 100, false,
            "Highest Solo chance (%) for a close, dangerous miss. Zero disables Solo.");
    public static final Setting soloGrazeRadius = new Setting("dunlop_pick", "soloGrazeRadius", 1.5, 0.1, 6, false,
            "Maximum distance in blocks from a hostile shot to the player hitbox, or beyond melee reach.");
    public static final Setting soloDangerDamage = new Setting("dunlop_pick", "soloDangerDamage", 16, 1, 200, false,
            "Estimated damage in health points that gives the maximum danger multiplier.");
    public static final Setting soloVolleyTicks = new Setting("dunlop_pick", "soloVolleyTicks", 6, 1, 40, true,
            "Near misses from the same attacker share a single roll for this many ticks.");
    public static final Setting pelletFactor = new Setting("shotgun_shells", "pelletFactor", 2, 1, 8, true,
            "Projectile count multiplier. Multiplies non-shotgun projectiles before the magazine bonus.");
    public static final Setting pelletDamage = new Setting("shotgun_shells", "pelletDamage", 60, 0, 300, false,
            "Damage per projectile (%). Affects every projectile of a non-shotgun volley. 100 keeps original damage.");
    public static final Setting shotgunExtra = new Setting("shotgun_shells", "shotgunExtra", 2, 0, 32, true,
            "Extra shotgun pellets. Tagged shotguns only gain pellets and keep full damage.");
    public static final Setting fuse = new Setting("gunpowder_bag", "fuse", 20, 1, 200, true,
            "Initial fuse (ticks). Time from first hit to detonation. 20 ticks is about one second.");
    public static final Setting fuseExtension = new Setting("gunpowder_bag", "fuseExtension", 4, 0, 100, true,
            "Added fuse per hit (ticks). Only extends below maximum level. Firing at full charge cannot delay detonation.");
    public static final Setting hitsPerLevel = new Setting("gunpowder_bag", "hitsPerLevel", 2, 1, 20, true,
            "More hits per level. The first hit starts level one. Each group of additional hits adds a level.");
    public static final Setting maxLevel = new Setting("gunpowder_bag", "maxLevel", 4, 1, 10, true,
            "Maximum charge level. Maximum level from hits. Burning can exceed this level.");
    public static final Setting baseDamage = new Setting("gunpowder_bag", "baseDamage", 4, 0, 200, false,
            "Level one damage. Damage at the center in health points. Falls off with distance.");
    public static final Setting damageStep = new Setting("gunpowder_bag", "damageStep", 2, 0, 100, false,
            "Damage per level. Extra damage at the center for each level above one.");
    public static final Setting baseRadius = new Setting("gunpowder_bag", "baseRadius", 2, 0.5, 16, false,
            "Level one radius (blocks). Affects nearby creatures and charges without destroying blocks.");
    public static final Setting radiusStep = new Setting("gunpowder_bag", "radiusStep", 1, 0, 4, false,
            "Radius per level (blocks). Additional radius for each level above one.");
    public static final Setting fireLevels = new Setting("gunpowder_bag", "fireLevels", 1, 0, 5, true,
            "Extra levels on fire. Checks for fire from any source at detonation.");
    public static final Setting fireRepeats = new Setting("gunpowder_bag", "fireRepeats", 1, 0, 5, true,
            "Extra blasts on fire. Number of additional blasts after a burning target detonates.");
    public static final Setting repeatDelay = new Setting("gunpowder_bag", "repeatDelay", 4, 1, 60, true,
            "Repeat delay (ticks). Extra blasts occur at the original detonation point.");
    public static final Setting burnSeconds = new Setting("tobacco_pipe", "burnSeconds", 4, 0, 60, true,
            "Ignition duration (seconds). Zero disables ignition but keeps the bonus against burning targets.");
    public static final Setting burnBonus = new Setting("tobacco_pipe", "burnBonus", 20, 0, 300, false,
            "Bonus against burning targets (%). Applies to damage dealt by the wearer, including bullets, melee and powder blasts.");
    public static final Setting pierceCount = new Setting("bullet_shell_charm", "pierceCount", 3, 0, 24, true,
            "Additional targets. Number of creatures a projectile can pass through. Blocks stop it.");
    public static final Setting pierceBonus = new Setting("bullet_shell_charm", "pierceBonus", 30, 0, 300, false,
            "Bonus per penetration (%). Adds a fraction of initial damage for each prior target. No bonus on the first hit.");
    public static final Setting saveChance = new Setting("magazine", "saveChance", 20, 0, 100, false,
            "Independent saving chance (%). Combines with gun, attribute and enchantment savings. A saved shot adds matching projectiles.");
    public static final Setting saveLimit = new Setting("magazine", "saveLimit", 85, 0, 99, false,
            "Final saving cap (%). Applies only with the magazine equipped. Ordinary ammo always has a chance to be spent.");
    public static final Setting savedExtra = new Setting("magazine", "savedExtra", 1, 0, 8, true,
            "Projectiles per saved shot. Once per saved shot. Extra projectiles cannot trigger savings or advance the belt.");
    public static final Setting headshot = new Setting("sniper_scope", "headshot", 1.5, 1, 10, false,
            "Base headshot multiplier. Applies to guns lacking headshots, even while hip firing. Set to 1 to disable.");
    public static final Setting headshotExtra = new Setting("sniper_scope", "headshotExtra", 0.25, 0, 5, false,
            "Native headshot bonus. Added to the existing multiplier, e.g. 2.0 + 0.25.");
    public static final Setting delayPenalty = new Setting("sniper_scope", "delayPenalty", 20, 0, 300, false,
            "Fire delay increase (%). Scales fire delay proportionally. Burst weapons adjust the delay between bursts.");
    public static final Setting watchCooldownSeconds = new Setting("ghost_pocket_watch", "watchCooldownSeconds", 20, 0, 3600, true,
            "Seconds to charge when equipped and after ghost time ends. Ready until the next shot.");
    public static final Setting watchDurationSeconds = new Setting("ghost_pocket_watch", "watchDurationSeconds", 8, 1, 3600, true,
            "Seconds of ghost fire starting with the triggering volley. Separate from the cooldown.");
    public static final Setting watchDamage = new Setting("ghost_pocket_watch", "watchDamage", 35, 1, 100, false,
            "Ghost projectile damage as a percentage of the original projectile damage.");
    public static final Setting sinkerRange = new Setting("lead_sinker", "sinkerRange", 14, 1, 96, false,
            "Maximum path length in blocks, including bounces. Replaces the Ender Halo capture distance for these rounds.");
    public static final Setting sinkerSpeed = new Setting("lead_sinker", "sinkerSpeed", 25, 1, 100, false,
            "Percentage of launch speed retained by each projectile. Does not change firing delay.");
    public static final Setting sinkerDamageBonus = new Setting("lead_sinker", "sinkerDamageBonus", 30, 0, 300, false,
            "Bonus projectile damage (%). Applied once at launch, before ghost shots are copied.");
    public static final Setting reserveCapacity = new Setting("cowboy_hat", "reserveCapacity", 5, 1, 20, true,
            "Maximum firing cooldowns banked per held gun. Each shot still uses the gun's normal ammo rules.");
    public static final Setting reservePause = new Setting("cowboy_hat", "reservePause", 8, 0, 200, true,
            "Ticks to pause reserve progress after each shot. Partially earned progress is kept.");
    public static final ForgeConfigSpec SPEC = BUILDER.build();
    public static final List<Setting> ALL = List.copyOf(SETTINGS);

    public static void register() {
        String file = SweetCharm.MODID + "-common.toml";
        try {
            migrateSections(FMLPaths.CONFIGDIR.get().resolve(file));
        } catch (IOException e) {
            SweetCharm.LOG.warn("Could not migrate accessory settings in {}", file, e);
        }
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, SPEC, file);
    }

    // Rename the generated TOML header before Forge corrects unknown sections to defaults.
    static void migrateSections(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return;
        String text = Files.readString(file);
        String updated = renameSection(text, "satellite", "ender_halo");
        updated = renameSection(updated, "gunslingers_pocket_watch", "ghost_pocket_watch");
        if (updated.equals(text)) return;
        Path temp = Files.createTempFile(file.getParent(), "sweet-charm-", ".tmp");
        try {
            Files.writeString(temp, updated);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static String renameSection(String text, String from, String to) {
        if (Pattern.compile("(?m)^\\h*\\[" + to + "\\]").matcher(text).find()) return text;
        return text.replaceFirst("(?m)^(\\h*)\\[" + from + "\\](?=\\h*(?:#.*)?$)", "$1[" + to + "]");
    }

    public static double[] snapshot() {
        return ALL.stream().mapToDouble(Setting::local).toArray();
    }

    public static void setRemote(double[] values) { remote = values; }
    public static boolean isRemote() { return remote != null; }
    private CombatConfig() {}
}
