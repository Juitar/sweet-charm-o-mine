# Sweet Charm O' Mine

A tactical accessories mod for Minecraft 1.20.1 Forge, designed to enhance Guns Without Roses with advanced weapon attachments and utilities.

## 🎯 Key Features

### Combat accessories in 1.2

Players start with four Gear slots. Adjust the base count from 1 to 32 in Cloth Config under Combat → Gear or set `[gear].gearSlots` in the common config. Curios handles items displaced when the count shrinks. The Bullet Shell Charm also fits a Curios charm slot where available.
The separate Bullet Pocket slot and the per-gun Ammo Belt keep their 1.1 behavior.

| Item | Default effect |
|---|---|
| Dunlop Pick | The gun selects Power Chord, Sweep, Arpeggio or Shred. Each technique works with the pick alone. |
| Groove Metronome | Shoot, strike or raise a shield on cue to build four layers of backing. Timed attacks gain damage and guns gain accuracy and ammo bonuses. |
| Looper Pedal | Echo your firing rhythm as homing notes and repeat special effects. The default recording lasts five seconds, with a 12-second cooldown after playback. |
| Resonance Tuning Fork | Widen Groove's timing window and strengthen the non-projectile effects of other accessories. Multiple forks give the same bonus as one. |
| Shotgun Shells | Double projectile count at 60% damage each. Tagged shotguns get two extra full-damage pellets instead. |
| Gunpowder Bag | Hits build a delayed charge. More hits increase the radius, damage and fuse until level 4. Fire adds a level and a second blast. Death and nearby blasts trigger charges early. |
| Tobacco Pipe | Bullets ignite for four seconds. The wearer deals 20% more damage to burning targets. Taking damage releases a smoke ring that breaks pursuit and heals over time. |
| Bullet Shell Charm | Pierce up to three creatures, adding 30% of the initial projectile damage per penetration. Walls still stop the shot. |
| Magazine | A 20% independent chance to save ammo, with an 85% final cap. A saved shot also saves durability and cuts its firing cooldown by 25%. |
| Sniper Scope | Gives ordinary guns 1.25× headshots and adds 0.25 to native headshot multipliers. Fire delay increases by 20%. |
| Slime Gummy | Rounds hop off the floor and ricochet off walls and ceilings, sharing eight bounces. Each impact triggers the ammo's block effect. Ground hops add lift equal to 24% of launch speed without boosting damage. |
| Ender Halo | Rounds that reach 12 blocks from the player enter a two-block orbit. Up to 12 rounds circle once every 40 ticks. Each hits one hostile mob on contact. |
| Ghost Pocket Watch | Charges for 20 seconds and stays ready until you fire. A ghost mirrors your main-hand gun for 8 seconds at 35% damage. Taking a nonlethal hit sends you back to its location and normally ends the ghost. |
| Hell's Bell | Damage you deal to a target builds for 40 ticks (two seconds), then lands as a single hit. Further hits add to the total without restarting the timer. |
| Lead Sinker | Rounds deal 30% more damage, leave the muzzle at 25% speed and disappear after traveling 14 blocks. Each bounce uses part of that distance. Ender Halo can capture surviving rounds at the limit if a slot is free. |
| Cowboy Hat | Each held gun banks up to 3 reserves, one per firing interval. Each reserve skips one firing cooldown. Firing pauses progress for 8 ticks. |

### Playing the band

**Dunlop Pick** adds an effect to the normal shot. The default controls and numbers below can be adjusted in Controls and Cloth Config.

| Technique | Trigger | With Groove |
|---|---|---|
| Power Chord | Heavy single-shot guns send a wave down the shot line for 8 damage. Every fourth hit instead sends a wave 5.5 blocks around you. Enemy projectiles keep flying. | A timed volley makes its wave 50% stronger. |
| Sweep | Fast guns charge one dash after eight landed volleys or grazes. Release jump after takeoff and press it again in the air. Dash horizontally in your movement direction, or forward with no input. Holding jump never spends the charge. | Dash on a beat to send out three homing notes. |
| Arpeggio | With a scatter gun in hand, take half the incoming damage immediately and defer the rest for five seconds. Each volley that lands removes one point of debt. A second hit collects the balance immediately. The riff then cools down for three seconds. | A timed volley removes two points. Each volley counts once regardless of pellet count. |
| Shred | Skullcrusher and Ignitium Gatling return 15% of two beats of damage as a harmonic against the leading target. | Press Tap Beat while firing to bend the phrase and raise the harmonic to 25%. Their built-in skills stay available. |

**Groove Metronome** plays at 100 BPM. The same beat appears above health and as translucent arrows beside the crosshair. Choose **Both** (default), **Above health only**, **Crosshair only** or **Off** under **Client → Metronome display**. Shoot, strike or raise a shield when they meet at the metronome. The metronome flashes mint on a hit and red on a miss. Faint arrows preview upcoming cues. Four small lamps track the band level.

**Melee** uses the normal Attack button. Land a direct hit with more than 90% attack strength. A sweep counts once and only the primary target gains the damage bonus. The cue follows your current attack speed down to a minimum interval of six ticks. A diamond sword plays every 12 ticks and a diamond axe every 20. Switching between a melee weapon and a gun keeps the backing clock and band level. With a gun in the other hand, use its cues for both attacks.

**Shields** use the same cue. Raise the shield on time, then block damage within one beat (12 ticks or 0.6 seconds). The normal shield startup still applies. Each raise earns at most one beat, so lower the shield before the next parry. A successful block keeps the streak going without changing incoming damage or shield durability.

The item tag `sweet_charm_o_mine:groove/melee` includes swords, axes and tridents. Add other weapons there if needed. Groove also recognizes Forge sword sweeps, axe actions and other non-ranged weapons with a positive main-hand attack damage modifier. Shields use Forge's shield block action.

**Timing window** defaults to three ticks early or late (±150 ms at 20 TPS). Set **Combat accessories → Groove Metronome → Base timing window** from 1 to 5 ticks per side, or edit `grooveWindow` under `[groove]` in `config/sweet_charm_o_mine-common.toml`. The server controls this setting. The tuning fork adds its bonus before the cap for fast rhythms. A six-tick interval allows at most two ticks per side.

With a single gun, tap Use when the mirrored arrows converge. Both arrows mark one shot. The baseline gap rounds the gun's delay up to the next eighth note. The next cue waits for both the server’s scheduled beat and the local gun cooldown. After a late shot, the arrows, click and timing window follow the actual recovery. An early shot never pulls the next beat forward. The backing keeps its original tempo. A tap during cooldown never queues a shot. The metronome item's needle swings every 12 ticks.

**Dual wielding** with two different instant guns gives each hand its own input. Press **Use** (right mouse by default) for the gold arrow from the right. Press **Tap Beat** (left mouse by default) for the blue arrow from the left. If the main gun is cooling, **Use** also fires the ready offhand and can score its blue cue. A low click marks the main hand and a high hat marks the offhand. Only a shot from the indicated hand scores. Each gun spends its own ammo and keeps its Pick technique.

Listen for the low click and high hat. Both follow the same 100 BPM backing even if you tap early, late or skip a shot. With a 24-tick main gun and a 20- or 26-tick offhand, alternate every 600 ms. Switching hands keeps the pattern. Faster or slower pairs use repeating subdivisions or rests, so a 24-tick main and 32-tick offhand play main, off, main, rest.

A scored tap shortens that gun’s normal shot cooldown if needed to reach its next timing window. Other cooldowns still apply. A missed cue never queues a shot or moves the next beat.

Holding Use gives no further timing credit until a new tap. Two copies of the same item share a vanilla cooldown and a single cue. Gatlings and pairs containing a sustained, charged or burst gun use a two-beat gesture. Hold Use and press **Tap Beat** on the gold pulse.

**Flow and Ebb** already alternate barrels. Hold Use and press **Tap Beat** every two beats (24 ticks or 1.2 seconds at 100 BPM). Gold cues play downstrokes and blue cues play upstrokes. Each successful tap boosts both guns until the next cue. Missing one lets the pair continue firing at its normal rate. Either hand can lead, and the Pick still charges Sweep.

**Tap Beat** defaults to the left mouse button. Change it under **Options → Controls → Key Binds → Sweet Charm O' Mine**. The metronome shows the current binding when your loadout uses Tap Beat. Each cue needs a fresh press. Rebinding Tap Beat leaves Attack unchanged.

Notes, harmonics, Power Chords and Looper echoes can hit passive mobs and training dummies by default. Homing notes prefer your aim and recent targets, then hostile mobs. They never seek players, allies or your own pets. Toggle **Allow notes and waves to hit passive mobs** under Dunlop Pick to restrict these effects independently of Ender Halo.

The Looper and Pick share the bottom-left corner. The pedal shows a red recording light, a mint playback arrow, a gray cooldown indicator or an amber ready light. A mint pick means that Sweep is ready. During Arpeggio, the upper mint bar shows the time left and the silver bar shows the remaining debt. Narrow windows stack the indicators beside the offhand slot. Adjust scale, height and side spacing under **Client → Band HUD layout**. The Looper, Pick and metronome displays are independent. Hiding beat cues leaves the audio and timing unchanged.

A timed shot or melee hit starts at +10% damage. A complete bar adds one layer and another 5% damage, up to four layers. A missed bar releases one layer. Layer two tightens gun spread by 20%, layer three adds a 15% ammo save and layer four gives a shot or melee hit on the downbeat another 30% damage. Regular guns also receive up to 20% compensation for the wait between cooldown and the next slot.

**Auto** follows the gun's technique, even with Groove alone. A new style comes in on the next bar once the band is playing. Switching guns keeps the beat and the current band level. The four arrangements share a 100 BPM clock.

| Gun technique | Backing | What to listen for |
| --- | --- | --- |
| Power Chord | Arena | Glam hard rock with stomps, group claps, ringing chords and long bends |
| Sweep | Boogie | Blues shuffle with late offbeats, walking bass and alternating guitar double stops |
| Arpeggio | Mersey | British beat with tambourine and bright twelve-string picking that makes room for the recovery riff |
| Shred | Street | Speed metal with double-time drums and short bursts of palm-muted guitar under the rotor |

Use client settings or the optional cycle keys to pin any style, follow the generated harmony or hold E5, G5, A5 or D5. Existing manual style preferences are preserved. Choose **Auto** to follow the gun. Separate volume sliders control backing and techniques.

**Looper Pedal** turns ordinary volleys into seeking echoes at 25% of their muzzle damage. It keeps up to 16 events, prioritizing techniques over extra shots. Groove aligns the recording length to whole bars, making the default take 4.8 seconds. The echo repeats Sweep notes without moving you. Arpeggio echoes can only reduce outstanding debt. An echo cannot record itself.

Pack authors can add item IDs or nested tags to `data/sweet_charm_o_mine/tags/items/pick/`. The first match wins in this order — `shred.json`, `power_chord.json`, `arpeggio.json`, `sweep.json`. Use optional entries for mod-specific IDs. Untagged Guns Without Roses weapons fall back to their firing mode, projectile count, delay and damage.

`pick/alternate_picking.json` marks instant guns that handle their own alternating fire. The alternating gold and blue cues require two distinct tagged items. The tag also supplies Sweep through `pick/sweep.json`.

### Resonance Tuning Fork

Craft a fork with four iron ingots, an amethyst shard and a gold ingot. Hover over the fork to see which of your equipped accessories it can enhance. While wearing the fork, hover over compatible gear to see its bonus in aqua. Swapping the fork keeps the current song, bar and spent beats. Timers keep the duration they received when they started.

| Accessory | Effect with one fork at default settings |
|---|---|
| Groove Metronome | With default settings the window expands from ±3 to ±4 ticks. Fast attacks keep a narrower window. Each duet cue accepts only its own hand. |
| Dunlop Pick | Power Chord and graze ranges grow by 20%. A graze gives two charges. Arpeggio recovers in 2.4 seconds after the riff. Shred harmonics gain 20% damage. Dash distance, the five-second riff and its 50% debt stay the same. |
| Looper Pedal | Cooldown drops to 9.6 seconds. Recording length stays the same. |
| Ghost Pocket Watch | Charges in 18 seconds. The first nonlethal hit swaps you with the ghost, which keeps firing from your old position. The next hit dismisses the ghost and starts the cooldown without moving you again. Both hits deal normal damage. A blocked destination preserves the swap. |
| Tobacco Pipe | Smoke heals 2.4 HP, breaks pursuit for 2.4 seconds and extinguishes the wearer if a pursuer lost track of them. |
| Cowboy Hat | Reserves charge 20% faster. |
| Gunpowder Bag | Blast radius grows by 10%. At level one, the blast reaches 2.2 blocks. |
| Portable High Voltage | The delay between shocks to one target falls by 20%. |
| Magazine | The ammo-saving bonus rises to 24%, still subject to the cap. A saved shot cuts its cooldown by 30%. Each pair of consecutive saves on the same gun repairs one durability. |
| Sniper Scope | The delay penalty falls to 16%. Headshots mark the target with Glowing for 3 seconds. |
| Spurs | Recoil falls by 20%. Crouching on the ground prevents recoil. |
| Bullet Shell Charm | After piercing a target, the same round inflicts Weakness on subsequent targets for 3 seconds. |
| Shotgun Shells | Two pellets of one volley hitting the same target knock it back once. |
| Ammo Belt | Switching ammo types during a firing sequence grants 1.5 seconds of Speed. |
| Slime Charm | A round that has bounced inflicts Slowness for 2 seconds. |
| Ender Halo | A returning round grants 1.5 seconds of Resistance, at most once every 6 seconds. |
| Lead Sinker | Crouch on the ground with a gun in either hand to halve incoming knockback. |
| Colorful Cocktail | Hit with three distinct randomized ammo types within 5 seconds to gain 3 seconds of Regeneration. The next mix can start 5 seconds later. |
| Gilded Coin | Intercept a hostile mob's projectile to recover 1 HP, at most once every 3 seconds. |

The fork leaves projectile count, damage, speed, size, piercing, bounce and orbit behavior unchanged. Set `resonanceBonus` and `resonanceWindow` independently under **Combat → Resonance Tuning Fork** or in the `[resonance_tuning_fork]` section of the common config. Blast radius and watch recharge use half the configured strength. Setting strength to zero disables the extra effects while leaving the timing setting independent.

**Tobacco Pipe** releases smoke on a nonlethal hit every 10 seconds. Mobs already targeting you within 8 blocks lose track of you for 2 seconds. Smoke gathers in front of their eyes. A note appears with the tuning fork. Those mobs can still target others, and new attackers can still spot you. Pipe Haze lasts 6 seconds independently. Adjust `pipeSmokeRadius` and `pipeSmokeSeconds` under `[tobacco_pipe]`.

### Other accessory settings and combinations

**Hell's Bell** tracks each attacker and target separately. Bullets, melee strikes and damage credited to you from explosions, electric shocks and notes share the same countdown. Hits still trigger your weapon and accessory effects. The target only registers a hit when the bell tolls, so armor, absorption and adaptive defenses apply once to the total. The toll uses its own non-projectile damage type, `sweet_charm_o_mine:hells_bell`. A red ripple spreads from the bell on impact.

Wearing the **Resonance Tuning Fork** on the first hit extends the countdown by 66% (40 to 66 ticks by default, rounded to the nearest tick) and increases the combined damage by 6%. Changing gear leaves pending tolls intact. Set `bellDelay` under `[hells_bell]` to change the base interval in ticks. Craft the bell with a chain above a bell, two nether bricks beside the bell and magma cream underneath.

Under **Combat → Cowboy Hat**, set the reserve limit with `reserveCapacity` and the pause in ticks with `reservePause`. The same settings appear under `[cowboy_hat]` in the common TOML. The client can hide the reserve indicator beside the hotbar. Each hand tracks its own gun. Putting it away or removing the hat clears its reserves. A shot keeps partial progress and uses ammo as usual. One burst costs one reserve, and charged guns still need to wind up.

Under **Combat → Ghost Pocket Watch**, set cooldown and ghost duration independently in seconds. The corresponding common TOML keys under `[ghost_pocket_watch]` are `watchCooldownSeconds`, `watchDurationSeconds` and `watchDamage` (percent). Each timer reads its setting when it starts. The HUD, activation chime and ticking have separate client switches.

Under **Combat → Lead Sinker**, set `sinkerRange` in blocks, `sinkerSpeed` as a percentage of launch speed and `sinkerDamageBonus` as a percentage of extra projectile damage. These settings also appear under `[lead_sinker]` in the common TOML. When equipped together, Lead Sinker replaces Ender Halo's capture distance with the total path length from each muzzle. Moving the player cannot shorten or extend that path. A full ring lets ordinary rounds fly on, while sinker rounds disappear at their limit.

Try **Pipe + Bag** for chain explosions, **Shells + Charm** to hit several ranks of enemies,
or **Pick + Groove + Looper** to replay a timed sweep or a chord.

Try **Slime Gummy + Ender Halo + Shotgun Shells + Tobacco Pipe** to fill a ring of incendiary rounds. Each round regains its full bounce count once when it enters orbit, even if it used every bounce on the way. Floor and ceiling impacts still trigger ammo effects. After the last bounce the round circles at a steady height until it hits a hostile mob. A full ring replaces its oldest round on the next return. Removing the Ender Halo clears the ring.

**Gilded Coin** lets flying rounds, orbiting rounds and instant shots from Spurs intercept incoming projectiles. The incoming projectile disappears silently. Your round triggers its block impact once at the point of contact and is spent, even with Slime Gummy. The Looper can record that impact.

### Configuration

Use Mods → Sweet Charm O' Mine → Config → Combat accessories, or edit
`config/sweet_charm_o_mine-common.toml`. The server controls combat values.
Connected clients can inspect them and change local zoom and ammo HUD options.

### 🎒 Bullet Pocket System
Different materials provide varying storage capacities:

| Material | Capacity | Fireproof | Crafting Material |
|----------|----------|-----------|-------------------|
| Copper | 1x9 (9 slots) | ❌ | Copper Ingot |
| Iron | 2x9 (18 slots) | ❌ | Iron Ingot |
| Gold | 3x9 (27 slots) | ❌ | Gold Ingot |
| Diamond | 4x9 (36 slots) | ❌ | Diamond |
| Netherite | 5x9 (45 slots) | ✅ | Netherite Ingot |

## 📋 Requirements

- **Minecraft**: 1.20.1
- **Forge**: 47.3.0+
- **Curios API**: 5.14.1+
- **Cloth Config API**: 11.1.136+
- **Guns Without Roses**: 2.4.0

## 🎮 How to Use

1. Equip a Sniper Scope in a Gear slot
2. Hold a GWR gun in your main hand
3. Press Z to cycle zoom modes: 4x → 8x → Off → 4x
4. Sneak to activate the current zoom setting

## 🌍 Localization Support

- 🇨🇳 Simplified Chinese (zh_cn)
- 🇺🇸 English (en_us)

## 📦 Installation

1. Ensure Minecraft 1.20.1 Forge is installed
2. Install Curios API, Guns Without Roses and Cloth Config API
3. Place this mod in your mods folder
4. Launch the game and enjoy enhanced firearms experience!

## Editing sounds and textures

The two ZIP files in `src/main/archives/` contain the original OGG and PNG files.
Gradle expands them during `processResources`. Run `./gradlew processResources`
to inspect the results in `build/resources/main/assets/sweet_charm_o_mine/`.

To replace a file, update its entry in the ZIP at the same relative path, such as
`backline/kick.ogg` in `sounds.zip` or `item/groove.png` in `textures.zip`.
Keep `sounds.json`, animation metadata (`.png.mcmeta`) and models in
`src/main/resources`. Avoid duplicating an archived file there.

---

*Professional weapon accessories mod for firearm enthusiasts - Sweet Charm O' Mine*
