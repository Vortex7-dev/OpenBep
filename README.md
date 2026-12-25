# OpenBep

[![Build](https://github.com/Vortex7-dev/OpenBep/actions/workflows/build.yml/badge.svg)](https://github.com/Vortex7-dev/OpenBep/actions/workflows/build.yml)

Unofficial fork of the BepHax Meteor addon, released under the **GNU General Public License v3.0**.
Not affiliated with the upstream project; please do not report issues with this fork upstream.

**This is absolutely vibecoded, but who cares bc Bephax is also vibecoded 😂**
## Feel free to make some pull requests in order to improve it, they are all welcome!!

Version **1.6.2**, built for six Minecraft targets from one branch: **1.21.11**, **1.21.8**, **1.21.5**,
**1.21.4**, **26.2** and **26.3**. It registers **77 modules** (54 Bephax, 23 BepHunt; 76 on 1.21.4, 1.21.5
and 1.21.8), **23 commands**, **10 HUD elements** and **165 mixin entries** on 1.21.11 (153 on 1.21.4 and
1.21.5, 158 on 1.21.8), 148 on 26.2 and 149 on 26.3.

## Installation

```bash
./gradlew buildAll          # every target, or :v1_21_8:build for one
```

Each target writes its jar to `<module>/build/libs/`, e.g. `v1_21_8/build/libs/OpenBep-1.21.8-1.6.2.jar`.
Copy the one matching your Minecraft version into `.minecraft/mods` and start the game with Fabric and Meteor Client.

## Requirements

Taken from each target's `fabric.mod.json` (`depends` / `suggests`) and from what the code imports.
The Minecraft, Meteor and Baritone versions below are the 1.21.11 values; every module's
`gradle.properties` pins its own.

| Mod | Version | Status |
|-----|---------|--------|
| Minecraft | 1.21.11, 1.21.8, 1.21.5, 1.21.4, 26.2 or 26.3 | Required (`depends`), one build per version |
| Java | 21+ for the 1.21.x targets, 25 for the 26.x targets | Required (`depends: java >= 21` on the 1.21.x track, `>= 25` on the 26.x track) |
| [Meteor Client](https://meteorclient.com) | 1.21.11-SNAPSHOT | Required (`depends: meteor-client`) |
| [XaeroPlus](https://github.com/rfresh2/XaeroPlus) | any | Required (`depends: xaeroplus`) |
| [Xaero's Minimap](https://modrinth.com/mod/xaeros-minimap) | any | Required (`depends: xaerominimap`) |
| [Xaero's World Map](https://modrinth.com/mod/xaeros-world-map) | any | Required (`depends: xaeroworldmap`) |
| [Fabric API](https://modrinth.com/mod/fabric-api) | networking-api-v1 | Needed at runtime: `VanityESP` uses `ClientPlayConnectionEvents`; not declared in `fabric.mod.json` |
| [Baritone](https://github.com/cabaletta/baritone) | Meteor build | `suggests` only, but 20 source files import `baritone.api.*` (including `miner`, `chest-tracker`, `auto-regear`, `kit-maker` and `pearl-loader`) |
| [Litematica](https://modrinth.com/mod/litematica) | any | `suggests`; `printer` checks `FabricLoader.isModLoaded("litematica")` and warns if missing |
| [MaLiLib](https://modrinth.com/mod/malilib) | any | `suggests`; needed by Litematica |
| [ViaFabricPlus](https://modrinth.com/mod/viafabricplus) | any | Optional, detected by `ViaProtocolUtil`; protocol-dependent options fall back to the native protocol without it |

Fabric Loader `0.20.1` is the version the build compiles against; the mod does not pin a loader version.

## Modules (77)

The 1.21.11 target registers all 77. 1.21.4, 1.21.5 and 1.21.8 register 76: `spear-lunge` needs the spear
and its Lunge enchantment, which arrived in 1.21.11. The 26.x targets register 73: `coord-hider`, `farm-lag`,
`grim-ghost-jump` and `logout-goal` are not on that track.

### Bephax — 54

| Module ID | Class | Description |
|-----------|-------|-------------|
| `AutoSmith` | `AutoSmith` | Automatically upgrade gear or trim armor in smithing tables. |
| `bep-mine` | `BepMine` | Mines blocks faster |
| `printer` | `Printer` | Builds the selected Litematica schematic with Grim-safe placement and correct block orientation. |
| `unfocused-fps` | `UnfocusedFpsLimiter` | Limits the FPS while the window is unfocused or the game has had no input for a while. |
| `shulker-overview` | `ShulkerOverviewModule` | Overlays most common item icon on shulker boxes in inventory. |
| `ItemSearchBar` | `ItemSearchBar` | Search and highlight items in inventory and containers. |
| `phase` | `Phase` | Phases through solid blocks with an ender pearl throw. |
| `PearlLoader` | `PearlLoader` | Anti-AFK loop with pearl loading capability |
| `wheel-picker` | `WheelPicker` | GTA-style wheel menu for quick macros and actions. |
| `NoHurtCam` | `NoHurtCam` | Removes the hurt camera tilt and shake effect when taking damage. |
| `web-chat` | `WebChat` | Displays Minecraft chat in a web browser with coordinate tracking. |
| `livemessage` | `LiveMessage` | Advanced DM management system with GUI and IRC. |
| `miner` | `Miner` | Uses Baritone to mine selected blocks and stores in shulkers via ender chest. |
| `replenish` | `Replenish` | Refills hotbar stacks and replaces exhausted items. |
| `ghost-mode` | `GhostMode` | Allows you to keep playing after you die. Works on Forge, Fabric and Vanilla servers. |
| `auto-breed` | `AutoBreed` | Feeds every breedable mob in reach the moment it can actually breed. |
| `stash-mover` | `StashMover` | Automatically moves items between stash areas using pearl loading |
| `kit-maker` | `KitMaker` | Builds named kit shulkers: gathers indexed items, fills an empty shulker, renames it at an anvil and outputs it. |
| `kill-effects` | `KillEffects` | Displays effects when entities die. |
| `Map Copier` | `MapDuplicator` | Automatically duplicates all maps using inventory crafting. |
| `NoJumpDelay` | `NoJumpDelay` | Removes the delay between jumps. |
| `chest-tracker` | `ChestTrackerModule` | Track items in containers. |
| `stash-sorter` | `StashSorter` | Sorts a stash from the ChestTracker index: each shulker kind gets its own chest, loose items their own or one mixed chest. Mark the area with '.sorter area'. |
| `container-tooltips` | `ContainerTooltips` | Shows container contents when looking at tracked containers or shulkers in item frames. |
| `piston-push` | `PistonPush` | Pushes phased or sheltered players into open space with a piston and redstone block. |
| `grim-air-place` | `GrimAirPlace` | Places a block where your crosshair is pointing at. |
| `grim-scaffold` | `GrimScaffold` | Places blocks under you with Grim-compatible packets and rotations. |
| `grim-entity-boost` | `GrimEntityBoost` | Adds motion using a local estimate of Grim's entity-pushing uncertainty. |
| `grim-shulker-launch` | `GrimShulkerLaunch` | Adds motion using local estimates of Grim's shulker collision uncertainty. |
| `grim-glide` | `GrimGlide` | Holds a gliding flight at the pitch Grim predicts, with the rocket aligned to the sent aim. Optional durability-free chest swap. |
| `trident-fly` | `TridentFly` | Rocketless elytra flight with a Riptide trident, open air, any height. In rain only the trident is needed; with no rain the fake block and water are sent for the anticheat, and a 1.21.1 or older connection (or dry-weather) flies on the trident alone. Needs a Riptide trident, a spyglass, shield or enchanted golden apple, any full block and, when it has to fake water, a water bucket. Turn on chest-swap for no wear. |
| `spear-lunge` | `SpearLunge` | Hold jump in the air with a Lunge spear: on a full charge the spear's own stab goes out and the server works the dash out from the look it holds. Swaps the spear in from the hotbar and puts a level look on the wire for the stab tick. 1.21.11 and 26.x only. |
| `mount-fly` | `MountFly` | Flies the mob or boat you ride: WASD steer, jump climbs, sprint descends. Bypass modes cover the flight: NaN steering through ViaFabricPlus, a pig stack in a boat, a fake ice road laid under a boat, or Riptide dashes pushed by ice pads on a horse. |
| `stripper` | `Stripper` | Strips and breaks logs after you place the first one |
| `auto-craft` | `AutoCraft` | Advanced crafting automation with configurable buttons. Loop mode crafts until materials run out. |
| `macro-recorder` | `MacroRecorder` | Records player actions to a macro file. |
| `macro-player` | `MacroPlayer` | Plays back recorded macro files. |
| `2b2t-API` | `Api2b2t` | Controls how 2b2t.vc API responses are displayed in-game. |
| `proximity` | `Proximity` | Proximity chat, head pats and emotes with nearby ProxChat/PatPat users. |
| `emote-wheel` | `EmoteWheel` | Radial menu to quickly play emotes. Hold the key, aim and release. |
| `disconnect-sound` | `DisconnectSound` | Plays a sound when the Disconnected Screen appears (e.g., when kicked). by Meteorist Addon |
| `auto-respond` | `AutoRespond` | Automatically respond when someone says a specific word or phrase. |
| `word-blacklist` | `WordBlacklist` | Takes the words you list out of chat, direct messages, nametags and signs, or swaps them for your own. Only what you see changes. |
| `2b2tInvFix` | `InvFix2b2t` | Fixes ghost items and provides a reversed bundle preview. Credit: Enderkill98 |
| `visual-range-notifier` | `VisualRangeNotifier` | Notifies when players enter visual range or selected items appear on the ground, optionally to Discord. |
| `anti-spawn-set` | `AntiSpawnSet` | Prevents setting your spawn point on beds or respawn anchors. |
| `angle-calculator` | `AngleCalculator` | Continuously locks your view towards a target coordinate to travel straight along it (highway trails). |
| `ghost-container` | `GhostContainer` | Adds a button that leaves a container without sending the close packet, keeping it open server-side. |
| `grim-ghost-jump` | `GrimGhostJump` | Jump in mid-air onto a block only the anticheat sees. Hold jump while falling with full blocks in the hotbar. |
| `logout-goal` | `LogoutGoal` | Disconnects when you reach a chosen coordinate in a dimension. |
| `coord-hider` | `CoordHider` | Hides coordinates in the F3 debug screen and Xaero's minimap and world map. |
| `farm-lag` | `FarmLag` | Cuts client-side lag in redstone and item farms: adaptive mode, skips particles (keeps important ones), block sounds, piston animation, dropped items, block entities and farm entities, freezes idle items and defers chunk rebuilds; optional stats HUD. |
| `NewChunks` | `NewChunks` | Highlights freshly generated chunks as flat tiles at a chosen height (bedrock by default, or the player's feet). |
| `AntiCheat` | `AntiCheat` | Central anticheat hardening: outgoing packet limiter (2b2t-style windows), swing filters (place/hit/mining) and strict block placement direction (NCP/Grim). |

### BepHunt — 23

| Module ID | Class | Description |
|-----------|-------|-------------|
| `yaw-lock` | `YawLock` | Locks your yaw to the closest 45-degree increment. |
| `sign-render` | `SignRender` | Renders sign text through walls with advanced clustering. |
| `y-cam` | `YCam` | Lock camera Y to a configurable level while following player X/Z. Look around freely with mouse. |
| `ElytraSwap` | `ElytraSwap` | Automatically swaps elytras when they reach low durability. |
| `waypoint-follower` | `WaypointFollower` | Advanced waypoint following system with multi-dimensional flight support |
| `auto-regear` | `AutoRegear` | Automatically creates a platform and restocks rockets/elytras from ender chest |
| `ElytraBounce` | `ElytraBounce` | Elytra fly with some more features. |
| `RocketFly` | `RocketFly` | Maintains a level Y-flight with fireworks and smooth pitch control. |
| `RocketBoost` | `RocketBoost` | Changes firework flight velocity using a local Grim-model estimate. Server acceptance is unverified. Light rockets yourself or with a flight module. |
| `ElytraRecast` | `ElytraRecast` | Flight recovery fallback. Monitors and recovers when you stop flying or drop too low. |
| `control-fly` | `ControlFly` | Elytra steering, rocket scheduling and optional modeled flight controls. |
| `auto-portal` | `AutoPortal` | For the Base Hunter who has places to be. By Stash Hunt Addon (Jeff) |
| `Pitch40` | `Pitch40` | Pitch40 elytra travel: rockets spent only where they pay, optional RocketBoost, ElytraRecast as safety net and a durability-free chest swap. |
| `elytra-mace` | `ElytraMace` | Mace dive from the elytra: the target's course predicted, the glide flown onto it, the server's glide flag dropped for one packet-timed smash, then straight back up and away. |
| `TrailFollower` | `TrailFollower` | Automatically follows trails in all dimensions. |
| `VanityESP` | `VanityESP` | Unified ESP for decorative items and special blocks. |
| `flow-esp` | `FlowESP` | Chunk activity detector via fluid spread analysis |
| `cave-air` | `CaveAirESP` | Detects portal-shaped disturbances in cave air |
| `rotation-detector` | `RotationDetector` | Detects horizontal blocks that only spawn vertical naturally. |
| `ODMob` | `ODMob` | Detects out-of-dimension mobs that came through portals. |
| `arealoader` | `AreaLoader` | Loads chunks in a rectangle to a point or in an endless spiral around you. Useful with StashFinder or map-saving mods. |
| `LoreLocator` | `LoreLocator` | Slot highlighter for rare, unique, and anomalous items. |
| `stash-finder` | `StashFinder` | Finds player stashes and bases in the chunks the server sends, and tells them apart from vanilla structures. |

## Commands (23)

Typed in chat with a leading dot.

| Command | Class | Description |
|---------|-------|-------------|
| `.setinput` | `SetInput` | Start input area selection for StashMover module |
| `.setoutput` | `SetOutput` | Start output area selection for StashMover module |
| `.stashstatus` | `StashStatus` | Check StashMover areas and configuration |
| `.setclear` | `SetClear` | Clear all StashMover area selections |
| `.enemy` | `EnemyCommand` | Manage friends marked as enemies |
| `.coordinates` | `Coordinates` | Copies your coordinates to the clipboard. |
| `.firstseen2b2t` | `FirstSeen2b2t` | Check when a player was first seen on 2b2t. |
| `.lastseen2b2t` | `LastSeen2b2t` | Check when a player was last seen on 2b2t. |
| `.playtime2b2t` | `Playtime2b2t` | Check the total playtime of a 2b2t player. |
| `.stats2b2t` | `Stats2b2t` | View comprehensive stats for a 2b2t player. |
| `.kills2b2t` | `Kills2b2t` | View kill history or top killers on 2b2t. |
| `.deaths2b2t` | `Deaths2b2t` | View death history or most deaths on 2b2t. |
| `.chats2b2t` | `Chats2b2t` | View chat history for a player on 2b2t. |
| `.connections2b2t` | `Connections2b2t` | View join/leave history for a 2b2t player. |
| `.topplaytime2b2t` | `TopPlaytime2b2t` | View playtime leaderboard for 2b2t. |
| `.sessionlimit2b2t` | `SessionLimit2b2t` | Check non-priority session kick time on 2b2t. |
| `.wordcount2b2t` | `WordCount2b2t` | Check how many times a word was said on 2b2t. |
| `.isbot2b2t` | `IsBot2b2t` | Check if a player is a suspected bot on 2b2t. |
| `.chesttracker` | `ChestTrackerCommand` | Search for items in tracked containers. |
| `.stashsorter` | `StashSorterCommand` | Controls the stash sorter. |
| `.wf` | `WaypointFollowerCommand` | Waypoint Follower commands |
| `.irc` | `IrcCommand` | IRC chat commands for LiveMessage |
| `.emote` | `EmoteCommand` | Play an emote, visible to nearby ProxChat users. |

## HUD elements (10)

Registered in the `Bephax` HUD group.

| Element ID | Class | Description |
|------------|-------|-------------|
| `item-counter` | `ItemCounterHud` | Displays selected items and their inventory counts. |
| `printer-materials` | `PrinterHud` | Lists the materials the Litematica placement still needs. |
| `EntityList` | `EntityList` | Displays nearby entities in a list. |
| `DimensionCoords` | `DimensionCoords` | Displays coordinates for both overworld and nether dimensions. |
| `SpeedKMH` | `SpeedKMH` | Displays movement speed in KM/H. |
| `DubCounter` | `DubCounterHud` | Displays count of all containers in render distance for 2b2t looting. |
| `MobInfo` | `MobInfo` | Track mob spawns and density. |
| `movement-status` | `MovementStatusHud` | Displays your current sneaking and sprinting status. |
| `TimerSpeed` | `TimerSpeedHud` | Displays the current Timer module multiplier. |
| `elytra-helper` | `ElytraHelperHud` | Central flight info panel: elytra durability, flight time estimates, session stats, and hunt module status. |

## Mixins (165 entries on 1.21.11, 153–158 on 1.21.4–1.21.8, 148–149 on 26.x)

Both configs use `bep.hax.BepMixinPlugin` as plugin.

* **`bep.mixins.json`** — required, `defaultRequire: 1`: 1 common mixin (`PlayerEntityMixin`) plus
  107 client mixins on the 1.21.x track and 90 on the 26.x track. On 1.21.4, 1.21.5, 1.21.8 and 26.3 the
target configs override a few entries (153, 153, 158 and 149 entries in total).
* **`bep-meteor.mixins.json`** — `required: false`, `defaultRequire: 0`: 3 client mixins
  (`PeekScreenMixin`, `ContainerInventoryScreenMixin`, `ViaClientVehicleStorageMixin`) and 54 Meteor mixins
  (combat, inventory, highway builder, GUI widgets and the `lang.*` localisation layer), the same on both
  tracks.

Meteor Client itself is not modified; these are mixins into its classes.

## Building

GitHub Actions builds every target on pushes to `main`, pull requests and manual runs
(`.github/workflows/build.yml`), and publishes a release with all six jars when a `v*` tag
matches `mod_version` (`.github/workflows/release.yml`).

### Layout

Everything lives on `main`: one Gradle subproject per Minecraft target, so there is no
per-version branch to maintain.

```
src/common/shared/     sources with no Minecraft API, identical for every target
src/common/yarn/       sources shared by the Yarn targets (from 1.21.11)
src/common/mojang/     sources shared by the Mojang-mapped targets (from 26.2)
v1_21_11/ ... v26_3/    one subproject per target: only the files that differ from its
                       track, exclude.txt for files it drops, gradle.properties,
                       bep.build.accesswidener (compile-time) and bep.accesswidener
gradle/openbep.gradle  the build logic every module applies
libs/yarn, libs/mojang third-party mod jars (their intermediary names differ per track)
scripts/               audit-mixins.py, check-i18n.py and override-audit.mjs
```

A module compiles `src/common/shared`, `src/common/<track>` and its own `src/main`
overrides, where a module file shadows the shared one. A file belongs in
`src/common/shared` only while it is byte-identical in both tracks; anything that names a
Minecraft class goes in `src/common/<track>` and is written twice. `scripts/override-audit.mjs`
prints how many files still shadow each track and which of them are pure mapping renames.
To change shared code, edit `src/common`; to diverge for one
version, drop the file under that module.

```bash
./gradlew buildAll            # every target
./gradlew :v26_3:build        # one target
python3 scripts/audit-mixins.py   # every mixin target/member against the real jars
python3 scripts/check-i18n.py     # translation parity
```

| Tool | Version | Source |
|------|---------|--------|
| JDK | 25 (Loom 1.19.7 needs it to run Gradle); the 1.21.x code is compiled with `--release 21`, the 26.x code with `--release 25` | `gradle/openbep.gradle` |
| Gradle | 9.8.0 | `gradle/wrapper/gradle-wrapper.properties` |
| Fabric Loom | 1.19.7 | `build.gradle.kts` |
| Yarn mappings | per module, e.g. 1.21.11+build.6 | `<module>/gradle.properties` |
| Minecraft | per module: 1.21.11, 1.21.8, 1.21.5, 1.21.4, 26.2, 26.3 | `<module>/gradle.properties` |
| Meteor Client | per module, e.g. 1.21.11-SNAPSHOT | `<module>/gradle.properties` |

XaeroPlus, XaeroMinimap, XaeroWorldMap, Litematica and MaLiLib are resolved from the jars in
`libs/yarn` or `libs/mojang`. LambdaEvents 2.4.2 and caffeine 3.2.0 are nested into the built jar, and
oshi-core 6.8.3 on the 26.x track; Loom adds them to the `jars` list in `fabric.mod.json` itself.

## License

GNU General Public License v3.0 — full text in [LICENSE](LICENSE).

PatPat assets keep their own terms: `LICENSE-LGPL-3.0-PatPat.txt` and `PATPAT-NOTICE.txt`.

## Disclaimer

Designed for anarchy servers such as 2b2t.org. Use responsibly.
