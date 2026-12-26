# Death Rules, Player Details and Inventory View Implementation Plan

> **Status (checked against the code, 2026-12-26): built.** `DeathRule`, `DeathRules`, `DeathRuleCommand`,
> `PlayerDeathRules`, the death system in `HytaleDeathGate`, `PlayerDetailsPage` and the look-only
> `InventoryWindows` exist, with `DeathRuleTest`, `DeathRulesTest`, `DeathRuleConfigurationTest`,
> `PlayerDeathRulesRuntimeTest`, `OpenInventoryRuntimeTest` and `InventoryWindowsTest`. The death rules shipped in
> 0.22.0. The boxes below were not ticked one by one (the tests carry other names than the plan's drafts), so an
> unticked box is not work left to do. What no unit test shows (the gear wear, the pictures, the inventory window in
> the game) is in `docs/in-game-checks.md`. The last steps (owner's in-game run, the review) are the owner's and the
> lead's, not code.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let admins decide what dying costs per server, world or player, and see a player's character and items at a glance.

**Architecture:** A pure domain rule and resolver; server and world values are ordinary Server Configs rows; the player
value lives in `PlayerData`. A Hytale death system asks the application for the outcome through a port. The details page
and the inventory window extend the existing Players view.

**Tech Stack:** Java 25, Hytale server 0.8.3, `.ui` pages, JUnit, Gradle.

**Spec:** `docs/superpowers/specs/2026-12-23-death-rules-and-player-details-design.md`

**Execution:** native, in one session, on `feature/death-rules-and-details`.

## Global Constraints

- Hytale `>=0.8.0 <0.9.0`; API stays 2.6.0, additions only. Do not add components to public API records.
- Order: player, then world, then server, then the game's own rule. Default defers to the next level.
- Percentages are whole numbers 0 to 100; Custom starts at 50 (items) and 10 (gear wear).
- The player rule is admin-only, checked in the application layer on every path.
- Every feature has panel, command and API; `docs/parity.md` lists all three.
- Every text exists in en-US, pt-BR (real accents) and es-ES, with no duplicate keys.
- CustomInventory stays optional; no compile-time or class-name dependency on it for death rules.

## Review Focus

- A saved rule that can't be read: counts as Default and is logged, never a failed death (Task 1, Task 4).
- Custom with 0% items: nothing is lost, not one item per stack (Task 1).
- A moderator rolling back an admin's player rule from History: refused (Task 3).
- The watched player leaves or changes world with the window open: it closes (Task 7).
- Details opened for one player, then another before the picture arrives: the old picture is dropped (Task 6).

---

### Task 1: Rule and resolver

**Files:**
- Create: `domain/model/players/DeathRule.java`, `domain/model/players/DeathRules.java`
- Test: `domain/model/players/DeathRuleTest.java`, `domain/model/players/DeathRulesTest.java`

**Interfaces:**
- Produces: `record DeathRule(Choice choice, int items, int wear)` with `enum Choice { DEFAULT, KEEP, DROP, CUSTOM }`
  (`id()` is the lower-case name), constants `DEFAULT`, `KEEP`, `DROP`, `static DeathRule custom(int, int)`,
  `String encode()` (`default`, `keep`, `drop`, `custom:50:10`), `static Optional<DeathRule> parse(String)`.
- Produces: `DeathRules.resolve(DeathRule player, DeathRule world, DeathRule server, boolean gameKeepsItems)` returning
  `record Outcome(Source source, DeathRule rule)`, `enum Source { PLAYER, WORLD, SERVER, GAME }`.

- [ ] Write failing tests: encode/parse round trip for all four; `custom:101:0`, `custom:-1:0`, `custom:x:1`, `""` and
  `junk` parse to empty; player beats world beats server; all Default gives `GAME`; `gameKeepsItems` turns a server rule
  into `GAME` but not a world or player rule; `custom(0, 0)` stays Custom with zero loss.
- [ ] Run `./gradlew test --tests '*DeathRule*'`, expect compile failure. Implement. Run again, expect PASS. Commit.

### Task 2: Server and world rows

**Files:**
- Create: `infrastructure/persistence/DeathRuleConfiguration.java` (wraps `ServerConfiguration`)
- Modify: `HytaleWorlds.java`, `HytalePlatform.java`, `domain/ports/game/Worlds.java`, `FakeWorlds.java`, the three
  language files, and the section code that decides which setting rows are visible
- Test: `DeathRuleConfigurationTest.java`, `WorldsRuntimeTest.java`

**Interfaces:**
- Produces paths, the same for both levels: `DeathRule` (CHOICE `default|keep|drop|custom`, default `default`),
  `DeathItemsLost` (INTEGER 0..100, default 50), `DeathGearWear` (INTEGER 0..100, default 10). Constants on `Worlds`.
- Server ids: `server:death-rule`, `server:death-items-lost`, `server:death-gear-wear`. World ids add the world prefix.
- Both store in `WorldSettings.json` through one shared `SettingStore`; a default value removes the key.

- [ ] Failing tests: the wrapper lists the three rows after the real ones and passes other paths through; writes persist
  and flush; `101` and `maybe` are refused; reset removes the key; a snapshot and a History rollback restore the choice.
- [ ] Implement, then make the panel hide the two percentage rows unless the choice at that level is Custom, refreshing
  after the dropdown is saved. The settings API and `/cc-configs` always list them. Test the visibility rule.
- [ ] `./gradlew test`, expect PASS. Commit.

### Task 3: Player rule, command, API, History

**Files:**
- Create: `application/players/PlayerDeathRules.java`, `application/players/DeathRuleCommand.java`
- Modify: `PlayerChange`, `PlayerHistory`, `PlayersService`, `PlayersViewer`, `PlayersView`, `PlayersApi` and its
  implementation, language files, `docs/parity.md`, `wiki/Commands.md`
- Test: `PlayersRuntimeTest`, `PlayerCommandsRuntimeTest`, `PlayersSafetyTest`

**Interfaces:**
- Consumes: Tasks 1 and 2.
- Produces: `PlayerDeathRules.of(PlayerId)`, `outcome(PlayerId, String world, boolean gameKeepsItems)`,
  `set(Optional<PlayerId> who, PlayerId, DeathRule, Translator)`. Data key `players.death-rule`, value `encode()`.
- Produces: `PlayersView.deathRule(String player, DeathRule)`; `PlayersApi.deathRule(String player)` and
  `setDeathRule(String player, String rule, int items, int wear)`.
- Command: `/cc-death-rule <player> <default|keep|drop|custom> [--items=] [--wear=]`, defaults 50 and 10.

- [ ] Failing tests: an admin sets it for an offline player; a moderator is refused by view, command, `actingFor` and
  rollback; an admin may set their own; the same rule again says nothing to do; rollback restores the old rule;
  `--items=101` is refused; `--items` with `keep` is refused; an unreadable stored value acts as Default and logs once.
- [ ] Implement, using `PlayerErrors.adminsOnly()` and `PlayerChange.DEATH_RULE("deathrule", ...)`.
- [ ] `./gradlew test` including `ParityDocTest`, expect PASS. Commit.

### Task 4: Apply it when a player dies

**Files:**
- Create: `domain/ports/game/DeathGate.java`, `infrastructure/platforms/hytale/player/HytaleDeathGate.java`,
  `fakes/FakeDeathGate.java`
- Modify: `HytalePlatform.java`, `PlayersService.java`
- Test: `HytaleDeathGateTest.java`

**Interfaces:**
- Produces: `DeathGate.listen(Rules rules)` with
  `interface Rules { Outcome outcome(PlayerId player, String world, boolean gameKeepsItems); }`, shaped like `ChatGate`.

- [ ] Read the bytecode of `DeathSystems$DropPlayerDeathItems` to confirm that gear wear still applies with loss mode
  `NONE`, and what `CONFIGURED` does at 0%. Pick the mode for Custom 0% items from that and note it in the test name.
- [ ] Failing tests on the mapping: Keep gives no items lost and 0 wear; Drop gives `ALL` and leaves wear alone; Custom
  sets both percentages; `GAME` changes nothing; a listener that throws changes nothing and logs.
- [ ] Implement a `DeathSystems.OnDeathSystem` for players that runs `AFTER PlayerDropItemsConfig` with
  `OrderPriority.CLOSEST` and `BEFORE DropPlayerDeathItems`. `gameKeepsItems` is the component's loss mode being `NONE`.
- [ ] Test the order with Hytale's `DependencyGraph` and a stand-in system declared only
  `AFTER PlayerDropItemsConfig`: ours sorts first whichever is registered first. If `CLOSEST` does not guarantee that,
  stop and bring the options to the owner.
- [ ] `./gradlew test`, expect PASS. Commit.

### Task 5: Details data

**Files:**
- Modify: `PlayerAdmin.java`, `HytalePlayerAdmin.java`, `PlayersView.java`, `PlayerListing.java`, `FakePlayerAdmin.java`
- Test: `PlayersRuntimeTest`

**Interfaces:**
- Produces: `PlayerAdmin.Section(String id, int capacity, List<Item> items)` and
  `CompletableFuture<Optional<List<Section>>> sections(PlayerId)`; `inventory(PlayerId)` stays.
- Produces: `PlayersView.Profile(Entry entry, List<Fact> facts, DeathRule rule, String outcome, boolean mayChangeRule,
  boolean maySeeInventory, Optional<List<Section>> sections, List<Line> notes, List<ChatLine> chat)`,
  `record Fact(String label, String value)`, and `profile(String id)`. `details(String id)` stays for commands and API.

- [ ] Failing tests: offline has no sections; without the inventory right `maySeeInventory` is false and nothing is read;
  a non-admin gets `outcome` but `mayChangeRule` false; ban and mute lines are in `notes`; empty slots keep their place.
- [ ] Implement, `./gradlew test`, expect PASS. Commit.

### Task 6: Details page and full picture

**Files:**
- Create: `ui/PlayerDetailsPage.java`, `Pages/ControlCore/PlayerProfile.ui`, `Pages/ControlCore/PlayerItems.ui`
- Modify: `PlayersTab.java` (moves details out), `PlayerHeads.java`, `ControlPanel.ui`, language files
- Test: `LayoutIdsTest`, `UiSelectorsExistTest`, `LanguageFilesTest`, `PlayerDetailsPageTest`

**Interfaces:**
- Consumes: `PlayersView.profile`, `PlayersView.deathRule`.
- Produces: `PlayerHeads.showFull(PlayerRef viewer, String name, Consumer<String> ready)` with its own slots and cache
  key, using the same download checks. Chat view keeps the current line list.

- [ ] Confirm the hyvatar.io full-body address and picture size, and that it fits the 256 KB limit.
- [ ] Failing tests: slots map to grid positions with gaps kept; sliders show only for Custom; a late picture for a
  previous player is dropped; choosing Custom shows sliders at 50 and 10 without saving; Save sends all three values.
- [ ] Build the page from the spec's sketch, item icons through `ItemGridSlot`. Kick keeps `ConfirmGate`; Ban keeps the
  prefilled form. The page body scrolls inside the fixed panel height.
- [ ] `./gradlew test`, expect PASS. Commit. Ask the owner to look at it in game before Task 7.

### Task 7: Open inventory

**Files:**
- Create: `application/players/InventoryOpenCommand.java`, `infrastructure/platforms/hytale/player/InventoryWindow.java`
- Modify: `PlayerAdmin.java`, `HytalePlayerAdmin.java`, `PlayersView.java`, `PlayersViewer.java`, `PlayerControl.java`,
  `PlayersApi.java`, `PlayersOnLeave.java`, details page, language files, `docs/parity.md`, `wiki/Commands.md`
- Test: `PlayersRuntimeTest`, `PlayersSafetyTest`, `PlayerCommandsRuntimeTest`

**Interfaces:**
- Produces: `PlayerAdmin.openInventory(PlayerId viewer, PlayerId target)` returning
  `CompletableFuture<Opened>`, `enum Opened { DONE, OTHER_WORLD, OFFLINE, FAILED }`, and `closeInventoryOf(PlayerId)`.
- Produces: `PlayersView.openInventory(String id)`, `PlayersApi.openInventory(String player)` (needs `actingFor`),
  `/cc-inventory-open <player>`.

- [ ] Failing tests: no permission, a protected admin, the console, offline and another world each get their own message;
  leaving or changing world calls `closeInventoryOf`.
- [ ] Implement with `InventoryComponent.getCombined(..., EVERYTHING)` in a `DelegateItemContainer` filtered `DENY_ALL`,
  opened by `PageManager.setPageWithWindows(..., Page.Bench, true, new ContainerWindow(...))`, as Hytale's own inventory
  command does. Always `DENY_ALL`, whatever permission the viewer has.
- [ ] `./gradlew test`, expect PASS. Commit.

### Task 8: Docs, both builds, review

- [ ] Update `CHANGELOG.md`, `README.md`, `docs/api.md` and the wiki, including the pictures setting's wider meaning and
  that servers need a CustomInventory build made for Hytale 0.8.
- [ ] `./gradlew clean build -Pstrict` on Windows and the same under WSL through `cc-lab/linux-check.sh`, expect both PASS.
- [ ] Run the spec's in-game checks with the owner; list those that need a second player as untested if none is there.
- [ ] Run code-review-team; fix every high and medium item and re-run until APPROVED TO SHIP.
