# OpModdedChests

Fabric mod for Minecraft 26.1.2 (Java 25). Fills generated loot chests with strong gear from your other mods.

## Build
1. Install JDK 25 (https://adoptium.net) and check that `java -version` says 25.
2. In this folder run `gradlew.bat build` (Windows) or `sh gradlew build` (Mac/Linux). It needs internet access.
3. Use `build/libs/opmoddedchests-1.2.0.jar`.

## Install
Put these in the `mods` folder of a Fabric 26.1.2 instance: this jar, Fabric API 26.1.2, and your item mods
with their dependencies. On a multiplayer server, only the server needs this jar.

## Commands (operator, or cheats on)
| Command | What it does |
|---|---|
| `/opchests test [loot_table]` | Places an unopened loot chest in front of you |
| `/opchests dump` | Writes `opmoddedchests-dump.csv` to the game folder: each modded item, its score, and why it was left out |
| `/opchests reload` | Re-reads the config and rescans items (`/reload` does this too) |
| `/opchests deathmatch ...` | See Deathmatch below |

## Deathmatch
After 30 minutes of play, everyone is teleported to an arena in the sky. The world border closes in until one player
is left, then everybody goes back to where they were. Late and beaten players watch. Items dropped on death stay dropped.

| Command | What it does |
|---|---|
| `/opchests deathmatch start` | Starts in 10 seconds, even with one player, for testing |
| `/opchests deathmatch stop` | Stops the match or the timer and puts everything back |
| `/opchests deathmatch timer` | Starts the timer again from the beginning |
| `/opchests deathmatch status` | Shows the time left |

Settings are in the `deathmatch` section of the config: `enabled`, `minutesUntilStart` (30), `minPlayers` (2),
`repeat` (false), arena position, `startSize` (100), `endSize` (6), `shrinkMinutes` (5), `graceSeconds` (10),
`overtimeMinutes` (2) and `borderDamage` (1).

## Item mods that work well with it (all have Fabric 26.1.2 builds)
Vic's Point Blank, Mythic Metals, Advanced Netherite, Artifacts, Wizards (RPG Series), More Swords.
Install each one's required libraries too; its download page lists them.

## Config: `config/opmoddedchests.json` (created on first launch)
| Setting | Default | Meaning |
|---|---|---|
| `mode` | `INJECT` | `INJECT` keeps vanilla loot, `REPLACE` removes it |
| `minRolls` / `maxRolls` | 6 / 15 | OP items per chest, not counting paired ammo |
| `maxStacksPerContainer` | 27 | Total stack limit, original loot included |
| `modWhitelist` / `modBlacklist` | auto-detect | Mod IDs to use or ignore |
| `itemBlacklist` | creative, debug, etc. | Exact IDs or regex, e.g. `"create:.*casing"` |
| `alwaysInclude` | 2 More Swords weapons | Items to add even if they score low, same format as `itemBlacklist` |
| `onlyIncludeRareOrHighTier` | true | Only rare/epic items, or items scoring `highTierScore` or more |
| `maxAttackDamage` / `maxArmorPerPiece` | 200 / 40 | Anything stronger is treated as a dev item |
| `balanceMods`, `modPriority` | true, all equal | How often each mod appears |
| `maxItemsPerModPerChest` | 4 | Mixes mods: at most this many main items from one mod per chest |
| `autoEnchantGear`, `enchantLevelBoost` | true, 5 | Levels above the vanilla maximum, never more than double it |
| `enchantLevelCaps` | 3 entries | Limits for enchantments that misbehave at high levels |
| `pairAmmoWithGuns`, `ammoStacksPerGun` | true, 2 | Matching ammo next to each gun |
| `allowModdedStructureChests` | true | Also fill chests from modded structures |
| `chestTablePatterns` / `tableBlacklist` | see file | Which loot tables count as chests |

Chests that have already been opened are not refilled.
