# Setup wizard for a new server: design (CC-905, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**.

## 1. What exists today

- `PanelHintOnJoin` tells each player once, in chat, which key opens the panel (`ControlPanelSettings.hintDone`). It
  is not a setup.
- The log has one line at start: "Control panel is available: /open-admin-config" (`wiki/Installing.md`).
- The settings check (0.28.0) reports settings that look wrong. The Home tab, the "?" on every tab (CC-906) and the Guide
  reader explain features. Settings, permissions and History already work through one path, so a wizard can reuse it.
- `SessionService.FIRST_JOIN` records a player's first join. I found **no** record that a server was set up.

## 2. What I propose

A **checklist on the Home tab**, not a blocking window. It is for admins only (the admin right; others never see it).

- It shows only on a **fresh** server: no ControlCore settings file yet, or none with a value changed from the default.
  A server that upgrades from an older version never sees it by itself (it has its settings), but it can open it from Home
  ("Run the setup list") whenever it likes. **[call]**
- Each step is a **card**: one sentence in three languages (the tab's own intro line from CC-906, not new texts), the
  **same setting control the Settings tab uses**, and "Done" or "Skip". It changes nothing until the admin presses
  something. A press goes through `SettingsApi` like any other change, so permissions, dependencies (CC-251/252), the
  "Settings.Disabled" reason, History and undo all apply. No second way to write a setting.
- Steps, in this order, each an existing feature (no new setting, except the one flag below):
  1. **You are an admin**: shows whether the person has the admin right, and what to do if not (the Permissions tab).
  2. **Backups**: turn on the backup schedule (the existing backup settings).
  3. **Rules and announcements**: write the server rules; optional announcement.
  4. **Players' tools**: private messages and teleport requests on or off (existing settings).
  5. **Land claims** and **block changes**: on or off (existing settings), with one line on what each does.
  6. **Open the panel without typing**: the key bind (the same text as `PanelHintOnJoin`).
- A step that has a problem links to the settings check ("1 setting needs a look").
- At the end: "Setup done" and the list is hidden. Home keeps one small link to bring it back.

## 3. What is stored, and for how long

One **server flag** and one **list of step results** ("done" or "skipped") in a hidden server setting (not a player
preference, per the lead's rule that a per-person flag is not a preference; this is per server). Nothing about players. It
stays until an admin presses "Run the setup list again", which clears it. A snapshot of the settings keeps it with the
other settings; restoring one restores the checklist state (it is only a flag).

## 4. Surface (owner's rule: every feature has all of it)

- **Screen:** the Home card list above.
- **Command:** `/cc-setup` shows the list and the next step in chat; `/cc-setup done <step>`, `/cc-setup skip <step>`,
  `/cc-setup reset`. It needs the screen above (the parity table).
- **API (next minor):** read-only `setup().steps()` (state of each step, with `actingFor`); a mod can **offer a step** with
  `setup().offer(step)` so a mod such as a claims mod can add "Set your claim limits". My pick: do not build `offer` in v1,
  because a bad step text from another mod would reach every new admin; first see the built-in list work. **[call]**
- **Settings:** none visible; the hidden flag only. Texts in three languages.
- **Docs:** `wiki/Installing.md` gets one sentence on the list; an in-game row.

## 5. Cost and risks

- Cost: one small Home section and a flag; no timers, no new data per player.
- It must never **block** the panel or change a value by itself.
- Detecting "fresh" depends on how settings files are written: an empty `Settings.json` and a missing one mean the same
  (not checked). The flag must be a **write-once fact** so a restore of an old snapshot does not bring the wizard back
  unexpectedly (it restores the flag; say so in the wiki).
- The steps assume the features exist and are on by default; if a step's setting is hidden for the person (setting
  permissions), the step is shown as "not yours to change", never an error.
- Not checked: how the Home tab lays out a list of cards of different height, and whether the first admin on a brand-new
  server has the right to see the Home tab before any permission is given (the "You are an admin" step handles it only
  if the panel opens at all). Only a game run shows both.

## 6. Owner choices

1. A Home checklist, not a modal window. **[call]** my pick: yes.
2. Fresh servers only by themselves; upgraders open it by hand. **[call]** my pick: yes.
3. The six steps above, all from existing settings. **[call]**
4. No `offer` API for other mods in v1. **[call]** my pick: not now.
5. A server flag (not a player preference) for state. **[call]** my pick: yes.
6. Build after CC-251/252 and CC-906 (both built), so steps use the dependency reason and the help text.
