# Changelog

## Unreleased: 0.31.0

API 2.27.0, additions only.

### Added

- Own menu colours: a player can pick a panel, accent and text colour for ControlCore's four looks, and mods read
  them with `themes().colors(player)`. Not seen in game.
- Mods can have item icons and textures painted in a colour the server owner picks from sixteen, under Mod Settings; a change applies after a restart (`recolour()`, API 2.27.0). Not seen in game.
- `/cc-snapshot-export` and `/cc-snapshot-import` (admins), and `snapshots().export`, `previewImport` and
  `importFile`: move a snapshot to another server as a checked file. An import only saves a new snapshot. Each shows in History.
- Command aliases (admins): `/cc-alias-add`, `/cc-alias-remove`, `/cc-aliases` and `aliases()` make short names for
  commands. Each player needs the rights of the command itself. `controlcore:aliases-max` (default 50) sets the limit.
- `Save.notMade()`: a mod that cannot turn its data into text says so, and the save shows on `/cc-saves` and the Health
  page until a write of it works. A `write` refused because the text is not JSON now shows there too.
- `avatars()`: a mod asks ControlCore for a player's head or full body, turned in steps of 45 degrees, and gets a
  texture path to draw, also as a bust, in grey or as a silhouette. ControlCore's own pages use the same pictures, limits and `controlcore:player-heads` switch.
- Home shows you, the world you are in and up to five players online. Players the game hides from you are left out.
- Each of those blocks on Home has its own heading, with "Open People" and, if you may open the World page, "Open World". In Grimoire, favourites are on the right page.
- `WaitingItem.since`: a mod can say when a wait began. With an end time too, Home shows a bar of the time left.
- Grimoire, Blood Moon and Azure each put the parts of Home in their own columns.
- The Health tab draws each world's TPS of the last hour, one bar a minute, with the lowest and the average. Kept in memory only, and off with `controlcore:health-history`.
- The log says `ControlCore started: setup ok` once it has started.
- `HomeCard.withPlace`: a mod's card can stand in Home's You, Where or People place.
- Russian, German and French texts, machine translations not yet checked by a native speaker.

### Changed

- The pictures of the looks Grimoire, Blood Moon and Azure are grey art, coloured when the server starts. They look the
  same (checked pixel by pixel in a test; not seen in game).

## Unreleased

- Text typed in a hub field and not yet sent stays there when the page is drawn again.
- The People page no longer lists players the game hides from you, and neither does the list of players to
  send to spawn. A private message or teleport request to such a player answers that they are not online,
  unless they wrote to you first.
- The same now holds for the Players page, profiles, recent chat, `sessions().actingFor`, staff actions by name, warp
  and spawn by name, the recipient list and sending by name: a player the game hides from you looks offline. The
  console, automation and API calls without `actingFor` see them as before.

API 2.26.0, additions only.

### Added

- `HubReply.refused(text)`: a mod says a click was not carried out, and the typed text stays in its field.
  ControlCore's own pages do the same. `HubReply` has a third component, so code that takes it apart with a
  record pattern must be updated; the two-value constructor stays.
- `hub().later(click, answer)`: a click handler can answer later, for saving or waiting for a world. The button
  waits up to 30 seconds; the answer shows on the page, or in chat if the player moved on.
- Key actions get an optional release callback: `KeyAction.onRelease((player, cancelled) -> …)` runs when the
  keys are let go, with the player and whether the client cancelled the hold (charge value -2). It runs on a
  virtual thread with the same permission checks as the press and only reaches the action whose press started
  the hold. Existing constructors and factories keep working. A release
  runs after its own press has finished. The input probe (`/cc-input-probe`) shows when a hold is released or
  cancelled. An ability key (1 to 4) charges only for a player who
  can use a bound action with `onRelease` on it, while **Report every key with an empty hand** is on; every other
  key ends at once. A charging key blocks attack, right click and use while held. An item with its own ability
  action still wins. Nothing was tried in game; every case is untested
  (docs/in-game-checks.md).

### Fixed

- A mod's Mod Hub button that opens its own page no longer disconnects the player: the control panel no longer
  sends an update over another page.
- A change history line that cannot be written now waits in memory and is written later, in order, instead of being lost
  (up to 1,000 lines; one more try when the server stops). A half-written line no longer hides other lines, and a
  history clean-up that fails shows on `/cc-saves`.
- A save that fails while the server runs now shows on `/cc-saves`, the Health page and the diagnostics report
  until a later write of that file works. Before, they could say every save was being kept while writes failed.
- `history().list()` no longer fails for every mod once History holds an automation rule switched off by the loop breaker or a change to a layered setting's default.

## 0.29.0 - 2026-12-27

**Beta.** For Hytale `>=0.8.0 <0.9.0`. API 2.25.0, additions only: mods built for 2.0.0 and later keep working.

**Not yet tried in game.** Everything since 0.22.2 is built and unit tested, but has not been checked on a running
game. [docs/in-game-checks.md](https://github.com/OFA-Tech/ControlCore-HytaleMod/blob/v0.29.0/docs/in-game-checks.md)
lists what is open.

**Back up `mods/OFATech_ControlCore/` before you update.** This release also contains everything listed in the
[changelog](https://github.com/OFA-Tech/ControlCore-HytaleMod/blob/v0.29.0/CHANGELOG.md) under 0.23.0 to 0.28.0, which
were never released on their own.

Coming from 0.22.2:

- Files written by 0.22.2 are read with their values kept.
- A player who never chose a panel start tab now opens on Home instead of Server Configs.
- `SettingValues.json`, `WorldSettings.json` and `SettingPermissions.json` get a `saveVersion` entry the first time
  they are written.
- If 0.22.2 or older left a `SettingPermissions.json.broken-<number>` file and no `SettingPermissions.json`, only admins
  can see and change settings until you repair it. See 0.28.0 in the changelog for how.
- **To go back to 0.22.2, restore your backup.** 0.22.2 does not know what was added since: it ignores the new files,
  and can lose newer content from files or snapshots it reads or writes again.

### Changed

- The Health tab and `/cc-diagnostics` now include a **Lag spikes** section: the ten newest spikes, newest first,
  with "More" for the rest up to 50. A spike is a continuous period in which a world's average tick is slower than
  `controlcore:lag-spike-tps` (15 TPS) or its slowest tick is longer than `controlcore:lag-spike-tick-millis`
  (250 ms), sampled about every 20 s; spikes less than 60 s apart are one. Each row shows when it started, the
  world, how long it lasted, lowest TPS, slowest tick, players and entities at the worst moment, and what
  ControlCore was doing then (a backup, a restart countdown or slowdown protection). At most 200 spikes and 30
  days are kept in `LagSpikes.json`, with a save version marker. Turn the sampler off with
  `controlcore:health-history`; the tab then says recording is off. Mods can read the same list with
  `health().lagSpikes()` (API 2.25.0), which follows `actingFor` and is empty for non-admins. In English,
  Portuguese and Spanish.

- A mod can no longer use the id `controlcore` (spaces around it do not matter) for `playerData().put`, `get`, `keys`
  and `remove`, or for `saves().player(..)` and `saves().file(..)`: they throw a `DomainException` that says it is
  ControlCore's own. Before, a mod could read and overwrite ControlCore's favourites, waiting list and Guide data, and
  delete or replace its save copies and damaged values. Nothing moves and nothing needs to be migrated, and no mod
  that was checked used the id. A mod's plain `saves().deleteCopy(..)` of a copy of ControlCore's own saves now answers
  `Saves.Own`; admins still delete it in the panel or through `actingFor`.

### Fixed

- **Back to default** for a world's spawn works again: ControlCore asked Hytale about a command that does not exist, so it was refused.
- Button texts on the Land, Reports and World pages that were cut off are shorter.
- Land messages say "1 chunk", not "1 chunks".
- The search boxes on Land, People, World and Guide have a button that says Search, not Save.
- Two mods adding a look with the same id no longer depend on load order: the mod id that comes first in the alphabet
  shows, whichever loads first, the other stays registered and takes over if the first look is removed while mods are
  being set up (after the server has started it shows after the next start: Hytale would resend the files to online
  players and tell them all "asset reloaded"), and the clash is
  listed in `/cc-clashes` and on the Health tab under "Looks". Before, the second mod's look was refused with
  `Themes.Taken`, so which mod got its look depended on which loaded first. `Themes.Taken` is now only for ControlCore's own
  four looks. A mod adding its own look again still replaces it.
- A snapshot file saved by a newer ControlCore (a higher `format`) is no longer read as if it were an older one with the
  rest dropped, and a file with a part this version does not know is no longer loaded without it. Both are left exactly as
  they are, named in the list and in the log, and refused by preview, restore, delete and save-over with one sentence
  (`Snapshots.NewerFormat`, `Snapshots.FilePartUnknown`).
- The documentation of `Snapshots.Part.PLAYERS` said it held the whitelist, groups, mutes and freezes. It never did: it
  holds each player's own setting preferences and key bindings, as the panel and the wiki already said. Only the text
  changed; a snapshot saves and restores exactly what it did.
- `playerData().removeAll(player)` and `removeAll("controlcore", player)` no longer erase ControlCore's own saves for a
  player (the Guide's unlocks and bookmarks, the favourites, the waiting list), nor their copies and damaged values.
  `removeAll("controlcore", player)` does nothing and logs one warning; other mods' values are erased as before.

### Added

- Mods can give a player setting layers (`layered()`): a player's own value, then one for their world, then a server default, through `settings().layers()`. A player's own screen shows where a value comes from, naming the world. In Mod Settings an admin sets and removes the server default and each world's value of a layered setting; values of worlds that are not loaded stay listed. The commands `/cc-set-world`, `/cc-reset-world`, `/cc-set-server-default` and `/cc-reset-server-default` do the same. History records these changes, distinguishes an empty value from an unset layer, and can roll them back. Only the console and admins may change these two layers.
- The Mod settings part of admin snapshots and profiles now includes server and world defaults, even for unloaded worlds. Preview shows the differences, and restoring removes layers that were not set in the saved settings. Older snapshots and profiles leave layers untouched; the new files use format 2. Restore defaults removes the server and world values of matching layered mod settings and leaves players' own values alone.

- Player reports and staff inbox (CC-150/151). Report a player from **People** or `/cc-report`, with an optional
  explanation and up to five copied public chat lines. Staff with **Reports** get a toast and a Home card and can
  review and close reports in **Reports**. **Open the player** opens the Players tab and names whom to select.
  Staff with **Warn** can issue a warning from the report, using their own reason or the report's reason.
  Each report shows its status — **Open**, **Closed** or **Closed as not needed** — on its card, in its details
  and in `/cc-reports`, in en-US, pt-BR and es-ES. Closed reports offer neither **Close** nor **Close as not needed**,
  and `close()` still refuses a stale press. `/cc-reports` lists the inbox in chat. Staff do not see reports about
  themselves; ordinary reporters see only their own report IDs and open/closed status through the API. Closed
  reports are retained for 90 days. **Forget player** also removes reports naming the player and edited copies.
  The staff inbox-full toast is sent at most once every 10 minutes for the whole server, never to the reported
  player, and a refusal whose only eligible staff member is the reported player does not use up those 10 minutes.

- Moderation warnings and automatic steps (CC-152). Warn from **People** or **Players**, or use `/cc-strike`.
  **Warn** is its own right. Players can see their own reasons, dates and steps in **People** without the staff
  member's name. By default, 3 warnings in 30 days mute for 10 minutes, 5 kick and 7 ban for one day. Warnings
  expire after 180 days, and **Forget player** erases them. Warning History entries and events never hold reasons.

- Staff notes about players, and **Forget player** (API 2.20.0, `moderation()`). New right
  `ofatech.controlcore.players.notes`: write and read a note of 1 to 500 characters with **Write a staff note** on the
  Players screen, `/cc-note` and `/cc-notes`; the player is never told, and the notes show under **Staff notes** in the
  player's Details. **Forget player** (`/cc-forget`, admins only) deletes everything moderation keeps about a player;
  it can't be undone, and it is refused (nothing is written to History) while `Moderation.json` is damaged, from a newer
  version or can't be written, because then a record of that player might still be on disk. Notes are kept in the new
  file `Moderation.json` and are deleted a year after the later of the player's last join and the note itself, so a
  new note is never deleted at once. Forget player and the year limit also delete the kept hand-edit copies (`Moderation.json.edited-<number>`) that name the player, and a copy made over a year ago is deleted. A damaged `Moderation.json` is left where it is, not moved aside (a copy would keep
  the notes), and the notes then say they could not be read instead of looking empty. The History line of a note or an
  erasing holds no text and has no undo. The confirmation shown on the Players screen and by /cc-forget now also says
  that backups made by ControlCore or by the owner may still hold the records, and that restoring one brings them back.
- A player can switch off teleport requests to themselves: the player setting `controlcore:accept-teleport-requests`
  (on by default, in the player's own settings or `/cc-pref`). While it is off, someone who asks (`/cc-tpa`,
  `/cc-tpahere`, the People tab, the API) is not refused and not told anything, the player sees nothing, and the request
  ends by itself after its time, exactly as if the player ignored them. It only covers requests to that player: their own
  requests are not changed, and a request asked before the switch stays answerable.
- Speed and jump have one writer: only ControlCore. A mod adds a named factor on top of the admin's value with
  `playerMovement().set(modId, name, player, stat, factor)` (API 2.19.0), `refresh(player)` after it reset the game's
  own settings, and a freeze always wins. Factor 0 to 5, result at most 500 percent of the default, 16 per player and
  stat, kept in memory, gone with the player or a mod that stopped running (10 to 20 seconds). ControlCore no longer
  writes a player's speed and jump when nobody asked for it (at 100 percent it used to overwrite what another mod had
  set). A frozen player's speed and jump are written again every second. Admins read the result in Players, Details (one
  line per stat: the admin's percent, each factor with its mod and name, and the result, or "frozen, 0%") and with
  `/cc-movement <player>` (read only, online players). The handle `set` returns removes only the factor its own call put.
- Passwords, keys and tokens in other mods' config files are hidden wherever an admin can read them: the Mods tab's
  **Config files** page, `/cc-mod-configs`, and `mods().configFiles(..)`. A value is shown as `******` when its name
  (or the name of an object around it) contains `password`, `passwd`, `secret`, `token`, `webhook` or `credential`, or
  when a word of it is `auth`, `authorization`, `pass` or `pwd`, or ends in `key` or `keys` (`apiKey`, `licenseKey`).
  Everything inside an object whose name ends in a key word or is an auth word is hidden too (`apiKeys.openai`,
  `keys.discord`, `auth.mode`); `keyBinds.jump` stays visible. A password written inside an address
  (`mysql://user:password@host/db`) is hidden between the `:` and the `@`, also inside lists, and also in an address
  that the page cut short before its `@`. Everything is decided by names and by the place in an address, never by
  looking at what a value is, so a harmless value called `maxTokens` is hidden too, and a secret kept under a plain name
  such as `value`, or a password that contains a `/`, a `?` or a `#` inside an address (a standard address writes them as
  `%2F`, `%3F` and `%23`, which are hidden), is not: admins read those on disk. A user name holding an `@`
  (`smtp://me@site.com:password@host`) is handled. Nothing else
  changed: the files are still read-only and admin-only, and they never went into History, snapshots or the log.

- A **?** button in the footer of the control panel shows what the tab is for, in English, Portuguese and Spanish. It reuses the introduction lines the tabs already had (History shows those of Snapshots and Profiles too) and has a line of its own for Home, Mod Hub, Land, People, World and Guide. It stays open while you change tabs; pressing it again hides it.

- Settings that depend on each other (API 2.18.0). A mod can make a setting depend on an on/off setting with
  `SettingDefinition.enabledWhen("mod:id")`: while the other one is off, the panel shows the row read-only with
  "Off while <name> is off" (English, Portuguese and Spanish), and the panel, `/cc-set`, `/cc-reset`, the API and
  `Setting.set` all refuse a change with `Settings.Disabled` and one message. The saved value is kept and comes back into
  use when the other setting is turned on. A dependency that cannot be followed (the other setting is missing, is not
  on/off, or the dependencies make a circle) is one warning in the log and never locks a setting. New:
  `SettingSnapshot.disabledBy()`.
- A mod can check one of its settings against another before a value is kept: `settings().require(id, rule)` with the
  new `SettingRule`. It runs for the panel, the commands and the API alike. It is not asked step by step while a
  snapshot, a profile or a reset to defaults is put back: it judges the values that restore ends with.
- Restoring a snapshot or a profile, and putting a group back to its defaults, now ends on exactly the saved or default
  values whatever the switches say and in whatever order the settings are written. A setting whose switch is off no longer
  holds back a restore; a setting whose end value breaks a mod's rule stays as it was and is named. Putting a group
  back to defaults now also says which settings it could not put back. One person changing one setting is still refused
  while its switch is off, and so is a History rollback of one such setting (turn the switch on, then roll back).
  New text `panel.defaults.not_reset` in English, Portuguese and Spanish. A rule that throws is logged and lets the
  change through; a rule on a `controlcore:` setting answers `Settings.OwnSetting`.
- A reason for a refused teleport (API 2.17.0): a mod's `TeleportGuard` can override `reasonFor(traveller, from)` to say
  why the traveller may not leave from where they stand. Only the traveller is told, once per request, in their own
  language, as one line of at most 200 characters; the other player still reads only "You can't teleport there". The
  guard is given neither the other player nor the destination, is asked only right after it said no, and a reason that
  throws counts as none. Guards written before this keep working and give no reason.
- Searching the Guide: `guide().search(player, query)` finds entries by title and by the parts a player has unlocked,
  never by a locked title, a locked part or a hint. It ignores case and accents, uses the player's language (English
  when there is no file for it), needs 2 characters and gives at most 30 hits. The words are prepared once per
  language away from the world threads and again after a chapter changes; a search that arrives meanwhile is
  answered when the text is ready.
- The Guide, first part (the model; the reader page and commands come next): `guide()` lets a mod add chapters,
  entries and parts that players will read in the hub, with `register(modId, chapter)`, `unregister`, `chapters()` and
  `entry(id)`. The mod tells ControlCore what a player has unlocked with `unlock(player, key)` and `lock(..)`, from any
  thread and also for a player who is not online; ControlCore never calls mod code while a page is drawn. A change
  counts at once, many become one write, no lock is held while `GuideUnlocked` is told, and the event is told only for a
  real change. Keys are saved per player and mod with a save version number; a newer or damaged save is never written
  over, and `playerData().removeAll(..)` leaves them alone. Limits per
  mod: 20 chapters, 500 entries, 1,000 unlock keys; 40 parts per entry; 100 chapters and 2,000 entries for all mods; 32
  bookmarks per player (`bookmark`, `unbookmark`, `bookmarks`, `lastRead`; only bookmarks of entries that are listed
  count, the others stay saved, up to 96 in all). A player's keys are kept in memory only while they are online. A refused change names the mod and the limit
  and is logged once, for Health. `actingFor(player)`: reading and bookmarks are for oneself, `register`, `unregister`,
  `unlock` and `lock` for admins, and another player's keys are shown to admins only. Admins can switch one mod's chapters
  off with the setting `controlcore:guide-off-mods`. In English, Portuguese and Spanish.

- Chat filter and anti-spam (CC-154/155). Admins set two lists of blocked words and phrases (**Mod Settings**, under
  **Moderation**): one blocks whole words, the other blocks anywhere, even inside a word. Both start empty. A blocked public line is cancelled and its sender is told it holds a blocked
  word, without the word being named, or an admin's own sentence shown exactly as written; `/cc-msg` is refused the same way. Blocked text is never logged or copied into a
  report, only an in-memory count for Health. Anti-spam refuses more than five lines in ten seconds or the same text
  three times in thirty seconds (both settings), tells the sender how long to wait, and mutes for one minute after
  three refusals in a minute, through the normal mute that `/cc-unmute` undoes. A spam mute never shortens a running
  mute. Holders of the new right **Chat filter exempt** (`players.chat.exempt`) and the server console are neither
  filtered nor rate checked, and a player's spam memory is cleared when they leave. A failing check lets the line
  through and logs without text. In English, Portuguese and Spanish.

- Automation gains the **player-dies** trigger (CC-112): a rule runs when a player dies, with `{player}`, `{world}`,
  `{cause}` and `{killer}`, default cooldown 30 s per rule and player. A cooldown under 1 second is refused
  (`Automation.CooldownTooLow`), and a rule running more than 60 times in 60 seconds is turned off by the loop
  breaker, with a History entry and one notice to the online admins. A `{message}` or `{word}` placeholder can no longer be saved in a command, setting or mod
  action, except on `mod-trigger` rules; rules already saved still run. Death rules live in a second file,
  `AutomationEventRules.json`, that older ControlCore versions never open; the two files are presented as one list.
- Automation gains the **player-chats** trigger (CC-113): a rule runs when a player's public line reaches everyone,
  with `{player}`, `{world}`, `{message}` and `{word}`, default cooldown 5 s per rule and player. Its value is up to
  10 whole words, empty for every line. A cooldown under 1 second is refused, and there can be at most 20 chat
  rules (`Automation.TooManyForTrigger`). Muted, filtered or cancelled lines, private messages and commands never
  fire it, and the chat text never reaches the log or History. Chat rules live in `AutomationEventRules.json` beside
  the death rules.
- Automation gains **command-run** (CC-114) for permitted commands typed in chat or run from a ControlCore player
  key bind or shortcut. A parent path also watches its subcommands; `{command}` contains the canonical path and
  never the arguments. `/cc-msg`, `/cc-reply` and paths marked with `actions().keepPrivate` never trigger rules.
  Command rules live in `AutomationEventRules.json`, with a default cooldown of 5 seconds, a minimum of 1 second,
  and a limit of 20 including disabled rules.

- The Health tab shows one more number per world, the total entity count from Hytale's own entity store
  ("1240 entities", never "mobs"), and `/cc-diagnostics` carries the same column. The admin setting
  `controlcore:entity-warning` (default 5,000, a placeholder figure that has not been measured) puts a warning mark on
  the world's line when a world is strictly above it. CC-126.

## 0.28.0 - came out with 0.29.0

API 2.15.0, additions only.

### Added

- "Coming up": a card on Home with the next three things and how long until each, and the whole list, soonest first, when
  it is opened (`/cc-upcoming` for the console and chat). A mod posts an entry for everyone or for one player with
  `hub().upcoming().post(Upcoming.of(id, title, at))`, and takes it back with `withdraw`. The list is kept in memory and
  no mod code runs when Home is drawn; mods post again after a restart. An entry goes away when its time has passed. A
  mod may have 50 entries for everyone and 50 for each player. ControlCore adds its own restart countdown and the time
  maintenance mode turns itself off. Nothing is shown when there is nothing coming up. In English, Portuguese and
  Spanish.
- A **Track** button on each row of "Coming up": it puts that entry in the box on the player's screen, counting down to
  its time. The button is greyed while that entry is the tracked one. The box follows its entry: it ends when the entry
  is withdrawn, the restart is cancelled, maintenance mode is switched off early or the time passes, and it takes a new
  time or title when the entry is posted again, in the player's language. A box a mod made itself is never touched.

- A mod can say a player is stopped (a ghost, a stranded player): `playerActs().guard(modId, guard, wayOut)`. ControlCore
  then takes away, one act at a time, access to land through trust (`CLAIM_TRUST`), typed commands (`COMMAND`, with the
  key binds and shortcuts that run them as the player), its own warps, spawn and teleport requests (`TRAVEL`) and its
  private messages (`MESSAGE`). A stopped player runs only the commands the guard names as a way out and the new admin
  setting `stopped-player-commands` (default `help`). Admins are never stopped from commands, travel and messages; an
  admin with admin mode on keeps access to land. A guard that fails counts as stopped for land and as allowed for the
  rest, is logged once for each failing method until it works again, without any typed text, and Health names the mod. The admin setting
  `player-checks-ignored-mods` switches one mod's guard off. Both settings are on the Settings page, under **Player
  checks**, in English, Portuguese and Spanish. `claims().mayUseWithoutTrust(player, world, x, z)` tells what `mayUse`
  would say if the player's trust were stopped, so a mod can check before a stop begins. `playerActs().may(player, act)`
  gives the answer ControlCore uses. Not covered (also in the API guide): commands started by another mod, `/sudo`,
  automation and the console, key actions set to run as the server, admin Teleport/Bring/send, public chat, machines and
  frequencies.
- `playerData().removeAll(modId, player)` erases one mod's data for a player and leaves every other mod's. The old
  `removeAll(player)`, which erases every mod's, is deprecated.
- A mod can offer to undo what it wrote into History (`history().onRollback`). Admins roll such an entry back from the
  History tab or `/cc-rollback`; the rollback is in History too.
- `claims().mayBuildWithoutAdminMode(player, world, x, z)` for a mod's machines: `mayBuild` without the player's
  admin mode.
- `actingFor(player)` on the API sections that lacked it (panel, HUD, notifications, sessions, looks, the hub and its
  pages, extensions, home, profile, favourites, waiting and tracking): the same section with one player's rights.

- Track on HUD: `hub().tracking()` lets a mod show the one goal a player chose as a small box on the screen, with a
  bar or a countdown. The player stops it on Home or with `/cc-untrack`, and can hide it like any HUD element.
- A settings check: `/cc-settings-check`, a "Settings files" part on the Health page and `settingsCheck()` for mods
  list unknown keys, wrong values and permission rules that do nothing, and say when a file could not be checked. It
  never changes a file or shows a value.
- A **World** tab with Hytale's own warps, and `world().warps()` (`actingFor` as on the other sections): list, go, set
  where you stand, replace and remove. ControlCore keeps no warps and adds no command; Hytale's `/warp list`, `go`,
  `set` and `remove` stay, and each button asks Hytale for that command's permission, so an ordinary player sees nothing
  until it is granted. A permission that cannot be found or resolved hides the button and refuses the call. Hytale's
  plain add and remove skip the events other mods use to protect a warp, so ControlCore fires them itself, and a
  protected warp is left alone. Replacing a warp asks first. Going yourself needs only Hytale's permission; sending a player also uses
  ControlCore's Teleport checks. History records who set or removed which warp, before and after, for changes made on the screen or
  through the API (kind `WARP`).
- The **World** tab also has Hytale's own spawn, and `world().spawn()` (`actingFor` as above): list the worlds' spawns,
  go (or send another player), set where you stand, and back to default. ControlCore keeps no spawn and adds no
  command; each button asks Hytale for the permission of `/spawn`, `/spawn <player>`, `/spawn set` or `/spawn set
  default`, an ordinary player sees nothing until it is granted, and one that cannot be resolved hides the button and
  refuses the call. Hytale's `/spawn default` does not mark the world's config changed, so the change may not be
  saved; ControlCore marks it. Going yourself needs only Hytale's permission; sending another player also uses ControlCore's Teleport checks. History records the spawn
  before and after for changes made on the screen or through the API (kind `SPAWN`).
- The **World** tab also has Hytale's own time, and `world().time()` (`actingFor` as above): see each world's time, day
  and pause, set the hour or Dawn, Midday, Dusk and Midnight, and pause or resume. ControlCore keeps no time and adds no
  command; each button asks Hytale for the permission of `/time <hour>`, `/time Dawn` (and the others) or `/time pause`,
  an ordinary player sees nothing until it is granted, and one that cannot be resolved hides the button and refuses the
  call. Hytale moves time only forward (an earlier hour means tomorrow) and saves a changed time only when the world
  stops, so a crash loses it; ControlCore says so. History records the time, day and pause before and after for changes
  made on the screen or through the API (kind `TIME`); **a change of the time cannot be undone**.
- `world().keepsTime(modId, world)`: a mod says that it keeps a world's time. While it runs, the screen names it and
  greys out the Time buttons, and ControlCore's time and pause calls for that world are refused with a reason, for every
  caller. Closing an older handle does not remove a newer declaration. Without a declaration nothing changes.
- The **World** tab also has Hytale's own weather, and `world().weather()` (`actingFor` as above): see the weather forced
  on each world and the weather the world has saved, list the weather types the server knows, set one, and **Let it
  change again**. ControlCore keeps no weather and adds no command; each button asks Hytale for the permission of
  `/weather set` or `/weather reset` (and `/weather get` to see), an ordinary player sees nothing until it is granted, and
  one that cannot be resolved hides the button and refuses the call. Hytale's own set and reset save the weather in the
  world, so they replace a weather the world had saved: before either button, a world with a saved weather is named on
  the screen and the press must be repeated to confirm, and the API documents that a call replaces it. History records
  the forced and the saved weather before and after for changes made on the screen or through the API (kind `WEATHER`);
  one made by Hytale's own `/weather` is not recorded.
- `HistoryApi.Kind.WEATHER` is new.
- A warp, spawn or weather change made through ControlCore can be undone from History (the Roll back button,
  `/cc-rollback`, `history().rollback`). A warp comes back whole, with every field Hytale keeps (a new one is taken
  away, a removed one put back); a world's spawn comes back as its own provider was, several points included, or as
  "default"; the forced and the saved weather come back each as they were. The pressing admin needs History's rollback
  right **and** Hytale's own permission for the matching command, both asked again at the press; one that cannot be
  resolved refuses. If the warp, spawn or weather was changed again since, by anyone (Hytale's own commands too), the
  undo is refused and nothing is overwritten. A missing world or weather type is refused with a reason. Undoing a warp
  fires the same cancellable events as the screen, so another mod's protection holds. An entry written before History
  kept the whole old state shows no Roll back and says why. The undo is in History with who did it. **A time change
  still cannot be undone.**
- `history().rollbackLater(id)` is the same rollback answered later, without holding the calling thread (a spawn or
  weather undo needs the world's own thread). A new default method; no existing signature changes.

### Changed

- **Admins: a server that ControlCore 0.22.2 or older left with `SettingPermissions.json.broken-<number>` and no
  `SettingPermissions.json` is locked at the first start after this update.** Only admins can see and change settings,
  as with a damaged file. The copy is not changed, moved or deleted. Health, the settings check (`/cc-settings-check`,
  `settingsCheck()`) and the log name the newest copy. To end it, repair the copy and rename it to
  `SettingPermissions.json`, or write `{}` into `SettingPermissions.json` to start with no rules (**`{}` means the old
  rules are gone**), then restart the server. Deleting the copies also ends it at the next start. A readable
  `SettingPermissions.json` is used as before, whatever copies lie beside it, and a new server with neither is open. If
  the folder cannot be listed, the file counts as damaged and Health says so. A snapshot taken while locked leaves the
  permissions part out.
- **Admins: `SettingValues.json`, `WorldSettings.json` and `SettingPermissions.json` now start with a `saveVersion`
  entry (1) the first time ControlCore writes them.** It is not a setting or a rule: the settings check does not list
  it. A file without it is read as before. A file whose version is higher than this ControlCore reads is left as it is
  and never written over; the log, Saves (`/cc-saves`) and, for `SettingPermissions.json`, Health say it was made by a
  newer version. The settings check lists it as not loaded. For `SettingPermissions.json` only admins can see and
  change settings until it is replaced and the server restarted, as with a damaged one; for the two value files the
  saved values are not used and nothing new is saved until then. Going back to ControlCore 0.22.2 still works: it reads these files with the same rules and
  settings, and logs one line saying it ignores `saveVersion` in `SettingValues.json` and `WorldSettings.json`.
  `Settings.json` is read by Hytale and is not changed.
- A change handed to a world (spawn, weather, time, player tasks) is not run after ControlCore told the caller it had
  failed because the world was slow, and one that did run is recorded.

### Fixed

- A key press that cannot be read no longer puts what was typed into the server log.
- A machine's block change no longer goes through a claim because its owner has admin mode on. It is judged by the
  owner's own claims, trust and groups; what a player does by hand keeps admin mode.
- Snapshots made at the same moment are listed by name, the same on every system.
- The "Also used by" note after setting a key now also checks a server key against the keys you set for yourself, unless
  you set your own key for that action (then the server's key does not reach you).
- When a player's guard stops a traveller who is not the one answering a teleport request, the one answering is no
  longer given the traveller's refusal and reason in the traveller's language. They get "You can't teleport there" in
  their own language; the traveller is told their own reason.
- A teleport request now checks `TRAVEL` again at the moment of the move. A traveller a guard stopped during the wait
  (or while the world took the move) is no longer moved; they are told their own reason, and the other player is told
  nothing about why. Going to a warp or the spawn has no wait, but the world takes the move a moment later, so `TRAVEL`
  is asked again on the world's thread right before that move too (a player stopped in that moment stays where they
  are and is told why).

## 0.27.0 - came out with 0.29.0

API 2.11.0, additions only.

### Changed

- While `SettingPermissions.json` cannot be read (damaged, empty or not openable), only admins can see and change
  settings, in the panel, the commands and `settings().actingFor`. A player who is refused is told that an admin must
  repair the file, and Health and the log say why. The file is left where it is; repair it and restart the server.
  Saved values are not reset.

### Added

- Server screens now reach every command option: a restart reason and any delay (10 s to 24 h), the next scheduled restart for who holds only the restart right, any maintenance duration, rules created turned off, the triggers and actions mods offer in the rule form, any slowdown pause length (1 to 1440 minutes), snapshots of several chosen mods, History changes older than the newest 200 (Show older changes, then roll back), and History clear for any number of days. Someone who holds only the history, history.rollback, snapshots, maintenance or restart right can now open the panel; it starts on their usual start page, the tab for that right is in the menu, and no other admin tab is.
- A People page to write to players, ask to teleport and ignore them.
- Teleport requests (`/cc-tpa`, `/cc-tpahere`, `/cc-tpaccept`, `/cc-tpdeny`, `/cc-tpcancel`) inside one world, which
  respect ignore lists and land claims, with `teleportRequests()` for mods, including their own travel rules.
- Mods can write what they did into History with `history().record`, shown with the name and id of the mod they give. It must be an installed, running mod; that it is the caller's own id is taken on trust.
  Players who are not admins do not see the entries of a mod hidden with `controlcore:mods-hidden`, or of a mod
  that was removed.
- Private messages (`/cc-msg`, `/cc-reply`) and an ignore list (`/cc-ignore`), with `messages()` for mods (API 2.11.0).
  The server log keeps commands, so whoever runs the server can read messages sent by command.
- On the Land page: a name field for "Claim this chunk" (as `/cc-claim --name`, also to say which claim to grow), a search
  field for everybody's own claims, the public frequencies of other players to read, and for admins a player and a number
  field to set a claim limit by name, also for a player with no claim.
- Slowdown protection (off unless an admin turns it on): while a world runs well under its own target TPS, the view distance is lowered step by step, and creature spawning can be stopped too. Your own values come back once the server is healthy, at a stop, and after a crash. Admins are told of each step, see it in History and on Health, and can restore or pause there or with `/cc-slowdown`, `/cc-slowdown-restore` and `/cc-slowdown-pause`; mods use `slowdown()`.

- On the Players page, a ban or mute can take any length the command takes (a typed field beside the length list).
  On People, a **Reply to** field names who wrote to you last (`/cc-reply`) and **Ignore a player by name** ignores
  someone who is offline (`/cc-ignore`); ignoring, no longer ignoring, accepting, denying and taking back a request show
  the same texts as the commands.

### Fixed

- Machines and other mods can no longer break blocks a hand can't, such as portals.
- Somebody who holds only one of `players.kick`, `.gamemode`, `.teleport`, `.whitelist`, `.mute` or `.freeze` can open
  the panel and use that action on the Players page, which no longer offers Details and Recent chat without the
  `players` node.
- A private message with joined emoji (a family, a profession) is no longer refused.
- An admin with only `ofatech.controlcore.admin` could not run the permission rule, key bind and `/cc-mods` commands.
- A maintenance MOTD that was never set because the server stopped is set at the next start.
- A failing chat check or mod page click no longer puts what was typed into the log.
- A timer that keeps failing is logged in full once, then at most once a minute.
- Shutdown and a failed mod integration clean up everything, even when the log itself fails.
- A repeating timer or a delayed write whose thread could not start is tried again. A mod's one-time `later()` is not.
- The warning about a rule that does not finish now also comes for a built-in action.
- Leaving while the server is still loading you no longer leaves your session open.
- A value from a wrongly shaped or unreadable settings file could reach the server log.
- A settings file edited while the server ran was saved over without a word; the edited version is now kept beside it.
- Of those kept versions, the newest 10 of each file stay; older ones are deleted.
- A permission rule that can't be read now leaves the setting to admins until it is repaired.
- When only the "edit" half of a rule can't be read, its readable "view" half stays.
- A failed command or automation no longer writes the error's message, which could quote a value, to the log.
- A leave rule no longer runs twice for one leave.
- Running out of memory no longer stops a timer (restarts, automation, slowdown protection) for good.
- Pages and joins no longer wait while maintenance or slowdown protection write their file; a failed write is tried again. A crash right after a
  change can lose it: a maintenance switch, or for slowdown protection only the record that a value was put back.
  Nothing is lowered before it is written down.
- A maintenance or slowdown change that is not saved yet, or a MOTD that could not be set or put back, is shown to
  those who may manage it: on Health, on the maintenance page, its Home card and in `/cc-maintenance status`
  (slowdown: on Health and in `/cc-slowdown`). A MOTD that could not be put back is tried again every minute. A server
  stop waits at most 3 seconds for each of the two files and logs what was not written.
- A damaged slowdown record no longer switches slowdown protection off without a word.
- A failure that comes back is logged in full at most once a minute, or once for each new kind of error.
- Failures of mods' listeners and offered services, and of panel refreshes, are logged without the error's text.
- A mod's automation action that waits no longer stops restarts, slowdown protection and the other timers.
- A player who rejoined quickly could lose their HUD and notices until the next reconnect.
- Half a character written as an escape in a settings file no longer stops every later save.
- The Players page and its buttons no longer stay stuck after a world closes.
- A mod that failed to start was kept in memory.
- A closing world no longer leaves a page, a move or a HUD change waiting for an answer.
- A HUD change the world did not take is tried again.
- A link, rule, save upgrade or protection mod that recurses forever is contained like any other failure.
- A possible server freeze when a plugin was unloaded while the Mods page, links or History asked for the list of mods.
- One mod's event listener that overflows no longer keeps the listeners after it from hearing the event.
- A failing combat rule or HUD update no longer leaves a player's HUD behind.
- A mod action, listener or timer that fails with any error no longer stops the other rules, listeners or timers.
- A part of ControlCore that fails to shut down, or a mod integration that fails to start, no longer skips the rest.
- HUD updates for one player reach the screen in the order they were made, and an unanswered one is not sent again every second.
- Nothing is kept, shown or called for a player who is leaving, so a player no longer comes back with a hidden HUD.
- A name in braces typed inside a value, such as `{player}` in a private message, is shown as typed instead of being replaced.
- A misspelled or unknown key in `Settings.json`, `SettingValues.json` or `SettingPermissions.json` is no longer erased when ControlCore writes the file.

## 0.26.0 - came out with 0.29.0

API 2.10.0, additions only.

### Added

- **Land claims for mods** (`claims()`): claim land for a player or the server, trust players, and ask who may build or use
  blocks where. Claims are kept in `claims.json` with a copy of the last version that could be read, and changes are in
  History.
- **Strangers can't change claimed land by hand:** breaking, placing and using blocks in a claim is stopped.
- **Block changes for machines, powers and weather** (`blockChanges()`): claims, the admin's settings and other mods are
  asked first, with a limit per tick.
- **Land page and claim commands:** players claim chunks, name them and trust friends from the new Land page or with
  `/cc-claim` and its neighbours. Admins see every claim, move one to another owner, set limits and can switch player
  claims off. Before an admin takes something from another player (land, trust, the name, who may use it, the claim itself
  or part of the limit), the file is copied to `claims.json.before-admin-<time>`; the newest 10 copies are kept.

## 0.24.0 - came out with 0.29.0

API 2.8.0, additions only.

### Added

- **`/cc-hub` opens the panel for every player**, with the pages they may see, or one page with `--page=`. Mods can do the
  same (`hub()`) and hear when a player opens or leaves a page.
- **Mods can describe their own hub pages** (`hub().pages()`) from ready-made parts such as cards, bars, buttons and
  sliders. They are in the new **Mod Hub** page, grouped by mod. Admins can hide, move and pin each one; a pinned page
  is in everyone's menu.
- **Mods can add to pages of other mods and of ControlCore** (`hub().extensions()`), and hide or replace parts of another
  mod's page. ControlCore's own pages can only be added to. Admins can turn each addition off.
- **The hub opens on a Home page.** Admins see who is online, the last backup, warnings, changes that wait for a restart
  and maintenance, each only with the right for it. Mods can add their own cards (`hub().home()`). What waits for your
  answer is on Home too, with its number in the menu.
- **Admins can put command buttons on Home**, under **Change shortcuts** there, with `/cc-shortcuts`,
  `/cc-shortcut-add`, `/cc-shortcut-edit` and `/cc-shortcut-remove`, or `hub().shortcuts()`. A button runs its command as the admin who presses it and can ask for a
  second press. Changes are in History.
- **Every player can keep up to 30 favourite settings on Home**, with their real controls: press **Favourite** on a setting
  in Mod Settings or Player Prefs, or use `/cc-favourites`, `/cc-favourite-add` and `/cc-favourite-remove`. Mods can use
  `hub().favourites()`.
- **Mods can show facts and buttons about a player** (`hub().profile()`), behind **From other mods** on that player's
  Details.
- **`/cc-hub-pages` and `/cc-hub-page`** list the pages of mods, and hide, pin or move one, from chat or the console.
- **Mods can ask a player something that waits for an answer**, such as an invitation. It is saved with the player and can
  run out. `/cc-waiting` lists what waits for you and `/cc-waiting-answer` answers it. It says how much time is left and,
  if the mod names one, which player it came from, with their head if the server shows player heads.
- **The panel can open on the last page you used**: Player Prefs, Panel start tab, "Last page used".
- **Four looks for the panel, toasts and warnings**: Slate (as before), Grimoire, Blood Moon and Azure. Each player
  chooses under Player Prefs, Look, and admins set the default. Mods can add their own (`themes()`).

### Changed

- **The panel has a menu on the left** instead of tabs along the top, with an icon for each page, in
  three groups: You, Mods and, for admins, Server.
- **Players is a page of its own**; it was a view inside Server Configs.

### Fixed

- The Players list is up to date when you come back to it. Changes made while another page was open were not shown.

## 0.23.0 - came out with 0.29.0

API 2.7.0, additions only.

### Added

- **Saves with a version number** (`saves()`): a mod says which version it writes and how to upgrade older ones. A copy is
  kept before every upgrade, and a save that is newer, unreadable or fails to upgrade is never written over.
- **A mod can put a player save on disk at once** (`flush()` on a save) and learn whether that worked. Without it, player
  data is written every 5 minutes and at shutdown, so a crash could lose the last changes.
- **The Health tab lists the saves that are not being kept**, with the mod and the reason, ControlCore's own files
  included, and the copies made before upgrades, with a Delete button (press twice). Admins only. The same from chat or the
  console: `/cc-saves` and `/cc-save-copy-delete <id> confirm`. Deleted copies are in History.
- **Damaged saves are listed too**, on the Health tab, in `/cc-saves` and in the API (`damagedSaves()`), with where the
  damaged one was kept. Until now only the server log said so.
- **Mods can send their own events** (`events().publish(event)`) to every mod that listens. ControlCore's own events, such
  as `SettingChanged`, are refused, so no mod can fake a change.
- **One rule when two mods add the same thing** (`clashes()`): a mod keeps what others can add in a table, and for each id the
  higher priority wins, then the mod id that comes first in the alphabet, whatever the loading order. The loser takes over
  if the winner is removed. Admins see every clash with both mods' names on the Health tab and with `/cc-clashes`, and the
  log has one line for each.
- **Links between mods** (`links()`): a mod registers an optional extra and the mods and versions it needs. A missing or old
  mod only switches that extra off, and so do five failures in a row in any one part of it. If a needed mod is unloaded or
  reloaded with `/plugin`, the extra stops and starts with it. Every link has its own switch in Mod Settings that
  works at once, one line in the log at startup, and a place on the Health tab and in `/cc-links` that says why it is off.
- **Services between mods** (`links().askFirst`, `links().askAll`): a mod asks a question, such as how much radiation a player
  gets, without knowing which mods answer it.
- **`ServerStarted` event**, sent once when the server has finished starting.
- **Mods can ask whether a player is in combat** (`sessions().inCombat(player)`).

### Changed

- **Only a hit given or taken counts as combat.** Falling, choking and other damage without an attacker no longer set off
  the combat triggers in Automation or the `combat` rules of HUD by situation. A blocked hit counts; a hit that is not
  allowed (PvP off, spawn protection) or does no damage does not.

### Fixed

- Mods hear of a change only after ControlCore has finished it. Before, a mod that waited for another thread at that
  moment could freeze the server. The same goes for a mod's automation action, and for players kicked by a ban,
  maintenance mode or a restart.
- A mod's automation action that fails no longer keeps the other timed rules from running in that second.
- An event listener built against another version of a class no longer stops the other listeners. Its error is logged.
- Button texts that were cut off in Portuguese, Spanish and, for one button, English now fit, such as
  "Pressione de novo" in History.
- The jar now holds ControlCore's MIT license text.

## 0.22.2 - 2026-12-24

Beta for Hytale `>=0.8.0 <0.9.0` (tested on 0.8.3). No API changes and no migration needed.

### Fixed

- **Binds on Q, E, R, Ability 4, dodge and right click work while you hold an item that doesn't use the key**, weapons and
  tools included. An item's own action, a shield's right click and a rune that works with the held item keep their key.
  Part of `controlcore:empty-hand-keys` (on by default).
- **Binds on R work with an empty hand.** Hytale's own empty-hand action for R kept the key from reaching the bind.
- **A bind on Alt+R now shows a warning.** With default controls, Hytale doesn't send R to the server while Alt is held
  (its Builder Tools use Alt+R), so the bind never ran. Ctrl+R works.

## 0.22.1 - 2026-12-23

Beta for Hytale `>=0.8.0 <0.9.0` (tested on 0.8.3). No API changes and no migration needed.

### Fixed

- **Keymaps says why you can't add binds**: players who aren't admins now see a note instead of just a missing
  **+ New bind** button. In your own singleplayer world, type `/op self` in chat once, then reopen the panel.
- **Detect key explains numpad keys**: when no key is heard, the message says numpad and other extra keys need a game
  action in Hytale's Controls first.
- After detecting a key in the New bind form, the message now names the right button, **Save bind**.
- The Detect key button is no longer cut off in Spanish and Portuguese.

## 0.22.0 - 2026-12-23

Beta for Hytale `>=0.8.0 <0.9.0` (tested on 0.8.3); servers still on 0.7 stay on ControlCore 0.21.0. API 2.6.0: additions only, so mods built for 2.0.0 and later keep working. No migration needed; as always, back up `mods/OFATech_ControlCore/` first.

### Hytale

- Built against Hytale server 0.8.3. Hytale 0.8 removed or changed server classes ControlCore used (timed tasks, duration settings, generated image assets), so one jar can no longer serve both 0.7 and 0.8.
- Timed work (countdowns, scheduled restarts, announcements, automation) still runs one task at a time, although Hytale 0.8 runs timed tasks in parallel. Tasks of other mods (`api.scheduler()`) now run apart from it and from each other, so a stuck one cannot freeze a restart countdown; a task never overlaps itself.
- **Using CustomInventory? Update it to 0.1.4 or newer.** 0.1.0 crashes the world on Hytale 0.8 when someone opens the inventory.

### Added
- **Death rules**: what players lose on death, for the server, one world or one player (admins only): the game's default,
  keep items, drop everything, or custom (items lost and gear wear, 0 to 100%). The player's rule comes before the
  world's, and the world's before the server's. In Server Configs, Worlds and a player's Details, as
  `/cc-death-rule <player> <default|keep|drop|custom> [--items=] [--wear=]`, and `players().deathRule` / `setDeathRule`.
- **Nicer player Details**: the full character (from hyvatar.io, which gets the player's name; the **Show player heads**
  setting turns it off too), badges, facts, the death rule and recent messages.
- **Open inventory**: look at an online player's live hotbar, storage, backpack, armor and utility slots in the game's
  own window, without being able to move anything. A button on Details, `/cc-inventory-open <player>` and
  `players().openInventory`. History records who looked into whose inventory (also with `/cc-inventory`), and the window
  closes when the viewer loses the permission.
- **Event for every change**: `ChangeRecorded` tells mods about anything that enters the change history (bans, mutes,
  groups, death rules, permissions, mods, maintenance, announcements, backups, settings, keys).
- **Input probe shows how an interaction ends**: `/cc-input-probe` now prints a line when an interaction chain changes state (for example `NotFinished -> Finished`), to see whether a held key or button is reported being let go.
- **Player data for mods**: `api.playerData()` stores, lists and removes text per player and mod in `players.json`; `removeAll(player)` erases what every mod stored for a player.
- **Ctrl + F opens the whole panel for admins** (players still get their preferences), so nobody needs a command to open
  ControlCore. Keys you already changed stay as they are.
- **Send next now** in Announcements: sends the next one in turn, like `/cc-announce-now`.
- **Permission check for mods**: `api.permissions().has(player, node)`.
- **Repeat cooldown per key action**: `KeyAction.repeatCooldown(Duration)`; the default stays 250 ms.

## 0.21.0 - 2026-11-06

Beta for Hytale `>=0.7.2 <0.8.0` (tested on 0.7.6). API 2.5.0: additions only, so mods built for 2.0.0 and later keep working. No migration needed; as always, back up `mods/OFATech_ControlCore/` first. Restoring a backup replaces the world folder at the next start; the previous universe is always kept as `universe-before-restore-<date>`.

### Hytale

- Built and tested on Hytale server 0.7.6; 0.7.2 to 0.7.5 are still supported. 0.7.6 only changed world generation, network listener internals and translations, so ControlCore needed no code changes.
- The backup folder check now treats `\` as a folder separator on Linux too, so Linux servers refuse the same folders as Windows ones.

### Added
- **Maintenance mode**: a bar in Server Configs -> Players (Whitelisted filter) and `/cc-maintenance <on|off|status>
  [--message=] [--motd=] [--for=]`. Turning it on (press twice in the panel) kicks every online player who is not an
  admin and lacks `ofatech.controlcore.maintenance.join` and `ofatech.controlcore.maintenance`, and refuses them until
  it is off (if that check itself fails, or the maintenance state can't be read, admins are still let in and everyone
  else is refused with "try again later"). Optional
  message, a MOTD shown while it is on (admins and the console only; for others it is ignored and the reply says so; the
  old one comes back after) and an automatic end (15 min to 4 h, or `--for=30m`). Needs
  `ofatech.controlcore.maintenance`; recorded in History, where rolling it back turns it the other way. New automation
  actions **Turn maintenance on** (value: the message) and **Turn maintenance off**.
- **Rotating announcements**: a **Rules | Announcements** switch in the Automation tab, and `/cc-announce-list`,
  `-add`, `-remove`, `-toggle`, `-move`, `-now` and `-set`. Messages sent to everyone every N minutes, in turn or at
  random (never the same twice in a row), in chat, as a toast or on the warning bar, only from a number of players
  online; each can be turned off, moved and sent now. Placeholders as in rules. Needs
  `ofatech.controlcore.announcements` (admins have it); every change is in History with rollback, and snapshots can hold
  them (new part `announcements`, restoring it needs an admin).
- **Backups**: a **Backups** view in Server Configs (next to config.json | Worlds | Players) and `/cc-backup
  [--directory=]`, `/cc-backups`, `/cc-backup-delete <name> confirm`. It uses Hytale's own universe backup: set the
  backup directory right there if none is set (admins and the console only, whatever the setting rights say, also as
  a config.json setting, in History rollback and through the settings API; a folder inside the server folder or an
  absolute local folder, never a network share, a `..` segment or the universe folder; non-admins see it read-only;
  refused while a backup runs), **Back up now** (one at a time, refused when the disk has less free space than the
  universe; a run that
  writes no new zip is reported as failed), the list of latest and archived backups with date and size, and Delete
  (press twice). Backup names may only use letters, digits, `.`, `_` and `-`; others are listed with a clear error.
  Needs `ofatech.controlcore.backups` (admins have it); recorded in History. New automation action **Make a backup**.
- **Restore on next start**: **Restore on next start** (press twice) or `/cc-backup-restore <name> confirm` plans a
  restore; `/cc-backup-restore-cancel` or **Cancel restore** cancels it. Planning copies the zip to ControlCore's
  `pending-restore` folder in the background ("Copying the backup for the restore..."; backups, other plans and
  cancels wait for it, a due restart waits for it, and it can't start while a backup runs), so Hytale's backup rotation cannot remove it (the planned backup keeps its badge when Hytale
  archives it); only zips with a `worlds` folder can be planned (a zip with everything inside one top folder is
  unpacked without it), and not when the universe folder is a link or a separate mount. At the next start, before any
  world loads, ControlCore checks the free space, unpacks the copy into `universe-restoring-<date>` next to the
  universe (entries outside it are refused), and only when that is complete renames the current universe to
  `universe-before-restore-<date>` and the new folder to `universe`; if anything fails the universe is left or put
  back as it was and the copy is kept until the next restore is planned. If the server was killed during a restore,
  the next start deletes the half-unpacked folder when the universe is intact and no matching
  `universe-before-restore-<date>` exists; when one does (killed between the two renames), it keeps and renames no
  folder and stops the server at every start with a message naming the folder to rename, as it does when the
  universe folder is missing, instead of starting a new, empty world. If the server was off for more than 7 days,
  counted from the last time it was seen running with the plan (saved hourly and on stop), the plan is dropped at start instead of applied (admins
  are told, History shows it, the copy is kept until the next plan). Copies no plan uses are deleted when a restore is
  planned. The result is in
  History, the log, the Health tab's problems (on failure) and a chat line for the first admin who joins.
- **Restarts**: a **Restart** button (press twice, with a 10 s to 10 min or default countdown) in the restart banner,
  which also shows after mod changes in the Mods tab, and in the Health tab, plus `/cc-restart [--in=] [--reason=]`,
  `/cc-restart-cancel` and `/cc-restart-status`. Everyone gets a warning bar and chat warnings at 10 min, 5 min, 1 min,
  30 s and 10 s; at zero players are kicked with "Server restarting, back soon!" and the server stops (the host must
  start it again). New settings **Restart countdown** (10 to 600 s, default 60), **Back up before restarting** (skipped
  while a restore is planned; the restart waits at most 10 minutes for a backup) and **Scheduled restarts** (daily
  `HH:mm` times and cron schedules; also started when the server comes up inside the countdown). Needs
  `ofatech.controlcore.restart`. New automation action **Restart the server** and triggers **A restart countdown
  starts** and **The server is stopping** (every stop, before players are disconnected).
- **API 2.5.0** (additive; mods built for 2.0.0 and later keep working): `server()` with `maintenance()` and
  `setMaintenance(on, MaintenanceOptions)`, `announcements()` with `list`, `add`, `remove`, `setEnabled`, `move`,
  `settings`, `setSettings`, `sendNow` and `send`, both with `actingFor(player)`; `SnapshotsApi.Part.ANNOUNCEMENTS`;
  `server().restart`, `cancelRestart` and `restartStatus`; `backups()` with `configured`, `setDirectory`, `create`,
  `list`, `delete`, `restoreOnNextStart` (returns a future), `pendingRestore` and `cancelRestore`;
  `HistoryApi.Kind.BACKUP`.

## 0.20.0 - 2026-11-03

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.5. Everything the panel does now
also works as a command and through the API. The API for other mods is now **2.4.0** (new: server management sections
and `actingFor(player)`); mods built for 2.0.0 and later keep working. No migration needed. Changed commands:
`/cc-whitelist-add`, `-remove` and `-require` replace the sub-words, and `/cc-mod-on|off <mod> <check|all>`.

### Added
- Commands for player management, also from the console, with the same rights as the Players tab: `/cc-kick`,
  `/cc-mute`, `/cc-unmute`, `/cc-freeze`, `/cc-unfreeze`, `/cc-gamemode`, `/cc-tp`, `/cc-bring`, `/cc-whitelist`, `/cc-whitelist-add`, `/cc-whitelist-remove`,
  `/cc-op`, `/cc-deop`, `/cc-group`, `/cc-groups`, `/cc-group-perm`, `/cc-player`, `/cc-inventory` and `/cc-chat`.
- Commands for the rest of the panel, with the panel's rights: `/cc-mod-info`, `/cc-mod-on`, `/cc-mod-off` (`<mod> check` changes nothing and
  says what would change, other mods included; `<mod> all` changes them all; a mod already in that state says so and
  changes nothing), `/cc-mod-configs`, `/cc-rule-add` and `/cc-rule-edit` (`key=value; ...` fields,
  the panel's checks), `/cc-profile-mark`, `/cc-profile-unmark`, `/cc-configs`, `/cc-restart-pending`,
  `/cc-restore-defaults` (`check`, then `confirm`), `/cc-hud`, `/cc-toast`, `/cc-warn` and `/cc-warn-clear`.
- **Require whitelist to join**: a bar in Players when the Whitelisted filter is chosen, and
  `/cc-whitelist-require <on|off>`. It is config.json `RequireJoinPermission` (live), needs the whitelist right and is
  recorded and rolled back like any Server Configs key.
- **Set as only group**: in **+ Player action** and as `/cc-group set <player> <group>`. Takes the player out of every
  other group and puts them in the one picked; admins only, nobody drops their own operator group, and each group
  added or removed is its own History line.
- **Send message** in the Automation tab: a toast, warning bar or clearing it, to everyone, the admins or one online
  player, the same as `/cc-toast`, `/cc-warn` and `/cc-warn-clear`.
- **Hide the whole HUD** at the top of Player Prefs -> ControlCore: HUD, showing whether your HUD is hidden now (same
  as `/cc-hud`).
- **API 2.4.0** (additive; mods built for 2.0.0 and later keep working): mods can do everything the panel and the
  commands do. New sections `permissions()`, `mods()`, `history()`, `snapshots()`, `profiles()`, `health()`,
  `rules()`, `players()` and `defaults()`; `settings()` also reads and writes `config.json` (`server:<key>`) and world
  keys (`world:<world>.<key>`) and lists them with `serverConfigs()` and `worlds()`; `keymaps()` gained custom binds
  (`customBinds`, `findCustom`, `addCustom`, `removeCustom`) and game action modes (`gameActionMode`,
  `setGameActionMode`); `controlPanel().openForMod(player, modId)`; `notifications()` gained `toastAdmins`,
  `warningAdmins` and `clearWarningAdmins`. Each section acts with full rights by default
  (History: "a mod"), or with exactly a player's panel rights through `actingFor(playerId)` (History: that player).
  `players().inventory` and `players().recentChat` return data (`Inventory(readable, items)` with `InventoryItem(section, slot, itemId, amount)`,
  `ChatLine(time, player, playerName, text)`), not translated panel lines.
  See the wiki page Server management API.
- `/cc-profile-preview <profile>`: what switching to a profile, built-ins included, would change (the panel's
  Switch to... preview). `/cc-players [--filter=] [--search=]`: the Players list with the panel's filters.
  `/cc-history --kind=<kind>`: the History tab's kind dropdown.
- `docs/parity.md`: every operation mapped to its panel place, command and API method, kept in sync by a test.

### Changed
- The panel's **Restore defaults** button now runs through the same service as `/cc-restore-defaults`.
- Words you type after a command are now always required arguments, because Hytale only accepts optional ones as
  `--name=value`: the whitelist is `/cc-whitelist` (list), `/cc-whitelist-add <player>`, `/cc-whitelist-remove
  <player>` and `/cc-whitelist-require <on|off>`, and `/cc-mod-on|off <mod> <check|all>`. Optional arguments are shown
  as `--name=` everywhere (`/cc-configs [--world=] [--search=]`, `/cc-restore-defaults ... [--search=]`), and a test
  keeps the wiki that way.
- `--search=` in `/cc-configs`, `/cc-restore-defaults` and the defaults API is the panel's search (every word,
  `name:`/`id:`/`is:changed` prefixes, `-word`; on the command line one word, as Hytale splits at spaces), so all
  three pick the same rows, the extra keys of a key row included. The panel's search no longer matches the
  "Default: ..." text under each row; use `default:` for that.

### Fixed
- An unreadable data file (for example a typo in `SettingValues.json`) is now moved aside as `<file>.broken-<time>` instead of being overwritten with empty data on the next save. A data file that can't be opened at all (locked, no
  access), or one that can't be moved aside, is left untouched and nothing is saved over it until the next start; changes to its permission rules,
  custom key binds or automation rules are refused with "The change was not saved" instead of looking saved.
- Someone who loses admin while the panel is open can no longer change permission rules or turn mods on or off from it.
- Snapshot and profile restores by non-admins skip settings they may not change, and the preview hides settings they may not see.
- Two admins saving automation rules at the same time no longer lose one of them.
- The History tab no longer slows the server down when the history is long.
- Joining and leaving no longer rewrites the whole player data file each time; it is saved every 5 minutes and at shutdown.
- A player who leaves and comes back no longer keeps stale held keys, which could stop "stand still + key" binds from firing.
- Restoring a snapshot's players part (preferences and binds of every player) is admin-only; a non-admin restore no
  longer rewrites an admin's preferences.
- Requiring the whitelist also follows `RequireJoinPermission`'s own edit rule, not only the whitelist node.
- Acting for a non-admin, the API no longer returns mod config files, pending restarts or custom binds they can't use,
  and History shows mod names only for mods the viewer may see.
- `/cc-warn-clear` says when there was nothing to clear and when a warning for everyone is still shown; toasts and
  warnings refuse texts over the 200 characters the HUD shows, and a toast or warning with no text after `Title|` or
  `warning:` (saying so). Automation toast and warning actions are held to the same 200 characters, before
  placeholders are filled, instead of being cut when shown, and one with no text after its style or `Title|` says so
  the same way.
- History leaves out mod changes for players who can't see that mod (hidden from players), and setting, config.json
  and world changes for players with no view right on that setting, in the panel, `/cc-history` and the API. The
  panel's newest rows and count are taken after that, and rolling back a change you can't see says it doesn't exist.
- `/cc-rule-add` and `/cc-rule-edit` with an unknown or missing `when=` list the triggers; rule ids and group names
  match ignoring case.
- Turning a mod on when a mod it needs can't be turned on here now says "{name} needs {other}" instead of the
  turning-off message.

## 0.19.0 - 2026-10-29

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.5. The API for other mods
is now **2.3.0** (new: numpad keys, `Key.HOLDS`, `KeyCombo.write`); mods built for 2.0.0 and later keep working.
No migration needed; **Bans** in Server Configs is now part of **Players**.

- Built and tested on Hytale server 0.7.5; 0.7.2 to 0.7.4 are still supported. 0.7.5 only tightens network packet
  checks and updates translations; nothing ControlCore uses changed.

### Added
- **Players** (Server Configs -> Players, replaces Bans): everyone who has played here, is online or is banned, with
  head, name, UUID, an Online / Offline / Banned badge and a status line (world, game mode, ping and playtime, or when
  they were last seen). Filter Everyone / Online / Offline / Banned and search by name or UUID.
- Buttons per player: **Game mode** (Adventure <-> Creative), **Teleport to**, **Bring**, **Kick** (press twice, the
  reason field is the message), **Ban** and **Unban**. Players get a toast when an admin changes their game mode or
  brings them.
- Game mode changes and kicks are recorded in History under the new **Players** filter; game mode changes can be
  rolled back.
- **+ Player action** form (opens and closes like the bind form): ban, unban, kick, add to or remove from the
  **whitelist**, make or remove **operators**, add players to or remove them from **Hytale permission groups**, and give
  or take a group's **permission nodes** (the form lists the group's own permissions). Rows show **Whitelist** and
  **Operator** badges and the player's groups; filters **Whitelisted** and **Operators**. All of it is in History and
  can be rolled back. Operators and groups are admin-only.
- **Mute** (for a length, kept after restarts) and **Freeze** (until unfrozen, also after leaving and joining again) in the form, with
  **Muted** and **Frozen** badges, toasts for the player, and History with rollback.
- **Details** page per player (**< Back** returns): status, groups, whitelist, first join, ban, mute, freeze, their
  recent messages and, while online, their inventory. **Recent chat** shows the last 50 messages (memory only).
- New permission nodes: `ofatech.controlcore.players` (see the list), `.players.gamemode`, `.players.teleport`,
  `.players.kick`, `.players.whitelist`, `.players.mute`, `.players.freeze` and `.players.inventory`.
- **Admins are protected:** a moderator with only these nodes can't kick, mute, freeze, bring, ban or take off the whitelist an admin; only admins can.
- New filters **Muted** and **Frozen**; what you type in **+ Player action** is kept while the list updates.
  `ofatech.controlcore.bans` still covers bans.
- **Detect key** on every key row and in the **New bind** form: press it, then press the key. Two ways, chosen in
  **Mod Settings -> ControlCore: Keymaps**: **From the game** (default; the panel closes, a toast asks for the key, the
  server takes the next game action you send) or a **Capture screen** that reads any key, numpad included (with **Show every keyboard key in key lists** off, it
  only accepts keys the server can hear and asks for another one otherwise). The panel
  comes back on the same tab with the key saved or filled in.
- **Show every keyboard key in key lists** (off by default): the Key dropdown lists the whole keyboard; keys the server
  can't hear yet are marked, and binds on them explain how to make them work (give the key a game action in Hytale's
  Controls and use Detect key).
- Binds saved from the **New bind** form now keep keys the dropdowns can't show instead of losing them.
- **Keys work in singleplayer worlds** (and player-hosted ones): binds, Ctrl+F for `/prefs` and the input probe did
  nothing there before.
- **API 2.3.0:** new `Key` constants for the numpad (`NUMPAD_0`-`NUMPAD_9`, `NUMPAD_DIVIDE`, `NUMPAD_MULTIPLY`,
  `NUMPAD_MINUS`, `NUMPAD_PLUS`, `NUMPAD_ENTER`, `NUMPAD_PERIOD`) and `NUM_LOCK`, `PRINT_SCREEN`, `SCROLL_LOCK`, `PAUSE`,
  `MENU`; `Key.HOLDS` (the keys that can be held: Ctrl, Alt, Shift); `KeyCombo.write(input)` writes a key the way
  `KeyCombo.parse` reads it back (digits as `1`-`9`/`0`, everything else by name, for example `NUMPAD_DIVIDE`).
  `KeyCombo.toString()` now writes keys like `NUM_LOCK` by name instead of `NUM LOCK`. Mods built for 2.0.0 to 2.2.0
  keep working.

## 0.18.0 - 2026-10-27

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. The API for other mods
is now **2.2.0** (new: toasts and warning bars); mods built for 2.0.0 and 2.1.0 keep working. No migration needed.

### Added
- **Toasts and warning bars:** small timed messages (up to three stacked) and warning bars such as "Restart in 10
  minutes". Each player picks the toast corner (top right by default, top left, bottom right, or Hytale's own
  notifications) and the warning place (under the compass by default, or above the hotbar) in `/prefs`, and can turn
  them off like any other HUD part. Warnings for everyone also reach players who join later.
- **HUD by situation:** one rule per line in Mod Settings -> ControlCore: HUD, for example `compass hide world:lobby`,
  `chat hide combat` or `hotbar show mode:creative`. Rules follow the player's world, game mode and combat state live.
- **Automation:** new triggers *A player enters combat* / *leaves combat*, and new actions *Toast for the player /
  everyone*, *Warning bar for everyone* (`text | minutes`) and *Remove a warning bar*. Toasts and warnings accept a
  level prefix: `success:`, `warning:` or `error:`.
- **Mods tab:** a **Details** view per mod (what it requires, can use, is needed by, and its Hytale versions, each with
  a status badge; names open that mod's details) and a **Config files** view, both with **< Back**.
- **API 2.2.0:** `notifications().toast(...)`, `toastAll(...)`, `warning(...)`, `warningAll(...)`, `clearWarning(...)`
  and `clearWarningAll(...)`, with `ToastLevel`. Mods built for 2.0.0 and 2.1.0 keep working.

### Changed
- The Mods list no longer shows requirements as a line of text; they moved to **Details**.

## 0.17.0 - 2026-10-27

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. API unchanged (2.1.0).
No migration needed.

### Added
- **Mod dependencies in the Mods tab:** each mod shows what it requires, what it can optionally use and which Hytale
  versions it is made for. Badges **Missing**, **Wrong version** and **Needed by**, a red line explaining the
  problem, and a **Has problems** filter.
- **Turning mods off and on follows dependencies:** turning off a mod that others need asks first and turns them off
  too; turning one on offers to turn on what it needs. Commands, snapshots, profiles and rollbacks do the same.
- The per-action **game action** choice (server setting / keep / replace) is now recorded in History, can be rolled
  back, and is saved in snapshots (Keys part).

### Changed
- The **Bans** list updates by itself while it's open.
- The world **Status** line is translated.
- History → Changes: a **Delete:** label before the clear dropdown.

## 0.16.0 - 2026-10-25

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. The API for other mods
is now **2.1.0** (new: notifications, scheduler, sessions, actions); mods built for 2.0.0 keep working. No
migration needed; `AutomationRules.json` is created when the first rule is saved.

### Added
- **Automation tab** (9th tab, admins): rules that run on their own. **When** a player joins, joins for the first
  time, leaves or enters a world; every X minutes; every day at a time; a world's TPS drops below a value; players
  online reach a number; the server becomes empty; a setting changes; or a mod's trigger fires. **If** (optional) the
  player has or lacks a permission, is in a world, players online are between two numbers, or the time is between
  two times. **Then** message the player, everyone or admins; show a title; run a command as the server or the
  player; switch to a profile; change a setting; or run a mod's action. Up to 8 actions per rule, run in the order
  you set with **+ Add action**, **Up**, **Down** and **-**. **Cron schedules** (`0 20 * * FRI`) with the next run
  shown in the list. Placeholders
  (`{player}`, `{world}`, `{online}`, `{max}`, `{tps}`, `{time}`, `{rule}`), a cooldown, an on/off switch per rule,
  **Test** to run it once, and **Remove** with a second click. Changes rules make are recorded in History as
  "automation". Commands: `/cc-rules`, `/cc-rule-toggle`, `/cc-rule-test`, `/cc-rule-remove`. The server setting
  `controlcore:automation-enabled` stops every rule at once.
- A rule that messages "the player" can't be saved with a trigger that has no player (a timer, for example).
- **API 2.1.0 for mods:** `api.notifications()` (messages, titles, admins), `api.scheduler()` (later, every, daily at
  a time), `api.sessions()` (first join, last seen, playtime, current world) and `api.actions()` (offer actions to
  rules and fire your own triggers). Mods built for 2.0.0 keep working.

### Changed
- Tabs are narrower (139) with a slightly smaller font so nine fit.

### Fixed
- "Permissões" was missing its accent on the Portuguese tab.

## 0.15.0 - 2026-10-25

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. The API for other mods
is unchanged (**2.0.0**); mods built for 0.10.0 keep working. No migration needed; new files (`ActiveProfile.json`,
`diagnostics/`) are created when first used.

### Added
- **Profiles** (History -> **Profiles**): whole setups you switch to. Four are built in: **Vanilla** (every
  `config.json` key, world setting and mod setting back to its default), **PvP**, **Creative / Build** and
  **Event / Lobby**. Any snapshot can be marked **Use as profile**. Switching shows what will change first and saves
  the current state as `before-<name>`; the panel shows the active profile and how many values changed since it was
  applied. Commands: `/cc-profiles` and `/cc-profile <id>` (`@vanilla`, `@pvp`, `@creative`, `@event` or a
  snapshot's name).
- **Health tab** (8th tab, admins): Hytale, ControlCore and Java versions, uptime, players, memory, CPU, every
  world's players, chunks, TPS target and tick time (with a warning when a world runs behind), mods that failed to
  load and ControlCore's latest warnings and errors. **Write report** and `/cc-diagnostics` save a text file in
  `diagnostics/` with passwords, tokens and IP addresses removed, for bug reports.
- **Restore defaults** on every tab that edits values (Server Configs and Worlds, Mod Settings, Player Prefs, both
  Keymaps views, Permissions): puts the rows shown back to their default, so a search or legend filter narrows it,
  for example to one mod. Press twice; on server-wide tabs a `before-defaults` snapshot is saved first.
- **Clearing old data:** History -> Changes can delete changes older than 7, 30 or 90 days, or all of them
  (`/cc-history-clear <days|all>`); Snapshots has **Delete all snapshots**, which keeps snapshots used as profiles
  (`/cc-snapshots-clear`). Both ask for a second click and are for admins only.

## 0.14.0 - 2026-10-25

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. The API for other mods
is unchanged (**2.0.0**); mods built for 0.10.0 keep working. Nothing on disk needs migrating; new files
(`KeyGameActions.json`) are created on first use.

### Added
- **Worlds in Server Configs:** a **config.json | Worlds** switch and a world dropdown. Each world has its own
  settings, applied at once: PvP, fall damage, time paused, compass, objective markers, NPC spawning, spawn markers,
  freeze all NPCs, ticking, block ticking, unloading chunks, saving players and chunks, and game mode. Seed, gameplay
  config and storage are shown read-only. A **Status** line shows players, loaded chunks and TPS. Ids are
  `world:<world>.<key>`, for example `/cc-set world:default.is-pvp-enabled true`.
- **Performance:** ticks per second per world (kept after a restart), chunk loading limits per player
  (`controlcore:chunk-sections-per-second`, `controlcore:chunk-sections-per-tick`, 0 keeps Hytale's limits) and
  **Pause empty worlds** (`controlcore:pause-empty-worlds`, off by default): worlds nobody is in stop updating and
  resume when a player arrives.
- **Player speed and jump:** `controlcore:player-speed` and `controlcore:player-jump` (10-500 %, default 100), with an
  optional override per world. Re-applied on join, world change and game-mode change.
- World changes are recorded in **History** (also when made with Hytale's own `/world` commands) and snapshots have a
  new **Worlds** part (`--parts=worlds`).
- A key bind without a key now says so: "It has no key yet, so it never runs".
- **Bans** (Server Configs -> Bans, admins or `ofatech.controlcore.bans`): the list from `bans.json` with who banned
  whom (with each player's head, or a coloured initial until it loads), when, for how long and why, an **Unban** button (press twice), and a form to ban a player by name or UUID,
  online or not (it must be a real Hytale account), permanently or for 1 hour, 1 day, 7 days or 30 days, with a reason. Commands: `/cc-bans`,
  `/cc-ban <player> <length> <reason>` (length like `permanent`, `30m`, `12h`, `7d`, `2w`; reason `-` for none) and
  `/cc-unban <player>`. Bans and unbans are recorded in History and can be rolled back; bans made with Hytale's own
  `/ban` and `/unban` are recorded too.
- New setting **Show player heads** (`controlcore:player-heads`, on): the heads come from hyvatar.io, which gets the player names; off shows only initials.
- Banned players are listed with their name and UUID. The name comes from Hytale itself: the player if online, else Hytale's own save of that player (`universe/players`), else Hytale's account service, the same lookup Hytale's `/ban` uses.
- History has two more filters: **Worlds** and **Bans** (config.json no longer lists world changes).
- **Game action per key action:** in Keymaps → Server defaults each action has a dropdown, *Game action: server setting / keep / replace*. *Keep* and *Replace* win over the server-wide "Bound keys keep their game action" setting for that action. Also `/cc-key-game-action <id> <server|keep|replace>`; saved in `KeyGameActions.json`.

### Changed
- The control panel is bigger: 1320 wide instead of 1120, every list 150 px taller, wider tabs.
- Ticks per second explains that the game keeps its normal speed; lower values update in bigger steps and use
  less CPU.

### Fixed
- The world's **Status** line updates right after a world setting such as Ticks per second is saved.
- Snapshot lists showed `controlcore.snapshots.part.worlds` instead of "worlds".
- Headings with one row say "1 setting" instead of "1 settings".
- Bans made from the console are written the way Hytale's own `/ban` writes them (with the console as the banner), so Hytale reads them after a restart.
- Pressing the tab that is already open left the game on "Loading..."; every click now gets an answer.
- The dev server's change history was shipped inside the 0.13.0 jar (`history/2026-10.jsonl`, harmless test entries);
  runtime folders are now kept out of the jar.

## 0.13.0 - 2026-10-24

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. The API for other mods
is unchanged (**2.0.0**); mods built for 0.10.0 keep working. New data folders `history/` and `snapshots/` are
created on first use; nothing needs migrating.

### Added
- **Change history.** Every server-wide change is recorded: `config.json` keys, mod settings, the server's keys,
  custom binds, permission rules and mods turned on or off. Each entry says who made it (player, console or a mod),
  when, from where (panel, command, mod or rollback), the old and new value, and whether it needs a restart.
  Players' own preferences and keys are not recorded.
- **History tab** (7th tab): newest first, with a filter by kind and a search (name, who, value or `#number`).
  **Roll back** puts back the value a change replaced; the rollback is recorded too. Server-wide rows with changes
  get a **History** button that opens the tab filtered to them.
- `/cc-history [--filter=text]` lists the latest 10 changes; `/cc-rollback <number>` rolls one back.
- New nodes `ofatech.controlcore.history` (see the history) and `ofatech.controlcore.history.rollback` (roll back);
  ControlCore admins have both. Rolling back a setting still checks that you may change it.
- **Snapshots.** Save the server's setup under a name and restore it later: `config.json`, mod settings (all mods
  or one), the server's keys and custom binds, permission rules, mods on/off and, if you tick it, every player's
  preferences and keys. Restoring first shows each difference (`old -> new`); **Save current state, then restore**
  keeps a `before-<name>` snapshot. Restores are recorded in History as "snapshot". Each snapshot is one JSON file in
  `mods/OFATech_ControlCore/snapshots/`, so a setup like `pvp-weekend` can be copied to another server.
  In the panel: History → **Snapshots**. Commands: `/cc-snapshot-save <name> [--parts=...]`, `/cc-snapshots`,
  `/cc-snapshot-diff <name>`, `/cc-snapshot-restore <name>`, `/cc-snapshot-restore-safe <name>`, `/cc-snapshot-delete <name>`.
  Admins only, or the node `ofatech.controlcore.snapshots`.
- New server setting `controlcore:history-days` (default 90): how long history is kept. It is stored as one file per
  month in `mods/OFATech_ControlCore/history/`; older months are deleted.

### Fixed
- The "Permissions" start-tab option was missing its accent in Portuguese.
- `config.json` changes made outside ControlCore (Hytale's `/maxplayers`, `/maxviewradius`, ...) are noticed within
  5 seconds: open panels update and History records them as "outside ControlCore".
- HUD parts a player hid (or a server rule hides) stay hidden after a game-mode change.
- Command replies in the server console and log use `-` instead of `·`, which the log file showed as `�`.

## 0.12.0 - 2026-10-24

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. The API for other mods
is unchanged (**2.0.0**); mods built for 0.10.0 keep working. The control panel has a new look; nothing on disk
changes, so updating needs no migration.

### Changed
- **New look for the control panel.** The panel is wider (1120), the selected tab has a gold edge, and every
  setting row follows one layout: state mark, name, control, then Undo, Default and Save.
- **State marks and legend:** each row shows whether it is changed, on its default, not saved yet, has an error,
  needs a restart or is locked. A **Legend** column on the right counts each state and filters the list with one
  click; the counts follow the search.
- **Feedback where you look:** errors appear under the row they belong to ("'abc' is not a whole number from 1 to
  32."), save messages in the footer, and a restart banner at the top of every tab.
- **Undo** after a change puts back the previous value.
- **Keys are picked, not typed:** each key row has two dropdowns, a key to hold (Ctrl, Alt, Shift, Space, standing
  still) and a main key, listing only keys the server can detect. Combinations the dropdowns can't show are kept
  and shown as "Custom". The **New bind** form folds away and uses the same dropdowns.
- **Mods tab badges:** Code and Assets as coloured badges, plus Off, Failed, restart and Hytale badges.
- **Bound keys keep their game action** (new server setting `controlcore:keys-keep-game-action`, on by default):
  F still opens doors and also runs its binds. Turn it off to let binds replace the key's own action.
- Row descriptions say the default in plain words instead of the type and id; Server defaults / My keys is a
  two-part switch.

### Fixed
- "Permissões" was missing its accent in Portuguese.

### Removed
- The UI test screen `/cc-key-probe ui` used while building the new look.

## 0.11.0 - 2026-10-22

Beta. Requires Hytale server 0.7.2 or newer 0.7.x (`>=0.7.2 <0.8.0`), tested on 0.7.4. The API for other mods
is unchanged (**2.0.0**); mods built for 0.10.0 keep working.

### Added
- Works with [CustomInventory](https://github.com/SupremoSama/Hytale-CustomInventory): when it is installed, its
  inventory screen gets a **ControlCore** button that opens the admin panel (admins) or `/prefs` (everyone else).
- **Permissions tab** (admins): see and change who may see and change each setting, `config.json` key, category
  or mod, with the rule that decides it today. Everything `/cc-perm`, `/cc-perms` and `/cc-perm-check` do.
- **Debug buttons** in Keymaps → Server defaults for players with the debug permission: input probe on/off and
  the key test screen.
- [Wiki](https://github.com/OFA-Tech/ControlCore-HytaleMod/wiki) for server owners, players and mod authors, kept in
  `wiki/` and published by `.github/workflows/wiki.yml`.
- `/cc-get`, `/cc-set` and `/cc-reset` also work on `config.json` keys (`server:motd`, ...), with the same checks
  as the panel; they say when a change only applies after a restart.

### Changed
- `/cc-input-probe` replies in the player's language.
- Built and tested on Hytale server 0.7.4; 0.7.2 and 0.7.3 are still supported (`>=0.7.2 <0.8.0`). The new
  `config.json` key `SentryDsn` (crash reporting, added in 0.7.3) appears read-only in Server Configs.

## 0.10.0 - 2026-10-21

Beta. Requires Hytale server 0.7.2 (`>=0.7.2 <0.8.0`). The API for other mods is now **2.0.0**
(`ControlCoreApi.VERSION`): mods built against 0.9.0 must create settings with
`SettingDefinition.server(modId, key, type, default)` / `player(modId, key, type, default)` instead of
`server("modid:key", ...)`. Saved values, setting ids and commands are unchanged; nothing on a server needs
migrating.

### Added
- **Mods tab** for everyone (`/open-admin-config` and `/prefs`): every mod and asset pack with logo, version,
  authors, description, website and badges (asset pack, off, failed, on/off after restart). Search plus a filter
  (mods, running, turned off, with settings or keys, with assets, everything incl. Hytale's own, hidden by default).
  **Settings** / **Keys** buttons jump to that mod's rows. Admins can turn mods on or off from the next start
  (saved in `config.json` `Mods`; ControlCore and Hytale's own can't be turned off) and read a mod's JSON config
  files (read-only). Pending mod changes join the restart reminder.
- **Mod logos** compatible with Better Modlist and MAC: `Common/UI/Custom/<Group>_<Name>.png` in the mod's assets.
- `/cc-config <mod>` opens the panel on one mod's settings; `/cc-mods` lists mods in chat/console.
- Setting `controlcore:mods-hidden`: mods players don't see in the Mods tab.
- Setting types `SettingType.color()` (colour picker plus hex field, `#rrggbb`) and
  `SettingType.textList(maxItems, maxItemLength)` (items with Add/Remove). New setting `controlcore:welcome-message-color`, shown in the welcome message's row.
  `SettingDefinition.coloredBy(id)` puts a colour setting in a text setting's row (one line, one Save and Default).
- **Sliders:** whole-number and decimal settings with a range show a slider next to the text field (the server's
  config included). Dragging shows the value in the field; letting go saves it. Ranges wider than 1,000,000 keep
  only the field.
- **HUD preferences:** players turn the game's HUD parts on and off in `/prefs` (`controlcore:hud.<part>`); admins
  set a rule per part (`controlcore:hud-rule.<part>`: players choose, hidden until turned on, always hidden, always
  shown).
- **Hide the whole HUD** with the key action `controlcore:toggle-hud` (bind it in Keymaps).
- **HUD API** (`ControlCoreApi.huds()`, `HudElement`): mods register their HUD and get `onShow` / `onHide`;
  ControlCore stores each player's choice and applies it on join.

### Changed
- **Breaking (API 2.0.0):** settings are created like key actions, from a mod id and a key:
  `SettingDefinition.server("homes", "max-homes", type, default)` (id `homes:max-homes`). The single
  `server("homes:max-homes", ...)` form is removed.
- Headings in the panel and `/cc-settings` are `<mod name>: <category>`, or just the mod name when a setting
  has no category. The mod name is the mod id capitalised (`my-mod` -> `My Mod`) unless a mod sets one with
  `SettingsApi.setModName`; key actions use the same names. ControlCore's own settings are under "ControlCore",
  admins' own binds under "Custom binds". `inCategory` is now only the group inside the mod.

### Removed
- HyUI support (optional dependency `Ellie:HyUI`, its HTML panel and the old HTML layouts). HyUI was never
  compatible with Hytale 0.7, and its panel lacked everything added since; the built-in panel is always used.

### Fixed
- Saving a text or number setting in the panel (or a change made elsewhere while the panel was open) no
  longer loops until the server stops the page; this was never in a release.
- Colour pickers read and set their `Color` property (setting `Value` disconnected the client).
- Mod logos set from the server use paths relative to `Common/UI/Custom/`.

## 0.9.0 - 2026-10-20

First public release (beta). Requires Hytale server 0.7.2 (`>=0.7.2 <0.8.0`); the API for other mods is
version 1.5.0 (`ControlCoreApi.VERSION`).

### Changed
- Rebuilt on the OFA-Tech Hytale mod template: `com.azuredoom.hytale-tools` 1.0.51 instead of
  ScaffoldIt, Gradle 9.8.1, Java 25, Hytale server 0.7.2 (`>=0.7.2 <0.8.0`).
- Plugin id is now `OFATech:ControlCore` (was `net.ofatech:ControlCore`); entry point
  `net.ofatech.controlcore.Main`.
- Code reorganised into `api` / `domain` / `application` / `infrastructure`. Hytale is only used in
  `infrastructure/platforms/hytale`, HyUI only in `infrastructure/platforms/hyui`.
- HyUI is no longer bundled: it is an optional dependency installed next to ControlCore.
- `/open-admin-config` now requires the `<base permission>.admin` node.

### Added
- **Empty-hand keys** (server setting `controlcore:empty-hand-keys`, on by default): right click, abilities 1, 2
  and 4 and dodge now reach the server with an empty hand (or a plain block or item), so they can be bound;
  they still do nothing unless bound. New game actions `ability_4` and `dodge`. Turning it off restores the
  game's own empty-hand interactions at once.
- **Restart reminder:** Server Configs lists the keys changed since the server started that only apply after a
  restart (a key changed back drops off), and admins get the same note in chat when they join.
- **Translations** (API 1.5.0): the panel, command replies, errors and command help are shown in each
  player's game language: English, Brazilian Portuguese and Spanish. Missing texts fall back to English. Mods translate their own setting and key texts with
  `Text.key(key, fallback)` and their own `Server/Languages/<language>/<file>.lang` files.
- **Permissions per setting** (API 1.4.0): mods set who may see and who may change a setting
  (`.viewPermission`, `.editPermission`, `.permission`) or a whole category (`setCategoryPermission`);
  admins override them per setting, category or mod with `/cc-perm` (saved in `SettingPermissions.json`)
  and list them with `/cc-perms` and check one setting with `/cc-perm-check <id>`. Players who may only see a setting get it read-only; hidden ones are
  left out of the panel and commands. Applies to the server config too (`mod:server`).
- `/open-admin-config`, `/cc-settings`, `/cc-get`, `/cc-set` and `/cc-reset` no longer need a command
  permission: they show and change only what the player may (admins still see everything).
- **Search** in every control panel list (Server Configs, Mod Settings, Player Prefs, both Keymaps views):
  words match the name, id, mod id, category, value, default or description (all must match; `ctrl+f`
  finds `CTRL + F`). Prefixes `name:`, `id:`, `mod:`, `cat:`, `key:`/`value:`, `default:`, `desc:`,
  `is:changed`/`is:default`, and `-` to exclude. A dropdown left of each search box (default All) limits words to
  one field or shows only changed or default values; a second dropdown picks how text is compared (Contains,
  Equals, Starts with, Ends with, or their "Doesn't …" opposites; Equals/Starts/Ends compare the whole text).
  The search is kept while the panel is open.
- **Key actions** (API 1.3.0, `ControlCoreApi.keymaps()`): mods register `KeyAction.of(modId, action)`
  with a display name, a command and/or `onPress` code and default keys (`Key` and `GameAction`
  combinations). ControlCore detects them while players play (Q, E, R, F, O, 1-9, mouse buttons, Alt tap,
  with Ctrl/Alt/Shift/Space held), cancels the key's game action, and runs the command as the player on a
  virtual thread. Players rebind in the **Keymaps** tab (now also in `/prefs`) or with `/cc-keys`,
  `/cc-bind`, `/cc-bind-reset`; admins use `/cc-bind-server` and `/cc-bind-server-reset`. Keys Hytale
  does not report are kept and marked not available. ControlCore registers `controlcore:open-preferences`
  (`CTRL + F`).
- Key actions can run as the server console (`.runAsServer()`) and be limited to a permission
  (`.permission(node)`); server-run actions without one need `<base>.keys.server`. Players only see and
  trigger actions they may use.
- Admins create their own key binds without a mod: `/cc-keybind-add`, `/cc-keybind-add-server`,
  `/cc-keybind-remove`, `/cc-keybind-list` and a form in the admin panel's Keymaps tab with Edit and Remove
  on each bind (saved in `CustomKeyBinds.json`). Adding a name again replaces it; quotes around the
  command are dropped.
- The admin panel's Keymaps tab switches between **Server defaults** (the keys everyone gets; Default goes back
  to the mod's) and **My keys** (only yours; Default goes back to the server's). Open panels follow changes.
- `/cc-input-probe` and `/cc-key-probe input` (debug tools, `<base>.debug`; operators have it): show what the
  client reports for each key.
- **Server Configs** tab lists every key of the server's `config.json`, read from Hytale's config
  definition: live keys (name, MOTD, max players, max view radius, connection timeouts, require join
  permission) apply at once, restart keys (world defaults, rate limit, backup, update, world map) apply
  after a restart, everything else is read-only. Save and Default (the value of a fresh server);
  changes are saved to `config.json` straight away and published as `ServerConfigChanged`.
- API 1.2.0: `SettingSnapshot.access()` (`SettingAccess`: editable, applies after restart, read-only).
- `/prefs`: any player opens the panel on their own preferences (no admin tabs); works even when the
  admin panel is disabled. API 1.2.0: `ControlPanelRequest.PLAYER_PREFERENCES`,
  `SettingsEditor.onAnyChange`.
- Open control panels update when a setting is changed elsewhere (another admin, `/cc-set`, another mod)
  and say "Changed elsewhere: …".
- Control panel **Mod Settings** tab (every registered server setting) and a real **Player Prefs** tab
  (your own preferences): text fields with Save, check boxes and dropdowns that save immediately, and a
  Default button per row.
- Settings `controlcore:welcome-message` (join message, `{player}` placeholder),
  `controlcore:show-welcome-message` and `controlcore:panel-start-tab` (per player).
- `ControlPanelView.open` now receives `ControlPanelContent` (server config, settings, start tab).
- Shared settings registry (`ControlCoreApi.settings()`, API 1.1.0): mods register typed settings
  (`bool`, `integer`, `decimal`, `text`, `choice`) with server or player scope; values are validated,
  stored in `SettingValues.json` / `players.json` and reported through `SettingChanged`.
- Commands `/cc-settings`, `/cc-get`, `/cc-set`, `/cc-reset` (`<base>.settings`) and `/cc-prefs`,
  `/cc-pref`, `/cc-pref-reset` (players, their own preferences).
- `controlcore:control-panel-enabled` setting: `ControlPanelEnabled` in `Settings.json` is now its
  default, and `/cc-set` changes it without a restart.
- Built-in control panel with native Hytale UI (`Pages/ControlCore/ControlPanel.ui`) showing the current
  server config; used whenever HyUI is missing or incompatible (HyUI 0.9.8 crashes worlds on 0.7).
- `ControlCoreApi` / `ControlPanelApi` for other mods; `Result` / `Error` for expected failures.
- `Settings.json` with `ControlPanelEnabled`.
- ArchUnit architecture tests, runtime and feature tests with fakes, Spotless, build workflow.

### Removed
- The template's example join message (`ExampleEvent`), avaje-inject, the reflective `ModComponentScanner`,
  unused `*Extensions` helpers and the unused `config/TemplatePlugin/config.json`.
