# To check in game

What ControlCore assumes about Hytale from reading the 0.8.3 server source, and nobody has seen working yet. The owner
checks all of it in one big test, after the four mods are built. Take a row out when it has been seen, and note the
result in the changelog or the design.

Rules: a guess sits behind one small class, so a wrong one costs that class. Compiling and unit tests are not proof.

**Before the first server run:** `ControlCore-HytaleMod-api-0.27`, which MultiversalTale and HelixCore build against, must be at the 0.27.0 commit under test.

No row is proven fully by a test: each one is about what Hytale, the disk or a player's screen does.

The owner tests through screens only. A row that still needs typing says so in its text: "(console or chat check, optional: needs typing)" for a command of ControlCore, and the reason for anything else.

## First: the way into the panel

Check this before every other row: all the others need the panel.

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 100 | 0.27.0 | Ctrl+F opens the panel for a brand-new player, and nothing else happens: nothing is mined, hit or used | Join with an account that has never opened the panel, on the default keys (Keymaps untouched). Join once and read the chat hint: "Press ... to open the ControlCore panel without typing. If that does not work, type /prefs." Then press Ctrl+F in each case: with an empty hand looking at the sky; looking at a block, then at an NPC; holding a pickaxe, then a sword; in Adventure; in Creative walking, then flying; with the game's Crouch behaviour set to Toggle; holding an item with its own use (food, a bow, a bucket). Must see, in every case: the panel opens, no block is mined or damaged, nobody is hit, the item is not used, and crouch is as it was | Stop the other checks that need the panel only if no case opens it. If some cases open it, go on and note which cases fail and what happened (mined, hit, item used, crouch changed). If CustomInventory is installed, its ControlCore button opens the panel: use it to go on. Otherwise the console or typing `/prefs` is the only way in: report it to the lead (the fix is a second default key or a usable item, neither built). `KeymapsModule` (default keys), `KeyDetector` (infrastructure input), `PanelHintOnJoin` |

## A. One player alone

One sitting on a server with no other mods. Admin rights are taken away from yourself where a row asks for a player without them. Riskiest first: the panel has to open before anything else can be checked, then what changes the server or a player's state, then what only looks wrong.

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 11 | 0.24.0 | A layout built at start (looks) opens like one from the jar | Open the panel: every page has its colours and icons | `LookFiles` |
| 12 | 0.24.0 | The menu's rows take a click over their whole area, icon and name included (a `Button` with children) | Click an entry on its icon, its name and its empty end | `MenuEntry.ui`: a `TextButton` behind the icon |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 85 | 0.22.0 | Keep items. Be in Adventure (Creative never loses items) with a few stacks of stone and a tool, and note the amounts and the tool's durability. On your own Details page set **On death** to **Keep items**, press **Save**, then die. Must see: Every stack and the durability are as before, and nothing lies where you died | `DeathRuleSystem` in `HytaleDeathGate` |
| 86 | 0.22.0 | Drop everything: the same, with **Drop everything**. Must see: Everything that can drop is gone from your inventory and lies where you died. Gear wear is whatever the game does in that world | `DeathRuleSystem` in `HytaleDeathGate` |
| 87 | 0.22.0 | Custom: the same, with **Custom**, items lost 30 and gear wear 40, and a stack of 100 and a single item among your things. Must see: About 30 of the 100 are lost, the single item is lost too (above 0, every stack that can drop loses at least 1), and the tool loses 40% durability | `DeathRuleSystem` in `HytaleDeathGate` |
| 88 | 0.22.0 | Server level. Set your own rule to **Default** and the world's to **Default**. In Server Configs, config.json view, **On death**, set the server rule to **Keep items**, then die in an ordinary world. Must see: Nothing is lost, and your Details page says **Now: Keep items (server rule; places that keep items still do)** | `PlayerDeathRules.configured`, `DeathRules.resolve` |
| 89 | 0.22.0 | World over server. Leave the server on **Keep items** and set this world's rule (Worlds, **On death**) to **Drop everything**, then die. Then die in another world that has no rule of its own. Must see: Everything drops in the first world and nothing is lost in the other. Details names the world's rule in the first | `PlayerDeathRules.configured`, `DeathRules.resolve` |
| 90 | 0.22.0 | Player over world, and **Default** passing on. In that first world set your own rule to **Keep items** and die. Set it back to **Default** and die. Then set the world and the server to **Default** too and die. Must see: First nothing is lost (your rule), then everything drops (the world's), then the game's own penalty applies and Details says **Now: the game's own rule for the place** | `DeathRules.resolve` |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 65 | 0.27.0 | Turn on slowdown protection (Mod Settings, Slowdown protection), set `/world tps` high enough that the server cannot keep up (Hytale's own command, no screen: needs typing, or any other way to make the server lag): after a minute the view distance drops for players online, without a restart, and `config.json` still has your value | `HytaleLoadControl.setViewDistance` |
| 66 | 0.27.0 | With "also stop creature spawning" on, no creatures, camps or bosses appear while lowered, and all come back after | `HytaleLoadControl.setSpawning` |
| 69 | 0.27.0 | While lowered, the Health page shows Slowdown protection with its buttons on the rows, Restore now asks for a second press, and the view distance row in the server config says what it is normally | `HealthTab`, `ServerConfigEditor.note` |
| 79 | 0.27.0 | Turn maintenance on with a MOTD and kill the server process at once, then start it: note whether maintenance is on (Players, Whitelisted filter, maintenance bar), and that the old MOTD is either still there or comes back with **Maintenance off** on the same bar | `MaintenanceService` |
| 77 | 0.27.0 | Disconnect while joining (close the client as the world loads), then join again: no session stays open and playtime does not run while away. With temporary logging, check that ready, add-to-world and disconnect carry the same `PlayerRef` object. So far this is from reading Hytale's code only | `HytaleGameEvents.Connections` |

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 59 | 0.26.0 | A click on the Land page or a claim command reads where the player stands at once, also when it arrives on the world thread | Stand in a chunk and press **Claim this chunk** on the Land page: the page shows it at once and nothing hangs. The command path is the one that arrives on the world thread: `/cc-claim` in another chunk (console or chat check, optional: needs typing) | `HytalePlayerAdmin.onWorldThread`; the answer already falls back to the chat (`ClaimDesk.now`, `reply`) |
| 61 | 0.26.0 | A projectile or other thing with no player that changes a block in the shooter's own claim is refused, as it is today | Shoot or throw at a block in your own claim with something that changes blocks | `HytaleLandGate`: find the shooter and ask for them |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 76 | 0.27.0 | Hide your HUD with its toggle, leave, and join again: the HUD is shown. Change world with it hidden: it stays as it was, and toasts still arrive after the change | `HytalePlayers.connection` |

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 7 | 0.23.0 | Only a hit with an attacker counts as combat, given or taken, with an arrow too | A HUD rule for `combat`. Hit a mob, get hit, shoot: it switches. Fall or hold your breath too long: it doesn't | `CombatSystem` |
| 8 | 0.23.0 | A blocked hit counts, even when it does no damage (`Damage.BLOCKED`) | Block a hit with a shield: the rule switches | `CombatSystem` |
| 16 | 0.24.0 | Hytale dismisses the panel however it closes (Close, Escape, another page, leaving), and `Last page used` follows | Set Panel start tab to `Last page used`. Open Health, press Escape, press Ctrl+F: Health is open. Again with Close, and after detecting a key in Keymaps | `ControlPanelPage.onDismiss`, `HubSessions` |
| 25 | 0.24.0 | Home and the Mod Hub share one place on the panel, and each is marked in the menu when it is open | Ctrl+F opens on Home with its cards (Panel start tab on Home). Click Mod Hub, Mods, Home: the right page shows each time and the mark follows | `ControlPanelPage.showTab` and `selectTab` |
| 13 | 0.24.0 | Style and icon set from code reach a menu row (`ButtonStyle` and label styles from `Kit.ui`) | The open page is marked in the menu, and the mark moves with each click | `ControlPanelPage.showTab` and `buildMenu` |
| 31 | 0.24.0 | The menu's group headings show above the first page of each group, and a hidden heading takes no room | As an admin, press Ctrl+F: You, Mods and Server, each once. As a player without admin rights: no Server | `MenuEntry.ui`, `ControlPanelPage.buildMenu` |
| 32 | 0.24.0 | Another page or card starts at the top (`ScrollChildIndexIntoView`), and the same page drawn again keeps its place. Hytale's own code only uses that property to show a selected row, and nothing in it says what a redraw does to the scroll | A long page: scroll down and flip a switch there, the place stays. Open a card, then another page: both start at the top | `HubPageTab.draw`. If a redraw jumps to the top, change only the elements that differ. If a page does not start at the top, `rebuild()` when the page changes |
| 15 | 0.24.0 | Players fills the page without running past the footer, with the form open too | Players: list alone, with **+ Player action**, with the Whitelisted filter | `LIST_ALONE` and `LIST_WITH_FORM` in `PlayersTab` |
| 30 | 0.24.0 | A text field on Home sends what was typed when its Save is pressed, and a list opened from a card works two cards deep | As an admin, Home, **Change shortcuts**: type `/time set day`, Save. Open the new one, change its name, Save: the list and the button have the new name. Remove asks for a second press | `HubField.ui`, `HubPageTab.draw`, `ShortcutEditor` |
| 27 | 0.24.0 | A quoted text is one argument, its quotes reach ControlCore, and `--name=value` works after it | `/cc-shortcut-add "Say hi" "say hi" --confirm=true`, then `/cc-shortcuts`: it lists `Say hi: /say hi (asks first)` without quotes. The button on Home runs it at the second press (console or chat check, optional: needs typing; the screen way, Home, **Change shortcuts**, is row 30) | `ShortcutService.typed` and `unquoted` |
| 29 | 0.24.0 | **Favourite** fits on a setting's row next to **History**, in pt-BR and es-ES too, and its text changes at once | Mod Settings: press Favourite on a setting that has a History button. Home shows it with a working control. Press **Unfavourite** there: it is gone, and Mod Settings says **Favourite** again | `Setting*Row.ui`, `SettingRowEditor.showFavourite`, `ControlPanelPage.toggleFavourite` |
| 64 | 0.26.0 | The frequencies on the Land page draw and work: the name field, the card, the public switch and delete on a second press | Make, publish, rename and delete one from the page; with 30 or more on a server, open it as an admin and search | `FrequencyPart` |
| 35 | 0.24.0 | The looks reach the game with their pictures: `panel.png` in a `Kit.ui` finds `panel@2x.png` next to it, also when both are built at start | Player Prefs, Look: choose Grimoire, Blood Moon and Azure in turn. Buttons, boxes, lists and check marks have frames, with no red cross or white square | `LookFiles.sprites`, `tools/gen_looks.py` |
| 36 | 0.24.0 | Style, background and hint colour set after `$C.@TextField` and the other controls replace Hytale's own | Same: buttons, text fields, drop-down lists, sliders and scroll bars have the look's colours. In Slate nothing changed | The layouts, or `Kit.ui`: write the whole control there |
| 37 | 0.24.0 | An open page opens again in the new look, on the same page | Choose a look in Player Prefs: Player Prefs is open in it. Then a toast and a key capture have it too | `ThemesModule` |
| 38 | 0.24.0 | All text can be read in every look, also on the buttons while they are pressed. The tests check the middle of each frame, not its edge | Every page once in each look, in pt-BR and es-ES too | `tools/gen_looks.py` |
| 39 | 0.24.0 | The frames fit the lowest rows (26 pixels) without covering the text | Favourite and History on a setting's row, in the three new looks | `SPRITES` in `tools/gen_looks.py`: fewer pixels per texel |
| 42 | 0.24.0 | Button texts are no longer cut off. The test measures with Hytale's font, but nobody has seen the buttons | History, Snapshots and Keymaps in pt-BR and es-ES, also while a button asks for the second press | The button's width in `ControlPanel.ui`, `TextsFitTest` |

Screens added in 0.27.0, one player, screens only. Rows 104 to 107 and 112 need a player who holds one permission node (none for 104) and is not an admin: set it up as at the top of this group (Players, **+ Player action**, **Give group a permission**, the node named in the row), then take admin away from yourself. If you cannot, use a second account.

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 101 | 0.27.0 | The hint about opening the panel comes once, and not again once it was shown or the panel was opened | Join with an account that has not seen it: the chat line "Press ... to open the ControlCore panel without typing. If that does not work, type /prefs." arrives once. Leave and join again: no line. Do the same with an account that opened the panel (row 100) before it left: no line | `PanelHintOnJoin`, `ControlPanelSettings.hintDone` and `markHintDone` |
| 102 | 0.27.0 | The claim name field decides which claim a chunk goes to when two claims touch it | On Land, type `A` in the claim name field and press **Claim this chunk**; walk two chunks on, type `B`, claim again; stand on the chunk between them, empty the field and press **Claim this chunk**: the answer says more than one claim touches this chunk (its text mentions `--name`: on the page the field is what says which). Type `A`, press it again: "A now has 2 chunks." and the chunk is in A only | `ClaimDesk.claimHere`, `LandPage` (`chosenName`) |
| 103 | 0.27.0 | An admin sets a claim limit by a player's name, and empties it again | As an admin, on Land (All claims): type your own name in **Player to set a claim limit for (name)** and `3` in **Chunks that player may claim (empty: normal)**: "<name> may claim 3 chunks." and **Chunks used** reads `n / 3`. Empty the second field: the normal number is back. Without admin rights, neither field is there | `LandPage.limit`, `ClaimDesk.limit` |
| 105 | 0.27.0 | A player with only `ofatech.controlcore.restart` can restart with a reason and a typed delay | Ctrl+F, Health: the restart part with the fields **Countdown: 10s to 24h (empty: default)** and **Reason (shown to players)** and the buttons **Restart** and **Cancel restart**. Type `abc` as the countdown, press **Restart** twice: "'abc' is not a countdown. Use 10s to 24h, for example 30s, 5m or 1h." Type `5m` and `Update`, press **Restart**: "Press Restart again to confirm: ...", press again: "Restart in 5m. Everyone is warned." and the warning bar reads "Server restarting in ...: Update". Press **Cancel restart**: "Restart cancelled." (Do cancel it, or the server stops.) The next scheduled restart shows there too if one is set | `RestartControls`, `RestartService` |
| 106 | 0.27.0 | A player with only `ofatech.controlcore.maintenance` runs maintenance from Health | Ctrl+F, Health: the maintenance bar with the fields **Kick message (empty: default)**, **MOTD (empty: keep it)**, **Off after: 30m, 2h, 1d... (empty: never)** and the button **Maintenance on**, and "Maintenance mode: off. Turning it on kicks everyone who may not join during maintenance." Type `30m` in the third field and any MOTD, press **Maintenance on** (it asks "Press Maintenance on again to confirm: ...") and again: "Maintenance mode is on: ..." and the status says "until" a time half an hour on. The MOTD is not changed ("The MOTD was not changed: only admins may change it."). **Maintenance off**: "Maintenance mode is off. Everyone can join again." | `ControlPanelService` (`maintenance.viewedBy`), `MaintenanceService` |
| 107 | 0.27.0 | A player with only `ofatech.controlcore.history` opens the panel and finds History, and no more | Ctrl+F: the panel opens on your start page (Home by default). History is in the menu under Server, with no Health, Players, Permissions, Automation, Mod Settings or Server Configs. Click it: it lists the changes with no **Roll back** buttons and no **Delete:** field | `HubMenu.shown`, `ControlPanelService.mayOpenAdminPanel` |
| 108 | 0.27.0 | A new rule can be saved turned off | Automation, **+ New rule**: choose any trigger and action, untick **Turn the rule on when saved**, press **Save rule**: "Saved rule <name>." and its row offers **Turn on** (not **Turn off**). Make a second rule with the box ticked: its row offers **Turn off**. The first one does not run until turned on | `AutomationTab` (`createOn`), `AutomationService.save` |
| 109 | 0.27.0 | The minutes typed beside Pause are used: 2000 is refused, 240 is taken | Turn on slowdown protection (Mod Settings, Slowdown protection). Health, Slowdown protection: type `2000` in **Pause minutes, 1 to 1440 (empty: 60)**, press **Pause 1 h**: "A pause is from 1 minute to 24 hours." Type `240`: "Slowdown protection is paused for 240 minutes." and the state reads "Paused until ..." four hours on. Empty field on a later pause: 60 minutes | `HealthTab` (`SlowdownMinutes`), `DiagnosticsService`, `SlowdownService.pause` |
| 110 | 0.27.0 | Several keys typed in the new-bind form, separated by `\|`, are all alternatives | As an admin, Keymaps, Server defaults, **+ New bind**: name `alt-test`, type `ctrl+f \| g` in the keys field (hint "or type the keys: ctrl+shift+f \| g (\| separates alternatives)"), a command such as `say hi`, **Save bind**: the status names both keys. In the game G runs it (Ctrl+F also opens the panel: do not press it here). Remove it afterwards with **Remove** | `KeyBindForm`, `KeymapsEditor`, `KeyBinds` parsing |
| 111 | 0.27.0 | Saving a bind under a name that exists says "Replaced." | The same form: name `alt-test` again with another command, **Save bind**: the status starts with "Replaced." and the list has one `alt-test`, with the new command | `KeymapsEditor` (`keys.replaced`) |
| 112 | 0.27.0 | A player with only `ofatech.controlcore.debug` sees the probe buttons, and nobody else does | Keymaps, Server defaults: "Debug tools (only shown to you):" with **Input probe** (**Start input probe**, then **Stop input probe**) and **Open key test**. **Open key test** shows the code of every key pressed. Without the node: no such heading | `KeymapTools.buildDebugTools`, `ControlPanelPage` (`inputProbe`). If a holder of only this node does not reach Keymaps, Server defaults, say so |
| 113 | 0.27.0 | **Show older changes** reaches rows past the first 200, they can be rolled back, and the history can be cleared by days | On a server whose History has more than 200 rows (change a setting back and forth until it has): below the list, **Show 200 older changes**; press it: older rows appear. **Roll back** on an older row: it is marked rolled back. As an admin, type `30` in **Delete:**, press **Clear**: "Press Clear again to delete these changes: Older than 30 days." Press again: "Deleted n change(s) older than 30 days." Type `5000`: "'5000' is not a number of days (1 to 3650) or all." | `HistoryTab` (`OLDER`, `clear`), `ClearHistoryCommand.age` |
| 123 | 0.27.0 | The whitelist requirement is switched from the bar on Players | Alone, as the server's admin: Players, choose the **Whitelisted** filter: the bar reads "Whitelist required to join: off. Anyone who isn't banned can join." Press **Require whitelist**: it reads "... on. Only whitelisted players can join." and the button reads **Stop requiring**. Press it again, so nobody is locked out | `PlayersTab`, `PlayerAccess.requireWhitelist` |
| 124 | 0.27.0 | A toast and a warning bar can be sent from the Send message form | Alone: Automation, **Send message**: the form "Send a toast or warning bar now" opens. Choose yourself, a toast, write a text, **Send**: the toast shows. Do it again as a warning bar with a number of seconds: the bar shows and goes away. Choose clear: the fields for style and text hide | `AutomationTab`, `NotificationService` |
| 125 | 0.27.0 | The group list of the player action form works in Portuguese | Set the game to Portuguese (Brazil). Jogadores, open the action form, choose **Adicionar ao grupo**: the group list opens, the chosen group stays chosen after the form redraws, and the line under it lists that group's permissions or says it has none | `PlayerActionForm` |

## B. Needs a second player

Land protection first, then teleports, then messages.

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 46 | 0.26.0 | Cancelling Hytale's block events stops a stranger from breaking, damaging and placing, and their screen shows the block again | As the stranger, inside the claim: hit a block, break one, place one. Nothing changes, also after joining again | `HytaleLandGate`: `BreakSystem`, `DamageSystem`, `PlaceSystem` |
| 47 | 0.26.0 | Refusing `UseBlockEvent.Pre` keeps chests, doors and benches closed | As the stranger: open a chest, a door and a bench. Then let everybody use the claim and try again: they open | `HytaleLandGate.UseSystem`. If it does not work, use the event of row 48 |
| 48 | 0.26.0 | Cancelling `InteractionChainStartEvent` stops buckets, hoes, watering cans and fertilizer, the item is kept, and the player's screen agrees | As the stranger: pour and take water inside the claim and just outside it. Both are refused. Far away both work | `HytaleLandGate.StartSystem`. If it does not work, buckets are a known gap, and the wiki and the Land page say so |
| 52 | 0.26.0 | An explosion does no damage inside a claim, whether a player caused it or nobody did | Set off an explosive at the edge: only the outside is damaged | `HytaleLandGate`: `DamageSystem`, `NobodysDamageSystem` |
| 51 | 0.26.0 | A large block at the edge of a claim is refused when any part of it reaches in, in every rotation | As the stranger, outside: place a bed or a large door so that half of it would stand inside | `HytaleLandGate.spots`. If it does not work, refuse large blocks at the edge |
| 50 | 0.26.0 | Picking a ripe crop is refused, although Hytale calls it a use | As the stranger, in a claim everybody may use: pick a ripe crop. It stays | `HytaleLandGate.mayUse` |
| 60 | 0.26.0 | The reach asked about covers every block a bucket or hoe can change | Beside a stranger's claim, use a bucket at the very edge of its reach, towards the claim: nothing changes | `HytaleLandGate.mayStart`: add to the reach |
| 49 | 0.26.0 | Eating, fighting and dodging still work next to somebody else's claim. An interaction that leads back to itself counts as one that changes the land; none of the items in the installed game does | As the stranger, inside the claim: eat, swing a sword, dodge, shoot a bow | `HytaleLandGate.LandChanges` |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 71 | 0.27.0 | B flying, falling, swimming, riding, on a ledge over lava or water, or on a half block or stairs: accepting says "You can't teleport there" only for the unsafe ones. Also on a block that hurts, and as a traveller sitting, in a boat or riding a creature: refused. A trap that hurts without saying so in its block data is not caught | `HytalePlayerAdmin.onFoot`, `firm`, `mounted` |
| 70 | 0.27.0 | On People, A presses **Go to** on B's card and B presses **<A's name> wants to come to you: Accept**: after 3 seconds standing still you arrive beside B. Walking more than a block cancels it, and so does dying or a fight | `HytalePlayerAdmin.teleportTo`, `stance` |
| 73 | 0.27.0 | B accepts, and the traveller dies (or sits down on something) between that and the arrival: nobody is moved and the traveller is told. No test can reach this check | `HytalePlayerAdmin.teleportTo` |

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 63 | 0.26.0 | An action that is already on the world's thread runs at once, and teleport, bring and opening an inventory still work from there | From the Players tab, teleport to a player, bring a player and open a player's inventory | `HytalePlayerAdmin.onWorldThread`: always hand the work to `world.execute` again |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 74 | 0.27.0 | While a world is being removed with players in it, HUD parts, toasts, chunk limits and the view distance still update in the other worlds, and the log does not fill up | `WorldTasks` |
| 67 | 0.27.0 | Player B ignores A; A writes in public chat: B does not see it, everybody else does, and it still shows in recent chat | `HytaleChatGate.hideFromThoseWhoIgnore` (and whether another chat mod rebuilds the targets) |
| 68 | 0.27.0 | On People, open B's card and write `don't move, I'm here` and then `'tis late` in **Message**: both arrive whole. Typed, `/cc-msg B don't move, I'm here` arrives whole and `/cc-msg B 'tis late` gets Hytale's own error (console or chat check, optional: needs typing) | `CommandTextTest`; if apostrophes fail, take the text from `CommandContext.getInputString` |

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 9 | 0.23.0 | A hit that is refused doesn't count | With PvP off, hit another player, needs two players: neither is in combat | `CombatSystem` |
| 14 | 0.24.0 | The rows made narrower for the menu still show all their text, in pt-BR and es-ES too | Keymaps with a changed key (Undo is on the second line now), Players with a banned and muted player, a player's Details with Custom death rules | `SettingKeyRow.ui`, `PlayerRow.ui`, `PlayerProfile.ui` |

Screens added in 0.27.0, two players, screens only (A is an admin, B an ordinary player unless the row says otherwise).

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 114 | 0.27.0 | A length typed beside the list is used for a mute and a ban | A: Players, **+ Player action**, choose Mute, type B's name, leave the list on Permanent, type `90m` in the field "Or type: 30m, 12h, 3d, 2w", **Apply**: "Muted B: ..." with about 1 h 30 m, not permanent. B writes in chat: "You are muted until ...". Unmute, then choose Ban with B's name and `2h`: "Banned B (...)." with 2 hours, and B is sent away. Type `5x` instead: "'5x' is not a ban length. Use permanent or a number with m, h, d or w, for example 30m, 12h, 7d." Unban B afterwards | `PlayerActionForm` (`lengthText`), `PlayerAction.Input`, `BansService`, `PlayersService` |
| 115 | 0.27.0 | The Reply field on People answers the last player who wrote | Before anyone writes to A: People has no **Reply to ...** field. B writes to A (B: People, B's card for A, **Message**). A: People now has **Reply to B**; A types a text and confirms: A sees "To B: ...", B sees "From A: ..." in chat. A then ignores B (**Ignore** on B's card) and tries to reply: "You ignore that player. Stop ignoring them to write." | `PeoplePage` (`reply`), `MessageService.reply` |
| 116 | 0.27.0 | A player who is offline can be ignored by name | B leaves the game. A: People, **Ignore a player by name**, type B's name, confirm: "You now ignore B." and **You ignore** lists **Stop ignoring B**. B joins: A does not see B's chat. Type a name nobody had: "No player by that name is known." Press **Stop ignoring B**: "You no longer ignore B." | `PeoplePage` (`ignore-name`), `MessageService.known` |
| 117 | 0.27.0 | A moderator with only `ofatech.controlcore.players.kick` opens the panel and can kick, and nothing else | B (not an admin) gets only that node (A: Players, **+ Player action**, **Give group a permission**). B presses Ctrl+F: the menu has Players and no Health, Permissions, History, Automation, Mod Settings or Server Configs. Players lists the players with **Kick** and no **Ban**, **Unban**, **Game mode**, **Teleport to**, **Bring**, **Open inventory** or **Details**. Kicking A (an admin) says "Only admins can do that to A." Kicking a third ordinary player works: "Kicked C." | `PlayerGuard.maySee`, `PlayerGuard.rights`, `PlayersTab` |
| 118 | 0.27.0 | Every button on People answers with a success line | A on People, B's card: **Ignore**: "You now ignore B."; **Stop ignoring B**: "You no longer ignore B."; **Message** with `hi`: "To B: hi"; **Go to**: "Asked B. The request ends in 60 seconds." B on People: the request shows **A wants to come to you: Accept** and **Deny A**. B presses **Deny A**: "You said no to A." A asks again, B presses Accept: "Accepting the request from A." A asks B again and presses **Take back the request to B**: "Your teleport request is taken back." No press ends with an empty line | `PeoplePage` (`reply`, `echo`, `ask`), `HubReply` |
| 119 | 0.27.0 | Public frequencies are shown read-only to other players | A: Land, **New frequency**, type `radio`, confirm; open its card and switch on **Everybody may use it**. B: Land, under **Public frequencies** the card `radio` shows its name and **Owner** A, and no **Name** field, no **Everybody may use it** switch and no **Delete**. B has no **All frequencies** heading. A switches it off: B's card is gone after B opens Land again | `FrequencyPart.addOthers`, `FrequencyService.all` |
| 126 | 0.27.0 | A frozen player cannot move, and is told | A: Players, **+ Player action**, **Freeze (online)**, B. B cannot move and gets the toast "A froze you. You can't move for now.". A: **Unfreeze**: B moves again and is told | `PlayerGuard`, `HytaleWorlds` |
| 127 | 0.27.0 | **Kick** on a player's row asks a second press and then kicks | B is online and A is an admin: Players, press **Kick** on B's row: "Press Kick again to kick B. The reason field is used as the message." and B stays. Press **Kick** again: B is disconnected and A reads "Kicked B." | `PlayersTab` |

## C. Needs a test mod, a protection mod, or a broken or read-only file

First what could lose blocks or items, then links between mods, then damaged and read-only files, then mods' own pages.

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 58 | 0.26.0 | A chest, furnace or other block with contents is refused, so nothing in it is lost | Point a machine at a full chest and at an empty one: both stay | `HytaleWorldBlocks.hasState` |
| 56 | 0.26.0 | Events sent in the name of a player who is there reach other protection mods, and nothing else happens (no sound, item use or durability) | With a protection mod, let a machine of that player work on protected land | `HytaleWorldBlocks.othersAllow` |
| 57 | 0.26.0 | With the owner away, a protection mod that cancels the block damage event stops the machine | Log out, let the machine work on protected land | `HytaleWorldBlocks.othersAllow`. Say in the setting that it does not |
| 53 | 0.26.0 | A mod can break and place a block outside tick systems, and clients see it, with light, neighbours and connected blocks | With a test mod: break and place a fence, a torch and a two-block door from a world task | `HytaleWorldBlocks.set` |
| 54 | 0.26.0 | A large block broken at any of its parts goes as a whole, and a drop is given once | Break a bed or a large door at its second part: nothing is left, one drop | `HytaleWorldBlocks.at`, `remove` |
| 55 | 0.26.0 | The rolled drops are what a hand would get, also for crops, ores and blocks a player placed before | Break natural and player-placed stone, an ore and a ripe crop, by machine and by hand | `HytaleWorldBlocks.roll` |
| 62 | 0.26.0 | A growing crop's block carries only its `FarmingBlock` and position, so a machine may break it; a ripe one gives its `Soft` drops | By machine, break a young crop, a ripe one and one that is regrowing after harvest; compare with breaking by hand | `HytaleWorldBlocks.isCropOnly` |
| 1 | 0.23.0 | Two mods that don't list each other can call each other's classes once the server has started, in either loading order, sharing one copy of each class (`PluginBridgeClassLoader`) | `spikes/links-test`, needs no player. Its README has the steps and the expected lines | No second version is built. Fallback: the loading order HelixCore, TechnicalCore, MultiversalTale, where the later mod lists the earlier one as optional, and what the earlier one needs goes through `links().askFirst` or `askAll`. ControlCore's code stays; the manifests and the owner of some links change |
| 2 | 0.23.0 | `BootEvent` arrives once, after every mod has started | Same test: `ServerStarted count=1` | `HytaleGameEvents.register`: send `ServerStarted` from another event. Links and the clash lines hang on it |
| 3 | 0.23.0 | At that moment `PluginManager` reports the other mods as running, with their versions | Start with a mod that has a link: its line says `on`. Then ask for a version that is too high: the line says which one was found | `HytaleModCatalog.state` |
| 94 | 0.28.0 | Hytale drops the whole `Settings.json` for one wrong value, as the check says | Set `"ControlPanelEnabled": "yes"` in `Settings.json` and restart. Must see: all its settings are on their defaults, and Health, **Settings files**, **Check again** says none of the file is used | `HytaleSettingsProvider` |
| 95 | 0.28.0 | A machine cannot break a block that no tool gathers | With a test mod, point a machine at a portal and at stone. Must see: the portal stays and the machine gets `Blocks.Refused` | `HytaleWorldBlocks.unbreakable` |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 84 | 0.27.0 | While values are lowered, damage `Slowdown.json` and restart: the file is moved aside, Saves says so, and slowdown protection still runs. A value that was lowered stays lowered: set it back by hand | `JsonSlowdownStore` |
| 81 | 0.27.0 | On Windows make `Slowdown.json` read-only while the server cannot keep up: Health shows "Not saved yet" for Slowdown protection and no value is lowered. Make it writable: within 75 seconds the warning goes and the next step is taken | `SlowdownService`, `LatestWrite` |
| 78 | 0.27.0 | On Windows (elsewhere this does not block the save) make `Maintenance.json` read-only, turn maintenance on: Health and the maintenance bar (Players, Whitelisted filter) say "Not saved yet, tried again." for an admin, not for a player. Make it writable: the warning goes within 75 seconds | `LatestWrite` |
| 82 | 0.27.0 | With check 78 still read-only, open Home as an admin: it warns. A player sees no warning | `HealthTab`, `HomePage` |
| 83 | 0.27.0 | Turn maintenance on with a MOTD, make the server config unwritable, turn it off: the page says the old MOTD could not be put back. Make it writable: the old MOTD returns within 75 seconds | `MaintenanceService` |
| 80 | 0.27.0 | With the server folder on a slow or stopped network disk, turn maintenance on and stop the server: the stop ends within a few seconds and the log says what was not written. Reload only the mod while the disk hangs: the mod starts, and the newer state is on disk afterwards. Accepted limit: a mod that reads the file before the hung write lands runs on the older state until the next restart | `LatestWrite.stop` |

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 6 | 0.23.0 | A damaged save is set aside and listed | Same test as 1: Health, **Saves** lists `damaged.json` and where the damaged one was kept | `DiskSaveFiles` |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 75 | 0.27.0 | With players on, load a plugin that records into History in its `start()`: the entry is there. Then unload a plugin while the Mods page is open and History is being recorded: the server does not freeze | `HytaleModCatalog` |

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 4 | 0.23.0 | A link starts, switches off and starts again while the server runs | Mod Settings, "Links between mods": turn a link off and on. Health, **Links between mods** follows at once | `LinksService` |
| 4b | 0.23.0 | A link follows a mod that is unloaded and loaded again. Hytale announces neither, so ControlCore compares the running plugin object every 5 seconds | With a link that is on: `/plugin unload <mod>`, wait 5 seconds, Health, **Links between mods** says the mod is missing. `/plugin load <mod>`: it is on again. `/plugin reload <mod>`: the log has a new line for the link, and it works (the `/plugin` commands are Hytale's own, no screen: needs typing) | `HytaleModCatalog.running`, `LinkedModsTask`. Fallback: only the failure rule, and an admin turns the switch off and on |
| 5 | 0.23.0 | A clash is logged once, with both mods' names | Same test as 1: one `Clash in ...` line, and Health, **Clashes** shows the same | `ClashesService` |

| # | Since | Check in game | If it is wrong |
|---|---|---|---|
| 72 | 0.27.0 | A mod's History entry reads "ModName (Group:Name)", with ", for Player" after it, in the panel, and the mod is found by the id `Group:Name`. With a mod that calls `history().record`, open History. Clear History and read the message. Its text shows as written, with no markup read | `HytaleModCatalog.running`, `mods` |

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 41 | 0.24.0 | A page that fails shows its error with the mod's name, and the rest of the hub keeps working | With a test mod whose page throws: open it, then open Home and Health | `HubSession`, `HubPageTab` |
| 10 | 0.23.0 | The Health tab shows Links, Saves and Clashes readably, long lines included, and Delete works on the second press | Open the Health tab with a link, a protected save, a copy and a clash | `HealthTab` and its layouts |
| 17 | 0.24.0 | The Mod Hub and the menu are redrawn in place (`clear`, then `append`, in a partial update), and the new buttons work | With a test page: open it from its card, press Back, pin it. The menu has it at once and opens it | `HubPageTab.show`: call `rebuild()` instead, which loses text that is typed but not saved |
| 18 | 0.24.0 | Cards and buttons wrap onto the next line (`LeftCenterWrap`), and the page scrolls | A page with 7 cards and 6 buttons | `HubGrid.ui`, `HubButtons.ui` |
| 19 | 0.24.0 | A bar's fill follows the width set from code | A page with bars at 0, half and full | `HubPageTab.bar` |
| 20 | 0.24.0 | A list shows one line per item (a line break inside a label) | A page with a list of 3 lines | `HubPageTab.draw`: append one `HubText.ui` for each line |
| 21 | 0.24.0 | A button that is not available looks disabled and does nothing, with the reason under it | A page with an unavailable button | `HubButton.ui`, `HubCard.ui` |
| 22 | 0.24.0 | A slider on a mod's page sends its value when it is let go, and on its step | A page with a slider from 0 to 1 in steps of 0.1 | `HubPageTab`, `HubSession.onStep` |
| 23 | 0.24.0 | A setting's row on a mod's page works as in Mod Settings, Undo and Default included | A page with a number, a switch and a list setting | `HubPageTab.drawSetting` |
| 24 | 0.24.0 | **From other mods** shows at the bottom of a ControlCore page only when a mod adds something there, and does not cover the status text or Close | A test mod that adds a button to Health: open Health, press **From other mods**, the button, then Back. Open Mods: no such button | `ControlPanel.ui` (`#HubExtras`), `ControlPanelPage.showTab` |
| 26 | 0.24.0 | The number on Home in the menu follows at once when an item is answered | With a test mod that posts an item with two answers: the menu shows 1. Answer it on Home: the item and the number are gone | `ControlPanelPage.buildMenu`, `HomePage` |
| 28 | 0.24.0 | Going from a player's Details to **From other mods** and **< Back** returns to the same Details, with an unsaved death rule still there | With a test mod that adds profile facts: open Details, change the rule without saving, open From other mods, press Back | `PlayerDetailsPage.build`, `ControlPanelPage.showBuiltIn` |
| 33 | 0.24.0 | The time left on Home changes by itself, and scroll and typed text stay | With a test mod that posts an item for 3 minutes: open Home, type in a shortcut's field without saving, scroll and wait. The text counts down at most 30 seconds late, then says it is no longer available | `HubPageTab.showTimesLeft`, `WaitingTask` |
| 34 | 0.24.0 | A waiting item shows the sender's head, and only the initial with player heads off | Post an item with `from` an online player, look at Home, turn `controlcore:player-heads` off and look again | `HubPerson.ui`, `HubPageTab.drawPerson` |
| 40 | 0.24.0 | The menu scrolls when it has more pages than fit, and the scroll bar covers no names | With a test mod that adds 20 pages, pin them all: the last one can be reached and opened | `ControlPanel.ui` (`#Menu`), `MenuEntry.ui` |
| 91 | 0.28.0 | The settings check answers from chat and from the console (console or chat check, optional: needs typing; row 92 is the screen) | Add `"Bogus": true` to `Settings.json`, then run `/cc-settings-check` as an admin in chat and in the console. Must see: a moment later, the file, line and key; no file changed. Without admin rights it is refused | `SpecCommand.later`, `SettingsCheckCommand` |
| 92 | 0.28.0 | Health shows the settings check and can run it again | With the same wrong key, open Health 30 seconds after start as an admin. Must see: **Settings files** with the finding, long lines wrapped and not cut off. Press **Check again**, then **Refresh** | `SettingsCheck.section`, `HealthTab` |
| 93 | 0.27.0 | `ofatech.controlcore.admin` alone is enough (console or chat check, optional: needs typing) | Have only that permission (no op, no `.settings`). Run `/cc-perms`, `/cc-mods` and `/cc-keybind-list`, and tab-complete one. Must see: all of them run | The permission check of `SpecCommand` |

Screens added in 0.27.0, screens only.

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 120 | 0.27.0 | A snapshot can hold the settings of two chosen mods, and restoring it touches only those | Needs two mods that have settings (a, b) and a third (c). Change one setting in each of a, b and c. As an admin, History, **Snapshots**, **New snapshot**: name `two-mods`, in the mods field (hint "Settings of only these mods, like ... (empty: all)") type `a/b` with the mods' real names, **Save snapshot**: "Saved snapshot two-mods: ...". Change the three settings again. On its row press **Preview restore**: only the settings of a and b are listed, none of c. **Restore**: a and b are back, c keeps its new value | `SnapshotsTab` (`#SnapshotMods`), `SnapshotService.save` with `--parts=settings:a/b` |
| 121 | 0.27.0 | The rule form lists the ids of the triggers and actions mods offer, and a rule saved turned off stays off | Needs a test mod that registers a trigger and an action. Automation, **+ New rule**: under the form there is a list with the mod's trigger and action ids and names. Choose "A mod's trigger", type its id as `mod:trigger`, untick **Turn the rule on when saved**, **Save rule**: "Saved rule ..." and the row offers **Turn on**. Fire the mod's trigger: nothing runs. **Turn on**, fire it again: the rule runs. With no such mod the list is not shown | `AutomationTab` (`#RuleModOffers`), `AutomationService.modOffers`, `modTriggers`, `modActions` |
| 122 | 0.27.0 | **Config files** works on a mod that is not running | Needs a mod with a config file. Mods, untick **Enabled** on it, restart so that it is stopped, open Ctrl+F, Mods: its row still has **Config files**. Press it: "Config files of <mod> (read-only: edit them while the server is stopped)" and the files are listed with their text. A mod without files says "This mod has no config files." | `ModsTab` (`ui.mods.config`) |

Track on HUD (0.28.0). Needs a test mod with a button that calls `hub().tracking().track` with a bar and a countdown.

| # | Since | Guess | How to check | If it is wrong |
|---|---|---|---|---|
| 128 | 0.28.0 | The tracked box is readable and covers nothing | Press the mod's button. Must see within a second: a box on the left with the title, the line, "3 / 10", a part-filled bar and a countdown that changes every second. Check it against toasts top left, the chat and the hotbar, at your screen size and in each look | `TrackedBox.ui`, `HytaleOverlayDisplay.fillBox` |
| 129 | 0.28.0 | The box goes and comes back | On Home press **Stop tracking**: the box goes. Press the mod's button again, then turn off the HUD element **Tracked goal**: it goes; turn it on: it returns. Leave and join: it returns. Change world: it is still there | `TrackingService.draw`, `HytaleOverlayDisplay.tracked` |
