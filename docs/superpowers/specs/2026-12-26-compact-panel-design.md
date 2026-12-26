# Compact panel mode (CC-904)

Design only. Nothing is built. Owner choices are marked **[owner]** with my pick **[call]**.

**Owner's answer (2026-12-26, decision #51): approved as designed.** Per player, off by default, nothing hidden, the minimum sizes of this design. Built after group B (the ControlPanelPage split is done).

## 1. What exists today (read in code, 2026-12-26)

- No compact, dense or scale code (plan row CC-904).
- Sizes are fixed in `.ui` files: setting rows are `Height: 38, Bottom: 6` (`looks/layouts/HubToggle.ui`, `HubSlider.ui`), controls have fixed widths (`Width: 250`, `Width: 110`), and fonts are fixed in each look's kit (`looks/Slate/Kit.ui`: card titles 16, notes 13).
- The Java side names each layout by file (`ControlPanelPage.LAYOUT = "ControlPanel.ui"`, `SettingRows` `"SettingTextRow.ui"`, `BackupsTab`, `AutomationTab`, `SnapshotsTab`, and so on). Layouts are shared by all looks; a look adds its own kit and pictures (`HytaleLooksTest.anAddedLookIsSentWithItsKitItsPicturesAndEveryLayout`).
- The plan says CC-903 (split `ControlPanelPage`) comes before CC-904, because both add to that file.

## 2. Owner choices

1. **What "compact" means [owner] [call]:** smaller row height, smaller gaps and one font step down, with the same content. It does not hide anything and does not change what a click does. (Hiding description lines is a second step the owner can ask for; hiding them risks players not knowing what a setting does.)
2. **Who chooses [owner] [call]:** each player, as a player setting (a real preference, so it fits the preferences rule), default off. No server-wide switch: an admin cannot know a player's screen.
3. **How [call]:** a second set of row layouts and a second kit step, picked by the setting when a page is built. Not a scale factor: I found nothing in the code or the layouts that scales a whole page, and I did not find one in Hytale's UI source either (unverified, see section 5).
4. **Minimums [call]:** nothing smaller than font 12 or a row of 28, and click targets stay at least 24 high. Below that the panel is harder to use than a long one.
5. **Looks [call]:** each look may ship its compact kit; a look without one uses the normal kit, and compact then changes only the layouts. A look takeover after setup must not switch the player's look on a running server (the lead's rule on `15f898fe`); compact follows the same rule: it takes effect the next time a page is opened.

## 3. What a player and an admin would see

- Player: one new switch in Player Prefs, "Compact panel", off. On: the same pages with tighter rows, more rows visible without scrolling.
- Admin: the same for their own view. Nothing on the server changes. The settings check and the snapshot export list the new setting like any player setting.

## 4. Tests to write first when built

- A static test: every layout that has a compact twin has the same element ids (so the page code that fills it works with both), and every layout a page names exists in both sets.
- With the setting on, the page asks for the compact file names; with it off, the normal ones; a reload of the setting changes nothing already open.
- A look without a compact kit falls back to the normal kit and still opens.
- Break each rule once.
- In-game rows for what only the game shows: that the rows are readable, nothing overlaps or is cut off, and the clicks land where they look.

## 5. Unverified

- That the Hytale UI has no page-level scale: not searched in the 0.8.3 source for this doc.
- The cost of sending a second set of layouts to every client (size and time on join).
- Whether row height alone gives enough room on the busiest pages (Mod Settings, People). Needs a look in game.
- Nothing was run in game.
