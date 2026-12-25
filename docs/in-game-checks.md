# To check in game

What ControlCore assumes about Hytale from reading the 0.8.3 server source, and nobody has seen working yet. The owner
checks all of it in one big test, after the four mods are built. Take a row out when it has been seen, and note the
result in the changelog or the design.

Rules: a guess sits behind one small class, so a wrong one costs that class. Compiling and unit tests are not proof.

**Before the first server run:** renew `ControlCore-HytaleMod-api-0.27`. It is at `04953b8` and lacks later fixes.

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

## 0.24.0

| # | Guess | How to check | If it is wrong |
|---|---|---|---|
| 11 | A layout built at start (looks) opens like one from the jar | Open the panel: every page has its colours and icons | `LookFiles` |
| 12 | The menu's rows take a click over their whole area, icon and name included (a `Button` with children) | Click an entry on its icon, its name and its empty end | `MenuEntry.ui`: a `TextButton` behind the icon |
| 13 | Style and icon set from code reach a menu row (`ButtonStyle` and label styles from `Kit.ui`) | The open page is marked in the menu, and the mark moves with each click | `ControlPanelPage.showTab` and `buildMenu` |
| 14 | The rows made narrower for the menu still show all their text, in pt-BR and es-ES too | Keymaps with a changed key (Undo is on the second line now), Players with a banned and muted player, a player's Details with Custom death rules | `SettingKeyRow.ui`, `PlayerRow.ui`, `PlayerProfile.ui` |
| 15 | Players fills the page without running past the footer, with the form open too | Players: list alone, with **+ Player action**, with the Whitelisted filter | `LIST_ALONE` and `LIST_WITH_FORM` in `PlayersTab` |
| 16 | Hytale dismisses the panel however it closes (Close, Escape, another page, leaving), and `Last page used` follows | Set Panel start tab to `Last page used`. Open Health, press Escape, `/cc-hub`: Health is open. Again with Close, and after detecting a key in Keymaps | `ControlPanelPage.onDismiss`, `HubSessions` |
| 17 | The Mod Hub and the menu are redrawn in place (`clear`, then `append`, in a partial update), and the new buttons work | With a test page: open it from its card, press Back, pin it. The menu has it at once and opens it | `HubPageTab.show`: call `rebuild()` instead, which loses text that is typed but not saved |
| 18 | Cards and buttons wrap onto the next line (`LeftCenterWrap`), and the page scrolls | A page with 7 cards and 6 buttons | `HubGrid.ui`, `HubButtons.ui` |
| 19 | A bar's fill follows the width set from code | A page with bars at 0, half and full | `HubPageTab.bar` |
| 20 | A list shows one line per item (a line break inside a label) | A page with a list of 3 lines | `HubPageTab.draw`: append one `HubText.ui` for each line |
| 21 | A button that is not available looks disabled and does nothing, with the reason under it | A page with an unavailable button | `HubButton.ui`, `HubCard.ui` |
| 22 | A slider on a mod's page sends its value when it is let go, and on its step | A page with a slider from 0 to 1 in steps of 0.1 | `HubPageTab`, `HubSession.onStep` |
| 23 | A setting's row on a mod's page works as in Mod Settings, Undo and Default included | A page with a number, a switch and a list setting | `HubPageTab.drawSetting` |
| 24 | **From other mods** shows at the bottom of a ControlCore page only when a mod adds something there, and does not cover the status text or Close | A test mod that adds a button to Health: open Health, press **From other mods**, the button, then Back. Open Mods: no such button | `ControlPanel.ui` (`#HubExtras`), `ControlPanelPage.showTab` |
| 25 | Home and the Mod Hub share one place on the panel, and each is marked in the menu when it is open | `/cc-hub` opens on Home with its cards. Click Mod Hub, Mods, Home: the right page shows each time and the mark follows | `ControlPanelPage.showTab` and `selectTab` |
| 26 | The number on Home in the menu follows at once when an item is answered | With a test mod that posts an item with two answers: the menu shows 1. Answer it on Home: the item and the number are gone | `ControlPanelPage.buildMenu`, `HomePage` |
| 27 | A quoted text is one argument, its quotes reach ControlCore, and `--name=value` works after it | `/cc-shortcut-add "Say hi" "say hi" --confirm=true`, then `/cc-shortcuts`: it lists `Say hi: /say hi (asks first)` without quotes. The button on Home runs it at the second press | `ShortcutService.typed` and `unquoted` |
| 28 | Going from a player's Details to **From other mods** and **< Back** returns to the same Details, with an unsaved death rule still there | With a test mod that adds profile facts: open Details, change the rule without saving, open From other mods, press Back | `PlayerDetailsPage.build`, `ControlPanelPage.showBuiltIn` |
| 29 | **Favourite** fits on a setting's row next to **History**, in pt-BR and es-ES too, and its text changes at once | Mod Settings: press Favourite on a setting that has a History button. Home shows it with a working control. Press **Unfavourite** there: it is gone, and Mod Settings says **Favourite** again | `Setting*Row.ui`, `SettingRowEditor.showFavourite`, `ControlPanelPage.toggleFavourite` |
| 30 | A text field on Home sends what was typed when its Save is pressed, and a list opened from a card works two cards deep | As an admin, Home, **Change shortcuts**: type `/time set day`, Save. Open the new one, change its name, Save: the list and the button have the new name. Remove asks for a second press | `HubField.ui`, `HubPageTab.draw`, `ShortcutEditor` |
| 31 | The menu's group headings show above the first page of each group, and a hidden heading takes no room | As an admin, `/cc-hub`: You, Mods and Server, each once. As a player without admin rights: no Server | `MenuEntry.ui`, `ControlPanelPage.buildMenu` |
| 32 | Another page or card starts at the top (`ScrollChildIndexIntoView`), and the same page drawn again keeps its place. Hytale's own code only uses that property to show a selected row, and nothing in it says what a redraw does to the scroll | A long page: scroll down and flip a switch there, the place stays. Open a card, then another page: both start at the top | `HubPageTab.draw`. If a redraw jumps to the top, change only the elements that differ. If a page does not start at the top, `rebuild()` when the page changes |
| 33 | The time left on Home changes by itself, and scroll and typed text stay | With a test mod that posts an item for 3 minutes: open Home, type in a shortcut's field without saving, scroll and wait. The text counts down at most 30 seconds late, then says it is no longer available | `HubPageTab.showTimesLeft`, `WaitingTask` |
| 34 | A waiting item shows the sender's head, and only the initial with player heads off | Post an item with `from` an online player, look at Home, turn `controlcore:player-heads` off and look again | `HubPerson.ui`, `HubPageTab.drawPerson` |
| 35 | The looks reach the game with their pictures: `panel.png` in a `Kit.ui` finds `panel@2x.png` next to it, also when both are built at start | Player Prefs, Look: choose Grimoire, Blood Moon and Azure in turn. Buttons, boxes, lists and check marks have frames, with no red cross or white square | `LookFiles.sprites`, `tools/gen_looks.py` |
| 36 | Style, background and hint colour set after `$C.@TextField` and the other controls replace Hytale's own | Same: buttons, text fields, drop-down lists, sliders and scroll bars have the look's colours. In Slate nothing changed | The layouts, or `Kit.ui`: write the whole control there |
| 37 | An open page opens again in the new look, on the same page | Choose a look in Player Prefs: Player Prefs is open in it. Then a toast and a key capture have it too | `ThemesModule` |
| 38 | All text can be read in every look, also on the buttons while they are pressed. The tests check the middle of each frame, not its edge | Every page once in each look, in pt-BR and es-ES too | `tools/gen_looks.py` |
| 39 | The frames fit the lowest rows (26 pixels) without covering the text | Favourite and History on a setting's row, in the three new looks | `SPRITES` in `tools/gen_looks.py`: fewer pixels per texel |
| 40 | The menu scrolls when it has more pages than fit, and the scroll bar covers no names | With a test mod that adds 20 pages, pin them all: the last one can be reached and opened | `ControlPanel.ui` (`#Menu`), `MenuEntry.ui` |
| 41 | A page that fails shows its error with the mod's name, and the rest of the hub keeps working | With a test mod whose page throws: open it, then open Home and Health | `HubSession`, `HubPageTab` |
| 42 | Button texts are no longer cut off. The test measures with Hytale's font, but nobody has seen the buttons | History, Snapshots and Keymaps in pt-BR and es-ES, also while a button asks for the second press | The button's width in `ControlPanel.ui`, `TextsFitTest` |
| 43 | A tag added after Hytale loaded its items counts at its own workbenches, also in what the player's screen shows as craftable (`AssetExtraInfo.Data.putTags`, read in the source) | With a test mod whose recipe has `"ItemTag": "Material=controlcore:iron/bar"`: an iron bar is taken and a gold bar is not | `HytaleGameItems`. If it does not work, take the tag out of `docs/api.md`: only mods' own machines then take any mod's bar |
| 44 | An item file reloaded while the server runs keeps or gets its tag. An item whose `Parent` is a linked item would inherit the parent's tag then | Save an item file with `Ore_Iron` as its parent while the server runs, then try it in a recipe for `Material=controlcore:iron/ore`: it should not fit | `HytaleGameItems.markWith`. A restart always puts it right |
| 45 | The Materials page draws 30 cards and a card with four values, fields and lists at a usable speed, and Hytale's font has the sign in `g/cm³` | As an admin, `/cc-hub --page=controlcore:materials`: search `iron`, open it, set a density, press Back to default. Then as a player: the same page without fields or buttons | `MaterialWords.MOST` for fewer cards; the unit in `BuiltInMaterials` |

## 0.26.0

Rows 46 to 52 need two players: one owns a claim, the other is a stranger without admin rights.

| # | Guess | How to check | If it is wrong |
|---|---|---|---|
| 46 | Cancelling Hytale's block events stops a stranger from breaking, damaging and placing, and their screen shows the block again | As the stranger, inside the claim: hit a block, break one, place one. Nothing changes, also after joining again | `HytaleLandGate`: `BreakSystem`, `DamageSystem`, `PlaceSystem` |
| 47 | Refusing `UseBlockEvent.Pre` keeps chests, doors and benches closed | As the stranger: open a chest, a door and a bench. Then let everybody use the claim and try again: they open | `HytaleLandGate.UseSystem`. If it does not work, use the event of row 48 |
| 48 | Cancelling `InteractionChainStartEvent` stops buckets, hoes, watering cans and fertilizer, the item is kept, and the player's screen agrees | As the stranger: pour and take water inside the claim and just outside it. Both are refused. Far away both work | `HytaleLandGate.StartSystem`. If it does not work, buckets are a known gap, and the wiki and the Land page say so |
| 49 | Eating, fighting and dodging still work next to somebody else's claim. An interaction that leads back to itself counts as one that changes the land; none of the items in the installed game does | As the stranger, inside the claim: eat, swing a sword, dodge, shoot a bow | `HytaleLandGate.LandChanges` |
| 50 | Picking a ripe crop is refused, although Hytale calls it a use | As the stranger, in a claim everybody may use: pick a ripe crop. It stays | `HytaleLandGate.mayUse` |
| 51 | A large block at the edge of a claim is refused when any part of it reaches in, in every rotation | As the stranger, outside: place a bed or a large door so that half of it would stand inside | `HytaleLandGate.spots`. If it does not work, refuse large blocks at the edge |
| 52 | An explosion does no damage inside a claim, whether a player caused it or nobody did | Set off an explosive at the edge: only the outside is damaged | `HytaleLandGate`: `DamageSystem`, `NobodysDamageSystem` |
| 53 | A mod can break and place a block outside tick systems, and clients see it, with light, neighbours and connected blocks | With a test mod: break and place a fence, a torch and a two-block door from a world task | `HytaleWorldBlocks.set` |
| 54 | A large block broken at any of its parts goes as a whole, and a drop is given once | Break a bed or a large door at its second part: nothing is left, one drop | `HytaleWorldBlocks.at`, `remove` |
| 55 | The rolled drops are what a hand would get, also for crops, ores and blocks a player placed before | Break natural and player-placed stone, an ore and a ripe crop, by machine and by hand | `HytaleWorldBlocks.roll` |
| 56 | Events sent in the name of a player who is there reach other protection mods, and nothing else happens (no sound, item use or durability) | With a protection mod, let a machine of that player work on protected land | `HytaleWorldBlocks.othersAllow` |
| 57 | With the owner away, a protection mod that cancels the block damage event stops the machine | Log out, let the machine work on protected land | `HytaleWorldBlocks.othersAllow`. Say in the setting that it does not |
| 58 | A chest, furnace or other block with contents is refused, so nothing in it is lost | Point a machine at a full chest and at an empty one: both stay | `HytaleWorldBlocks.hasState` |
| 59 | A click on the Land page or a claim command reads where the player stands at once, also when it arrives on the world thread | Stand in a chunk and claim it from the page and with `/cc-claim`: the page shows it at once and nothing hangs | `HytalePlayerAdmin.onWorldThread`; the answer already falls back to the chat (`ClaimDesk.now`, `reply`) |
| 60 | The reach asked about covers every block a bucket or hoe can change | Beside a stranger's claim, use a bucket at the very edge of its reach, towards the claim: nothing changes | `HytaleLandGate.mayStart`: add to the reach |
| 61 | A projectile or other thing with no player that changes a block in the shooter's own claim is refused, as it is today | Shoot or throw at a block in your own claim with something that changes blocks | `HytaleLandGate`: find the shooter and ask for them |
| 62 | A growing crop's block carries only its `FarmingBlock` and position, so a machine may break it; a ripe one gives its `Soft` drops | By machine, break a young crop, a ripe one and one that is regrowing after harvest; compare with breaking by hand | `HytaleWorldBlocks.isCropOnly` |
| 63 | An action that is already on the world's thread runs at once, and teleport, bring and opening an inventory still work from there | From the Players tab, teleport to a player, bring a player and open a player's inventory | `HytalePlayerAdmin.onWorldThread`: always hand the work to `world.execute` again |
| 64 | The frequencies on the Land page draw and work: the name field, the card, the public switch and delete on a second press | Make, publish, rename and delete one from the page; with 30 or more on a server, open it as an admin and search | `FrequencyPart` |

## 0.27.0

| # | Check in game | If it is wrong |
|---|---|---|
| 65 | Turn on slowdown protection, set `/world tps` high enough that the server cannot keep up: after a minute the view distance drops for players online, without a restart, and `config.json` still has your value | `HytaleLoadControl.setViewDistance` |
| 66 | With "also stop creature spawning" on, no creatures, camps or bosses appear while lowered, and all come back after | `HytaleLoadControl.setSpawning` |
| 69 | While lowered, the Health page shows Slowdown protection with its buttons on the rows, Restore now asks for a second press, and the view distance row in the server config says what it is normally | `HealthTab`, `ServerConfigEditor.note` |
| 67 | Player B ignores A; A writes in public chat: B does not see it, everybody else does, and it still shows in recent chat | `HytaleChatGate.hideFromThoseWhoIgnore` (and whether another chat mod rebuilds the targets) |
| 68 | `/cc-msg B don't move, I'm here` arrives whole; `/cc-msg B 'tis late` gets Hytale's own error | `CommandTextTest`; if apostrophes fail, take the text from `CommandContext.getInputString` |
| 70 | `/cc-tpa B`, B accepts: after 3 seconds standing still you arrive beside B. Walking more than a block cancels it, and so does dying or a fight | `HytalePlayerAdmin.teleportTo`, `stance` |
| 71 | B flying, falling, swimming, riding, on a ledge over lava or water, or on a half block or stairs: accepting says "You can't teleport there" only for the unsafe ones. Also on a block that hurts, and as a traveller sitting, in a boat or riding a creature: refused. A trap that hurts without saying so in its block data is not caught | `HytalePlayerAdmin.onFoot`, `firm`, `mounted` |
| 72 | A mod's History entry reads "ModName (Group:Name)", with ", for Player" after it, in the panel, and the mod is found by the id `Group:Name`. With a mod that calls `history().record`, open History. Clear History and read the message. Its text shows as written, with no markup read | `HytaleModCatalog.running`, `mods` |
| 73 | B accepts, and the traveller dies (or sits down on something) between that and the arrival: nobody is moved and the traveller is told. No test can reach this check | `HytalePlayerAdmin.teleportTo` |
| 74 | While a world is being removed with players in it, HUD parts, toasts, chunk limits and the view distance still update in the other worlds, and the log does not fill up | `WorldTasks` |
| 75 | With players on, load a plugin that records into History in its `start()`: the entry is there. Then unload a plugin while the Mods page is open and History is being recorded: the server does not freeze | `HytaleModCatalog` |
| 76 | Hide your HUD with its toggle, leave, and join again: the HUD is shown. Change world with it hidden: it stays as it was, and toasts still arrive after the change | `HytalePlayers.connection` |
| 77 | Disconnect while joining (close the client as the world loads), then join again: no session stays open and playtime does not run while away. With temporary logging, check that ready, add-to-world and disconnect carry the same `PlayerRef` object. So far this is from reading Hytale's code only | `HytaleGameEvents.Connections` |
| 78 | On Windows (elsewhere this does not block the save) make `Maintenance.json` read-only, turn maintenance on: Health, the maintenance bar and `/cc-maintenance status` say "Not saved yet" for an admin, not for a player. Make it writable: the warning goes within 75 seconds | `LatestWrite` |
| 79 | Turn maintenance on with a MOTD and kill the server process at once, then start it: note whether maintenance is on, and that the old MOTD is either still there or comes back with `/cc-maintenance off` | `MaintenanceService` |
| 80 | With the server folder on a slow or stopped network disk, turn maintenance on and stop the server: the stop ends within a few seconds and the log says what was not written. Reload only the mod while the disk hangs: the mod starts, and the newer state is on disk afterwards. Accepted limit: a mod that reads the file before the hung write lands runs on the older state until the next restart | `LatestWrite.stop` |
| 81 | On Windows make `Slowdown.json` read-only while the server cannot keep up: Health shows "Not saved yet" for Slowdown protection and no value is lowered. Make it writable: within 75 seconds the warning goes and the next step is taken | `SlowdownService`, `LatestWrite` |
| 82 | With check 78 still read-only, open Home as an admin: it warns. A player sees no warning | `HealthTab`, `HomePage` |
| 83 | Turn maintenance on with a MOTD, make the server config unwritable, turn it off: the page says the old MOTD could not be put back. Make it writable: the old MOTD returns within 75 seconds | `MaintenanceService` |
| 84 | While values are lowered, damage `Slowdown.json` and restart: the file is moved aside, Saves says so, and slowdown protection still runs. A value that was lowered stays lowered: set it back by hand | `JsonSlowdownStore` |
