package juitar.sweet_charm_o_mine.combat;

import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.music.Backline;
import juitar.sweet_charm_o_mine.music.SongChange;
import juitar.sweet_charm_o_mine.network.Arrangement;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.network.BandInput;
import juitar.sweet_charm_o_mine.network.BandPacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import lykrast.gunswithoutroses.entity.BulletEntity;
import lykrast.gunswithoutroses.item.BurstGunItem;
import lykrast.gunswithoutroses.item.ChargeGunItem;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.*;

import static juitar.sweet_charm_o_mine.config.CombatConfig.*;
import static juitar.sweet_charm_o_mine.network.BandCue.Kind.*;
import static juitar.sweet_charm_o_mine.registry.SweetCharmItems.*;

/** Authoritative inputs, timing and sustained technique state. A client cannot award a hit or submit its own timestamp. */
@Mod.EventBusSubscriber(modid = SweetCharm.MODID)
public final class Performance {
    private static final Map<ServerPlayer, Performance> ACTIVE = new WeakHashMap<>();
    private final ResourceKey<Level> dimension;
    private final int seed;
    private final long opened;
    private Backline score;
    private SongChange backing;
    private final Set<Long> paid = new LinkedHashSet<>();
    private final List<Wave> waves = new ArrayList<>();
    private final Shred shred = new Shred();
    private record Wave(Vec3 target, int step, double scale, boolean field) {}
    private Groove clock;
    private InteractionHand lead;
    private Item leadItem, partner;
    private Technique technique = Technique.NONE, harmony = Technique.NONE;
    private Groove.Mode mode = Groove.Mode.TAP;
    private boolean good, heavy;
    private double delay;
    private long pressed = -1000, sustain = -1, grade = -1000, lastShot = -1000, started, lastBend = -1000;
    private long lastShred = -1000, bendShot = -1000, pendingBend = -1;
    private record Swing(long tick, int target, ItemStack weapon, boolean charged) {}
    private Swing swing;
    private DuetInput duet;
    private boolean untimedShot;
    private int charge, power;
    private BandPacket sent;
    private BandVolley custom;

    private Performance(ServerPlayer p) {
        dimension = p.level().dimension();
        seed = p.getRandom().nextInt();
        opened = p.level().getGameTime();
    }

    public static int root(ServerPlayer p) {
        Performance s = ACTIVE.get(p);
        Arrangement choice = Arrangement.of(p);
        if (choice.chord() != Backline.Chord.AUTO || s == null) return choice.chord().semitones;
        var song = s.backing.at(p.level().getGameTime());
        if (s.score == null || song != s.score.song()) s.score = new Backline(s.seed, song, voice -> {});
        long start = s.clock == null ? s.opened : s.clock.start();
        return s.score.root(p.level().getGameTime() - start);
    }

    public static void clear(Player p) {
        if (p instanceof ServerPlayer player) ACTIVE.remove(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        Solo.clear(event.getEntity());
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.player instanceof ServerPlayer p) update(p);
    }

    private static Performance get(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator()) return null;
        // Only the loadout drives the conductor. An offhand volley is not a weapon swap.
        InteractionHand hand = Technique.leadHand(p);
        ItemStack stack = p.getItemInHand(hand);
        boolean hasGun = stack.getItem() instanceof GunItem;
        Item second = Technique.paired(p) ? p.getOffhandItem().getItem() : null;
        boolean pick = DUNLOP_PICK.get().isEquippedBy(p);
        boolean metronome = GROOVE.get().isEquippedBy(p);
        boolean melee = metronome && !hasGun && MeleeRhythm.weapon(stack);
        boolean shield = metronome && !hasGun && (MeleeRhythm.shield(stack) || MeleeRhythm.shield(p.getOffhandItem()));
        boolean groove = metronome && (hasGun || melee || shield);
        if (!groove && !pick && !(hasGun && (Technique.continuous(stack)
                || second != null && Technique.continuous(p.getOffhandItem())) && LOOPER_PEDAL.get().isEquippedBy(p))
                && Arpeggio.state(p).getLong("End") == 0) return null;
        Performance s = ACTIVE.get(p);
        if (s == null || s.dimension != p.level().dimension()) {
            s = new Performance(p);
            ACTIVE.put(p, s);
        }
        long now = p.level().getGameTime();
        Technique weapon = Technique.of(stack);
        Technique t = pick ? weapon : Technique.NONE;
        Technique other = pick && second != null ? Technique.of(p.getOffhandItem()) : Technique.NONE;
        boolean alternate = groove && second != null && Technique.alternatePicking(stack, p.getOffhandItem());
        if (!pick) {
            s.charge = s.power = 0;
            s.shred.reset();
        }
        if (s.lead != hand || s.leadItem != stack.getItem() || s.partner != second || t != s.technique || other != s.harmony
                || groove != (s.clock != null) || alternate != (s.mode == Groove.Mode.ALTERNATE)) {
            s.lead = hand;
            s.leadItem = stack.getItem();
            s.partner = second;
            s.technique = t;
            s.harmony = other;
            // Identical items share one vanilla ItemCooldowns entry. Sustained,
            // charged and burst guns must keep their own start/stop-use sequence.
            boolean pair = second != null && second != s.leadItem;
            s.duet = groove && pair && !alternate && Technique.instant(stack) && Technique.instant(p.getOffhandItem())
                    ? new DuetInput() : null;
            if (alternate) s.mode = Groove.Mode.ALTERNATE;
            else if (s.duet == null && (pair || hasGun && Technique.continuous(stack))) s.mode = Groove.Mode.SUSTAIN;
            else s.mode = Groove.Mode.TAP;
            s.resetInput();
            s.lastShot = s.lastShred = -1000;
            s.shred.observe(s.shredStack(p));
        }
        if (groove) {
            s.delay = melee ? p.getCurrentItemAttackStrengthDelay() : Technique.delay(p, stack);
            int spacing = melee ? MeleeRhythm.interval(s.delay) : s.mode.interval(s.delay);
            int window = grooveWindow.count() + Resonance.extraWindow(p);
            if (s.clock == null) s.clock = new Groove(now, spacing, window);
            if (!MeleeRhythm.shield(p.getUseItem())) s.clock.releaseGuard();
            if (s.duet != null) {
                s.clock.pair(now, s.delay, Technique.delay(p, p.getOffhandItem()), window);
                long previous = s.clock.readyAt();
                s.clock.fitPair(Math.max(ready(p, s.leadItem, previous, now),
                        ready(p, s.partner, previous, now)), s.untimedShot);
            } else {
                s.clock.retime(now, spacing, window);
                if (hasGun && s.mode == Groove.Mode.TAP) s.fitCooldown(p, now);
                if (melee && !(shield && MeleeRhythm.guardAvailable(p))) {
                    s.clock.fitSwing(now + MeleeRhythm.recovery(p));
                }
            }
        } else {
            s.clock = null;
            s.resetInput();
        }
        var desired = Arrangement.of(p).song().resolve(weapon);
        s.backing = s.backing == null ? SongChange.settled(desired) : s.backing.select(desired, now, s.clock);
        return s;
    }

    private void resetInput() {
        if (clock != null) clock.resetWeapon();
        swing = null;
        pressed = lastBend = bendShot = -1000;
        sustain = pendingBend = -1;
        untimedShot = false;
        heavy = false;
    }

    private boolean holds(Technique style) {
        return technique == style || harmony == style;
    }

    private boolean equipped(ServerPlayer p, ItemStack stack) {
        return p.getItemInHand(lead).is(leadItem) && (partner == null ? !Technique.paired(p) : p.getOffhandItem().is(partner))
                && (stack.is(leadItem) || partner != null && stack.is(partner));
    }

    private ItemStack shredStack(ServerPlayer p) {
        return technique != Technique.SHRED && harmony == Technique.SHRED ? p.getOffhandItem() : p.getItemInHand(lead);
    }

    private void fitCooldown(ServerPlayer p, long now) {
        long boundary = ready(p, leadItem, clock.readyAt(), now);
        if (lastShot >= clock.start() && grade == lastShot && good) clock.recoverUntil(boundary, p.latency);
        else clock.deferUntil(boundary, lastShot >= clock.start());
    }

    private static long ready(ServerPlayer p, Item item, long previous, long now) {
        var cooldowns = p.getCooldowns();
        // Keep a calibrated cue in place on its expiry tick. A shortened or extended
        // cooldown invalidates the cached boundary, including magazine and scope effects.
        if (!cooldowns.isOnCooldown(item)) return Math.min(previous, now);
        long remaining = previous - now;
        if (remaining > 0 && cooldowns.getCooldownPercent(item, remaining) <= 0
                && cooldowns.getCooldownPercent(item, remaining - 1) > 0) return previous;
        return now + cooldownTicks(p, item);
    }

    /** Read the actual item timer, including fractional-delay rounding and external modifiers. */
    public static int cooldownTicks(Player p, Item item) {
        var cooldowns = p.getCooldowns();
        if (!cooldowns.isOnCooldown(item)) return 0;
        int low = 0, high = Groove.BAR;
        while (high < (1L << 20) && cooldowns.getCooldownPercent(item, high) > 0) high *= 2;
        while (low + 1 < high) {
            int mid = (low + high) / 2;
            if (cooldowns.getCooldownPercent(item, mid) > 0) low = mid;
            else high = mid;
        }
        return high;
    }

    /** Vanilla syncs this exact duration to the shooter after the server confirms a shot. */
    public static int shotCooldown(Player player, ItemStack stack, int delay) {
        if (!(player instanceof ServerPlayer p)) return delay;
        Performance s = ACTIVE.get(p);
        return s == null || s.duet == null ? delay : s.duet.cooldown(stack, p.level().getGameTime(), delay);
    }

    public static void beginUse(ServerPlayer p, ItemStack stack) {
        Performance s = ACTIVE.get(p);
        if (s != null && s.duet != null) s.duet.use(p, stack, p.level().getGameTime());
    }

    public static void finishUse(ServerPlayer p, ItemStack stack, boolean consumed) {
        Performance s = ACTIVE.get(p);
        if (s != null && s.duet != null) s.duet.finish(p, stack, consumed);
    }

    public static void update(ServerPlayer p) {
        Arpeggio.update(p);
        Performance s = get(p);
        if (s == null) {
            if (ACTIVE.remove(p) != null) send(p, BandPacket.OFF);
            return;
        }
        long now = p.level().getGameTime();
        if (s.custom != null) {
            s.custom.finish(p);
            s.custom = null;
        }
        // Apply after the bullet's LivingDamageEvent has committed the original damage.
        if (!s.waves.isEmpty()) {
            var waves = List.copyOf(s.waves);
            s.waves.clear();
            for (Wave w : waves) Solo.chord(p.serverLevel(), p, w.target, w.scale, w.step, w.field, false);
        }
        if (s.holds(Technique.SHRED)) s.shred.gestures(p, s.shredStack(p), s);
        s.shred.finish(p, now);
        BandPacket packet = s.snapshot(p);
        if (!packet.equals(s.sent)) {
            send(p, packet);
            s.sent = packet;
        }
    }

    private static void send(ServerPlayer p, BandPacket packet) {
        if (!(p instanceof FakePlayer)) SweetCharmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                new BandPacket.Sync(p.level().getGameTime(), packet));
    }

    public static BandPacket state(ServerPlayer p) {
        Performance s = ACTIVE.get(p);
        return s == null ? BandPacket.OFF : s.snapshot(p);
    }

    private BandPacket snapshot(ServerPlayer p) {
        var debt = Arpeggio.state(p);
        long now = p.level().getGameTime();
        int spin = holds(Technique.SHRED) && now - lastShred <= 6 ? Shred.spin(shredStack(p), now - started) : 0;
        // Keep one Pick indicator. A charged dash must be accessible from either hand.
        Technique shown = holds(Technique.SWEEP) && charge > 0 ? Technique.SWEEP
                : spin > 0 ? Technique.SHRED
                : holds(Technique.ARPEGGIO) && debt.getLong("Cooldown") > now ? Technique.ARPEGGIO
                : holds(Technique.POWER_CHORD) && power > 0 ? Technique.POWER_CHORD : technique;
        boolean sweep = shown == Technique.SWEEP;
        return new BandPacket(clock == null ? 0 : clock.start(), seed, clock == null ? -1 : clock.level(),
                clock == null ? 0 : clock.next(), clock == null ? 0 : clock.spacing(), clock == null ? 0 : clock.window(),
                mode, shown,
                sweep ? charge : power, sweep ? sweepHits.count() : pickHitsPerChord.count(),
                debt.getFloat("Debt"), debt.getFloat("Full"), debt.getLong("End"), debt.getLong("Cooldown"),
                debt.contains("CooldownTicks") ? debt.getInt("CooldownTicks") : pickCooldownTicks.count(),
                grade, good, spin, backing, clock == null ? null : clock.duet(),
                clock == null ? 0 : clock.readyAt(), clock == null ? 0 : clock.correction());
    }

    public static void input(ServerPlayer p, BandInput input) {
        if (p == null || !(p.getItemInHand(Technique.leadHand(p)).getItem() instanceof GunItem)) return;
        Performance s = get(p);
        if (s == null) return;
        long now = p.level().getGameTime();
        switch (input.action()) {
            case PRESS -> {
                if (s.clock == null || s.mode != Groove.Mode.TAP) return;
                if (s.duet != null) s.duet.press(p, now);
                else s.pressed = !p.getCooldowns().isOnCooldown(s.leadItem) ? now : -1000;
            }
            case BEND -> {
                if (s.clock == null || s.mode == Groove.Mode.TAP || now - s.lastBend < 3) return;
                if (s.partner != null) {
                    // Instant guns never enter startUsingItem. A pair of slow weapons may
                    // still be cooling on the next pulse. Never require a shot they can't fire.
                    boolean bothCooling = s.mode == Groove.Mode.SUSTAIN && s.lastShot >= s.clock.start()
                            && p.getCooldowns().isOnCooldown(s.leadItem)
                            && p.getCooldowns().isOnCooldown(s.partner);
                    if (!bothCooling && (s.lastShot <= s.bendShot || now - s.lastShot > s.clock.spacing() + s.clock.window())) {
                        if (s.clock.inTime(now)) s.pendingBend = s.clock.next();
                        return;
                    }
                } else if (!p.isUsingItem() || !p.getUseItem().is(s.leadItem)
                        || now - s.lastShot > Math.max(6, Math.ceil(s.delay) + 2)) return;
                s.bend(p, now);
            }
            case DASH -> s.dash(p, input.forward(), input.left());
        }
    }

    private void bend(ServerPlayer p, long now) {
        pendingBend = -1;
        lastBend = now;
        bendShot = lastShot;
        long slot = clock.next();
        if (!gesture(p)) return;
        var stroke = Groove.downstroke(slot - clock.start()) ? DOWNSTROKE : UPSTROKE;
        BandCue.local(p, mode == Groove.Mode.ALTERNATE ? stroke : BEND, clock.level());
    }

    boolean gesture(ServerPlayer p) {
        if (clock == null) return false;
        long now = p.level().getGameTime();
        long slot = clock.next();
        boolean accent = clock.accent();
        if (!grade(now)) {
            sustain = -1;
            return false;
        }
        sustain = slot + clock.spacing();
        heavy = accent;
        return true;
    }

    private boolean grade(long now) {
        grade = now;
        return good = clock.play(now);
    }

    static double damageFactor(int stage, boolean accent) {
        return 1 + grooveBase.fraction() + stage * grooveStep.fraction()
                + (accent ? grooveAccent.fraction() : 0);
    }

    // Reserve up to five points for the tap, four for streaks and one for the downbeat.
    private static double duetBonus(int stage, boolean accent) {
        return 1 + Math.min(.05, grooveBase.fraction() / 2)
                + stage * Math.min(.01, grooveStep.fraction() / 5)
                + (accent ? Math.min(.01, grooveAccent.fraction() / 30) : 0);
    }

    static void swing(ServerPlayer p, LivingEntity target) {
        Performance s = get(p);
        if (s == null || s.clock == null) return;
        // Forge fires AttackEntityEvent before vanilla resets the strength ticker.
        s.swing = new Swing(p.level().getGameTime(), target.getId(), p.getMainHandItem(), MeleeRhythm.charged(p));
    }

    static double strike(ServerPlayer p, LivingEntity target) {
        Performance s = ACTIVE.get(p);
        long now = p.level().getGameTime();
        if (s == null || s.clock == null || s.swing == null || s.swing.tick != now
                || s.swing.target != target.getId() || s.swing.weapon != p.getMainHandItem()) return 1;
        boolean charged = s.swing.charged;
        s.swing = null;
        if (!charged) {
            s.clock.miss();
            s.grade = now;
            s.good = false;
            return 1;
        }
        int stage = s.clock.level();
        boolean accent = s.clock.accent();
        if (!s.grade(now)) return 1;
        BandCue.local(p, SHOT, stage);
        if (accent) BandCue.local(p, ACCENT, stage);
        return damageFactor(stage, accent);
    }

    static void raise(ServerPlayer p) {
        Performance s = get(p);
        if (s != null && s.clock != null) s.clock.raiseGuard(p.level().getGameTime());
    }

    static void block(ServerPlayer p) {
        Performance s = get(p);
        if (s == null || s.clock == null) return;
        long now = p.level().getGameTime();
        boolean accent = s.clock.accent();
        if (!s.clock.block(now)) return;
        s.grade = now;
        s.good = true;
        BandCue.local(p, SHOT, s.clock.level());
        if (accent) BandCue.local(p, ACCENT, s.clock.level());
    }

    private boolean pending(long now, ItemStack stack) {
        int window = leadItem instanceof ChargeGunItem charge ? charge.getChargeTime(stack) + 3 : 3;
        return now - pressed <= window;
    }

    private boolean pendingDuet(long now) {
        return partner != null && pendingBend == clock.next() && clock.inTime(now);
    }

    public static boolean saveAmmo(LivingEntity shooter, ItemStack stack) {
        if (!(shooter instanceof ServerPlayer p) || ShotEffects.isBonusShot() || Looper.isReplaying()) return false;
        Performance s = ACTIVE.get(p);
        if (s == null || s.clock == null || !s.equipped(p, stack) || s.clock.level() < 3 || !GROOVE.get().isEquippedBy(p)) return false;
        long now = p.level().getGameTime();
        boolean timed = s.duet != null ? s.duet.matches(s.clock, stack, now)
                : now < s.sustain || s.pendingDuet(now)
                || s.mode == Groove.Mode.TAP && s.pending(now, stack) && s.clock.inTime(now);
        return timed && p.getRandom().nextDouble() < grooveSave.fraction();
    }

    public static double activeSpread(LivingEntity shooter, ItemStack stack) {
        if (!(shooter instanceof ServerPlayer p)) return 1;
        Performance s = ACTIVE.get(p);
        return s != null && s.clock != null && s.equipped(p, stack) && s.clock.level() >= 2
                && p.level().getGameTime() < s.sustain ? 1 - grooveSpread.fraction() : 1;
    }

    static BandVolley begin(ServerPlayer p, ItemStack stack) {
        if (ShotEffects.isBonusShot() || Looper.isReplaying() || !(stack.getItem() instanceof GunItem)) return null;
        Performance s = get(p);
        if (s != null && !s.equipped(p, stack)) s = null;
        boolean loop = LOOPER_PEDAL.get().isEquippedBy(p);
        if (s == null && !loop) return null;
        long now = p.level().getGameTime();
        boolean timed = false, accent = false;
        int stage = 0;
        double wait = 1;
        Technique style = s == null ? Technique.NONE : stack.is(s.leadItem) ? s.technique : s.harmony;
        if (s != null) {
            if (style == Technique.SHRED) {
                if (now - s.lastShred > 8) s.started = now;
                s.lastShred = now;
            }
            s.lastShot = now;
            if (s.clock != null) {
                if (s.pendingDuet(now)) s.bend(p, now);
                stage = s.clock.level();
                timed = now < s.sustain;
                if (s.duet != null) {
                    var hit = s.duet.reply(stack, now);
                    if (hit == null && s.duet.matches(s.clock, stack, now)) {
                        accent = s.clock.accent();
                        if (s.grade(now)) {
                            hit = s.duet.confirm(p, s.clock, stage, duetBonus(stage, accent), s.delay);
                            BandCue.local(p, SHOT, stage);
                        }
                    }
                    timed = hit != null;
                    s.untimedShot = !timed;
                    if (timed) {
                        stage = hit.stage();
                        wait = hit.multiplier();
                    } else {
                        s.grade = now;
                        s.good = false;
                        s.clock.miss();
                    }
                } else if (s.mode == Groove.Mode.TAP && s.pending(now, stack)) {
                    s.pressed = -1000;
                    accent = s.clock.accent();
                    timed = s.grade(now);
                    if (timed && s.leadItem instanceof BurstGunItem burst) s.sustain = now + burst.getUseDuration(stack) + 1;
                    if (timed) BandCue.local(p, SHOT, stage);
                } else if (s.mode != Groove.Mode.TAP) {
                    accent = timed && s.heavy;
                    s.heavy = false;
                }
                if (s.mode == Groove.Mode.TAP && s.duet == null) wait = Groove.compensation(s.delay, s.clock.spacing(), grooveWait.fraction());
                if (timed && accent) BandCue.local(p, ACCENT, stage);
            }
        }
        boolean record = loop && style != Technique.POWER_CHORD && style != Technique.SHRED
                && (style != Technique.ARPEGGIO || Arpeggio.state(p).getLong("End") <= now);
        double multiplier = s != null && s.duet != null ? wait : wait * damageFactor(stage, accent);
        return new BandVolley(now, style, timed, stage, multiplier, record);
    }

    // Some data-pack-compatible Gatlings bypass GunItem.shoot and spawn a group directly at their muzzle.
    public static void customBullet(ServerPlayer p, BulletEntity b) {
        ItemStack stack = p.isUsingItem() ? p.getUseItem() : p.getItemInHand(Technique.leadHand(p));
        if (Technique.of(stack) != Technique.SHRED || b.distanceToSqr(p) > 9 || b.tickCount > 0
                || ShotEffects.isBonusShot() || Looper.isReplaying() || b.getPersistentData().contains(BandVolley.ID)) return;
        var tag = stack.getTag();
        if ((!p.isUsingItem() || !p.getUseItem().is(stack.getItem()))
                && (tag == null || tag.getInt("PowerShotBurstLeft") <= 0 && tag.getInt("PowerShotCooldown") < 150)) return;
        Performance s = get(p);
        if (s == null) return;
        if (s.custom == null || s.custom.tick != p.level().getGameTime()) {
            if (s.custom != null) s.custom.finish(p);
            s.custom = begin(p, stack);
        }
        if (s.custom != null) s.custom.apply(b);
    }

    public static void hit(ServerPlayer p, Projectile b, LivingEntity target, float damage) {
        var tag = b.getPersistentData();
        if (!tag.contains(BandVolley.ID) || tag.contains("scomGhostScale") || Looper.isReplaying()
                || target == p || !p.isAlive() || p.isSpectator() || p.isAlliedTo(target) || !(damage > 0)
                || !DUNLOP_PICK.get().isEquippedBy(p)) return;
        Performance s = ACTIVE.get(p);
        if (s == null) return;
        int code = tag.getByte(BandVolley.STYLE);
        if (code <= 0 || code >= Technique.values().length) return;
        Technique style = Technique.values()[code];
        boolean onBeat = tag.getBoolean(BandVolley.TIMED);
        if (style == Technique.SHRED) {
            s.shred.add(p, target, damage, onBeat);
            return;
        }
        if (!s.paid.add(tag.getLong(BandVolley.ID))) return;
        if (s.paid.size() > 256) s.paid.remove(s.paid.iterator().next());
        switch (style) {
            case POWER_CHORD -> {
                int every = pickHitsPerChord.count();
                int step = every <= 0 ? 1 : ++s.power;
                boolean field = every > 0 && step >= every;
                if (field) s.power = 0;
                s.waves.add(new Wave(target.getBoundingBox().getCenter(), step, onBeat ? 1.5 : 1, field));
            }
            case SWEEP -> s.charge(p);
            case ARPEGGIO -> {
                long end = Arpeggio.state(p).getLong("End");
                if (end > 0 && tag.getLong(BandVolley.TIME) >= end - Arpeggio.DURATION) {
                    Arpeggio.recover(p, onBeat ? 2 : 1, false);
                }
            }
            default -> {}
        }
    }

    static void graze(ServerPlayer p) {
        Performance s = get(p);
        if (s != null && s.holds(Technique.SWEEP)) {
            s.charge(p);
            if (Resonance.bonus(p) > 0) s.charge(p);
        }
    }

    private void charge(ServerPlayer p) {
        if (charge < sweepHits.count() && ++charge >= sweepHits.count()) BandCue.local(p, READY, 0);
    }

    public static boolean canAirDash(Player p) {
        return p.isAlive() && !p.isSpectator() && !p.onGround() && !p.isPassenger() && !p.isSleeping()
                && !p.getAbilities().flying && !p.isFallFlying() && !p.onClimbable()
                && !p.isInWaterOrBubble() && !p.isInLava();
    }

    // The owner receives the accepted direction in the dash cue. A full vanilla velocity packet
    // would overwrite the client's current vertical velocity with the server's older value.
    public static void applyDash(Player p, Vec3 direction) {
        Vec3 motion = direction.normalize().scale(1.35);
        p.setDeltaMovement(motion.x, p.getDeltaMovement().y, motion.z);
    }

    private void dash(ServerPlayer p, int forward, int left) {
        if (!holds(Technique.SWEEP) || charge < sweepHits.count() || !canAirDash(p)) return;
        charge = 0;
        Vec3 facing = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 dir = facing.scale(Integer.signum(forward)).add(facing.z * Integer.signum(left), 0, -facing.x * Integer.signum(left));
        if (dir.lengthSqr() < .001) dir = facing;
        dir = dir.normalize();
        applyDash(p, dir);
        boolean timed = clock != null && clock.nearBeat(p.level().getGameTime());
        BandCue.send(p, DASH, p.getEyePosition(), p.getEyePosition().add(dir.scale(4)), timed ? 1 : 0, false);
        if (timed) Solo.notes(p, 3, sweepDamage.get(), false, false);
    }
}
