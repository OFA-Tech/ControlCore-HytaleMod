# Control panel

`/open-admin-config` opens the panel. Admins see every tab; someone who may only see some settings (see
[Permissions](Permissions)) sees only those. Players open their own part with `/prefs` (see [For players](For-Players)).
`/cc-hub` opens it for everyone, with the pages each player may see. The page it opens on is the preference **Panel start
tab**: a page, or **Last page used**.

Panels update by themselves: when another admin, a command or a mod changes a value, every open panel shows the
new value and the footer says "Changed elsewhere".

## Reading the panel

Every setting row has the same layout: **state mark · name · control · Undo · Default · Save**. The description
under the name ends with the default value.

| Mark | Means |
|---|---|
| filled orange diamond | **Changed**: the value differs from its default |
| hollow diamond | **Default**: still on its default |
| half circle | **Not saved**: you typed something and haven't pressed Save |
| red cross | **Error**: the last save was refused; the reason is written under the row |
| blue arrow | **Restart**: saved, but only applies after the server restarts |
| hatched square | **Locked**: read-only (Hytale internals, or you may only see it) |

- The **Legend** column on the right counts each state. Click a line to show only those rows; click it again or
  **All** to show everything. The counts follow the search box.
- **Undo** appears after you change a row and puts back the value it had before.
- A blue banner at the top of every tab lists changes that wait for a restart.
- Save messages appear in the footer, next to **Close**.
- The **?** button in the footer shows what the tab you are on is for, in your language; press it again to hide it.
  It stays open while you move between tabs and shows the text of each.

## Tabs

The menu on the left lists the pages you may see. Click one to open it. It has three groups: **You** (Home, Player Prefs,
Keymaps), **Mods** (Mods, Mod Hub and pinned pages) and, for admins, **Server**.

### Home

The page the hub opens on, unless you chose another start tab. It shows a card for each thing you have the right to
manage: players online, the last backup, warnings on the Health tab, changes that wait for a restart, and maintenance.
**Open** goes to the page of that card. Mods can add cards for everyone.

From 0.31.0 (not released yet), Home also shows you, the world you are in and up to five players online, without
those the game hides from you. Each block has its own heading, with **Open People** and, if you may open the World
page, **Open World**. A waiting question for which the mod says when the wait began, and when it ends, has a bar of
the time left.

Admins also have **Shortcuts** there: buttons that run a command as the admin who presses them. Open **Change shortcuts**
to add one: type a command and press Save. It is named after the command and asks for a second press; open it in the list
to change the name, the command or the second press, or to remove it. The same with commands:
`/cc-shortcut-add "Set day" "time set day"`; see [Commands](Commands).

Under **Waiting for you** are questions from mods, such as an invitation, with a button for each answer. The number next
to Home in the menu says how many there are. A question that runs out says how much time is left, and one that comes from
another player shows who sent it.

**Coming up** shows the next three things and how long until each, such as a restart or the end of maintenance mode, and
mods add their own. Open it for the whole list, where each row has a **Track** button that puts it in a small box on your screen, counting
down to its time and goes when that entry does. It is not there when nothing is coming up. `/cc-upcoming` lists them too.

**Favourites** are the settings you use most, with their real controls. Press **Favourite** on a setting in Mod Settings or
Player Prefs to put it there, and **Unfavourite** to take it off. You can have 30. Keys of Server Configs and key binds
can't be favourites.

### Looks

Under **Player Prefs**, ControlCore, **Look** you choose the colours and frames of the panel, toasts and warnings: Slate,
Grimoire, Blood Moon or Azure, and any that mods add. Admins set the look of everyone who did not choose under **Mod
Settings**, ControlCore, **Default look**.

If you cannot read the panel in a look, close it and type `/cc-pref controlcore:theme slate` in chat. If the server's
default look is the problem, an admin types `/cc-set controlcore:default-theme slate`, in chat or in the console.

### Mod Hub

The pages other mods add, with a card for each one under the name of its mod. Admins have **Pin to menu** on each card: a
pinned page is in the menu of everyone who may see it. To hide a page or change its place, search its name in Mod
Settings.

Mods can also add to pages that are not theirs. On another mod's page the additions come after its own content. On
ControlCore's pages they are behind **From other mods** at the bottom, which only shows when there is something. To turn
one off, search "Additions to hub pages" in Mod Settings. `/cc-hub-pages` lists all pages and additions, and
`/cc-hub-page` hides, pins or moves a page.

### Server Configs

Every key of the server's `config.json`, read from Hytale's own config definition, so keys added by future Hytale
versions appear on their own. Grouped by section (General, Connection timeouts, Defaults, Rate limit, Update, Backup,
World map, …).

- **Applies at once:** server name, message of the day, max players, max view radius, require join permission and the
  connection timeouts.
- **Applies after a restart:** default world, game mode and hardcore mode, rate limit, backup, update, world map and
  "display tmp tags". A banner at the top lists every changed key that waits for a restart, until you restart, with a **Restart** button for admins.
- **Read-only:** the password, storage settings, modules, mods and log levels. Edit those in `config.json` while the
  server is stopped.
- **Default** puts back the value of a fresh Hytale server. Two keys have no such value (backup directory, update
  patchline), so their Default button reports an error.

Changes are saved to `config.json` immediately, with Hytale's own checks (a value out of range is refused).

#### Worlds

The **config.json | Worlds** switch at the top shows one world's settings instead; pick the world in the dropdown.
They come from the world's own `universe/worlds/<world>/config.json` and apply at once:

- **Gameplay:** PvP, fall damage, time paused, compass updates, objective markers, game mode.
- **NPCs:** NPC spawning, spawn markers, freeze all NPCs.
- **Performance:** a status line (players, loaded chunks, TPS), ticking, block ticking, unload unused chunks and
  **ticks per second** (1-120, default 30; lower saves CPU, kept after a restart).
- **Saving:** save players, save chunks, save new chunks.
- **Movement:** player speed and jump strength for this world, in %; 0 uses the server-wide value from Mod Settings.
- **Advanced (read-only):** seed, gameplay config, delete when removed.

World ids are `world:<world>.<key>`, for example `world:default.is-pvp-enabled`, so `/cc-get`, `/cc-set`,
permissions, History and snapshots work on them like on `config.json` keys.

### Players

Lists everyone who has played on the server, everyone online, banned or on the whitelist, with
their head, name and UUID, badges (**Online** or **Offline**, **Banned**, **Whitelist**, **Operator**), and a status
line: the world, game mode, ping, playtime and Hytale groups for players online, or when they were last seen. A dropdown
shows **Everyone**, **Online**, **Offline**, **Banned**, **Whitelisted** or **Operators**, and the search box finds a
name or UUID.

Buttons on each row:

- **Details** opens a page about the player (**< Back** returns): a picture of their character, badges, UUID, groups,
  first join, ban, mute and freeze, and their recent chat messages. The picture shows the skin, not worn armor, and
  comes from hyvatar.io like the heads.
  - **On death** (admins only) sets what this player loses on death; press **Save** to apply it. See
    [Death rules](#death-rules).
  - **Open inventory** (needs `ofatech.controlcore.players.inventory`) shows their hotbar, storage, backpack, armor and
    utility slots, in that order, in the game's own window. It is live and look only: nothing can be taken, added or
    moved. Both of you must be online in the same world, and it closes when either leaves it.
- **From other mods** on Details opens what mods show about that player. It is only there when a mod has something.
- **Game mode** switches the player between Adventure and Creative. The player gets a toast, and History keeps the
  change so it can be rolled back.
- **Teleport to** takes you to the player, **Bring** brings them to you (also across worlds).
- **Kick** (press twice) disconnects the player with the text in the reason field as the message. It is in History
  but can't be undone.
- **Ban** bans the player with the length and reason chosen in the form; **Unban** (press twice) lifts a ban.

**+ Player action** opens a form (and **Close form** folds it away): pick **Ban**, **Unban**, **Kick**, **Add to /
Remove from whitelist**, **Make / Remove operator**, **Add to / Remove from group**, **Set as only group** (takes the
player out of every other group and puts them in the one picked), or **Give / Take a permission** for
a group (the form then lists that group's own permissions), **Mute** / **Unmute** (for a length, like bans; muted
players' messages are blocked and they are told so) or **Freeze** / **Unfreeze** (an online player can't move or
jump until unfrozen or until they leave), type a
name or UUID and press **Apply**. Bans work for offline players too, permanently or for 1 hour, 1 day, 7 days or 30
days from the list, or for any length typed in the field beside it (`30m`, `12h`, `3d`, `2w`, as in `/cc-ban`; a typed
length wins over the list), with an optional reason; an online player is kicked at once. **Ban** on a row opens the form with that player
filled in. Bans made with Hytale's own `/ban` and `/unban` appear here too, and every ban and unban is in History.

Admins can do everything. Others need `ofatech.controlcore.players` to see the list, **Details** and **Recent chat**;
holding only one of the nodes below (or `ofatech.controlcore.bans`) already opens the panel on this page with the list
and that action. They need `ofatech.controlcore.players.gamemode`, `ofatech.controlcore.players.teleport` or `ofatech.controlcore.players.kick`
for each button, `ofatech.controlcore.players.whitelist` for the whitelist, `.players.mute`, `.players.freeze` and
`.players.inventory` for those, and `ofatech.controlcore.bans` for bans. **Recent chat** shows the last 50 messages
since the server started (kept in memory only).
Operators and groups can only be changed by admins, because adding someone to `hytale:Admin` gives them everything.
With the **Whitelisted** filter, a bar above the list shows whether joining needs the whitelist, with a **Require
whitelist** / **Stop requiring** button (players with the whitelist right). It is the **Require join permission** key
in config.json, applies at once and shows up in History as that key. **Set as only group** is recorded as one History
line per group added or removed; nobody can take their own operator group away this way. Under it, the
**maintenance bar** (admins and `ofatech.controlcore.maintenance`) shows "Maintenance on since 18:00 - 3 players kept"
or that it is off, with fields for the message kicked players see, a MOTD to show while it is on and when to turn it
off by itself (empty is never; `30m`, `2h`, `1d`, `1w`). Someone who holds only the maintenance right finds the same bar on the Health tab. **Maintenance on** (press twice) kicks every online player who is not an admin
and lacks `ofatech.controlcore.maintenance.join` and `ofatech.controlcore.maintenance`, and refuses them until
**Maintenance off** (only admins may set the MOTD); the old MOTD comes back
then. It is in History (rolling it back turns it the other way) and is the same as `/cc-maintenance`. The change works at
once and is saved right after, so a crash in that moment can lose it. While it is not saved, or if the MOTD could not
be set, the bar and the Health tab say so. All of these changes are in
History and can be rolled back. Moderators can't use these actions on an admin; only admins can. A freeze stays until it is lifted, even if the player leaves and joins again; an offline player can be frozen and is held in place when they join. Nobody can lift their own mute or freeze or take themselves off the whitelist; another admin or the console has to. Mute only blocks normal chat messages; commands from other mods that send messages are not covered.

#### Player reports

In **People**, open another non-admin player's card, choose a reason, enter optional text, and press **Report**.
Staff with **Reports** can open the inbox from the Home card or with `/cc-hub --page=controlcore:reports`. Open reports
come first. A report shows the reported player's name, the reason, and up to five copied public chat lines.
If you can see the **Players** tab, **Open the player** opens it and names the player to select. If you have
**Warn**, enter a warning reason and press **Warn** on the report. Leave the reason blank to use the report's
fixed reason. This uses the same warning count and automatic steps as warning from **People** or **Players**.
Use **Close** or **Close as not needed** on an open report. A closed report shows its status — **Open**, **Closed** or **Closed as not needed** — on its card and in its details, and offers neither close button. You do not get a toast for a report about you, and
reports about you never appear in your inbox or count.

#### Death rules

What a player loses on death can be set for the server (Server Configs), for one world (Worlds) and for one player
(their Details page, or `/cc-death-rule`). The player's rule comes first, then the world's, then the server's.

| Choice | Effect |
|---|---|
| **Default** | leaves it to the next level, and in the end to the game |
| **Keep items** | nothing is lost and gear takes no wear |
| **Drop everything** | every item that can drop is lost; gear wear stays as the game sets it |
| **Custom** | two sliders from 0 to 100%: the share of each stack lost, and the durability gear loses |

Places the game itself protects ignore the server's rule. Players in Creative never lose items. Changes are in History.

#### Backups

The **Backups** button of the switch (admins and `ofatech.controlcore.backups`) lists the universe backups and makes,
deletes and restores them; a restore happens at the next start. See [Backups and restarts](Backups-And-Restarts).
### Mod Settings

Every server setting that mods registered with ControlCore, under `<mod name>: <category>` headings. Each row has the
editor its type needs:

| Type | Row |
|---|---|
| On / off | check box, saved when clicked |
| Whole number or decimal with a range | slider and text field; letting go of the slider saves |
| Text | text field and **Save** |
| Choice | dropdown, saved when picked |
| Colour | colour picker and hex field (`#rrggbb`, `f0a` also works) |
| List | one line per item with **Remove**, and a field with **Add** |

Every row has **Default**, which returns the value to the mod's default, and **Undo** after a change. A text can
show its colour in the same row (for example ControlCore's welcome message).

`controlcore:keys-keep-game-action` (**Bound keys keep their game action**, on by default) decides whether a bound
key still does its normal game action too. See [Key binds](Key-Binds#who-decides-the-keys).

### Player Prefs

Your own preferences: the same rows, but only for you. Default returns to the mod's default. **ControlCore: HUD**
starts with **Hide the whole HUD**, the same switch as `/cc-hud` and the toggle key; it shows whether your HUD is
hidden right now and lasts until you turn it off or leave.

### Keymaps

Each action has two dropdowns: an optional key to **hold** (Ctrl, Alt, Shift, Space, standing still) and the
**main key** (Q, E, R, F, O, mouse buttons, hotbar 1-9, ability 4, dodge, Alt tap). Picking saves at once.

- **Server defaults** (admins): the keys every player gets unless they choose their own. **+ New bind** opens a form
  to create command binds; **Edit** and **Remove** sit under each one. See [Key binds](Key-Binds).
- **My keys:** your own keys. Default returns to the server's keys.
- **Debug tools** (players with `ofatech.controlcore.debug`, under Server defaults): turn the input probe on and off,
  and open the key test screen. The same as `/cc-input-probe` and `/cc-key-probe input`.

### Mods

Every mod and asset pack. See [Mods tab](Mods-Tab).

### From the inventory

With [CustomInventory](https://github.com/SupremoSama/Hytale-CustomInventory) installed, its inventory screen
(Adventure mode, Tab) has a **ControlCore** button. It opens the admin panel for players who may use it and
`/prefs` for everyone else. Hytale's own inventory screen can't have extra buttons.

On Hytale 0.8 use CustomInventory **0.1.4 or newer**: 0.1.0 crashes the world when someone opens the inventory.

### Permissions

Admins only: who may see and change each setting, `config.json` key, category or mod. See
[Permissions](Permissions#in-the-panel).

### History

Admins (and players with `ofatech.controlcore.history`) see every server-wide change: `config.json` keys, mod
settings, the server's keys, custom binds, permission rules and mods turned on or off. Each line shows what changed,
`old -> new`, and `#number · when · who · from where` (panel, command, mod or rollback). Players' own preferences
are not recorded. Non-admins don't see changes to mods hidden from players or to settings, `config.json` keys and
world keys they have no view right on.

- The dropdown limits the list to one kind; the search matches names, people, values and `#number`. The newest 200
  changes are listed; **Show older changes** below the search adds 200 more each press, so any change can be found and rolled back. `/cc-history --filter=<text>` searches the same way. Someone who holds only the history, history.rollback or snapshots right can open the panel and finds the History tab in the menu; with only history.rollback the list stays empty because they may not read it.
- **Roll back** puts back the old value and records the rollback; a change can be rolled back once.
- Rows in Server Configs, Mod Settings and the server's Keymaps that have changes show a **History** button that
  opens this tab filtered to them.
- How long changes are kept: `controlcore:history-days` (default 90).

### Snapshots

**History** → **Snapshots** (admins, or `ofatech.controlcore.snapshots`):

- **New snapshot:** a name (letters, digits, `-`, `_`), what to include (config.json, mod settings, keys and binds,
  permissions, mods on/off, players' preferences) and, for mod settings, the mods to include (type `a/b`; empty is all mods). A snapshot with the same
  name is replaced.
- While `SettingLayers.json` could not be read, an admin cannot save a snapshot that includes mod settings, or restore
  one that holds server and world defaults. Restart once the file is repaired or set aside.
- **Preview restore** lists every difference as `current -> snapshot`, and how many saved values are skipped
  (a mod that is gone, a read-only key). **Restore** applies them; **Save current state, then restore** first keeps
  the current state as `before-<name>`. Restore that safety snapshot to put the previous server and world defaults
  back; snapshot and profile restores do not add separate History entries for those layers.
- Restoring mod settings only touches the mods the snapshot holds; players' preferences only when it holds them.
- An admin's **Mod settings** snapshot also saves server and world defaults, including values for unloaded worlds.
  The preview shows **Not set** separately from **(empty)**. Restoring removes layers absent from the saved settings;
  a pre-layer snapshot or profile leaves them alone. Non-admins cannot see or restore layer changes. Older ControlCore
  versions refuse the new format 2 files.
- **Delete** asks for a second click.
- Snapshots are files in `mods/OFATech_ControlCore/snapshots/`; copy one to another server to restore it there.
- A file that a **newer** ControlCore saved (a higher file format), or that holds a part this version does not know, is
  **not loaded and never changed**: the list (panel and `/cc-snapshots`) names it and says why, and restoring,
  previewing, deleting or saving over it is refused with the same sentence. Update ControlCore, or move the file out of
  the folder. The log has one warning for it.
- **Use as profile** turns a snapshot into a profile (see below); snapshots used as profiles can't be deleted until
  you remove them from the profiles.
- **Delete all snapshots** (press twice) deletes every snapshot that is not a profile.
- In **Changes**, the field next to **Clear** takes a number of days (1 to 3650, `30` or `30d`) or `all` and deletes
  the changes older than that (press twice, admins only).

### Profiles

**History** -> **Profiles**: whole setups you switch to.

- Built in: **Vanilla** (every `config.json` key, world setting and mod setting back to its default), **PvP** (every
  world: PvP, fall damage and compass on), **Creative / Build** (Creative game mode, PvP and fall damage off, time
  paused, no NPC spawning) and **Event / Lobby** (PvP and fall damage off, no NPC spawning, time paused, player speed
  120 %). Built-in profiles only touch the values they name.
- Your own: any snapshot marked **Use as profile**.
- **Switch to...** shows every value that would change; **Save current state, then switch** saves the current state
  as `before-<name>` and applies the profile.
- The line at the top shows the active profile and how many values changed since it was applied.

### Health

Admins see how the server is doing: Hytale, ControlCore and Java versions, uptime, players, memory and CPU; every
world's players, loaded chunks, TPS target and tick time, with a warning when a world runs behind, and each world's
total entity count ("1240 entities", never "mobs"), with a warning when a world is above the admin setting
`controlcore:entity-warning`; mods that failed to load; and ControlCore's latest warnings and errors. **Refresh**
reads it again. **Write report** saves a text file
in `mods/OFATech_ControlCore/diagnostics/` with passwords, tokens and IP addresses removed, ready to attach to a bug
report. `/cc-diagnostics` does the same from chat or the console.

From 0.31.0 (not released yet), the page also draws each world's TPS of the last hour, one bar a minute, with the
lowest and the average. It is kept in memory only, and is off with `controlcore:health-history`.

**Lag spikes** lists the ten newest spikes, newest first, with **More** to see the rest up to 50; press **More**
again (then labeled **Fewer**) to go back to ten. The same ten rows are in the report written by **Write report**
and `/cc-diagnostics`. A spike is a continuous period in which a world's
average tick is slower than `controlcore:lag-spike-tps` (15) or its slowest tick is longer than
`controlcore:lag-spike-tick-millis` (250), sampled about every 20 s; spikes less than 60 s apart are one. Each row
shows when it started, the world, how long it lasted, lowest TPS, slowest tick, players and entities at the worst
moment, and what ControlCore was doing then (a backup, a restart countdown or slowdown protection). Up to 200 spikes
or 30 days are kept in `LagSpikes.json`. With `controlcore:health-history` off, the section says recording is off.

**Saves** lists every save that is protected and not being kept, with the mod and the reason, and the copies made before a
mod upgraded its saves. **Delete** (press twice) removes a copy for good. From chat or the console: `/cc-saves`.

A damaged save is listed too, until the server restarts: it was kept under the name shown and the mod started with an
empty one. A damaged player save is kept inside `players.json`, under the key shown. A mod's file and its copies are listed
only after the mod has opened that file since the server started.

**Links between mods** lists the extras mods have when other mods are there, and why one is off: a mod is missing or has
the wrong version, an admin switched it off, or it failed. Each has a switch in Mod Settings under "Links between mods" that
works at once. Turning a failed one off and on tries it again. From chat or the console: `/cc-links`.

**Settings files** says when ControlCore last checked `Settings.json`, `SettingValues.json` and
`SettingPermissions.json`, and lists what it does not understand (at most 30 findings, then how many more). **Check again**
starts a new check; press **Refresh** to see the result. It changes no file and shows no value. From chat or the console:
`/cc-settings-check`.

**Clashes** lists what more than one mod added under the same id, with the mod whose version is used and why: the higher
priority, or else the mod id that comes first in the alphabet. From chat or the console: `/cc-clashes`.

Admins and players with `ofatech.controlcore.restart` also get a **Restart** row at the top: pick a countdown and press
Restart twice; while it counts down it shows "Restarting in 0:42" and **Cancel restart**. The same button is in the
restart banner when changes wait for a restart. The server only comes back if the host starts it again automatically,
see [Backups and restarts](Backups-And-Restarts).

## Restore defaults

Every tab that edits values has **Restore defaults** at the end of its search line. It puts the rows currently shown
back to their default, so search for a mod (or click a legend line) first to narrow it. Read-only rows are skipped.
Press it twice; on server-wide tabs (Server Configs and Worlds, Mod Settings, Keymaps -> Server defaults, Permissions)
a `before-defaults` snapshot is saved first, so History -> Snapshots can undo it. Every reset is recorded in History.

## Search

Every list has a search line: `[ field ▾ ] [ match ▾ ] [ text ]`.

- **Field:** All, Name, Mod id, Id, Category, Description, Value / keys, Default, Changed only, Default only.
- **Match:** Contains (default), Equals, Starts with, Ends with, and their "Doesn't …" versions.
- Case and spaces don't matter: `ctrl+f` equals `CTRL + F`.
- Typed filters work too, and win over the dropdowns:

| Typed | Shows |
|---|---|
| `mod:controlcore` | one mod's rows |
| `name:timeout` | rows whose name contains "timeout" |
| `id:connection-timeouts` | by id |
| `key:ctrl+f` | key actions on those keys |
| `cat:backup` | a category |
| `default:60` / `desc:restart` | by default value / description |
| `is:changed` / `is:default` | rows changed from / still on their default |
| `-word`, `-mod:server` | hide rows that match |

The end of the search line says how many rows match, for example "5 of 55 shown".

## Panel settings

| Setting | Effect |
|---|---|
| `controlcore:control-panel-enabled` | `false` switches `/open-admin-config` off (`/prefs` keeps working) |
| `controlcore:panel-start-tab` (each player) | which tab opens first (a tab you can't open falls back to the first one) |
