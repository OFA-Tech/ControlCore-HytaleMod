# Warps, spawn, time and weather: screens, API and History over Hytale's own (CC-116 to CC-119)

Status: approved by the lead with changes (2026-12-25), folded in below. The lead answered the Weather and Time questions.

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
are not copied into ControlCore). A permission that cannot be found or resolved hides the button and refuses the call.
A player with none does not see the tab. The wiki names Hytale's own command next to each button.

Moving yourself (Go to a warp or the spawn) needs only Hytale's permission for that command; ControlCore's Teleport right
is not asked. Sending another player also needs Hytale's permission, the Teleport right and a target the sender may
not be refused (`PlayerControl.teleportRefusal`, `PlayerRights.protects`: an admin is protected). The Send button shows
only if the press would pass these checks. Neither asks any other mod's teleport guard or a fight rule; both exist only
for player requests (`TeleportRequestService`).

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
changes by Hytale's own commands, trigger volumes, MultiversalTale or other mods, because Hytale has no event after a
change. The wiki says so.

### Undo (CC-121, owner-approved)

Warps, spawn and weather entries can be undone from History (screen, `/cc-rollback`, `history().rollback` and
`rollbackLater`). Time cannot, and its entry says so.

- **Whole old state.** The entry stores the whole warp (every field Hytale's `Warp` keeps), the world's own spawn
  provider (or "default"), and the forced and the saved weather separately. An entry that does not hold enough, old or
  damaged, shows no Roll back and says why (`History.NoUndo`).
- **Changed since.** The current state is compared with what the entry made it. If different, by anyone, Hytale's own
  commands included, the undo is refused (`History.Changed`) and nothing is overwritten. The check and the change are
  one step on the world's thread (spawn, weather), or one step after the events (warp).
- **Who may.** History's rollback right **and** Hytale's own permission for the matching command, both asked again at
  the press; an unresolvable permission refuses.
- **Recorded.** The undo is its own History entry with who did it. A missing world or weather type is refused with a
  reason.
- **Warp events.** Undoing a warp fires the same cancellable events as the screen's set and remove, so another mod's
  protection holds. The new warp is built before the live one is touched; on failure the old state is put back, and as
  a last resort the whole warp goes into the server log.
- **Threads.** A spawn or weather undo needs the world's thread, so the screen and `rollbackLater` never hold the
  calling thread; `rollback` waits at most 30 seconds. One undo per entry runs at a time (`History.Busy`). A world
  task is not run after it was reported failed (10 seconds), and one that ran is recorded.
- **API.** Additions only: `HistoryApi.rollbackLater(long)` (default method).

### Open for the owner

- A warp entry made by a mod through the API shows the mod's name as who; the undo asks the pressing admin, not the
  mod. Recommended: keep it.
- Time undo stays refused, as asked. Recommended: leave it until Hytale saves time with the world on every change.

## MultiversalTale (read from its source, not run)

**Weather.** It forces the live weather only (`WeatherResource`), never the saved config, and only when a sky event
starts or ends. It writes the config once, when it makes a place's world with its own sky.

| Case | What happens |
|---|---|
| Admin sets weather while an event runs | The admin's weather shows and stays. MultiversalTale sees it is not its own, so the event's harm stops (`shownKind` is empty) while the event still counts as running. At its end the admin's weather is left alone |
| Event starts while an admin's weather is forced | The event stays hidden and players are told so |
| "Let it change again" during an event | Normal weather; MultiversalTale does not force the event again until its next change |
| Set or "Let it change again" in a place's world with its own sky | The saved sky is replaced or cleared. MultiversalTale does not put it back |

The two do not overwrite each other in a loop. The last row loses data: the screen names the weather already saved for
the world and asks before replacing or clearing it.

**Time.** In a place's world that follows the month (a moon facing its planet), MultiversalTale sets the time and the
pause again on its own turn. An admin's time or pause there is undone.

Answer: the world API gets one small, general call with which a mod says it keeps the time of a world (mod id, close
handle). The screen names that mod and disables the Time buttons; our time and pause calls are refused there with a
reason. ControlCore names no mod itself, and without a declaration nothing changes. For weather there, naming the saved
sky and asking first is enough.

## Choices [call]

- One tab, not four.
- Ordinary players get nothing until granted, as with the commands. ControlCore invents no second permission.
- No time dilation: it is the server's speed, not the time of day, and was not asked.

## To check in game before release

The generated node names; that a spawn and a paused time survive a restart; that the other mods' warp events fire once.
