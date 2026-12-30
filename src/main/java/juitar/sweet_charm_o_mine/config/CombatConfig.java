package juitar.sweet_charm_o_mine.config;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.Groove;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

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
    private static final List<ListSetting> LIST_SETTINGS = new ArrayList<>();
    private static final List<BoolSetting> BOOL_SETTINGS = new ArrayList<>();
    private static volatile double[] remote;
    private static volatile List<List<String>> remoteLists;
    private static volatile boolean[] remoteBools;

    public static final class BoolSetting {
        public final String group, key;
        public final boolean initial;
        private final int index;
        private final ForgeConfigSpec.BooleanValue value;
        private volatile boolean cached;

        private BoolSetting(String group, String key, boolean initial, String hint) {
            this.group = group;
            this.key = key;
            this.initial = initial;
            this.cached = initial;
            this.index = BOOL_SETTINGS.size();
            BUILDER.push(group).comment(hint);
            value = BUILDER.define(key, initial);
            BUILDER.pop();
            BOOL_SETTINGS.add(this);
        }

        public boolean get() {
            boolean[] server = remoteBools;
            if (server != null && index < server.length) return server[index];
            return local();
        }

        private boolean local() {
            return cached;
        }

        void refreshFromSpec() {
            if (SPEC.isLoaded()) cached = value.get();
        }

        void flushToSpec() {
            if (SPEC.isLoaded()) value.set(cached);
        }

        public void set(boolean flag) {
            if (remote != null) return;
            cached = flag;
        }
    }

    public static final class ListSetting {
        public final String group, key;
        public final List<String> initial;
        private final int index;
        private final ForgeConfigSpec.ConfigValue<List<? extends String>> value;
        private volatile List<String> cached;

        private ListSetting(String group, String key, List<String> initial, String hint) {
            this.group = group;
            this.key = key;
            this.initial = List.copyOf(initial);
            this.cached = this.initial;
            this.index = LIST_SETTINGS.size();
            BUILDER.push(group).comment(hint);
            value = BUILDER.defineListAllowEmpty(key, () -> new ArrayList<>(this.initial), o -> o instanceof String);
            BUILDER.pop();
            LIST_SETTINGS.add(this);
        }

        public List<String> get() {
            var server = remoteLists;
            if (server != null && index < server.size()) return server.get(index);
            return local();
        }

        private List<String> local() {
            return cached;
        }

        void refreshFromSpec() {
            if (!SPEC.isLoaded()) return;
            List<String> out = new ArrayList<>();
            for (String entry : value.get()) {
                if (entry != null && !entry.isBlank()) out.add(entry.trim());
            }
            cached = List.copyOf(out);
        }

        void flushToSpec() {
            if (SPEC.isLoaded()) value.set(new ArrayList<>(cached));
        }

        public void set(List<String> entries) {
            if (remote != null || entries == null) return;
            List<String> cleaned = new ArrayList<>();
            for (String entry : entries) {
                if (entry != null && !entry.isBlank()) cleaned.add(entry.trim());
            }
            cached = List.copyOf(cleaned);
        }
    }

    public static final class Setting {
        public final String group, key;
        public final double min, max, initial;
        public final boolean integer;
        private final int index;
        private final ForgeConfigSpec.ConfigValue<? extends Number> value;
        private volatile double cached;

        private Setting(String group, String key, double initial, double min, double max, boolean integer, String hint) {
            this.group = group;
            this.key = key;
            this.initial = initial;
            this.min = min;
            this.max = max;
            this.integer = integer;
            this.cached = initial;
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
            return cached;
        }

        void refreshFromSpec() {
            if (SPEC.isLoaded()) cached = value.get().doubleValue();
        }

        void flushToSpec() {
            if (!SPEC.isLoaded()) return;
            if (value instanceof ForgeConfigSpec.IntValue i) i.set((int) cached);
            else if (value instanceof ForgeConfigSpec.DoubleValue d) d.set(cached);
        }

        public int count() { return (int) get(); }
        public double fraction() { return get() / 100.0; }

        public void set(double number) {
            if (remote != null || !Double.isFinite(number) || number < min || number > max) return;
            cached = integer ? (int) number : number;
        }
    }

    public static final Setting gearSlots = new Setting("gear", "gearSlots", 4, 1, 32, true,
            "Number of Gear slots before external modifiers. Reducing this returns items from removed slots via Curios.");
    public static final Setting maxHops = new Setting("slime_charm", "maxHops", 8, 0, 20, true,
            "Floors, walls and ceilings share this limit. Entering orbit refills it once. Zero disables bouncing and added gravity.");
    public static final Setting hopLift = new Setting("slime_charm", "hopLift", 24, 1, 100, false,
            "Ground lift (% of a fixed 2.5 blocks/tick reference). Each landing restores the same lift.");
    public static final Setting hopSpeed = new Setting("slime_charm", "hopSpeed", .55, .1, 3, false,
            "Maximum gummy launch speed in blocks per tick, before Lead Sinker.");
    public static final Setting maxActiveBounces = new Setting("slime_charm", "maxActiveBounces", 24, 4, 128, true,
            "Maximum active bouncing bullets per player. Oldest bouncing bullets are discarded when exceeded.");
    public static final Setting captureRange = new Setting("ender_halo", "captureRange", 32, 2, 96, false,
            "Capture a surviving projectile this many blocks from its owner. Full rings replace the oldest round (FIFO).");
    public static final Setting orbitCapacity = new Setting("ender_halo", "orbitCapacity", 12, 1, 32, true,
            "Maximum number of live orbiting rounds per player. New captures replace the oldest round.");
    public static final Setting orbitRadius = new Setting("ender_halo", "orbitRadius", 2, 0.75, 6, false,
            "Radius of the horizontal ring (blocks).");
    public static final Setting orbitPeriod = new Setting("ender_halo", "orbitPeriod", 40, 10, 200, true,
            "Ticks per full rotation. Each projectile is spent on contact with a hostile creature.");
    public static final Setting endermiteChance = new Setting("ender_halo", "endermiteChance", .1, 0, 100, false,
            "Chance (%) to spawn an endermite per successful return. Respects mob spawning and Peaceful.");
    public static final BoolSetting orbitHitFriendly = new BoolSetting("ender_halo", "orbitHitFriendly", true,
            "Allow orbiting Ender Halo rounds to hit friendly/passive entities and target dummies. Set to false to only hit hostile mobs.");
    public static final Setting pickCooldownTicks = new Setting("dunlop_pick", "pickCooldownTicks", 60, 10, 400, true,
            "Recovery in ticks after a deferred Arpeggio is settled or interrupted.");
    public static final Setting pickHitsPerChord = new Setting("dunlop_pick", "pickHitsPerChord", 4, 0, 20, true,
            "Every Nth Power Chord expands all around the player. Zero keeps all waves directional.");
    public static final Setting pickChordRadius = new Setting("dunlop_pick", "pickChordRadius", 5.5, 2, 12, false,
            "Blast radius (blocks) of the Power Chord sonic wave.");
    public static final Setting pickChordDamage = new Setting("dunlop_pick", "pickChordDamage", 8.0, 0, 100, false,
            "Armor-piercing sonic damage dealt by a Power Chord.");
    public static final BoolSetting musicHitFriendly = new BoolSetting("dunlop_pick", "musicHitFriendly", true,
            "Allow notes, harmonics, Power Chords and their Looper echoes to hit passive mobs and training dummies.");
    public static final Setting pickGrazeRadius = new Setting("dunlop_pick", "pickGrazeRadius", 1.5, 0.1, 6, false,
            "Distance for a graze to add a Sweep charge.");
    public static final Setting sweepHits = new Setting("dunlop_pick", "sweepHits", 8, 1, 64, true,
            "Distinct volleys that must hit to ready one dash. Extra hits cannot store a second dash.");
    public static final Setting sweepDamage = new Setting("dunlop_pick", "sweepDamage", 3, 0, 100, false,
            "Damage per homing note from a timed Sweep.");
    public static final Setting shredPercent = new Setting("dunlop_pick", "shredPercent", 15, 0, 100, false,
            "Percent of damage to the leading target returned as a harmonic every two beats.");
    public static final Setting bendPercent = new Setting("dunlop_pick", "bendPercent", 25, 0, 100, false,
            "Harmonic percent when the player bends on the beat.");
    public static final Setting grooveBase = new Setting("groove", "grooveBase", 10, 0, 100, false,
            "Damage bonus (%) for an on-beat attack before the band joins.");
    public static final Setting grooveStep = new Setting("groove", "grooveStep", 5, 0, 50, false,
            "Additional damage bonus (%) per instrument, up to four.");
    public static final Setting grooveSpread = new Setting("groove", "grooveSpread", 20, 0, 100, false,
            "Spread reduction (%) on timed shots from stage two.");
    public static final Setting grooveSave = new Setting("groove", "grooveSave", 15, 0, 100, false,
            "Independent ammunition saving chance (%) on timed shots from stage three.");
    public static final Setting grooveAccent = new Setting("groove", "grooveAccent", 30, 0, 200, false,
            "Additional damage (%) for a shot or melee strike on the downbeat of a full-band bar.");
    public static final Setting grooveWait = new Setting("groove", "grooveWait", 20, 0, 50, false,
            "Maximum compensation (%) for waiting on the firing grid. Never granted for automatic fire.");
    public static final Setting grooveWindow = new Setting("groove", "grooveWindow", Groove.DEFAULT_WINDOW, 1, 5, true,
            "Ticks allowed on each side of a cue before the tuning fork bonus (1 tick = 50 ms). Fast rhythms cap the window to keep an off-beat gap.");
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
            "Ignition and scorch duration (seconds). Zero disables applying burn/scorch while keeping bonus damage.");
    public static final Setting burnBonus = new Setting("tobacco_pipe", "burnBonus", 20, 0, 300, false,
            "Bonus against burning or scorched targets (%). Applies to bullets, melee and powder blasts.");
    public static final Setting pipeSmokeCooldown = new Setting("tobacco_pipe", "pipeSmokeCooldown", 10, 1, 120, true,
            "Cooldown in seconds between smoke-ring puffs when taking damage.");
    public static final Setting pipeBuffSeconds = new Setting("tobacco_pipe", "pipeBuffSeconds", 6, 1, 60, true,
            "Duration in seconds of the Pipe Haze buff after exhaling a smoke ring.");
    public static final Setting pipeHealFlat = new Setting("tobacco_pipe", "pipeHealFlat", 2.0, 0, 100, false,
            "Flat health restored (HP) when taking a puff after being damaged.");
    public static final Setting pipeHealPercent = new Setting("tobacco_pipe", "pipeHealPercent", 0.0, 0, 100, false,
            "Percentage of max health restored when taking a puff after being damaged.");
    public static final Setting pipeInaccuracyPenalty = new Setting("tobacco_pipe", "pipeInaccuracyPenalty", 3.5, 0, 25, false,
            "Extra gun inaccuracy (degrees) while Pipe Haze is active.");
    public static final Setting pipeBuffDamageBonus = new Setting("tobacco_pipe", "pipeBuffDamageBonus", 25.0, 0, 200, false,
            "Bonus bullet damage (%) while Pipe Haze is active.");
    public static final Setting pipeSmokeRadius = new Setting("tobacco_pipe", "pipeSmokeRadius", 8, 1, 32, false,
            "Distance in blocks at which a smoke puff makes pursuers lose their target.");
    public static final Setting pipeSmokeSeconds = new Setting("tobacco_pipe", "pipeSmokeSeconds", 2, 1, 10, true,
            "Seconds before affected mobs can target the wearer again. Independent of Pipe Haze.");
    public static final Setting pierceCount = new Setting("bullet_shell_charm", "pierceCount", 2, 0, 24, true,
            "Additional targets. Number of creatures a projectile can pass through. Blocks stop it.");
    public static final Setting pierceBonus = new Setting("bullet_shell_charm", "pierceBonus", 20, 0, 300, false,
            "Bonus per penetration (%). Adds a fraction of initial damage for each prior target. No bonus on the first hit.");
    public static final Setting saveChance = new Setting("magazine", "saveChance", 20, 0, 100, false,
            "Independent saving chance (%). Combines with gun, attribute and enchantment savings. Saved shots skip durability and reduce cooldown.");
    public static final Setting saveLimit = new Setting("magazine", "saveLimit", 85, 0, 99, false,
            "Final saving cap (%). Applies only with the magazine equipped. Ordinary ammo always has a chance to be spent.");
    public static final Setting magazineCooldownReduction = new Setting("magazine", "magazineCooldownReduction", 25, 0, 80, false,
            "Firing cooldown reduction (%) applied to shots that save ammo.");
    public static final Setting headshot = new Setting("sniper_scope", "headshot", 1.25, 1, 10, false,
            "Base headshot multiplier (+25% = 1.25x). Applies to guns lacking headshots, even while hip firing. Set to 1 to disable.");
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
    public static final Setting reserveCapacity = new Setting("cowboy_hat", "reserveCapacity", 3, 1, 20, true,
            "Maximum firing cooldowns banked per held gun. Each shot still uses the gun's normal ammo rules.");
    public static final Setting reservePause = new Setting("cowboy_hat", "reservePause", 8, 0, 200, true,
            "Ticks to pause reserve progress after each shot. Partially earned progress is kept.");
    public static final Setting cocktailSpeedMin = new Setting("colorful_cocktail", "cocktailSpeedMin", 60, 20, 200, false,
            "Minimum random launch speed multiplier (%) for converted bullets.");
    public static final Setting cocktailSpeedMax = new Setting("colorful_cocktail", "cocktailSpeedMax", 160, 50, 300, false,
            "Maximum random launch speed multiplier (%) for converted bullets.");
    public static final Setting cocktailSizeMin = new Setting("colorful_cocktail", "cocktailSizeMin", 50, 25, 150, false,
            "Minimum random hitbox and visual scale (%) for converted bullets.");
    public static final Setting cocktailSizeMax = new Setting("colorful_cocktail", "cocktailSizeMax", 200, 100, 400, false,
            "Maximum random hitbox and visual scale (%) for converted bullets.");
    public static final ListSetting cocktailBlacklist = new ListSetting("colorful_cocktail", "cocktailBlacklist",
            List.of("#sweet_charm_o_mine:cocktail_blacklist", "gwrexpansions:obsidian_core"),
            "Bullet item IDs or #item_tags excluded from the Colorful Cocktail random pool.");
    public static final Setting arcRange = new Setting("portable_high_voltage", "arcRange", 6, 1, 24, false,
            "Maximum distance in blocks between two live bullets to link them for bonus shock scaling.");
    public static final Setting arcShockRadius = new Setting("portable_high_voltage", "arcShockRadius", 2.2, 0.5, 6, false,
            "Small radius (blocks) around each bullet's flight path that shocks nearby hostile entities.");
    public static final Setting arcDamage = new Setting("portable_high_voltage", "arcDamage", 25, 0, 300, false,
            "Each new round contributes this percent of its damage once per target. Zero disables shocks.");
    public static final Setting arcMaxScaleBullets = new Setting("portable_high_voltage", "arcMaxScaleBullets", 5, 1, 16, true,
            "Caps fresh rounds per target per tick and linked rounds for repeat pulses.");
    public static final Setting arcInterval = new Setting("portable_high_voltage", "arcPulseInterval", 8, 1, 600, true,
            "Base ticks between repeat shocks. Five linked rounds halve this delay. New rounds shock immediately.");
    public static final Setting arcMaxLinks = new Setting("portable_high_voltage", "arcMaxLinks", 24, 1, 64, true,
            "Maximum simultaneous electric arcs per player.");
    public static final Setting spursRange = new Setting("spurs", "spursRange", 64, 8, 128, false,
            "Maximum hitscan range in blocks. Overridden by Lead Sinker's range when both are equipped.");
    public static final Setting spursRecoil = new Setting("spurs", "spursRecoil", 100, 0, 300, false,
            "Base recoil scale (%) from gun paper damage. Recovers over 10 ticks and weakens with backward speed. Cancelled while riding.");
    public static final Setting spursMaxImpulse = new Setting("spurs", "spursMaxImpulse", 1.6, 0.1, 5, false,
            "Maximum impulse per shot and speed in the recoil direction at which extra push falls to zero (blocks/tick).");
    public static final Setting coinHitboxBonus = new Setting("gilded_coin", "coinHitboxBonus", 10, 0, 200, false,
            "Extra bullet collision radius (%) for hitting targets and intercepting projectiles.");
    public static final ListSetting protectedProjectiles = new ListSetting("gilded_coin", "protectedProjectiles",
            List.of("minecraft:ender_pearl", "minecraft:experience_bottle", "minecraft:fishing_bobber",
                    "minecraft:eye_of_ender", "minecraft:area_effect_cloud", "#sweet_charm_o_mine:uninterceptable"),
            "Entity type IDs or #entity_type_tags that Gilded Coin bullets will never destroy.");
    public static final Setting looperRecordSeconds = new Setting("looper_pedal", "looperRecordSeconds", 5, 1, 60, true,
            "Recording duration in seconds. With Groove, round to whole bars.");
    public static final Setting looperCooldownSeconds = new Setting("looper_pedal", "looperCooldownSeconds", 12, 0, 3600, true,
            "Cooldown in seconds after a recorded loop finishes replaying.");
    public static final Setting looperEffectScale = new Setting("looper_pedal", "looperEffectScale", 100, 10, 300, false,
            "Replayed effect strength (%) compared to the original effect.");
    public static final Setting looperMaxEffects = new Setting("looper_pedal", "looperMaxEffects", 16, 1, 64, true,
            "Maximum number of special effects recorded during a single loop window.");
    public static final Setting looperNote = new Setting("looper_pedal", "looperNote", 25, 0, 100, false,
            "Ordinary volleys replay as a note dealing this percent of their muzzle damage.");
    public static final Setting resonanceBonus = new Setting("resonance_tuning_fork", "resonanceBonus", 20, 0, 50, false,
            "Non-stacking effect strength. Watch cooldown and blast radius use half. Zero disables secondary effects.");
    public static final Setting resonanceWindow = new Setting("resonance_tuning_fork", "resonanceWindow", 1, 0, 2, true,
            "Extra ticks on each side of a Groove input. At least one tick between targets must stay off beat.");
    public static final Setting bellDelay = new Setting("hells_bell", "bellDelay", 40, 1, 200, true,
            "Ticks from the first hit to the toll. Further hits against this target add damage without resetting the timer.");

    public static final ForgeConfigSpec SPEC = BUILDER.build();
    public static final List<Setting> ALL = List.copyOf(SETTINGS);
    public static final List<ListSetting> ALL_LISTS = List.copyOf(LIST_SETTINGS);
    public static final List<BoolSetting> ALL_BOOLS = List.copyOf(BOOL_SETTINGS);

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
        // The old per-victim lockout no longer applies to new rounds. Upgrade previous
        // 20/60-tick presets once and preserve other tuned delays under the new key.
        updated = migrateArcInterval(updated);
        if (updated.equals(text)) return;
        Path temp = Files.createTempFile(file.getParent(), "sweet-charm-", ".tmp");
        try {
            Files.writeString(temp, updated);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static String migrateArcInterval(String text) {
        var section = Pattern.compile("(?ms)^\\h*\\[portable_high_voltage\\].*?(?=^\\h*\\[|\\z)").matcher(text);
        if (!section.find() || Pattern.compile("(?m)^\\h*arcPulseInterval\\h*=").matcher(section.group()).find()) return text;
        var old = Pattern.compile("(?m)^(\\h*)arcInterval(\\h*=\\h*)([0-9]+)(?=\\h*(?:#.*)?$)").matcher(section.group());
        if (!old.find()) return text;
        String value = old.group(3);
        if (value.equals("20") || value.equals("60")) value = Integer.toString((int) arcInterval.initial);
        return text.substring(0, section.start() + old.start()) + old.group(1) + "arcPulseInterval" + old.group(2)
                + value + text.substring(section.start() + old.end());
    }

    private static String renameSection(String text, String from, String to) {
        if (Pattern.compile("(?m)^\\h*\\[" + to + "\\]").matcher(text).find()) return text;
        return text.replaceFirst("(?m)^(\\h*)\\[" + from + "\\](?=\\h*(?:#.*)?$)", "$1[" + to + "]");
    }

    public static void refresh() {
        ALL.forEach(Setting::refreshFromSpec);
        ALL_LISTS.forEach(ListSetting::refreshFromSpec);
        ALL_BOOLS.forEach(BoolSetting::refreshFromSpec);
    }

    public static void save() {
        if (remote != null || !SPEC.isLoaded()) return;
        ALL.forEach(Setting::flushToSpec);
        ALL_LISTS.forEach(ListSetting::flushToSpec);
        ALL_BOOLS.forEach(BoolSetting::flushToSpec);
        SPEC.save();
    }

    public static double[] snapshot() {
        return ALL.stream().mapToDouble(Setting::local).toArray();
    }

    public static List<List<String>> listSnapshot() {
        return ALL_LISTS.stream().map(ListSetting::local).toList();
    }

    public static boolean[] boolSnapshot() {
        boolean[] out = new boolean[ALL_BOOLS.size()];
        for (int i = 0; i < out.length; i++) out[i] = ALL_BOOLS.get(i).local();
        return out;
    }

    public static void setRemote(double[] values) {
        setRemote(values, null, null);
    }

    public static void setRemote(double[] values, List<List<String>> lists) {
        setRemote(values, lists, null);
    }

    public static void setRemote(double[] values, List<List<String>> lists, boolean[] bools) {
        remote = values;
        remoteLists = values == null ? null : lists;
        remoteBools = values == null ? null : bools;
    }

    public static boolean isRemote() { return remote != null; }

    public static boolean isCocktailBlocked(Item item) {
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        var holder = ForgeRegistries.ITEMS.getHolder(item).orElse(null);
        for (String entry : cocktailBlacklist.get()) {
            if (entry.startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(entry.substring(1));
                if (tagId != null && holder != null && holder.is(TagKey.create(Registries.ITEM, tagId))) return true;
            } else {
                ResourceLocation target = ResourceLocation.tryParse(entry);
                if (target != null && target.equals(id)) return true;
            }
        }
        return false;
    }

    public static boolean isProtectedProjectile(Entity entity) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        for (String entry : protectedProjectiles.get()) {
            if (entry.startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(entry.substring(1));
                if (tagId != null && entity.getType().is(TagKey.create(Registries.ENTITY_TYPE, tagId))) return true;
            } else {
                ResourceLocation target = ResourceLocation.tryParse(entry);
                if (target != null && target.equals(id)) return true;
            }
        }
        return false;
    }

    private CombatConfig() {}
}
