# Files and settings

## Files

ControlCore keeps its data in `mods/OFATech_ControlCore/`. Back up this folder before updating.

| File | Holds |
|---|---|
| `Settings.json` | `ControlPanelEnabled` (default `true`), the starting value of `controlcore:control-panel-enabled` |
| `SettingValues.json` | server settings changed from their default (saved at once) |
| `players.json` | each player's preferences and own keys (saved every 5 minutes and at shutdown) |
| `KeyBinds.json` | the server's keys for key actions |
| `KeyGameActions.json` | whether a game action's key keeps or replaces what the game does |
| `WorldSettings.json` | a world's TPS and speed/jump overrides |
| `CustomKeyBinds.json` | binds admins created with `/cc-keybind-add` |
| `SettingPermissions.json` | admins' `/cc-perm` rules |
| `snapshots/<name>.json` | snapshots; copy one to another server's folder to restore it there |
| `AutomationRules.json` | automation rules for the old triggers (join, leave, timers and the like) |
| `AutomationEventRules.json` | automation rules for `player-dies`, `player-chats` and `command-run`; older ControlCore versions never open this file |
| `Moderation.json` | the staff notes and warnings about players (and, in later versions, reports). A note is deleted the next time the file is saved once a year has passed since the later of the player's last join and the note itself (a new note is never deleted at once); **Forget player** deletes a player's records at once, and is refused while the file is damaged, from a newer version or can't be written. If the file was edited by hand while the server ran, the edited version is kept beside it as `Moderation.json.edited-<number>`: Forget player and the year limit delete every such copy that names the player (the whole copy), and any copy made over a year ago is deleted the next time the file is read or saved. Backups made by ControlCore or by you are not changed. Restoring one of those backups brings the player's records back. Warnings count for 30 days and are kept for 180. Notes are read by admins and staff with the notes right only. Version 2 of the file reads version 1; earlier builds refuse version 2 rather than drop warnings. A damaged file is **left where it is** (not moved aside, because a copy would keep the notes): notes then say they could not be read until you repair or delete the file and restart |
| `Slowdown.json` | the server's own values while slowdown protection has them lowered, so they come back after a crash |
| `PendingRestore.json` | the backup to restore at the next start; deleted when the restore runs or is cancelled |
| `ActiveProfile.json` | which profile was applied last |
| `diagnostics/report-<date>-<time>.txt` | reports written by the Health tab or `/cc-diagnostics` |
| `history/<year>-<month>.jsonl` | the change history, one change per line; months older than `controlcore:history-days` are deleted |

**Warning steps** (`controlcore:warning-steps`, Settings → Bans) takes comma-separated rules: `3 mute 10m`, `5 kick`,
`7 ban 1d` by default. Use a unique positive count and `kick`, `mute <duration>` or `ban <duration>`. Lengths use
`m`, `h`, `d` or `w`. An empty list or invalid rule disables automatic steps. Warnings are still saved. Deleting a
warning does not undo a punishment, and undoing a mute or ban does not delete the warning. A kick cannot be undone.
A mute step never shortens a mute: if the player is already muted for good or until a later time, that mute stays and the
staff member is told so. Muting by hand still replaces the length.

The Server Configs tab writes to Hytale's own `config.json` in the server folder, and its Worlds view to each
world's `universe/worlds/<world>/config.json`. A world's TPS and speed/jump overrides are kept in
`WorldSettings.json`.

Edit these files only while the server is stopped; while it runs, use the panel or the commands. A saved value that
no longer fits (for example after a mod narrowed a range) falls back to the default, with one warning in the log.

ControlCore writes `Settings.json` only when it is missing, so an update never adds new settings to yours: this page
lists them all.

Names ControlCore does not know are kept when it saves `SettingValues.json`, `SettingPermissions.json`,
`players.json` (names under a player), `KeyBinds.json`, `KeyGameActions.json`, `ActiveProfile.json` and
`WorldSettings.json`. The announcement, maintenance, slowdown, automation-rule, custom key bind and pending-restore
files and the snapshots are written whole by the panel and the commands, and a field ControlCore does not know is
lost when it saves them. A permission rule that cannot be read is for only admins until it is repaired; if the whole
of `SettingPermissions.json` cannot be read (damaged, empty or not openable), it is left where it is and only admins
can see and change settings, until you repair the file and restart the server. Health and the log say so. Saved values
are kept.

ControlCore 0.22.2 and older moved a damaged `SettingPermissions.json` aside to `SettingPermissions.json.broken-<time>`
and started with no rules. If there is no `SettingPermissions.json` and at least one such copy beside it, the same lock
applies: only admins can see and change settings, and Health, the settings check and the log name the newest copy.
ControlCore never changes, moves or deletes the copies. Three ways out, each followed by a restart:

- Repair the copy and rename it to `SettingPermissions.json`.
- Write `{}` into `SettingPermissions.json` to start with no rules. **`{}` means the old rules are gone.**
- Delete the `SettingPermissions.json.broken-<time>` copies.

A readable `SettingPermissions.json` is used whatever copies lie beside it, and a server with neither the file nor a
copy is open. If the folder cannot be listed to look for copies, the file counts as damaged and Health says so.

`SettingValues.json`, `WorldSettings.json` and `SettingPermissions.json` begin with a `saveVersion` entry once
ControlCore has written them (a number in the first two, `{"version": 1}` in `SettingPermissions.json`, which older
versions read as an empty rule). It is not a setting or a rule, so leave it and do not use `saveVersion` as a name. A
file without it is read as it is. A file with a higher version than this ControlCore reads is left untouched and never
written over; for `SettingPermissions.json` that locks settings to admins like a damaged file, and Health says so.
Use the newer ControlCore again or replace the file, then restart. `Settings.json` has no version: Hytale reads it.

If a JSON file of the table changed on disk while the server ran, ControlCore first copies it beside itself
(`SettingValues.json.edited-<number>`) and then saves over it; your edit is in the copy and is not merged. The same
edit is copied only once. Only the 10 newest copies of each file are kept: when a new one is written, older ones are deleted, so take out any you want to keep for longer.
Snapshots, which an admin replaces on purpose, get no copy.

## Checking the files

`/cc-settings-check`, and Health under "Settings files", list what ControlCore does not understand in `Settings.json`,
`SettingValues.json` and `SettingPermissions.json`: unknown keys (with the one probably meant), values of the wrong
kind, and permission rules that do nothing or cannot be read. `WorldSettings.json` and mods' own files are not checked. The check runs once 30 seconds after the start (the log says how many problems it found) and when you ask. It
never changes a file and never shows a value. A permission target is written `setting:<id>`, `category:<name>` or
`mod:<mod id>`; a rule without that start does nothing. A rule for a category or mod that nothing here uses, and that
is not close to one that does, is left alone: it may belong to a mod that is not installed.

A file that cannot be read, or is larger than 1 MB, is said to be unchecked, never to be fine. Comments and unquoted
keys are read in the two files where ControlCore accepts them; an empty file there is fine, and a key written twice at
the top means the file is moved aside at the next start. `Settings.json` is read by Hytale: it must begin with `{` (no
blank line, space or byte order mark before it) and takes no comments, unquoted keys or trailing commas; text after the
closing `}` is ignored, and one wrong value means none of the file is used:
its keys take `true` or `false` only, not `1`, `0` or `null`. At most 100 findings are kept and 30 listed, with the full count.

## ControlCore's own settings

### Server

| Id | Default | Does |
|---|---|---|
| `controlcore:control-panel-enabled` | `true` | `/open-admin-config` on or off |
| `controlcore:welcome-message` | empty | sent to players when they join; `{player}` is their name; empty sends nothing |
| `controlcore:welcome-message-color` | `#ffaa00` | colour of the welcome message (shown in the same row) |
| `controlcore:empty-hand-keys` | `true` | let Q, E, R, right click, ability 4 and dodge be bound with an empty hand (see [Key binds](Key-Binds)) |
| `controlcore:entity-warning` | `5000` | warn on the Health tab when a world has more entities than this; the default of 5,000 is a placeholder figure that has not been measured |
| `controlcore:health-history` | `true` | record lag spikes on the Health tab and in `LagSpikes.json`; off says recording is off and keeps nothing |
| `controlcore:lag-spike-tps` | `15` | a world's average tick slower than this TPS is a lag spike (strictly below; 0, negative, NaN and text are refused) |
| `controlcore:lag-spike-tick-millis` | `250` | a single tick longer than this many milliseconds is a lag spike (strictly above; 0, negative, NaN and text are refused) |
| `controlcore:mods-hidden` | empty | mods players don't see in the Mods tab or in History |
| `controlcore:aliases-max` | `50` | how many command aliases there may be (1 to 500) |
| `controlcore:history-days` | `90` | how many days the change history keeps (1 to 3650) |
| `controlcore:keys-keep-game-action` | `true` | bound keys also do their normal game action (see [Key binds](Key-Binds)) |
| `controlcore:pause-empty-worlds` | `false` | worlds nobody is in stop updating and resume when a player arrives |
| `controlcore:chunk-sections-per-second` | `0` | most chunk sections sent to each player per second; 0 keeps Hytale's limit |
| `controlcore:chunk-sections-per-tick` | `0` | most chunk sections sent to each player per tick; 0 keeps Hytale's limit |
| `controlcore:player-speed` | `100` | movement speed of every player in % (10 to 500); a world can override it |
| `controlcore:player-jump` | `100` | jump strength of every player in % (10 to 500); a world can override it |
| `controlcore:hud-rule.<part>` | Players choose | rule for each HUD part (see [HUD](HUD)) |
| `controlcore:slowdown-protection` | `false` | while the server lags, lower the view distance, then put your own values back |
| `controlcore:slowdown-below` | `65` | act below this percent of a world's target TPS (1 to 100, under `slowdown-above`) |
| `controlcore:slowdown-above` | `75` | restore above this percent of the target TPS (1 to 100) |
| `controlcore:slowdown-view-minimum` | `6` | the view distance is never lowered under this many chunks (1 to 64) |
| `controlcore:slowdown-spawning` | `false` | also stop creature spawning while the server lags |
| `controlcore:teleport-requests` | `true` | players can ask to teleport to each other inside one world |
| `controlcore:teleport-closed-worlds` | empty | worlds without teleport requests |
| `controlcore:teleport-wait` | `3` | seconds between accepting a request and the move (0 to 30) |
| `controlcore:accept-teleport-requests` | `true` | **player setting** (each player, `/cc-pref`): whether others can ask to teleport to you or ask you to come to them. When off, the asker is not refused and not told, and you see nothing (the same as ignoring them) |
| `controlcore:private-messages` | `true` | players can send each other private messages |
| `controlcore:ignore-hides-chat` | `true` | players also stop seeing the public chat of players they ignore |
| `controlcore:stopped-player-commands` | `help` | commands a player may still run while a mod has stopped them from running commands (names separated by commas; a name allows its subcommands) |
| `controlcore:player-checks-ignored-mods` | empty | mods whose player checks are off: not asked, and not named in Health |
| `controlcore:chat-filter-words` | empty | comma-separated words and phrases blocked from chat; whole words only |
| `controlcore:chat-filter-anywhere` | empty | comma-separated words and phrases blocked from chat, anywhere in the line — even inside another word; that can block innocent words that contain a blocked one |
| `controlcore:chat-filter-message` | empty | what a blocked player is told in public chat and by /cc-msg; shown exactly as written, no markup or placeholders; empty means the translated sentence |
| `controlcore:chat-spam-max-lines` | `5` | more than this many lines from one player in the spam window are refused |
| `controlcore:chat-spam-window-seconds` | `10` | seconds in which lines and repeats are counted |
| `controlcore:chat-spam-max-same` | `3` | the same text this many times in the repeat window is refused |
| `controlcore:chat-spam-same-seconds` | `30` | seconds in which the same text is counted |

### Each player

| Id | Default | Does |
|---|---|---|
| `controlcore:show-welcome-message` | `true` | receive the welcome message |
| `controlcore:panel-start-tab` | Server Configs | which tab the panel opens on |
| `controlcore:hud.<part>` | `true` | show that HUD part |

## Languages

Everything ControlCore shows follows each player's **game language**: English, Portuguese (Brazil), Spanish and, from 0.31.0 (not released yet), Russian, German and French (those three machine-made, not checked by a native speaker) are
included; other languages fall back to English. A player who changes their game language sees the change the next
time a text is shown. The console is in English.

Mods can translate their own setting and key names (see [Translations](Translations-API)). Hytale's own descriptions
of `config.json` keys stay in English.
