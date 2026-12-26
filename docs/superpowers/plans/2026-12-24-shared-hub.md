# Shared Hub Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Status:** approved on 2026-12-24 by the lead session, for the owner. Built (checked against the code, 2026-12-26):
`LookFiles`, `HubMenu`, `HubPages`, `HubSession`, `HubExtensions`, `HomePage`, `WaitingService`, `ShortcutService`,
`FavouriteService` and `ThemeService` exist, with `LookFilesTest`, `KitTest`, `HubMenuTest`, `HubRuntimeTest`,
`HubPagesRuntimeTest`, `HubSessionRuntimeTest`, `HubExtensionsRuntimeTest`, `HubFailureRuntimeTest`,
`HubHomeRuntimeTest`, `HubWaitingRuntimeTest`, `HubShortcutsRuntimeTest`, `HubFavouritesRuntimeTest` and
`ThemesRuntimeTest`. The boxes below were not ticked one by one (the plan's test names differ from the code's), so an
unticked box is not work left to do. The in-game list at the end is `docs/in-game-checks.md`.

**Goal:** Turn the control panel into one hub that every mod can add pages, cards and looks to.

**Architecture:** The existing `ControlPanelPage` stays and gains a side menu. Its layouts become templates that a small
generator writes once per look when the server starts. Mod pages are data (`HubPage`, `HubElement`): the application layer
decides what is shown and what a click may do, and one Hytale class draws it.

**Tech Stack:** Java 25, Hytale server 0.8.3, `.ui` pages, Gson, JUnit 5, AssertJ, Gradle.

**Spec:** `docs/superpowers/specs/2026-12-23-shared-hub-design.md`

**Needs first:** ControlCore 0.23.0 (`docs/superpowers/specs/2026-12-23-mod-links-design.md`): `AddonTable`,
`SavesApi` and `events().publish`.

## Global Constraints

- ControlCore 0.24.0, API 2.8.0, additions only. No new components on public API records that exist today.
- Hytale `>=0.8.0 <0.9.0`. Facts about it come from the 0.8.3 server, or are marked unverified.
- Everything on screen has a command and an API call. `docs/parity.md` gets the row, `ParityDocTest` checks it.
- Every text exists in en-US, pt-BR (real accents) and es-ES, with no duplicate keys.
- Text contrast is at least 4.5:1 in every look.
- Who may see a page is checked when it is drawn and again on every click.
- Buttons that destroy something go through `ConfirmGate`.
- Values players already saved for `controlcore:panel-start-tab` keep working.
- No code from InfinityStonesExpanded. Sprites only from SupernaturalBloodlines (same owner, MIT).
- `./gradlew clean build -Pstrict` passes before a task is called done.

## Review Focus

- A mod's page throws, or fails with `LinkageError`: an error card with the mod's name, and the rest of the hub works (Task 7).
- A player loses the right to a page while it is open: the next click does nothing except say so (Task 6).
- The page changed between drawing and clicking: the old button does nothing (Task 6).
- The saved look belongs to a mod that was removed: the server default is used and the saved choice is kept (Task 12).
- A favourite points to a setting that no longer exists: it is hidden and kept (Task 11).

## Paths

`J` is `src/main/java/net/ofatech/controlcore`, `T` is `src/test/java/net/ofatech/controlcore`, `UI` is
`J/infrastructure/platforms/hytale/ui`, `R` is `src/main/resources`.

## Stages

| Stage | Tasks | What can ship |
|---|---|---|
| A. Kit and menu | 1 to 4 | Same look, side menu, `/cc-hub` |
| B. Mod pages | 5 to 8 | Mod Hub, pages and extensions. HelixCore can start its move |
| C. Home | 9 to 11 | Home, waiting items, profile, shortcuts, favourites |
| D. Looks | 12 | Three more looks. **0.24.0 is not released with them until the owner has seen them in game** |
| E. Close | 13 | Docs, parity, release check |

Stage D is built after Stage C. The generator it uses comes in Task 1, because the theme spike already showed in game that
Hytale accepts layouts made at start.

---

## Stage A: kit and menu

### Task 1: Layouts made at start

**Files:**
- Move: every `R/Common/UI/Custom/Pages/ControlCore/*.ui` to `R/looks/layouts/`. `Icons/` and `Heads/` stay
- Create: `R/looks/Slate/Kit.ui`, `UI/looks/LookFiles.java`, `UI/looks/LookAssets.java`, `UI/looks/Look.java`
- Modify: `J/infrastructure/platforms/hytale/HytalePlatform.java` (register during setup)
- Modify: every class that names a `"Pages/ControlCore/*.ui"` layout: the pages, tabs and rows in `UI`, plus
  `KeyProbePage`, `KeyCapturePage` and `HytaleOverlayDisplay`
- Test: `T/infrastructure/platforms/hytale/ui/looks/LookFilesTest.java`. Change the folder in `UiSelectorsExistTest` and
  `LayoutIdsTest`

**Interfaces:**
- Produces: `record Look(String folder)` with `String layout(String name)` (`Pages/ControlCore/Looks/Slate/ModRow.ui`),
  `String kit()` and the constant `Look.SLATE`.
- Produces: `static Map<String, byte[]> LookFiles.of(String folder, String kit, Map<String, String> layouts, Map<String, byte[]> sprites)`,
  keyed by path under `UI/Custom/`.
- Produces: `static void LookAssets.register(Map<String, byte[]> files)`, calling `CommonAssetModule.addCommonAsset` with
  the pack `OFATech:ControlCore`. `ThemeSpike.java` on `research/theme-spike` shows the `CommonAsset` subclass that works.

- [ ] **Step 1: Write the failing tests**

```java
@Test
void everyLayoutIsWrittenIntoTheLookWithPathsThatStillResolve() {
    Map<String, byte[]> files = LookFiles.of("Slate", "@Ink = #e9e4d6;",
            Map.of("Row.ui", "$C = \"../../Common.ui\";\nGroup { Background: \"Icons/Restart.png\"; }"), Map.of());

    assertThat(files).containsOnlyKeys(
            "Pages/ControlCore/Looks/Slate/Kit.ui", "Pages/ControlCore/Looks/Slate/Row.ui");
    assertThat(new String(files.get("Pages/ControlCore/Looks/Slate/Row.ui"), UTF_8))
            .contains("$C = \"../../../../Common.ui\"")
            .contains("\"../../Icons/Restart.png\"");
}

@Test
void noLayoutIsLeftInTheAssetPack() // R/Common/UI/Custom/Pages/ControlCore holds no .ui file

@Test
void javaNamesNoLayoutPathOutsideLook() // no "Pages/ControlCore/<name>.ui" literal in J except in Look.java
```

- [ ] **Step 2:** Run `./gradlew test --tests '*LookFilesTest'`. Expected: compile failure.
- [ ] **Step 3:** Implement the three classes and move the layouts. Paths set from Java for icons and heads stay
  absolute and do not change.
- [ ] **Step 4:** Pass a `Look` into `ControlPanelPage` and from there to every tab and row class through their
  constructors. `KeyProbePage`, `KeyCapturePage` and `HytaleOverlayDisplay` use `Look.SLATE` until Task 12.
- [ ] **Step 5:** Run `./gradlew clean build -Pstrict`. Expected: PASS. Commit.

### Task 2: No colours left in the layouts

**Files:**
- Modify: all of `R/looks/layouts/`, `R/looks/Slate/Kit.ui`
- Modify: `ControlPanelPage`, `ServerScope`, `KeymapTools`, `AutomationTab`, `SectionSearch`, `HealthTab`:
  `Value.ref(LAYOUT, name)` becomes `Value.ref(look.kit(), name)`
- Create: `src/test/resources/looks/slate-colours.txt`, `T/infrastructure/platforms/hytale/ui/looks/KitTest.java`

**Interfaces:**
- Produces the kit names every look must define. Surfaces: `@Cover`, `@Panel`, `@Body`, `@Inset`, `@Banner`, `@Line`,
  `@Edge`. Text: `@Title`, `@Ink`, `@Soft`, `@Muted`, `@Accent`, `@Warn`. Card accents: `@CardRed`, `@CardGold`,
  `@CardGreen`, `@CardBlue`, `@CardViolet`; each look defines its own shade. Styles moved out of `ControlPanel.ui` under
  their present names: `@TabStyle`, `@SelectedTabStyle`, `@SegmentStyle`, `@SegmentOnStyle`, `@LegendStyle`,
  `@LegendOnStyle`, `@HealthValueStyle`, `@HealthWarnStyle` and the label styles. Any other colour gets a name for its
  use, not its hue.

- [ ] **Step 1:** Before changing a layout, write `slate-colours.txt`: for each layout, the ordered hex colours of its
  body (for `ControlPanel.ui`, everything from `$C.@PageOverlay` on).
- [ ] **Step 2: Write the failing tests**

```java
@Test
void layoutsNameNoColour() // no #rrggbb in R/looks/layouts

@Test
void slateStillResolvesToTheColoursItHadBefore() // replace each $K.@Name by Slate's value, compare with slate-colours.txt

@Test
void everyKitNameUsedExists() // every $K.@Name in a layout and every name passed to look.kit() is defined in each Kit.ui

@Test
void textIsReadable() // each text colour on each surface it is used on, card accents included: contrast >= 4.5
```

  `textIsReadable` reads its pairs from comments in `Kit.ui`, `// on: Panel, Body` after a text colour. A sprite surface
  counts as the colour of its middle pixel, as HelixCore's `tools/gen_ui.py` does.
- [ ] **Step 3:** Run `./gradlew test --tests '*KitTest'`. Expected: FAIL, colours found.
- [ ] **Step 4:** Move the colours. If a Slate pair fails 4.5:1, list it in the task report. Do not change it silently.
- [ ] **Step 5:** Run the strict build. Expected: PASS. Commit.

### Task 3: Side menu

**Files:**
- Create: `J/domain/model/hub/MenuEntry.java`, `J/application/hub/HubMenu.java`, `R/looks/layouts/MenuEntry.ui`,
  four 18 px icons that `Icons/` does not have yet for the entries
- Modify: `R/looks/layouts/ControlPanel.ui`, `ControlPanelPage.java`, `ServerScope.java`, `PlayersTab.java`,
  `J/domain/model/ControlPanelTab.java`, `SettingKeyRow.ui`, `PlayerRow.ui`, the Custom death rule row
- Test: `T/application/hub/HubMenuTest.java`, `T/application/runtime/ControlPanelRuntimeTest.java`

**Interfaces:**
- Produces: `record MenuEntry(String id, Text name, String icon, int order, int count)`. Built-in ids are
  `controlcore:home`, `controlcore:server-configs`, `controlcore:players` and so on, from the tab labels.
- Produces: `List<MenuEntry> HubMenu.entries(List<MenuEntry> builtIn, List<MenuEntry> pinned)`: Home, admin pages, Mod Hub,
  then pinned pages by order and id.
- Changes: `ControlPanelTab` gains `HOME("Home")`, `PLAYERS("Players")` and `MOD_HUB("Mod Hub")` at the end, so the
  existing labels stay as they are.

- [ ] **Step 1:** Write failing tests: the order above; a count of 0 shows no badge and 120 shows `99+`; a viewer without
  the Players right gets no Players entry; `Tab.of` returns the new tabs.
- [ ] **Step 2:** Run `./gradlew test --tests '*HubMenu*' --tests '*ControlPanelRuntimeTest'`. Expected: FAIL.
- [ ] **Step 3:** Replace `#TabButtons` with a scrolling `#Menu`, 170 wide, filled by appending `MenuEntry.ui`. A click
  sends `Tab:<id>`. Remove `#ServerModePlayers` and make Players its own tab. The 750 ms players refresh now depends on
  the selected tab. Home and Mod Hub stay hidden until Tasks 7 and 9.
- [ ] **Step 4:** Refit the three widest rows to 1150: `#Label` in `SettingKeyRow.ui` from 230 to 170 and `#Key` from 200
  to 180, and the same saving in the player row and the Custom death rule row. Buttons keep their width, because pt-BR
  labels are the longest.
- [ ] **Step 5:** Run the strict build. Expected: PASS. Commit.

### Task 4: Opening the hub

**Files:**
- Create: `J/application/controlpanel/OpenHubCommand.java`, `J/api/HubApi.java`, `J/application/hub/HubApiService.java`
- Modify: `ControlPanelService.java`, `ControlPanelSettings.java`, `ControlCoreApi.java`, `ControlCoreApiService.java`,
  language files, `docs/parity.md`, `wiki/Commands.md`
- Test: `T/application/runtime/HubRuntimeTest.java`

**Interfaces:**
- Produces: `HubApi ControlCoreApi.hub()` with `Result<Void> open(PlayerId player, String pageId)`,
  `Result<Void> refresh(PlayerId player)`, `Result<Void> close(PlayerId player)`, `Optional<String> openPage(PlayerId player)`.
- Produces: events `HubPageOpened(PlayerId player, String pageId)` and `HubPageClosed(PlayerId player, String pageId)`.
- Produces: start options `Home` (new default) and `Last page used`, before the existing tab labels.

- [ ] **Step 1:** Write failing tests: `/cc-hub` works for a player with no rights and shows no admin entry; `/cc-hub
  controlcore:health` for that player fails with `Hub.UnknownPage`; `/open-admin-config` and `/prefs` still open their
  page; a saved `Keymaps` start still opens Keymaps; `Last page used` opens the last one, or Home if it is gone; opening
  and closing publish one event each.
- [ ] **Step 2:** Run `./gradlew test --tests '*HubRuntimeTest'`. Expected: compile failure.
- [ ] **Step 3:** Implement. The page used last is one `PlayerData` value, `hub:last-page`. An unknown page and a hidden
  page give the same error, so the answer does not reveal that a page exists.
- [ ] **Step 4:** Run the strict build. Expected: PASS. Commit.

---

## Stage B: mod pages

### Task 5: Pages as data

**Files:**
- Create in `J/domain/model/hub/`: `HubPage.java`, `HubElement.java`, `HubButton.java`, `HubClick.java`, `HubReply.java`
- Create: `J/api/HubPagesApi.java`, `J/application/hub/HubPages.java`
- Test: `T/domain/model/hub/HubElementTest.java`, `T/application/hub/HubPagesTest.java`

**Interfaces:**

```java
public record HubPage(String id, Text name, String icon, int order, Predicate<PlayerId> visibleTo,
        Function<PlayerId, List<HubElement>> content, Function<HubClick, HubReply> onClick) {}

public sealed interface HubElement {
    String id();
    record Heading(String id, Text text) implements HubElement {}
    record Paragraph(String id, Text text) implements HubElement {}
    record Fact(String id, Text label, Text value) implements HubElement {}
    record Progress(String id, Text label, double value, double max) implements HubElement {}
    record Card(String id, Text title, Text corner, Text body, Mark mark, Text state, Accent accent, Optional<HubButton> button) implements HubElement {}
    record CardGrid(String id, List<Card> cards, OptionalInt total, Map<String, List<HubElement>> details) implements HubElement {}
    record Items(String id, List<Text> lines) implements HubElement {}
    record Buttons(String id, List<HubButton> buttons) implements HubElement {}
    record Toggle(String id, Text label, boolean on) implements HubElement {}
    record Slider(String id, Text label, double value, double min, double max, double step) implements HubElement {}
    record Dropdown(String id, Text label, String value, Map<String, Text> options) implements HubElement {}
    record Field(String id, Text label, String value, int maxLength) implements HubElement {}
    record SettingRow(String id, String settingId) implements HubElement {}
    record Empty(String id, Text text, Optional<HubButton> button) implements HubElement {}
    enum Mark { PLAIN, LIVE, DONE, LOCKED }
    enum Accent { NONE, RED, GOLD, GREEN, BLUE, VIOLET }
}

public record HubButton(String id, Text label, Optional<Text> unavailable, boolean danger) {}
public record HubClick(PlayerId player, String pageId, String elementId, Optional<String> value) {}
public record HubReply(Text notice, Optional<String> openPage) {}

public interface HubPagesApi {                                 // hub().pages()
    Subscription register(String modId, int priority, HubPage page);
    void unregister(String modId, String pageId);
    List<HubPage> all();
    List<HubPage> visibleTo(PlayerId player);
    Result<List<HubElement>> content(PlayerId player, String pageId);
    Result<Void> setEnabled(String pageId, boolean enabled);
    Result<Void> setPinned(String pageId, boolean pinned);
    Result<Void> setOrder(String pageId, int order);
}
```

The accent is decoration only. A card's `state` is its mark in words and is always drawn with it; a mark without words is refused. Every public hub record, in this task and
later ones, has static factory methods (`Card.of(id, title, body)`, then `withAccent`, `withMark`, `withButton`). The docs
and examples use only those, so a later field does not break addons.

- [ ] **Step 1:** Write failing tests: a card made by its factory has no accent; a page id without `modId:` is refused; two elements with one id on a page are
  refused, with the id in the message; `Progress` with max 0 draws as empty; `Slider` with min over max is refused; the
  same mod registering again replaces its page; two mods on one id follow the clash rule and appear in `clashes().list()`;
  closing the winner brings the other back.
- [ ] **Step 2:** Run `./gradlew test --tests '*HubElementTest' --tests '*HubPagesTest'`. Expected: compile failure.
- [ ] **Step 3:** Implement on `clashes().table("controlcore:hub-pages", ...)`. Enabled, pinned and order are server
  settings per page: `controlcore:hub-page.<mod>.<key>.enabled`, `.pinned` and `.order`.
- [ ] **Step 4:** Run the tests. Expected: PASS. Commit.

### Task 6: Clicks

**Files:**
- Create: `J/application/hub/HubSession.java`. HelixCore's class of the same name is the model
- Modify: move `UI/ConfirmGate.java` to `J/application/hub/ConfirmGate.java` and make it public
- Test: `T/application/hub/HubSessionTest.java`

**Interfaces:**
- Produces: `HubSession(PlayerId player, HubPages pages, Translator tr, EventPublisher publisher)` with `View open(String pageId)`,
  `View click(String elementId, Optional<String> value)`, `View back()`, and
  `record View(String pageId, List<HubElement> elements, String notice, boolean canGoBack)`.

- [ ] **Step 1:** Write failing tests: a click runs the page's code once and shows its notice; a button missing from the
  page as it is now does nothing and says it is no longer available; a player who lost the right gets the same answer and
  the page closes; an unavailable button does nothing and gives its reason; a danger button needs two presses, and
  leaving the page forgets the first; a value outside a `Slider`, `Dropdown` or `Field` is refused before the mod sees it;
  `openPage` to a page the player may not see stays where it is; a grid's detail page opens and goes back.
- [ ] **Step 2:** Run `./gradlew test --tests '*HubSessionTest'`. Expected: compile failure.
- [ ] **Step 3:** Implement. Every click reads the page's content again before acting. A successful click publishes
  `HubButtonPressed(PlayerId player, String pageId, String elementId)`.
- [ ] **Step 4:** Run the tests. Expected: PASS. Commit.

### Task 7: Drawing pages and the Mod Hub

**Files:**
- Create: `UI/HubPageTab.java`, and in `R/looks/layouts/`: `HubHeading.ui`, `HubText.ui`, `HubFact.ui`, `HubProgress.ui`,
  `HubCard.ui`, `HubGrid.ui`, `HubItems.ui`, `HubButtons.ui`, `HubToggle.ui`, `HubSlider.ui`, `HubDropdown.ui`,
  `HubField.ui`, `HubEmpty.ui`, `HubError.ui`
- Modify: `ControlPanelPage.java`, `ControlPanel.ui`, `PanelAction.java`, `J/application/hub/HubSession.java`
- Test: `T/application/hub/HubFailureTest.java`, `T/infrastructure/platforms/hytale/ui/HubPageTabTest.java`

**Interfaces:**
- Consumes: `HubSession.View`.
- Produces: `static String HubPageTab.layoutOf(HubElement element)`, one layout name for each element type.

- [ ] **Step 1:** Write failing tests: `content` that throws gives one error element with the mod's name, and the menu and
  other pages still work; the same for `LinkageError`; the same for `onClick` and `visibleTo`, where a failing
  `visibleTo` hides the page; an error is logged once per page until the page works again; `layoutOf` covers every
  permitted subclass of `HubElement` and each file exists; each accent draws its own kit style, and `NONE` the normal card.
- [ ] **Step 2:** Run `./gradlew test --tests '*HubFailureTest' --tests '*HubPageTabTest'`. Expected: FAIL.
- [ ] **Step 3:** Implement. Only the selected mod page is built, not all of them as with the built-in tabs. `SettingRow`
  uses the existing `SettingRowEditor`, so rights, Default and History work as they do elsewhere.
- [ ] **Step 4:** Add the Mod Hub entry: a card per visible page, grouped by mod, with a pin button for admins. With no
  pages it shows an `Empty` element.
- [ ] **Step 5:** Run the strict build. Expected: PASS. Commit.

### Task 8: Extensions, commands and admin switches

**Files:**
- Create: `J/domain/model/hub/HubExtension.java`, `J/api/HubExtensionsApi.java`, `J/application/hub/HubExtensions.java`,
  `J/application/hub/HubPagesCommand.java` (`/cc-hub-pages`), `J/application/hub/HubPageCommand.java` (`/cc-hub-page`)
- Modify: `HubSession.java`, `ControlPanelPage.java`, `ControlPanel.ui` (one empty `#Extensions` group per built-in tab),
  language files, `docs/parity.md`, `wiki/Commands.md`
- Test: `T/application/hub/HubExtensionsTest.java`

**Interfaces:**
- Produces: `record HubExtension(String id, String pageId, Function<PlayerId, List<HubElement>> add, Set<String> hide,
  Map<String, HubElement> replace, Function<HubClick, HubReply> onClick)`.
- Produces: `HubExtensionsApi` (`hub().extensions()`) with `Subscription register(String modId, int priority,
  HubExtension extension)`, `void unregister(String modId, String extensionId)`, `List<HubExtension> of(String pageId)`,
  `Result<Void> setEnabled(String extensionId, boolean enabled)`.

**Built differently (approved by the lead, 2026-12-24):** what mods add to a built-in page is not drawn inside that page.
It is a page of its own, behind the "From other mods" button in the footer, which only shows when there is something to
show. A failing mod then cannot disturb pages such as Health or Players. `ControlPanel.ui` has no `#Extensions` groups.

- [ ] **Step 1:** Write failing tests: added elements come after the page's own, ordered by priority and mod id; hide and
  replace work on an element page; on a built-in page they are refused with `Hub.FixedPage` and `add` still works; an
  extension's click reaches the extension and not the page; two mods replacing one element are listed as a clash; an
  extension never shows on a page the viewer cannot see; a failing extension shows its own error card only; turned off by
  an admin, it is gone; `/cc-hub-page` is refused for non-admins.
- [ ] **Step 2:** Run `./gradlew test --tests '*HubExtensionsTest'`. Expected: compile failure.
- [ ] **Step 3:** Implement, then run the strict build. Expected: PASS. Commit.

---

## Stage C: Home

### Task 9: Home cards and waiting items

**Files:**
- Create: `J/api/HubHomeApi.java`, `J/api/HubWaitingApi.java`, `J/domain/model/hub/HomeCard.java`,
  `J/domain/model/hub/WaitingItem.java`, `J/application/hub/HomePage.java`, `J/application/hub/WaitingService.java`,
  `J/application/hub/WaitingCommand.java`, `J/application/hub/WaitingAnswerCommand.java`
- Test: `T/application/hub/HomePageTest.java`, `T/application/hub/WaitingServiceTest.java`

**Interfaces:**
- Produces: `record HomeCard(String id, int order, Predicate<PlayerId> visibleTo, Function<PlayerId, HubElement.Card> card,
  Function<HubClick, HubReply> onClick)`. `hub().home()` has `register(String modId, int priority, HomeCard card)`,
  `unregister(String modId, String cardId)` and `visibleTo(PlayerId player)`.
- Produces: `record WaitingItem(String id, String modId, Text title, Text body, Map<String, Text> answers,
  Optional<Instant> until)`. `hub().waiting()` has `post(PlayerId player, WaitingItem item)`, `update` with the same
  arguments, `withdraw(PlayerId player, String itemId)`, `of(PlayerId player)` and
  `answer(PlayerId player, String itemId, String answer)`.
- Produces: events `WaitingPosted`, `WaitingAnswered(PlayerId player, String itemId, String answer)`, `WaitingRanOut`.

- [ ] **Step 1:** Write failing tests: a player with no rights sees none of the five admin cards (players online, last
  backup, health, pending restarts, maintenance); each card appears only with the right for its page; a failing card shows
  its own error. Waiting: survives a restart; runs out by the fake clock and publishes once; a second answer is refused;
  an answer that was not offered is refused; one player cannot answer another's item; an answer for a removed mod is kept
  and says the mod is missing; the menu count matches.
- [ ] **Step 2:** Run `./gradlew test --tests '*HomePageTest' --tests '*WaitingServiceTest'`. Expected: compile failure.
- [ ] **Step 3:** Implement. Items are one player value saved with `saves().player(player, "controlcore", "waiting", ...)`,
  version 1.
- [ ] **Step 4:** Run the strict build. Expected: PASS. Commit.

### Task 10: Profile and shortcuts

**Files:**
- Create: `J/api/HubProfileApi.java`, `J/api/HubShortcutsApi.java`, `J/domain/model/hub/ProfileFacts.java`,
  `J/domain/model/hub/Shortcut.java`, `J/application/hub/ProfileFactsService.java`, `J/application/hub/ShortcutService.java`,
  the `/cc-shortcuts` and `/cc-shortcut-add|edit|remove` commands
- Modify: `PlayerDetailsPage.java` (mods' facts under the existing ones)
- Test: `T/application/hub/ProfileFactsTest.java`, `T/application/hub/ShortcutServiceTest.java`

**Interfaces:**
- Produces: `record ProfileFacts(String id, int order, BiFunction<PlayerId, PlayerId, List<HubElement>> content,
  BiFunction<HubClick, PlayerId, HubReply> onClick)`. In `content` the first player is the viewer, the second is the one
  shown. `onClick` gets the shown player too: a click only names who pressed, so the mod could not tell whose profile it was.
- They are not under the existing facts but on a page of their own, `controlcore:profile/<uuid>`, behind "From other mods"
  on Details, like what mods add to other built-in pages. It needs the right to open Details, not only the Players page.
- Produces: `record Shortcut(String name, String command, boolean confirm)`. `hub().shortcuts()` has `list()`,
  `add(Shortcut)`, `edit(String name, Shortcut)`, `remove(String name)`, `run(PlayerId player, String name)` and
  `actingFor(PlayerId player)`.

- [ ] **Step 1:** Write failing tests: a shortcut runs with the clicking player's own rights, never as the server; only
  admins may add, edit or remove, in every path; a name used twice is refused; `confirm` needs two presses; changes are in
  History; facts receive viewer and target in that order.
- [ ] **Step 2:** Run the two tests. Expected: compile failure.
- [ ] **Step 3:** Implement, with shortcuts in `shortcuts.json` through `saves().file(...)`, version 1. Run the strict
  build. Expected: PASS. Commit.

### Task 11: Favourites

**Files:**
- Create: `J/api/HubFavouritesApi.java`, `J/application/hub/FavouriteService.java`, the `/cc-favourites` and
  `/cc-favourite-add|remove` commands
- Modify: `SettingRowEditor.java`, `SettingRows.java`, the `Setting*Row.ui` layouts (a star), `HomePage.java`
- Test: `T/application/hub/FavouriteServiceTest.java`

**Interfaces:**
- Produces: `hub().favourites()` with `List<String> of(PlayerId player)`, `Result<Void> add(PlayerId player, String settingId)`,
  `Result<Void> remove(PlayerId player, String settingId)`, `Result<Void> move(PlayerId player, String settingId, int index)`,
  and the event `FavouritesChanged(PlayerId player)`.

- [ ] **Step 1:** Write failing tests: order is kept; adding twice changes nothing; a setting the player may no longer see
  is hidden and kept; the same for one that no longer exists; at 30 favourites the next is refused with a message.
- [ ] **Step 2:** Run `./gradlew test --tests '*FavouriteServiceTest'`. Expected: compile failure.
- [ ] **Step 3:** Implement. Home draws favourites as `SettingRow` elements, so they are the real controls. Run the strict
  build. Expected: PASS. Commit.

---

## Additions before Stage D (lead, 2026-12-24)

Ideas from the hub of SupernaturalBloodlines. New API stays inside 2.8.0 and gets its parity rows.

- **A1 Menu groups.** You, Mods, Server, with headings in three languages. Page ids, rights and saved start pages stay.
- **A2 Time left** on waiting items, in words. No bar: `Progress` needs a full length, and an item only has an end. An
  open Home is brought up to date every 30 seconds by the task that already lets items run out, and only those texts
  change, so scroll and typed text stay.
- **A3 Sender.** A waiting item can name the player it came from, shown with that head through `PlayerHeads` and its
  privacy setting. Items saved without a sender still load. New element for every page: `HubElement.Person`.
- **A4 Scroll.** Another page or card starts at the top; the same page drawn again keeps its place.

With Task 12:

- **B1** Colours, frames and icons only from files that are Bloodlines' own, each checked before it is copied.
- **B2** Can a look bring its own outer frame around the same page data? The answer and its cost go to the lead before
  anything is built. Task 12 does not wait for it.
  - Colours and border pictures: already possible, `Panel` and `Edge` in a kit can be sprites with a border.
  - Ornaments, another title bar or another place for the menu: possible, not built. `ControlPanel.ui` holds the frame and
    every built-in page in one file, so it would be split into `Frame.ui` (a look may bring its own) and `Pages.ui` (shared),
    with the second appended into `#Body`. Every frame must keep the ids the page code uses (`#Menu`, `#Body`,
    `#RestartBanner`, `#RestartText`, `#RestartDelay`, `#RestartNow`, `#FooterStatus`, `#HubExtras`, `#CloseButton`) and
    leave the pages the same width, and a test must check both. Not verified: that Hytale finds `#ServerTab` and the like
    after they are appended instead of being in the first file. That needs a look in game.
  - Decision (lead, 2026-12-24): not in 0.24.0. It waits until the owner has seen the four looks in game.
- **B3** `TextsFitTest` measures the fixed texts of all three languages with the letter widths of Hytale's font: buttons,
  one-line labels, menu names and menu headings. Not measured: texts with a value filled in, and names that mods give.

## Stage D: looks

### Task 12: Choosing a look

Built after Stage C. The owner must see the looks in game before 0.24.0 is released with them.

**Files:**
- Create: `R/looks/Grimoire/`, `R/looks/BloodMoon/`, `R/looks/Azure/` (a `Kit.ui` and sprites each), `J/api/ThemesApi.java`,
  `J/application/hub/ThemeService.java`, `J/domain/ports/capability/LookRegistrar.java`, `tools/gen_looks.py`
- Modify: `ControlPanelPage`, `KeyProbePage`, `KeyCapturePage`, `HytaleOverlayDisplay`, `HytalePlatform`, `NOTICE` or the
  README credits
- Test: `T/application/hub/ThemeServiceTest.java`, `KitTest` (runs over every look already)

**Interfaces:**
- Produces: `record Theme(String id, Text name, String kit, Map<String, byte[]> sprites)`.
- Produces: `ThemesApi` (`themes()`) with `Result<Void> register(String modId, Theme theme)`, `void unregister(String id)`,
  `List<Theme> all()`, `Theme of(PlayerId player)`, `Result<Void> choose(PlayerId player, String id)`, `Theme serverDefault()`,
  `Result<Void> setServerDefault(String id)`, and the event `ThemeChosen(PlayerId player, String id)`.

- [ ] **Step 1:** Write failing tests: the choice is the player setting `controlcore:theme`, so `/cc-pref` changes it;
  registering a look adds it to the options and keeps saved choices; a saved look that is missing uses the server default
  and keeps the choice; registering after `BootEvent` fails with `Themes.TooLate`; a kit that lacks a name is refused with
  that name in the message; a sprite path with `..` or `/` is refused; the ids are `slate`, `grimoire`, `blood-moon` and
  `azure`, and "Tensura" appears nowhere in the jar.
- [ ] **Step 2:** Run `./gradlew test --tests '*ThemeServiceTest' --tests '*KitTest'`. Expected: FAIL.
- [ ] **Step 3:** Adapt HelixCore's `gen_ui.py` to write only kits and sprites. The kits also style Hytale's text fields,
  number fields, dropdowns, sliders, check boxes, colour pickers and scrollbars.
- [ ] **Step 4:** Implement. A page keeps the look it opened with, and choosing another reopens it. Toasts, warnings, key
  capture and the key probe ask for the player's look each time they open.
- [ ] **Step 5:** Run the strict build. Expected: PASS. Commit.

---

## Stage E: close

### Task 13: Documents and the in-game list

- [x] Set version 0.24.0 and API 2.8.0. Update `docs/api.md`, `docs/parity.md`, the changelog, and the wiki pages
  `Commands.md`, `Control-Panel.md` and `Permissions.md`.
- [x] Run `./gradlew clean build -Pstrict` on Windows and under WSL Ubuntu with JDK 25. Expected: PASS on both.
- [ ] Give the leader this list for an in-game check. Nobody starts a server without asking first:
  1. Every built-in page looks as it did in 0.23.0, apart from the menu.
  2. The three widest rows fit in all three languages.
  3. The menu scrolls with 20 pages.
  4. A test mod's page, extension, Home card and waiting item work, and a page that throws shows its error card.
  5. Every look, on every page, toast and warning (after Task 12).

## HelixCore's move

Done by the HelixCore builder, after Stage B is released. ControlCore changes only if something cannot be expressed.

1. Each `HubSession.Tab` becomes a `HubPage`. `Page.bars` becomes `Progress`, `Card` becomes `HubElement.Card`, the large
   number becomes a `Fact`.
2. `/hx-hub` opens the first of them with `hub().open`.
3. Skill tree, wheel, race picker and accessories stay HelixCore's own pages and read `themes().of(player)`.
4. `/hx-theme` and `HelixCoreApi.theme(...)` set the server default and are marked deprecated. `Theme.TENSURA` maps to
   `azure`.
5. The three looks in HelixCore are removed once its own pages use ControlCore's.

`Suit` becomes `HubElement.Accent`, one to one: red, gold, green, blue and violet.
