# Sweet Charm O' Mine

A tactical accessories mod for Minecraft 1.20.1 Forge, designed to enhance Guns Without Roses with advanced weapon attachments and utilities.

## 🎯 Key Features

### Combat accessories in 1.2

Players start with four Gear slots. Adjust the base count from 1 to 32 in Cloth Config under Combat → Gear or set `[gear].gearSlots` in the common config. Curios handles items displaced when the count shrinks. The Bullet Shell Charm also fits a Curios charm slot where available.
The separate Bullet Pocket slot and the per-gun Ammo Belt keep their 1.1 behavior.

| Item | Default effect |
|---|---|
| Dunlop Pick | A hostile near miss within 1.5 blocks has a 1–12% chance to ready a Solo. Your next shot triggers rapid follow-ups scaled to the gun's fire rate. Taking damage cancels a ready or active Solo. |
| Shotgun Shells | Double projectile count at 60% damage each. Tagged shotguns get two extra full-damage pellets instead. |
| Gunpowder Bag | Hits build a delayed charge. More hits increase the radius, damage and fuse until level 4. Fire adds a level and a second blast. Death and nearby blasts trigger charges early. |
| Tobacco Pipe | Bullets ignite for four seconds. The wearer deals 20% more damage to burning targets. |
| Bullet Shell Charm | Pierce up to three creatures, adding 30% of the initial projectile damage per penetration. Walls still stop the shot. |
| Magazine | A 20% independent chance to save ammo, with an 85% final cap. A saved shot adds one matching projectile without advancing the belt twice. |
| Sniper Scope | Gives ordinary guns 1.5× headshots and adds 0.25 to native headshot multipliers. Fire delay increases by 20%. |
| Slime Gummy | Rounds hop off the floor and ricochet off walls and ceilings, sharing eight bounces. Each impact triggers the ammo's block effect. Ground hops add lift equal to 24% of launch speed without boosting damage. |
| Ender Halo | Rounds that reach 12 blocks from the player enter a two-block orbit. Up to 12 rounds circle once every 40 ticks. Each hits one hostile mob on contact. |
| Ghost Pocket Watch | Charges for 20 seconds and stays ready until you fire. A stationary ghost mirrors that shot and subsequent volleys for 8 seconds at 35% projectile damage. The next cooldown starts when the ghost fades. |
| Lead Sinker | Rounds deal 30% more damage, leave the muzzle at 25% speed and disappear after traveling 14 blocks. Each bounce uses part of that distance. Ender Halo can capture surviving rounds at the limit if a slot is free. |
| Cowboy Hat | Each held gun banks up to 5 reserves, one per firing interval. Each reserve skips one firing cooldown. At full capacity, the sixth shot starts the normal cooldown. Firing pauses progress for 8 ticks. |

Under **Combat → Dunlop Pick**, tune the chance range, near-miss radius, danger threshold and volley window. Closer passes and higher estimated damage raise the chance. Projectiles roll once per player. Attacks from one enemy share one roll for 6 ticks. A guitar note signals readiness. Direct hits and shield blocks do not grant a Solo. Follow-up shots consume ammunition and durability as usual.

Under **Combat → Cowboy Hat**, set the reserve limit with `reserveCapacity` and the pause in ticks with `reservePause`. The same settings appear under `[cowboy_hat]` in the common TOML. The client can hide the reserve indicator below the crosshair. Each hand tracks its own gun. Putting it away or removing the hat clears its reserves. A shot keeps partial progress and uses ammo as usual. One burst costs one reserve, and charged guns still need to wind up.

Under **Combat → Ghost Pocket Watch**, set cooldown and ghost duration independently in seconds. The corresponding common TOML keys under `[ghost_pocket_watch]` are `watchCooldownSeconds`, `watchDurationSeconds` and `watchDamage` (percent). Each timer reads its setting when it starts. The HUD, activation chime and ticking have separate client switches.

Under **Combat → Lead Sinker**, set `sinkerRange` in blocks, `sinkerSpeed` as a percentage of launch speed and `sinkerDamageBonus` as a percentage of extra projectile damage. These settings also appear under `[lead_sinker]` in the common TOML. When equipped together, Lead Sinker replaces Ender Halo's capture distance with the total path length from each muzzle. Moving the player cannot shorten or extend that path. A full ring lets ordinary rounds fly on, while sinker rounds disappear at their limit.

Try **Pipe + Bag** for chain explosions, **Shells + Charm** to hit several ranks of enemies,
or **Pick + Magazine** for rapid volleys driven by ammo savings.

Try **Slime Gummy + Ender Halo + Shotgun Shells + Tobacco Pipe** to fill a ring of incendiary rounds. Each round regains its full bounce count once when it enters orbit, even if it used every bounce on the way. Floor and ceiling impacts still trigger ammo effects. After the last bounce the round circles at a steady height until it hits a hostile mob. Extra shots fly on when the ring is full. Removing the Ender Halo clears the ring. Orbiting rounds do not intercept incoming projectiles.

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

---

*Professional weapon accessories mod for firearm enthusiasts - Sweet Charm O' Mine*
