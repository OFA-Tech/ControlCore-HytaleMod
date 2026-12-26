# Which features need an off switch: design (CC-803, no code, no switch added)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**.

## 1. What I checked

Counted from the code (`SettingDefinition.server(...)` per feature folder, last round) and now the two that were open:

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
| Frequencies | no | unchecked: whether it acts alone | check, then decide |
| Announcements | own `enabled` flag | yes | keep |
| Chat gate (`hearing`), command gate (`HytaleCommandGate`), combat system, game-mode system | no | **yes, if they act without a setting** | **[call]** see 4 |
| Slowdown protection | unchecked | likely yes (lowers world TPS by itself) | check, then decide |
| Coming up, Guide, People page, History | no | no: they only show | none |

## 4. The hooks that are always registered

`HytaleCommandGate`, the chat `hearing`, `CombatSystem` and `GameModeChangeSystem` are registered at start. Whether each
one changes anything while its feature has no setting turned on was **not checked**, and I did not read each one for it.
**Pick:** read each once; where it changes something for players with no setting turned on, add a master switch (default
on, so nothing changes for existing servers). Where it only passes things through, add nothing.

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
2. Hooks in section 4: read each, add a switch only where it acts alone. **[call]**
3. Off keeps all data (section 5). **[call]** my pick: yes.
4. No switch for permission-gated actions (section 6). **[call]** my pick: none.

Not checked: Frequencies, slowdown protection, the four hooks, whether an ECS system can be removed at runtime, and
whether the backup interval already turns scheduled backups off at 0.
