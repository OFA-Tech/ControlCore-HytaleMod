# Warps, spawn, time and weather: screens, API and History over Hytale's own (CC-116 to CC-119)

Status: waiting for the lead's review. No code.

ControlCore keeps no storage and adds no commands: Hytale's `/warp`, `/spawn`, `/time` and `/weather` stay as they
are. Everything below was read from the decompiled 0.8.3 source; nothing was run.

## What Hytale does

| | Warps (builtin Teleport plugin) | Spawn | Time | Weather (builtin Weather plugin) |
|---|---|---|---|---|
| Kept in | `universe/warps.json`, saved by Hytale at each change | the world's config (spawn provider) | the world's config (game time, paused) | the world's config (forced weather) |
| Code can | `TeleportPlugin.get()`: `getWarps()`, `addWarp(warp, replace)`, `removeWarp(name)`, safe from any thread | `setSpawnProvider(new GlobalSpawnProvider(point))`, or `null` for the default, then `markChanged()` | `WorldTimeResource.setDayTime(0..1, ..)`; `setGameTimePaused` | `WeatherResource.setForcedWeather(id or null)` and the same on the config |
| Thread | going there: the player's world thread | changing and teleporting: world thread | world thread | world thread |
| Events | `ReplaceWarpEvent`, `RemoveWarpEvent`, both before and cancellable; none for a new warp | none | none for time or pause | none |

Who may, by Hytale's permissions:

| Act | Permission | Hytale group that has it |
|---|---|---|
| list warps, go | `hytale.command.warp.list`, `.warp.go` | Builder |
| set, remove, reload warps | `hytale.command.warp.set`, `.remove`, `.reload` | none (wildcard or operator) |
| go to spawn; send another | `hytale.command.spawn.self`; `.spawn.other` | Builder; none |
| set spawn; back to default | generated under `spawn.self` (to confirm on a server) | WorldEditor; Admin |
| time, pause | generated `hytale.command.time...` | WorldEditor |
| weather | generated `hytale.command.weather...` | WorldEditor |

So an ordinary (Adventurer) player has none of these until the server grants one.

### Traps a plain call would fall into

- `addWarp` and `removeWarp` do not fire the two events; Hytale's commands do. ControlCore must fire them first and
  honour a cancel, or it walks past other mods' protection. No `--force` on the screen.
- `addWarp(.., true)` overwrites silently: the screen asks first.
- Warp names `go`, `list`, `remove`, `reload`, `set` are reserved by the command; refuse them too.
- `Warp` is marked deprecated ("will be rewritten"): keep it inside one adapter class.
- `/spawn set default` does not call `markChanged()`, so it is saved only at a clean stop. ControlCore calls it.
- Setting a spawn replaces whatever provider the world had, including one with several points.
- Either builtin plugin can be off: then its part is hidden and the API answers that it is not there.

## Screen

One **World** tab in the panel, with a part each for Warps, Spawn, Time and Weather. A part, and each button, shows
only with the Hytale permission above, asked again on every press by asking Hytale's registered command (so node names
are not copied into ControlCore). A player with none does not see the tab.

- **Warps:** searchable list; Go; Set here (name field, confirm on overwrite); Remove (confirm).
- **Spawn:** Go to spawn; send a player (picked from a list); Set here (confirm); Back to default (confirm). World
  picker, the player's world first.
- **Time:** shows the time and day; a time field (0 to 24); Dawn, Midday, Dusk, Midnight; Pause or Resume.
- **Weather:** shows the forced weather; a list of the server's weather types; Set; Let it change again.

## API

`ControlCoreApi.world()`: `warps()`, `spawn()`, `time()`, `weather()`, each with `actingFor(player)` under the same
rights as the screen. Changes return `CompletableFuture<Result<..>>`, so a mod may call from any thread and ControlCore
moves to the world's thread.

## History

Recorded: every change made through the screen or the API (who, which world or warp, before, after). **Not recorded:**
changes by Hytale's own commands, trigger volumes or other mods, because Hytale has no event after a change. The wiki
says so.

| Entry | Roll back |
|---|---|
| warp set, moved, removed | restores the old point, or removes a new warp |
| spawn | restores the old point, or the default; not offered if the old provider had its own several points |
| weather, pause | restores the old value |
| time of day | not offered: time has moved on |

A rollback is refused when the current value is no longer what the entry left.

## Choices [call]

- One tab, not four.
- Ordinary players get nothing until granted, as with the commands. ControlCore invents no second permission.
- No time dilation: it is the server's speed, not the time of day, and was not asked.

## To check in game before release

The generated node names; that a spawn and a paused time survive a restart; that the other mods' warp events fire once.
