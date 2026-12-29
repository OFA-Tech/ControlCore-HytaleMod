# Public API

The latest release is ControlCore 0.29.0 (API 2.25.0). API 2.26.0 (ControlCore 0.30.0) and API 2.27.0 (0.31.0) are not released yet.

Step-by-step guides with examples are in the [wiki](https://github.com/OFA-Tech/ControlCore-HytaleMod/wiki/Mod-Author-Quick-Start); this page is the compact reference.

Other mods use ControlCore through the interfaces in `net.ofatech.controlcore.api`. The services
implement them directly; there are no copies or adapters. Signatures use plain Java and `domain`
types (`Result`, `Error`, `PlayerId`, `PlayerInfo`, `ControlPanelRequest`, events), never Hytale
types, so the API survives Hytale updates.

| Type | Purpose |
|---|---|
| `ControlCoreApi` | entry point: `get()`, `find()`, `apiVersion()`, `controlPanel()`, `events()`, `settings()`, `keymaps()` (1.3.0); setting permissions (1.4.0); translations (1.5.0); `server(modId, key, ...)`, mod names and `huds()` (2.0.0) |
| `GuideApi` (2.16.0) | the Guide: `register(modId, chapter)` adds chapters and entries, `unlock(player, key)` / `lock(..)` tell ControlCore what a player has found, `open(player, entryId)` shows an entry, `unlocked`, `bookmarks`, `lastRead`, `search`, `actingFor(player)`. See [The Guide](#the-guide-api-2160) |
| `PlayerActsApi` (2.14.0) | "may this player act?": `guard(modId, guard, wayOut)` stops a player from trust-based claim access, commands, travel or private messages; `may(player, act)` |
| `ControlPanelApi` | `isAvailable()`, `open(player, request)` |
| `HubApi` (2.8.0) | the hub every player can open: `open(player, pageId)`, `openPage(player)`, `refresh(player)`, `close(player)` |
| `ThemesApi` (2.8.0) | the looks of ControlCore's pages: `all()`, `of(player)`, `choose(player, id)`, `register(modId, theme)` |
| `ClaimsApi` (2.10.0) | land claims: `at(world, x, z)`, `mayBuild(player, world, x, z)`, `mayBuildWithoutAdminMode(..)` (2.14.0: for machines; a player's admin mode does not count, everything else is as `mayBuild`, so it also answers yes while neither the claims file nor its copy can be read: check `problem()` before a machine changes anything), `mayUse(..)`, `mayUseWithoutTrust(..)` (2.14.0: `mayUse` as if a mod had stopped the player's trust, see [Player checks](#player-checks-may-this-player-act-api-2140)), `create(owner, name, chunk)`, `trust(..)`, `actingFor(player)`. `at` tells any mod the name and owner of the claim at a spot, so a mod can map claims spot by spot. A claim name with a line break or a hidden character is refused, and `trust` refuses a new player once the claim has as many as the server allows |
| `FrequenciesApi` (2.10.0) | frequencies that teleporters, signals and storage share: `create(owner, name, isPublic)`, `mayUse(player, id)`, `find(id)`, `actingFor(player)`. A private one is for its owner and admins: without `actingFor`, never show its name or owner to another player. Save the `id` in a block, not the name. An empty `find` can be temporary (the file may be locked), so never erase a saved id; a locked file is read again after 10 seconds and `FrequencyChanged` is then sent for each frequency |
| `ControlCoreEvents` | `subscribe(eventType, listener)` returning a closable `Subscription`; `publish(event)` sends your own event (2.7.0) |
| `SettingsApi` (1.1.0) | shared settings registry: `register(definition)`, `definitions()`, `snapshot(scope, player)`, `read` / `write` / `reset` by id, `onAnyChange(listener)` (1.2.0) |
| `Setting<T>` | handle returned by `register`: `get()`, `get(player)`, `set(..)`, `reset(..)`, `onChange(listener)` |
| `KeymapsApi` (1.3.0) | key actions: `register(KeyAction)`, `unregister(id)`, `find(id)`, `actions()`, `keysFor(id, player)`, `serverKeys(id)`, `bind` / `resetBind` (a player's own), `bindServer` / `resetServerBind` |

`ControlPanelApi.open` does not check permissions; the calling mod decides who may open the panel. The
request picks the tabs: `ControlPanelRequest.ALL` is the admin panel, `ControlPanelRequest.PLAYER_PREFERENCES`
(1.2.0) only the player's own preferences (and, since 1.3.0, their key bindings), safe for anyone and available even when the admin panel is
disabled. It returns errors such as `ControlPanel.Disabled`, `ControlPanel.PlayerNotFound` and
`ControlPanel.NothingToShow`.

### `actingFor` on every section that needs it (API 2.14.0)

A player the game hides from the acting player looks offline through `actingFor` (`sessions()`, `players()` and the
acts by name, 0.31.0): offline in lists, no world, combat state or recent chat, and acts answer as for someone who is
not on the server. Without `actingFor` nothing is hidden.

`section.actingFor(playerId)` gives the same section with that player's rights, as the same act by command or screen
would have. Rights are checked at each call, not when the handle is made, and the sections you get from an acting
handle (`hub().actingFor(p).pages()` and the rest) act for that player too. "Own" is the acting player. A refused
method that returns nothing does nothing; one that returns `Result` fails with `<Section>.Forbidden`; a refused read
answers empty (`Optional.empty()`, an empty list or `false`). Changes are in History under the acting player.

| Section | With `actingFor(player)` |
|---|---|
| `controlPanel()` | `open`, `openForMod`: own screen; another player's: admins |
| `huds()` | `setHidden`: own, another player's: admins. `register`: admins |
| `notifications()` | every method: admins |
| `sessions()` | own session, world and combat; another's and `online()`: who may see the Players list |
| `themes()` | `choose`: own. `setServerDefault`, `register`, `unregister`: admins |
| `hub()` | `open`, `refresh`, `close`, `openPage`: own; another's: admins |
| `hub().pages()` | `setEnabled`, `setPinned`, `setOrder`, `register`, `unregister`: admins; `visibleTo`, `content`: own or admins |
| `hub().extensions()` | `setEnabled`, `register`, `unregister`: admins |
| `hub().home()` | `visibleTo`: own or admins; `register`, `unregister`: admins |
| `hub().profile()` | `content`: the viewer must be the acting player; `register`, `unregister`: admins |
| `hub().favourites()` | own only |
| `hub().waiting()` | `of`, `answer`: own; `post`, `update`, `withdraw`: admins |
| `hub().tracking()` | `of`, `end`: own; `track`, `update`: admins |
| `hub().later` | own clicks; admins |
| `hub().upcoming()` (2.15.0) | `of`: own; `post`, `withdraw`: admins |
| `guide()` (2.16.0) | `unlocked`, `bookmarks`, `lastRead`, `search`: own (`unlocked` also another player's, for admins; `search` for another player finds nothing); `bookmark`, `unbookmark`, `open`: own; `register`, `unregister`, `unlock`, `lock`: admins |

`scheduler()`, `actions()`, `playerData()` and `blockChanges()` have no `actingFor`: they are the mod's own acts, or
(`blockChanges`) already name who acts through the `BlockActor`.

Translated game events (`PlayerJoined`, `PlayerLeft`), `SettingChanged` and `ServerConfigChanged`
(1.2.0; a server config field such as `server:motd` changed in the control panel) are delivered on the
events bus. `PlayerLeft` can arrive twice for one leave, or without a join, and the player can still show as online while it
is handled.

## Player pictures

`ControlCoreApi.get().avatars().show(viewer, AvatarRequest.of(player, AvatarRequest.Shot.HEAD))` (since API 2.27.0)
sends a picture to the viewer's game and answers with its texture path, relative to `Common/UI/Custom`. `withSize`
picks 64 or 256 pixels, `withAngle` one of eight turns. `Shot.BUST` is the full picture with `x`, `y`, `width` and
`height` naming its upper part; show only that part (`PatchStyle` area). `withLook` gives `GREY` or `SILHOUETTE`; if
that cannot be made, the answer is empty, never the coloured picture. The answer is empty
when `controlcore:player-heads` is off, the
viewer is offline, the player is not known or no place is free: draw an initial. All mods together hold at
most 8 pictures for one viewer, at most 3 of them full bodies or busts, so `close()` each one you stop showing.
The answer may come on another thread. `actingFor(player)` only sends to that
player, unless the player is an admin. Pictures come from hyvatar.io, which gets the player's name and states no rate
limit; they show the skin, not worn armour or a changed race body. Showing a mod's own page with the path is not tried
in game.

## Recoloured pictures (API 2.27.0)

`ControlCoreApi.get().recolour()` gives an item icon, or a block or model texture, a colour the server owner chooses. Call it while your mod is being set up:

```java
RecolourApi recolour = ControlCoreApi.get().recolour();
recolour.colour("mymod:cable", 0xC8552D);
recolour.register("Items/MyMod_Cable.png", "Items/MyMod_CableGrey.png", null, "mymod:cable");
```

- `recolour().colour(name, defaultRgb)` declares a colour. It becomes a server setting of your mod: `default` or one of ControlCore's sixteen colours.
- `recolour().register(target, source, mask, colourNames...)` asks for one picture. The source is turned grey, repeated across the mask and coloured. The mask's grey level names the part: 0, 128 and 255 for the first, second and third colour, the nearest one wins. Without a mask the whole source takes one colour.

Pictures are PNG files named by their path under `Common/`. A source or mask may be at most 256 x 256 pixels and 64 KB, and all mods together may register 512 targets. Ship a placeholder under the target's name; never use one of Hytale's names. Pictures are painted when the server starts, so a changed colour applies after a restart. A refused call is logged with your mod's name. Not yet checked in game.
## Settings registry

A mod registers its settings once and reads them through the returned handle. ControlCore stores the
values, validates input, offers commands and the control panel to change them and reports
changes.

```java
ControlCoreApi.find().ifPresent(api -> {
    Setting<Integer> maxHomes = api.settings()
            .register(SettingDefinition.server("homes", "max-homes", SettingType.integer(1, 50), 3)
                    .named("Max homes")
                    .describedAs("How many homes each player may set")
                    .inCategory("Limits"))                 // heading: "Homes: Limits"
            .value();
    Setting<Boolean> showHints = api.settings()
            .register(SettingDefinition.player("homes", "show-hints", SettingType.bool(), true))
            .value();                                      // heading: "Homes"
    api.settings().setModName("homes", "Home Teleports");  // optional: headings become "Home Teleports: ..."

    int limit = maxHomes.get();                 // server value or default
    boolean hints = showHints.get(playerId);    // this player's value or default
    maxHomes.onChange(event -> log("max homes is now " + event.newValue()));
});
```

- **Ids:** `server(modId, key, ...)` / `player(modId, key, ...)` make the id `modId:key`, like key actions
  (`KeyAction.of(modId, action)`). Both lower case: mod id `[a-z0-9_-]`, key `[a-z0-9_.-]`. The id is used in
  saved values, commands (`/cc-get homes:max-homes`) and search (`mod:homes`). (API 2.0.0; the single
  `"homes:max-homes"` form was removed.)
- **Headings:** settings are listed under `<mod name>: <category>`, or just `<mod name>` without a category.
  The mod name is the mod id capitalised (`my-mod` and `my_mod` become `My Mod`) until you set one with
  `api.settings().setModName(modId, name)` (plain text or a `Text.key`); key actions use the same name.
  `inCategory` is only the group inside your mod.
- **Types:** `SettingType.bool()`, `integer(min, max)`, `decimal(min, max)`, `text(maxLength)`, `color()` (`#rrggbb`, text field plus a colour picker), `textList(maxItems, maxItemLength)` (comma-separated, Add/Remove rows),
  `choice(options...)`. The default must be valid, or `SettingDefinition` throws.
- **Scopes:** `SERVER` (one value, changed by admins) and `PLAYER` (each player's own preference; the
  default applies until they choose).
- **Re-registering** the same id with the same value type and scope (for example after `/plugin reload`)
  replaces the definition and keeps the stored values; another type or scope returns `Settings.Conflict`.
- **Errors:** `Settings.InvalidId`, `Settings.UnknownSetting`, `Settings.InvalidValue`,
  `Settings.WrongScope`, `Settings.Conflict`, `Settings.Forbidden` (may see but not change), `Settings.Disabled`
  (the setting depends on one that is off, API 2.18.0), `Settings.OwnSetting` (a rule on a `controlcore` setting).
- Keep the handle and call `get()` when you need the value; it is a map lookup. A stored value that no
  longer fits the type (say you narrowed a range) falls back to the default with one warning in the log.
- Server values are saved immediately to `SettingValues.json`; player values go to `players.json`
  (key `setting:<id>`), flushed every 5 minutes and at shutdown.

### Layers: a world default with a server default under a player setting (API 2.23.0)

A player setting can opt into layers with `SettingDefinition.player(…).layered()`. The value in force for a
player is, in order: the player's own value, then a value for the world the player is in, then the server default,
then the definition's default. Only `PLAYER` settings can be layered; a `SERVER` setting keeps one value.

```java
Setting<Boolean> showHints = settings
        .register(SettingDefinition.player("homes", "show-hints", SettingType.bool(), true).layered())
        .value();

// The effective value and where it comes from: the player, a world, the server default, or the definition.
LayeredRead read = settings.layers().read(SettingId.of("homes:show-hints"), Optional.of(player), Optional.empty());

// World and server layers are changed with the full rights of the console: a player never writes them.
settings.layers().writeWorld(SettingId.of("homes:show-hints"), "nether", "false");
settings.layers().writeServerDefault(SettingId.of("homes:show-hints"), "true");
settings.layers().resetWorld(SettingId.of("homes:show-hints"), "nether");
settings.layers().resetServerDefault(SettingId.of("homes:show-hints"));
```

A layered change publishes `SettingLayerChanged` and, when the value in force for a player changes, the usual
`SettingChanged`. A stored value that no longer fits the type is skipped to the next layer, logged once, and kept in
the file. A world that is deleted or renamed keeps its value, shown as an unknown world, and can be removed by its
old name (a copy of the file is kept first). World and server layers may only be changed by the server console or
by an admin (`ofatech.controlcore.settings` or `ofatech.controlcore.admin`): holding a setting's edit permission
alone is not enough, and this single check is used by the commands, the screen and History rollback.

`SettingLayerChanged.oldPresent()` and `newPresent()` distinguish an unset layer from a set but empty value.
The existing text accessors still return `""` in either case, and the original constructor remains available.
History shows **Not set** and **(empty)** separately and Undo restores the exact layer state.

The `SETTINGS` part of a snapshot saved by an admin or the console includes the server default and stored world
values for the selected mods, including unloaded worlds. Player overrides still belong to `PLAYERS`. Snapshot diffs
and profile previews show these changes; non-admin actors cannot see or apply them. Restoring an included setting
clears layers absent from the new snapshot; a snapshot or profile saved before layers were supported leaves them
alone. Files use snapshot format 2, which older readers refuse. Restoring a snapshot or profile does not emit
individual `LAYER` History records; `restoreSafe` or switching profiles saves the previous layers in `before-…`.
`defaults().restore(MOD_SETTINGS, …)` removes matching server and world layers for admins without touching
player overrides.

### A setting that needs another one on, and a check against another setting (API 2.18.0)

```java
api.settings().register(SettingDefinition.server("homes", "enabled", SettingType.bool(), true));
api.settings().register(SettingDefinition.server("homes", "max-homes", SettingType.integer(1, 50), 3)
        .enabledWhen("homes:enabled"));                       // only while homes:enabled is on

api.settings().require(SettingId.of("homes:min-homes"), value ->
        Integer.parseInt(value) <= maxHomes.get()
                ? Result.success()
                : Result.failure(Error.validation("Homes.Order", "The minimum may not pass the maximum.")));
```

- **`enabledWhen(id)`** makes a setting depend on an on/off setting. While that one is off the panel shows the row
  read-only with "Off while <name> is off", and **every** way of changing it (panel, `/cc-set`, `/cc-reset`,
  `settings().write`, `reset`, `Setting.set`) is refused with `Settings.Disabled` and one message.
  The saved value is kept, `get()` still returns it, and it is changeable again as soon as the other one is on. A mod
  that must ignore a disabled setting checks the other one itself. `SettingSnapshot.disabledBy()` names the setting that
  is off.
- **Restoring is whole.** Restoring a snapshot or a profile, and putting a group back to its defaults (the panel, the
  commands, `snapshots().restore`, `profiles().switchTo`, `defaults().restore`), ends on exactly the saved or default
  values, in any order and whatever the switches say: a switch that is off now does not hold back its dependents, and a
  setting that depends on a switch which the same restore turns on or off follows. Only ControlCore's own restore code
  can do this; the API has no way for a mod to write past the check. Permission checks, type checks and ControlCore's
  own rules still apply to each value.
- **History rollback of one dependent setting** is an ordinary single change: while the switch it depends on is off,
  `history().rollback(id)` and the Roll back button refuse with `Settings.Disabled` and the same sentence, and the entry
  stays as it was. Turn the switch on, then roll back. (A rollback of the switch itself is allowed, and a snapshot
  restore brings both back.)
- **A dependency can chain** (A on B on C): the nearest one that is off is named. A preference may depend on a server
  setting or on another preference of the same player; a server setting may not depend on a preference.
- **A wrong dependency never locks a setting.** If the other setting is not registered (it may be registered later,
  and is then followed at once), is not on/off, is a preference under a server setting, or the dependencies make a
  circle (also a setting on itself), ControlCore writes one warning in the log and the setting stays enabled.
- **`settings().require(id, rule)`** adds a check that runs before a value is kept, for every way of changing it and
  for a reset (with the default). It may read other settings. A rule that throws is logged and lets the change
  through. Only for the mod's own settings: `controlcore:*` answers `Settings.OwnSetting`. A second rule on the same
  setting replaces the first. **While a snapshot, a profile or a reset to defaults is restored the rule is not asked
  step by step**: it judges the values the restore ends with, so a minimum and a maximum can come back in either order.
  A setting whose end value breaks the rule goes back to what it was and is named in the answer (`Restored x: n
  change(s), m failed. First failure: ...`, and for defaults "Not put back: ...").

### Who may see and change a setting (API 1.4.0)

```java
SettingDefinition.server("homes", "max-homes", SettingType.integer(1, 50), 3)
        .viewPermission(SettingPermission.EVERYONE)   // everyone sees it read-only
        .editPermission("homes.moderator");           // moderators may change it
api.settings().setCategoryPermission("Homes", SettingPermission.of("homes.staff")); // a whole category
```

- **See** and **change** are separate. Players who may only see a setting get it read-only (panel and
  `/cc-get`); without either it is hidden (panel, `/cc-settings`) and reported as unknown. Changing
  implies seeing. `.permission(node)` sets both.
- **Defaults:** server settings need `<base>.settings`; player preferences are everyone's own.
  ControlCore admins (`<base>.settings` or `<base>.admin`) and the console may always see and change
  everything.
- **Admins override** mods' rules, per setting, category or mod, with `/cc-perm` (saved in
  `SettingPermissions.json`). For each side the first rule that has one wins: admin rule for the setting
  -> for its category -> for its mod -> the mod's rule on the setting -> the mod's category rule ->
  default. `/cc-perm-check <id>` shows which rule decides.
- While `SettingPermissions.json` cannot be read, only admins see or change anything: for anyone else
  `actingFor(player)` lists nothing and answers `Settings.PermissionsUnreadable`. Repair the file and restart.
- The server's own config (`server:*` in Server Configs) follows the same rules, for example
  `/cc-perm mod:server view everyone` or `/cc-perm server:motd edit staff.motd`.
- `/open-admin-config` opens for admins and for anyone who may see at least one server setting or config
  value; they only see those. Server default keys and admins' own key binds stay admin-only.

### Commands

| Command | Who | Does |
|---|---|---|
| `/cc-settings` | anyone (shows what you may see) | list settings with their value (`(default)` if not changed) |
| `/cc-get <id>` | who may see it | name, description, value, default, type and scope |
| `/cc-set <id> <value>` | who may change it | change a server setting (the value may contain spaces) |
| `/cc-reset <id>` | who may change it | return a server setting to its default |
| `/cc-set-world <id> <world> <value>` | admins and the console | set a world default for a layered player setting |
| `/cc-reset-world <id> <world>` | admins and the console | remove a world default for a layered player setting |
| `/cc-set-server-default <id> <value>` | admins and the console | set the server default for a layered player setting |
| `/cc-reset-server-default <id>` | admins and the console | remove the server default for a layered player setting |
| `/cc-perm <target> <view\|edit\|both> <node\|everyone\|default>` | `<base>.settings` | who may see or change a setting (`homes:max-homes`), a category (`category:Homes`) or a mod (`mod:homes`); `default` removes the rule |
| `/cc-perms` | `<base>.settings` | list admins' rules |
| `/cc-perm-check <id>` | `<base>.settings` | who may see and change one setting, and which rule decides it |
| `/cc-hub [--page=<page>]` | any player | open the hub with every page you may see |
| `/cc-hub-pages` | admins | list the pages mods add to the hub, and what mods add to other pages |
| `/cc-hub-page <page> [--enabled=<value>] [--pinned=<value>] [--order=<number>]` | admins | show, hide, pin or move a mod's page, e.g. `/cc-hub-page vampires:clan --pinned=true`; a lower order comes first |
| `/cc-shortcuts` | admins | list the command buttons that admins have on Home |
| `/cc-shortcut-add <name> <command> [--confirm=<value>]` | admins | add a button that runs a command as the admin who presses it, e.g. `/cc-shortcut-add "Set day" "time set day"`; use quotes when there are spaces; `--confirm=true` asks for a second press |
| `/cc-shortcut-edit <name> <command> [--rename=<name>] [--confirm=<value>]` | admins | change one, e.g. `/cc-shortcut-edit "Set day" "time set noon" --rename=Noon` |
| `/cc-shortcut-remove <name>` | admins | remove one |
| `/cc-favourites` | any player | list the settings you keep on Home |
| `/cc-favourite-add <setting>` | any player | keep a setting on Home, e.g. `/cc-favourite-add controlcore:language` |
| `/cc-favourite-remove <setting>` | any player | take one off Home |
| `/prefs` | any player | open the panel on your preferences (works even when the admin panel is disabled) |
| `/cc-prefs` | any player | list your preferences |
| `/cc-pref <id> <value>` | any player (unless a rule limits it) | change one of your preferences |
| `/cc-pref-reset <id>` | any player | return a preference to the default |

`<base>` is ControlCore's base permission; operators have every node.

Start a setting's id with your own mod id. `register` does not know which mod calls it, so if two mods register the
same id with a different definition, the one that registers last wins (load order) and a warning goes to the log.

## Translations (API 1.5.0)

ControlCore shows its panel, command replies, errors and command help in each player's **game language**
(`en-US`, `pt-BR` and `es-ES` are included). A text missing in that language, or a language ControlCore
lacks, falls back to English; the console reads English. Players can change their game language at any
time; ControlCore reads it every time it shows text.

Mods can have their setting and key texts translated too. Pass a `Text.key(key, englishFallback)` instead
of a plain string and ship the keys in your own language files:

```java
api.settings().setModName("homes", Text.key("homes.mod_name", "Home Teleports"));
SettingDefinition.server("homes", "max-homes", SettingType.integer(1, 50), 3)
        .named(Text.key("homes.settings.max_homes", "Max homes"))
        .describedAs(Text.key("homes.settings.max_homes.desc", "How many homes each player may set"))
        .inCategory(Text.key("homes.settings.limits", "Limits"));
SettingDefinition.player("homes", "sort", SettingType.choice("Name", "Distance"), "Name")
        .optionsKey("homes.sort");                      // option "Distance" -> homes.sort.distance
KeyAction.of("homes", "go-home").displayName(Text.key("homes.keys.go_home", "Go home"));
```

```
# src/main/resources/Server/Languages/pt-BR/homes.lang   (keys are read as homes.<key>)
settings.max_homes = Máximo de casas
settings.max_homes.desc = Quantas casas cada jogador pode definir
sort.distance = Distância
keys.go_home = Ir para casa
```

- Plain strings keep working and are shown as they are.
- Only the shown text is translated: ids, stored values and the search's own words stay the same. Search
  also matches the translated names.
- Placeholders are written `{name}` and filled with `Text.key(...).with("name", value)`.
- Errors take a `Text` too, so players see them in their language:
  `Error.notFound("Homes.Unknown", Text.key("homes.errors.unknown", "There is no home {name}.").with("name", name))`.
- The server config keys' names and section headings are translated; Hytale's own descriptions stay in
  English.

### A text and its colour on one line

`.coloredBy("<mod>:<color-setting>")` on a text setting shows a `SettingType.color()` setting of the same scope in
the text's row: colour picker, text field, one Save and one Default for both. The colour setting is then not listed
on its own (it still has its own id, value and commands).

```java
api.settings().register(SettingDefinition.server("homes", "greeting-color", SettingType.color(), "#ffaa00"));
api.settings().register(SettingDefinition.server("homes", "greeting", SettingType.text(128), "Welcome home!")
        .coloredBy("homes:greeting-color"));
```

## Mods tab and logos

Every mod appears in the panel's **Mods** tab. Ship a logo as `Common/UI/Custom/<Group>_<Name>.png` (the same
path Better Modlist and MAC use; 96x96 shown at 64x64). The tab links a mod to its settings when their ids start
with the mod's name (`homes:` for `Acme:Homes`) or the name set with `setModName`. Players open one mod's
settings with `/cc-config <mod>`.

## Key actions

A mod registers what a key combination runs; ControlCore detects the keys while players play, lets every
player rebind them (Keymaps tab, `/cc-bind`) and runs the command as the player, or the mod's code.

```java
ControlCoreApi.find().ifPresent(api -> api.keymaps().register(
        KeyAction.of("homes", "go-home")               // mod id, action
                .displayName("Go home")
                .describedAs("Teleports you to your home.")
                .command("home {player}")              // run as the player; {player} and {uuid} filled in
                .defaultKeys(Key.CTRL, Key.NUM_3)      // held together
                .alternativeKeys(Key.MOUSE_MIDDLE)     // optional: another combination
                .onPress(player -> log("home!"))));    // optional: your own code (on a virtual thread)

// optional: code that runs when the keys are let go, with the player and whether the client cancelled the hold
api.keymaps().register(KeyAction.of("charging", "fire")
        .displayName("Hold to charge")
        .onPress(player -> log("charging"))
        .onRelease((player, cancelled) -> log("released, cancelled=" + cancelled))
        .defaultKeys(Key.Q));

// run as the server console; only players with the permission can see or use it
api.keymaps().register(KeyAction.of("admintools", "announce")
        .displayName("Announce restart")
        .command("say Restart in 5 minutes ({player})")
        .runAsServer()
        .permission("admintools.announce")             // optional; default: <base>.keys.server
        .defaultKeys(Key.CTRL, Key.O));
```

- **Inputs** are `Key`s (every keyboard key and mouse button; since API 2.3.0 also the numpad as `NUMPAD_0`-`NUMPAD_9`,
  `NUMPAD_PLUS`, ..., and `NUM_LOCK`, `PRINT_SCREEN`, `SCROLL_LOCK`, `PAUSE`, `MENU`) and `GameAction`s (`CROUCH`, `SPRINT`,
  `WALK_FORWARD`, `ABILITY_1`, `HOTBAR_3`, ...). Players write them as text: `ctrl+f`, `alt+3 | mouse_middle`,
  `crouch+interact`, `none`.
- **What the server can detect.** Hytale clients never send raw keys, only actions. Detected during play:
  Q, E, R, F, O, 1-9, left/right/middle mouse (each as one press), a short tap of Alt while standing still,
  and Ctrl, Alt, Shift or Space held together with them (or on their own, firing when they go down).
  Q, E and right click only arrive when the held item has an ability or secondary action for them. Other
  keys (H, Caps Lock, F-keys, WASD directions, ...) are accepted and saved but shown as "not available"
  until Hytale reports them; the server cannot read a player's client keybinds either, so `Q` means
  "ability 1".
- **Precedence:** the mod's default keys apply until an admin changes the server's keys for everyone
  (`/cc-bind-server`, or the admin panel's Keymaps tab on **Server defaults**); a player's own keys
  (`/cc-bind`, Keymaps on **My keys**, or `/prefs`) only change them for that player and win over both.
  Default on a player's row goes back to the server's keys; on a server row, to the mod's. When
  several actions match, the one with the most held keys wins (Ctrl+F over F); equal ones all run.
- **Game actions:** the pressed key's own game action (ability, use, attack, game mode switch) is cancelled
  unless the action calls `keepGameAction()`. Hotbar changes are never cancelled. The server setting
  `controlcore:keys-keep-game-action` (on by default) keeps every key's game action, so binds run in addition.
- Commands run on a virtual thread through Hytale's command manager, with the player's permissions;
  `onPress` code also runs on a virtual thread, so hop to the world thread for world changes. A 250 ms
  cooldown stops repeats.
- **Release:** `.onRelease((player, cancelled) -> …)` runs your code when the keys are let go, with the
  player and whether the client cancelled the hold (charge value -2). It runs on a virtual thread with the
  same permission checks as the press, and only reaches the action whose press started the hold. An
  ability key (1 to 4) charges only for a player who can use a bound action with `onRelease` on that key, under
  any modifier, and only while **Report every key with an empty hand** is on; with it off nothing charges. An
  item with its own action on the key wins. **A charging key blocks attack, right click and use while it is
  held.** While `/cc-input-probe` is on for a player, all four charge for that player. Other keys end at once.
- Server keys are saved to `KeyBinds.json`; players' keys go to `players.json` (key `keybind:<id>`).
- **Who can use it:** `.permission(node)` (a full node) limits an action to players who have it; they are
  the only ones who see it in Keymaps and `/cc-keys`, and its keys do nothing for others. `.runAsServer()`
  runs the command as the console with every permission; without its own `.permission(..)` it needs
  ControlCore's `<base>.keys.server` node (operators have it). Each server-run press is logged.
- **Admins' own binds** (no mod needed): `/cc-keybind-add`, `/cc-keybind-add-server` or the form in the admin
  panel's Keymaps tab create `custom:<name>` actions (adding a name again replaces it; the panel's rows have
  Edit and Remove buttons; quotes around the command are dropped), saved in `CustomKeyBinds.json`; mods cannot register
  in the `custom` namespace (`Keys.ReservedId`).
- **Errors:** `Keys.NothingToRun`, `Keys.UnknownAction`, `Keys.InvalidCombo`, `Keys.InvalidName`,
  `Keys.ReservedId`.

### Key commands

| Command | Who | Does |
|---|---|---|
| `/cc-keys` | anyone | list key actions with your keys and whether they can be detected |
| `/cc-bind <id> <keys>` | any player | change your keys, for example `/cc-bind homes:go-home alt+3` |
| `/cc-bind-reset <id>` | any player | go back to the server's keys |
| `/cc-bind-server <id> <keys>` | `<base>.settings` | change the server's keys for everyone without their own |
| `/cc-bind-server-reset <id>` | `<base>.settings` | go back to the mod's default keys |
| `/cc-keybind-add <name> <keys> <command>` | `<base>.settings` | create `custom:<name>`, run as the player who presses it |
| `/cc-keybind-add-server <name> <keys> <command>` | `<base>.settings` | create `custom:<name>`, run as the server (usable with `<base>.keys.server`) |
| `/cc-keybind-remove <name>` | `<base>.settings` | delete a bind created by an admin |
| `/cc-keybind-list` | `<base>.settings` | list the binds admins created, with their commands |
| `/cc-input-probe` | `<base>.debug` | debug tool: show in chat every key action your client sends (run again to stop) |
| `/cc-key-probe input` | `<base>.debug` | debug tool: a test screen that shows the code of every key pressed while it is open |

With an empty hand the client only reports keys the hand has an interaction for. The server setting
`controlcore:empty-hand-keys` (on by default) gives the empty hand, plain blocks and plain items a do-nothing
interaction for right click, abilities 1, 2 and 4 and dodge, so those keys can be bound too. With an empty hand it also
replaces the game's own ability 3 interaction, which kept that key from being reported. Weapons and tools keep
their own abilities. While an item is held, right click, abilities 1 to 4 and dodge get the same do-nothing interaction
as long as neither the item, the off-hand item nor a usable rune answers the key. Turn it off if another mod
changes the empty hand (`Server/Item/Unarmed/Interactions`).

ControlCore registers `controlcore:open-preferences` (default `CTRL + F`): it opens the whole panel for players who may use an admin tab, and `/prefs` for everyone else.

## HUD (API 2.0.0)

Hytale 0.7 shows any number of custom HUDs at once, so ControlCore does not wrap them (MultipleHUD-style mods are no
longer needed). It manages **what each player sees**:

- **The game's HUD parts** (hotbar, health, stamina, compass, chat, crosshair, kill feed, boss bar and 15 more) are
  player preferences `controlcore:hud.<part>` under "ControlCore: HUD" in `/prefs`.
- **Server rules** `controlcore:hud-rule.<part>` (Mod Settings): `Players choose` (default), `Hidden until a player
  turns it on`, `Always hidden` or `Always shown`.
- **Hide the whole HUD:** key action `controlcore:toggle-hud` (no default key; bind it in Keymaps), until pressed
  again or the player leaves.
- ControlCore only hides parts it was asked to hide and shows back only those, so parts the game turns on or off by
  itself (for example per game mode) are left alone. A game mode change can show a hidden part again until the next
  change or join.

Mods register their own HUD; players then turn it on and off in `/prefs` (preference `<mod>:hud.<key>`, under
"<mod name>: HUD"):

```java
api.huds().register(HudElement.of("minimap", "map")
        .displayName(Text.key("minimap.hud.name", "Minimap"))
        .onShow(player -> showMinimap(player))      // add your CustomUIHud
        .onHide(player -> removeMinimap(player)));  // remove it
```

ControlCore calls `onShow` when the player joins (if visible), when they turn it on and after "hide the whole HUD"
ends; `onHide` the other way round. Don't show the HUD yourself on join. `.hiddenByDefault()` makes it opt-in;
`huds().isVisible(player, id)` tells you the current state.

## Toasts and warnings (API 2.2.0)

`notifications()` gained `toast`, `toastAll`, `warning`, `warningAll`, `clearWarning` and `clearWarningAll`, with
`ToastLevel` (`INFO`, `SUCCESS`, `WARNING`, `ERROR`). Players choose where toasts and warnings appear and can turn
them off; see the wiki HUD page.

## Notifications, scheduler, sessions and automation (API 2.1.0)

`api.notifications()`, `api.scheduler()`, `api.sessions()` and `api.actions()`: see the wiki page
[Automation API](https://github.com/OFA-Tech/ControlCore-HytaleMod/wiki/Automation-API). Mods built against 2.0.0
keep working; use `>=0.16.0` in your manifest when you call these.

The `player-dies` trigger (default cooldown 30 s, per rule and player) runs when a player dies, with `{player}`,
`{world}`, `{cause}` and `{killer}` (empty unless a player did it). Saving it with a cooldown under 1 second fails with
`Automation.CooldownTooLow`. A rule that runs more than 60 times in 60 seconds, across all players, is turned off, with
a History entry and one notice to the online admins. These refusals and the 100-rule limit hold for `api.rules()` as
well as the panel and the commands.

The `player-chats` trigger (default cooldown 5 s, per rule and player) runs when a player's public line reaches
everyone, with `{player}`, `{world}`, `{message}` and `{word}` (the first matching word, empty when the rule has no
words). Its value is up to 10 words, separated by a space or a comma; the rule runs when the line holds one of them
as a whole word, ignoring case, and an empty value matches every line. Saving it with a cooldown under 1 second fails
with `Automation.CooldownTooLow`. There can be at most 20 chat rules, switched on or off (`Automation.TooManyForTrigger`). A muted,
filtered (chat filter or anti-spam) or cancelled message, a private message, and a command starting with `/` never
fire it. Chat text never reaches the log or History.

API 2.24.0 adds `command-run` and `api.actions().keepPrivate(modId, command)`. The trigger watches a known,
permitted command submitted in chat or through a ControlCore player key bind or shortcut. A parent path matches its
subcommands, aliases resolve to their registered names, and `{command}` contains only that canonical path. ControlCore
does not capture arguments, and does not observe commands invoked by automation, the server console, `/sudo`, or other
mods directly. This observes a submission that passes the permission check, before the game executes it. It does not
change what Hytale's own command dispatcher logs.

API 2.25.0 adds `health().lagSpikes()`, returning the recorded lag spikes (`List<LagSpike>`), newest first, with the
world, start, end, length in seconds, lowest TPS, worst tick in milliseconds, players and entities at the worst moment,
and what ControlCore was doing then (`backup`, `restart`, `slowdown`, or empty). A spike is a continuous period in which
a world's average tick is slower than `controlcore:lag-spike-tps` (15) or its slowest tick is longer than
`controlcore:lag-spike-tick-millis` (250), sampled about every 20 s; spikes less than 60 s apart are one, and at most
200 spikes or 30 days are kept in `LagSpikes.json`. Unknown values are `-1` and never make a spike. `lagSpikes()`
follows `actingFor`: only admins see spikes, everyone else gets an empty list. It is empty while
`controlcore:health-history` is off. The Health tab shows the ten newest rows with a **More** button for up to 50;
`/cc-diagnostics` and the written report keep the ten newest rows. No
chart, chat warning, HUD warning or `LAG_SPIKE` trigger is included.

`keepPrivate` takes a loaded mod id (qualified or an unambiguous plugin name) and a registered command path without
arguments. It protects that path and its subcommands until the mod stops. `/cc-msg` and `/cc-reply` are always
protected. A protected path cannot be saved as a trigger (`Automation.PrivateCommand`) or fire a queued or hand-edited
rule. There are at most 20 command rules, including disabled ones; the cooldown defaults to 5 seconds and has a
minimum of 1 second. Command rules use the same loop breaker and event rules file as chat rules.

`{message}` and `{word}` are text a player typed. A rule cannot be saved with either one in a `command-server`,
`command-player`, `set-setting` or `mod-action` action (`Automation.UnsafePlaceholder`). Two exceptions remain. A rule
saved earlier still loads, runs and stays in its file. A `mod-trigger` rule is not checked, because the mod supplies
those values: if the mod passes on text a player typed, that player can change the command or setting. Use such a rule
only with a mod you trust to clean its values.

## Server management (API 2.4.0)

Everything the panel and the commands do, for other mods: `permissions()`, `mods()`, `history()`, `snapshots()`,
`profiles()`, `health()`, `rules()`, `players()` and `defaults()`, plus `config.json`/world keys in `settings()`
(`server:<key>`, `world:<world>.<key>`, `serverConfigs()`, `worlds()`), custom binds and game action modes in
`keymaps()`, `controlPanel().openForMod(player, modId)`, and toasts and warning bars for the online admins in
`notifications()` (`toastAdmins`, `warningAdmins`, `clearWarningAdmins`). Values are API records (`PlayersApi.Player`,
`ModsApi.Mod`, `HistoryApi.Change`, ...), never Hytale types; `players().inventory` gives `PlayersApi.Inventory`
(`readable` flag and one `InventoryItem(section, slot, itemId, amount)` per filled slot, section being hotbar, storage, armor, utility, tools or backpack) and `players().recentChat` gives
`PlayersApi.ChatLine(time, player, playerName, text)`, not translated panel lines.

Each section has two modes. Called directly it acts like the console with full rights, recorded in History as made by
a mod. `section.actingFor(playerId)` returns the same interface restricted to exactly what that player may do in the
panel (permission nodes, admins protected from non-admins, per-setting see/change rules, admin-only snapshot parts)
and records the player in History. Refusals are failed `Result`s (`Players.Forbidden`, `Snapshots.AdminParts`, ...);
lists the player may not see are empty. A snapshot file saved by a newer ControlCore (higher `format`) or holding a part
this version does not know is not loaded and never changed: `snapshots().list()` does not show it, and `preview`,
`restore`, `restoreSafe` and saving under its name fail with `Snapshots.NewerFormat` or `Snapshots.FilePartUnknown`.
`Snapshots.Part.PLAYERS` is each player's own values (their chosen setting preferences and their own key bindings),
not the whitelist, groups, mutes or freezes. `snapshots().export(name, parts, mods)` writes a file into the plugin's `exports` folder, and `previewImport(file)` and `importFile(file, newName)` read one by name from `imports` (API 2.27.0). All three are for admins. An export holds no player data, names, passwords or folder paths, and settings only of the mods you name, without those named like a password, key or token. An import only saves a new snapshot, without permissions, mods, player data or keys that run as the server; restore it to apply it. Each export and import is a `SNAPSHOT_FILE` entry in History that cannot be rolled back. `aliases()` (API 2.27.0, admins) has `list`, `add(name, command)` and `remove(name)`: an alias is a command of its own that runs the target as whoever typed it, with their own rights, plus anything typed after the name. Each change is an `ALIAS` entry in History that can be rolled back. `players().teleportTo` and `bring` move the acting player, so they need
`actingFor`. `health()` shows one line per world on the Health tab and in `/cc-diagnostics`; each world's line ends
with `· {count} entities` (the total from Hytale's entity store, never "mobs"), and the line carries the warning mark
when the world is above the admin setting `controlcore:entity-warning`. The input probe and "Detect key" are not part
of the API. Details:
[Server management API](https://github.com/OFA-Tech/ControlCore-HytaleMod/wiki/Server-Management-API).

## Saves with a version number (API 2.7.0)

```java
SaveFormat format = SaveFormat.version(2)
        .upgrade(0, old -> old)              // saves from before you used this API
        .upgrade(1, GroupUpgrades::addJoinTimes);
Save groups = api.saves().file("mymod", dataFolder.resolve("groups.json"), format);
Optional<String> json = groups.read();
Result<Void> saved = groups.write(newJson);
```

If your mod cannot turn its data into text (your own code throws before you have the JSON), catch that and call
`notMade()` (API 2.27.0). Nothing is written, `flush()` fails and admins see the save on `/cc-saves`, the Health page and
the diagnostics report until a later `write` of it works. Without it the old content stays and nobody is told. For a
player save the list shows the mod and key, not the player, and is forgotten at a restart.

A `write` refused with `Saves.NotJson` counts the same way, so you do not need to call `notMade()` for it.

`saves().player(player, modId, key, format)` does the same for a value of `playerData()`. Before an upgrade a copy is kept
(`groups.json.v1`). A save that is newer than your mod, can't be opened or fails to upgrade is left untouched: `write`
fails with `Saves.Protected`, so tell the player that nothing is being kept.

A file is on disk when `write` returns. A player save is in memory first and reaches the disk within 5 minutes or at a
normal stop, so a crash can lose it. When it must survive one, such as a return point before a journey, call `flush()`
and check its result. It writes the data of all players at once, so keep it for rare moments.

A damaged save is kept under another name and starts empty; `state()` is then `DAMAGED`.

Admins see all of these and the copies on the Health tab. `protectedSaves()`, `damagedSaves()`, `copies()` and
`deleteCopy(id)` give the same, with `actingFor(playerId)` for one player's rights. `HistoryApi.Kind.SAVE` is new.

A plain call (without `actingFor`) is a mod's own call and sees everything: the save copies, the damaged saves and the
protected saves of **every** mod (ControlCore's own files too), each with the save's name and the players it concerns
(never the saved values). A plain `deleteCopy(id)` deletes any listed copy, except a copy of ControlCore's own saves
(`Saves.Own`). A mod that shows these lists to a player, or lets a player delete a copy, must go through
`actingFor(playerId)`: only then do players who are not admins get empty lists and `Saves.Forbidden`.

## Tables other mods add to (API 2.7.0)

```java
AddonTable<Race> races = api.clashes().table("mymod:races", Text.of("Races"));
Subscription entry = races.put("vampires", "vampires:lord", 0, lord);   // modId, id, priority, entry
Optional<Race> race = races.find("vampires:lord");
```

When two mods put the same id, the higher priority wins, then the mod id that comes first in the alphabet. Upper and
lower case are the same in ids, and `all()` and `list()` give them in lower case. Loading order never matters, and an
entry is taken as a whole. The same mod putting an id again replaces its own entry. Closing `entry` takes it out, and the
next mod in line takes over. Look entries up when you need them instead of keeping them.

Admins see each clash on the Health tab, with `/cc-clashes` and in the log. `clashes().list()` gives the same, with
`actingFor(playerId)` for one player's rights.

**Where this rule applies, and where it does not need to.** Two mods can end up on one single thing in two ways, and each
has one answer:

- *The id is free and the mod is known* (hub pages, home cards, profile facts, extensions, and since 0.29.0 looks): the
  table above. The look id is shared the same way, with dashes not counting.
- *The id starts with the mod's id* (`modId:key`: settings, links, key actions, HUDs, automation actions, Coming up, Waiting
  items, Guide chapters): two different mods cannot meet, because each writes under its own name, and the same mod again
  replaces its own. Nothing to decide, so nothing is listed.

Not covered, because the call does not say which mod makes it: the id of `notifications().warning(player, id, ...)`.
Start it with your mod's id, for example `vampires:restart`, so another mod's warning is not replaced. The Guide also
stops taking chapters from all mods together at a total (see `Guide.TooManyChaptersInAll`); there the order mods load in
still decides which are left out.

## Links between mods and services (API 2.7.0)

```java
api.links().register(new Link(
        "technicalcore:suit-traits",
        Text.key("technicalcore.links.suit_traits.name", "Suits raise traits"),
        Text.key("technicalcore.links.suit_traits.description", "Suits strengthen HelixCore traits."),
        List.of(new Link.Needs("OFATech:HelixCore", ">=0.2.0")),
        context -> new HelixSuitLink().start(context)));
```

A link is one optional extra. It starts when the server has started and only if the mods it needs run in a fitting version, so
`HelixSuitLink` can use HelixCore's classes. Keep them out of every class that is used without the link. List only ControlCore
in your manifest, not the other mod.

In `start`, set everything up through the `context`: `subscribe`, `offer`, `onStop`, and `run` for any other call into the other
mod. It is all undone when the link stops. Five failures in a row stop it, counted for each listener, for each offered service
and for everything in `run` together, so a part that works does not hide one that is broken. Admins switch it with the setting
`technicalcore:link-suit-traits`; an admin's off and on, or a restart, gives a failed link another try.

A needed mod can be unloaded, loaded or reloaded with `/plugin` while the server runs. Hytale does not announce it, so
ControlCore looks every 5 seconds: the link stops with `MISSING_MOD` and starts again when the mod is back, and a reloaded mod
restarts it. Until then calls into the old mod can fail, which only counts as failures. In `onStop`, don't count on the other
mod still being there. Close the `Subscription` that `register` gave you when your own mod shuts down.

**Services** answer a question without the asker knowing who answers. Any interface works as the key:

```java
context.offer(RadiationSource.class, 0, player -> reactor.radiationAt(player));                 // in a link

Answers<Double> parts = api.links().askAll(RadiationSource.class, source -> source.at(player));  // anywhere
Optional<Double> one = api.links().askFirst(RadiationSource.class, source -> source.at(player));
```

`askFirst` asks the higher priority first, then the mod id that comes first in the alphabet, until one answers. `askAll` gives
every answer. When the question is about safety, treat any `failedLinks()` as a no. A link that failed before it called `offer`
can't be named there, so offer first in `start`. Providers run on the asker's thread, so they must be quick and safe to call
from several threads.

## Player data, permission checks and fast keys (API 2.6.0)

The event `ChangeRecorded(change)` reports every change that enters the change history: bans, mutes, groups, death rules,
permission rules, mods, maintenance, announcements, backups, settings and keys, with who made it and from where.
`change.id()` is the number `history()` lists and rolls back. A land claim's values hold its owner and its places:
ControlCore shows them to admins only, in History too, so never show them to players.

For mods that keep state per player and react to quick key presses:

- `api.playerData()`: a text store per player and mod, kept in `players.json` with ControlCore's own data and saved
  every few minutes and at shutdown. `put(player, modId, key, value)`, `get`, `keys`, `remove`, and
  `removeAll(modId, player)` (2.14.0), which erases that mod's values, save copies and damaged values for a player.
  `removeAll(player)` is deprecated because it erases **every** mod's. Neither touches ControlCore's own saves (the
  Guide's unlocks and bookmarks, the favourites, the waiting list) with their copies and damaged values:
  `removeAll("controlcore", player)` does nothing and logs one warning. Store one value per feature (for example a JSON
  document). The mod id keeps mods from overwriting each other by accident, not from reading each other: don't store
  secrets. ControlCore's own values are out of reach: the id `controlcore` (spaces around it do not matter) is refused
  with a `DomainException` by `put`, `get`, `keys`, `remove` and by `saves().player(..)` and `saves().file(..)`.
  A mod's plain `saves().deleteCopy(..)` of a copy of ControlCore's own saves answers `Saves.Own`; an admin can still
  delete it in the panel or through `actingFor`.
- `api.permissions().has(player, node)`: whether the player has a permission node, as the server answers it.
- `KeyAction.repeatCooldown(Duration)`: how long an action's keys are ignored after it ran for a player. The default
  stays 250 ms; give a shorter time (or zero) to actions pressed in quick sequences.

## Maintenance and announcements (API 2.5.0)

`server()` reads and switches maintenance mode (`maintenance()`, `setMaintenance(on, MaintenanceOptions)`); turning it
on kicks every online player who is not an admin and lacks `ofatech.controlcore.maintenance.join` and
`ofatech.controlcore.maintenance` (only admins may set the maintenance MOTD). `announcements()`
manages rotating announcements (`list`, `add`, `remove`, `setEnabled`, `move`, `settings`/`setSettings`, `sendNow`,
`send`). Both have `actingFor(playerId)` like the other server sections; the nodes are
`ofatech.controlcore.maintenance` and `ofatech.controlcore.announcements`. `SnapshotsApi.Part.ANNOUNCEMENTS` is new.

## Backups and restarts (API 2.5.0)

`backups()` makes, lists and deletes universe backups (`configured`, `setDirectory`, `create` returning a
`CompletableFuture<Result<Backup>>`, `list`, `delete`) and plans a restore at the next start (`restoreOnNextStart`, a
`CompletableFuture<Result<String>>` because the zip is copied in the background, `pendingRestore`, `cancelRestore`). `server()` also restarts: `restart(delay, reason)`, `cancelRestart()`,
`restartStatus()`. Both have `actingFor(playerId)`; the nodes are `ofatech.controlcore.backups` and
`ofatech.controlcore.restart`. `HistoryApi.Kind.BACKUP` is new.

## Writing into History (API 2.11.0)

Entries can be undone since 2.14.0, see [Undoing your entries](#undoing-your-entries-api-2140).

`history().record(modId, player, target, what, before, after, adminOnly)` writes down what your mod did:

```java
ControlCoreApi.get().history().record(
        "acme:moons", Optional.of(playerId), "world:default",
        Text.key("moons.history.eclipse", "Started an eclipse"), "", "", false);
```

- Every entry shows your mod first ("moons (acme:moons)", then ", for Bob" with a player). Only a mod that is installed
  and running can record; `modId` is `Group:Name`. Record from your `start()` or later: a record made in your own
  `setup()` is refused.
- **The id is taken on trust.** Every mod runs inside the same server, so one mod can pass another's id, and doing so
  also uses up that mod's limits. ControlCore does not try to tell who is calling. A name can be made to look like any
  other, so the id is always shown beside it ("Name (Group:Name)"). A blank or unprintable name shows the id alone.
  Text keys starting with `controlcore.` are refused.
- `Change.who()` of a mod's entry reads "Name (Group:Name)", so do not compare it with your mod's name.
- ControlCore reads the list of loaded plugins every 5 seconds, not at each question. A mod is known from its own
  `start()`, so it can record there, and a switched-off mod stops counting at once. The list of mods can show a mod
  that was just unloaded for up to 5 seconds, or longer while the server is still unloading it.
- A player's name in an entry that is not `adminOnly` is seen by everybody who may see History. So do not record
  there what should not be known about that player.
- `ChangeRecorded` carries admin-only entries too. Do not pass them on to players.
- `before` may equal `after`, and both may be empty.
- You choose `adminOnly` on each call.
- **Listeners of `ChangeRecorded` must leave out entries where `change.adminOnly()` is true** when they show changes to
  players. It is true for those you mark, and for claims, frequencies and slowdown protection.
- Limits: `target` 100 characters; `before`, `after`, the text and its key 200; 8 text parameters of 100; no control,
  line break or text direction characters. A refused call records nothing.
- Each mod may make 30 calls a minute, refused ones included, and record 2000 entries a day (UTC). Beyond either the
  answer is `History.TooMany`, and the server log says once that a mod reached its day's limit. After a restart the minute starts
  again, and the day's count is read back from the History files.
- A mod's newest 200 entries are listed, and 1000 of all mods together; they never push out ControlCore's own 5000.
  The files on disk keep every line for as long as History is kept, so a mod at its limit still adds up to 2000 lines
  a day.
- Error codes: `History.UnknownMod` (not installed or not running), `History.BadEntry` (too long, hidden characters, a
  `controlcore.` key), `History.Forbidden` (through `actingFor`, another player), `History.TooMany`, `History.Loop`.
- While listeners are told about a mod's entry, that thread cannot record another (`History.Loop`).
- When your mod is removed, its entries stay, with its id as its name and the English fallback as the text.
- **Going back to a ControlCore older than 0.27.0:** it does not list these entries and says how many lines it skipped.
  It does not delete them: they stay in the files until they are old enough to be deleted or somebody clears History
  that far back. Entries made meanwhile may reuse their change numbers.

### Undoing your entries (API 2.14.0)

Record with a last argument, the data your mod needs to undo it, and set a handler at every start:

```java
HistoryApi history = ControlCoreApi.get().history();
history.record("Group:Name", Optional.of(playerId), "world:default",
        Text.key("name.history.eclipse", "Started an eclipse"), "off", "on", false, "eclipse-7");
history.onRollback("Group:Name", request -> eclipses.undo(request.undo()));
```

- Only admins see **Roll back** on your entry. ControlCore checks that again when it is pressed.
- The handler runs on the thread of whoever rolls back, often a world's thread: answer at once. A success is written to
  History as a rollback. A failure leaves the entry as it was and shows your error's text; so do `null` and an
  exception, with a general text.
- Refused without calling you: `History.ModGone` (no handler, or your mod is not running), `History.Changed` (a newer
  entry of your mod with the same target that can itself be undone still stands) and `History.Busy` (being rolled back now).
- A newer entry without an undo does not block, and ControlCore cannot see changes made outside History. Check the
  current value in the handler, and answer a failure if it is no longer as the entry left it.
- The undo data is at most 1000 characters. It is never shown, but `ChangeRecorded` listeners can read it: put nothing
  secret in it.
- Closing the handler's subscription removes it. A newer handler replaces the older one.

### Rolling back without waiting (API 2.14.0)

Undoing a spawn or weather change needs that world's own thread. `history().rollback(id)` therefore waits for the world
(at most 30 seconds, then answers `History.UndoSlow`; the undo is still written to History when the world has done it).
Never call it from a world's thread or from a listener that a world waits for. `history().rollbackLater(id)` gives
the same answer as a `CompletionStage` and never holds the calling thread; the screen uses it. It is a new method with a
default body, so older implementations of `HistoryApi` still compile.

While a spawn or weather undo waits for its world, the entry is held: a second press, or a second admin, is refused with
`History.Busy` and only one undo is recorded. The entry is freed when the answer is in, also when it failed, so a failed
undo can be tried again. ControlCore asks a world for at most 10 seconds. A world that answers later does not change
anything the admin was told had failed: a change that has not started by then is not run, and one that started is
recorded. This holds for the spawn, weather and time changes of the screen and the API too. An exception on the screen
shows "The undo failed. The server log has the details." and is logged.

## The hub (API 2.8.0)

`/cc-hub` opens the panel for every player, with the pages that player may see. `api.hub()` does the same from code:

```java
api.hub().open(player, "controlcore:mods");
api.events().subscribe(HubPageOpened.class, event -> log(event.player() + " opened " + event.pageId()));
```

- `open` uses the player's own rights, unlike `ControlPanelApi.open`. A page they may not see answers `Hub.UnknownPage`,
  the same as a page that does not exist.
- `HubPageOpened` and `HubPageClosed` are sent once per page: changing the page sends a close, then an open.
- `refresh` draws the page again. Text the player typed but did not save is lost, so call it after a change, not on a timer.
- `refresh` and `close` answer `Hub.NotOpen` if the player does not have the hub open.
- The page the hub opens on is the preference `controlcore:panel-start-tab`: `Home`, `Last page used` or one page.

### Pages from your mod

A mod says what is on its page and ControlCore draws it. Players find it in the Mod Hub, on a card under your mod's name,
or with `/cc-hub --page=vampires:clan`:

```java
HubPage clan = HubPage.of("vampires:clan", Text.of("Clan"), player -> List.of(
                Heading.of("title", Text.of("Your clan")),
                Card.of("lord", Text.of("Lord"), Text.of("Leads the clan."))
                        .withMark(Mark.LOCKED, Text.of("Needs level 5"))
                        .withAccent(Accent.RED)))
        .onlyFor(player -> isVampire(player));
Subscription page = api.hub().pages().register("vampires", 0, clan);
```

The elements are records inside `HubElement` (`import net.ofatech.controlcore.domain.model.hub.HubElement.Heading;`, or
write `HubElement.Heading.of(..)`). Buttons and the page's answer to them:

```java
HubPage.of("vampires:clan", Text.of("Clan"), player -> List.of(
                Buttons.of("actions", HubButton.of("howl", Text.of("Howl")))))
        .onClick(click -> HubReply.of(Text.of("You howl."))); // click.elementId() is "howl"
```

- Make every record with its factory (`Card.of`, then `withMark` and so on), not with `new`, so a later field does not
  break your mod.
- A card's colour is optional and only decoration. Its mark is always shown in words too: ControlCore's own (Active, Done,
  Locked) or yours.
- Each element, card and button id is used once per page, what a card opens included. A page that uses one twice gives
  `Hub.DuplicateElement`.
- `onlyFor` is asked every time the page is read. A page the player may not see and one that does not exist give the same
  `Hub.UnknownPage`.
- Buttons and controls go to `onClick`. Every click reads the page again first, with the clicking player's own rights. A
  page they may no longer see closes, a button that is gone or `unavailable` does nothing, a `dangerous` one needs a
  second press, and a value the control does not offer is refused. Your code only runs after all of that, and then
  `HubButtonPressed` is sent.
  It is not sent for ControlCore's own buttons (People, Land and the other built-in pages), whose ids name players and
  claims.
- `onlyFor` covers the whole page. If one button needs more rights, leave it out of `content` for the players without
  them: a click on a button that is not in their page never reaches your code.
- A click counts only on the page, and the opened card, it was drawn on. The second click of a double click never reaches
  a button of the page the first one opened.
- A reply can open another mod's page or a built-in one (`HubReply.none().opening("controlcore:health")`), if the player may see
  it. If not, they stay where they are.
- If your code throws, does not link or gives `null`, only your page is affected: `content` shows an error with your mod's
  name (`Hub.PageFailed` from the API), `onClick` tells the player, and `onlyFor` hides the page. The server log has the
  error once, until that part works again.
- `Person` shows a player's head with a line of text. Without player heads on the server it shows their initial, so put the
  name in the text.
- `SettingRow` shows a registered setting with its real control. The player's rights on that setting apply, and a setting
  they may not see gives a line that says so.
- Two mods with the same page id follow the clash rule: the higher priority wins, then the mod id that comes first.
- Admins can hide, pin and move each page with the server settings `controlcore:hub-page.<mod>.<key>.enabled`, `.pinned`
  and `.order`, or with `setEnabled`, `setPinned` and `setOrder`.

A click handler may open its own page (with Hytale's `openCustomPage`) and return `HubReply.none()`: the panel then sends nothing more over it. A notice in the reply is told in chat instead.

### Adding to a page that is not yours

An extension adds elements after a page's own, for another mod's page or one of ControlCore's:

```java
HubExtension feud = HubExtension.of("wolves:clan-feud", "vampires:clan")
        .adding(player -> List.of(Buttons.of("wolves-row", HubButton.of("wolves-howl", Text.of("Howl")))))
        .hiding("title")
        .onClick(click -> howl(click.player()));
Subscription extension = api.hub().extensions().register("wolves", 0, feud);
```

- The page may be added later. The extension only shows to players who may see the page.
- `hiding` and `replacing` change elements of another mod's page by their id. A card inside a grid is not an element of
  its own here. On ControlCore's own pages they are refused (`Hub.FixedPage`): there you can only add.
- What mods add to one of ControlCore's own pages opens with **From other mods** at the bottom of that page.
- A click goes to the mod that put the button there, with the id of the page it is on.
- Start your element ids with your mod's name. An id that the page already uses makes your part fail.
- If your extension fails, the rest of the page still works and your part shows an error with your mod's name.
- The higher priority comes first, then the mod id that comes first. When two mods replace the same element, that rule
  picks one and admins see the clash.
- Admins can turn each extension off with `controlcore:hub-extension.<mod>.<key>.enabled`, or with `setEnabled`.

### Cards on Home

```java
api.hub().home().register("vampires", 0, HomeCard.of(
                "vampires:blood", player -> Card.of("blood", Text.of("Blood"), Text.of(bloodOf(player) + " / 100"))
                        .withButton(HubButton.of("open", Text.of("Open"))))
        .onlyFor(this::isVampire)
        .onClick(click -> HubReply.none().opening("vampires:clan")));
```

- `card` and `visibleTo` are asked each time Home is drawn and again on every click, so keep them fast.
- Button ids only have to be unique inside your card. The click has the id you gave.
- A lower `order` comes first. ControlCore's cards use -500 to -100: `controlcore:players-online`, `last-backup`,
  `server-health`, `pending-restarts` and `maintenance-mode`. Each is only shown to players with the right for it.
- To replace a card, register the same id with a higher priority. Admins see that on the Health tab as a clash.
- `withPlace(HomeCard.Place.YOU)`, `WHERE` or `PEOPLE` (API 2.27.0) puts a card in that place, above the other
  cards. Without it the card goes with the rest. A mod that calls the constructor keeps working.
- A card that fails shows an error of its own. The other cards stay.
- `hub().extensions()` on `controlcore:home` adds other elements below the cards.

### Facts about a player

```java
api.hub().profile().register("vampires", 0, ProfileFacts.of(
                "vampires:blood", (viewer, shown) -> List.of(
                        Fact.of("vampires-blood", Text.of("Blood"), Text.of(bloodOf(shown) + " / 100")),
                        Buttons.of("vampires-row", HubButton.of("vampires-refill", Text.of("Refill")))))
        .onClick((click, shown) -> refill(shown)));
```

- They are on a page of their own behind **From other mods** on the player's Details. The button only shows when a mod has
  something for this viewer and this player.
- `content` gets the player who looks and then the player shown, who may be offline. `onClick` gets the click, with the
  player who pressed, and then the player shown.
- Only players who may open Details see them. That is checked again on every click.
- All mods share this page, so start element and button ids with your mod's name. Facts that fail, or that repeat an id,
  show an error of their own; the others stay.
- The page's id is `controlcore:profile/<uuid>`, for `hub().open` and `HubReply.opening`.

### Slowdown protection

`api.slowdown()` (API 2.11.0): `status()`, `restoreNow()` and `pause(time)` (up to 24 hours; a restart ends it).
`actingFor(player)` refuses anyone but an admin (`Slowdown.Forbidden`). `SlowdownChanged(status)` is sent after every
change. Each step is also in History (`HistoryApi.Kind.SLOWDOWN`, admins only, no rollback).

### Shortcuts on Home

`hub().shortcuts()` has the command buttons that admins see on Home.

```java
api.hub().shortcuts().add(Shortcut.of("Set day", "time set day"));
api.hub().shortcuts().add(Shortcut.of("Stop", "stop").withConfirm());   // asks for a second press
```

- A command always runs as the player who pressed the button, with that player's own rights, never as the server.
- Only admins see, run and change them. `actingFor(player)` gives the API with one player's rights.
- A name is used once, whatever its case. `edit` can also change the name.
- Every change is in History (`HistoryApi.Kind.SHORTCUT`), can be rolled back there, and sends `ShortcutsChanged`.
- `run` does not ask for a second press; that is only for the button.
- A button only runs the command it was drawn with. If the shortcut was changed since, also between the two presses, the
  press does nothing and Home shows the new one.
- Admins can also change them on Home, under **Change shortcuts**. A new one there is named after its command and asks
  for a second press until the admin switches that off.
- They are saved in `shortcuts.json` in ControlCore's folder.

### Favourites

`hub().favourites()` has the settings that each player keeps on Home.

```java
api.hub().favourites().add(player, "homes:max-homes");
api.hub().favourites().move(player, "homes:max-homes", 0);   // first
```

- Home shows them as the real settings, so a change there is a change of the setting, with the player's own rights.
- Only registered settings can be added, not keys of `config.json` and not key binds.
- A favourite that no longer exists, or that the player may not see now, is left out of `of` and of Home, but kept. It is
  back when the setting or the right is back.
- A player can have 30. The next gives `Hub.TooManyFavourites`; hidden ones do not count.
- Every change sends `FavouritesChanged`.
- They are a player save, like waiting items below.

### Track on HUD (API 2.13.0)

`hub().tracking()` shows one small box on a player's screen: a title, a line, and if you give them a bar or a
countdown. ControlCore draws it; you need no screen code.

```java
api.hub().tracking().track(player, Tracked.of("mymod:hunt", title, line).withProgress(3, 10));
api.hub().tracking().update(player, "mymod:hunt", tracked);   // nothing happens if they track something else
api.hub().tracking().end(player, "mymod:hunt");
Optional<String> id = api.hub().tracking().of(player);
```

- Call `track` only as the answer to the player's own click: the newest call takes the box, whoever had it.
- `update` and `end` never touch another mod's box.
- The screen is redrawn once a second, so a change shows within a second and only the newest one counts.
- The box stays after the player leaves and joins again, not after a server restart. To keep it, call `track` on join,
  only for a player who had chosen it in your own saved data.
- `.until(instant)` counts down to a moment and stays at 0:00 until you replace or end it. The title is cut after 60
  characters, the line after 100.
- The player stops it on Home or with `/cc-untrack`. They can also hide it with the HUD element `controlcore:tracked`.

### Coming up (API 2.15.0)

`hub().upcoming()` puts what is about to happen on every player's Home: a card with the next three and how long until
each, and the whole list, soonest first, when it is opened. `/cc-upcoming` lists it for the console and chat.

```java
api.hub().upcoming().post(Upcoming.of("mymod:full-moon", Text.of("Full moon"), at));             // everyone
api.hub().upcoming().post(player, Upcoming.of("mymod:smelter", Text.of("Smelter ready"), at));   // one player
api.hub().upcoming().withdraw("mymod:full-moon");
api.hub().upcoming().withdraw(player, "mymod:smelter");
List<Upcoming> list = api.hub().upcoming().of(player);   // what that player sees, soonest first
```

- `at` is a real time (`Instant`), so the list can be ordered. Work out game time yourself and post again when it moves.
- The title is a `Text`, so it follows each player's language. Leave the time out of it: Home adds "in 2 h". Home cuts
  the title after 60 characters.
- Posting the same id again replaces the entry. A time that has already passed gives `Upcoming.Past`.
- An entry goes away when its time has passed. Nothing is saved: after a restart, post again. A mod that is turned off
  loses its entries at the restart that turns it off.
- ControlCore calls no mod code to draw Home, so a slow or broken mod cannot hold it up.
- A mod may have 50 entries for everyone and 50 for each player (`HubUpcomingApi.LIMIT`). The next one gives
  `Upcoming.TooMany`; replacing one that is there never does.
- ControlCore adds its own entries: the restart countdown, and the time maintenance mode turns itself off.
- Players see no card when nothing is coming up.
- Each row of the list has a **Track** button. It puts that entry in the player's tracking box (see Track on HUD above)
  with the entry's id, its title, the line "Coming up" and a countdown to its time, and takes the place of whatever the
  player tracked, as any `track` does. The button is greyed while that entry is the tracked one.
- A box the button made follows its entry, as that player sees it (about once a second, from memory; no mod code
  runs): it ends when the entry is withdrawn, when ControlCore's own restart is cancelled or maintenance mode is
  switched off early, and when the entry's time passes; it takes the new time or title when the entry is posted again,
  and the title is read in the player's own language. A player's own entry wins over one for everyone with the same id,
  so posting or withdrawing either moves the box to what that player sees now, and ends it when the player sees none.
  The player can also stop it on Home or with `/cc-untrack`. It stays when the player leaves and comes back.
- A box a mod made with `hub().tracking().track` is never followed or ended by this, even with the same id as an entry.
  The entry's id is also the box's id, and a mod that calls `track` or `update` after the button takes the box over: it
  is the mod's from then on, ends only when the mod or the player ends it, and is no longer followed.

### Asking a player something (waiting items)

`hub().waiting()` keeps questions for a player until they are answered, also while the player is offline and after a
restart.

```java
api.hub().waiting().post(player, WaitingItem.of(
                "vampires:invite", "Someone:Vampires", Text.of("Clan invite"), Text.of("Vlad asks you to join."))
        .withAnswer("yes", Text.of("Join"))
        .withAnswer("no", Text.of("Refuse"))
        .until(Instant.now().plus(Duration.ofDays(1))));   // optional

api.events().subscribe(WaitingAnswered.class, answered -> {
    if (answered.itemId().equals("vampires:invite") && answered.answer().equals("yes")) {
        join(answered.player());
    }
});
```

- `since(start)` (API 2.27.0) says when the wait began. It is kept with the item. With `until` too, Home
  shows a bar of the time left, as of when Home was last drawn.
- `modId` is your mod's full id. While that mod is not running, an answer is refused with `Hub.ModMissing` and the item
  stays.
- Posting the same id again replaces that player's item. `update` only changes one that is still there.
- `from(player)` names the player an item comes from. Home and `/cc-waiting` show the name, and Home shows their head too if
  the server shows player heads (`controlcore:player-heads`), because the picture comes from a website that gets the name.
- An item with `until` says how much time is left, in days, hours and minutes. An open Home brings that up to date every
  30 seconds and changes nothing else on the page. The server checks the time again when an answer is pressed.
- An item is answered once. After that, `answer` gives `Hub.UnknownItem`.
- A button on Home only answers the item it was drawn for. If you replaced or updated the item since, the press does
  nothing and Home shows the new one. `answer` and `/cc-waiting-answer` go by the id alone.
- An item in the save that cannot be read is left out and logged once. It stays in the save, and the others still work.
- When an item runs out, `WaitingRanOut` is sent once: within half a minute if the player is online, otherwise after the
  player joins again.
- The player answers on Home, under "Waiting for you", or with `/cc-waiting-answer`. Home has the number of items in the
  menu. A Home page that is already open shows a new item after `hub().refresh(player)` or the next click.
- Items are a player save, so they reach the disk within 5 minutes or when the server stops. A crash can lose the newest.

### Looks

Every player chooses the look of ControlCore's pages, toasts and warnings. `themes()` lists them, chooses one for a player
and adds yours:

```java
api.themes().choose(player, "blood-moon");
api.themes().register("vampires", Theme.of("crypt", Text.of("Crypt"), kit, Map.of("panel@2x.png", picture)));
MenuColors colors = api.themes().colors(player); // panel, text, accent, onAccent as #rrggbb
```

- A player can turn on their own menu colours (`controlcore:own-colors`, then `color-panel`, `color-accent`,
  `color-text`). `colors(player)` gives the colours they see, already readable, and the look's colours for everyone else,
  so paint your own pages with it and you need one code path. `ThemeChosen` is sent when they change.
- Own colours repaint ControlCore's own four looks. A look you add keeps its colours. They are sent to that player only,
  again on every join. A colour may show a little lighter or darker than picked, so text stays readable.
- Seen in game with one player only: freezes, a second player and rejoining a server that stayed up are unseen.

- Add a look while your mod is being set up. Later it is refused with `Themes.TooLate`, because players' games load looks
  when they join.
- Two mods with the same look id (dashes do not count) follow the clash rule: the mod id that comes first in the alphabet
  shows, whichever loads first, and admins see the clash in `/cc-clashes` and on the Health tab. The same mod adding its
  look again replaces its own. `unregister(id)` removes the look that shows. While mods are being set up the other mod's look takes
  over at once. After the server has started it does **not**: Hytale would send the changed files to players who are online
  and tell them all "asset reloaded", so players on the look fall back to the server's default and the other mod's look shows
  after the next start.
  `Themes.Taken` is now only for ControlCore's own four looks.
- `kit` is the text of a `Kit.ui`. Start from `looks/Slate/Kit.ui` in ControlCore's jar and keep every name; a missing one
  is refused with `Themes.IncompleteKit`, which says which. A kit has colours, styles and pictures only: the pages stay the
  same in every look.
- Every picture the kit names must be in `sprites`, as `panel.png` or `panel@2x.png`. Otherwise the look is refused with
  `Themes.MissingPictures`, which lists them. Paths that start with `../`, such as Hytale's own
  `../../../../Common/CheckBoxFrame.png`, are not checked.
- An id is taken if another look has it, dashes left out: `look-2` and `look2` are the same.
- The choice is the preference `controlcore:theme` and the server's default the setting `controlcore:default-theme`.
  `ThemeChosen` is sent when a player's choice changes, and an open page is opened again in the new look.
- If a look is gone, its players see the server's default. Their choice is kept for when it returns.
- ControlCore cannot tell whether a look can be read. The way out of one that cannot is chat:
  `/cc-pref controlcore:theme slate` for yourself, and `/cc-set controlcore:default-theme slate` (admins, also from the
  console) for everyone who did not choose.

### Changing blocks (machines, powers, weather)

`blockChanges()` (API 2.10.0) is the one way for a mod to break or place a block that no player's hand touches. Call it
on the thread of the block's world, outside its tick systems (`world.execute` gets you there).

```java
var blocks = api.blockChanges();
var drill = BlockActor.machine("acme", owner, drillSpot); // or player(...), nature(...)

if (blocks.prepareBreak(drill, at) instanceof Result.Success<BlockBreak> ready
        && output.fits(ready.value().preview())
        && ready.value().finish() instanceof Result.Success<List<BlockDrop>> drops) {
    output.add(drops.value()); // only now are they yours
}
```

- `prepareBreak` asks and rolls the drops; `finish` removes the block, in the same tick. A failed `finish` gives
  nothing: never hand out the preview.
- `place` puts a block down. Taking the item out of your machine is up to you, after it succeeded.
- `ask` only asks, for a change you make yourself in the same tick. For placing it checks only the spot you name: for a
  large block ask for every cell, or use `place`.
- Who is asked, in order: the admin's switches, the limit per tick, the claims, the guards of other mods, then the world
  and the game's own block events. A machine whose owner is offline or in another world changes blocks only inside the
  owner's claims, unless the admin chose otherwise. Without a player, the game can only be asked about breaking.
- Admin mode never widens what a machine reaches (2.14.0): a `machine` actor is judged by its owner's own claims, trust
  and `ClaimFriends` groups only. A `player` actor, a player's own tool, keeps admin mode.
- `Blocks.Busy`: try again in the next tick. After any other refusal wait at least a second.
- What a hand can't break (portals, for one) is refused with `Blocks.Refused`.
- Large blocks count as a whole: every part must be allowed. A block that holds something is left to players. A growing crop
  counts as holding nothing; breaking it drops what a hand breaking it would get, not what harvesting it gives. Nothing is replanted.
- `guard(modId, guard)` lets a mod refuse; it cannot allow what a claim forbids. It runs on the world's thread, so it
  must answer at once. `null` or an error refuses.
- `current()` tells your block event listener that a change is a machine's, not the player's own work, so it should earn
  no quest progress or experience.

### Answering a click later (API 2.26.0)

`onClick` must return at once. For work that takes longer, hand ControlCore the answer as a stage, from inside the
handler and with the click it was given:

```java
page.onClick(click -> {
    api.hub().later(click, saveAsync(click));   // may complete on any thread
    return HubReply.of(Text.key("acme.saving", "Saving..."));
});
```

The returned notice is the waiting line ("Working..." if empty) and the pressed control waits (buttons and a field's Save look disabled; toggles, sliders and dropdowns do not, but a second use does not call the handler). Text typed in a hub field and not sent is kept in memory while the player stays on the page, so a redraw does not empty it; a value you change wins over it, and the field's own answer drops it, unless the reply is `HubReply.refused(text)`: return that when the click was not carried out (name taken, could not save), so the player does not type again (API 2.26.0). The answer's notice and
`openPage` apply if the player is still on the page; otherwise the notice goes to chat, and it is dropped if the
player left or the page was unregistered. A failed or `null` answer shows the usual failure notice. A second `later`
for one click, or one outside its handler, is refused and logged. A mod acting for a player can only answer that
player's clicks unless it is an admin.

After 30 seconds the control works again, but **the first action may still finish**. Handlers must be safe to run twice.

## Private messages (API 2.11.0)

`messages()` sends a private message and keeps each player's ignore list.

- `send` obeys mute, ignore, length (256) and rate (5 in 10 seconds). Success does not mean it arrived: an ignored
  sender is not told. Admins' messages always arrive.
- There are no events and nothing reads a message back. ControlCore neither stores nor logs the text.
- Hytale writes every command a player types to the server log, refused ones too, so `/cc-msg` and `/cc-reply` are
  readable by whoever runs the server, and `/cc-ignore` and `/cc-unignore` show who ignores whom. `send` does not pass through there.
- Use `actingFor(player)` for anything a player asked for. Without it a mod can write in a player's name and read ignore
  lists: never show those to others.
- From a command, Hytale itself refuses text with an unmatched quote or bracket, a stray backslash or a word starting with
  `--`, before ControlCore sees it.

## Teleport requests (API 2.11.0)

`teleportRequests()` lets a player ask to go to another, or ask the other to come: `ask`, `accept`, `deny`, `cancel`,
`open` and `guard`. The events `TeleportRequestMade`, `TeleportRequestAccepted` and `TeleportRequestEnded` carry the two
player ids only. A request the receiver ignores sends no event and is not in their `open`.

- **A mod with its own travel rules (an arena, a jail, a quest area, a place behind a permission) must register a
  `guard`.** It is told where the traveller is and where they would arrive, at accept and again before the move. An
  exception or an `Error` counts as no. It cannot be registered through `actingFor`.
- **A guard can say why (API 2.17.0).** Override `reasonFor(traveller, from)`; it returns an `Optional<String>`, empty by
  default, so old guards and lambdas keep working. It is asked only right after that guard said no (not when it threw),
  and the guards after it are not asked at all. It is given only the traveller and where they stand: never the other
  player and never the destination, so a reason cannot say where somebody else is, and a refusal about the destination
  (an arena nobody may enter) gives no reason. The traveller alone is told, once per request, so write it in the
  traveller's language: when they are the one answering it takes the place of "You can't teleport there", otherwise the
  one answering reads only that sentence, and at the move the reason follows it. It is cut to one line of at most 200
  characters, and one that throws counts as no reason. Ghosts and stranded players are a `PlayerGuard`'s
  (`PlayerGuard.reason`); this is for "no right to this place".
- Guards and listeners of the three events run on a world's thread or the shared timer. A slow one holds everything
  else up, so answer at once and never wait.
- Nobody moves between worlds. A player's claim lets in only its owner's guests and those who may use it. A claim
  without an owner (a server claim, such as a spawn) does not stop a request.
- While the claims file is unreadable but its last good copy was read, the copy counts and requests go on.
- `accept` succeeding means the place is being checked. A refused place is told to the player who accepted, or, at the
  move, to the player who was to travel. A check or move the game never answers ends the request after 10 seconds.
- A dead or riding traveller is not moved, and nobody arrives beside a dead player, in fluid, on a block that hurts, or
  while the land claims cannot be read.
- Use `actingFor(player)` for anything a player asked for. Without it a mod can ask and accept in anybody's name, which
  moves a player who agreed to nothing.

## Player speed and jump: factors on top of the admin's value (API 2.19.0)

`playerMovement()`: only ControlCore writes a player's speed and jump. A mod never writes `baseSpeed` or `jumpForce`; it adds a
named **factor** and ControlCore multiplies it onto the admin's value.

```java
var movement = api.playerMovement();
// 0.7 of the admin's value, as long as the player is in the slow field
Result<Subscription> slow = movement.set("acme:moons", "acme:slow-field", player, Stat.SPEED, 0.7);
// slow.value().close() or movement.remove("acme:moons", "acme:slow-field", player, Stat.SPEED) ends it
// after your mod reset the game's own settings of a player (a reset to the defaults, a world rule's jump):
movement.refresh(player);
```

- The value in force is the game's default times `min(admin percent / 100 * every factor, 5.0)`. The admin percent is the
  player's world override, else the server value (`player-speed`, `player-jump`, 10 to 500). The 10 is the admin's own limit:
  a product of 0.05 gives 5 percent. A factor of 0 is allowed and gives 0.
- **Clamp your factor to 0..5 before you call `set`.** A mod that multiplies its own bonuses first can pass more than 5 or a
  negative number; `set` refuses it with `Movement.BadFactor` and the factor you set before stays in force.
- Same (modId, name, player, stat) replaces. The handle `set` returns removes only the factor its own call put: if a later
  `set` replaced it (two overlapping fields), closing the older handle does nothing. At most 16 factors for one player and stat (`Movement.TooMany`). The name is 1
  to 40 characters (`Movement.BadName`). The player must be online (`Movement.NotOnline`) and the mod running
  (`Movement.ModNotRunning`).
- **A freeze always wins:** a frozen player has 0 for both, whatever the factors are. A factor set for a frozen player is
  kept and applies on unfreeze. The freeze is written again every second.
- ControlCore leaves a player's speed and jump alone unless an admin changed them, the player is frozen, a mod added a factor,
  or ControlCore changed that player before (it then puts the default back once).
- Factors are kept in memory only. Add them again when a player joins. They go when the player leaves, and when the mod is
  not running at two looks in a row: ControlCore looks every 10 seconds, so a gone mod loses its factors after 10 to 20
  seconds. A normal reload that is back within 10 seconds loses nothing. A world change keeps them.
- Hytale resets the settings on a game-mode change, a mount and a config reload. ControlCore writes a managed player again
  every 10 seconds (every second for a frozen one), so the longest a player can have a wrong value is 10 seconds; call
  `refresh(player)` in the same world task for it to be at once.
- `list(player)` and `effective(player, stat)` read what is in force. `actingFor(player)` reads about that player (an admin's
  view reads about anyone) and refuses `set`, `remove`, `removeAll` and `refresh`.

## Player reports (API 2.22.0)

Use `moderation().actingFor(viewer)` for player-facing calls:

| Method | Result |
|---|---|
| `report(PlayerId reporter, PlayerId reported, String reason, String text)` | `Result<PlayerReport>` receipt with just the ID and `OPEN`. The acting player must be the reporter. Reasons are `spam`, `abuse`, `cheating`, `griefing`, and `other`; optional text is limited to 200 characters. You cannot report yourself, an admin, or the same player while your previous report about them is open. |
| `reports()` | `Result<List<PlayerReport>>`. Staff with Reports and admins see the inbox, open reports first, with reports about themselves omitted. Other players see only their own receipts: ID and `OPEN` or `CLOSED`, with `at`, `reporter`, and `reported` null and other details empty. An unscoped call is a trusted server read. |
| `close(String reportId, boolean asNotNeeded)` | `Result<Boolean>`. Requires an acting player with Reports or admin rights, checked again on use. A report about the acting player is treated as not found. `true` for `asNotNeeded` records `NOT_NEEDED` for staff; an ordinary reporter sees `CLOSED` either way. |

The inbox accepts up to 200 open reports and at most three new reports from one player per hour. Staff can see up to
five public chat lines copied at filing, never private messages. `ReportFiled` carries the report ID and reported
player ID, without the reason, text or chat lines. These contents are also absent from History. Closed reports expire
after 90 days. `forget(player)` removes reports naming the player as reporter or reported, including from kept
`Moderation.json.edited-` copies. It does not erase backups.

## Warnings with steps (API 2.21.0)

Use `moderation().actingFor(viewer)`:

| Method | Result |
|---|---|
| `warn(PlayerId player, String reason)` | `Result<ModerationApi.WarningReceipt>` with the saved warning and count within the last 30 days. Requires Warn. An action that fails or is refused leaves the warning saved with the `FAILED` step status. |
| `warnings(PlayerId player)` | `Result<List<ModerationApi.Warning>>`, oldest first. Requires Warn to see other players' warnings. Your own warnings omit the staff ID. |
| `deleteWarning(PlayerId player, String id)` | `Result<Boolean>` after deleting that warning. Requires Warn; refused on your own warnings, and on an admin's unless you are one. Leaves any step and its History entry alone. |

Reasons are 1–200 characters. Warning counts use the saved warnings, including after restart. Once a step is reserved
at a count, it is not tried again at that count within 30 days, even if a warning is deleted or the punishment
undone. A step interrupted by a shutdown or a failure saving the outcome can appear as `PENDING` (outcome unknown);
ControlCore never retries that step automatically. `KEPT` means a mute step changed nothing because a mute ending no sooner was already running. Warnings are kept for 180 days. `forget(player)` also erases
warnings and their step reservations.

Subscribe to `PlayerWarned` from `events()`. The event has the warning ID, player ID, active count, and optional action
that ran. It has no reason or staff ID and runs synchronously on the thread completing the call. `/cc-strike` and
the warning controls in **People** and **Players** use the same service.

## Staff notes and erasing a player (API 2.20.0)

`moderation()`: staff notes about a player, and "Forget player".

```java
var moderation = api.moderation().actingFor(staffPlayerId);   // without actingFor the caller is the console
Result<ModerationApi.Note> note = moderation.note(player, "burned the farm twice");   // 1 to 500 characters
Result<List<ModerationApi.Note>> notes = moderation.notes(player);                     // oldest first
Result<Integer> deleted = moderation.forget(player);                                   // admins only
```

- A note needs the `ofatech.controlcore.players.notes` right or an admin; `forget` needs an admin. A refusal is a failed
  `Result` with `Moderation.Forbidden`, never an exception. Other codes: `Moderation.BadText` (empty or over 500
  characters), `Moderation.NotSaved` (the file could not be written, so nothing was kept; `forget` returns it too, and
  writes no History line, while the file is damaged, from a newer version or holds a record that could not be
  removed) and `Moderation.NotRead` (`notes` when the file could not be read: not an empty list).
- The player is never told about a note. The History line of a note or an erasing holds no text, and has no undo
  (`Players.NoteUndo`): what was deleted is gone.
- A note is deleted the next time the file is saved once 365 days have passed since the later of the player's last
  join and the note's own date (a new note is never deleted at once). Both also delete the kept hand-edit copies of the file that name the player. `forget` deletes
  everything moderation keeps about the player and writes one History line even when there was nothing to delete.
- Screen: the Players action list (**Write a staff note**, **Forget player**) and the **Staff notes** lines of the
  Details page. Commands: `/cc-note`, `/cc-notes`, `/cc-forget`.

## Chat filter and anti-spam (CC-154, CC-155)

There is no new API method: both features are configured through settings (`Mod Settings` > **Moderation**), and the
filter and the spam check run on every public chat line, spam first then the filter. `MessagesApi.send` (`/cc-msg`) runs the
filter only; private messages keep their own limit of 5 in 10 seconds. A refused spam line is not counted again, so
waiting the seconds told is enough.

- **Chat filter:** `controlcore:chat-filter-words` (whole words) and `controlcore:chat-filter-anywhere` (any part of
  the line, even inside another word): comma-separated lists, default empty, at most 200 entries of 64 characters
  each. Matching lower-cases the text, turns `0/o`, `1/i`, `3/e`, `@/a`, `$/s` back, removes accents, and treats a run
  of n equal letters in a blocked entry as needing n or more of that letter in the line — the same preparation is
  applied to the blocked lists. Whole words match at word boundaries only (blocked "bad" matches "bad!" but not
  "badword"); the anywhere list matches inside words too, so it can block innocent words that contain a blocked one. A
  word in both lists blocks once. A blocked line is cancelled, its sender is told "it holds a blocked word" without the
  word being named, staff are told nothing, and the text is never logged or copied into a report. Only an in-memory
  count (shown on Health) is kept. A failing check lets the line through and logs without text.
- **Refusal message:** `controlcore:chat-filter-message` (text, up to 256 characters, default empty). What a blocked
  player is told in public chat and by `/cc-msg`. Empty means the translated sentence "Message not sent: it holds a
  blocked word"; an admin's text is shown exactly as written, with no markup or placeholders interpreted.
- **Anti-spam:** `controlcore:chat-spam-max-lines` (5), `controlcore:chat-spam-window-seconds` (10),
  `controlcore:chat-spam-max-same` (3), `controlcore:chat-spam-same-seconds` (30). More than the line limit in the
  window, or the same text that many times in the repeat window, is refused and the sender is told how long to wait.
  Three refusals within one minute mute for one minute through the normal mute (a History line, undone by
  `/cc-unmute`). A spam mute never shortens a running mute. Holders of `ofatech.controlcore.players.chat.exempt` and
  the server console are neither filtered nor rate checked, and a player's per-player spam memory is cleared when they
  leave.

## Player checks: "may this player act?" (API 2.14.0)

`playerActs()` lets a mod say that a player is stopped (a ghost, a stranded player). ControlCore then takes away what it
controls. First user: a mod that turns dead players into ghosts.

```java
var acts = api.playerActs();
Subscription handle = acts.guard("acme:moons", new PlayerGuard() {
    public Boolean mayAct(PlayerId player, PlayerAct act) {
        return !ghosts.contains(player);           // from memory, never wait
    }
    public Optional<String> reason(PlayerId player, PlayerAct act) {
        return Optional.of("You are a ghost.");    // one short line, only asked after a no
    }
}, Set.of("ghost return"));                        // commands a stopped player may still run
// handle.close() removes the guard
```

- `PlayerAct` is `CLAIM_TRUST`, `COMMAND`, `TRAVEL` or `MESSAGE`. A guard answers each act on its own: stopping
  `CLAIM_TRUST` leaves commands, travel and messages working. Any one guard that says `false` stops the player.
- `wayOut` matters only for `COMMAND`. A stopped player may run the `wayOut` of every guard that is stopping them, plus
  the admin setting `stopped-player-commands` (default `help`). An entry allows that command and everything under it:
  `ghost` allows `ghost return`, and `ghost return` does not allow a bare `/ghost`. Aliases and capitals count as the
  command. A guard with an empty `wayOut` is accepted: a screen button is not a command.
- `may(player, act)` gives the answer ControlCore itself uses, admins counted, so a shop can honour it.
  `actingFor(player)` limits `may` to that player and refuses `guard`.
- The guard runs on any thread, several at once (the network thread for commands, world threads for blocks), with no
  lock held. Answer from memory: a slow guard stalls that thread. ControlCore does not cache the answer.
- **Error or `null`:** logged once for each failing method (`mayAct`, `reason`) until that method works again, not once for each action (never with the typed text), and named in Health. For
  `CLAIM_TRUST` it counts as stopped, which protects land: owners keep their claims and unclaimed land stays free. For
  `COMMAND`, `TRAVEL` and `MESSAGE` it counts as not stopped, so a broken mod never locks everybody out.
- The admin setting `player-checks-ignored-mods` switches one mod's guard off: it is not asked and not named in Health.
- **Who is exempt:** the console. Admins are never stopped from `COMMAND`, `TRAVEL` and `MESSAGE`. For claims an admin
  with admin mode on keeps access, and the guard is not called for them; with admin mode off an admin is stopped like
  anyone.
- A stopped player is a stranger to claims, not an outsider: their own claim and open-to-use claims still work, and
  machines keep running for a stopped owner.
- **`claims().mayUseWithoutTrust(player, world, x, z)`** answers what `mayUse` would answer if `CLAIM_TRUST` were
  stopped for this player, whether or not it is now: yes on unclaimed land, on the player's own claim and on an
  open-to-use claim, no where only the trust list or a `ClaimFriends` group would let them in, yes for an admin with
  admin mode on. It asks no guard. Who may ask, and the answer while the claims file cannot be read, are as `mayUse`.
  Call it before you start something a trust-based claim would otherwise allow (a ghost must not start inside a
  friend's base).
- The player is told "You can't do that right now.", then your reason as one line, then "You can use: /ghost return"
  when there is a way out, at most once every few seconds. Claims give their usual refusal with the reason added.
- The reason belongs to the stopped player: nobody else is given it. When the one who would be moved is stopped but
  somebody else answers the teleport request, the answerer is told only "You can't teleport there" in their own
  language and the stopped player gets the reason, at most once every few seconds.
- Refusals are not logged, and no error or log line carries a typed command, as it can hold a private message.

| Act | Covered | Not covered |
|---|---|---|
| `CLAIM_TRUST` | Trust list, `ClaimFriends`, in-hand edits, block changes by a player, and `claims().mayBuild` / `mayUse` | The player's own claim, open-to-use, unclaimed land, machines (`mayBuildWithoutAdminMode` and machine block changes), frequencies |
| `COMMAND` | Commands the player types, their key binds and shortcuts | Commands started by another mod, its pages, `/sudo`, automation and the console. A key action set to run as the server is not stopped |
| `TRAVEL` | ControlCore warp go, spawn go, and teleport requests (the stopped player cannot start or accept one, and is not moved if stopped during the wait, as it is asked again at the move) | Admin Teleport/Bring/send by somebody else; Hytale's own teleports except when typed |
| `MESSAGE` | ControlCore private messages sent by the player, from a command or a screen | Public chat (the mod filters it itself), other mods' message screens |

Also not covered: a mod that replaces the chat packet handler after ControlCore gets around the command check.
`CLAIM_TRUST` has no path left over: a claim is managed only by its owner or an admin, never through trust, so no
trusted manager is let in. Trust still lets a trusted player see that the claim exists; that is reading, not acting.

## World: Hytale's warps (API 2.14.0)

`world()` is for Hytale's own warps, spawn, time and weather: `world().warps()`, `world().spawn()`, `world().time()` and
`world().weather()` (all below). ControlCore keeps nothing of its own: Hytale's Teleport plugin holds the warps and Hytale's own
commands (`/warp list`, `go`, `set`, `remove`) stay as they are. Each method below is the same action as the command
named next to it on the wiki page "World".

- `available()` is false while Hytale's Teleport plugin is off or has not loaded the warps; every call then answers
  `Warps.Unavailable` and `list()` is empty.
- `list()` gives `Warp(id, world, x, y, z, creator)`.
- `go(player, warp)`, `set(player, warp, replace)` and `remove(warp)` answer a future with the warp's name or an error.
  The error codes are `Warps.Forbidden`, `Warps.PermissionUnknown`, `Warps.Unknown`, `Warps.Exists`, `Warps.Reserved`,
  `Warps.BadName`, `Warps.Protected`, `Warps.Unavailable` and `Warps.Failed`, and `Players.Forbidden`,
  `Players.ProtectedAdmin` and `Players.NotOnline` from the Teleport checks.
- **`set` without `replace` refuses a name that is in use.** Hytale's own `addWarp` with replace overwrites without
  asking, so the check is ours. The name is 1 to 64 characters without spaces, and `go`, `list`, `remove`, `reload` and
  `set` are refused, as Hytale's command refuses them. Names are not case sensitive.
- **Other mods' protection is honoured.** Hytale's plain add and remove skip the cancellable events that mods use to
  protect a warp (`ReplaceWarpEvent`, `RemoveWarpEvent`), so ControlCore fires them itself, as Hytale's command does,
  before replacing or removing a warp. A cancel refuses the call with `Warps.Protected` and the other mod's reason if it
  gave one. A listener that throws has not cancelled: Hytale logs the error and the change goes ahead, as with
  Hytale's own command.
- **Going.** `go` moves the player to the warp and records the place they left, so `/back` works. It asks ControlCore's
  own Teleport checks and no mod's teleport guard: the Teleport permission, and a player cannot move an admin
  (`PlayerControl.teleport` rules). Warps are not a teleport request, so `teleportRequests().guard` is not asked. A
  mod that protects an area must protect it another way.
- **History.** `set` and `remove` through this API or the World tab are recorded in History (kind `WARP`): who, which
  warp, where it was before and where it is now. Changes made by Hytale's commands or by other mods are not. A warp
  record **can be undone** from History (`history().rollback(id)`, the Roll back button, `/cc-rollback`) with every
  field Hytale keeps (world, position, rotation, creator, time): a changed or moved warp is put back whole, a new warp
  is taken away, a removed warp is put back. It asks History's rollback right **and** Hytale's `warp set` (put back)
  or `warp remove` (take away), again at the press; a permission that cannot be resolved refuses
  (`Warps.PermissionUnknown`). The same cancellable events as `set` and `remove` are fired, so another mod's
  protection holds (`Warps.Protected`). It is refused when the warp is not what the entry made it, changed since by
  anyone, Hytale's own commands included (`History.Changed`: roll the newer change back first); when the old warp's
  world is gone (`Warps.WorldGone`); when the entry was written before History kept the whole warp
  (`History.NoUndo`, and the row says why). The new warp is built before the live one is touched; if Hytale fails
  midway the old state is put back, and if even that fails the whole warp is written to the server log
  (`Warps.UndoFailed`, nothing recorded). The undo is a History entry of its own, by whoever pressed.
- **`actingFor(player)`** on `world()` and on `warps()` asks Hytale, at every call, whether the player may run the
  matching command (`warp list`, `go`, `set`, `remove`), from the registered command itself, so the node names are
  Hytale's. A permission that cannot be found or resolved refuses the call (`Warps.PermissionUnknown`), never allows it,
  and `list()` is then empty. Through `actingFor`, `set` is only for the player acting (`Warps.Forbidden` for anyone
  else, since it uses that player's place). `go` for another player needs Hytale's `warp go` right for the one acting
  and passes the Teleport checks above (the Teleport right, and a protected admin is refused); `go` for yourself needs
  the `warp go` right only.
- Calls may come from any thread. Reading a player's place and moving them happen on the player's world thread; the
  other mods' events and the History write happen off it. Nothing waits on a world thread.
- Without `actingFor` a mod can change any warp in anybody's name. Use `actingFor` for anything a player asked for.

## World: Hytale's spawn (API 2.14.0)

`world().spawn()` is the spawn of Hytale's worlds. ControlCore keeps nothing of its own: each world's config holds its
spawn, and Hytale's commands (`/spawn`, `/spawn <player>`, `/spawn set`, `/spawn default`) stay as they are. Each
method is the same action as the command named next to it on the wiki page "World".

- `available()` is false while Hytale's Teleport plugin is off; every call then answers `Spawn.Unavailable` and `list()`
  is empty.
- `list()` gives `Spawn(world, points, x, y, z)` for each loaded world. The position is the first spawn point of the
  world's provider, with `points` how many it has; `y` is `NaN` where Hytale has not worked the height out yet. A
  provider that picks a point for each player (not Hytale's global one) is shown by its first point only.
- `go(player, world)` moves the player to the spawn of `world`, or of the world the player is in when `world` is blank,
  and answers the world's name or an error. It resolves the spawn as `/spawn` does and records the place the player left,
  so `/back` works. `/spawn` itself has no world argument: going to another world's spawn is a difference, and it needs
  the same Hytale permission as `/spawn`. `/spawn`'s `spawnIndex` is not offered.
- `set(player)` makes the place where the player stands, with the player's facing, the spawn of the world the player is
  in. This **replaces whatever provider the world had**, including one with several points, as `/spawn set` does; History
  keeps the old position and the number of points.
- `reset(world)` clears the world's own spawn so its default is used. **Hytale's own `/spawn default` does not tell
  the server that the world's config changed, so the change may not be written to disk; this call does.** The "after" in
  History shows the "after" as "(default)", since the default's own position may not be worked out yet. Hytale writes a world's config only
  when it was marked changed and the world saves its config at all, so a temporary world's spawn is never written.
- Errors: `Spawn.Forbidden`, `Spawn.PermissionUnknown`, `Spawn.UnknownWorld`, `Spawn.Unavailable`, `Spawn.Failed`, and
  `Players.Forbidden`, `Players.ProtectedAdmin` and `Players.NotOnline` from the Teleport checks.
- **Going** yourself with `actingFor` needs only Hytale's `/spawn` permission: ControlCore's Teleport right is not asked.
  Sending another player also needs Hytale's `/spawn <player>` permission, the Teleport permission of the Players page,
  and a player cannot move an admin. No mod's teleport guard is asked (`teleportRequests().guard`).
- **History.** `set` and `reset` through this API or the World tab are recorded (kind `SPAWN`): who, which world, the
  spawn before and after. Changes made by Hytale's commands or by other mods are not. **A spawn record can be
  undone**: the world's own provider is put back exactly as it was, several points included, or cleared to "default"
  when it had none. It asks History's rollback right **and** Hytale's `spawn set` (provider back) or `spawn set
  default` (cleared), again at the press (`Spawn.PermissionUnknown` refuses if unresolved). It is refused when the
  world's own provider is no longer what the entry made it, changed since by anyone, Hytale's `/spawn set` included
  (`History.Changed`); when the world is gone (`Spawn.UnknownWorld`); when the entry was written before the whole
  provider was kept (`History.NoUndo`). The check and the change are one step on the world's thread. The undo is
  recorded with who did it. Because it needs the world's thread, see "Rolling back without waiting" above for
  `rollback` and `rollbackLater`.
- **`actingFor(player)`** on `world()` and on `spawn()` asks Hytale, at every call, whether the player may run the
  matching command, from the registered command itself, so the node names are Hytale's: `/spawn` to go, `/spawn <player>`
  as well to move somebody else, `/spawn set` and `/spawn default`. A permission that cannot be found or resolved
  refuses the call (`Spawn.PermissionUnknown`), never allows it. `list()` is empty for a player who may use none of the
  four. `set` is only for the player acting (`Spawn.Forbidden` for anyone else).
- Calls may come from any thread. Reading a player's place, changing the config and moving a player happen on the world's
  thread; the History write happens off it.
- Without `actingFor` a mod can change any world's spawn in anybody's name.

## World: Hytale's time (API 2.14.0)

`world().time()` is the game time of Hytale's worlds. ControlCore keeps nothing of its own: the world holds the time and
its config holds the pause, and Hytale's `/time` commands stay as they are. Each method is the same action as the
command named next to it on the wiki page "World". Time dilation (`/time dilation`) is not offered.

- `list()` gives `Time(world, hour, minute, day, paused, keptBy)` for each loaded world. `day` is the day of the year
  that Hytale's `/time` shows. `keptBy` names the running mods that declared, with `world().keepsTime`, that they keep the
  world's time (see below).
- `set(world, hour)` is `/time <hour>`: 0 to 24, with a fraction for minutes (`Time.BadHour` for anything else, including
  `NaN`). `set(world, period)` is `/time Dawn`, `Midday`, `Dusk` or `Midnight`; Hytale works those out from its day
  (dawn 04:48, dusk 19:12). **Time only moves forward in Hytale:** an earlier time of the day means that time
  tomorrow, as with the command.
- `setPaused(world, paused)` pauses or resumes. Hytale's `/time pause` only flips the state; this sets it, so asking for
  what already is changes and records nothing. Everything answers a future with the world's name or an error.
- Errors: `Time.Forbidden`, `Time.PermissionUnknown`, `Time.BadHour`, `Time.UnknownWorld`, `Time.Kept`, `Time.Failed`.
  The world's name is not case sensitive.
- **Saved by Hytale, not by us.** Hytale copies the time of a world into its config only when the world stops, so a
  time set through this API or `/time` is written at shutdown, and a crash loses it. A pause is marked changed, as
  `/time pause` does, and is written with the next periodic save. A temporary world is never written.
- **Interpolations.** Hytale can sweep the time toward a target over several seconds (`startDayTimeInterpolation`, used
  by other code). `set` does not cancel one, as `/time` does not.
- **History.** Changes through this API or the World tab are recorded (kind `TIME`): who, which world, the time, day and
  pause before and after. Changes made by Hytale's commands or by other mods are not recorded, because Hytale has no
  event for them. A time record **cannot be undone**: there is no Roll back (`Time.NoRollback`).
- **`actingFor(player)`** on `world()` and on `time()` asks Hytale, at every call, whether the player may run the
  matching command (`time <hour>`, `time Dawn`, `Midday`, `Dusk`, `Midnight`, `time pause`), from the registered command
  itself, so the node names are Hytale's. A permission that cannot be found or resolved refuses the call
  (`Time.PermissionUnknown`), never allows it. `list()` is empty for a player who may use none of them. Ordinary players
  have none until an admin grants it.
- **`world().keepsTime(modId, world)`** is for a mod that sets the time or the pause of a world itself, on its own turn,
  so that anything set here would be undone. It returns a `Subscription`: close it when the mod stops keeping the time.
  While a mod has declared a world and is running, the World tab names it and greys out the Time buttons, and `set` and
  `setPaused` for that world answer `Time.Kept` with its name, **for every caller, `actingFor` or not** (the permission
  is asked first). Several mods may keep one world. Declaring the same mod and world again replaces the earlier
  declaration, and closing an **older** handle leaves the newer one in place; closing twice does nothing. A mod that is
  not running (unloaded, or not yet loaded) counts for nothing, with no close needed. The mod id is taken as given, as
  with `history().record`; the world name is matched without case and need not be loaded. Nothing is kept over a
  restart, so declare again at start. Through `actingFor`, only an admin declares; for anybody else the handle does
  nothing. ControlCore names no mod itself, and without a declaration nothing changes.
- Calls may come from any thread. Reading and changing the time and the pause happen on the world's thread; the History
  write happens off it. A world that does not answer within ten seconds fails the call (`Time.Failed`).
- Without `actingFor` a mod can change any world's time in anybody's name.

## World: Hytale's weather (API 2.14.0)

`world().weather()` is the forced weather of Hytale's worlds. ControlCore keeps nothing of its own: the weather plugin
holds the forced weather of each loaded world and the world's config saves it. Hytale's `/weather` commands stay as they
are, and each method is the same action as the command named next to it on the wiki page "World".

- `available()` is false when Hytale's Weather plugin (which owns `/weather`) is off; every call then answers
  `Weather.Unavailable` and the lists are empty.
- `list()` gives `Sky(world, forced, saved)` for each loaded world, sorted by name. `forced` is the weather forced on the
  world now (empty while it changes by itself). `saved` is the weather in the world's config (empty if none). They differ
  when something forced a weather without saving it.
- `types()` is the weather ids the server knows, sorted: the ids `/weather set` takes. Hytale's placeholder "Unknown" is
  not one of them. Both lists are empty for a player who may use none of the weather commands.
- `set(world, weather)` is `/weather set <weather>`, and `clear(world)` is `/weather reset` (let the weather change by
  itself again). Both answer a future with the world's name or an error. The world and the weather are matched without
  regard to case; a weather that is not in `types()` is `Weather.UnknownType`, and a world that is not loaded
  `Weather.UnknownWorld`. Setting what is already forced **and** saved, or clearing a world with nothing forced or saved,
  changes and records nothing.
- Errors: `Weather.Forbidden`, `Weather.PermissionUnknown`, `Weather.Unavailable`, `Weather.UnknownWorld`,
  `Weather.UnknownType`, `Weather.Failed`.
- **A call replaces what the world has saved.** Hytale's own `/weather set` and `/weather reset` write the forced weather
  into the world's config (`ForcedWeather`), and so do these calls. A world may have been given weather of its own that
  way, or by a mod. `set` and `clear` **replace or clear it without asking**. A mod that wants to ask first reads
  `list()`, and asks its own user when `saved` is not empty; the World tab does this. With this API a world whose weather
  was only forced for now (nothing saved) loses nothing but that.
- **Saved by Hytale, not by us.** The change is marked changed in the world's config, as `/weather set` does, and is
  written with Hytale's next save. A temporary world is never written.
- **History.** Changes through this API or the World tab are recorded (kind `WEATHER`): who, which world, and the forced
  and the saved weather before and after. Changes made by Hytale's commands, trigger volumes or other mods are not
  recorded, because Hytale has no event for them. **A weather record can be undone**: the forced weather and the
  saved weather are each put back as they were, also when they differed ("forced, not saved" comes back as forced,
  not saved). It asks History's rollback right **and** Hytale's `weather reset` (both were none) or `weather set`,
  again at the press (`Weather.PermissionUnknown` refuses if unresolved). It is refused when either is no longer what
  the entry made it, changed since by anyone, Hytale's `/weather` included (`History.Changed`); when the world is
  gone (`Weather.UnknownWorld`) or a weather type the old state names is gone (`Weather.UnknownType`); when the entry
  was written before both were kept (`History.NoUndo`). The undo is recorded with who did it. See "Rolling back
  without waiting" above. **A time record still cannot be undone** (`History.NoRollback`).
- **`actingFor(player)`** on `world()` and on `weather()` asks Hytale, at every call, whether the player may run the
  matching command (`weather get` to see, `weather set`, `weather reset`), from the registered command itself, so the node
  names are Hytale's. A permission that cannot be found or resolved refuses the call (`Weather.PermissionUnknown`), never
  allows it. Ordinary players have none until an admin grants it.
- Calls may come from any thread. Reading and changing the weather happen on the world's thread; the History write
  happens off it. A world that does not answer within ten seconds fails the call (`Weather.Failed`).
- Without `actingFor` a mod can change any world's weather in anybody's name.

## The Guide (API 2.16.0)

`api.guide()` holds chapters that mods add and players read in the hub. The mod decides what a player has unlocked, by
telling ControlCore; ControlCore never calls mod code while it draws a page.

```java
var guide = api.guide();
guide.register("acme", GuideChapter.of("acme:moons", Text.of("Moons"), List.of(
        GuideEntry.of("acme:moon", Text.of("The moon"), List.of(GuidePart.paragraph(Text.of("Round."))))
                .inGroup(Text.of("Sky")),
        GuideEntry.of("acme:wolf", Text.of("The wolf"), List.of(
                        GuidePart.paragraph(Text.of("It howls.")),
                        GuidePart.fact(Text.of("Health"), Text.of("40")).lockedBy("acme:defeated-wolf")))
                .lockedBy("acme:seen-wolf")
                .withHint(Text.of("Look at night.")))));
guide.unlock(player, "acme:seen-wolf");   // from any thread, also for a player who is not online
```

- **Ids and keys** are `modId:key`, lower case, at most 64 characters. A mod may only register ids that start with its own
  id (`Guide.WrongMod`). Registering a chapter with the same id replaces it; an entry id may be in one chapter only
  (`Guide.DuplicateEntry`). Text is `Text`, so another mod's translation keys work.
- **Locked** entries show as `???` with their hint; a locked part is left out. An entry or part without a key is always
  open. Nothing stores which entries a player read, only the last one, so the "x / y" on a chapter counts the entries a
  player can open.
- **`unlock` and `lock`** change memory at once, many calls become one write, no ControlCore lock is held while
  `GuideUnlocked` is told, and the event is told only for a real change (`GuideUnlocked(player, key, entries)`). A mod
  sends its keys again after a join or a restart; sending a key the player has changes nothing. Keys are saved per mod
  and player (`controlcore`, `guide-unlocks:<modId>`, save version 1). `playerData().removeAll(player)` and
  `removeAll("controlcore", player)` leave them alone, with their copies and damaged values. If the saved value is
  removed some other way (a file edit), the player simply has no unlocks until the mod sends its keys again. A newer or
  damaged save is never written over (`Saves.Protected`).
- **Limits**, refused with a failure and logged once per mod and limit (Health shows it, only to admins; the text names the
  mod): 20 chapters, 500 entries and 1,000 unlock keys per mod; 40 parts per entry; 100 chapters and 2,000 entries for all
  mods; 32 bookmarks per player. Codes: `Guide.TooManyChapters`, `Guide.TooManyEntries`, `Guide.TooManyParts`,
  `Guide.TooManyChaptersInAll`, `Guide.TooManyEntriesInAll`, `Guide.TooManyUnlocks`, `Guide.TooManyBookmarks`,
  `Guide.InvalidKey`.
- **`search(player, query)`** answers a `CompletableFuture<Result<List<GuideHit>>>` with at most 30 hits (`entryId`,
  `chapterId`, `title`, `chapterTitle`): titles first, then entries found by a part, each in the order of the chapters. A
  query needs 2 characters after case and accents are folded away (`Guide.QueryTooShort`) and is cut at 100. It looks
  at the titles of entries and the parts the player has unlocked, and never at a locked title, a locked part or a hint.
  The text is matched in the player's language (the same file, one of the same family such as `pt-PT` to `pt-BR`, or
  English). It is prepared once per language, away from the world threads, and built again for the first search after a chapter changes; a
  search that comes while it is built is answered when it is ready, and the caller is never held up. **Which thread:**
  the future can complete on the search's own thread, or at once on the caller's when the text is ready, so a
  continuation that touches the world or a page must go back to the right thread first. At the total
  limit (2,000 entries of 40 parts) building took about 110 ms in a test and a later search 1 ms. `Guide.SearchFailed`
  if the text could not be prepared (one warning in the log for each failed build, however many searches wait on it);
  it is tried again at the next search. The ids in a hit hold the mod's id: do not
  show them to a player.
- **Bookmarks** (`bookmark`, `unbookmark`, `bookmarks`) and `lastRead` are for oneself. Only an open entry can be
  bookmarked (`Guide.Locked`). Only bookmarks of entries that are listed count towards the 32; one whose entry is gone or
  whose mod is switched off is not listed, stays saved and comes back with its entry. Up to 96 are kept in all; past
  that the oldest hidden ones are dropped when a new one is added.
- **In memory:** a player's keys are kept in memory only while the player is online and are dropped at the leave; they
  are saved already, so `unlocked` reads them again. A mod's keys stay saved and are returned by `unlocked` also when
  the mod has no chapter now.
- **Switching a mod off:** admins list mod ids in the setting `controlcore:guide-off-mods`. Those chapters and entries are
  then not listed and not found; keys and bookmarks stay saved.
- **`actingFor(player)`** limits every call: reading and bookmarks are for oneself (`unlocked` also for an admin, who may
  read another player's keys; anyone else sees nothing of another player's locks), and `register`, `unregister`,
  `unlock` and `lock` are for admins (`Guide.Forbidden`). Without `actingFor` a mod can change anybody's locks.
- **`open(player, entryId)`** stores the entry as the one read last, then opens the Guide tab on it, with Back going to
  the chapter and then to the chapters. An entry the player cannot open yet is shown as `???` and is not stored. It
  fails with `Guide.NotFound` for an entry that is not registered, and with `Guide.Empty` ("No mod has added a guide yet.")
  when no mod has added a chapter, or with the reason the panel could not open (the player is not in a world). It is for
  oneself.
- **Players see no mod:** the Guide never shows a mod's name or id to a player, also for a mod in
  `controlcore:mods-hidden`: not on a chapter, in a search result, in a bookmark list or in an error text. Entry ids hold
  the mod's id, so the screens and commands use the title, and the ids in `search` hits stay with the mod.
- **Events:** `GuideUnlocked`, `GuideBookmarksChanged(player)`.

## Settings check (API 2.12.0)

`api.settingsCheck().check()` reads `Settings.json`, `SettingValues.json` and `SettingPermissions.json` away from your
thread and answers a future with a `SettingsIssue` for each finding: file, line, key, kind and suggestion, never a value.
`kind` is `UNKNOWN_KEY` (a key or permission-rule field that does nothing), `WRONG_VALUE` (a value or rule that cannot be
read), `DUPLICATE_KEY` or `UNREADABLE_FILE`. A file that cannot be read or is larger than 1 MB, a `SettingValues.json` or
`SettingPermissions.json` that could not be read at start, or a file the check itself failed on, is one `UNREADABLE_FILE`
with line 0. At most 100 findings are returned. A key written twice at the top of `SettingValues.json` or
`SettingPermissions.json` is a `DUPLICATE_KEY`, and none of the file is used from the next start: `SettingValues.json` is
moved aside; `SettingPermissions.json` stays and only admins see and change settings until it is repaired. Calls made while a check is
running share one more check that starts after it. `actingFor(player)` refuses anyone but an admin
(`Settings.Forbidden`), also one who stops being an admin before the answer is ready. It changes nothing.

## Using it from another mod
1. **Dependency.** Releases are published to GitHub Packages. GitHub asks for a login even for public
   packages: use a personal access token with `read:packages` (as `gpr.user`/`gpr.key` in
   `~/.gradle/gradle.properties`, or the environment variables below). For unreleased changes, run
   `./gradlew publishToMavenLocal` here and add `mavenLocal()` instead.

   ```kotlin
   repositories {
       maven {
           url = uri("https://maven.pkg.github.com/OFA-Tech/ControlCore-HytaleMod")
           credentials {
               username = providers.gradleProperty("gpr.user").orNull ?: System.getenv("GITHUB_ACTOR")
               password = providers.gradleProperty("gpr.key").orNull ?: System.getenv("GITHUB_TOKEN")
           }
       }
   }
   dependencies {
       compileOnly("net.ofatech:controlcore:0.29.0")
       vineImplementation("net.ofatech:controlcore:0.29.0") // run it in your dev server (not vineMod: see docs/platforms.md)
   }
   ```
2. **Manifest.** Use `manifest_dependencies = OFATech:ControlCore=>=0.10.0`, or
   `manifest_opt_dependencies` if your mod should work without it.
3. **Code.**

   ```java
   ControlCoreApi.find().ifPresent(api -> {
       if (api.controlPanel().isAvailable()) {
           api.controlPanel().open(playerId, ControlPanelRequest.ALL);
       }
   });
   ```

   `get()` throws if ControlCore is not loaded or not set up yet; `find()` returns empty instead. With an
   optional dependency, keep calls to our classes in a separate class that you only touch after
   `PluginManager.get().getPlugin(PluginIdentifier.fromString("OFATech:ControlCore"))` is non-null.

## Rules for maintainers

- Only interfaces and the provider live in `api`. Add a method to the interface and implement it in
  the service; never copy models.
- Everything public in `api` (and the `domain` types it exposes) has Javadoc.
- Semantic versioning on `ControlCoreApi.VERSION` and the mod version. Removing or changing a method
  is a major version bump; adding one is minor.
- The API is published at the end of `setup()` and withdrawn at the start of `shutdown()`.

## Publishing

`maven-publish` publishes `net.ofatech:controlcore` (the plugin jar plus sources and javadoc, with no
transitive dependencies: everything ControlCore uses is provided by the server). The
artifact id is `mod_id` in lower case, the repository is `github_repository` in `gradle.properties`.

Pushing a tag `vX.Y.Z` that matches `version` runs `.github/workflows/release.yml`: `./gradlew publish` to
GitHub Packages and a GitHub release with the jar (see README, Releasing).
