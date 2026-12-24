# To check in game

What ControlCore assumes about Hytale from reading the 0.8.3 server source, and nobody has seen working yet. The owner
checks all of it in one big test, after the four mods are built. Take a row out when it has been seen, and note the
result in the changelog or the design.

Rules: a guess sits behind one small class, so a wrong one costs that class. Compiling and unit tests are not proof.

## 0.23.0

| # | Guess | How to check | If it is wrong |
|---|---|---|---|
| 1 | Two mods that don't list each other can call each other's classes once the server has started, in either loading order, sharing one copy of each class (`PluginBridgeClassLoader`) | `spikes/links-test`, needs no player. Its README has the steps and the expected lines | No second version is built. Fallback: the loading order HelixCore, TechnicalCore, MultiversalTale, where the later mod lists the earlier one as optional, and what the earlier one needs goes through `links().askFirst` or `askAll`. ControlCore's code stays; the manifests and the owner of some links change |
| 2 | `BootEvent` arrives once, after every mod has started | Same test: `ServerStarted count=1` | `HytaleGameEvents.register`: send `ServerStarted` from another event. Links and the clash lines hang on it |
| 3 | At that moment `PluginManager` reports the other mods as running, with their versions | Start with a mod that has a link: its line says `on`. Then ask for a version that is too high: the line says which one was found | `HytaleModCatalog.state` |
| 4 | A link starts, switches off and starts again while the server runs | Mod Settings, "Links between mods": turn a link off and on. `/cc-links` and the Health tab follow at once | `LinksService` |
| 4b | A link follows a mod that is unloaded and loaded again. Hytale announces neither, so ControlCore compares the running plugin object every 5 seconds | With a link that is on: `/plugin unload <mod>`, wait 5 seconds, `/cc-links` says the mod is missing. `/plugin load <mod>`: it is on again. `/plugin reload <mod>`: the log has a new line for the link, and it works | `HytaleModCatalog.running`, `LinkedModsTask`. Fallback: only the failure rule, and an admin turns the switch off and on |
| 5 | A clash is logged once, with both mods' names | Same test as 1: one `Clash in ...` line, and `/cc-clashes` shows the same | `ClashesService` |
| 6 | A damaged save is set aside and listed | Same test as 1: `/cc-saves` lists `damaged.json` and where the damaged one was kept | `DiskSaveFiles` |
| 7 | Only a hit with an attacker counts as combat, given or taken, with an arrow too | A HUD rule for `combat`. Hit a mob, get hit, shoot: it switches. Fall or hold your breath too long: it doesn't | `CombatSystem` |
| 8 | A blocked hit counts, even when it does no damage (`Damage.BLOCKED`) | Block a hit with a shield: the rule switches | `CombatSystem` |
| 9 | A hit that is refused doesn't count | With PvP off, hit another player, needs two players: neither is in combat | `CombatSystem` |
| 10 | The Health tab shows Links, Saves and Clashes readably, long lines included, and Delete works on the second press | Open the Health tab with a link, a protected save, a copy and a clash | `HealthTab` and its layouts |
