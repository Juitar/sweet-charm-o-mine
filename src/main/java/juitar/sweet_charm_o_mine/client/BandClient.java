package juitar.sweet_charm_o_mine.client;

import com.mojang.blaze3d.platform.InputConstants;
import juitar.sweet_charm_o_mine.SweetCharm;
import juitar.sweet_charm_o_mine.combat.Performance;
import juitar.sweet_charm_o_mine.combat.Technique;
import juitar.sweet_charm_o_mine.items.wearable.CombatItem;
import juitar.sweet_charm_o_mine.music.Backline;
import juitar.sweet_charm_o_mine.network.Arrangement;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.network.BandInput;
import juitar.sweet_charm_o_mine.network.BandPacket;
import juitar.sweet_charm_o_mine.network.SweetCharmNetwork;
import juitar.sweet_charm_o_mine.registry.SweetCharmItems;
import lykrast.gunswithoutroses.item.GunItem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.Locale;

import static juitar.sweet_charm_o_mine.network.BandInput.Action.*;

@Mod.EventBusSubscriber(modid = SweetCharm.MODID, value = Dist.CLIENT)
public final class BandClient {
    private static BandPacket state = BandPacket.OFF;
    private static final BeatGuide.Recovery RECOVERY = new BeatGuide.Recovery();
    private static Arrangement sent;
    private static net.minecraft.client.player.LocalPlayer performer;
    private static boolean jumpHeld;
    private static long serverSample, duetSample;
    private static int sampledAt;

    private BandClient() {}

    @SubscribeEvent
    public static void beatHint(ItemTooltipEvent event) {
        if (state.stage() < 0 || !event.getItemStack().is(SweetCharmItems.GROOVE.get())) return;
        if (state.duet() != null) {
            event.getToolTip().add(Component.translatable("tooltip.sweet_charm_o_mine.groove.duet",
                    Component.keybind("key.use"), Component.keybind(CombatItem.BEAT_KEY)).withStyle(ChatFormatting.DARK_AQUA));
        } else if (state.continuous()) {
            event.getToolTip().add(Component.translatable("tooltip.sweet_charm_o_mine.groove.beat_key",
                    Component.keybind(CombatItem.BEAT_KEY)).withStyle(ChatFormatting.DARK_AQUA));
        }
    }

    public static void receive(BandPacket.Sync sync) {
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        var packet = sync.state();
        serverSample = sync.serverTick();
        if (packet.duet() != null) {
            long measured = BeatGuide.inputTick(serverSample, 0, latency(Minecraft.getInstance()));
            boolean sameSong = state.duet() != null && state.start() == packet.start() && state.seed() == packet.seed();
            duetSample = sameSong ? BeatGuide.duetSample(duetSample + player.tickCount - sampledAt, measured) : measured;
        }
        sampledAt = player.tickCount;
        BeatHud.onPacket(state, packet);
        state = packet;
        BandAudio.snapshot(packet);
    }

    /** Count the actual half-hearts at risk, including after swapping weapons or unequipping the pick. */
    public static int heldHealth(Player player, int visibleHealth) {
        if (state.debt() <= 0 || state.riffEnd() <= 0 || player != Minecraft.getInstance().player
                || !player.isAlive() || visibleHealth != Math.ceil(player.getHealth())) return 0;
        return BandHudLayout.heldHealth(player.getHealth(), state.debt());
    }

    public static void receive(BandCue cue) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        boolean mine = mc.player.getId() == cue.owner();
        if (mine) {
            BeatHud.onCue(cue);
            LooperEffects.onCue(cue);
            if (!cue.echo() && cue.kind() == BandCue.Kind.DASH) {
                Performance.applyDash(mc.player, cue.to().subtract(cue.from()));
            }
        }
        double distance = mc.player.getEyePosition().distanceTo(cue.from());
        if (!mine && distance > 48) return;
        Waves.receive(cue, mc.level.getGameTime());
        if (mine || distance < 24) BandAudio.cue(cue, mine, mine ? 1 : .47 * (1 - distance / 24));
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload e) {
        if (!e.getLevel().isClientSide()) return;
        state = BandPacket.OFF;
        RECOVERY.clear();
        sent = null;
        performer = null;
        jumpHeld = false;
        BandAudio.clear();
        Waves.clear();
        BeatHud.clear();
    }

    private static void send(BandInput.Action action, int forward, int left) {
        SweetCharmNetwork.CHANNEL.sendToServer(new BandInput(action, forward, left));
    }

    private static boolean edge(InputConstants.Key key) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.player.isSpectator() || state.stage() < 0
                || !(mc.player.getItemInHand(Technique.leadHand(mc.player)).getItem() instanceof GunItem)) return false;
        if (!state.continuous() && mc.options.keyUse.isActiveAndMatches(key)) {
            var action = BeatUse.press(mc.player, canReply(mc));
            if (action != null) send(action, 0, 0);
            return false;
        }
        if (KeyBindings.BEAT.isActiveAndMatches(key) && canReply(mc)) {
            // Use the normal game-mode request for rotation, prediction, Forge hooks and ammo.
            var gun = mc.player.getOffhandItem();
            if (!mc.player.getCooldowns().isOnCooldown(gun.getItem()) && !mc.player.isUsingItem()) {
                send(OFF_PRESS, 0, 0);
                var result = mc.gameMode.useItem(mc.player, InteractionHand.OFF_HAND);
                if (result.shouldSwing()) mc.player.swing(InteractionHand.OFF_HAND);
            }
            return true;
        }
        if (KeyBindings.BEAT.isActiveAndMatches(key) && canBend(mc)) {
            send(BEND, 0, 0);
            return true;
        }
        return false;
    }

    // MultiPlayerGameMode sends a use packet even when local prediction returns PASS
    // for a cooling item. Filter only item use, after block and entity interaction.
    public static InteractionResult coolingUse(Player player, InteractionHand hand) {
        if (state.stage() < 0 || state.continuous()) return null;
        return BeatUse.filter(player, hand);
    }

    private static boolean canReply(Minecraft mc) {
        return state.duet() != null && mc.player != null && mc.gameMode != null && mc.screen == null
                && mc.player.isAlive() && !mc.player.isSpectator() && Technique.paired(mc.player)
                && mc.player.getMainHandItem().getItem() != mc.player.getOffhandItem().getItem()
                && Technique.instant(mc.player.getMainHandItem()) && Technique.instant(mc.player.getOffhandItem())
                && !Technique.alternatePicking(mc.player.getMainHandItem(), mc.player.getOffhandItem());
    }

    private static boolean canBend(Minecraft mc) {
        return state.stage() >= 0 && state.continuous() && mc.player != null && mc.screen == null
                && !mc.player.isSpectator() && mc.player.getItemInHand(Technique.leadHand(mc.player)).getItem() instanceof GunItem
                && (Technique.paired(mc.player) ? mc.options.keyUse.isDown()
                : mc.player.isUsingItem() && Technique.continuous(mc.player.getUseItem()));
    }

    // Keyboard events cannot be cancelled. Only suppress a swing when Attack and
    // Tap Beat actually share the active binding. Rebinding either restores normal attacks.
    @SubscribeEvent
    public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (event.isAttack() && (canReply(mc) || canBend(mc)) && KeyBindings.BEAT.isActiveAndMatches(mc.options.keyAttack.getKey())) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void mouse(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        if (edge(InputConstants.Type.MOUSE.getOrCreate(event.getButton()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        edge(InputConstants.getKey(event.getKey(), event.getScanCode()));
    }

    @SubscribeEvent
    public static void movement(MovementInputUpdateEvent event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) return;
        var input = event.getInput();
        // Read the jump edge before vanilla moves the player. Track it even while the meter is empty.
        boolean pressed = input.jumping && !jumpHeld;
        jumpHeld = input.jumping;
        if (!pressed || mc.screen != null || state.technique() != Technique.SWEEP
                || state.required() <= 0 || state.charge() < state.required() || !Performance.canAirDash(mc.player)) return;
        send(DASH, (int) Math.signum(input.forwardImpulse), (int) Math.signum(input.leftImpulse));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused()) return;
        while (KeyBindings.SONG.consumeClick()) {
            if (mc.screen != null) continue;
            var cfg = ClientConfig.getConfigData();
            var songs = Arrangement.Style.values();
            cfg.song = songs[(cfg.song.ordinal() + 1) % songs.length];
            ClientConfig.save();
            mc.player.displayClientMessage(Component.translatable("options.sweet_charm_o_mine.song."
                    + cfg.song.name().toLowerCase(Locale.ROOT)), true);
        }
        var config = ClientConfig.getConfigData();
        while (KeyBindings.CHORD.consumeClick()) {
            if (mc.screen != null) continue;
            var choices = Backline.Chord.values();
            config.chord = choices[(config.chord.ordinal() + 1) % choices.length];
            ClientConfig.save();
            mc.player.displayClientMessage(config.chord == Backline.Chord.AUTO
                    ? Component.translatable("options.sweet_charm_o_mine.chord.auto") : Component.literal(config.chord.name()), true);
        }
        if (sent == null || sent.song() != config.song || sent.chord() != config.chord || performer != mc.player) {
            sent = new Arrangement(config.song, config.chord);
            performer = mc.player;
            SweetCharmNetwork.CHANNEL.sendToServer(sent);
        }
        long tick = mc.level.getGameTime();
        long input = inputTick(mc, tick);
        BandAudio.tick(state, tick, input, state.stage() >= 0 ? guide(mc, input, 0) : null);
    }

    private static int latency(Minecraft mc) {
        var info = mc.hasSingleplayerServer() || mc.getConnection() == null ? null
                : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? 0 : info.getLatency();
    }

    static long inputTick(Minecraft mc, long tick) {
        if (state.stage() < 0) return tick;
        int elapsed = Math.max(0, mc.player.tickCount - sampledAt);
        // Both HUDs and the backing advance on the same local tick between syncs.
        return state.duet() != null ? duetSample + elapsed : BeatGuide.inputTick(serverSample, elapsed, latency(mc));
    }

    private static BeatGuide guide(Minecraft mc, long input, float partial) {
        return RECOVERY.guide(state, input, partial, mc.player);
    }

    @SubscribeEvent
    public static void render(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) BandAudio.pump();
    }

    static void hud(ForgeGui gui, GuiGraphics graphics, float partial, int width, int height) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isAlive() || mc.player.isSpectator()
                || mc.options.hideGui || mc.screen != null) return;
        var config = ClientConfig.getConfigData();
        long tick = mc.level.getGameTime();
        var mode = config.beatHudMode;
        var guide = mode != BeatHudMode.OFF && state.stage() >= 0 ? guide(mc, inputTick(mc, tick), partial) : null;
        boolean pick = config.pickHud && BeatHud.hasPickState(state, tick + (double) partial);
        boolean pedal = config.looperHud && LooperEffects.visible(mc.player);
        if (guide == null && !pedal && !pick) return;
        boolean resonant = SweetCharmItems.RESONANCE_TUNING_FORK.get().isEquippedBy(mc.player);
        float scale = config.bandHudScale / 100f;
        try (var sprites = new BandSprites(gui, graphics)) {
            if (guide != null && mode.crosshair) {
                BeatHud.drawCrosshair(sprites, width / 2, height / 2, scale, guide, state);
            }
            if (guide != null && mode.lower) {
                var beat = BandHudLayout.beat(width, height, gui.leftHeight, gui.rightHeight,
                        mc.player.getArmorValue() == 0, scale, config.beatHudLift);
                BeatHud.draw(sprites, beat, guide, state, resonant);
                gui.leftHeight = Math.max(gui.leftHeight, beat.reservedHeight());
                gui.rightHeight = Math.max(gui.rightHeight, beat.reservedHeight());
            }
            if (pedal || pick) {
                var dock = BandHudLayout.dock(width, height, pedal && pick, scale, config.bandDockInset, config.bandDockLift);
                if (pedal) LooperEffects.draw(sprites, dock, tick, partial, resonant);
                if (pick) BeatHud.drawPick(sprites, dock, state, tick + (double) partial, resonant);
            }
        }
    }
}
