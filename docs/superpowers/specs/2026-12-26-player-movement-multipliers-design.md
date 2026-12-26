# Player speed and jump: only ControlCore sets them, other mods add multipliers (CC-803, decision #13)

Design only. **The lead must approve before any build.** Nothing here is built. Picks the owner did not state are marked **[call]**.
Owner's decision #13: only ControlCore sets a player's speed and jump; other mods add a multiplier on top of the admin's setting; a freeze always wins.

## 1. What happens today (read in code, 2026-12-26)

- ControlCore writes `MovementSettings.baseSpeed` and `jumpForce` in `HytalePlayerTuning.applyMovement`, from the game's default times a percent (`WorldsService.tuningFor`: the world's override, else the server setting, 10 to 500; a frozen player gets 0 and 0). It runs on join, on entering a world, on a setting change and on a freeze.
- It writes **even at 100%**: it sets `settings.baseSpeed = default * 100 / 100` whenever the value differs, so it overwrites what another mod put there. This is the CC-803 finding (speed and jump are not "off" when no setting is on).
- HelixCore writes the speed itself: `HytaleTraitEffects.speed` sets `getSettings().baseSpeed = defaultSpeed * factor`, after `putBack()` (`refreshDefaultSettings` + `applyDefaultSettings`), which resets **every** setting, ControlCore's speed and jump included. `HytaleMovement.fly` does the same reset. It skips a frozen player on its own (`TraitValues.move(..., frozen)`).
- MultiversalTale writes the jump: `HytaleJumpRules.tell` puts the world rule's `jumpForce` into both the current and default settings, and keeps ControlCore's share by hand (`HytaleJumps.kept`). `HytaleFloating` writes air drag, friction and control only, not speed or jump.
- Hytale itself resets the settings on join and world change (`PlayerMovementManagerSystems`, `onEntityAdded` -> `resetDefaultsAndUpdate`), on `Player.resetManagers`, on a game-mode change (`GameModeTypeState`), on a mount (`MountPlugin`, `ActionMount`) and when a gameplay config is reloaded (`EntityModule`). ControlCore does not see these resets except through its own join and world hooks.
- Nobody reads another mod's change back, so with two writers the last one wins and a freeze is not safe: a mod that writes after the freeze un-freezes the player.

## 2. The rule

1. **Leave alone by default.** ControlCore writes speed or jump of a player only if at least one of these is true: an admin changed it (the server value or the player's world value is not 100), the player is frozen, a mod added a multiplier for that player, or ControlCore wrote that player before (it then writes once to put it back to the default, and forgets the player). Otherwise it does not touch the settings at all.
2. **One writer.** The final value is `game default * ratio`, with
   `ratio = min(adminPercent / 100 * product of all factors, 5.0)`. The admin's percent is the server value, or the world's override if the player's world has one (as today); it is 10 to 500 because the setting is. **The low limit of 10 percent is the admin's own, not the product's**: a slow of 0.05 gives 5 percent of the default, and a factor of 0 gives 0 (HelixCore's root, `helixcore:move-speed` 0, wiki `Actions-And-Kits.md`). 500 percent stays the ceiling of the result. Nothing is rounded to a whole percent.
3. **A freeze always wins.** A frozen player has percent 0 for both stats, whatever the factors are. A mod can still call `set` for a frozen player: it is stored and takes effect when the player is unfrozen. Unfreeze, leave and join do not need the mod to do anything.
4. Mods **never write** `baseSpeed` or `jumpForce` themselves any more. The game's default for a world stays the mod's to change (a world rule), see section 6.

## 3. API (new section, API 2.19.0, additions only)

`ControlCoreApi.playerMovement()` returns:

```java
package net.ofatech.controlcore.api;

/** Speed and jump of players: the admin's value, and the factors that mods put on top of it. @since API 2.19.0 */
public interface PlayerMovementApi {

    enum Stat { SPEED, JUMP }

    /** One factor of one mod on one stat of one player. */
    record Multiplier(String modId, String name, PlayerId player, Stat stat, double factor) {}

    /**
     * What is in force: the admin's percent, whether a freeze holds the player, the factors, and the ratio to the
     * game's default that results (1.0 is unchanged; 0 when frozen).
     */
    record Effective(Stat stat, int adminPercent, boolean frozen, List<Multiplier> multipliers, double ratio) {}

    /** Read only, for that player: {@link #list} and {@link #effective} of them; {@link #set}, {@link #remove}, {@link #removeAll} and {@link #refresh} throw UnsupportedOperationException. */
    PlayerMovementApi actingFor(PlayerId player);

    /**
     * Adds or replaces the factor with this (modId, name, player, stat). Close the handle to remove it.
     * The factor is 0 to 5.0 (0 is allowed and gives 0). <b>The caller clamps to 0..5 before calling</b>: a mod that
     * multiplies its own bonuses first (HelixCore) can reach more than 5 or fall below 0, and a refused call would
     * leave the mod's old factor in force.
     * Errors: Movement.BadFactor (below 0, above 5.0 or not finite; the old factor stays), Movement.BadName (empty,
     * over 40 characters, a control character), Movement.TooMany (16 for one player and stat), Movement.NotOnline,
     * Movement.ModNotRunning.
     */
    Result<Subscription> set(String modId, String name, PlayerId player, Stat stat, double factor);

    /** Removes one factor; false if there was none. */
    boolean remove(String modId, String name, PlayerId player, Stat stat);

    /** Removes every factor of this mod for this player; how many. */
    int removeAll(String modId, PlayerId player);

    /**
     * A mod that has just changed the game's own movement settings of a player (a reset to the defaults, a world rule's jump)
     * calls this in the same world task, so ControlCore writes its value again. Cheap when nothing is managed.
     */
    void refresh(PlayerId player);

    List<Multiplier> list(PlayerId player);

    Effective effective(PlayerId player, Stat stat);
}
```

- **Stacking [call]:** factors multiply (two mods giving 1.2 and 0.5 give 0.6), then the admin's percent. Same key (mod, name, player, stat) replaces, so a reload or a second call changes nothing twice.
- **Limits [call]:** factor 0..5.0 (0 allowed); at most 16 per player and stat; name 1 to 40 characters; the result is cut at 500 percent of the default, and there is no low clamp on the product (owner's rule, see section 2). A factor outside 0..5 is refused, so the caller clamps first.
- `actingFor` follows the other sections (the restricted view reads only about that player).
- No `Stat` for flight, fall or air control: not asked, and out of this design.

## 4. How a mod that goes away is detected, and what happens

- Detection: the same check the history undo hook already uses, `ModCatalog.running(modId)` (`HistoryEditor` line 460, `WaitingService` line 184). ControlCore asks on its existing `WorldsService.tick()` for each distinct mod id that holds a factor. **A `WorldsService` tick is 10 seconds** (`WorldsTask`: `TaskSchedule.every(Duration.ofSeconds(10))`). A mod that is not running at **two ticks in a row** loses all its factors, so a mod is dropped 10 to 20 seconds after it went away.
- **Does a normal reload fit?** `PluginManager.reload` is `unload(..) && load(..)` in one call (0.8.3 source, line 864): the mod is out of `running` from the unload until its start begins, and `running` already counts a mod in its start phase (`PluginState.START`) as running. A window shorter than one tick (10 s) can be seen at most once, so a reload that takes under 10 seconds never costs a mod its factors; one that takes longer can be seen twice and then costs them (the mod puts them back when it starts: section 8). **Unverified:** how long a real reload of HelixCore or MultiversalTale takes; it needs one game run.
- What happens then: its factors are removed for every player, the affected players are tuned at once (their movement is sent again), and one log line says which mod, how many factors and how many players. An admin sees the line in the log and, while it is there, the factors in `/cc-movement` (section 5); nothing is shown to players besides their speed or jump changing back.
- If the mod comes back, it adds its factors again itself. ControlCore keeps nothing for it.
- **Removing the mod's jar while the server is stopped** needs nothing: factors are not saved (section 7).
- **Limit:** the mod id is a string the caller passes, so ControlCore cannot tell that a call comes from that mod (as with the other sections). A mod could name another mod's id; the restricted `actingFor` view cannot write.
- `set` is refused with `Movement.ModNotRunning` if the named mod is not running when called. **Unverified:** whether `running` is already true inside a mod's own start-up. If it is not, mods call `set` on their first player join, which is when they need it anyway.

## 5. What an admin and a player see

- Players: the speed and jump change as the factors say. Nothing else. A player who is unfrozen goes back to their normal value, not to what they had before the freeze.
- Admins (screen, command and API for the one read): Players detail shows one line per stat, for example "Speed 100% x 1.2 (OFATech:HelixCore, helixcore:move-speed) = 120%", and "Frozen: 0%". `/cc-movement <player>` prints the same, read only, admin only; the API read is `effective` and `list`. Texts in three languages, an in-game row, `docs/api.md`, the wiki and the CHANGELOG at build time.
- `/cc-movement` and the screen need no new setting. Nothing here is a setting an admin turns on: the percent settings already exist (`player-speed`, `player-jump`, and the world overrides).

## 6. What join, leave, restart, world change and game-mode change do

| Event | Result |
|---|---|
| Join | Nothing is held for a player who was offline. ControlCore tunes after the existing settle delay with what mods have added by then; a mod adds its factors on its own join handler. |
| Leave | All factors of that player are removed, silently (the player's movement object is gone; a mod adds again on the next join). |
| Restart | Nothing is saved, so nothing is left. Mods add their factors again as players join. |
| World change | Factors stay (they belong to the player, not to the world entity). Hytale resets the settings for the new entity, so ControlCore writes again (the existing `entered` hook), with the new world's override if there is one. |
| Game-mode change, mount, gameplay-config reload | Hytale resets the settings. A game-mode change is heard (`PlayerGameModeChanged`, tuned again after 750 ms); a mount or a config reload is not. **Heal:** on each `WorldsService.tick()` (every **10 seconds**) ControlCore checks the players it manages (non-default admin value, frozen, or with a factor) and writes again if the values differ (the adapter compares first, so a player already right costs nothing). **So the longest a managed player can have the wrong speed or jump is 10 seconds**, and the normal way is `refresh(player)` from the mod that reset the settings, which is immediate. Players ControlCore does not manage are not read. |
| A freeze that Hytale resets (game mode, mount) | **A frozen player cannot wait 10 seconds.** The freeze hold already runs every second (`PlayerModeration.holdFrozen`, `HOLD_EVERY` = 1 s) to put a frozen player back at their spot; it now also writes the frozen speed and jump again each second (cheap: the adapter writes only when the values differ). The longest a frozen player can move or jump after a reset is therefore **1 second**, and a game-mode change fixes itself after 750 ms. Test: after a reset of the settings, one hold tick puts speed and jump back to 0. |
| Freeze, unfreeze | Immediate (as now): 0%, then the computed percent. Factors are untouched. |
| A mod resets the game's settings | The mod calls `refresh(player)` in the same world task (section 8). If it forgets, the heal above fixes it within one tick. |

## 7. Saving

Memory only [call]. A factor comes from the mod's own saved state (HelixCore's traits, a MultiversalTale realm), so the mod is the owner and a second copy in ControlCore could only be stale. The admin's percents stay in the settings files as today. Nothing here changes a file format, so no version marker and nothing for the settings check.

## 8. What the other two mods must change (read from their sources, read only; nothing built or run)

**HelixCore**
- `HytaleTraitEffects.settings(...).speed(float)` and `defaultSpeed()` (`baseSpeed` writes): replace by `playerMovement().set("OFATech:HelixCore", "helixcore:move-speed", player, SPEED, factor)`, and `remove` when the factor is 1.0. `TraitValues.speed` already is a factor (`MOVE_SPEED`, default 1.0), so the value is what `set` takes, **after HelixCore clamps it to 0..5**: it multiplies its own bonuses first, so the product can exceed 5 or be negative, and a refused call would leave the old factor in force. A root stays `0` (documented in its wiki as `helixcore:move-speed` 0). `TraitValues.Movement.defaultSpeed()` and `speed()` go away; its own `frozen` check stays for flight only.
- `putBack()` (`refreshDefaultSettings` + `applyDefaultSettings`) and `HytaleMovement.fly` (the same two calls) reset ControlCore's values too: each must call `refresh(player)` right after `movement.update(...)`, in the same world task.
- `HytaleWallClimb` writes `fly` only: no change.
- Needs ControlCore API 2.19.0 or later; a HelixCore with an older ControlCore keeps writing the speed itself (check the API version at start-up, as it does for other sections).

**MultiversalTale**
- `HytaleJumpRules.tell` writes both settings today. Its world jump goes through `getDefaultSettings()`, which ControlCore's `HytalePlayerTuning` already multiplies, so that write stays (the world rule is the game's default for that world). It stops writing `getSettings().jumpForce` and drops `HytaleJumps.kept` (the by-hand share), then calls `refresh(player)` after the write.
- **`leave()` uses the same `tell` when the mod stops, so it needs `refresh(player)` too**: without it a managed player loses the admin's share (ControlCore would not write again until its next 10-second tick, and an unmanaged player would keep whatever the reset wrote).
- Something that makes a jump stronger or weaker for part of the players (a realm, a place, an item) uses `set("OFATech:MultiversalTale", "<name>", player, JUMP, factor)` instead of a world rule.
- `HytaleFloating` (air drag, friction, control) is not speed or jump: no change.

**Both** must not write `baseSpeed` or `jumpForce` of `getSettings()` after this. A test in each mod can pin it (a search over the source for those two names, as ControlCore does for its own rules).

## 9. Tests to write first when built

Leaves alone at 100% (nothing written, another mod's value kept); admin value 150 writes 150; a world override beats the server value; one factor, two factors multiply; same key replaces; limits (-0.1, 5.1, NaN, 17th, name too long; 0 and 5.0 accepted); frozen is 0 whatever the factors, and back to the computed percent on unfreeze; a stored factor of a frozen player takes effect on unfreeze; leave removes factors; world change keeps them and writes again; a mod not running at two ticks loses its factors and the players are tuned at once; one tick is not enough; a ControlCore-managed player put back once to the default when the last reason ends, then left alone; heal writes again after a reset; `actingFor` cannot write. Break each rule once. In-game rows for what only the game shows: a jump and a run with a factor on, a freeze while a factor is on, a game-mode change, a mount, a world change.

## 10. Not checked

- Nothing was run in game, and the Hytale source was read for the reset paths, not run.
- Whether `PlayerRef` movement can be written from `WorldsService.tick()` safely off the world thread: `HytalePlayerTuning.apply` already goes through `WorldTasks.run`, so it would use the same path.
- How HelixCore's and MultiversalTale's tests would change: not looked at.
