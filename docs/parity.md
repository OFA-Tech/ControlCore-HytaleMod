# Panel, command and API parity

Every feature of ControlCore can be used from three places: the control panel, a command (players or the console)
and the API (other mods, `ControlCoreApi.get()`). The tables below map each operation to all three, with the same
rights everywhere: commands and the panel follow the sender's rights, the API acts with full rights or with a
player's panel rights through `section().actingFor(playerId)`.

`ParityDocTest` keeps this page honest: every command in the **Command** column must exist, every registered command
must be on this page, and every public API method must be in the **API method** column (apart from a short allow-list
of mod-integration methods, see the end).

Documented exceptions:

- **Detect key** (press a key to fill a key row or a bind form) is panel only: it needs the panel's key capture.
- **Input probe** and **key test** are debug tools: panel and command only, not in the API.

## Settings

Mod settings (server-wide) and player preferences. Ids are `mod:key`.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List server settings | Mod Settings tab | `/cc-settings` | `settings().snapshot`, `settings().definitions` |
| Show one setting | Mod Settings row (description ends with the default) | `/cc-get <id>` | `settings().read`, `settings().definition` |
| Change a setting | Mod Settings row: control, then Save (or saved at once) | `/cc-set <id> <value>` | `settings().write` |
| Reset a setting | Mod Settings row: Default | `/cc-reset <id>` | `settings().reset` |
| List my preferences | Player Prefs tab (`/prefs`) | `/cc-prefs` | `settings().snapshot` with a player |
| Change a preference | Player Prefs row | `/cc-pref <id> <value>` | `settings().write` with a player |
| Reset a preference | Player Prefs row: Default | `/cc-pref-reset <id>` | `settings().reset` with a player |

## config.json keys

Ids are `server:<key>`, for example `server:motd`.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the keys, with value, default and live/restart/read-only | Server Configs tab (config.json) | `/cc-configs` | `settings().serverConfigs` |
| Show one key | Server Configs row | `/cc-get server:<key>` | `settings().read` |
| Change a key | Server Configs row | `/cc-set server:<key> <value>` | `settings().write` |
| Reset a key | Server Configs row: Default | `/cc-reset server:<key>` | `settings().reset` |
| What waits for a restart | Blue banner at the top of every tab | `/cc-restart-pending` | `mods().pendingRestart` |

## World keys

Ids are `world:<world>.<key>`, for example `world:default.is-pvp-enabled`.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the worlds | Server Configs -> Worlds: world dropdown | `/cc-configs --world=<world>` | `settings().worlds` |
| List one world's keys | Server Configs -> Worlds | `/cc-configs --world=<world>` | `settings().serverConfigs` |
| Show, change, reset a world key | Server Configs -> Worlds row | `/cc-get`, `/cc-set`, `/cc-reset` with `world:<world>.<key>` | `settings().read`, `settings().write`, `settings().reset` |

## Keymaps

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List key actions and keys | Keymaps tab | `/cc-keys` | `keymaps().actions`, `keymaps().find`, `keymaps().keysFor` |
| Change my keys | Keymaps -> My keys: hold and main key dropdowns | `/cc-bind <id> <keys>` | `keymaps().bind` |
| Go back to the server's keys | Keymaps -> My keys: Default | `/cc-bind-reset <id>` | `keymaps().resetBind` |
| Show the server's keys | Keymaps -> Server defaults | `/cc-keys` | `keymaps().serverKeys` |
| Change the server's keys | Keymaps -> Server defaults: dropdowns | `/cc-bind-server <id> <keys>` | `keymaps().bindServer` |
| Go back to the mod's default keys | Keymaps -> Server defaults: Default | `/cc-bind-server-reset <id>` | `keymaps().resetServerBind` |
| Keep or replace the key's game action | Keymaps row: game action picker | `/cc-key-game-action <id> <mode>` | `keymaps().gameActionMode`, `keymaps().setGameActionMode` |
| Create or replace a command bind (run as the player) | Keymaps -> Server defaults: + New bind / Edit | `/cc-keybind-add <name> <keys> <command>` | `keymaps().addCustom` (`runAsServer` false) |
| Create or replace a command bind (run as the server) | Keymaps -> Server defaults: + New bind / Edit, "run as server" | `/cc-keybind-add-server <name> <keys> <command>` | `keymaps().addCustom` (`runAsServer` true) |
| Delete a command bind | Keymaps -> Server defaults: Remove | `/cc-keybind-remove <name>` | `keymaps().removeCustom` |
| List command binds | Keymaps -> Server defaults | `/cc-keybind-list` | `keymaps().customBinds`, `keymaps().findCustom` |
| Detect key (exception: panel only) | Keymaps row or bind form: Detect | — | — |

## Permission rules

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the rules admins set | Permissions tab, Changed only | `/cc-perms` | `permissions().rules` |
| Set who may see or change a setting, category or mod | Permissions row: See / Change, Save | `/cc-perm <target> <view, edit or both> <node>` | `permissions().set` |
| Remove a rule | Permissions row: Default | `/cc-perm <target> both default` | `permissions().reset` |
| Who may see and change one setting, and why | Permissions row (status line) | `/cc-perm-check <id>` | `permissions().check` |

## Mods

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the mods and whether they run | Mods tab | `/cc-mods` | `mods().list` |
| Details: requires, can use, needed by, Hytale version | Mods row: Details | `/cc-mod-info <mod>` | `mods().list` (`Mod.dependencies`, `Mod.neededBy`) |
| Which other mods turning one on or off changes | Mods: the confirm box | `/cc-mod-on <mod> check`, `/cc-mod-off <mod> check` | `mods().alsoChanged` |
| Turn a mod on or off from the next start | Mods row: Enabled box (Turn all on/off) | `/cc-mod-on <mod> all`, `/cc-mod-off <mod> all` | `mods().setEnabled` |
| Show a mod's config files | Mods row: Config files | `/cc-mod-configs <mod>` | `mods().configFiles` |
| Open a mod's settings or keys | Mods row: Settings / Keys | `/cc-config <mod>` | `controlPanel().openForMod` |

## History

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the latest changes | History tab -> Changes (newest 200, then "Show older changes") | `/cc-history` | `history().list` |
| Search the changes, or one row's changes | History search; History button on a row | `/cc-history --filter=<text>` | `history().list` with a search |
| Show one kind of change | History: kind dropdown | `/cc-history --kind=<kind>` | `history().list` with a kind |
| Roll back a change | History row: Roll back; "Show 200 older changes" below the list reaches older rows | `/cc-rollback <number>` | `history().rollback`; `history().rollbackLater` answers without holding the calling thread |
| Delete changes older than N days | History: Clear field (1 to 3650 days) | `/cc-history-clear <days>` | `history().clearOlderThan` |
| Delete every change | History: Clear field (`all`) | `/cc-history-clear all` | `history().clearAll` |
| What a mod did | History tab -> Changes (rows written by mods) | `/cc-history` | `history().record` |
| Undo what a mod did | History row: Roll back (admins) | `/cc-rollback <number>` | `history().rollback`; the mod answers through `history().onRollback` |

## Snapshots

**Mod settings** includes admin-set server and world defaults (even for unloaded worlds) when an admin or the
console saves it. These changes appear in the snapshot diff and profile preview. Only admins and the console can
restore them; player overrides still use **Players**. A pre-layer file leaves layers untouched.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Save a snapshot | History -> Snapshots: New snapshot (mods field: `a/b`) | `/cc-snapshot-save <name> --parts=...` | `snapshots().save` |
| List the snapshots | History -> Snapshots | `/cc-snapshots` | `snapshots().list` |
| Write a snapshot to a file (admins) | - (waits for a drawing) | `/cc-snapshot-export <name> --parts=...` | `snapshots().export` |
| Add a command alias (admins) | - (waits for a drawing) | `/cc-alias-add <name> <command...>` | `aliases().add` |
| Remove a command alias (admins) | - (waits for a drawing) | `/cc-alias-remove <name>` | `aliases().remove` |
| List the command aliases (admins) | - (waits for a drawing) | `/cc-aliases` | `aliases().list` |
| Save a file from the imports folder as a snapshot (admins) | - (waits for a drawing) | `/cc-snapshot-import <file> --name=... --confirm=yes` | `snapshots().previewImport`, `snapshots().importFile` |
| Preview a restore | Snapshots row: Preview restore | `/cc-snapshot-diff <name>` | `snapshots().preview` |
| Restore | Snapshots preview: Restore | `/cc-snapshot-restore <name>` | `snapshots().restore` |
| Save the current state, then restore | Snapshots preview: Save current state, then restore | `/cc-snapshot-restore-safe <name>` | `snapshots().restoreSafe` |
| Delete a snapshot | Snapshots row: Delete | `/cc-snapshot-delete <name>` | `snapshots().delete` |
| Delete every snapshot that is not a profile | Snapshots: Delete all snapshots | `/cc-snapshots-clear` | `snapshots().deleteAll` |

## Profiles

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the profiles and the active one | History -> Profiles | `/cc-profiles` | `profiles().list`, `profiles().status` |
| Preview a switch | Profiles row: Switch to... | `/cc-profile-preview <profile>` | `profiles().preview` |
| Switch to a profile (saves `before-<name>` first) | Profiles preview: Save current state, then switch | `/cc-profile <id>` | `profiles().switchTo` |
| Mark a snapshot as a profile | Snapshots row: Use as profile | `/cc-profile-mark <snapshot>` | `profiles().mark` |
| Turn a profile back into a snapshot | Profiles row: Remove from profiles | `/cc-profile-unmark <profile>` | `profiles().unmark` |

## Health

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Show the server's health | Health tab (Refresh) | `/cc-diagnostics` | `health().sections` |
| Read the recorded lag spikes (ten newest on the Health tab and in the report) | Health: Lag spikes (More for the rest) | `/cc-diagnostics` | `health().lagSpikes` |
| Write a shareable report | Health: Write report | `/cc-diagnostics` | `health().writeReport` |
| List the saves that are not being kept | Health: Saves | `/cc-saves` | `saves().protectedSaves` |
| List the damaged saves and where they were kept | Health: Saves | `/cc-saves` | `saves().damagedSaves` |
| Check the settings files for unknown keys and wrong values | Health: Settings files, Check again | `/cc-settings-check` | `settingsCheck().check` |
| List the copies made before upgrades | Health: Saves | `/cc-saves` | `saves().copies` |
| Delete a copy made before an upgrade | Health: Saves, Delete (press twice) | `/cc-save-copy-delete <id> confirm` | `saves().deleteCopy` |
| List the links between mods and why one is off | Health: Links between mods | `/cc-links` | `links().list` |
| Switch a link on or off | Mod Settings: Links between mods | `/cc-set <mod>:link-<key> <true or false>` | `settings().write` |
| See claims and whose land it is | Land: search field | `/cc-claims`, `/cc-claim-here` | `claims().all`, `claims().of`, `claims().find`, `claims().at` |
| Ask whether a player may build or use blocks | - | - (mods do this) | `claims().mayBuild`, `claims().mayBuildWithoutAdminMode`, `claims().mayUse`, `claims().mayUseWithoutTrust` |
| Claim land, add or give up a chunk, delete a claim | Land: claim name field and buttons | `/cc-claim`, `/cc-unclaim`, `/cc-claim-delete <claim>` | `claims().create`, `claims().createServer`, `claims().addChunk`, `claims().removeChunk`, `claims().delete` |
| Rename a claim, trust players, open it to use | Land: a claim | `/cc-claim-name <claim> <name>`, `/cc-claim-trust <claim> <player> <level>`, `/cc-claim-untrust <claim> <player>`, `/cc-claim-open <claim> <open>` | `claims().rename`, `claims().trust`, `claims().untrust`, `claims().setOpenToUse` |
| Move a claim to another owner, set a player's limit | Land: a claim, and the player and chunks fields (admins) | `/cc-claim-give <claim> <player>`, `/cc-claim-limit <player>` | `claims().transfer`, `claims().limit`, `claims().setLimit`, `claims().resetLimit` |
| Work in others' claims as an admin | Land (admins) | `/cc-claim-admin <on>` | `claims().setAdminMode` |
| See that the claims file could not be read, and accept what is left | Land | `/cc-claims`, `/cc-claims-accept` | `claims().problem`, `claims().acceptWhatIsLeft` |
| See the frequencies a player may use | Land: mine, public ones of others (read only), all for admins | `/cc-frequencies` | `frequencies().all`, `frequencies().visibleTo`, `frequencies().find` |
| Ask whether a player may use a frequency | - | - (mods do this) | `frequencies().mayUse` |
| Make, rename, publish or delete a frequency | Land | `/cc-frequency-add <name>`, `/cc-frequency-rename <frequency> <name>`, `/cc-frequency-public <frequency> <on>`, `/cc-frequency-delete <frequency>` | `frequencies().create`, `frequencies().rename`, `frequencies().setPublic`, `frequencies().delete` |
| Break or place a block for a machine, a power or the weather | - | - (mods do this) | `blockChanges().prepareBreak`, `blockChanges().place`, `blockChanges().ask` |
| Refuse other mods' block changes, tell a machine from a hand | - | - (mods do this) | `blockChanges().guard`, `blockChanges().current` |
| List what more than one mod added, and whose is used | Health: Clashes | `/cc-clashes` | `clashes().list` |

## Private messages

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Send a message, answer the last one | People: card Message, Reply to {player} | `/cc-msg <player> <text>`, `/cc-reply <text>` | `messages().send` |
| Ignore a player, stop ignoring, see the list | People: card Ignore, Ignore a player by name, You ignore | `/cc-ignore <player>`, `/cc-unignore <player>`, `/cc-ignored` | `messages().ignore`, `messages().unignore`, `messages().ignored` |

## Teleport requests

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Ask to go to a player, or ask them to come | People | `/cc-tpa <player>`, `/cc-tpahere <player>` | `teleportRequests().ask` |
| Accept or deny | People | `/cc-tpaccept`, `/cc-tpdeny` | `teleportRequests().accept`, `teleportRequests().deny` |
| Take your own request back | People | `/cc-tpcancel` | `teleportRequests().cancel` |
| See open requests | People | - | `teleportRequests().open` |
| Add a mod's travel rule | - | - | `teleportRequests().guard` |

## Player checks: "may this player act?"

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Let a mod stop a player from using land through trust, running commands, travelling or sending messages | - | - (mods do this) | `playerActs().guard` |
| Ask whether ControlCore lets a player act now | - | - (mods do this) | `playerActs().may` |
| Add or replace a mod's factor on a player's speed or jump | - | - (mods do this) | `playerMovement().set` |
| Remove one factor of a mod | - | - (mods do this) | `playerMovement().remove` |
| Remove every factor of a mod for a player | - | - (mods do this) | `playerMovement().removeAll` |
| Tell ControlCore a mod reset the game's movement settings of a player | - | - (mods do this) | `playerMovement().refresh` |
| Read the factors in force for a player | - | - (mods read this) | `playerMovement().list` |
| Read the admin's percent, the factors and the result for one stat | - | - (mods read this) | `playerMovement().effective` |
| Choose the commands a stopped player may still run | Mod Settings: Player checks | `/cc-set controlcore:stopped-player-commands <commands>` | `settings().write` |
| Switch one mod's player checks off | Mod Settings: Player checks | `/cc-set controlcore:player-checks-ignored-mods <mods>` | `settings().write` |

## Guide

The Guide tab is hidden, and `/cc-guide` answers "No mod has added a guide yet.", while no mod has added a chapter.
`register` and `unregister` (a mod adds or takes away its chapters) are in the allow-list at the end, like on every
section. Giving or taking away a key is for mods and admins and has no screen: players only read what they have.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Open the Guide, or one entry of it | Guide tab: chapters, Open on an entry card | `/cc-guide` | `guide().open` |
| List the chapters, or find one entry | Guide tab: chapter cards, entry cards | `/cc-guide` | `guide().chapters`, `guide().entry` |
| Give a player a key, or take it away | - | - (mods do this) | `guide().unlock`, `guide().lock` |
| See the keys a player has | Guide tab: the x / y on each chapter card | `/cc-guide` | `guide().unlocked` |
| Add or remove a bookmark | Guide tab: Bookmark, Remove bookmark, Remove | `/cc-guide-bookmark <title>` | `guide().bookmark`, `guide().unbookmark` |
| List the bookmarks | Guide tab: Bookmarks | `/cc-guide-bookmarks` | `guide().bookmarks` |
| See the entry a player read last | Guide tab: Continue reading | `/cc-guide` | `guide().lastRead` |
| Search the Guide | Guide tab: Search the Guide, then its button | `/cc-guide-search <words>` | `guide().search` |
| Switch one mod's chapters off | Mod Settings: Guide | `/cc-set controlcore:guide-off-mods <mods>` | `settings().write` |

## Slowdown protection

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| See what is lowered | Health | `/cc-slowdown` | `slowdown().status` |
| Put everything back now | Health | `/cc-slowdown-restore` | `slowdown().restoreNow` |
| Pause the protection | Health: minutes field (1 to 1440, empty is 1 hour), Pause | `/cc-slowdown-pause <minutes>` | `slowdown().pause` |

## World: Hytale's own warps and spawn

ControlCore adds no command here and keeps no warps or spawns of its own: Hytale holds them and its commands stay as they are.
The Command column names Hytale's own command. Each right is Hytale's permission for that command, asked again at
every press or call; a permission that cannot be found or resolved hides the button and refuses the call.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| See the warps | World: Warps | Hytale's own: warp list | `world().warps`, then `list` |
| Go to a warp (or send another player, by API) | World: Warps, card Go | Hytale's own: warp go | `world().warps`, then `go` |
| Set a warp where you stand, or replace one | World: Name of the new warp, Set here or Replace | Hytale's own: warp set | `world().warps`, then `set` |
| Remove a warp | World: Warps, card Remove | Hytale's own: warp remove | `world().warps`, then `remove` |
| See the spawn of each world | World: Spawn | Hytale's own: spawn | `world().spawn`, then `list` |
| Go to a spawn | World: Spawn, Go to spawn | Hytale's own: spawn | `world().spawn`, then `go` |
| Send another player to the spawn | World: Spawn, Player to send, Send to spawn | Hytale's own: spawn (with a player) | `world().spawn`, then `go` |
| Make where you stand the spawn | World: Spawn, Set spawn here | Hytale's own: spawn set | `world().spawn`, then `set` |
| Clear a world's spawn | World: Spawn, Back to default | Hytale's own: spawn default | `world().spawn`, then `reset` |
| See the time, day and pause of each world | World: Time | Hytale's own: time | `world().time`, then `list` |
| Set the time of day | World: Time, hour field and Set time | Hytale's own: time (with an hour) | `world().time`, then `set` |
| Set Dawn, Midday, Dusk or Midnight | World: Time, Dawn, Midday, Dusk, Midnight | Hytale's own: time Dawn (and the others) | `world().time`, then `set` |
| Pause or resume the time | World: Time, Pause or Resume | Hytale's own: time pause | `world().time`, then `setPaused` |
| Say that a mod keeps a world's time | World: Time names the mod | none (a mod's own call) | `world().keepsTime` |
| See the forced and saved weather of each world, and the weather types | World: Weather | Hytale's own: weather get | `world().weather`, then `list` and `types` |
| Set a weather on a world | World: Weather, Weather to set and Set weather (asks first if the world has a saved weather) | Hytale's own: weather set | `world().weather`, then `set` |
| Let a world's weather change by itself again | World: Weather, Let it change again (asks first if the world has a saved weather) | Hytale's own: weather reset | `world().weather`, then `clear` |

## Automation

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the rules | Automation tab | `/cc-rules` | `rules().list` |
| Read one rule | Automation row: Edit (opens the form) | `/cc-rules` (summary) | `rules().get` |
| Create a rule | Automation: + New rule, "Turn the rule on when saved", Save | `/cc-rule-add <fields>` | `rules().save` (no `editing`) |
| Change a rule | Automation row: Edit, Save | `/cc-rule-edit <id> <fields>` | `rules().save` (with `editing`) |
| Turn a rule on or off | Automation row: toggle | `/cc-rule-toggle <id>` | `rules().toggle` |
| Run a rule once now | Automation row: Test | `/cc-rule-test <id>` | `rules().test` |
| Delete a rule | Automation row: Remove | `/cc-rule-remove <id>` | `rules().remove` |
| Built-in triggers, conditions and actions | Rule form dropdowns | `/cc-rule-add` lists them for an unknown id | `rules().triggers`, `rules().conditions`, `rules().actions` |
| Triggers and actions mods offer | Rule form: list of the ids mods offer | `/cc-rules` | `rules().modTriggers`, `rules().modActions` |

## Announcements

Rotating announcements, in the Automation tab's **Announcements** view. Players need
`ofatech.controlcore.announcements` (or admin); the API acts with full rights or a player's through `actingFor`.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the announcements and settings | Automation -> Announcements | `/cc-announce-list` | `announcements().list`, `announcements().settings` |
| Add an announcement | Automation -> Announcements: text, Add announcement | `/cc-announce-add <text>` | `announcements().add` |
| Delete an announcement | Announcements row: Remove (press twice) | `/cc-announce-remove <id>` | `announcements().remove` |
| Turn one announcement on or off | Announcements row: Turn on / Turn off | `/cc-announce-toggle <on or off> --id=<id>` | `announcements().setEnabled` |
| Move an announcement | Announcements row: Up / Down | `/cc-announce-move <id> <up or down>` | `announcements().move` |
| Turn announcements on or off | Announcements: Turn announcements on / off | `/cc-announce-toggle <on or off>` | `announcements().setSettings` |
| Interval, order, channel, minimum players | Announcements: fields, Save settings | `/cc-announce-set [--interval=] [--order=] [--channel=] [--min-players=]` | `announcements().setSettings` |
| Send the next one now | Announcements: Send next now | `/cc-announce-now` | `announcements().sendNow` |
| Send one announcement now | Announcements row: Send now | `/cc-announce-now --id=<id>` | `announcements().send` |
## Backups & restarts

Backups are Hytale's own universe zips in config.json's `Backup.Directory`; a restore happens at the next start, before
the worlds load. Backups need `ofatech.controlcore.backups`, restarts `ofatech.controlcore.restart` (admins have both);
the API acts with full rights or a player's through `actingFor`.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Is a backup directory set | Server Configs -> Backups: top line | `/cc-backups` | `backups().configured` |
| Set the backup directory | Server Configs -> Backups: folder, Set directory | `/cc-backup --directory=<folder>` | `backups().setDirectory` |
| Back up now | Server Configs -> Backups: Back up now | `/cc-backup` | `backups().create` |
| List the backups | Server Configs -> Backups: list | `/cc-backups` | `backups().list` |
| Delete a backup | Backups row: Delete (press twice) | `/cc-backup-delete <name> confirm` | `backups().delete` |
| Restore a backup at the next start | Backups row: Restore on next start (press twice) | `/cc-backup-restore <name> confirm` | `backups().restoreOnNextStart` |
| Show the planned restore | Server Configs -> Backups: orange bar | `/cc-backups` | `backups().pendingRestore` |
| Cancel the planned restore | Backups: Cancel restore | `/cc-backup-restore-cancel` | `backups().cancelRestore` |
| Restart after a countdown | Restart banner, Health tab: countdown, Restart (press twice) | `/cc-restart [--in=] [--reason=]` | `server().restart` |
| Cancel the restart | Restart banner or Health tab: Cancel restart | `/cc-restart-cancel` | `server().cancelRestart` |
| Restart countdown and next scheduled restart | Restart banner, Health tab (also for who holds only the restart right) | `/cc-restart-status` | `server().restartStatus` |
| Countdown length, backup first, scheduled restarts | Mod Settings: Restarts | `/cc-set controlcore:restart-countdown <seconds>` | `settings().write` |
## Players & moderation

`<player>` is a name or UUID.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List players (filter, search) | Players: filter dropdown and search | `/cc-players [--filter=<filter>] [--search=<text>]` | `players().list` |
| Details: status, groups, whitelist, ban, mute, freeze, chat | Players row: Details | `/cc-player <player>` | `players().details` |
| Speed and jump of an online player: the admin's percent, the factors from mods, the result (admin only, read only) | Players row: Details (one line per stat) | `/cc-movement <player>` | `playerMovement().effective`, `playerMovement().list` |
| Inventory as text | Players row: Details, the Inventory part | `/cc-inventory <player>` | `players().inventory` |
| Open an inventory in the game's window (look only) | Players -> Details: Open inventory | `/cc-inventory-open <player>` | `players().openInventory` |
| Recent chat | Players: Recent chat | `/cc-chat` | `players().recentChat` |
| Kick | Players row: Kick; + Player action | `/cc-kick <player> <reason>` | `players().kick` |
| Write a staff note about a player (the player is not told) | + Player action: Write a staff note | `/cc-note <player> <text>` | `moderation().note` |
| Read the staff notes of a player | Players -> Details (last lines, "Staff notes") | `/cc-notes <player>` | `moderation().notes` |
| Warn a player with a reason | Players -> + Player action: Warn a player; People -> player card -> Warning reason | `/cc-strike <player> <reason...>` | `moderation().warn` |
| Read a player's warnings | People -> player card; Players -> Details | `moderation().warnings(player)` | `moderation().warnings` |
| Delete one warning (the step it triggered stays) | People -> player card -> Delete warning | `moderation().deleteWarning(player, id)` | `moderation().deleteWarning` |
| Forget a player: delete what moderation keeps about them (admins only) | + Player action: Forget player | `/cc-forget <player>` | `moderation().forget` |
| Report a player (spam, abuse, cheating, griefing, other, optional text) | People -> player card: Report | `/cc-report <player> <reason...>` | `moderation().report(reporter, reported, reason, text)` |
| Staff reports inbox, open reports first | Reports page | `/cc-reports` | `moderation().reports()` |
| Close a report, or close it as not needed | Reports page: Close / Close as not needed | | `moderation().close(id, asNotNeeded)` |
| Mute | + Player action: Mute (length list or typed length) | `/cc-mute <player> <length>` | `players().mute` |
| Unmute | + Player action: Unmute | `/cc-unmute <player>` | `players().unmute` |
| Freeze | + Player action: Freeze | `/cc-freeze <player>` | `players().freeze` |
| Unfreeze | + Player action: Unfreeze | `/cc-unfreeze <player>` | `players().unfreeze` |
| What a player loses on death (admins) | Players -> Details: On death | `/cc-death-rule <player> <default, keep, drop or custom> [--items=] [--wear=]` | `players().deathRule`, `players().setDeathRule` |
| Switch Adventure and Creative | Players row: Game mode | `/cc-gamemode <player>` | `players().toggleGameMode` |
| Teleport to a player | Players row: Teleport to | `/cc-tp <player>` | `players().teleportTo` |
| Bring a player | Players row: Bring | `/cc-bring <player>` | `players().bring` |
| Maintenance mode status | Players, Whitelisted filter: maintenance bar; Health tab for who holds only the maintenance right | `/cc-maintenance status` | `server().maintenance` |
| Turn maintenance mode on (kicks who may not join) | Players, Whitelisted filter: message, MOTD, turn off after (any 30m, 2h, 1d, 1w), Maintenance on (press twice) | `/cc-maintenance on [--message=] [--motd=] [--for=]` | `server().setMaintenance` (`true`) |
| Turn maintenance mode off | Players, Whitelisted filter: Maintenance off | `/cc-maintenance off` | `server().setMaintenance` (`false`) |
| Make or remove an operator | + Player action: Make / Remove operator | `/cc-op <player>`, `/cc-deop <player>` | `players().operator` |
| Chat filter: blocked words and phrases, whole words or anywhere | Mod Settings > Moderation | none (a setting) | `settings().read` / `settings().write` for `controlcore:chat-filter-words` and `controlcore:chat-filter-anywhere` |
| Refusal message for blocked chat and private messages | Mod Settings > Moderation | none (a setting) | `settings().read` / `settings().write` for `controlcore:chat-filter-message` |
| Anti-spam: lines per window and repeated-text limits | Mod Settings > Moderation | none (a setting) | `settings().read` / `settings().write` for `controlcore:chat-spam-*` |
| Set a world default or the server default for everyone | Mod Settings: under "World defaults", a Server default row and one row per world, each with Save and Default | `/cc-set-world <id> <world> <value>`, `/cc-reset-world <id> <world>`, `/cc-set-server-default <id> <value>`, `/cc-reset-server-default <id>` | `settings().layers()` |

## Bans

Banning and unbanning also appear in **Players & moderation** as buttons on the player row. The API methods are on `players()`.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List the bans | Players: Banned filter | `/cc-bans` | `players().list` (`BANNED`) |
| Ban | Players row: Ban; + Player action (length list or typed length) | `/cc-ban <player> <length> <reason>` | `players().ban` |
| Unban | Players row: Unban; + Player action | `/cc-unban <player>` | `players().unban` |

## Whitelist

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Add to or remove from the whitelist | + Player action | `/cc-whitelist-add <player>`, `/cc-whitelist-remove <player>` | `players().whitelist` |
| List the whitelist | Players: Whitelisted filter | `/cc-whitelist` | `players().list` (`WHITELISTED`) |
| Require the whitelist to join | Players, Whitelisted filter: Require whitelist / Stop requiring | `/cc-whitelist-require <on or off>` | `players().whitelistRequired`, `players().requireWhitelist` |

## Groups

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| List groups and their permissions | + Player action: group dropdown | `/cc-groups` | `players().groups`, `players().groupPermissions` |
| Add to or remove from a group | + Player action | `/cc-group <add or remove> <player> <group>` | `players().group` |
| Set as only group | + Player action: Set as only group | `/cc-group set <player> <group>` | `players().setOnlyGroup` |
| Give or take a group permission | + Player action: Give / Take a permission | `/cc-group-perm <give or take> <group> <node>` | `players().groupPermission` |

## HUD

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Hide or show my whole HUD | Player Prefs -> ControlCore: HUD: Hide the whole HUD | `/cc-hud <hide, show or toggle>` | `huds().isHidden`, `huds().setHidden` |
| List the HUD parts and mods' HUDs | Player Prefs -> ControlCore: HUD | `/cc-prefs` | `huds().elements` |
| Turn one HUD part on or off for me | Player Prefs -> HUD row | `/cc-pref <hud id> <true or false>` | `huds().isVisible` (read), `settings().write` with a player |
| Force a HUD part shown or hidden for everyone | Mod Settings -> ControlCore: HUD | `/cc-set controlcore:hud-rule.<part> <rule>` | `settings().write` |

## Notifications

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Toast to a player | Automation -> Send message: toast, one player | `/cc-toast <player> <style> <text>` | `notifications().toast` |
| Toast to everyone | Automation -> Send message: toast, everyone | `/cc-toast everyone <style> <text>` | `notifications().toastAll` |
| Warning bar to a player | Automation -> Send message: warning, one player | `/cc-warn <player> <seconds> <text>` | `notifications().warning` |
| Warning bar to everyone | Automation -> Send message: warning, everyone | `/cc-warn everyone <seconds> <text>` | `notifications().warningAll` |
| Clear a warning bar | Automation -> Send message: clear | `/cc-warn-clear <player or everyone>` | `notifications().clearWarning`, `notifications().clearWarningAll` |
| Toast to the online admins | Automation -> Send message: toast, admins | `/cc-toast admins <style> <text>` | `notifications().toastAdmins` |
| Warning bar to the online admins | Automation -> Send message: warning, admins | `/cc-warn admins <seconds> <text>` | `notifications().warningAdmins` |
| Clear the admins' warning bar | Automation -> Send message: clear, admins | `/cc-warn-clear admins` | `notifications().clearWarningAdmins` |

## Restore defaults

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| How many rows would be reset | Restore defaults (first press) | `/cc-restore-defaults <section> check [--search=<text>]` | `defaults().count` |
| Reset the rows shown (safety snapshot first); resetting Mod Settings can remove server and world layers, leaving player overrides | Restore defaults (second press), end of the search line | `/cc-restore-defaults <section> confirm [--search=<text>]` | `defaults().restore` |

## Panel opening

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Is the panel available | — | — | `controlPanel().isAvailable` |
| Open the admin panel | Ctrl + F (can be changed in Keymaps); CustomInventory: ControlCore button | `/open-admin-config` | `controlPanel().open` |
| Open my preferences | Ctrl + F (players); CustomInventory: ControlCore button (players) | `/prefs` | `controlPanel().open` (preference tabs) |
| Open the hub, or one page of it | Ctrl + F; the menu on the left | `/cc-hub [--page=<page>]` | `hub().open` |
| See which page a player has open | - | - | `hub().openPage` |
| Draw a player's page again | - | - | `hub().refresh` |
| Answer a click on a mod's page later | - | - (mods do this, on the player's own click) | `hub().later` |
| Close the hub | Close | - | `hub().close` |
| Add a page, see all of them, hide, pin or move one | Mod Hub: Open, Pin to menu; Mod Settings: ControlCore, the page's name (hide, pin, place) | `/cc-set controlcore:hub-page.<mod>.<key>.enabled <value>` (also `.pinned`, `.order`) | `hub().pages` |
| List the pages mods add, and what mods add to other pages | Mod Hub (pages); Mod Settings: ControlCore, Additions to hub pages | `/cc-hub-pages` | `hub().pages`, `hub().extensions` |
| Hide, pin or move a page in one go | Mod Hub: Pin to menu; Mod Settings: ControlCore, the page's name | `/cc-hub-page <page> [--enabled=<value>] [--pinned=<value>] [--order=<number>]` | `hub().pages` |
| Add to a page of another mod or of ControlCore, or turn such an addition off | The page itself; ControlCore's pages: From other mods; Mod Settings: ControlCore, Additions to hub pages | `/cc-set controlcore:hub-extension.<mod>.<key>.enabled <value>` | `hub().extensions` |
| See the Home page and its cards | Home | `/cc-hub --page=controlcore:home` | `hub().home` |
| Add a card to Home, replace, move or remove one | - | - (mods do this) | `hub().home` |
| See what waits for your answer | Home: Waiting for you; the number on Home in the menu | `/cc-waiting` | `hub().waiting` |
| Answer something that waits for you | Home: Waiting for you | `/cc-waiting-answer <item> <answer>` | `hub().waiting` |
| See what is coming up, soonest first | Home: Coming up (the three next, and the whole list when opened) | `/cc-upcoming` | `hub().upcoming().of` |
| Add what is coming up for everyone or one player, or take it back | - | - (mods do this) | `hub().upcoming().post`, `hub().upcoming().withdraw` |
| Track an entry of Coming up on my screen, counting down to its time | Home: Coming up, **Track** on a row | - (the box is stopped with `/cc-untrack`) | `hub().tracking().track` |
| Put a goal in a box on my screen, change or end it, see which | - | - (mods do this, on the player's own click) | `hub().tracking` |
| Stop tracking the goal on my screen | Home: On your screen, Stop tracking | `/cc-untrack` | `hub().tracking().end` |
| See the shortcuts | Home: Shortcuts | `/cc-shortcuts` | `hub().shortcuts` |
| Run a shortcut | Home: Shortcuts | - (type the command itself) | `hub().shortcuts` |
| Add, change or remove a shortcut | Home: Change shortcuts | `/cc-shortcut-add <name> <command>`, `/cc-shortcut-edit <name> <command>`, `/cc-shortcut-remove <name>` | `hub().shortcuts` |
| See your favourite settings | Home: Favourites | `/cc-favourites` | `hub().favourites` |
| Add or remove a favourite | **Favourite** / **Unfavourite** on a setting's row | `/cc-favourite-add <setting>`, `/cc-favourite-remove <setting>` | `hub().favourites` |
| Reorder favourites | - | - | `hub().favourites` |
| See what mods show about a player | Players: Details: From other mods | `/cc-hub --page=controlcore:profile/<uuid>` | `hub().profile` |
| Add facts or buttons about players, replace, move or remove them | - | - (mods do this) | `hub().profile` |
| Ask a player something, change it or take it back | - | - (mods do this) | `hub().waiting` |
| See the looks, and which one a player has | Player Prefs: ControlCore, Look | `/cc-prefs` | `themes().all`, `themes().of` |
| Choose a look | Player Prefs: ControlCore, Look | `/cc-pref controlcore:theme <look>` | `themes().choose` |
| Pick own menu colours | Player Prefs: ControlCore, Own menu colours and the three colours | `/cc-pref controlcore:own-colors true`, `/cc-pref controlcore:color-panel <#rrggbb>` | `themes().colors` (read) |
| Choose the look of players who did not choose | Mod Settings: ControlCore, Default look | `/cc-set controlcore:default-theme <look>` | `themes().serverDefault`, `themes().setServerDefault` |
| Open one mod's settings | Mods row: Settings | `/cc-config <mod>` | `controlPanel().openForMod` |

## Debug tools

Exception: panel and command only. Players need `ofatech.controlcore.debug`.

| Operation | Panel (where) | Command | API method |
|---|---|---|---|
| Input probe on or off | Keymaps -> Server defaults -> Debug tools | `/cc-input-probe` | — |
| Key test screen | Keymaps -> Server defaults -> Debug tools | `/cc-key-probe input` | — |

## Not in these tables (API for mods)

These describe or plumb a mod's own integration and have no panel button or command, so `ParityDocTest` allow-lists
them: `actingFor` and `register`/`unregister` on every section, `events()`, `scheduler()`, `sessions()`, `actions()`
(automation actions and triggers a mod adds), `playerData()` (a mod's own values per player),
`saves().file` and `saves().player` (a mod's own saves), `permissions().has`
(a mod checking its own nodes), `settings().setModName`, `settings().modName`,
`settings().setCategoryPermission`, `settings().categoryPermission`, `settings().require` (a mod's own check on its
setting), `settings().onAnyChange`, `players().rights`, and
the chat/title helpers `notifications().message`, `broadcast`, `toAdmins`, `title`, `titleAll` (automation rules
send these as actions).
