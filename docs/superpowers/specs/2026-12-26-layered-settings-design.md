# Layered settings: a world default with a per-player override (CC-534)

Design only. Nothing is built. Owner choices are marked **[owner]** with my pick **[call]**.

**Owner's answer (2026-12-26, decision #50): approved as designed.** Order player, world, server default, definition default; only PLAYER settings that opt in; a separate `SettingLayerChanged` event, and the old `SettingChanged` is still sent when a player's value in force changes; the values of a missing world are kept. Built after group B (moderation).

## 1. What exists today (read in code, 2026-12-26)

- `SettingScope` has two values, `SERVER` and `PLAYER` (`domain/model/settings/SettingScope.java`).
- A server setting is its stored server value, else the definition's default.
- A player setting is that player's stored value, else the definition's default (`SettingsRegistry.stored`, `typed`). There is no admin-set server default under a player setting.
- `SettingChanged(id, scope, player, oldValue, newValue)` carries no world.
- World values exist only as Hytale's own world keys (`world:<world>.<key>`), listed by `ServerConfigEditor`. They are not ControlCore settings.
- The one real stack is the death rules: player, then world, then server, then the game (`PlayerDeathRules.outcome`, `DeathRules.resolve`).
- Tests that show it: `PlayerDeathRulesRuntimeTest.aDeathAsksThePlayerThenTheWorldThenTheServer`, `aDeathInAnUnknownWorldStillUsesTheServerRule`; and for the plain scopes `SettingsRegistryTest` (`serverValuesAreValidatedStoredAndFlushed`, `playerPreferencesAreKeptPerPlayer`, `scopesCannotBeMixed`, `resetReturnsToTheDefault`).

## 2. What is missing

1. A world layer (store, read, write, reset).
2. A stated order. Today only death rules have one.
3. A server default under a player setting (the admin's "default for everybody").
4. A reset per layer, and a way to see where the value in force comes from.
5. A world on the change event.

## 3. Picks

1. **Order [owner] [call]:** player, then world, then server default, then the definition's default. The most specific wins. It is the order death rules already use, so one rule for everything.
2. **Which settings get layers [owner] [call]:** only those that ask for it, with a new optional builder call on `SettingDefinition` (for example `layered()`), so no existing setting changes meaning. Only `PLAYER`-scope settings can be layered. A `SERVER` setting stays one value (a per-world server value is a different feature and nobody asked).
3. **Where the world comes from [call]:** the world the player is in when the value is read. A read with no player (console, a task) skips the world layer and uses server then default. A player in no world yet gets the same.
4. **Reset per layer [call]:** three resets, each removing only its own layer: the player's value, the world's value, the server default. Resetting a world value is by world name. A value for a world that is not loaded stays; nothing is removed by itself (a world is also absent when its mod was removed, and the value must work when it returns, as claims do). Admins see values of unknown worlds on the same screen and can remove one; a copy of the file is kept before the removal.
5. **Who may change a layer (lead, 2026-12-27):** world and server layers may only be changed by the server console or by an admin (`ofatech.controlcore.settings` or `ofatech.controlcore.admin`). Holding a setting's edit permission alone is not enough. The commands, the screen, the API and History rollback use this one check. The player layer keeps its view/edit rule, and a player never edits a world or server layer.
6. **What the screen shows [call]:** the effective value with its source, for example "Nether (world default)" or "Server default". A reset button per layer next to its value. Admin Settings gets one more page row group, "World defaults", listing worlds that have a value.

## 4. API additions (no existing signature changes)

- New methods on `SettingsApi` with default bodies are not enough on their own (a default body cannot store anything), so add them as real methods on the implementing service and expose them through a new small section, `settings().layers()`, with `actingFor` like the other sections:
  - `read(SettingId, Optional<PlayerId>, Optional<String> world)` returns the effective value and its source.
  - `writeWorld(SettingId, String world, String value)`, `resetWorld(SettingId, String world)`.
  - `writeServerDefault(SettingId, String value)`, `resetServerDefault(SettingId)`.
- **Events [call]:** do not add a component to `SettingChanged` (that breaks its constructor for every mod that builds or matches it). Add a new event `SettingLayerChanged(id, layer, world, player, oldValue, newValue)`. A layered change also publishes the old `SettingChanged` for the player scope when the value in force for a player changes, so existing listeners keep working. [owner]: say if you prefer one event only.
- **Do not add a `WORLD` constant to `SettingScope` [call].** An exhaustive `switch` in another mod would stop compiling. The layer is a separate enum, `SettingLayer { PLAYER, WORLD, SERVER, DEFAULT }`.
- Storage: one new file, `SettingLayers.json`, written like the other stores (temp file, then move, a damaged file is set aside and never overwritten). Format version marker from the start (as CC-253 did for the others).

## 5. Tests to write first when built

Order of the four layers; a player without a value gets the world's, a world without one gets the server's; reset of each layer removes only that layer; an unknown world's value is kept and shown; a reload that registers the setting again keeps the stored layers; a read with no player skips the world; the old `SettingChanged` still reaches old listeners; the permission rule per layer. Break each rule once.

## 6. Unverified

- How often layered reads happen (on a hot path, such as per tick, the world lookup needs a cache). Not measured.
- Whether a player's world name can be read from the existing player directory port without a new port method. Not checked.
- Nothing was run in game.
