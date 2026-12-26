# Hytale facts checked against the 0.8.3 server source (CC-863)

Every fact here was read in the decompiled 0.8.3 server source, not run. Paths are relative to
`com/hypixel/hytale/`. "Only a game run can show" lists what the source cannot settle. Checked 2026-12-26.
Facts that cite a class and method are safe to design on; the rest is marked. Re-check after a Hytale update
(`docs/platforms.md`, "Updating Hytale").

## 1. World map: providers and markers

| Fact | Where |
|---|---|
| The world's own map is an `IWorldMap` with `getWorldMapSettings()`, `generate(world, w, h, chunks)`, `generatePointsOfInterest(world)` and `shutdown()`. It is chosen by `WorldConfig.setWorldMapProvider(IWorldMapProvider)`, a world setting (the world-settings command resets it to the default); I found no plugin in the source that replaces it. | `server/core/universe/world/worldmap/IWorldMap.java`, `provider/IWorldMapProvider.java`, `world/WorldConfig.java:614` |
| Markers come from `WorldMapManager.MarkerProvider`: one method, `update(World, Player, MarkersCollector)`. `addMarkerProvider(key, provider)` puts it into a `ConcurrentHashMap` (a second `put` under the same key replaces the first). The source itself says the map should become a registry that follows plugin enable/disable (`TODO` at line 299), so a provider is **not** removed when its plugin stops: remove it ourselves. | `worldmap/WorldMapManager.java:71, 295-302, 670` |
| The manager adds its own providers in its constructor under the keys `spawn`, `playerIcons`, `death`, `respawn`, `personal`, `shared`, `poi`; built-in plugins add theirs on `AddWorldEvent` under `warps`, `portals`, `objectives`, `prefabs`. A key of ours must not clash with these. | `worldmap/WorldMapManager.java:103-109`, `builtin/teleport/TeleportPlugin.java:143`, `builtin/portals/PortalsPlugin.java:102`, `builtin/adventure/objectives/ObjectivePlugin.java:778`, `builtin/buildertools/BuilderToolsPlugin.java:551` |
| `AddWorldEvent` is dispatched when a world is added. A plugin that starts later does **not** get it for worlds that exist already: go through `Universe.get().getWorlds()` at start and also listen for the event. | `server/core/universe/Universe.java:1220` |
| Every provider is asked again on every map update of every player (`for provider in markerProviders.values()`), and only the markers that changed since the last time are sent (`doesMarkerNeedNetworkUpdate`: name, image, size, compass image, components). So a provider added late is picked up by an open map at the next update, and a marker that never changes costs no packet. A marker without a position is refused with a warning. | `worldmap/markers/MapMarkerTracker.java:78-149` |
| The update only runs while `world.isCompassUpdating()`. | `server/core/universe/world/WorldMapTracker.java:187` |

Statement corrected: "the particle id/IWorldMap shape is unverified" (source-control.md:45) is now settled: the
shape is above, and the only place the map's own provider is set is `WorldConfig`. A late-registered provider is picked
up (source-map-look.md:67). "A world loaded before the plugin would be missed" (source-map-look.md:64) is right.

Only a game run can show: whether another mod that edits the map directly (a map-exploration mod) coexists with our
provider in the same world; how long the client takes to show a new marker; the cost with many markers and players.

## 2. Particles

| Fact | Where |
|---|---|
| `ParticleUtil.spawnParticleEffect(name, position, componentAccessor)` sends to every player within `DEFAULT_PARTICLE_DISTANCE` = 75 blocks. | `server/core/universe/world/ParticleUtil.java:30-46` |
| The overloads that take `List<Ref<EntityStore>> playerRefs` send **only to those players**: a list of one reference spawns it for one player. They also take rotation, scale, colour and a maximum duration. | `ParticleUtil.java:71-118, 400-445` |
| The call only builds a `SpawnParticleSystem(name, ...)` packet and writes it with `writeNoCache`. It does **not** check that the name exists. A check is possible: `ParticleSystem.getAssetMap()` (a `DefaultAssetMap<String, ParticleSystem>`). | `ParticleUtil.java:434-443`, `server/core/asset/type/particle/config/ParticleSystem.java:80-86` |
| `CancelParticleSystems` exists as a packet; the spawn call takes a `maxDuration` (0 by default). | `protocol/packets/world/CancelParticleSystems.java` |

Statement corrected: "spawning to one player only is possible through the API they use" (source-control.md:65):
yes. "The particle id must exist in 0.8.3 assets (not checked)": the call does not check, so we check with
`ParticleSystem.getAssetMap()` before we send.

Only a game run can show: whether a given particle id looks right, how many the client draws before it slows down, and
what a missing id does in the client (the server sends it without a check).

## 3. Debug shapes

| Fact | Where |
|---|---|
| `DebugUtils.add(world, shape, matrix, color, time, flags)`, `addSphere`, `addCube`, `addCone`, `addArrow`, `addText` and `clear(world)` exist. `time` is in seconds. If called off the world thread it moves itself to the world. | `server/core/modules/debug/DebugUtils.java:156-390` |
| They are sent to **every player in the world** (`send` loops `world.getPlayerRefs()`), so they cannot be limited to one viewer through this class. For one viewer, build the `DisplayDebug` packet and write it to that player's `getPacketHandler()` ourselves. | `DebugUtils.java:243-247` |
| `clear(world)` removes all shapes of all players in the world, also those of other plugins and of Hytale's own debug commands. | `DebugUtils.java:271-277` |
| Text is cut to 4096 UTF-8 bytes. | `DebugUtils.java:132` |

Only a game run can show: whether the client draws shapes for a player without an admin or creative setting, and
whether a long-lived shape (long `time`) is dropped when the player changes world.

## 4. Break events from code

| Fact | Where |
|---|---|
| `BlockHarvestUtils.performBlockBreak(...)` fires `BreakBlockEvent` (a cancellable ECS event) when an instigating entity `ref` is given; if the event is cancelled the block is re-sent and nothing breaks. When `ref` is null it fires `EnvironmentBreakBlockEvent` instead. | `server/core/modules/interaction/BlockHarvestUtils.java:582-624` |
| A second path, in the same class, also constructs `BreakBlockEvent` (with no held item). | `BlockHarvestUtils.java:902-907` |
| These are the **only** two places that construct `BreakBlockEvent` (lines 610 and 902). `EnvironmentBreakBlockEvent` is also fired by the fluid tickers (`asset/type/fluid/FluidTicker.java:156`, `FireFluidTicker.java:305`: fluid and fire destroying a block). `BlockOperations.setBlock(... BlockType.EMPTY ...)` (what a plain "set to air" uses, as in `BlockHarvestUtils.java:888`) fires none. So a break made by `setBlock` is invisible to protection mods; a break made by `performBlockBreak` with a `ref` is not. | grep of `new BreakBlockEvent(` in the whole source |
| `BreakBlockEvent.getTargetBlock()` can change the position (the code reads it back after the event). | `BlockHarvestUtils.java:621, 909` |

Statement corrected: "Unverified: whether Hytale fires a break event for a code-made break" (source-tech.md:126) and
"I conclude no break event fires" (source-tech.md:107): both right for `setBlock`, and a code-made break through
`performBlockBreak` with an entity does fire one. ControlCore's block changes (`HytaleWorldBlocks`) should keep going
through our own claim check, and a machine that must be refused by protection mods should break through
`performBlockBreak` with its owner's reference. That is a design choice, not built.

Only a game run can show: which other mods cancel the event, the order they run in, and what a cancelled break leaves on
the client.

## 5. Trigger volumes

| Fact | Where |
|---|---|
| Hytale has a built-in trigger-volume plugin: `TriggerVolumesPlugin.get().getManagerResourceType()` gives the per-world `TriggerVolumeManager` resource (`register(id, VolumeEntry)`, `unregister`, `getVolume`, `getVolumes`, `hasActiveRule(pos, ruleClass)`). It has a `BuilderCodec` (`TriggerVolumeManager.CODEC`); I did not read where it is saved. | `builtin/triggervolumes/TriggerVolumesPlugin.java:90, 326`, `manager/TriggerVolumeManager.java:58, 205-214, 391-429` |
| Shapes: `BoxShape`, `SphereShape`, `CylinderShape`. Events: `VOLUME_CREATE, ENTER, EXIT, TICK, TAG_ADDED, TAG_REMOVED, BLOCK_PLACED, BLOCK_BROKEN, BLOCK_USED, SIGNAL_RECEIVED, ENTITY_DIED`. A plugin may register its own event type. | `shape/*.java`, `effect/TriggerEventType.java:28-38` |
| Rules (deny while inside): `NoBuildRule`, `NoDestroyRule`, `NoUseRule`, `NoHarvestRule`, `NoDoorOpenRule`, `NoDamageRule`, `NoHealRule`, `NoTickRule`, plus `FlyRule`, `DamageMultiplierRule`, `CreativePlacementRule`. **There is no rule that refuses leaving.** | `effect/builtin/rules/*.java` |
| Effects are bound to an event type (the `SetWeatherEffect` documentation names `EXIT`). Effects present: `TeleportEffect`, `SetVelocityEffect`, `SetGameModeEffect`, `SetWeatherEffect`, `SendMessageEffect`, `GiveItemEffect`, `RunRootInteractionEffect`, `PlaceBlockEffect`, `EntityEffectEffect` and others. A volume can therefore, as far as I read, **send a player back after they have left**; I found nothing that stops them leaving. I did not read how an effect is bound to `EXIT`. | `effect/builtin/*.java` |
| Whether a player triggers volumes in creative is a per-player creative setting, `activateTriggerVolumes`. | `server/core/modules/entity/player/PlayerCreativeSettings.java:14-24` |
| The plugin also listens to `BreakBlockEvent`, so volume rules see breaks from `performBlockBreak` (section 4). | `system/TriggerVolumeBlockEventSystems.java:75`, `TriggerVolumeRuleSystems.java:275` |

Statement corrected: "whether a volume can refuse leaving" (source-creatures-powers.md:172): it cannot; use an `EXIT`
teleport effect, accept the player is outside for a moment, and expect problems with a player who is faster than the
effect. "Trigger volumes listed as a base capability" is right.

Only a game run can show: the delay between leaving and the teleport; whether an ordinary mod can register volumes at
runtime without the builder tools; how a volume behaves in a world without the plugin's data.

## 6. Chat, private messages, mutes, bans (moderation design)

| Fact | Where |
|---|---|
| A line typed in the chat box that starts with `/` goes to `CommandManager.handleCommand` and is **never** a `PlayerChatEvent`. A line starting with `.` is refused. Only other lines make a `PlayerChatEvent` (async, cancellable), whose targets already leave out players who hide the sender. A cancelled event is not logged and not sent. | `server/core/io/handlers/game/GamePacketHandler.java:462-508` |
| So a chat filter or anti-spam on `PlayerChatEvent` never sees a command. `/say` (alias `broadcast`) broadcasts to everyone without the chat event. I found **no private-message command** of Hytale's own: a search for `msg`, `tell`, `whisper`, `pm`, `dm`, `reply` as command names or aliases finds nothing (the only command named `message` is an NPC one); a command registered from a source I did not search would be missed. So ControlCore's own `/cc-msg` is the only private message and its filter belongs in `MessagesApi.send`. | `server/core/console/command/SayCommand.java`, `server/npc/commands/NPCMessageCommand.java:52` |
| Hytale has **no text mute**. Its only mute is the voice one: `VoiceModule.mutePlayer / unmutePlayer / isPlayerMuted`, saved as `MutedPlayers` in the voice module config, set by the voice command's `mute` and `unmute`. A text mute is ControlCore's own. | `server/core/modules/voice/commands/VoiceCommand.java:166-227`, `VoiceModuleConfig.java:41` |
| A Hytale ban keeps **one record per player**: target, by, time, `ExpiresOn` (optional), `Reason` (text) and `Metadata`. `/ban` stores everything after the player's name as the reason (default "No reason.") and sets no end date, so a timed ban is something ControlCore adds. There is **no count of bans** or of warnings. `/kick` takes a player and no reason. | `server/core/modules/accesscontrol/ban/Ban.java:28-59`, `commands/BanCommand.java:42-65`, `server/core/command/commands/server/KickCommand.java:31-44` |

Statements corrected (moderation design, section 8): the three "not checked" points are settled as above. Warning
steps must keep their own count (nothing in Hytale holds one); a kick has no reason to read.

Only a game run can show: what a client does with a `/` typed in the chat box (the server only looks at the first character), and which other mods already register `msg`, `tell` or `w`.

## 7. What these facts change

- CC-116 to CC-119 and the "Warps, spawn, time, weather" design (`2026-12-25-warps-spawn-time-weather-design.md`) do
  not depend on anything above.
- The Health design (`2026-12-26-health-tps-chart-lag-spikes-entities-design.md`) keeps its own "not checked" list.
- Not settled here and still open: how a map-exploration mod and a provider of ours behave together; what
  `EnvironmentBreakBlockEvent` does to protection mods; any timing or cost figure.
