package juitar.sweet_charm_o_mine.client;

import juitar.sweet_charm_o_mine.combat.Arpeggio;
import juitar.sweet_charm_o_mine.combat.Duet;
import juitar.sweet_charm_o_mine.combat.Groove;
import juitar.sweet_charm_o_mine.combat.Technique;
import juitar.sweet_charm_o_mine.network.BandCue;
import juitar.sweet_charm_o_mine.network.BandPacket;
import net.minecraft.util.Mth;

/**
 * Diegetic pixel HUD for Groove Metronome, Dunlop Pick techniques, and Resonance Tuning Fork synergy.
 * All animations are pure client-side nanoTime micro-interactions with zero extra network traffic.
 */
final class BeatHud {
    private static final long POP_MS = 230L;
    private static final long RING_MS = 260L;
    private static final long SHAKE_MS = 260L;
    private static final long SNAP_MS = 320L;
    private static final long PUFF_MS = 190L;

    private static final float CROSSHAIR_ALPHA = 0.40F;
    private static final int COLOR_MINT = 0x57FCD8;
    private static final int COLOR_GOLD = 0xFFCE58;
    private static final int COLOR_CRIMSON = 0xFF4D66;
    private static final int COLOR_SOUL = 0x62E6FF;
    private static final int COLOR_VIOLET = 0xB89EFF;

    // Metronome micro-interaction timers
    private static long hitPopMs;
    private static long crosshairHitMs;
    private static int crosshairHand;
    private static long missShakeMs;
    private static long accentBurstMs;
    private static long beatRingMs;
    private static int beatRingColor = COLOR_MINT;
    private static final long[] STAGE_POP_MS = new long[Groove.MAX_LEVEL];

    // Pick micro-interaction & smooth gauge timers
    private static long pickPopMs;
    private static long pickShakeMs;
    private static long pickRingMs;
    private static int pickRingColor = COLOR_MINT;
    private static long snapFlashMs;
    private static int chargePopSlot = -1;
    private static long chargePopMs;
    private static int spentPuffSlot = -1;
    private static long spentPuffMs;

    private static float smoothedShred;
    private static long lastPickFrameNs;

    private BeatHud() {}

    static void clear() {
        crosshairHitMs = hitPopMs = missShakeMs = accentBurstMs = beatRingMs = 0L;
        pickPopMs = pickShakeMs = pickRingMs = snapFlashMs = 0L;
        chargePopSlot = spentPuffSlot = -1;
        chargePopMs = spentPuffMs = 0L;
        smoothedShred = 0.0F;
        lastPickFrameNs = 0L;
        for (int i = 0; i < STAGE_POP_MS.length; ++i) STAGE_POP_MS[i] = 0L;
    }

    static void onPacket(BandPacket prev, BandPacket next) {
        long nowMs = System.nanoTime() / 1_000_000L;
        if (next.stage() < 0) {
            smoothedShred = 0.0F;
        }
        boolean samePattern = prev.stage() >= 0 && next.stage() >= 0 && prev.start() == next.start()
                && (prev.duet() == null) == (next.duet() == null);
        if (!samePattern || !next.good()) crosshairHitMs = 0;
        // Detect fresh Groove grade (hit or miss)
        if (next.stage() >= 0 && next.lastGrade() != prev.lastGrade() && next.lastGrade() > 0) {
            if (next.good()) {
                // A successful packet already points to the next note. Flash the one just played.
                if (samePattern) {
                    crosshairHand = prev.duet() == null ? 0 : prev.duet().at(next.lastGrade(), prev.window()).hands();
                    crosshairHitMs = nowMs;
                }
                hitPopMs = nowMs;
                beatRingMs = nowMs;
                beatRingColor = COLOR_MINT;
            } else {
                missShakeMs = nowMs;
            }
        }
        // Detect new band instrument joining (lamp pop!)
        if (next.stage() > Math.max(0, prev.stage())) {
            int from = Math.max(0, prev.stage());
            int to = Math.min(Groove.MAX_LEVEL, next.stage());
            for (int i = from; i < to; ++i) {
                STAGE_POP_MS[i] = nowMs;
            }
        }
        // Detect Pick charge pip increments & resets
        if (next.technique() == prev.technique() && next.required() > 0) {
            if (next.charge() > prev.charge()) {
                chargePopSlot = next.charge() - 1;
                chargePopMs = nowMs;
                pickPopMs = nowMs;
            } else if (next.charge() == 0 && prev.charge() > 0) {
                spentPuffSlot = prev.charge() - 1;
                spentPuffMs = nowMs;
            }
        } else if (next.technique() != prev.technique()) {
            smoothedShred = 0.0F;
            chargePopSlot = spentPuffSlot = -1;
        }
        if (next.spin() <= 0) {
            smoothedShred = 0.0F;
        }
    }

    static void onCue(BandCue cue) {
        long nowMs = System.nanoTime() / 1_000_000L;
        switch (cue.kind()) {
            case ACCENT -> {
                accentBurstMs = nowMs;
                hitPopMs = nowMs;
                beatRingMs = nowMs;
                beatRingColor = COLOR_GOLD;
            }
            case BEND, DOWNSTROKE, UPSTROKE -> {
                hitPopMs = nowMs;
                beatRingMs = nowMs;
                beatRingColor = cue.kind() == BandCue.Kind.UPSTROKE ? COLOR_SOUL : COLOR_GOLD;
                pickPopMs = nowMs;
                pickRingMs = nowMs;
                pickRingColor = beatRingColor;
            }
            case CHORD -> {
                if (!cue.echo()) pickPopMs = nowMs;
            }
            case FIELD -> {
                if (!cue.echo()) {
                    pickPopMs = nowMs;
                    pickRingMs = nowMs;
                    pickRingColor = COLOR_GOLD;
                }
            }
            case READY -> {
                pickPopMs = nowMs;
                pickRingMs = nowMs;
                pickRingColor = COLOR_MINT;
            }
            case DASH -> {
                pickPopMs = nowMs;
                pickRingMs = nowMs;
                pickRingColor = cue.value() > 0 ? COLOR_GOLD : COLOR_MINT;
            }
            case RIFF -> {
                pickPopMs = nowMs;
                pickRingMs = nowMs;
                pickRingColor = COLOR_MINT;
            }
            case RECOVER -> {
                pickPopMs = nowMs;
                pickRingMs = nowMs;
                pickRingColor = cue.echo() ? COLOR_VIOLET : COLOR_MINT;
            }
            case SNAP -> {
                pickShakeMs = nowMs;
                snapFlashMs = nowMs;
                pickRingMs = nowMs;
                pickRingColor = COLOR_CRIMSON;
            }
            case RESOLVE -> {
                pickPopMs = nowMs;
                pickRingMs = nowMs;
                pickRingColor = cue.value() > 0 ? COLOR_GOLD : COLOR_MINT;
            }
            case HARMONIC -> {
                if (!cue.echo()) {
                    pickPopMs = nowMs;
                    pickRingMs = nowMs;
                    pickRingColor = cue.value() > 0 ? COLOR_GOLD : COLOR_CRIMSON;
                }
            }
            default -> {}
        }
    }

    static void drawCrosshair(BandSprites g, int x, int y, float scale, BeatGuide guide, BandPacket band) {
        float hit = decay(System.nanoTime() / 1_000_000L, crosshairHitMs, 135L);
        float approach = guide.open() ? Mth.clamp(1 - (float) guide.remaining() / 3, 0, 1) : 0;
        int marker = guide.marker(band, 0);
        g.at(x, y, scale);
        for (int side = -1; side <= 1; side += 2) {
            float flash = guide.onSide(crosshairHand, side) ? hit : 0;
            float bracket = guide.onSide(marker, side) ? approach * .83F : 0;
            g.draw(side * 8 - 1.5F, -5, 104, 0, 3, 10, side < 0, CROSSHAIR_ALPHA * (bracket + flash * .6F));
            drawApproach(g, guide, band, side, true);
            if (flash > 0) {
                g.drawTinted(side * 12 - 3.5F, -4.5F, 0, 14, 7, 9, side > 0, COLOR_MINT, CROSSHAIR_ALPHA * flash);
            }
        }
        g.endPart();
    }

    // Both placements share the atlas, hand assignment, accents and interpolated cue positions.
    private static void drawApproach(BandSprites g, BeatGuide guide, BandPacket band, int side, boolean crosshair) {
        for (int i = guide.duet() == null ? 1 : 3; i >= 0; --i) {
            float position = (float) guide.distance(i);
            if (position >= 1) continue;
            int hand = guide.marker(band, i);
            if (!guide.onSide(hand, side)) continue;
            boolean open = i == 0 && guide.open();
            int u = hand == Duet.MAIN || (hand == 0 && open) ? 8 : 0;
            if (hand == 0 && guide.accent(band, i)) u = 16;
            int tint = hand == Duet.OFF ? COLOR_SOUL : 0xFFFFFF;
            float center = crosshair ? 12 + position * 55 : 11.5F + position * 39;
            float x = side * center - 3.5F;
            float alpha;
            if (crosshair) {
                // Fade the outer 60% of travel away, keeping the sight clear even on the beat.
                alpha = CROSSHAIR_ALPHA * Math.min(1 - .55F * position, 1.3F * (1 - position));
            } else {
                float fade = Math.min(1, (1 - position) * 5);
                if (hand == 0) alpha = fade * (i == 0 ? 1 : .46F);
                else alpha = fade * (open ? 1 : i <= 1 ? .88F : .5F);
                if (hand == 0 && i == 0 && position > .04F && position < .94F) {
                    g.draw(x + side * 3.2F, -4.5F, u, 14, 7, 9, side > 0, alpha * .28F);
                }
            }
            g.drawTinted(x, -4.5F, u, 14, 7, 9, side > 0, tint, alpha);
        }
    }

    static void draw(BandSprites g, BandHudLayout.Beat row, BeatGuide guide, BandPacket band, boolean resonant) {
        long nowNs = System.nanoTime();
        long nowMs = nowNs / 1_000_000L;
        float sec = nowNs * 1e-9F;

        g.at(row.x(), row.y(), row.scale());

        int state = switch (guide.feedback()) {
            case HIT -> 2;
            case MISS -> 3;
            case NONE -> guide.open() ? 1 : 0;
        };
        boolean accentFlash = nowMs - accentBurstMs < RING_MS;
        boolean fullBand = band.stage() >= Groove.MAX_LEVEL;
        double beatPhase = Mth.clamp(guide.distance(0), 0.0, 1.0);

        // 1. Band Stage Tube Lamps (2 on each side, strictly within BEAT_HALF_WIDTH = 67)
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 2; ++i) {
                int lamp = side < 0 ? 1 - i : 2 + i;
                boolean lit = lamp < band.stage();
                float lx = side * (57 + 6 * i) - 3;
                float ly = -3.0F;

                float popT = decay(nowMs, STAGE_POP_MS[lamp], POP_MS);
                if (popT > 0.0F) {
                    ly -= popT * popT * 1.5F;
                    drawMiniRing(g, lx + 3.0F, ly + 3.0F, 1.0F - popT, COLOR_GOLD, 0.90F);
                }

                int lampU;
                if (!lit) {
                    lampU = 34;
                } else if (accentFlash || (fullBand && guide.open() && guide.accent(band, 0))) {
                    lampU = 55;
                } else if (fullBand) {
                    lampU = (beatPhase < 0.22) ? 55 : 48;
                } else {
                    lampU = 41;
                }
                g.draw(lx, ly, lampU, 14, 6, 6);
            }

            drawApproach(g, guide, band, side, false);
        }

        // 3. Resonance Tuning Fork flanking acoustic arcs (visible synergy when Tuning Fork is equipped!)
        if (resonant) {
            boolean brightFork = guide.open() || state == 2 || accentFlash;
            float spread = (brightFork ? 8.6F : 7.8F) + (float) Math.sin(sec * 7.5F) * 0.35F;
            float forkAlpha = brightFork ? 0.95F : 0.62F;
            int forkU = brightFork ? 99 : 94;
            g.draw(spread, -5.0F, forkU, 0, 4, 10, false, forkAlpha);
            g.draw(-spread - 4.0F, -5.0F, forkU, 0, 4, 10, true, forkAlpha);
        }

        // 4. Open-window golden convergence brackets flanking the metronome
        if (guide.open() && state != 3) {
            float pulseA = 0.72F + 0.28F * (float) Math.sin(sec * 18.0F);
            g.draw(6.5F, -5.0F, 104, 0, 3, 10, false, pulseA);
            g.draw(-9.5F, -5.0F, 104, 0, 3, 10, true, pulseA);
        }

        // 5. Expanding 3-frame pixel sonic ring around metronome on Hit / Accent / Bend
        float ringT = decay(nowMs, beatRingMs, RING_MS);
        if (ringT > 0.0F) {
            float progress = 1.0F - ringT;
            drawSonicRing(g, 0.0F, 0.0F, progress, beatRingColor, 0.95F);
            if (accentFlash && progress > 0.18F) {
                drawSonicRing(g, 0.0F, 0.0F, (progress - 0.18F) / 0.82F, COLOR_GOLD, 0.75F);
            }
        }

        // 6. Sculpted Metronome body + dynamic beat-synced swaying pendulum
        float popT = decay(nowMs, hitPopMs, POP_MS);
        float shakeT = decay(nowMs, missShakeMs, SHAKE_MS);
        float metScale = 1.0F + popT * popT * 0.22F;
        float shakeX = shakeT > 0.0F ? (float) Math.sin(shakeT * 26.0F) * shakeT * 2.1F : 0.0F;
        float popY = -popT * popT * 0.9F;

        g.drawCentered(shakeX, popY, 14 * state, 0, 13, 12, metScale, 0xFFFFFF, 1.0F);

        int pendU;
        if (state == 2) {
            pendU = 80; // Mint upright
        } else if (state == 3) {
            pendU = 86; // Crimson upright
        } else if (guide.open()) {
            pendU = 74; // Radiant gold upright
        } else {
            // Rhythmic left/right pendulum swing alternating every slot!
            long beatIdx = Math.floorDiv(guide.pulseId() - band.start(), guide.duet() == null ? Math.max(1, guide.spacing()) : Groove.BEAT);
            boolean leftSide = guide.duet() == null ? (beatIdx & 1L) == 0L : guide.duet().hands() == Duet.OFF;
            if (beatPhase < 0.18) pendU = 62;
            else pendU = leftSide ? 56 : 68;
        }
        g.drawCentered(shakeX, popY + 0.5F * metScale, pendU, 0, 5, 6, metScale, 0xFFFFFF, 1.0F);

        g.endPart();
    }

    static boolean hasPickState(BandPacket s, double time) {
        if (s.riffEnd() > time && s.original() > 0) return true;
        return switch (s.technique()) {
            case SWEEP, POWER_CHORD -> s.required() > 0;
            case ARPEGGIO -> s.cooldownEnd() > time;
            case SHRED -> s.spin() > 0;
            default -> false;
        };
    }

    static void drawPick(BandSprites g, BandHudLayout.Dock dock, BandPacket s, double time, boolean resonant) {
        long nowNs = System.nanoTime();
        long nowMs = nowNs / 1_000_000L;
        float sec = nowNs * 1e-9F;
        float dt = lastPickFrameNs == 0L ? 0.0F : Mth.clamp((nowNs - lastPickFrameNs) * 1e-9F, 0.0F, 0.1F);
        lastPickFrameNs = nowNs;

        float shakeT = decay(nowMs, pickShakeMs, SHAKE_MS);
        float shakeX = shakeT > 0.0F ? (float) Math.sin(shakeT * 28.0F) * shakeT * 1.9F : 0.0F;

        g.at(dock.pickX() + shakeX, dock.pickY(), dock.scale());

        boolean debt = s.riffEnd() > time && s.original() > 0;
        boolean sweep = !debt && s.technique() == Technique.SWEEP;
        boolean chord = !debt && s.technique() == Technique.POWER_CHORD;
        boolean shred = !debt && s.technique() == Technique.SHRED;
        boolean sweepReady = sweep && s.charge() >= s.required();
        boolean chordPrimed = chord && s.required() > 1 && s.charge() >= s.required() - 1;
        boolean soulShred = shred && s.spin() > 100;

        // 1. Pick Emblem (10x10 centered at (5, 0))
        int pickU;
        if (debt) pickU = 44;
        else if (s.technique() == Technique.ARPEGGIO) pickU = 0;
        else if (soulShred) pickU = 66;
        else if (shred) pickU = 55;
        else if (sweepReady) pickU = 33;
        else if (sweep) pickU = 22;
        else if (chord) pickU = 11;
        else pickU = 0;

        float popT = decay(nowMs, pickPopMs, POP_MS);
        float emblemScale = 1.0F + popT * popT * 0.22F;
        float emblemY = sweepReady ? (float) Math.sin(sec * 6.5F) * 0.65F : 0.0F;
        if (chordPrimed) {
            emblemScale += 0.05F * (0.5F + 0.5F * (float) Math.sin(sec * 11.0F));
        }

        // Expanding sonic ring behind the pick emblem on major events
        float ringT = decay(nowMs, pickRingMs, RING_MS);
        if (ringT > 0.0F) {
            drawSonicRing(g, 5.0F, emblemY, 1.0F - ringT, pickRingColor, 0.92F);
        } else if (sweepReady) {
            // Subtle breathing ready halo so air-dash availability reads peripherally
            float pulse = (sec * 1.15F) % 1.0F;
            if (pulse < 0.45F) {
                drawMiniRing(g, 5.0F, emblemY, pulse / 0.45F, COLOR_MINT, 0.50F);
            }
        }

        g.drawCentered(5.0F, emblemY, pickU, 72, 10, 10, emblemScale, 0xFFFFFF, 1.0F);

        // Resonance Tuning Fork mini-glint perched at upper-right of the pick
        if (resonant) {
            float forkA = 0.72F + 0.28F * (float) Math.sin(sec * 6.0F);
            g.draw(6.5F, -7.2F + emblemY, 77, 72, 5, 6, false, forkA);
        }

        // 2. Technique Gauge / Charge Pips (x = 11..35, width = 24)
        if (debt) {
            float timeFrac = (float) Mth.clamp((s.riffEnd() - time) / Arpeggio.DURATION, 0.0, 1.0);
            boolean urgent = timeFrac < 0.30F;

            // Double-string bridge frame (24x7 at (11, -3))
            g.draw(11, -3, 26, 84, 24, 7);
            // Upper 1px timing wire (turns pulsing red when < 1.5s remain)
            int wireU = (urgent && (nowMs / 130L) % 2L == 0L) ? 24 : 0;
            g.draw(12, -1, wireU, 118, 22.0F * timeFrac, 1);
            // The pick only times the riff. Pending damage is shown on the health bar.
            float scroll = (sec * (urgent ? 22.0F : 12.0F)) % 22.0F;
            g.draw(12, 0, scroll, 94, 22.0F * timeFrac, 2);
        } else if (s.technique() == Technique.ARPEGGIO) {
            // Cooldown steel-blue refill bar
            float frac = (float) Mth.clamp((s.cooldownEnd() - time) / Math.max(1, s.cooldownTicks()), 0.0, 1.0);
            drawScrollingGauge(g, frac, 114, (sec * 6.0F) % 22.0F);
        } else if (shred) {
            // Smooth nanoTime interpolation removes server's 10% quantization stutter!
            float targetSpin = (((s.spin() - 1) % 100) + 1) / 100.0F;
            if (smoothedShred <= 0.001F || dt > 0.25F) {
                smoothedShred = targetSpin;
            } else {
                smoothedShred = Mth.lerp(Math.min(1.0F, dt * 10.0F), smoothedShred, targetSpin);
            }
            float scrollSpeed = soulShred ? 32.0F : 22.0F;
            drawScrollingGauge(g, smoothedShred, soulShred ? 110 : 106, (sec * scrollSpeed) % 22.0F);
        } else if (s.required() > 8) {
            float frac = Mth.clamp((float) s.charge() / s.required(), 0.0F, 1.0F);
            drawScrollingGauge(g, frac, chord ? 102 : 98, (sec * 16.0F) % 22.0F);
        } else {
            boolean large = chord && s.required() <= 4;
            int pitch = large ? 6 : 3;
            int start = 11 + (24 - pitch * s.required()) / 2;
            for (int i = 0; i < s.required(); ++i) {
                float px = start + i * pitch;
                boolean filled = i < s.charge();
                float pipPop = (i == chargePopSlot) ? decay(nowMs, chargePopMs, POP_MS) : 0.0F;
                float py = (large ? -3.0F : -2.5F) - pipPop * pipPop * 1.4F;

                if (large) {
                    int pipU = !filled ? 80 : (chordPrimed && i == s.charge() - 1 ? 92 : 86);
                    g.draw(px, py, pipU, 84, 5, 6);
                } else {
                    int pipU;
                    if (!filled) {
                        pipU = 98;
                    } else if (sweepReady) {
                        boolean wave = ((nowMs / 110L) + i) % Math.max(2, s.required()) == 0L;
                        pipU = wave ? 110 : 102;
                    } else {
                        pipU = chord ? 106 : 102;
                    }
                    g.draw(px, py, pipU, 84, 3, 5);
                }

                // Mini pop ring on freshly charged pip
                if (pipPop > 0.0F) {
                    drawMiniRing(g, px + (large ? 2.5F : 1.5F), py + (large ? 3.0F : 2.5F),
                            1.0F - pipPop, chord ? COLOR_GOLD : COLOR_MINT, 0.85F);
                }
                // Mini spent puff ring when consumed (dash or radial chord discharge)
                if (i == spentPuffSlot) {
                    float puffT = decay(nowMs, spentPuffMs, PUFF_MS);
                    if (puffT > 0.0F) {
                        drawMiniRing(g, px + (large ? 2.5F : 1.5F), 0.0F,
                                1.0F - puffT, chord ? COLOR_GOLD : COLOR_MINT, 0.80F);
                    }
                }
            }
        }

        // Snapped-string crimson crack overlay (plays briefly after Arpeggio SNAP!)
        float snapT = decay(nowMs, snapFlashMs, SNAP_MS);
        if (snapT > 0.0F) {
            g.draw(11, -3, 52, 84, 24, 7, false, snapT);
        }

        g.endPart();
    }

    private static void drawScrollingGauge(BandSprites g, float fraction, int fillV, float scrollU) {
        g.draw(11, -3, 0, 84, 24, 7);
        float w = Mth.clamp(fraction, 0.0F, 1.0F) * 22.0F;
        if (w > 0.0F) {
            g.draw(12, -1, scrollU, fillV, w, 3);
        }
    }

    static void drawSonicRing(BandSprites g, float cx, float cy, float progress, int rgb, float alpha) {
        int frame = Mth.clamp((int) (progress * 3.0F), 0, 2);
        float fade = (1.0F - progress * 0.45F) * alpha;
        g.drawTinted(cx - 7.5F, cy - 7.5F, 64 + frame * 16, 14, 15, 15, rgb, fade);
    }

    static void drawMiniRing(BandSprites g, float cx, float cy, float progress, int rgb, float alpha) {
        int frame = Mth.clamp((int) (progress * 3.0F), 0, 2);
        float fade = (1.0F - progress * 0.45F) * alpha;
        g.drawTinted(cx - 4.5F, cy - 4.5F, frame * 10, 24, 9, 9, rgb, fade);
    }

    static float decay(long nowMs, long atMs, long durationMs) {
        if (atMs <= 0L) return 0.0F;
        long age = nowMs - atMs;
        if (age < 0L || age >= durationMs) return 0.0F;
        return 1.0F - age / (float) durationMs;
    }
}
