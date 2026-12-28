# ControlCore feature check, night of 2026-12-27

Taken from the code of `feature/0.31.0-layout`. The installed game has 0.30.0: rows marked "(0.31 only)" are not in it.

- **Automatic test**: a test that has been seen to fail when this feature was broken on purpose; otherwise "none". "none" does not mean that no test touches it.
- **Test server**: typed into the console of a real Hytale 0.8.3 server. A server start does not check screen files or clicks, so pages, buttons and player-only commands are "not tested" there.
- **In game**: left empty for the lead.

## Commands (166)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| /cc-announce-add | /cc-announce-add <text> | Add a rotating announcement | none | `cc-announce-add NightTwo` answered: Announcement 1 added.[m | |
| /cc-announce-list | /cc-announce-list | List the rotating announcements and their settings | none | `cc-announce-list` answered: 1 of 1 announcements on - Announcements off (every 10 min, in turn, in chat, from 0 players online). | |
| /cc-announce-move | /cc-announce-move <id> <direction> | Move a rotating announcement up or down the list | none | `cc-announce-move 1 up` answered: [38;5;203mAnnouncement 1 can't move further.[0m[m | |
| /cc-announce-now | /cc-announce-now [--id=..] | Send the next rotating announcement, or one of them, now | none | `cc-announce-now --id=1` answered: Sent: NightTwo[m | |
| /cc-announce-remove | /cc-announce-remove <id> | Delete a rotating announcement | none | `cc-announce-remove 1` answered: Announcement 1 removed.[m | |
| /cc-announce-set | /cc-announce-set [--interval=..] [--order=..] [--channel=..] [--min-players=..] | Change how rotating announcements are sent | none | `cc-announce-set --interval=300` answered: Announcements off (every 300 min, in turn, in chat, from 0 players online).[m | |
| /cc-announce-toggle | /cc-announce-toggle <state> [--id=..] | Turn rotating announcements, or one of them, on or off | none | `cc-announce-toggle off --id=1` answered: Announcement 1 is off.[m | |
| /cc-backup | /cc-backup [--directory=..] | Back up the universe now | none | `cc-backup` answered: [38;5;203mBackups are not set up: set Backup directory in Server Configs (Backups view) or with /cc-backup --directory=backups.[0m[m | |
| /cc-backup-delete | /cc-backup-delete <name> <confirm> | Delete a backup | none | not tested | |
| /cc-backup-restore | /cc-backup-restore <name> <confirm> | Restore a backup at the next server start | none | not tested | |
| /cc-backup-restore-cancel | /cc-backup-restore-cancel | Cancel the restore planned for the next start | none | `cc-backup-restore-cancel` answered: [38;5;203mNo restore is planned.[0m[m | |
| /cc-backups | /cc-backups | List the backups and a planned restore | none | `cc-backups` answered: Backups are not set up: set a backup directory first.[m | |
| /cc-ban | /cc-ban <player> <length> <reason> | Ban a player, permanently or for a while | none | `cc-ban Nobody 1h test` answered: [m[2026/12/28 02:52:47 INFO] [ControlCore\|P] No Hytale player is called Nobody.[m | |
| /cc-bans | /cc-bans | List the banned players | none | `cc-bans` answered: Nobody is banned.[m | |
| /cc-bind | /cc-bind <id> <keys> (in game only) | Change your keys for a key action | none | not tested | |
| /cc-bind-reset | /cc-bind-reset <id> (in game only) | Go back to the server's keys for a key action | none | not tested | |
| /cc-bind-server | /cc-bind-server <id> <keys>; needs settings | Change the server's keys for a key action (players who chose their own keep them) | none | `cc-bind-server controlcore:toggle-hud ctrl+h` answered: The server's keys for Hide or show the HUD are now CTRL + H. CTRL + H is not available: Hytale does not tell servers about H yet. Give it a | |
| /cc-bind-server-reset | /cc-bind-server-reset <id>; needs settings | Go back to the mod's default keys for a key action | none | `cc-bind-server-reset controlcore:toggle-hud` answered: The server's keys for Hide or show the HUD are now none. It has no key yet, so it never runs: pick one in Keymaps or with /cc-bind-server.[ | |
| /cc-bring | /cc-bring <player> (in game only) | Teleport an online player to you | none | not tested | |
| /cc-chat | /cc-chat | Show the last 50 chat messages | none | `cc-chat` answered: Recent chat | |
| /cc-claim | /cc-claim [--name=..] [--server=..] | Claim the chunk you stand in | LandRuntimeTest | not tested | |
| /cc-claim-admin | /cc-claim-admin <on> | Switch working in others' claims on or off; admins only | none | `cc-claim-admin on` answered: [38;5;203mOnly a player can do this.[0m[m | |
| /cc-claim-delete | /cc-claim-delete <claim> [--confirm=..] | Delete a claim and all its chunks | none | not tested | |
| /cc-claim-give | /cc-claim-give <claim> <player> [--confirm=..] | Move a claim to another owner; admins only | none | not tested | |
| /cc-claim-here | /cc-claim-here | Whose land is this? | none | not tested | |
| /cc-claim-limit | /cc-claim-limit <player> [--chunks=..] | Set how many chunks a player may claim; admins only | none | `cc-claim-limit Nobody --chunks=5` answered: [38;5;203mOnly a player can do this.[0m[m | |
| /cc-claim-name | /cc-claim-name <claim> <name> | Rename a claim | none | not tested | |
| /cc-claim-open | /cc-claim-open <claim> <open> | Let everybody use the blocks of a claim, or nobody | none | not tested | |
| /cc-claim-trust | /cc-claim-trust <claim> <player> <level> | Let a player use or build on a claim | none | not tested | |
| /cc-claim-untrust | /cc-claim-untrust <claim> <player> | Take back a player's trust on a claim | none | not tested | |
| /cc-claims | /cc-claims [--all=..] [--search=..] | List your claims | none | `cc-claims` answered: No claims.[m | |
| /cc-claims-accept | /cc-claims-accept [--confirm=..] | After claims.json could not be read: go on with what is left | none | not tested | |
| /cc-clashes | /cc-clashes | List what more than one mod added under the same id, and whose is used | none | `cc-clashes` answered: No two mods add the same thing.[m | |
| /cc-config | /cc-config <mod> (in game only) | Open the settings of one mod | none | not tested | |
| /cc-configs | /cc-configs [--world=..] [--search=..] | List the keys of the server's config.json or of a world, with value and default | none | `cc-configs` answered: config.json (66): | |
| /cc-death-rule | /cc-death-rule <player> <rule> [--items=..] [--wear=..] | Set what one player loses on death | none | `cc-death-rule Nobody keep` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-deop | /cc-deop <player> | Remove a player from the operators | none | `cc-deop Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-diagnostics | /cc-diagnostics | Show the server's health and write a shareable report (passwords and IPs removed) | none | `cc-diagnostics` answered: [m[2026/12/28 02:53:07 INFO] [ControlCore\|P] Wrote diagnostics report mods/OFATech_ControlCore/diagnostics/report-20261227-2353 | |
| /cc-favourite-add | /cc-favourite-add <setting> (in game only) | Keep a setting on Home | none | not tested | |
| /cc-favourite-remove | /cc-favourite-remove <setting> (in game only) | Take a setting off Home | none | not tested | |
| /cc-favourites | /cc-favourites (in game only) | List the settings you keep on Home | none | not tested | |
| /cc-forget | /cc-forget <player> [--confirm=..]; needs settings | Delete everything moderation keeps about a player (admins only) | none | `cc-forget Nobody` answered: [38;5;203mDelete everything moderation keeps about this player (staff notes and warnings). This can't be undone. Backups made by ControlCor | |
| /cc-freeze | /cc-freeze <player> | Hold a player in place; offline players are frozen when they join | none | `cc-freeze Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-frequencies | /cc-frequencies | List the frequencies you can use | none | `cc-frequencies` answered: [38;5;203mOnly a player can do this.[0m[m | |
| /cc-frequency-add | /cc-frequency-add <name> | Make a private frequency | none | `cc-frequency-add nightfreq` answered: [38;5;203mOnly a player can do this.[0m[m | |
| /cc-frequency-delete | /cc-frequency-delete <frequency> [--confirm=..] | Delete a frequency | none | `cc-frequency-delete nightfreq2 --confirm=yes` answered: [38;5;203mOnly a player can do this.[0m[m | |
| /cc-frequency-public | /cc-frequency-public <frequency> <on> | Let everybody use a frequency, or only you | none | `cc-frequency-public nightfreq on` answered: [38;5;203mOnly a player can do this.[0m[m | |
| /cc-frequency-rename | /cc-frequency-rename <frequency> <name> | Rename a frequency | none | `cc-frequency-rename nightfreq nightfreq2` answered: [38;5;203mOnly a player can do this.[0m[m | |
| /cc-gamemode | /cc-gamemode <player> | Switch an online player between Adventure and Creative | none | `cc-gamemode Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-get | /cc-get <id> | Show a ControlCore setting | none | `cc-get controlcore:automation-enabled` answered: Automation rules run (controlcore:automation-enabled) | |
| /cc-group | /cc-group <action> <player> <group> | Add a player to a permission group, remove them from it, or make it their only group | none | `cc-group list Nobody nightgroup` answered: [38;5;203mUse add, remove, set.[0m[m | |
| /cc-group-perm | /cc-group-perm <action> <group> <node> | Give a permission group a permission node or take one away | none | `cc-group-perm remove nightgroup controlcore.night` answered: [38;5;203mUse give, take.[0m[m | |
| /cc-groups | /cc-groups | List the permission groups and their permissions | none | `cc-groups` answered: Permission groups (7): | |
| /cc-guide | /cc-guide (in game only) | Open the Guide that mods add | none | not tested | |
| /cc-guide-bookmark | /cc-guide-bookmark <entry> (in game only) | Bookmark an entry of the Guide, or take the bookmark off | none | not tested | |
| /cc-guide-bookmarks | /cc-guide-bookmarks (in game only) | List your bookmarks in the Guide | none | not tested | |
| /cc-guide-search | /cc-guide-search <words> (in game only) | Search the Guide for what you can read | none | not tested | |
| /cc-history | /cc-history [--filter=..] [--kind=..] | List the latest changes to server settings, config.json, keys, permissions and mods | none | `cc-history` answered: Latest changes (7 of 7): | |
| /cc-history-clear | /cc-history-clear <age> | Delete recorded changes older than a number of days, or all of them | none | not tested | |
| /cc-hub | /cc-hub [--page=..] (in game only) | Open the hub with every page you may see | none | `cc-hub` answered: [38;5;203mOnly players can use this command.[0m[m | |
| /cc-hub-page | /cc-hub-page <page> [--enabled=..] [--pinned=..] [--order=..] | Show, hide, pin or move a page that a mod adds to the hub | none | not tested | |
| /cc-hub-pages | /cc-hub-pages | List the pages that mods add to the hub, and what mods add to other pages | none | `cc-hub-pages` answered: - controlcore:reports: Reports, from ControlCore, place 0[m | |
| /cc-hud | /cc-hud <action> (in game only) | Hide or show your whole HUD | none | not tested | |
| /cc-ignore | /cc-ignore <player> | Stop getting messages from a player | none | not tested | |
| /cc-ignored | /cc-ignored | List the players you ignore | none | `cc-ignored` answered: [38;5;203mOnly a player can use this command.[0m[m | |
| /cc-input-probe | /cc-input-probe (in game only); needs debug | Show in chat what your client sends when you press keys (run again to stop) | none | not tested | |
| /cc-inventory | /cc-inventory <player> | Show what an online player is carrying | none | `cc-inventory` answered: The wrong number of required argument was specified. Expected: 1, actual: 0 | |
| /cc-inventory-open | /cc-inventory-open <player> (in game only) | Look at an online player's inventory in the game's window (look only) | none | not tested | |
| /cc-key-game-action | /cc-key-game-action <id> <mode>; needs settings | Choose whether one key action keeps the key's game action: server, keep or replace | none | not tested | |
| /cc-key-probe | /cc-key-probe <target> (in game only); needs debug | Open a test screen that shows what your client reports for each key | none | not tested | |
| /cc-keybind-add | /cc-keybind-add <name> <keys> <command>; needs settings | Create or replace a key bind that runs a command as the player who presses it | none | not tested | |
| /cc-keybind-add-server | /cc-keybind-add-server <name> <keys> <command>; needs settings | Create or replace a key bind that runs a command as the server (only for players with keys.server) | none | `cc-keybind-add-server nightkey ctrl+j help` answered: Key bind custom:nightkey (CTRL + J): Runs /help as the server. Only players with keys.server can use it. CTRL + J is not available: Hytale d | |
| /cc-keybind-list | /cc-keybind-list; needs settings | List the key binds created with /cc-keybind-add | none | `cc-keybind-list` answered: Custom key binds (edit by adding the same name again, delete with /cc-keybind-remove): | |
| /cc-keybind-remove | /cc-keybind-remove <name>; needs settings | Delete a key bind created with /cc-keybind-add | none | `cc-keybind-remove nightkey` answered: Removed the key bind custom:nightkey.[m | |
| /cc-keys | /cc-keys | List the key actions and your key bindings | none | `cc-keys` answered: Key actions (change with /cc-bind <id> <keys>, for example /cc-bind controlcore:open-preferences ctrl+f): | |
| /cc-kick | /cc-kick <player> <reason> | Kick an online player | none | `cc-kick Nobody test` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-links | /cc-links | List the links between mods and why one is off | none | `cc-links` answered: No mod has registered a link.[m | |
| /cc-maintenance | /cc-maintenance <state> [--message=..] [--motd=..] [--for=..] | Turn maintenance mode on or off, or show it | none | `cc-maintenance off` answered: [m[2026/12/28 03:00:55 INFO] [ControlCore\|P] Maintenance mode is off[m | |
| /cc-mod-configs | /cc-mod-configs <mod> | Show a mod's config files (read-only) | none | `cc-mod-configs OFATech:ControlCore` answered: Config files of ControlCore (read-only: edit them while the server is stopped) | |
| /cc-mod-info | /cc-mod-info <mod> | Show what a mod needs, can use and is needed by | none | `cc-mod-info OFATech:ControlCore` answered: ControlCore v0.30.0 (OFATech:ControlCore) - running | |
| /cc-mod-off | /cc-mod-off <mod> <confirm> | Turn a mod off from the next start | none | not tested | |
| /cc-mod-on | /cc-mod-on <mod> <confirm> | Turn a mod on from the next start | none | not tested | |
| /cc-mods | /cc-mods; needs settings | List the server's mods and whether they run | none | `cc-mods` answered: Mods (1): | |
| /cc-movement | /cc-movement <player> | Show a player's speed and jump: the admin's value, the factors from mods and the result | none | not tested | |
| /cc-msg | /cc-msg <player> <text> | Send a private message. The server's log keeps commands, so whoever runs the server can read it | none | `cc-msg Nobody hi` answered: [38;5;203mOnly a player can use this command.[0m[m | |
| /cc-mute | /cc-mute <player> <length> | Stop a player from chatting, permanently or for a while | none | `cc-mute Nobody 1h` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-note | /cc-note <player> <text> | Write a staff note about a player (the player is not told) | none | `cc-note Nobody hi` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-notes | /cc-notes <player> | Show the staff notes about a player | none | `cc-notes Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-op | /cc-op <player> | Make a player an operator | none | `cc-op Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-perm | /cc-perm <target> <side> <node>; needs settings | Set who may see or change a setting, a category (category:<name>) or a mod (mod:<id>) | none | not tested | |
| /cc-perm-check | /cc-perm-check <id>; needs settings | Show who may see and change a setting, and which rule decides it | none | `cc-perm-check controlcore:automation-enabled` answered: Automation rules run (controlcore:automation-enabled) | |
| /cc-perms | /cc-perms; needs settings | List the rules for who may see and change settings | none | `cc-perms` answered: No setting permission rules yet. Add one with /cc-perm; mods' own rules and the defaults apply (server settings: admins; preferences: everyo | |
| /cc-player | /cc-player <player> | Show a player's status, groups, whitelist, ban, mute, freeze and recent messages | none | `cc-player Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-players | /cc-players [--filter=..] [--search=..] | List players like the Players tab, with an optional filter and search | none | `cc-players` answered: No players match.[m | |
| /cc-pref | /cc-pref <id> <value> (in game only) | Change one of your ControlCore preferences | none | not tested | |
| /cc-pref-reset | /cc-pref-reset <id> (in game only) | Return one of your ControlCore preferences to the default | none | not tested | |
| /cc-prefs | /cc-prefs (in game only) | List your preferences registered with ControlCore | none | not tested | |
| /cc-profile | /cc-profile <profile> | Switch to a profile (saves the current state as before-<name> first) | none | `cc-profile night` answered: [m[2026/12/28 02:54:51 INFO] [ControlCore\|P] Console saved snapshot before-night (config, worlds, settings, keys, permissions, | |
| /cc-profile-mark | /cc-profile-mark <snapshot> | Mark a snapshot as a profile so it shows in /cc-profiles | none | `cc-profile-mark night` answered: night is now a profile.[m | |
| /cc-profile-preview | /cc-profile-preview <profile> | Show what switching to a profile would change, without changing anything | none | `cc-profile-preview night` answered: The server already matches night.[m | |
| /cc-profile-unmark | /cc-profile-unmark <profile> | Turn a profile back into a plain snapshot (only admins change existing profiles) | none | `cc-profile-unmark night` answered: night is no longer a profile.[m | |
| /cc-profiles | /cc-profiles | List the profiles and show which one is active | none | `cc-profiles` answered: No profile applied yet. | |
| /cc-reply | /cc-reply <text> | Answer the last private message. The server's log keeps commands, so whoever runs the server can read it | none | `cc-reply hi` answered: [38;5;203mOnly a player can use this command.[0m[m | |
| /cc-report | /cc-report <player> <reason> | Report a player to staff (the reported player is not told) | none | `cc-report Nobody test` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-reports | /cc-reports | Show the staff reports inbox, open reports first | none | `cc-reports` answered: [38;5;203mOnly players in the game can do that.[0m[m | |
| /cc-reset | /cc-reset <id> | Return a ControlCore server setting to its default | none | `cc-reset controlcore:automation-enabled` answered: [m[2026/12/28 02:53:25 INFO] [ControlCore\|P] Console reset controlcore:automation-enabled[m | |
| /cc-reset-server-default | /cc-reset-server-default <id> | Remove the server default for a layered player setting | none | `cc-reset-server-default controlcore:accept-teleport-requests` answered: [38;5;203mcontrolcore:accept-teleport-requests has no layers.[0m[m | |
| /cc-reset-world | /cc-reset-world <id> <world> | Remove a world default for a layered player setting | none | `cc-reset-world controlcore:automation-enabled default` answered: [38;5;203mcontrolcore:automation-enabled has no layers.[0m[m | |
| /cc-restart | /cc-restart [--in=..] [--reason=..] | Restart the server after a countdown | none | not tested | |
| /cc-restart-cancel | /cc-restart-cancel | Cancel the restart countdown | none | `cc-restart-cancel` answered: [38;5;203mNo restart is counting down.[0m[m | |
| /cc-restart-pending | /cc-restart-pending | List what was changed and only applies after a restart | none | `cc-restart-pending` answered: Nothing waits for a restart.[m | |
| /cc-restart-status | /cc-restart-status | Show the restart countdown and the next scheduled restart | none | `cc-restart-status` answered: No restart is counting down.[m | |
| /cc-restore-defaults | /cc-restore-defaults <section> <step> [--search=..] | Put every changed row of a section back to its default, like the panel's button | none | `cc-restore-defaults mod-settings 1` answered: [38;5;203mUse check, confirm.[0m[m | |
| /cc-rollback | /cc-rollback <change> | Put back the value a change replaced (see /cc-history for the numbers) | none | not tested | |
| /cc-rule-add | /cc-rule-add <rule> | Create an automation rule | none | not tested | |
| /cc-rule-edit | /cc-rule-edit <id> <changes> | Change parts of an automation rule; parts you leave out stay as they are | none | not tested | |
| /cc-rule-remove | /cc-rule-remove <rule> | Delete an automation rule | none | not tested | |
| /cc-rule-test | /cc-rule-test <rule> [--command=..] | Run an automation rule once now, ignoring its trigger, conditions and cooldown | none | `cc-rule-test nightrule` answered: [38;5;203mThere is no rule nightrule.[0m[m | |
| /cc-rule-toggle | /cc-rule-toggle <rule> | Turn an automation rule on or off | none | not tested | |
| /cc-rules | /cc-rules | List the automation rules, and the actions and triggers mods offer | none | `cc-rules` answered: Automation rules (0):[m | |
| /cc-save-copy-delete | /cc-save-copy-delete <copy> <confirm> | Delete a copy made before a save was upgraded | none | not tested | |
| /cc-saves | /cc-saves | List the saves that are not being kept, the damaged ones and the copies made before upgrades | none | `cc-saves` answered: Every save is being kept.[m | |
| /cc-set | /cc-set <id> <value> | Change a ControlCore server setting | none | `cc-set controlcore:automation-enabled false` answered: [m[2026/12/28 02:53:23 INFO] [ControlCore\|P] Console set controlcore:automation-enabled[m | |
| /cc-set-server-default | /cc-set-server-default <id> <value> | Set the server default for a layered player setting | none | `cc-set-server-default controlcore:accept-teleport-requests false` answered: [38;5;203mcontrolcore:accept-teleport-requests has no layers.[0m[m | |
| /cc-set-world | /cc-set-world <id> <world> <value> | Set a world default for a layered player setting | none | `cc-set-world controlcore:automation-enabled default false` answered: [38;5;203mcontrolcore:automation-enabled has no layers.[0m[m | |
| /cc-settings | /cc-settings | List the server settings registered with ControlCore | none | `cc-settings` answered: Server settings (83): | |
| /cc-settings-check | /cc-settings-check | List unknown keys and wrong values in ControlCore's settings files; admins only | none | `cc-settings-check` answered: No unknown keys or wrong values in Settings.json, SettingValues.json or SettingPermissions.json.[m | |
| /cc-shortcut-add | /cc-shortcut-add <name> <command> [--confirm=..] | Add a button to Home that runs a command as the admin who presses it | none | not tested | |
| /cc-shortcut-edit | /cc-shortcut-edit <name> <command> [--rename=..] [--confirm=..] | Change a command button on Home | none | not tested | |
| /cc-shortcut-remove | /cc-shortcut-remove <name> | Remove a command button from Home | none | not tested | |
| /cc-shortcuts | /cc-shortcuts | List the command buttons that admins have on Home | none | not tested | |
| /cc-slowdown | /cc-slowdown | What slowdown protection has lowered; admins only | none | `cc-slowdown` answered: State: Off | |
| /cc-slowdown-pause | /cc-slowdown-pause <minutes> | Put everything back and lower nothing for a while; admins only | none | `cc-slowdown-pause 1` answered: [38;5;203mSlowdown protection is off.[0m[m | |
| /cc-slowdown-restore | /cc-slowdown-restore | Put back what slowdown protection lowered; admins only | none | `cc-slowdown-restore` answered: Everything slowdown protection lowered is back.[m | |
| /cc-snapshot-delete | /cc-snapshot-delete <name> | Delete a saved snapshot | none | `cc-snapshot-delete night` answered: [m[2026/12/28 02:54:58 INFO] [ControlCore\|P] Deleted snapshot night[m | |
| /cc-snapshot-diff | /cc-snapshot-diff <name> | Show what restoring a snapshot would change, without changing anything | none | `cc-snapshot-diff night` answered: night matches the current state; nothing to restore.[m | |
| /cc-snapshot-restore | /cc-snapshot-restore <name> | Restore a snapshot (check it first with /cc-snapshot-diff) | none | `cc-snapshot-restore night` answered: [m[2026/12/28 02:54:56 INFO] [ControlCore\|P] Console restored snapshot night: 0 change(s), 0 failed[m | |
| /cc-snapshot-restore-safe | /cc-snapshot-restore-safe <name> | Save the current state as before-<name>, then restore the snapshot | none | `cc-snapshot-restore-safe night` answered: [m[2026/12/28 02:54:55 INFO] [ControlCore\|P] Console saved snapshot before-night-2 (config, worlds, settings, keys, permissions | |
| /cc-snapshot-save | /cc-snapshot-save <name> [--parts=..] | Save a snapshot of the server's settings (replaces one with the same name) | none | `cc-snapshot-save night` answered: [m[2026/12/28 02:54:43 INFO] [ControlCore\|P] Console saved snapshot night (config, worlds, settings, keys, permissions, mods, a | |
| /cc-snapshots | /cc-snapshots | List the saved snapshots | none | `cc-snapshots` answered: Snapshots (1): | |
| /cc-snapshots-clear | /cc-snapshots-clear | Delete every snapshot that is not marked as a profile | none | not tested | |
| /cc-strike | /cc-strike <player> <reason> | Record a moderation warning for a player | none | not tested | |
| /cc-toast | /cc-toast <target> <style> <text> | Show a small timed message to a player, everyone or the admins | none | `cc-toast everyone info NightToast` answered: Toast sent to everyone (0 online).[m | |
| /cc-tp | /cc-tp <player> (in game only) | Teleport yourself to an online player | none | not tested | |
| /cc-tpa | /cc-tpa <player> | Ask to teleport to a player | none | not tested | |
| /cc-tpaccept | /cc-tpaccept [--player=..] | Accept a teleport request | none | not tested | |
| /cc-tpahere | /cc-tpahere <player> | Ask a player to teleport to you | none | not tested | |
| /cc-tpcancel | /cc-tpcancel | Take back your teleport request | none | not tested | |
| /cc-tpdeny | /cc-tpdeny [--player=..] | Say no to a teleport request | none | not tested | |
| /cc-unban | /cc-unban <player> | Lift a player's ban | none | `cc-unban Nobody` answered: [38;5;203mNobody is not banned.[0m[m | |
| /cc-unclaim | /cc-unclaim [--confirm=..] | Give up the chunk you stand in | none | not tested | |
| /cc-unfreeze | /cc-unfreeze <player> | Let a frozen player move again | none | `cc-unfreeze Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-unignore | /cc-unignore <player> | Get messages from a player again | none | not tested | |
| /cc-unmute | /cc-unmute <player> | Let a muted player chat again | none | `cc-unmute Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-untrack | /cc-untrack (in game only) | Stop tracking the goal shown on your screen | none | not tested | |
| /cc-upcoming | /cc-upcoming | List what is coming up, soonest first | none | `cc-upcoming` answered: Nothing is coming up.[m | |
| /cc-waiting | /cc-waiting (in game only) | List what waits for your answer | none | not tested | |
| /cc-waiting-answer | /cc-waiting-answer <item> <answer> (in game only) | Answer something that waits for you | none | not tested | |
| /cc-warn | /cc-warn <target> <seconds> <text> | Show a warning bar to a player, everyone or the admins until it runs out or is cleared | none | `cc-warn everyone 5 NightWarn` answered: Warning shown to everyone (0 online).[m | |
| /cc-warn-clear | /cc-warn-clear <target> | Take away the warning bar shown with /cc-warn | none | `cc-warn-clear everyone` answered: Warning cleared for everyone.[m | |
| /cc-whitelist | /cc-whitelist | List the whitelist (change it with /cc-whitelist-add, -remove and -require) | none | `cc-whitelist` answered: Nobody is on the whitelist.[m | |
| /cc-whitelist-add | /cc-whitelist-add <player> | Add a player to the whitelist | none | `cc-whitelist-add Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-whitelist-remove | /cc-whitelist-remove <player> | Remove a player from the whitelist | none | `cc-whitelist-remove Nobody` answered: [38;5;203mNo Hytale player is called Nobody.[0m[m | |
| /cc-whitelist-require | /cc-whitelist-require <state> | Turn requiring the whitelist to join on or off | none | `cc-whitelist-require off` answered: [38;5;203mThe whitelist is not required.[0m[m | |
| /open-admin-config | /open-admin-config (in game only) | Open the ControlCore admin configuration panel | none | not tested | |
| /prefs | /prefs (in game only) | Open your ControlCore preferences | none | not tested | |

## Settings (114)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| controlcore:accept-teleport-requests | Mod Settings or Player Prefs, or /cc-get controlcore:accept-teleport-requests and /cc-set | Whether other players can ask to teleport to you or ask you to come to them. When off, they are not told, and you see nothing. Default: true; scope PLAYER | none | not tested | |
| controlcore:all-keys-in-lists | Mod Settings or Player Prefs, or /cc-get controlcore:all-keys-in-lists and /cc-set | Adds numpad, F-keys and the rest. Keys the server can't hear yet are marked. Default: false; scope SERVER | none | not tested | |
| controlcore:automation-enabled | Mod Settings or Player Prefs, or /cc-get controlcore:automation-enabled and /cc-set | Turn off to stop every automation rule at once without deleting them. Default: true; scope SERVER | none | set to false and reset from the console | |
| controlcore:block-changes-per-owner | Mod Settings or Player Prefs, or /cc-get controlcore:block-changes-per-owner and /cc-set | The share of one player's machines and powers. The weather of each mod counts like one player. Default: 16; scope SERVER | none | not tested | |
| controlcore:block-changes-per-tick | Mod Settings or Player Prefs, or /cc-get controlcore:block-changes-per-tick and /cc-set | How often mods may ask to change a block in one tick. Machines wait when it is reached. A higher number can slow the server down. Default: 64; scope SERVER | none | not tested | |
| controlcore:chat-filter-anywhere | Mod Settings or Player Prefs, or /cc-get controlcore:chat-filter-anywhere and /cc-set | Comma-separated words and phrases blocked from chat, anywhere in the line — even inside another word. That can block innocent words that contain a blocked one. Default: []; scope SERVER | none | not tested | |
| controlcore:chat-filter-message | Mod Settings or Player Prefs, or /cc-get controlcore:chat-filter-message and /cc-set | Told to a player whose chat line or private message is blocked. Shown exactly as written, with no markup or placeholders interpreted. Empty means the translated sentence. Default: ; scope SERVER | none | not tested | |
| controlcore:chat-filter-words | Mod Settings or Player Prefs, or /cc-get controlcore:chat-filter-words and /cc-set | Comma-separated words and phrases blocked from chat. Whole words only. Default: []; scope SERVER | none | not tested | |
| controlcore:chat-spam-max-lines | Mod Settings or Player Prefs, or /cc-get controlcore:chat-spam-max-lines and /cc-set | More than this many lines from one player in the spam window are refused. Default: 5; scope SERVER | none | not tested | |
| controlcore:chat-spam-max-same | Mod Settings or Player Prefs, or /cc-get controlcore:chat-spam-max-same and /cc-set | The same text this many times in the repeat window is refused. Default: 3; scope SERVER | none | not tested | |
| controlcore:chat-spam-same-seconds | Mod Settings or Player Prefs, or /cc-get controlcore:chat-spam-same-seconds and /cc-set | The time window in which the same text is counted. Default: 30; scope SERVER | none | not tested | |
| controlcore:chat-spam-window-seconds | Mod Settings or Player Prefs, or /cc-get controlcore:chat-spam-window-seconds and /cc-set | The time window in which lines and repeats are counted. Default: 10; scope SERVER | none | not tested | |
| controlcore:chunk-sections-per-second | Mod Settings or Player Prefs, or /cc-get controlcore:chunk-sections-per-second and /cc-set | Most chunk sections sent to each player per second; 0 keeps Hytale's own limit. Lower smooths CPU and bandwidth when many players explore. Default: 0; scope SERVER | none | not tested | |
| controlcore:chunk-sections-per-tick | Mod Settings or Player Prefs, or /cc-get controlcore:chunk-sections-per-tick and /cc-set | Most chunk sections sent to each player per tick; 0 keeps Hytale's own limit. Default: 0; scope SERVER | none | not tested | |
| controlcore:claim-chunks | Mod Settings or Player Prefs, or /cc-get controlcore:claim-chunks and /cc-set | How many chunks (32 x 32 blocks) a player may claim in total. A lower number takes no land away. Default: 16; scope SERVER | none | not tested | |
| controlcore:claim-closed-worlds | Mod Settings or Player Prefs, or /cc-get controlcore:claim-closed-worlds and /cc-set | Names of worlds where players can't claim land. Claims that are already there stay. Default: []; scope SERVER | none | not tested | |
| controlcore:claim-count | Mod Settings or Player Prefs, or /cc-get controlcore:claim-count and /cc-set | How many separate claims a player may have. Default: 8; scope SERVER | none | not tested | |
| controlcore:claim-trusted | Mod Settings or Player Prefs, or /cc-get controlcore:claim-trusted and /cc-set | How many players one claim can trust. A lower number takes no trust away. Default: 50; scope SERVER | none | not tested | |
| controlcore:control-panel-enabled | Mod Settings or Player Prefs, or /cc-get controlcore:control-panel-enabled and /cc-set | Whether admins can open the control panel with /open-admin-config. Players can always open their preferences with /prefs. Default: true; scope SERVER | none | not tested | |
| controlcore:default-theme | Mod Settings or Player Prefs, or /cc-get controlcore:default-theme and /cc-set | The look of players who did not choose one. Default: slate; scope SERVER | none | not tested | |
| controlcore:empty-hand-keys | Mod Settings or Player Prefs, or /cc-get controlcore:empty-hand-keys and /cc-set | Right click, abilities 1 to 4 and dodge reach the server even when the hand or held item has no use for them, so they can be bound. They still do nothing unless bound. Turn off if another mod changes the empty hand. Default: true; scope SERVER | none | not tested | |
| controlcore:entity-warning | Mod Settings or Player Prefs, or /cc-get controlcore:entity-warning and /cc-set | Warn on the Health tab when a world has more entities than this. The default of 5,000 is a placeholder figure that has not been measured; replace it after a look in game. Default: 5000; scope SERVER | none | not tested | |
| controlcore:guide-off-mods | Mod Settings or Player Prefs, or /cc-get controlcore:guide-off-mods and /cc-set | Mod ids, separated by commas. The Guide does not list or find the chapters of the mods listed here. What players unlocked and bookmarked stays saved. Default: []; scope SERVER | none | not tested | |
| controlcore:health-history | Mod Settings or Player Prefs, or /cc-get controlcore:health-history and /cc-set | Whether ControlCore records lag-spike history for each world. When off, nothing is recorded and the Health tab says so. Default: true; scope SERVER | none | not tested | |
| controlcore:history-days | Mod Settings or Player Prefs, or /cc-get controlcore:history-days and /cc-set | How long the History tab and /cc-history keep changes. Older months are deleted. Default: 90; scope SERVER | none | not tested | |
| controlcore:hub-page.controlcore.reports.enabled | Mod Settings or Player Prefs, or /cc-get controlcore:hub-page.controlcore.reports.enabled and /cc-set | Off hides the page {page} from everyone. Default: true; scope SERVER | none | not tested | |
| controlcore:hub-page.controlcore.reports.order | Mod Settings or Player Prefs, or /cc-get controlcore:hub-page.controlcore.reports.order and /cc-set | Where the page {page} comes. Lower comes first. Default: 0; scope SERVER | none | not tested | |
| controlcore:hub-page.controlcore.reports.pinned | Mod Settings or Player Prefs, or /cc-get controlcore:hub-page.controlcore.reports.pinned and /cc-set | Gives the page {page} its own entry in the menu on the left. Default: false; scope SERVER | none | not tested | |
| controlcore:hud-context-rules | Mod Settings or Player Prefs, or /cc-get controlcore:hud-context-rules and /cc-set | One rule per line: part hide\|show when. E.g. compass hide world:lobby, chat hide combat, hotbar show mode:creative. Default: []; scope SERVER | none | not tested | |
| controlcore:hud-rule.abilities | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.abilities and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.ammo-indicator | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.ammo-indicator and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.block-variant-selector | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.block-variant-selector and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.boss-bar | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.boss-bar and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.builder-tools-legend | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.builder-tools-legend and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.chat | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.chat and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.compass | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.compass and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.event-title | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.event-title and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.health | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.health and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.hotbar | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.hotbar and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.input-bindings | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.input-bindings and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.kill-feed | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.kill-feed and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.mana | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.mana and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.notifications | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.notifications and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.objective-panel | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.objective-panel and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.oxygen | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.oxygen and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.portal-panel | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.portal-panel and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.reticle | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.reticle and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.sleep | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.sleep and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.speedometer | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.speedometer and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.stamina | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.stamina and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.status-icons | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.status-icons and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud-rule.utility-slot-selector | Mod Settings or Player Prefs, or /cc-get controlcore:hud-rule.utility-slot-selector and /cc-set | Who decides whether players see this part of the HUD. Default: Players choose; scope SERVER | none | not tested | |
| controlcore:hud.abilities | Mod Settings or Player Prefs, or /cc-get controlcore:hud.abilities and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.ammo-indicator | Mod Settings or Player Prefs, or /cc-get controlcore:hud.ammo-indicator and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.block-variant-selector | Mod Settings or Player Prefs, or /cc-get controlcore:hud.block-variant-selector and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.boss-bar | Mod Settings or Player Prefs, or /cc-get controlcore:hud.boss-bar and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.builder-tools-legend | Mod Settings or Player Prefs, or /cc-get controlcore:hud.builder-tools-legend and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.chat | Mod Settings or Player Prefs, or /cc-get controlcore:hud.chat and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.compass | Mod Settings or Player Prefs, or /cc-get controlcore:hud.compass and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.event-title | Mod Settings or Player Prefs, or /cc-get controlcore:hud.event-title and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.health | Mod Settings or Player Prefs, or /cc-get controlcore:hud.health and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.hotbar | Mod Settings or Player Prefs, or /cc-get controlcore:hud.hotbar and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.input-bindings | Mod Settings or Player Prefs, or /cc-get controlcore:hud.input-bindings and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.kill-feed | Mod Settings or Player Prefs, or /cc-get controlcore:hud.kill-feed and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.mana | Mod Settings or Player Prefs, or /cc-get controlcore:hud.mana and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.notifications | Mod Settings or Player Prefs, or /cc-get controlcore:hud.notifications and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.objective-panel | Mod Settings or Player Prefs, or /cc-get controlcore:hud.objective-panel and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.oxygen | Mod Settings or Player Prefs, or /cc-get controlcore:hud.oxygen and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.portal-panel | Mod Settings or Player Prefs, or /cc-get controlcore:hud.portal-panel and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.reticle | Mod Settings or Player Prefs, or /cc-get controlcore:hud.reticle and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.sleep | Mod Settings or Player Prefs, or /cc-get controlcore:hud.sleep and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.speedometer | Mod Settings or Player Prefs, or /cc-get controlcore:hud.speedometer and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.stamina | Mod Settings or Player Prefs, or /cc-get controlcore:hud.stamina and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.status-icons | Mod Settings or Player Prefs, or /cc-get controlcore:hud.status-icons and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.toasts | Mod Settings or Player Prefs, or /cc-get controlcore:hud.toasts and /cc-set | Small timed messages and warning bars from the server and its mods. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.tracked | Mod Settings or Player Prefs, or /cc-get controlcore:hud.tracked and /cc-set | The box with the one goal you chose to keep on your screen. Default: true; scope PLAYER | none | not tested | |
| controlcore:hud.utility-slot-selector | Mod Settings or Player Prefs, or /cc-get controlcore:hud.utility-slot-selector and /cc-set | Show this part of the HUD. The server can force it on or off. Default: true; scope PLAYER | none | not tested | |
| controlcore:ignore-hides-chat | Mod Settings or Player Prefs, or /cc-get controlcore:ignore-hides-chat and /cc-set | A player also stops seeing the public chat of players they ignore. Default: true; scope SERVER | none | not tested | |
| controlcore:key-detect-mode | Mod Settings or Player Prefs, or /cc-get controlcore:key-detect-mode and /cc-set | From the game: press the key while playing. Capture screen: any key, even ones the server can't hear yet. Default: game; scope SERVER | none | not tested | |
| controlcore:keys-keep-game-action | Mod Settings or Player Prefs, or /cc-get controlcore:keys-keep-game-action and /cc-set | When on, a bound key does both: F still opens doors and also runs its binds. Turn off to let binds replace the key's own action, unless the mod asks to keep it. Default: true; scope SERVER | none | not tested | |
| controlcore:lag-spike-tick-millis | Mod Settings or Player Prefs, or /cc-get controlcore:lag-spike-tick-millis and /cc-set | A world is in a lag spike while its slowest tick is above this many milliseconds. The default of 250 ms is a quarter second; change it after a look in game. Default: 250; scope SERVER | none | not tested | |
| controlcore:lag-spike-tps | Mod Settings or Player Prefs, or /cc-get controlcore:lag-spike-tps and /cc-set | A world is in a lag spike while its TPS is below this. The default of 15 is on a 30 TPS world; change it after a look in game. Default: 15; scope SERVER | none | not tested | |
| controlcore:machines-change-blocks | Mod Settings or Player Prefs, or /cc-get controlcore:machines-change-blocks and /cc-set | Machines of mods that ask ControlCore may break and place blocks. Claims still count. Default: true; scope SERVER | none | not tested | |
| controlcore:machines-of-absent-players | Mod Settings or Player Prefs, or /cc-get controlcore:machines-of-absent-players and /cc-set | Away means offline or in another world. With everywhere, claims still count, but another protection mod may not be able to stop these machines. Default: own-claims; scope SERVER | none | not tested | |
| controlcore:mods-hidden | Mod Settings or Player Prefs, or /cc-get controlcore:mods-hidden and /cc-set | Mods (Group:Name or name) that players do not see in the Mods tab. Admins see every mod. Default: []; scope SERVER | none | not tested | |
| controlcore:nature-changes-blocks | Mod Settings or Player Prefs, or /cc-get controlcore:nature-changes-blocks and /cc-set | Storms, meteors and the like, from mods that ask ControlCore. Default: true; scope SERVER | none | not tested | |
| controlcore:nature-in-claims | Mod Settings or Player Prefs, or /cc-get controlcore:nature-in-claims and /cc-set | Off: storms and meteors leave claimed land as it is. Default: false; scope SERVER | none | not tested | |
| controlcore:panel-start-tab | Mod Settings or Player Prefs, or /cc-get controlcore:panel-start-tab and /cc-set | The page the panel opens on. Default: Home; scope PLAYER | none | not tested | |
| controlcore:pause-empty-worlds | Mod Settings or Player Prefs, or /cc-get controlcore:pause-empty-worlds and /cc-set | Worlds nobody is in stop updating (saves CPU) and resume when a player arrives. Default: false; scope SERVER | none | not tested | |
| controlcore:player-checks-ignored-mods | Mod Settings or Player Prefs, or /cc-get controlcore:player-checks-ignored-mods and /cc-set | Mod ids, separated by commas. A mod can stop a player from using land through trust, running commands, travelling and sending messages. ControlCore ignores the checks of the mods listed here. Default: []; scope SERVER | none | not tested | |
| controlcore:player-claims | Mod Settings or Player Prefs, or /cc-get controlcore:player-claims and /cc-set | Players can claim land. Turn it off if you use another claims mod. While this is off, nobody has a claim of their own. Machines of players who are away then change no blocks, unless you set 'Machines of players who are away may change blocks' to everywhere. With everywhere, your other claims mod may not be able to stop them. Default: true; scope SERVER | none | not tested | |
| controlcore:player-heads | Mod Settings or Player Prefs, or /cc-get controlcore:player-heads and /cc-set | Player pictures: asks hyvatar.io for heads and full bodies, from several sides, for ControlCore and other mods. The website gets the name of every player shown; turn off to show only initials. Default: true; scope SERVER | none | not tested | |
| controlcore:player-jump | Mod Settings or Player Prefs, or /cc-get controlcore:player-jump and /cc-set | Jump strength of every player; a world can override it in Server Configs → Worlds. Default: 100; scope SERVER | none | not tested | |
| controlcore:player-speed | Mod Settings or Player Prefs, or /cc-get controlcore:player-speed and /cc-set | Movement speed of every player; a world can override it in Server Configs → Worlds. Default: 100; scope SERVER | none | not tested | |
| controlcore:private-messages | Mod Settings or Player Prefs, or /cc-get controlcore:private-messages and /cc-set | Players can send each other private messages. Default: true; scope SERVER | none | not tested | |
| controlcore:restart-backup-first | Mod Settings or Player Prefs, or /cc-get controlcore:restart-backup-first and /cc-set | Make a backup when the countdown ends, before the server stops. If it fails, the server still restarts. Default: false; scope SERVER | none | not tested | |
| controlcore:restart-countdown | Mod Settings or Player Prefs, or /cc-get controlcore:restart-countdown and /cc-set | Seconds between pressing Restart (or a scheduled restart) and the server stopping. Players are warned on the way. Default: 60; scope SERVER | none | not tested | |
| controlcore:restart-schedule | Mod Settings or Player Prefs, or /cc-get controlcore:restart-schedule and /cc-set | Daily times (HH:mm) or cron schedules, separated by ;, for example 04:00; 0 16 * * SAT. The countdown starts early so the server stops at that time. Default: ; scope SERVER | none | not tested | |
| controlcore:show-welcome-message | Mod Settings or Player Prefs, or /cc-get controlcore:show-welcome-message and /cc-set | Whether you get the server's welcome message when you join. Default: true; scope PLAYER | none | not tested | |
| controlcore:slowdown-above | Mod Settings or Player Prefs, or /cc-get controlcore:slowdown-above and /cc-set | Above this share for five minutes, one step is taken back. Default: 75; scope SERVER | none | not tested | |
| controlcore:slowdown-below | Mod Settings or Player Prefs, or /cc-get controlcore:slowdown-below and /cc-set | Below this share of the world's own target TPS for a minute, one step is taken. Default: 65; scope SERVER | none | not tested | |
| controlcore:slowdown-protection | Mod Settings or Player Prefs, or /cc-get controlcore:slowdown-protection and /cc-set | While the server lags, send less far (and, if asked, spawn no creatures), then put your own values back. Default: false; scope SERVER | none | not tested | |
| controlcore:slowdown-spawning | Mod Settings or Player Prefs, or /cc-get controlcore:slowdown-spawning and /cc-set | Also stops spawn markers: camps and bosses stop too while the server lags. Default: false; scope SERVER | none | not tested | |
| controlcore:slowdown-view-minimum | Mod Settings or Player Prefs, or /cc-get controlcore:slowdown-view-minimum and /cc-set | The view distance is never lowered under this many chunks. Default: 6; scope SERVER | none | not tested | |
| controlcore:stopped-player-commands | Mod Settings or Player Prefs, or /cc-get controlcore:stopped-player-commands and /cc-set | Command names, separated by commas, such as help. When a mod stops a player from running commands, only these commands and the ones that mod names as a way out still work. A name allows its subcommands too. Default: [help]; scope SERVER | none | not tested | |
| controlcore:teleport-closed-worlds | Mod Settings or Player Prefs, or /cc-get controlcore:teleport-closed-worlds and /cc-set | World names, separated by commas. Default: []; scope SERVER | none | not tested | |
| controlcore:teleport-requests | Mod Settings or Player Prefs, or /cc-get controlcore:teleport-requests and /cc-set | Players can ask to go to each other, inside one world. Default: true; scope SERVER | none | not tested | |
| controlcore:teleport-wait | Mod Settings or Player Prefs, or /cc-get controlcore:teleport-wait and /cc-set | Seconds between accepting a request and the move. Moving or fighting cancels it. Default: 3; scope SERVER | none | not tested | |
| controlcore:theme | Mod Settings or Player Prefs, or /cc-get controlcore:theme and /cc-set | The colours and frames of ControlCore's pages. Default: slate; scope PLAYER | none | not tested | |
| controlcore:toast-position | Mod Settings or Player Prefs, or /cc-get controlcore:toast-position and /cc-set | Where small timed messages appear, or Hytale's own notifications. Default: Top right; scope PLAYER | none | not tested | |
| controlcore:warning-position | Mod Settings or Player Prefs, or /cc-get controlcore:warning-position and /cc-set | Where warning bars such as "Restart in 10 minutes" appear. Default: Under the compass; scope PLAYER | none | not tested | |
| controlcore:warning-steps | Mod Settings or Player Prefs, or /cc-get controlcore:warning-steps and /cc-set | Separate rules with commas: 3 mute 10m, 5 kick, 7 ban 1d. Empty disables steps. If a line is invalid or a count repeats, no steps run. Default: [3 mute 10m, 5 kick, 7 ban 1d]; scope SERVER | none | not tested | |
| controlcore:welcome-message | Mod Settings or Player Prefs, or /cc-get controlcore:welcome-message and /cc-set | Sent to players when they join; {player} is replaced by their name. Empty sends nothing. Default: ; scope SERVER | none | not tested | |
| controlcore:welcome-message-color | Mod Settings or Player Prefs, or /cc-get controlcore:welcome-message-color and /cc-set | The colour of the welcome message. Default: #ffaa00; scope SERVER | none | not tested | |

## Key actions (2)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| controlcore:open-preferences | bind it on Keymaps, then press the key | Opens the control panel: every tab you may use, or your preferences and key bindings. | none | not tested | |
| controlcore:toggle-hud | bind it on Keymaps, then press the key | Hides the whole HUD (the game's and mods'), for example for screenshots; press again to show it. | none | not tested | |

## Panel and hub pages (16)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| Server Configs | /cc-hub, then Server Configs in the menu | the page opens and draws | none | not tested | |
| Mod Settings | /cc-hub, then Mod Settings in the menu | the page opens and draws | none | not tested | |
| Player Prefs | /cc-hub, then Player Prefs in the menu | the page opens and draws | none | not tested | |
| Keymaps | /cc-hub, then Keymaps in the menu | the page opens and draws | none | not tested | |
| Mods | /cc-hub, then Mods in the menu | the page opens and draws | none | not tested | |
| Permissions | /cc-hub, then Permissions in the menu | the page opens and draws | none | not tested | |
| History | /cc-hub, then History in the menu | the page opens and draws | none | not tested | |
| Health | /cc-hub, then Health in the menu | the page opens and draws | none | not tested | |
| Automation | /cc-hub, then Automation in the menu | the page opens and draws | none | not tested | |
| Home | /cc-hub, then Home in the menu | the page opens and draws | none | not tested | |
| Players | /cc-hub, then Players in the menu | the page opens and draws | none | not tested | |
| Mod Hub | /cc-hub, then Mod Hub in the menu | the page opens and draws | none | not tested | |
| Land | /cc-hub, then Land in the menu | the page opens and draws | none | not tested | |
| People | /cc-hub, then People in the menu | the page opens and draws | none | not tested | |
| World | /cc-hub, then World in the menu | the page opens and draws | none | not tested | |
| Guide | /cc-hub, then Guide in the menu | the page opens and draws | none | not tested | |

## Hub page buttons with a fixed label (buttons built from data are not listed) (5)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| Go on with what is left (accept) | LandPage: press the button | Go on with what is left | none | not tested | |
| Claim this chunk (claim-here) | LandPage: press the button | Claim this chunk | none | not tested | |
| Claim for the server (server-claim) | LandPage: press the button | Claim for the server | none | not tested | |
| Give up this chunk (unclaim-here) | LandPage: press the button | Give up this chunk | none | not tested | |
| Whose land is this? (whose-here) | LandPage: press the button | Whose land is this? | none | not tested | |

## Panel buttons (from the screen files) (167)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| #Up in AnnouncementRow.ui | Panel: press it | Up | none | not tested | |
| #Down in AnnouncementRow.ui | Panel: press it | Down | none | not tested | |
| #Toggle in AnnouncementRow.ui | Panel: press it | Turn off | none | not tested | |
| #Send in AnnouncementRow.ui | Panel: press it | Send now | none | not tested | |
| #Remove in AnnouncementRow.ui | Panel: press it | Remove | none | not tested | |
| #Restore in BackupRow.ui | Panel: press it | Restore on next start | none | not tested | |
| #Delete in BackupRow.ui | Panel: press it | Delete | none | not tested | |
| #RestartNow in ControlPanel.ui | Panel: press it | Restart | none | not tested | |
| #ServerModeConfig in ControlPanel.ui | Panel: press it | config.json | none | not tested | |
| #ServerModeWorlds in ControlPanel.ui | Panel: press it | Worlds | none | not tested | |
| #ServerModeBackups in ControlPanel.ui | Panel: press it | Backups | none | not tested | |
| #ServerSearchDefaults in ControlPanel.ui | Panel: press it | Restore defaults | none | not tested | |
| #BackupsSetDirectory in ControlPanel.ui | Panel: press it | Set directory | none | not tested | |
| #BackupsNow in ControlPanel.ui | Panel: press it | Back up now | none | not tested | |
| #BackupsCancelRestore in ControlPanel.ui | Panel: press it | Cancel restore | none | not tested | |
| #PlayerActionClose in ControlPanel.ui | Panel: press it | Close form | none | not tested | |
| #PlayerActionApply in ControlPanel.ui | Panel: press it | Apply | none | not tested | |
| #PlayerChat in ControlPanel.ui | Panel: press it | Recent chat | none | not tested | |
| #PlayerActionNew in ControlPanel.ui | Panel: press it | + Player action | none | not tested | |
| #WhitelistRequiredToggle in ControlPanel.ui | Panel: press it | Require whitelist | none | not tested | |
| #MaintenanceToggle in ControlPanel.ui | Panel: press it | Maintenance on | none | not tested | |
| #PlayerDetailsBack in ControlPanel.ui | Panel: press it | < Back | none | not tested | |
| #SettingsSearchDefaults in ControlPanel.ui | Panel: press it | Restore defaults | none | not tested | |
| #PlayerSearchDefaults in ControlPanel.ui | Panel: press it | Restore defaults | none | not tested | |
| #KeymapModeServer in ControlPanel.ui | Panel: press it | Server defaults | none | not tested | |
| #KeymapModeMine in ControlPanel.ui | Panel: press it | My keys | none | not tested | |
| #NewBindToggle in ControlPanel.ui | Panel: press it | + New bind | none | not tested | |
| #NewBindDetect in ControlPanel.ui | Panel: press it | Detect key | none | not tested | |
| #NewBindAdd in ControlPanel.ui | Panel: press it | Save bind | none | not tested | |
| #ServerKeymapSearchDefaults in ControlPanel.ui | Panel: press it | Restore defaults | none | not tested | |
| #KeymapSearchDefaults in ControlPanel.ui | Panel: press it | Restore defaults | none | not tested | |
| #ProbeToggle in ControlPanel.ui | Panel: press it | Input probe | none | not tested | |
| #KeyTest in ControlPanel.ui | Panel: press it | Open key test | none | not tested | |
| #ModsConfirmYes in ControlPanel.ui | Panel: press it | Turn all off | none | not tested | |
| #ModsConfirmNo in ControlPanel.ui | Panel: press it | Cancel | none | not tested | |
| #ModConfigBack in ControlPanel.ui | Panel: press it | < Back | none | not tested | |
| #ModDetailsBack in ControlPanel.ui | Panel: press it | < Back | none | not tested | |
| #PermissionSearchDefaults in ControlPanel.ui | Panel: press it | Restore defaults | none | not tested | |
| #HistoryModeChanges in ControlPanel.ui | Panel: press it | Changes | none | not tested | |
| #HistoryModeSnapshots in ControlPanel.ui | Panel: press it | Snapshots | none | not tested | |
| #HistoryModeProfiles in ControlPanel.ui | Panel: press it | Profiles | none | not tested | |
| #HistoryClear in ControlPanel.ui | Panel: press it | Clear | none | not tested | |
| #HistoryOlder in ControlPanel.ui | Panel: press it | Show older changes | none | not tested | |
| #SnapshotsDeleteAll in ControlPanel.ui | Panel: press it | Delete all snapshots | none | not tested | |
| #SnapshotSave in ControlPanel.ui | Panel: press it | Save snapshot | none | not tested | |
| #SnapshotRestore in ControlPanel.ui | Panel: press it | Restore | none | not tested | |
| #SnapshotRestoreSafe in ControlPanel.ui | Panel: press it | Save current state, then restore | none | not tested | |
| #SnapshotPreviewClose in ControlPanel.ui | Panel: press it | Cancel | none | not tested | |
| #ProfileSwitch in ControlPanel.ui | Panel: press it | Save current state, then switch | none | not tested | |
| #ProfilePreviewClose in ControlPanel.ui | Panel: press it | Cancel | none | not tested | |
| #HealthRefresh in ControlPanel.ui | Panel: press it | Refresh | none | not tested | |
| #HealthReport in ControlPanel.ui | Panel: press it | Write report | none | not tested | |
| #HealthRestart in ControlPanel.ui | Panel: press it | Restart | none | not tested | |
| #HealthMaintToggle in ControlPanel.ui | Panel: press it | Maintenance on | none | not tested | |
| #HubBack in ControlPanel.ui | Panel: press it | Back | none | not tested | |
| #AutomationModeRules in ControlPanel.ui | Panel: press it | Rules | none | not tested | |
| #AutomationModeAnnouncements in ControlPanel.ui | Panel: press it | Announcements | none | not tested | |
| #AnnounceSendNext in ControlPanel.ui | Panel: press it | Send next now | none | not tested | |
| #AnnounceToggle in ControlPanel.ui | Panel: press it | Turn announcements on | none | not tested | |
| #AnnounceSave in ControlPanel.ui | Panel: press it | Save settings | none | not tested | |
| #AnnounceAdd in ControlPanel.ui | Panel: press it | Add announcement | none | not tested | |
| #NoticeOpen in ControlPanel.ui | Panel: press it | Send message | none | not tested | |
| #RuleNew in ControlPanel.ui | Panel: press it | + New rule | none | not tested | |
| #NoticeClose in ControlPanel.ui | Panel: press it | Close form | none | not tested | |
| #NoticeSend in ControlPanel.ui | Panel: press it | Send | none | not tested | |
| #RuleActionAdd in ControlPanel.ui | Panel: press it | + Add action | none | not tested | |
| #RuleSave in ControlPanel.ui | Panel: press it | Save rule | none | not tested | |
| #RuleFormClose in ControlPanel.ui | Panel: press it | Close form | none | not tested | |
| #LegendAll in ControlPanel.ui | Panel: press it | label set in code | none | not tested | |
| #LegendChanged in ControlPanel.ui | Panel: press it | label set in code | none | not tested | |
| #LegendDefault in ControlPanel.ui | Panel: press it | label set in code | none | not tested | |
| #LegendUnsaved in ControlPanel.ui | Panel: press it | label set in code | none | not tested | |
| #LegendError in ControlPanel.ui | Panel: press it | label set in code | none | not tested | |
| #LegendRestart in ControlPanel.ui | Panel: press it | label set in code | none | not tested | |
| #LegendLocked in ControlPanel.ui | Panel: press it | label set in code | none | not tested | |
| #HelpButton in ControlPanel.ui | Panel: press it | ? | none | not tested | |
| #HubExtras in ControlPanel.ui | Panel: press it | From other mods | none | not tested | |
| #CloseButton in ControlPanel.ui | Panel: press it | Close | none | not tested | |
| #Delete in HealthRow.ui | Panel: press it | Delete | none | not tested | |
| #Rollback in HistoryRow.ui | Panel: press it | Roll back | none | not tested | |
| #Open in HomeOpen.ui | Panel: press it | Open | none | not tested | |
| #Act in HubButton.ui | Panel: press it | label set in code | none | not tested | |
| #Open in HubCard.ui | Panel: press it | Open | none | not tested | |
| #Act in HubCard.ui | Panel: press it | label set in code | none | not tested | |
| #Act in HubEmpty.ui | Panel: press it | label set in code | none | not tested | |
| #Save in HubField.ui | Panel: press it | Save | none | not tested | |
| #CaptureCancel in KeyCapture.ui | Panel: press it | Cancel | none | not tested | |
| #CloseButton in KeyProbe.ui | Panel: press it | label set in code | none | not tested | |
| #Open in MenuEntry.ui | Panel: press it | label set in code | none | not tested | |
| #Open in ModDepRow.ui | Panel: press it | Details | none | not tested | |
| #Settings in ModRow.ui | Panel: press it | Settings | none | not tested | |
| #Keys in ModRow.ui | Panel: press it | Keys | none | not tested | |
| #Info in ModRow.ui | Panel: press it | Details | none | not tested | |
| #Config in ModRow.ui | Panel: press it | Config files | none | not tested | |
| #Save in PermissionRow.ui | Panel: press it | Save | none | not tested | |
| #Reset in PermissionRow.ui | Panel: press it | Default | none | not tested | |
| #SaveRule in PlayerProfile.ui | Panel: press it | Save | none | not tested | |
| #OpenInventory in PlayerProfile.ui | Panel: press it | Open inventory | none | not tested | |
| #FromMods in PlayerProfile.ui | Panel: press it | From other mods | none | not tested | |
| #Details in PlayerRow.ui | Panel: press it | Details | none | not tested | |
| #GameMode in PlayerRow.ui | Panel: press it | Game mode | none | not tested | |
| #TeleportTo in PlayerRow.ui | Panel: press it | Teleport to | none | not tested | |
| #Bring in PlayerRow.ui | Panel: press it | Bring | none | not tested | |
| #Kick in PlayerRow.ui | Panel: press it | Kick | none | not tested | |
| #Ban in PlayerRow.ui | Panel: press it | Ban | none | not tested | |
| #Unban in PlayerRow.ui | Panel: press it | Unban | none | not tested | |
| #Switch in ProfileRow.ui | Panel: press it | Switch to... | none | not tested | |
| #Unmark in ProfileRow.ui | Panel: press it | Remove from profiles | none | not tested | |
| #Up in RuleActionRow.ui | Panel: press it | Up | none | not tested | |
| #Down in RuleActionRow.ui | Panel: press it | Down | none | not tested | |
| #Remove in RuleActionRow.ui | Panel: press it | - | none | not tested | |
| #Toggle in RuleRow.ui | Panel: press it | Turn off | none | not tested | |
| #Test in RuleRow.ui | Panel: press it | Test | none | not tested | |
| #Edit in RuleRow.ui | Panel: press it | Edit | none | not tested | |
| #Remove in RuleRow.ui | Panel: press it | Remove | none | not tested | |
| #Undo in SettingChoiceRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingChoiceRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingChoiceRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingChoiceRow.ui | Panel: press it | History | none | not tested | |
| #Save in SettingColorRow.ui | Panel: press it | Save | none | not tested | |
| #Undo in SettingColorRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingColorRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingColorRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingColorRow.ui | Panel: press it | History | none | not tested | |
| #Save in SettingDecimalRow.ui | Panel: press it | Save | none | not tested | |
| #Undo in SettingDecimalRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingDecimalRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingDecimalRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingDecimalRow.ui | Panel: press it | History | none | not tested | |
| #Favourite in SettingInfoRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingInfoRow.ui | Panel: press it | History | none | not tested | |
| #Save in SettingIntegerRow.ui | Panel: press it | Save | none | not tested | |
| #Undo in SettingIntegerRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingIntegerRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingIntegerRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingIntegerRow.ui | Panel: press it | History | none | not tested | |
| #Detect in SettingKeyRow.ui | Panel: press it | Detect key | none | not tested | |
| #Reset in SettingKeyRow.ui | Panel: press it | Default | none | not tested | |
| #Edit in SettingKeyRow.ui | Panel: press it | Edit | none | not tested | |
| #Remove in SettingKeyRow.ui | Panel: press it | Remove | none | not tested | |
| #Undo in SettingKeyRow.ui | Panel: press it | Undo | none | not tested | |
| #Favourite in SettingKeyRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingKeyRow.ui | Panel: press it | History | none | not tested | |
| #SaveKeys in SettingKeyRow.ui | Panel: press it | Save | none | not tested | |
| #Remove in SettingListItem.ui | Panel: press it | Remove | none | not tested | |
| #Add in SettingListRow.ui | Panel: press it | Add | none | not tested | |
| #Undo in SettingListRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingListRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingListRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingListRow.ui | Panel: press it | History | none | not tested | |
| #Save in SettingTextColorRow.ui | Panel: press it | Save | none | not tested | |
| #Undo in SettingTextColorRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingTextColorRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingTextColorRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingTextColorRow.ui | Panel: press it | History | none | not tested | |
| #Save in SettingTextRow.ui | Panel: press it | Save | none | not tested | |
| #Undo in SettingTextRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingTextRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingTextRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingTextRow.ui | Panel: press it | History | none | not tested | |
| #Undo in SettingToggleRow.ui | Panel: press it | Undo | none | not tested | |
| #Reset in SettingToggleRow.ui | Panel: press it | Default | none | not tested | |
| #Favourite in SettingToggleRow.ui | Panel: press it | Favourite | none | not tested | |
| #History in SettingToggleRow.ui | Panel: press it | History | none | not tested | |
| #Profile in SnapshotRow.ui | Panel: press it | Use as profile | none | not tested | |
| #Preview in SnapshotRow.ui | Panel: press it | Preview restore | none | not tested | |
| #Delete in SnapshotRow.ui | Panel: press it | Delete | none | not tested | |

## Automation triggers, conditions and actions (42)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| Trigger JOIN | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger FIRST_JOIN | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger LEAVE | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger WORLD_ENTER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger COMBAT_ENTER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger COMBAT_LEAVE | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger EVERY_MINUTES | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger DAILY_AT | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger CRON | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger TPS_BELOW | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger ONLINE_REACHES | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger SERVER_EMPTY | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger SETTING_CHANGED | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger MOD_TRIGGER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger PLAYER_DIES | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger PLAYER_CHATS | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger COMMAND_RUN | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger RESTART_STARTED | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| Trigger SERVER_STOPPING | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ConditionKind HAS_PERMISSION | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ConditionKind LACKS_PERMISSION | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ConditionKind IN_WORLD | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ConditionKind ONLINE_BETWEEN | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ConditionKind TIME_BETWEEN | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind MESSAGE_PLAYER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind MESSAGE_ALL | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind MESSAGE_ADMINS | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind TITLE_PLAYER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind TITLE_ALL | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind TOAST_PLAYER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind TOAST_ALL | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind WARNING_ALL | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind CLEAR_WARNING | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind COMMAND_SERVER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind COMMAND_PLAYER | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind PROFILE | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind SET_SETTING | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind MOD_ACTION | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind MAINTENANCE_ON | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind MAINTENANCE_OFF | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind BACKUP | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |
| ActionKind RESTART | Automation page, or /cc-rule-add | a rule using it fires or acts | none | not tested | |

## Blocks and items (ControlCore adds no blocks or items; these are its interaction files) (4)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| Item/Interactions/ControlCore_ChargeKey.json | press a bound ability key | used by key detection; nothing visible | none | not tested | |
| Item/Interactions/ControlCore_ReportKey.json | press a bound ability key | used by key detection; nothing visible | none | not tested | |
| Item/RootInteractions/ControlCore_ChargeKey.json | press a bound ability key | used by key detection; nothing visible | none | not tested | |
| Item/RootInteractions/ControlCore_ReportKey.json | press a bound ability key | used by key detection; nothing visible | none | not tested | |

## Public API methods (478)

| Name | How to try | Expected result | Automatic test | Test server | In game |
|---|---|---|---|---|---|
| ActionsApi.actions() | call it from a test mod | The actions mods registered. | none | not tested | |
| ActionsApi.fire(String, String, Optional, Map) | call it from a test mod | Runs every enabled rule whose trigger is this mod trigger. | none | not tested | |
| ActionsApi.keepPrivate(String, String) | call it from a test mod | Keeps a command and its subcommands out of command-run automation until the declaring mod stops. | none | not tested | |
| ActionsApi.register(AutomationAction) | call it from a test mod | Offers an action to automation rules. | none | not tested | |
| ActionsApi.registerTrigger(String, String, String) | call it from a test mod | Announces a trigger rules can choose ("Mod trigger" with the value {@code modId:key}). | none | not tested | |
| ActionsApi.triggers() | call it from a test mod | The triggers mods announced, as {@code modId:key} to display name. | none | not tested | |
| ActionsApi.unregister(String) | call it from a test mod | Removes an action you registered. | none | not tested | |
| AddonTable.all() | call it from a test mod | Every entry in use. | none | not tested | |
| AddonTable.find(String) | call it from a test mod | Finds the entry in use. | none | not tested | |
| AddonTable.put(String, String, int, Object) | call it from a test mod | Adds an entry. | none | not tested | |
| AnnouncementsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player. | none | not tested | |
| AnnouncementsApi.add(String) | call it from a test mod | Adds an announcement at the end of the list, turned on. | none | not tested | |
| AnnouncementsApi.list() | call it from a test mod | Lists the announcements in the order they are sent. | none | not tested | |
| AnnouncementsApi.move(String, int) | call it from a test mod | Moves an announcement up or down the list. | none | not tested | |
| AnnouncementsApi.remove(String) | call it from a test mod | Deletes an announcement. | none | not tested | |
| AnnouncementsApi.send(String) | call it from a test mod | Sends one announcement now, even if it or the rotation is off. | none | not tested | |
| AnnouncementsApi.sendNow() | call it from a test mod | Sends the next announcement now, as the rotation would, even if announcements are off. | none | not tested | |
| AnnouncementsApi.setEnabled(String, boolean) | call it from a test mod | Turns one announcement on or off; announcements that are off are skipped. | none | not tested | |
| AnnouncementsApi.setSettings(Settings) | call it from a test mod | Changes the settings of the whole list. | none | not tested | |
| AnnouncementsApi.settings() | call it from a test mod | Reads the settings of the whole list. | none | not tested | |
| AvatarApi.actingFor(PlayerId) (0.31 only) | call it from a test mod | Limits the handle to pictures sent to this player, unless the player is an admin. | none | not tested | |
| AvatarApi.show(PlayerId, AvatarRequest) (0.31 only) | call it from a test mod | Fetches a picture and sends it to one viewer's game. | none | not tested | |
| BackupsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player. | none | not tested | |
| BackupsApi.cancelRestore() | call it from a test mod | Cancels the planned restore. | none | not tested | |
| BackupsApi.configured() | call it from a test mod | Tells whether a backup directory is set, which backups need. | none | not tested | |
| BackupsApi.create() | call it from a test mod | Starts a backup. | none | not tested | |
| BackupsApi.delete(String) | call it from a test mod | Deletes a backup. | none | not tested | |
| BackupsApi.list() | call it from a test mod | Lists the backups, newest first. | none | not tested | |
| BackupsApi.pendingRestore() | call it from a test mod | Reads the planned restore. | none | not tested | |
| BackupsApi.restoreOnNextStart(String) | call it from a test mod | Plans a restore of a backup at the next server start. | none | not tested | |
| BackupsApi.setDirectory(String) | call it from a test mod | Sets config.json's {@code Backup.Directory}. | none | not tested | |
| BlockBreak.finish() | call it from a test mod | Removes the block and hands over the drops of {@link #preview()}. | none | not tested | |
| BlockBreak.preview() | call it from a test mod | What the block will give. | none | not tested | |
| BlockChangesApi.ask(BlockActor, BlockSpot, Kind) | call it from a test mod | Only asks. | none | not tested | |
| BlockChangesApi.current() | call it from a test mod | The change that is being asked about or made on this thread. | none | not tested | |
| BlockChangesApi.guard(String, BlockGuard) | call it from a test mod | Lets your mod refuse changes. | none | not tested | |
| BlockChangesApi.place(BlockActor, BlockSpot, String, int) | call it from a test mod | Places a block if that is allowed and there is room. | none | not tested | |
| BlockChangesApi.prepareBreak(BlockActor, BlockSpot) | call it from a test mod | Asks whether a block may be broken, and rolls its drops. | none | not tested | |
| BlockGuard.mayChange(BlockChange) | call it from a test mod | Answers for one change. | none | not tested | |
| ClaimFriends.trust(PlayerId, PlayerId) | call it from a test mod | What a player may do in the claims of an owner. | none | not tested | |
| ClaimsApi.acceptWhatIsLeft() | call it from a test mod | Goes on with what could still be read: the copy, or an empty list if there is no readable copy. | none | not tested | |
| ClaimsApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights. | none | not tested | |
| ClaimsApi.addChunk(String, ChunkSpot) | call it from a test mod | Adds a chunk to a claim. | none | not tested | |
| ClaimsApi.all() | call it from a test mod | Every claim this API may see. | none | not tested | |
| ClaimsApi.at(String, int, int) | call it from a test mod | Whose land a block is on. | none | not tested | |
| ClaimsApi.create(PlayerId, String, ChunkSpot) | call it from a test mod | Claims land for a player. | none | not tested | |
| ClaimsApi.createServer(String, ChunkSpot) | call it from a test mod | Claims land for the server, such as spawn. | none | not tested | |
| ClaimsApi.delete(String) | call it from a test mod | Deletes a claim. | none | not tested | |
| ClaimsApi.find(String) | call it from a test mod | One claim. | none | not tested | |
| ClaimsApi.limit(PlayerId) | call it from a test mod | How many chunks a player may have in all their claims. | none | not tested | |
| ClaimsApi.mayBuild(PlayerId, String, int, int) | call it from a test mod | Whether a player may build and break here by hand. | none | not tested | |
| ClaimsApi.mayBuildWithoutAdminMode(PlayerId, String, int, int) | call it from a test mod | {@link #mayBuild} for a machine that works in a player's name: the player's admin mode does not count, so it never widens what the machine reaches. | none | not tested | |
| ClaimsApi.mayUse(PlayerId, String, int, int) | call it from a test mod | Whether a player may use chests, doors and other blocks here. | none | not tested | |
| ClaimsApi.mayUseWithoutTrust(PlayerId, String, int, int) | call it from a test mod | What {@link #mayUse} would answer if {@link PlayerAct#CLAIM_TRUST} were stopped for this player, whether it is now or not: yes on land nobody claimed, in the player's own claim and in a claim open to use, and no where only the trust list or {@link ClaimFriends} would let them in. | none | not tested | |
| ClaimsApi.of(PlayerId) | call it from a test mod | The claims of one player that this API may see. | none | not tested | |
| ClaimsApi.problem() | call it from a test mod | Why claims cannot be changed right now. | none | not tested | |
| ClaimsApi.removeChunk(String, ChunkSpot) | call it from a test mod | Gives a chunk up. | none | not tested | |
| ClaimsApi.rename(String, String) | call it from a test mod | Gives a claim another name. | none | not tested | |
| ClaimsApi.resetLimit(PlayerId) | call it from a test mod | Gives a player the server's normal number again. | none | not tested | |
| ClaimsApi.setAdminMode(PlayerId, boolean) | call it from a test mod | Lets an admin build in everybody's claims, until it is turned off or they join again. | none | not tested | |
| ClaimsApi.setLimit(PlayerId, int) | call it from a test mod | Gives one player a number of their own. | none | not tested | |
| ClaimsApi.setOpenToUse(String, boolean) | call it from a test mod | Lets everybody use the blocks in a claim, or not. | none | not tested | |
| ClaimsApi.transfer(String, PlayerId) | call it from a test mod | Gives a claim to another player. | none | not tested | |
| ClaimsApi.trust(String, PlayerId, Trust) | call it from a test mod | Lets a player do more in a claim, or changes what they may do. | none | not tested | |
| ClaimsApi.untrust(String, PlayerId) | call it from a test mod | Makes a player a stranger in a claim again. | none | not tested | |
| ClashesApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: only admins see the list. | none | not tested | |
| ClashesApi.list() | call it from a test mod | Every entry that more than one mod added. | none | not tested | |
| ClashesApi.table(String, Text) | call it from a test mod | Opens a table, making it the first time. | none | not tested | |
| ControlCoreApi.actions() | call it from a test mod | Actions and triggers for automation rules. | none | not tested | |
| ControlCoreApi.announcements() | call it from a test mod | Rotating announcements. | none | not tested | |
| ControlCoreApi.apiVersion() | call it from a test mod | Returns the API version of the running ControlCore, which may be newer than the one you compiled against. | none | not tested | |
| ControlCoreApi.avatars() (0.31 only) | call it from a test mod | Pictures of players for a mod's own page or HUD. | none | not tested | |
| ControlCoreApi.backups() | call it from a test mod | Backups of the universe and restoring one at the next start. | none | not tested | |
| ControlCoreApi.blockChanges() | call it from a test mod | Block changes by machines, powers and weather, with the claims and other mods asked first. | none | not tested | |
| ControlCoreApi.claims() | call it from a test mod | Land claims: who may build and use blocks where. | none | not tested | |
| ControlCoreApi.clashes() | call it from a test mod | Tables several mods add to, with one rule for two mods adding the same id. | none | not tested | |
| ControlCoreApi.controlPanel() | call it from a test mod | The control panel: open it for a player with chosen sections. | none | not tested | |
| ControlCoreApi.defaults() | call it from a test mod | Restoring defaults for a whole section. | none | not tested | |
| ControlCoreApi.events() | call it from a test mod | ControlCore's events, for example {@link net.ofatech.controlcore.domain.event.SettingChanged}. | none | not tested | |
| ControlCoreApi.find() | call it from a test mod | Returns the running API if there is one; use it when ControlCore is an optional dependency. | none | not tested | |
| ControlCoreApi.frequencies() | call it from a test mod | Frequencies that machines of any mod can share. | none | not tested | |
| ControlCoreApi.get() | call it from a test mod | Returns the running API; use it when ControlCore is a required dependency. | none | not tested | |
| ControlCoreApi.guide() | call it from a test mod | The Guide: chapters that mods add and players read in the hub. | none | not tested | |
| ControlCoreApi.health() | call it from a test mod | The server's health and diagnostics reports. | none | not tested | |
| ControlCoreApi.history() | call it from a test mod | The change history: listing, rolling back and clearing changes. | none | not tested | |
| ControlCoreApi.hub() | call it from a test mod | The hub that every player can open: which page a player has open, and opening one for them. | none | not tested | |
| ControlCoreApi.huds() | call it from a test mod | Players' HUD: the game's HUD parts and mods' HUDs players turn on and off. | none | not tested | |
| ControlCoreApi.keymaps() | call it from a test mod | Key actions: commands and code players run with keys, rebindable per player. | none | not tested | |
| ControlCoreApi.links() | call it from a test mod | Optional extras between mods that switch themselves off when they fail, and the services mods offer each other. | none | not tested | |
| ControlCoreApi.messages() | call it from a test mod | Private messages and ignore lists. | none | not tested | |
| ControlCoreApi.moderation() | call it from a test mod | Staff notes about players and erasing a player's moderation data. | none | not tested | |
| ControlCoreApi.mods() | call it from a test mod | The server's mods: details, dependencies and turning them on or off. | none | not tested | |
| ControlCoreApi.notifications() | call it from a test mod | Chat messages and on-screen titles. | none | not tested | |
| ControlCoreApi.permissions() | call it from a test mod | Admins' rules for who may see and change settings. | none | not tested | |
| ControlCoreApi.playerActs() | call it from a test mod | "May this player act?": mods stop a player from using land through trust, running commands, travelling and sending messages. | none | not tested | |
| ControlCoreApi.playerData() | call it from a test mod | A small text store per player for other mods. | none | not tested | |
| ControlCoreApi.playerMovement() | call it from a test mod | Speed and jump of players: the admin's value and the factors mods put on top of it. | none | not tested | |
| ControlCoreApi.players() | call it from a test mod | Player management: moderation, whitelist, operators and groups. | none | not tested | |
| ControlCoreApi.profiles() | call it from a test mod | Profiles: snapshots to switch between, and the built-in presets. | none | not tested | |
| ControlCoreApi.rules() | call it from a test mod | Automation rules. | none | not tested | |
| ControlCoreApi.saves() | call it from a test mod | Saves with a version number that are upgraded safely. | none | not tested | |
| ControlCoreApi.scheduler() | call it from a test mod | Running code later, repeatedly or daily. | none | not tested | |
| ControlCoreApi.server() | call it from a test mod | The server as a whole: maintenance mode and restarts. | none | not tested | |
| ControlCoreApi.sessions() | call it from a test mod | Players' first join, last seen and playtime. | none | not tested | |
| ControlCoreApi.settings() | call it from a test mod | The shared settings registry. | none | not tested | |
| ControlCoreApi.settingsCheck() | call it from a test mod | Looks for unknown keys and wrong values in the settings files. | none | not tested | |
| ControlCoreApi.slowdown() | call it from a test mod | Slowdown protection. | none | not tested | |
| ControlCoreApi.snapshots() | call it from a test mod | Snapshots of the server's settings. | none | not tested | |
| ControlCoreApi.teleportRequests() | call it from a test mod | Teleport requests between players. | none | not tested | |
| ControlCoreApi.themes() | call it from a test mod | The looks of ControlCore's pages: adding one, and which one each player has. | none | not tested | |
| ControlCoreApi.world() | call it from a test mod | Hytale's own warps, spawn, time and weather. | none | not tested | |
| ControlCoreEvents.publish(DomainEvent) | call it from a test mod | Sends an event of your own mod to everyone who listens to its type, on the calling thread. | none | not tested | |
| ControlCoreEvents.subscribe(Class, Consumer) | call it from a test mod | Listens to {@code type} and its subtypes until the returned subscription is closed. | none | not tested | |
| ControlPanelApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: a player may open the panel for themself only, and only admins may open it for another player. | none | not tested | |
| ControlPanelApi.isAvailable() | call it from a test mod | Tells whether the admin panel can be opened. | none | not tested | |
| ControlPanelApi.open(PlayerId, ControlPanelRequest) | call it from a test mod | Opens the panel for an online player, showing only the sections in {@code request}. | none | not tested | |
| ControlPanelApi.openForMod(PlayerId, String) | call it from a test mod | Opens the panel for an online player on a mod's settings, like {@code /cc-config <mod>}. | none | not tested | |
| DefaultsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player: only the settings they may change are reset, {@link Section#SERVER_KEYS} and {@link Section#PERMISSIONS} are for admins, and {@link Section#PREFERENCES} and {@link Section#MY_KEYS} reset that player's own values. | none | not tested | |
| DefaultsApi.count(Section, Optional, String) | call it from a test mod | Counts the values that {@link #restore(Section, Optional, String)} would reset. | none | not tested | |
| DefaultsApi.restore(Section, Optional, String) | call it from a test mod | Resets every value of a section that is not at its default and that this API may change. | none | not tested | |
| FrequenciesApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights. | none | not tested | |
| FrequenciesApi.all() | call it from a test mod | Every frequency this API may see. | none | not tested | |
| FrequenciesApi.create(PlayerId, String, boolean) | call it from a test mod | Makes a frequency. | none | not tested | |
| FrequenciesApi.delete(String) | call it from a test mod | Deletes a frequency. | none | not tested | |
| FrequenciesApi.find(String) | call it from a test mod | One frequency. | none | not tested | |
| FrequenciesApi.mayUse(PlayerId, String) | call it from a test mod | Whether a player may use a frequency now. | none | not tested | |
| FrequenciesApi.rename(String, String) | call it from a test mod | Renames a frequency. | none | not tested | |
| FrequenciesApi.setPublic(String, boolean) | call it from a test mod | Makes a frequency public or private. | none | not tested | |
| FrequenciesApi.visibleTo(PlayerId) | call it from a test mod | The frequencies a player can use: public ones and their own, or all of them for an admin. | none | not tested | |
| GuideApi.actingFor(PlayerId) | call it from a test mod | Limits every call to what this player may do. | none | not tested | |
| GuideApi.bookmark(PlayerId, String) | call it from a test mod | Adds a bookmark. | none | not tested | |
| GuideApi.bookmarks(PlayerId) | call it from a test mod | A player's bookmarks, oldest first, for the entries that are registered now. | none | not tested | |
| GuideApi.chapters() | call it from a test mod | The chapters, in order, without those of a mod an admin switched off. | none | not tested | |
| GuideApi.entry(String) | call it from a test mod | One entry. | none | not tested | |
| GuideApi.lastRead(PlayerId) | call it from a test mod | The entry a player opened last, if it is registered now. | none | not tested | |
| GuideApi.lock(PlayerId, String) | call it from a test mod | Takes a key away from a player. | none | not tested | |
| GuideApi.open(PlayerId, String) | call it from a test mod | Opens the Guide on one entry for a player who is online: the entry is stored as the one read last, then the Guide tab opens on it. | none | not tested | |
| GuideApi.register(String, GuideChapter) | call it from a test mod | Adds a chapter, or replaces the chapter with the same id. | none | not tested | |
| GuideApi.search(PlayerId, String) | call it from a test mod | Searches what a player can read now: the titles of entries and the text of parts they have unlocked, never a locked title, a locked part or a hint. | none | not tested | |
| GuideApi.unbookmark(PlayerId, String) | call it from a test mod | Removes a bookmark. | none | not tested | |
| GuideApi.unlock(PlayerId, String) | call it from a test mod | Gives a player a key. | none | not tested | |
| GuideApi.unlocked(PlayerId) | call it from a test mod | Every key a player has saved, also those of a mod that has no chapter now. | none | not tested | |
| GuideApi.unregister(String, String) | call it from a test mod | Takes a chapter away. | none | not tested | |
| HealthApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player. | none | not tested | |
| HealthApi.lagSpikes() | call it from a test mod | Returns the recorded lag spikes, newest first. | none | not tested | |
| HealthApi.sections() | call it from a test mod | Reads the server's health now, as the Health tab shows it. | none | not tested | |
| HealthApi.writeReport() | call it from a test mod | Writes a diagnostics report to a text file, with passwords, tokens and IP addresses removed. | none | not tested | |
| HistoryApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player, with the rights they have in the History tab: seeing it needs {@code ofatech.controlcore.history} (or admin), rolling back needs {@code ofatech.controlcore.history.rollback} (or admin) and, for settings, the right to change that setting, some changes (keys, permissions, bans) only admins may roll back, and only admins may clear the history. | none | not tested | |
| HistoryApi.clearAll() | call it from a test mod | Deletes every recorded change. | none | not tested | |
| HistoryApi.clearOlderThan(int) | call it from a test mod | Deletes changes older than some days. | none | not tested | |
| HistoryApi.list(Optional, String, int) | call it from a test mod | Lists recorded changes, newest first. | none | not tested | |
| HistoryApi.onRollback(String, UndoHandler) | call it from a test mod | Sets who undoes a mod's entries. | none | not tested | |
| HistoryApi.record(String, Optional, String, Text, String, String, boolean) | call it from a test mod | Writes down something another mod did, such as "started an eclipse". | none | not tested | |
| HistoryApi.record(String, Optional, String, Text, String, String, boolean, String) | call it from a test mod | Writes down something another mod did, such as "started an eclipse". | none | not tested | |
| HistoryApi.rollback(long) | call it from a test mod | Rolls a change back: sets the old value again, recorded as a new change. | none | not tested | |
| HistoryApi.rollbackLater(long) | call it from a test mod | Rolls a change back like {@link #rollback}, but never holds the calling thread: undoing a spawn or weather change needs the world's own thread, so the answer comes when that world has done it. | none | not tested | |
| HubApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #open}, {@link #refresh}, {@link #close} and {@link #openPage} work for the acting player themself, and for another player only for admins. | none | not tested | |
| HubApi.close(PlayerId) | call it from a test mod | Closes the hub for a player. | none | not tested | |
| HubApi.extensions() | call it from a test mod | What mods change on pages that are not their own. | none | not tested | |
| HubApi.favourites() | call it from a test mod | The settings that each player keeps on Home. | none | not tested | |
| HubApi.home() | call it from a test mod | The cards on Home. | none | not tested | |
| HubApi.later(HubClick, CompletionStage) | call it from a test mod | Answers a click later, for work that cannot finish inside the click handler. | none | not tested | |
| HubApi.open(PlayerId, String) | call it from a test mod | Opens a page for a player, with that player's own rights. | none | not tested | |
| HubApi.openPage(PlayerId) | call it from a test mod | The page a player has open. | none | not tested | |
| HubApi.pages() | call it from a test mod | The pages that mods add. | none | not tested | |
| HubApi.profile() | call it from a test mod | What mods show about a player on the Details page. | none | not tested | |
| HubApi.refresh(PlayerId) | call it from a test mod | Draws the open page again with the latest values. | none | not tested | |
| HubApi.shortcuts() | call it from a test mod | The command buttons that admins have on Home. | none | not tested | |
| HubApi.tracking() | call it from a test mod | The one goal each player keeps on their screen. | none | not tested | |
| HubApi.upcoming() | call it from a test mod | What is about to happen, shown on every player's Home. | none | not tested | |
| HubApi.waiting() | call it from a test mod | What waits for a player's answer. | none | not tested | |
| HubExtensionsApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #register}, {@link #unregister} and {@link #setEnabled} are for admins. | none | not tested | |
| HubExtensionsApi.all() | call it from a test mod | Every extension, the ones that admins turned off included. | none | not tested | |
| HubExtensionsApi.isEnabled(String) | call it from a test mod | Whether an extension is used. | none | not tested | |
| HubExtensionsApi.of(String) | call it from a test mod | The extensions of one page, the ones that admins turned off included. | none | not tested | |
| HubExtensionsApi.register(String, int, HubExtension) | call it from a test mod | Adds an extension. | none | not tested | |
| HubExtensionsApi.setEnabled(String, boolean) | call it from a test mod | Turns an extension on or off for everyone. | none | not tested | |
| HubExtensionsApi.unregister(String, String) | call it from a test mod | Takes a mod's extension out again. | none | not tested | |
| HubFavouritesApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: every method is for the acting player themself, nobody else's. | none | not tested | |
| HubFavouritesApi.add(PlayerId, String) | call it from a test mod | Adds a setting at the end. | none | not tested | |
| HubFavouritesApi.move(PlayerId, String, int) | call it from a test mod | Moves a favourite to another place. | none | not tested | |
| HubFavouritesApi.of(PlayerId) | call it from a test mod | A player's favourites, in the player's order. | none | not tested | |
| HubFavouritesApi.remove(PlayerId, String) | call it from a test mod | Removes a setting, also one that is left out of {@link #of}. | none | not tested | |
| HubHomeApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #register} and {@link #unregister} are for admins; {@link #visibleTo} is for the acting player themself, or for admins. | none | not tested | |
| HubHomeApi.register(String, int, HomeCard) | call it from a test mod | Adds a card. | none | not tested | |
| HubHomeApi.unregister(String, String) | call it from a test mod | Takes a mod's card out again. | none | not tested | |
| HubHomeApi.visibleTo(PlayerId) | call it from a test mod | The cards a player may see now. | none | not tested | |
| HubPagesApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #register}, {@link #unregister}, {@link #setEnabled}, {@link #setPinned} and {@link #setOrder} are for admins; {@link #visibleTo} and {@link #content} are for the acting player themself, or for admins. | none | not tested | |
| HubPagesApi.all() | call it from a test mod | Every page in use, the ones that admins hid included. | none | not tested | |
| HubPagesApi.content(PlayerId, String) | call it from a test mod | What is on a page for a player now. | none | not tested | |
| HubPagesApi.isEnabled(String) | call it from a test mod | Whether a page is shown to the players it is for. | none | not tested | |
| HubPagesApi.isPinned(String) | call it from a test mod | Whether a page has its own entry in the menu. | none | not tested | |
| HubPagesApi.register(String, int, HubPage) | call it from a test mod | Adds a page. | none | not tested | |
| HubPagesApi.setEnabled(String, boolean) | call it from a test mod | Shows or hides a page for everyone. | none | not tested | |
| HubPagesApi.setOrder(String, int) | call it from a test mod | Moves a page. | none | not tested | |
| HubPagesApi.setPinned(String, boolean) | call it from a test mod | Gives a page its own entry in the menu, or takes it away. | none | not tested | |
| HubPagesApi.unregister(String, String) | call it from a test mod | Takes a mod's page out again. | none | not tested | |
| HubPagesApi.visibleTo(PlayerId) | call it from a test mod | The pages a player may see now. | none | not tested | |
| HubProfileApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #register} and {@link #unregister} are for admins, and {@link #content} only when the viewer is the acting player themself (who must also be one who may open Details). | none | not tested | |
| HubProfileApi.content(PlayerId, PlayerId) | call it from a test mod | What all mods show one player about another, in order. | none | not tested | |
| HubProfileApi.register(String, int, ProfileFacts) | call it from a test mod | Adds facts and buttons. | none | not tested | |
| HubProfileApi.unregister(String, String) | call it from a test mod | Takes a mod's facts out again. | none | not tested | |
| HubShortcutsApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: only admins see, change or run anything. | none | not tested | |
| HubShortcutsApi.add(Shortcut) | call it from a test mod | Adds a shortcut after the others. | none | not tested | |
| HubShortcutsApi.edit(String, Shortcut) | call it from a test mod | Changes a shortcut in its place. | none | not tested | |
| HubShortcutsApi.list() | call it from a test mod | All shortcuts. | none | not tested | |
| HubShortcutsApi.remove(String) | call it from a test mod | Removes a shortcut. | none | not tested | |
| HubShortcutsApi.run(PlayerId, String) | call it from a test mod | Runs a shortcut's command as a player, with that player's own rights and never as the server. | none | not tested | |
| HubTrackingApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #of} and {@link #end} are for the acting player themself (like {@code /cc-untrack}); {@link #track} and {@link #update} are for admins. | none | not tested | |
| HubTrackingApi.end(PlayerId, String) | call it from a test mod | Takes the box away. | none | not tested | |
| HubTrackingApi.of(PlayerId) | call it from a test mod | What a player tracks. | none | not tested | |
| HubTrackingApi.track(PlayerId, Tracked) | call it from a test mod | Shows a box in place of whatever the player tracks. | none | not tested | |
| HubTrackingApi.update(PlayerId, String, Tracked) | call it from a test mod | Changes the box. | none | not tested | |
| HubUpcomingApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #of} is for the acting player themself; {@link #post} and {@link #withdraw} are for admins. | none | not tested | |
| HubUpcomingApi.of(PlayerId) | call it from a test mod | What a player sees: the entries for everyone, ControlCore's own and the player's, whose time has not passed. | none | not tested | |
| HubUpcomingApi.post(PlayerId, Upcoming) | call it from a test mod | Shows an entry to every player, or replaces the one with the same id. | none | not tested | |
| HubUpcomingApi.post(Upcoming) | call it from a test mod | Shows an entry to every player, or replaces the one with the same id. | none | not tested | |
| HubUpcomingApi.withdraw(PlayerId, String) | call it from a test mod | Takes back an entry for everyone. | none | not tested | |
| HubUpcomingApi.withdraw(String) | call it from a test mod | Takes back an entry for everyone. | none | not tested | |
| HubWaitingApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #of} and {@link #answer} are for the acting player themself; {@link #post}, {@link #update} and {@link #withdraw} are for admins. | none | not tested | |
| HubWaitingApi.answer(PlayerId, String, String) | call it from a test mod | Answers an item for a player, as if that player chose it. | none | not tested | |
| HubWaitingApi.of(PlayerId) | call it from a test mod | What waits for a player. | none | not tested | |
| HubWaitingApi.post(PlayerId, WaitingItem) | call it from a test mod | Adds an item, or replaces the player's item with the same id. | none | not tested | |
| HubWaitingApi.update(PlayerId, WaitingItem) | call it from a test mod | Changes an item that is still waiting. | none | not tested | |
| HubWaitingApi.withdraw(PlayerId, String) | call it from a test mod | Takes an item away without an answer. | none | not tested | |
| HudApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #setHidden} works for the acting player themself (like {@code /cc-hud}) and, for another player, only for admins; {@link #register} is for admins. | none | not tested | |
| HudApi.elements() | call it from a test mod | Lists the registered mod HUDs. | none | not tested | |
| HudApi.isHidden(PlayerId) | call it from a test mod | Tells whether a player has hidden the whole HUD. | none | not tested | |
| HudApi.isVisible(PlayerId, HudPart) | call it from a test mod | Tells whether a player sees a mod's HUD now. | none | not tested | |
| HudApi.isVisible(PlayerId, SettingId) | call it from a test mod | Tells whether a player sees a mod's HUD now. | none | not tested | |
| HudApi.register(HudElement) | call it from a test mod | Registers a mod's HUD; its preference appears under the mod's name. | none | not tested | |
| HudApi.setHidden(PlayerId, boolean) | call it from a test mod | Hides or shows {@code player}'s whole HUD until they toggle it again or leave. | none | not tested | |
| KeymapsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player, with the rights they have in the control panel: they may change only their own bindings, and only admins may change the server's bindings, custom binds and game action modes ({@code Keys.ServerOnlyAdmins}, or {@code Keys.Forbidden} for another player's bindings). | none | not tested | |
| KeymapsApi.actions() | call it from a test mod | Lists the registered key actions, including admin-created {@code custom:} ones. | none | not tested | |
| KeymapsApi.addCustom(String, String, String, boolean) | call it from a test mod | Creates a custom bind, or replaces the one with the same name, like {@code /cc-keybind-add}. | none | not tested | |
| KeymapsApi.bind(SettingId, PlayerId, String) | call it from a test mod | Sets a player's own bindings; {@code none} unbinds. | none | not tested | |
| KeymapsApi.bindServer(SettingId, String) | call it from a test mod | Sets the server-wide bindings, used by players who did not choose their own. | none | not tested | |
| KeymapsApi.customBinds() | call it from a test mod | Lists the custom binds admins created ({@code custom:} actions that run a command). | none | not tested | |
| KeymapsApi.find(SettingId) | call it from a test mod | Finds a registered key action. | none | not tested | |
| KeymapsApi.findCustom(String) | call it from a test mod | Finds a custom bind. | none | not tested | |
| KeymapsApi.gameActionMode(SettingId) | call it from a test mod | Returns whether pressing an action's keys still does what the keys do in the game. | none | not tested | |
| KeymapsApi.keysFor(SettingId, PlayerId) | call it from a test mod | Returns the bindings that run an action for a player. | none | not tested | |
| KeymapsApi.register(KeyAction) | call it from a test mod | Registers a key action. | none | not tested | |
| KeymapsApi.removeCustom(String) | call it from a test mod | Removes a custom bind. | none | not tested | |
| KeymapsApi.resetBind(SettingId, PlayerId) | call it from a test mod | Removes a player's own bindings so the server's apply again. | none | not tested | |
| KeymapsApi.resetServerBind(SettingId) | call it from a test mod | Removes the server-wide bindings so the mod's defaults apply again. | none | not tested | |
| KeymapsApi.serverKeys(SettingId) | call it from a test mod | Returns the server-wide bindings of an action. | none | not tested | |
| KeymapsApi.setGameActionMode(SettingId, GameActionMode) | call it from a test mod | Chooses whether pressing an action's keys still does what the keys do in the game. | none | not tested | |
| KeymapsApi.unregister(SettingId) | call it from a test mod | Removes a key action; players' saved bindings are kept for when it comes back. | none | not tested | |
| LinkContext.offer(Class, int, Object) | call it from a test mod | Offers a service to every mod while the link is on. | none | not tested | |
| LinkContext.onStop(Runnable) | call it from a test mod | Adds work for when the link stops, after its listeners and services are gone. | none | not tested | |
| LinkContext.run(Runnable) | call it from a test mod | Runs work now on this thread, counting a failure against the link instead of throwing it. | none | not tested | |
| LinkContext.subscribe(Class, Consumer) | call it from a test mod | Listens to an event while the link is on. | none | not tested | |
| LinksApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: only admins see the list. | none | not tested | |
| LinksApi.askAll(Class, Function) | call it from a test mod | Asks every provider of a service, in the same order. | none | not tested | |
| LinksApi.askFirst(Class, Function) | call it from a test mod | Asks the providers of a service one by one until one answers: the higher priority first, then the mod id that comes first in the alphabet. | none | not tested | |
| LinksApi.list() | call it from a test mod | Every link and how it is doing. | none | not tested | |
| LinksApi.register(Link) | call it from a test mod | Adds a link. | none | not tested | |
| MessagesApi.actingFor(PlayerId) | call it from a test mod | This API as that player: every call may only be about themselves. | none | not tested | |
| MessagesApi.ignore(PlayerId, PlayerId) | call it from a test mod | returns Result | none | not tested | |
| MessagesApi.ignored(PlayerId) | call it from a test mod | Empty when acting for somebody else. | none | not tested | |
| MessagesApi.send(PlayerId, PlayerId, String) | call it from a test mod | Sends a private message, obeying mute, ignore, length and rate. | none | not tested | |
| MessagesApi.unignore(PlayerId, PlayerId) | call it from a test mod | returns Result | none | not tested | |
| ModerationApi.actingFor(PlayerId) | call it from a test mod | The same calls as {@code staff}: refused when they may not. | none | not tested | |
| ModerationApi.close(String, boolean) | call it from a test mod | Close an open report. | none | not tested | |
| ModerationApi.deleteWarning(PlayerId, String) | call it from a test mod | Requires {@link #actingFor} and Warn. | none | not tested | |
| ModerationApi.forget(PlayerId) | call it from a test mod | Deletes everything moderation keeps about the player (admins only) and writes one History line with no content. | none | not tested | |
| ModerationApi.note(PlayerId, String) | call it from a test mod | Writes a note of 1 to 500 characters. | none | not tested | |
| ModerationApi.notes(PlayerId) | call it from a test mod | The notes about a player, oldest first. | none | not tested | |
| ModerationApi.report(PlayerId, PlayerId, String, String) | call it from a test mod | File a report about {@code reported}. | none | not tested | |
| ModerationApi.reports() | call it from a test mod | Staff with the {@code players.reports} right (or admins) see report details, open ones first, excluding reports about themselves. | none | not tested | |
| ModerationApi.warn(PlayerId, String) | call it from a test mod | Saves a warning, then tries any configured step. | none | not tested | |
| ModerationApi.warnings(PlayerId) | call it from a test mod | Requires {@link #actingFor}; players may see their own warnings, and Warn allows seeing other players'. | none | not tested | |
| ModsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player, with the rights they have in the Mods tab: players who are not admins do not see the mods in {@code controlcore:mods-hidden} and may not turn mods on or off ({@code Mods.Forbidden}). | none | not tested | |
| ModsApi.alsoChanged(String, boolean) | call it from a test mod | Lists the other mods that would change with a mod: turning a mod off also turns off the mods that need it, turning it on also turns on the mods it needs. | none | not tested | |
| ModsApi.configFiles(String) | call it from a test mod | Lists a mod's config files, as the Mods tab shows them. | none | not tested | |
| ModsApi.list() | call it from a test mod | Lists the server's mods and asset packs. | none | not tested | |
| ModsApi.pendingRestart() | call it from a test mod | Lists what needs a server restart to take effect: changed {@code config.json} keys and mods turned on or off. | none | not tested | |
| ModsApi.setEnabled(String, boolean) | call it from a test mod | Turns a mod on or off from the next start, together with the mods listed by {@link #alsoChanged(String, boolean)}. | none | not tested | |
| NotificationsApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: every method is for admins, like {@code /cc-toast} and {@code /cc-warn}. | none | not tested | |
| NotificationsApi.broadcast(String) | call it from a test mod | Sends a chat message to every online player. | none | not tested | |
| NotificationsApi.clearWarning(PlayerId, String) | call it from a test mod | Removes one player's warning. | none | not tested | |
| NotificationsApi.clearWarningAdmins(String) | call it from a test mod | Removes a warning from every online ControlCore admin. | none | not tested | |
| NotificationsApi.clearWarningAll(String) | call it from a test mod | Removes a warning shown with {@link #warningAll}, and the same warning shown to single players. | none | not tested | |
| NotificationsApi.message(PlayerId, String) | call it from a test mod | Sends a chat message to one player. | none | not tested | |
| NotificationsApi.message(PlayerId, String, String) | call it from a test mod | Sends a chat message to one player. | none | not tested | |
| NotificationsApi.title(PlayerId, String, String) | call it from a test mod | Shows a large title in the middle of one player's screen. | none | not tested | |
| NotificationsApi.titleAll(String, String) | call it from a test mod | Shows a large title in the middle of every online player's screen. | none | not tested | |
| NotificationsApi.toAdmins(String) | call it from a test mod | Sends a chat message to every online ControlCore admin. | none | not tested | |
| NotificationsApi.toast(PlayerId, String, String, ToastLevel, int) | call it from a test mod | Shows a small timed message (a toast) in a corner of one player's screen. | none | not tested | |
| NotificationsApi.toastAdmins(String, String, ToastLevel, int) | call it from a test mod | Shows a toast to every online ControlCore admin, the same as the {@code admins} target of {@code /cc-toast} and the panel's Send message. | none | not tested | |
| NotificationsApi.toastAll(String, String, ToastLevel, int) | call it from a test mod | Shows a toast to every online player. | none | not tested | |
| NotificationsApi.warning(PlayerId, String, String, ToastLevel, int) | call it from a test mod | Shows a warning bar to one player (under the compass by default) until it expires or is cleared. | none | not tested | |
| NotificationsApi.warningAdmins(String, String, ToastLevel, int) | call it from a test mod | Shows a warning bar to every online ControlCore admin. | none | not tested | |
| NotificationsApi.warningAll(String, String, ToastLevel, int) | call it from a test mod | Shows a warning bar to every player, including players who join while it is shown. | none | not tested | |
| PermissionsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player. | none | not tested | |
| PermissionsApi.check(SettingId) | call it from a test mod | Tells who may see and change one setting and which rule decides it, like {@code /cc-perm-check}. | none | not tested | |
| PermissionsApi.has(PlayerId, String) | call it from a test mod | Returns whether a player has a permission node, as the server's permission system answers it (operators have every node). | none | not tested | |
| PermissionsApi.reset(String) | call it from a test mod | Removes the admin rule of a target, so the mod's rule or the default applies again. | none | not tested | |
| PermissionsApi.rules() | call it from a test mod | Lists every target a rule can be set on, as the Permissions tab does: each mod, then its categories and settings, with the rule an admin set on each. | none | not tested | |
| PermissionsApi.set(String, String, String) | call it from a test mod | Sets who may see, change, or both, for a target, like {@code /cc-perm set}. | none | not tested | |
| PlayerActsApi.actingFor(PlayerId) | call it from a test mod | The same, limited to what {@code player} may do as themselves: {@link #may} answers only about them, and {@link #guard} is refused, as a guard is a mod's own rule. | none | not tested | |
| PlayerActsApi.guard(String, PlayerGuard, Set) | call it from a test mod | Registers a guard. | none | not tested | |
| PlayerActsApi.may(PlayerId, PlayerAct) | call it from a test mod | Whether ControlCore lets this player do this now, with every guard and the exemption of admins counted. | none | not tested | |
| PlayerDataApi.get(PlayerId, String, String) | call it from a test mod | Reads a value. | none | not tested | |
| PlayerDataApi.keys(PlayerId, String) | call it from a test mod | Lists the names of the values your mod stored for a player. | none | not tested | |
| PlayerDataApi.put(PlayerId, String, String, String) | call it from a test mod | Stores a value, replacing the one already there. | none | not tested | |
| PlayerDataApi.remove(PlayerId, String, String) | call it from a test mod | Removes a value; does nothing if there is none. | none | not tested | |
| PlayerDataApi.removeAll(PlayerId) | call it from a test mod | Erases what one mod stored here for a player, with that mod's save copies and damaged values, and saves at once. | none | not tested | |
| PlayerDataApi.removeAll(String, PlayerId) | call it from a test mod | Erases what one mod stored here for a player, with that mod's save copies and damaged values, and saves at once. | none | not tested | |
| PlayerGuard.mayAct(PlayerId, PlayerAct) | call it from a test mod | Whether {@code player} may do {@code act} now. | none | not tested | |
| PlayerGuard.reason(PlayerId, PlayerAct) | call it from a test mod | Why the player is stopped, as one short line the player sees. | none | not tested | |
| PlayerMovementApi.actingFor(PlayerId) | call it from a test mod | A view for one player: {@link #list} and {@link #effective} answer about that player, and about others only for an admin; {@link #set}, {@link #remove}, {@link #removeAll} and {@link #refresh} throw UnsupportedOperationException. | none | not tested | |
| PlayerMovementApi.effective(PlayerId, Stat) | call it from a test mod | What is in force for one stat of a player. | none | not tested | |
| PlayerMovementApi.list(PlayerId) | call it from a test mod | The factors in force for a player. | none | not tested | |
| PlayerMovementApi.refresh(PlayerId) | call it from a test mod | A mod that has just changed the game's own movement settings of a player (a reset to the defaults, a world rule's jump) calls this in the same world task, so ControlCore writes its value again. | none | not tested | |
| PlayerMovementApi.remove(String, String, PlayerId, Stat) | call it from a test mod | Removes one factor. | none | not tested | |
| PlayerMovementApi.removeAll(String, PlayerId) | call it from a test mod | Removes every factor of this mod for this player. | none | not tested | |
| PlayerMovementApi.set(String, String, PlayerId, Stat, double) | call it from a test mod | Adds or replaces the factor with this (modId, name, player, stat). | none | not tested | |
| PlayersApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player, with the rights they have on the Players page: each action needs its {@code ofatech.controlcore.players.*} node (or admin, see {@link #rights()}), groups and operators are for admins, only admins may act on admins, and nobody may act on themselves where the panel forbids it. | none | not tested | |
| PlayersApi.ban(String, String, String) | call it from a test mod | Bans a player; they don't need to be online. | none | not tested | |
| PlayersApi.bring(String) | call it from a test mod | Brings another online player to the acting player. | none | not tested | |
| PlayersApi.deathRule(String) | call it from a test mod | Reads a player's own death rule. | none | not tested | |
| PlayersApi.details(String) | call it from a test mod | Reads a player's details page: status, groups, sessions, location and, with the right, inventory. | none | not tested | |
| PlayersApi.freeze(String) | call it from a test mod | Freezes a player in place. | none | not tested | |
| PlayersApi.group(String, String, boolean) | call it from a test mod | Adds a player to a group or removes them from it. | none | not tested | |
| PlayersApi.groupPermission(String, String, boolean) | call it from a test mod | Gives a permission node to a group or takes it away. | none | not tested | |
| PlayersApi.groupPermissions(String) | call it from a test mod | Lists the permission nodes a group gives. | none | not tested | |
| PlayersApi.groups() | call it from a test mod | Lists the permission groups. | none | not tested | |
| PlayersApi.inventory(String) | call it from a test mod | Reads what an online player carries, as on their details page. | none | not tested | |
| PlayersApi.kick(String, String) | call it from a test mod | Kicks an online player. | none | not tested | |
| PlayersApi.list(Filter, String) | call it from a test mod | Lists the players the server knows: online, seen before, banned, whitelisted or in a group. | none | not tested | |
| PlayersApi.mute(String, String) | call it from a test mod | Mutes a player: their chat messages are not sent. | none | not tested | |
| PlayersApi.openInventory(String) | call it from a test mod | Opens another online player's hotbar, storage, backpack, armor and utility slots for the acting player, in the game's own window. | none | not tested | |
| PlayersApi.operator(String, boolean) | call it from a test mod | Makes a player an operator or removes them from the operators. | none | not tested | |
| PlayersApi.recentChat() | call it from a test mod | Reads the recent chat, as the Players page shows it. | none | not tested | |
| PlayersApi.requireWhitelist(boolean) | call it from a test mod | Turns requiring the whitelist on or off (the {@code config.json} key {@code RequireJoinPermission}). | none | not tested | |
| PlayersApi.rights() | call it from a test mod | Tells which actions this API may take. | none | not tested | |
| PlayersApi.setDeathRule(String, String, int, int) | call it from a test mod | Sets a player's own death rule; they don't need to be online. | none | not tested | |
| PlayersApi.setOnlyGroup(String, String) | call it from a test mod | Makes a group the only group of a player: adds it and removes every other one. | none | not tested | |
| PlayersApi.teleportTo(String) | call it from a test mod | Teleports the acting player to another online player. | none | not tested | |
| PlayersApi.toggleGameMode(String) | call it from a test mod | Switches an online player between Adventure and Creative. | none | not tested | |
| PlayersApi.unban(String) | call it from a test mod | Lifts a player's ban. | none | not tested | |
| PlayersApi.unfreeze(String) | call it from a test mod | Lets a frozen player move again. | none | not tested | |
| PlayersApi.unmute(String) | call it from a test mod | Unmutes a player. | none | not tested | |
| PlayersApi.whitelist(String, boolean) | call it from a test mod | Adds a player to the whitelist or removes them. | none | not tested | |
| PlayersApi.whitelistRequired() | call it from a test mod | Tells whether only whitelisted players may join. | none | not tested | |
| ProfilesApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player, with the rights they have in the Profiles tab: it needs {@code ofatech.controlcore.snapshots} (or admin), and only admins may unmark profiles or switch the parts only admins may restore. | none | not tested | |
| ProfilesApi.list() | call it from a test mod | Lists the profiles, the built-in presets first. | none | not tested | |
| ProfilesApi.mark(String) | call it from a test mod | Marks a snapshot as a profile. | none | not tested | |
| ProfilesApi.preview(String) | call it from a test mod | Compares a profile with the current settings without changing anything. | none | not tested | |
| ProfilesApi.status() | call it from a test mod | Describes the active profile and whether the settings still match it. | none | not tested | |
| ProfilesApi.switchTo(String) | call it from a test mod | Switches to a profile: saves a safety snapshot of what it changes, applies it and marks it active. | none | not tested | |
| ProfilesApi.unmark(String) | call it from a test mod | Turns a profile back into a plain snapshot. | none | not tested | |
| RulesApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player. | none | not tested | |
| RulesApi.actions() | call it from a test mod | Lists the action ids a form may use, for example {@code message-player} or {@code command-server}. | none | not tested | |
| RulesApi.conditions() | call it from a test mod | Lists the condition ids a form may use, for example {@code has-permission}; {@code none} means no condition. | none | not tested | |
| RulesApi.get(String) | call it from a test mod | Reads a rule as a form, ready to change and {@link #save(Optional, Form) save}. | none | not tested | |
| RulesApi.list() | call it from a test mod | Lists the rules. | none | not tested | |
| RulesApi.modActions() | call it from a test mod | Lists the actions mods added, for the action {@code mod-action}. | none | not tested | |
| RulesApi.modTriggers() | call it from a test mod | Lists the triggers mods added, for the trigger {@code mod-trigger}. | none | not tested | |
| RulesApi.remove(String) | call it from a test mod | Deletes a rule. | none | not tested | |
| RulesApi.save(Optional, Form) | call it from a test mod | Adds a rule, or changes one. | none | not tested | |
| RulesApi.test(String) | call it from a test mod | Runs a rule's actions once now, ignoring its trigger, conditions and cooldown. | none | not tested | |
| RulesApi.toggle(String) | call it from a test mod | Turns a rule on or off. | none | not tested | |
| RulesApi.triggers() | call it from a test mod | Lists the trigger ids a form may use, for example {@code join} or {@code daily-at}. | none | not tested | |
| Save.flush() | call it from a test mod | Puts what was written on disk now, so that a crash of the server does not lose it. | none | not tested | |
| Save.read() | call it from a test mod | Reads the save, upgrading it first if it is older. | none | not tested | |
| Save.state() | call it from a test mod | How the save was found. | none | not tested | |
| Save.write(String) | call it from a test mod | Writes the save in the current version. | none | not tested | |
| SavesApi.actingFor(PlayerId) | call it from a test mod | The same lists and deletion with one player's rights: only admins see or delete anything. | none | not tested | |
| SavesApi.copies() | call it from a test mod | The copies made before upgrades, of files opened since the server started and of all players. | none | not tested | |
| SavesApi.damagedSaves() | call it from a test mod | Every save found damaged since the server started, ControlCore's own files included. | none | not tested | |
| SavesApi.deleteCopy(String) | call it from a test mod | Deletes a copy for good, for all its players. | none | not tested | |
| SavesApi.file(String, Path, SaveFormat) | call it from a test mod | Opens a file. | none | not tested | |
| SavesApi.player(PlayerId, String, String, SaveFormat) | call it from a test mod | Opens a player's value, the one {@link PlayerDataApi} keeps under the same mod id and key. | none | not tested | |
| SavesApi.protectedSaves() | call it from a test mod | Every save opened since the server started that is protected, and ControlCore's own files that could not be opened. | none | not tested | |
| SchedulerApi.dailyAt(LocalTime, Runnable) | call it from a test mod | Runs work every day at a time of the server's clock. | none | not tested | |
| SchedulerApi.every(Duration, Runnable) | call it from a test mod | Runs work repeatedly; the first run is one period from now. | none | not tested | |
| SchedulerApi.later(Duration, Runnable) | call it from a test mod | Runs work once after a delay. | none | not tested | |
| ServerApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player. | none | not tested | |
| ServerApi.cancelRestart() | call it from a test mod | Cancels the restart countdown and tells everyone. | none | not tested | |
| ServerApi.maintenance() | call it from a test mod | Reads maintenance mode. | none | not tested | |
| ServerApi.restart(Duration, String) | call it from a test mod | Starts a restart countdown, as the Restart button and {@code /cc-restart} do. | none | not tested | |
| ServerApi.restartStatus() | call it from a test mod | Reads the restart countdown. | none | not tested | |
| ServerApi.setMaintenance(boolean, MaintenanceOptions) | call it from a test mod | Turns maintenance mode on or off. | none | not tested | |
| SessionsApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: the acting player sees their own session, world and combat state; another player's, and {@link #online()}, only with the rights that show the Players list. | none | not tested | |
| SessionsApi.find(PlayerId) | call it from a test mod | Returns a player's session data. | none | not tested | |
| SessionsApi.inCombat(PlayerId) | call it from a test mod | Whether a player is in combat: they hit, or were hit by, another creature or player within the world's combat delay (Hytale's {@code OutOfCombatDelaySeconds}). | none | not tested | |
| SessionsApi.online() | call it from a test mod | Returns the sessions of every online player. | none | not tested | |
| SessionsApi.world(PlayerId) | call it from a test mod | Returns the world a player is in, as last reported by the game. | none | not tested | |
| Setting.definition() | call it from a test mod | Returns the current definition of this setting; a re-registration with the same type is picked up. | none | not tested | |
| Setting.get() | call it from a test mod | Returns the server-wide value. | none | not tested | |
| Setting.get(PlayerId) | call it from a test mod | Returns the server-wide value. | none | not tested | |
| Setting.onChange(Consumer) | call it from a test mod | Listens to changes of this setting (by anyone: commands, the control panel or another mod) until the returned subscription is closed. | none | not tested | |
| Setting.reset() | call it from a test mod | Returns a server setting to its default. | none | not tested | |
| Setting.reset(PlayerId) | call it from a test mod | Returns a server setting to its default. | none | not tested | |
| Setting.set(Object) | call it from a test mod | Changes a server setting. | none | not tested | |
| Setting.set(PlayerId, Object) | call it from a test mod | Changes a server setting. | none | not tested | |
| SettingRule.check(String) | call it from a test mod | Decides whether a new value may be kept. | none | not tested | |
| SettingsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player. | none | not tested | |
| SettingsApi.categoryPermission(String) | call it from a test mod | Returns the rule a mod set for a category with {@link #setCategoryPermission(String, SettingPermission)}. | none | not tested | |
| SettingsApi.definition(SettingId) | call it from a test mod | Finds a registered setting's definition. | none | not tested | |
| SettingsApi.definitions() | call it from a test mod | Lists every registered setting, server settings and player preferences. | none | not tested | |
| SettingsApi.layers() | call it from a test mod | The layers of the player settings that opted in with {@link SettingDefinition#layered()}: the player's own value, then a value for the world the player is in, then a server default for everyone, then the definition's default. | none | not tested | |
| SettingsApi.modName(String) | call it from a test mod | Returns the name a mod's settings and keys are shown under. | none | not tested | |
| SettingsApi.register(SettingDefinition) | call it from a test mod | Registers a setting. | none | not tested | |
| SettingsApi.require(SettingId, SettingRule) | call it from a test mod | Puts a check on one of the calling mod's settings: before a new value is kept, {@code rule} is asked, and a failure refuses the change with its message. | none | not tested | |
| SettingsApi.serverConfigs() | call it from a test mod | Lists the server's {@code config.json} keys and every world's keys, as settings. | none | not tested | |
| SettingsApi.setCategoryPermission(String, SettingPermission) | call it from a test mod | Sets who may see and change every setting in a category that has no rule of its own (see {@link SettingDefinition#permission(String)}). | none | not tested | |
| SettingsApi.setModName(String, String) | call it from a test mod | Sets the name a mod's settings and keys are shown under ({@code <name>: <category>}). | none | not tested | |
| SettingsApi.setModName(String, Text) | call it from a test mod | Sets the name a mod's settings and keys are shown under ({@code <name>: <category>}). | none | not tested | |
| SettingsApi.worlds() | call it from a test mod | Lists the loaded worlds whose keys {@link #serverConfigs()} lists. | none | not tested | |
| SettingsCheckApi.actingFor(PlayerId) | call it from a test mod | The same calls, refused unless this player is an admin. | none | not tested | |
| SettingsCheckApi.check() | call it from a test mod | Reads the files away from the caller's thread; the future completes on another one. | none | not tested | |
| SettingsLayers.read(SettingId, Optional, Optional) | call it from a test mod | Reads the effective value of one setting and where it comes from. | none | not tested | |
| SettingsLayers.resetServerDefault(SettingId) | call it from a test mod | Removes the server default of one player setting. | none | not tested | |
| SettingsLayers.resetWorld(SettingId, String) | call it from a test mod | Removes the world layer of one setting for one world. | none | not tested | |
| SettingsLayers.writeServerDefault(SettingId, String) | call it from a test mod | Parses and stores the server default of one player setting: the value players get when they have neither their own value nor a value for their world. | none | not tested | |
| SettingsLayers.writeWorld(SettingId, String, String) | call it from a test mod | Parses and stores a value in the world layer of one setting, for every player in that world. | none | not tested | |
| SlowdownApi.actingFor(PlayerId) | call it from a test mod | The same calls, refused unless this player is an admin. | none | not tested | |
| SlowdownApi.pause(Duration) | call it from a test mod | Puts every lowered value back and lowers nothing for this long. | none | not tested | |
| SlowdownApi.restoreNow() | call it from a test mod | Puts every lowered value back now. | none | not tested | |
| SlowdownApi.status() | call it from a test mod | returns Result | none | not tested | |
| SnapshotsApi.actingFor(PlayerId) | call it from a test mod | Returns this API acting for a player, with the rights they have in the Snapshots tab: it needs {@code ofatech.controlcore.snapshots} (or admin), only admins may save or restore the {@link Part#adminOnly()} parts, and only admins may replace, delete or (un)mark snapshots that hold them or are profiles ({@code Snapshots.AdminParts}, {@code Snapshots.ProfileReplace}). | none | not tested | |
| SnapshotsApi.delete(String) | call it from a test mod | Deletes a snapshot. | none | not tested | |
| SnapshotsApi.deleteAll() | call it from a test mod | Deletes every snapshot this API may delete. | none | not tested | |
| SnapshotsApi.list() | call it from a test mod | Lists the saved snapshots, profiles included. | none | not tested | |
| SnapshotsApi.preview(String) | call it from a test mod | Compares a snapshot with the current settings without changing anything. | none | not tested | |
| SnapshotsApi.restore(String) | call it from a test mod | Restores a snapshot: sets every saved value this API may change. | none | not tested | |
| SnapshotsApi.restoreSafe(String) | call it from a test mod | Saves the current settings of the snapshot's parts as a safety snapshot first, then restores it. | none | not tested | |
| SnapshotsApi.save(String, Set, Optional) | call it from a test mod | Saves the current settings as a snapshot, replacing one with the same name. | none | not tested | |
| SpawnApi.actingFor(PlayerId) | call it from a test mod | The same, limited to what {@code player} may do as themselves. | none | not tested | |
| SpawnApi.available() | call it from a test mod | False when Hytale's Teleport plugin, which owns {@code /spawn}, is off; every call then answers so. | none | not tested | |
| SpawnApi.go(PlayerId, String) | call it from a test mod | Moves a player to the spawn of a world. | none | not tested | |
| SpawnApi.list() | call it from a test mod | The spawn of each loaded world. | none | not tested | |
| SpawnApi.reset(String) | call it from a test mod | Clears the world's own spawn so its default is used, and tells Hytale that the config changed, which Hytale's own {@code /spawn default} does not. | HytaleSpawnCommandNamesTest | not tested | |
| SpawnApi.set(PlayerId) | call it from a test mod | Makes the place where the player stands, with the player's facing, the spawn of the player's world. | none | not tested | |
| TeleportGuard.mayTravel(PlayerId, PlayerId, BlockSpot, BlockSpot) | call it from a test mod | Whether {@code traveller} may go from {@code from} to {@code to}, where {@code other} stands. | none | not tested | |
| TeleportGuard.reasonFor(PlayerId, BlockSpot) | call it from a test mod | Why {@code traveller} may not leave from {@code from}. | none | not tested | |
| TeleportRequestsApi.accept(PlayerId, PlayerId) | call it from a test mod | Success means the request is being checked. | none | not tested | |
| TeleportRequestsApi.actingFor(PlayerId) | call it from a test mod | The same, limited to what {@code player} may do as themselves. | none | not tested | |
| TeleportRequestsApi.ask(PlayerId, PlayerId, boolean) | call it from a test mod | A request the receiver ignores succeeds like any other and is never seen by them. | none | not tested | |
| TeleportRequestsApi.cancel(PlayerId) | call it from a test mod | Takes back the player's own request. | none | not tested | |
| TeleportRequestsApi.deny(PlayerId, PlayerId) | call it from a test mod | returns Result | none | not tested | |
| TeleportRequestsApi.guard(String, TeleportGuard) | call it from a test mod | returns Subscription | none | not tested | |
| TeleportRequestsApi.open(PlayerId) | call it from a test mod | What this player sent and what they can answer. | none | not tested | |
| ThemesApi.actingFor(PlayerId) | call it from a test mod | The same API with one player's rights: {@link #choose} only for the acting player themself; {@link #setServerDefault}, {@link #register} and {@link #unregister} for admins. | none | not tested | |
| ThemesApi.all() | call it from a test mod | Every look that can be chosen. | none | not tested | |
| ThemesApi.choose(PlayerId, String) | call it from a test mod | Chooses a look for a player. | none | not tested | |
| ThemesApi.of(PlayerId) | call it from a test mod | The look a player has now. | none | not tested | |
| ThemesApi.register(String, Theme) | call it from a test mod | Adds a look. | none | not tested | |
| ThemesApi.serverDefault() | call it from a test mod | The look of players who did not choose one. | none | not tested | |
| ThemesApi.setServerDefault(String) | call it from a test mod | Changes the look of players who did not choose one. | none | not tested | |
| ThemesApi.unregister(String) | call it from a test mod | Takes a mod's look off the list. | none | not tested | |
| TimeApi.actingFor(PlayerId) | call it from a test mod | The same, limited to what {@code player} may do as themselves. | none | not tested | |
| TimeApi.list() | call it from a test mod | The time of each loaded world. | none | not tested | |
| TimeApi.set(String, Period) | call it from a test mod | Sets the time of day. | none | not tested | |
| TimeApi.set(String, double) | call it from a test mod | Sets the time of day. | none | not tested | |
| TimeApi.setPaused(String, boolean) | call it from a test mod | Pauses or resumes the world's time. | none | not tested | |
| WarpsApi.actingFor(PlayerId) | call it from a test mod | The same, limited to what {@code player} may do as themselves. | none | not tested | |
| WarpsApi.available() | call it from a test mod | False when Hytale's Teleport plugin is off or has not loaded the warps; every call then answers so. | none | not tested | |
| WarpsApi.go(PlayerId, String) | call it from a test mod | Moves a player to a warp. | none | not tested | |
| WarpsApi.list() | call it from a test mod | The warps, by name. | none | not tested | |
| WarpsApi.remove(String) | call it from a test mod | @return the name of the warp, or why not | none | not tested | |
| WarpsApi.set(PlayerId, String, boolean) | call it from a test mod | Sets a warp where the player stands, with the player's facing. | none | not tested | |
| WeatherApi.actingFor(PlayerId) | call it from a test mod | The same, limited to what {@code player} may do as themselves. | none | not tested | |
| WeatherApi.available() | call it from a test mod | False when Hytale's Weather plugin, which owns {@code /weather}, is off; every call then answers so. | none | not tested | |
| WeatherApi.clear(String) | call it from a test mod | Lets the weather change by itself again and clears the saved weather, as {@code /weather reset} does. | none | not tested | |
| WeatherApi.list() | call it from a test mod | The weather of each loaded world. | none | not tested | |
| WeatherApi.set(String, String) | call it from a test mod | Forces a weather on a world and saves it in the world's config, as {@code /weather set} does. | none | not tested | |
| WeatherApi.types() | call it from a test mod | The weather types the server knows, by the id {@code /weather set} takes, sorted. | none | not tested | |
| WorldApi.actingFor(PlayerId) | call it from a test mod | The same, limited to what {@code player} may do as themselves. | none | not tested | |
| WorldApi.keepsTime(String, String) | call it from a test mod | Says that a mod keeps the time of a world, such as a mod that sets the time and the pause of a world itself on its own turn. | none | not tested | |
| WorldApi.spawn() | call it from a test mod | The spawn of Hytale's worlds ({@code /spawn}). | none | not tested | |
| WorldApi.time() | call it from a test mod | The game time of Hytale's worlds ({@code /time}). | none | not tested | |
| WorldApi.warps() | call it from a test mod | Hytale's warps ({@code /warp}). | none | not tested | |
| WorldApi.weather() | call it from a test mod | The forced weather of Hytale's worlds ({@code /weather}). | none | not tested | |
