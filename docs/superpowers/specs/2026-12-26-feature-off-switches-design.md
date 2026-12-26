# Which features need an off switch: design (CC-803, no code, no switch added)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**.

## 1. What I checked

Counted from the code (`SettingDefinition.server(...)` per feature folder, last round) and now the two that were open
(the hooks and Frequencies and slowdown protection were read later, section 4):

- **Death rules** (`PlayerDeathRules`, `HytaleDeathGate`): no on/off setting. The game system is always registered and runs
  on every player death. It changes nothing while every level (the player's rule, the world's, the server's) is
  "default", which is the shipped value (`DeathRule.DEFAULT`). So "off" already exists as a value, at three levels. Changing
  a rule needs an admin (`PlayerRights.mayChangeDeathRules`).
- **Inventory window** (`PlayerControl.openInventory`, `InventoryWindows`): no setting. It is gated by a permission:
  the viewer must pass `mayInspect` and hold the inventory right, and only an admin may look into an admin's
  (`PlayerRights.mayLookInto`). Nobody has it until an admin gives the right, so it is off for everyone by default.

## 2. The rule I propose

A feature needs a **master switch** only when all of these hold:

1. it acts on players or the world **without anyone pressing something** (a hook, a timer, a filter), or it is on for
   ordinary players by default;
2. it cannot be made inert by a value that already exists (like death rules: "default");
3. an admin could reasonably want it gone without removing the mod (a clash with another mod, a rules decision).

A feature that is only a **permission-gated action** (inventory window, backups, snapshots, rollback, maintenance, saves,
links, clashes, diagnostics) needs no switch: the permission is the switch, and nobody has it until given.

## 3. Verdict per feature (what I know; "unchecked" is stated)

| Feature | Has a switch now | Needs one | Pick |
|---|---|---|---|
| Automation | yes (`automation-enabled`) | yes | keep |
| Private messages | yes (`private-messages`) | yes | keep |
| Teleport requests | yes (`teleport-requests`) | yes | keep |
| Empty-hand keys | yes (`empty-hand-keys`) | yes | keep |
| Machines / nature change blocks | yes (two settings) | yes | keep |
| Death rules | no, but "default" is inert | no | none; say so in the wiki |
| Inventory window | no, permission only | no | none; say so in the wiki |
| Backups, snapshots, saves, links, clashes, diagnostics, maintenance | no | no (permission) | none |
| Time, weather, warps, spawn | no | no: they only act when an admin changes them | none |
| Frequencies | no | no: no hook and no timer; it acts only when a command or a mod's call asks (`FrequencyService`) | none |
| Announcements | own `enabled` flag | yes | keep |
| Chat gate (`HytaleChatGate`: mute, `ignore-hides-chat`, recent chat) | `ignore-hides-chat` (on) only | no for players; see 4 for the stored lines | none |
| Command gate (`HytaleCommandGate`, `PlayerActChecks`) | no | no: refuses only while another mod has stopped that player | none |
| Combat system (`CombatSystem`) | no | no: notes the time of a hit, changes nothing | none |
| Game-mode system (`GameModeChangeSystem`, `TuneOnGameModeChange`) | no | **yes, a master switch for speed and jump tuning** | **[call]** see 4 |
| Slowdown protection | yes (`slowdown-protection`, off by default) | yes | keep |
| Coming up, Guide, People page, History | no | no: they only show | none |

## 4. The hooks that are always registered

Read once, 2026-12-26, with every setting at its shipped value and no admin action taken. Read from the code only;
nothing was run in game.

- **Chat gate.** `PlayerModeration.allowChat` refuses only a player an admin has muted. `MessageService.hears` (setting
  `ignore-hides-chat`, on by default) hides a line only from a player who has put the sender on their own ignore list;
  an admin sender is never hidden. With nobody muted or ignored every line passes. One thing is kept without a setting:
  `RecentChat` holds the last 200 chat lines (256 characters each) in memory for the admin People page; they are not
  saved and players cannot see them. **Pick:** no switch; say it in the wiki.
- **Command gate.** `PlayerActChecks.mayRun` returns true unless a mod has stopped that player's commands through the
  player-acts API (`allStopping`). Nothing in ControlCore stops one. No change for players.
- **Combat.** `CombatSystem` only notes the time of a hit. It is read by the teleport-request check (both sides must be
  out of combat), the HUD context rule and the automation session. No change for players.
- **Game mode.** `GameModeChangeSystem` publishes an event and `TuneOnGameModeChange` runs `WorldsService.tuneLater`.
  The same retune runs when a player enters a world and when the server starts (`tuneEveryone`). With the shipped values
  (`player-speed` 100, `player-jump` 100, chunk limits 0) `HytalePlayerTuning.applyMovement` still compares the
  player's current speed and jump with Hytale's default values times 100 %, and **writes the default back when they
  differ**. So a speed or jump that another mod or an effect gave the player is put back at world entry, at a game-mode
  change and at start, with no setting turned on. This is the one hook here that can change players with no setting on.
  **Pick:** skip `applyMovement` unless the speed or jump setting, a world override or a freeze is not at its shipped
  value (or ControlCore changed that player before); that is a code change and a test, so it waits for the owner.
  Not checked in game.
- **Frequencies.** No hook, no timer and no setting; it acts only on a command or an API call.
- **Slowdown protection.** Already has `slowdown-protection`, off by default. The 10-second task (`SlowdownTask`) runs
  anyway; with the setting off `tickLocked` only puts back what ControlCore lowered before (nothing if it never ran).
  Read for player-visible change; not read for whether it still writes its own state file when nothing was lowered.

So the earlier pick stays for hooks that act alone: the only one found is the speed and jump retune, which would get a
master switch (default on, so nothing changes for existing servers) or the narrower skip above. The others add nothing.

## 5. What "off" does to saved data

Pick, the same as for a disabled setting built in 0.29.0 (`enabledWhen`): **nothing is deleted, nothing is reset.**
- The saved values stay and come back when it is turned on again.
- The screen of the feature stays visible to admins with a note "Off"; players do not see its buttons.
- Commands answer with one sentence ("{feature} is off on this server"), not a stack of errors.
- The API answers with a clear error for changes, and empty lists for reads; it never throws.
- Dependent settings use `enabledWhen(master)` so the panel shows them disabled with the reason.
- Scheduled work (timers) stops; open requests end (the teleport-request rule: both told).

For a hook that cannot be unregistered while running (not checked for Hytale 0.8.3 ECS systems): the hook stays and
returns early when the switch is off.

## 6. Which should have none (pick)

Everything that is a permission-gated action, and everything that only shows information. A switch there gives a second
way to be wrong (a feature "on" with nobody allowed, or "off" while the permission is given) for no gain.

## 7. Tests and in-game checks to build with it

- A test that reads the code: every class that registers a hook (`registerSystem`, `registerGlobal`, a scheduled task)
  is listed in a table with either its switch or a reason it needs none. A new hook with no entry fails the test. This is
  what CC-803 asks for ("a rule or test that every feature has a switch").
- For each added switch: off keeps data; on brings it back; commands, panel and API agree (one test through all three).
- An in-game row per switch.

## 8. Owner choices

1. Rule in section 2. **[call]** my pick: as written.
2. Hooks in section 4: only the speed and jump retune acts alone; a master switch or the narrower skip. **[call]**
3. Off keeps all data (section 5). **[call]** my pick: yes.
4. No switch for permission-gated actions (section 6). **[call]** my pick: none.

Not checked: whether an ECS system can be removed at runtime, whether the backup interval already turns scheduled
backups off at 0, whether the slowdown task writes a file with the setting off, and the speed and jump retune in game.
