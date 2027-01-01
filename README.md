# OpModdedChests

A Fabric mod for Minecraft **26.1.2** that:
- fills loot chests with powerful items from the other mods you have installed
- runs a deathmatch: after 30 minutes everyone is teleported to a floating colosseum with a border that closes in

## What you need

### Required
| What | Version |
|---|---|
| Minecraft: Java Edition | 26.1.2 |
| Java | 25 or newer (most launchers install it for you) |
| Fabric Loader | 0.18.4 or newer |
| Fabric API | any version for 26.1.2 |
| **At least one item mod** | any Fabric 26.1.2 mod that adds weapons, armour, tools or guns |

The mod starts without an item mod, and the deathmatch still works, but **chests keep their normal loot** because
there are no modded items to add.

### Item mods that work well
You don't need all of these. Pick any, and add the libraries listed next to them.

| Mod | Adds | Also needs |
|---|---|---|
| Vic's Point Blank | Guns and ammo | GeckoLib |
| Artifacts | Trinkets | Nothing extra |
| Advanced Netherite | Gear beyond netherite | Nothing extra |
| More Swords | Katanas, staffs, scythe | Nothing extra |
| Wizards (RPG Series) | Staffs, wands, robes | Spell Engine, Spell Power, Runes, Bundle API, Trinkets (Updated), Player Animation Library, Cloth Config, Structure Pool API, Armor Model API |
| Mythic Metals (beta, not tested with this mod yet) | Fantasy-metal gear | owo-lib, Alloy Forgery |

Other Fabric 26.1.2 item mods are picked up automatically. NeoForge and Forge mods do not work.

### Who installs what
| | Server | Each player |
|---|---|---|
| Fabric Loader and Fabric API | Yes | Yes |
| Item mods and their libraries | Yes | Yes, the same versions |
| OpModdedChests | Yes | No |

In single player, put everything in your own `mods` folder.

## How to test it
Use a **new test world**, not your main one.

### 1. Get permission to use commands
- Single player: turn **Allow Commands** on when you create the world.
- Server: type `op YourName` in the server console.

### 2. Test the chests
1. Stand in an open space and type `/opchests test`
2. Open the chest that appears.

**It works if** the chest has items from your mods, with high enchantments, and guns come with ammo.

To try another kind of chest: `/opchests test minecraft:chests/end_city_treasure`

To see which items were found: `/opchests dump`. This writes `opmoddedchests-dump.csv` in the game or server folder.

To try a real chest: `/locate structure #minecraft:village`, click the coordinates to teleport, and open a chest
in one of the houses. Only chests nobody has opened yet get the new loot.

### 3. Test the deathmatch alone
To only look around the arena, type `/opchests deathmatch arena`. Use it again to go back.

1. Type `/opchests deathmatch start`
2. After 10 seconds you should be in the arena, unable to be hurt for another 10 seconds.
3. Walk to the edge and watch the border close in. Standing outside it should hurt you.
4. Type `/opchests deathmatch stop`

**It works if** you are back where you started. Your items are safe as long as you don't die.

### 4. Test it with a friend
1. Both join, then type `/opchests deathmatch start`
2. One player beats the other.

**It works if** the winner's name appears, the beaten player watches as a spectator after respawning, and both go back
10 seconds later. The beaten player's items stay in the arena.

### 5. Test the automatic timer without waiting 30 minutes
1. In `config/opmoddedchests.json`, find `deathmatch` and set `minutesUntilStart` to `2`.
2. Type `/opchests reload`, then `/opchests deathmatch timer`
3. With two players online, the match should start by itself after 2 minutes.
4. Set it back to `30` and type `/opchests reload` when you are done.

## All commands
| Command | What it does |
|---|---|
| `/opchests test` | Places an unopened loot chest in front of you |
| `/opchests test <loot_table>` | The same, for a chosen kind of chest |
| `/opchests dump` | Lists every modded item, its score, and why any were left out |
| `/opchests reload` | Loads config changes and scans the items again |
| `/opchests deathmatch start` | Starts in 10 seconds, even with one player |
| `/opchests deathmatch stop` | Stops the match or the timer, and puts everyone back |
| `/opchests deathmatch arena` | Takes you to look around the arena. Use it again to go back |
| `/opchests deathmatch timer` | Starts the countdown again from the beginning |
| `/opchests deathmatch status` | Shows the time left |

## If something goes wrong
| Problem | What to do |
|---|---|
| The game won't start and names a missing mod | Install the library it names, for Fabric 26.1.2 |
| `/opchests` is unknown or red | You are not an operator, commands are off, or the mod is not on the server |
| "There is a block in the way" | Face an open space and try again |
| Chests only have normal loot | Check that an item mod is installed, then look at `/opchests dump` |
| Only some mods appear in a chest | Loot is random. Test a few more chests |
| A good item never appears | Add its ID to `alwaysInclude` in the config, then `/opchests reload` |
| The deathmatch says it is waiting for players | It needs 2. Use `start`, or set `minPlayers` to 1 |
| A friend can't join | Their item mods must match the server's |

## Deathmatch settings
In the `deathmatch` section of `config/opmoddedchests.json`:

| Setting | Default | Meaning |
|---|---|---|
| `enabled` | true | false turns the automatic timer off |
| `minutesUntilStart` | 30 | Counts only while someone is online |
| `minPlayers` | 2 | Players needed for it to start by itself |
| `repeat` | false | true starts the timer again after each match |
| `simpleArena` | false | true uses a plain stone platform, for devices that struggle |
| `arenaX`, `arenaY`, `arenaZ` | 10000, 260, 10000 | Middle of the arena, in the Overworld |
| `startSize` / `endSize` | 100 / 6 | Border width at the start and the end. Below 80, the arena is always the plain platform |
| `shrinkMinutes` | 5 | How long the border takes to close |
| `graceSeconds` | 10 | Safe time at the start |
| `overtimeMinutes` | 2 | Time after the border closes before it is a draw |
| `borderDamage` | 1 | Damage per second for each block outside the border |

## Chest settings
In `config/opmoddedchests.json`, which is created the first time the mod runs:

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

## Building it from the source code
1. Install JDK 25 from https://adoptium.net
2. Run `gradlew.bat build` on Windows, or `sh gradlew build` on Mac or Linux.
3. The mod is `build/libs/opmoddedchests-1.3.0.jar`.
