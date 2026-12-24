# Shared hub, themes and Mod Hub

Status: direction approved by the owner on 2026-12-23, details approved on 2026-12-24 by the lead session for him. Target: ControlCore 0.24.0, API 2.8.0 (additions only).
Starts after mod links and save versions are released (0.23.0, API 2.7.0).

## Checked against 0.22.2 on 2026-12-24

The direction stands. These points change (approved on 2026-12-24):

1. **`/hub` is taken.** Hytale 0.8.3 has its own `/hub`, which returns a player to the creative hub. Ours is `/cc-hub`.
2. **Built-in pages can only be added to.** They are fixed layouts, not lists of elements, so a mod can add a block under
   Server Configs but cannot hide or replace a row there. Pages made of elements, from any mod, allow all three.
3. **A look must be registered while the server starts.** Hytale shows every online player a notice for each file added
   later, and a look has about 40 layouts plus its sprites.
4. **Clashes follow the shared rule** of the mod links design: priority, then mod id. Two mods replacing one element is
   one case of it.
5. **Turning a mod off needs a restart** today, so its pages are gone after that restart, not at once.
6. **Mod code can fail with `LinkageError`** when it was built against other versions. The page only catches
   `RuntimeException`, so it must catch both around a mod's code.
7. **What the hub saves** (favourites, waiting items, shortcuts) uses the shared save versions.

## Goal

One hub for the server and for every mod on it. ControlCore owns the frame, the look and the shared pieces. HelixCore
and the two later frameworks (Tech, MultiversalTale) fill it, and so can any other mod.

## Rule: everything has an API

Whatever a player or admin can do on screen or with a command, a mod can do through the API: read it, add to it,
change it, remove it, and hear about it when it changes.

- Every API section that has rights offers `actingFor(player)`, with that player's rights. Without it, the API acts
  with full rights, like the console.
- Every stored thing publishes an event when it is added, changed or removed.
- `docs/parity.md` gets a row per operation (panel, command, API) and `ParityDocTest` keeps it true.
- A feature without its API is not finished. The same rule holds in HelixCore and the later frameworks.

## Who owns what

| Mod | Owns |
|---|---|
| ControlCore | Themes, side menu, Home, favourites, Mod Hub, page elements, "Waiting for you", basic profile, guide reader, "Coming up", "Track on HUD" |
| HelixCore | Quests, skill trees, wheel, races, parties and clans, codex content, family tree, moon events |
| Tech | Recipes, machines, networks, alerts, suit status |
| MultiversalTale | Planets, star map, travel, ships, discovered worlds |

A piece belongs in ControlCore when two or more of the mods need it, or when it is a server or admin tool.

## Themes

- Four looks: **Slate** (today's colours, the default), **Grimoire**, **Blood Moon** and HelixCore's blue status
  window under a new name. "Tensura" is the name of a published series, so public mods should not carry it. Working
  name: **Azure**.
- The choice is a player preference, `controlcore:theme`. That gives it the Player Prefs row, `/cc-pref`, the settings
  API, the server default and reset without new code. The hub also shows it in its title bar.
- A look is a `Kit.ui` (named colours and styles) plus sprites. Layouts name a kit style and never a colour.
- The sprites come from SupernaturalBloodlines (same owner, MIT), through HelixCore's `tools/gen_ui.py`.
- A page keeps the look it opened with. Changing the theme reopens the page.
- Toasts, warnings and the key capture page follow the theme too.
- A test computes the contrast of every text colour on the surface it sits on, in every look, and fails under 4.5:1.

**Settled by the spike on 2026-12-23** (branch `research/theme-spike`, seen in game on Hytale 0.8.3): ControlCore writes
each look's layouts when the server starts and registers them with `CommonAssetModule.addCommonAsset` during setup.
A mod adds a look by shipping only a kit and sprites.

- The same kit name can be a flat colour in one look and a sprite in another (`Background: $K.@Panel`).
- Hytale's own controls keep Hytale's blue unless the kit styles them, so a kit also covers text fields, number fields,
  dropdowns, sliders, check boxes, colour pickers and scrollbars.
- Not tried yet: a look registered after players have joined.

## Frame

- A side menu replaces the nine top tabs: icon, name, and a small count when something waits.
- Players leaves Server Configs and becomes its own entry.
- Entries: Home, then the admin pages the viewer may see, then Mod Hub, then pages that mods pinned.
- The menu scrolls, so the number of pages has no limit.
- The menu has three groups with a short heading: You, Mods (with pinned pages) and Server (the admin pages). A group
  without a page the viewer may see is not drawn.
- The hub opens on Home or on the page used last: the existing player preference `controlcore:panel-start-tab` gets
  these two choices, and the choices players already saved keep working.
- `/cc-hub` opens it for every player. `/open-admin-config` and `/prefs` keep working and open their page.
- Rows get about 170 units narrower. The widest rows (key row, Custom death rule, player row) are refitted.

## Pages

HelixCore's `HubSession` model, made general. A page is data; ControlCore draws it.

- A page has an id (`modId:key`), a name, an icon, an order, who may see it, its content for a player, and what its
  buttons do.
- Elements: heading, text, fact, player with their head, progress bar, card, card grid with a detail page and an "x / y found" count, list,
  button row, switch, slider, dropdown, text field, a row for an existing setting, and an empty state with an
  optional button.
- An unavailable button is grey and says why.
- A button that destroys something needs a second press, through the existing `ConfirmGate`.
- Names and texts are `Text`, so they follow the player's language.
- A card may have an accent: red, gold, green, blue or violet. It is decoration only; state is always also said in words or
  by its mark. Every look has its own shade for each, and the contrast test covers them.

Safety:

- Who may see a page is checked when it is drawn and again on every click.
- A click counts only if that button is on the page as it is now.
- An error in a mod's code shows on its own card or page and is logged with the mod's name. The rest keeps working.
- A mod that is turned off loses its pages, cards and notices after the restart that turns it off.

## API 2.8.0

Names may change while building; the abilities may not shrink.

| Section | Read | Add | Change | Remove | Events |
|---|---|---|---|---|---|
| `themes()` | all looks, a player's look, server default | register a look | choose for a player, set the default | unregister | look chosen |
| `hub().pages()` | all pages, pages a player sees, a page's content | register a page | replace, reorder, hide, pin | unregister | page opened, button pressed |
| `hub().extensions()` | what mods added to a page | add elements to **any** page, built-in or from another mod | replace, reorder | remove | |
| `hub().home()` | cards a player sees | register a card | replace, reorder | unregister | |
| `hub().waiting()` | a player's items | post an item, with answers and an optional end time | update | withdraw | posted, answered, ran out |
| `hub().favourites()` | a player's favourites | add | reorder | remove | changed |
| `hub().shortcuts()` | admins' command buttons | add | edit | remove | changed |
| `hub().profile()` | a player's facts and buttons | register facts and buttons | replace, reorder | unregister | |
| `hub()` | which page a player has open | open a page for a player | refresh a page | close | opened, closed |

Limits on changing what another mod or ControlCore added:

- An extension can add to any page. On a page made of elements it can also hide or replace them by their id. It can never
  show a page or an element to someone its owner does not allow.
- When two mods replace the same element, the shared clash rule decides (priority, then mod id), and the clash list on the
  Health page names both mods.
- Admins can turn off any page, card or extension.

## Commands

`/cc-hub [page]`, `/cc-hub-pages`, `/cc-hub-page <page> <on|off>`, `/cc-favourites`, `/cc-favourite-add|remove <setting>`,
`/cc-waiting`, `/cc-waiting-answer <item> <answer>`, `/cc-shortcuts`, `/cc-shortcut-add|edit|remove`.
Themes and the start page use `/cc-pref`.

Shortcuts run the command as the player who clicked, with that player's own rights.

## Home

Cards the viewer may see: players online, last backup, health, pending restarts, maintenance, then mods' cards. Under
them "Waiting for you", then favourites with their real controls. An item that runs out says the time left, and one with a
sender shows that player.

## Moving HelixCore

1. Its tabs become pages registered through `hub().pages()`; `/hx-hub` opens the first of them.
2. Skill tree, wheel, race picker and accessories stay HelixCore pages and read the player's look from `themes()`.
3. `/hx-theme` and `HelixCoreApi.theme(...)` keep working and set the server default, marked as deprecated.
4. Its texts, now only English, move to language files.
5. Every HelixCore operation is checked against the API rule, with its own parity page and test.

Gaps found on 2026-12-23 by reading HelixCore's `api` package:

- Most sections can `register` content (genes, races, quests, trees, forms, needs, rites, ...) but cannot list what is
  registered. Only `abilities().find`, `items().slots`, `shop().offers` and `flags().all` read it back.
- Nothing registered can be removed, and replacing an entry is not promised in writing.
- No mod can add a hub tab, though `HubSession.Tab` was written with that in mind.
- `theme(...)` sets the look but nothing reads it.

Each registry therefore gets the same four calls: list, find, register (replaces the same id) and unregister, with one
shared rule for what happens to players who hold something that was removed: it stops working, and their saved progress
stays.

The move is the first real proof of the page API. What HelixCore cannot express is added to ControlCore, not worked
around.

## Build order

1. Spike: layouts and looks. Nothing else starts before this is answered in game.
2. Kit and Slate: same look as today, no colours left in the layouts. Then the other three looks.
3. Side menu.
4. Page model, Mod Hub and extensions.
5. Home, "Waiting for you", profile facts, shortcuts.
6. Favourites and start page.
7. HelixCore's move.

Each step ends with tests, all three languages, its API and parity rows, and an in-game check.

## Later release

Guide reader with chapters from mods and server owners, "Coming up", "Track on HUD". All with an API under the same rule.

## Not doing

Moving stars, glows, draggable maps and 3D previews: our current layout files have no way to do them. Look again if
Hypixel turns on the new UI system. No code from InfinityStonesExpanded (All Rights Reserved): ideas only.
