# Guide in the hub, and a reason for a refused teleport

Status: approved with the recommendations of section 12 (search and bookmarks in the first version; locked entries shown as
"???" with a count; the Guide hidden while no chapter exists; no ControlCore chapter; server owners' chapters later;
the teleport reason tells about the traveller only). Not part of 0.28.0; it targets ControlCore 0.29.0, additions only:
the Guide is API 2.16.0 and the teleport reason is API 2.17.0 (0.28.0 is API 2.15.0).

## 1. What exists today

- **No guide reader.** The brief expected one. The shared hub design only lists it under "Later release": "Guide reader
  with chapters from mods and server owners". No code on the 0.24.0 or 0.28.0 branches mentions a guide, codex or
  bestiary, and HelixCore has no codex either.
- **The hub already draws what a reader needs.** A page is data made of elements (`HubElement`): headings, paragraphs,
  card grids that open into details, a text field, buttons, an empty state. The looks and error isolation for mod code
  (`ModCode`) exist. A card grid's total counts the cards it draws, so it cannot say "3 of 8 found" for cards it does
  not draw. A card's details are built for every card on every draw, and Back only knows opened cards, so a reader
  whose pages are made on demand needs a page class of its own (section 9).
- **Saving per player** exists with save versions (favourites use it, at most 30).
- **Translations:** `Text` keys resolve through Hytale's language files, so another mod's keys work. Order: the player's
  language, then en-US, then the English written in the code. ControlCore itself ships en-US, pt-BR and es-ES.
- **Bloodlines' guide codex** (the owner's design, 2026-12-20) gives the lessons used here: sections, grouped long lists,
  pages open at the top, search never shows a locked entry, discovery has its own storage with a tested size limit,
  bookmarks of hidden entries stay saved.

## 2. Goals and non-goals

Goals: ControlCore owns one reader with chapters, search, bookmarks and "continue reading". Any mod adds chapters through
the public API. HelixCore owns its bestiary and only shows it through this reader.

Non-goals: no bestiary logic in ControlCore, no 3D models, no new look or layout system, no server-owner chapters in the
first version, no change to the hub's page model for other mods.

## 3. Approaches: who decides that an entry is locked

| | How | Against |
|---|---|---|
| A. Ask at draw | The reader asks the owning mod for each entry each time | Mod code runs on the world thread for every click; a slow mod freezes the world, and search asks about everything |
| B. **Mod tells ControlCore** (picked) | The mod calls `unlock(player, key)` when something happens; ControlCore stores it | ControlCore keeps a second copy of what the mod knows |
| C. Ask once per open, off the world thread, with a time limit | The mod returns a player's set of keys | Waiting pages, timeouts and a cache, to solve what B does not have |

**B**: the owning mod decides, by telling. ControlCore calls no mod code while it draws, so a mod that throws or is slow
can only delay or fail its own call. Nothing is shown that was not unlocked: if the mod fails before calling, the entry
stays locked. The second copy is cheap, and a mod repairs it by sending its keys again when a player joins (calling
`unlock` twice changes nothing).

## 4. Content model

- **Chapter:** id (`mod:key`), title, short intro, icon path (may be empty), order, its entries.
- **Entry:** id (`mod:key`), title, group (may be empty), optional hint, optional **unlock key**, its parts.
- **Part:** a heading, a paragraph or a fact (label and value), with an optional unlock key of its own.

All of it is fixed data with `Text` values, registered once. A mod changes it by registering the same chapter id again.
An entry without a key is always open. Part keys give tiers without ControlCore knowing what a tier is: HelixCore puts
`seen` on the lore parts and `defeated` on the reward parts of one creature.

Not in the model: anything computed per player ("killed 3 times"). A mod that needs it uses its own hub page.

## 5. What a player sees

Guide (chapters) → chapter (entries under group headings) → entry.

- The Guide's first page: "Continue reading", bookmarks, the search field with a Search button, the chapters. A chapter
  with locked entries shows "x / y" (unlocked, of all) in the corner of its card: x is the number of entries this player
  can open now. Nothing stores which entries were read, only the last one, so opening an entry never changes x. The card
  grid's own total is not used, because it counts the cards drawn.
- A locked entry shows "???" and its hint. It opens to the hint only.
- A locked part is left out, with one line "More to find." at the end of the entry.
- An entry page has Previous and Next (within the chapter), Back, and Bookmark.
- A chapter page shows at most 40 entries, then pages.
- Every page opens at the top. **To check in game:** whether Hytale keeps the scroll position when a page is rebuilt.
- **The menu has a Guide tab**, and the Guide can be a player's start tab, like the other tabs. **No chapters:** the tab
  is not in the side menu and is not offered as a start tab; `/cc-guide` answers "No mod has added a guide yet."

**Search:** a text field cannot submit on Enter today, so the search runs from a Search button next to the field. It
needs 2 or more characters, uses the player's language, ignores case and accents, and gives at most 30 results.
It looks only at what this player can read now: titles and parts of unlocked entries. Never at a locked title, a locked
part or a hint.

**Search cost:** a search runs on a click, so it must not translate the content there (500 entries of 40 parts per mod,
over several mods). ControlCore keeps a prepared, lower-case, accent-free text per language, built away from the world
threads and built again for the first search after any chapter changes (it belongs to one content snapshot; the old text is let go at that search). The player's locks are applied to it at search time, part by part. A search
that arrives while the text is being built is answered when it is ready. Measured at the total limit (2,000 entries of 40
parts) with the prepared text: about 110 ms to build and answer the first search, 1 ms for each later one. Without it
every click would translate and fold 80,000 parts, so it stays. The language is the player's, then the file of the same
family (`pt-PT` uses `pt-BR`), then English. A hint is never in the prepared text.

**A page that changes while open:** the page keeps ids, not content. If the entry or chapter was registered again, the
next redraw shows the new content; if it was removed or locked, the page says "This page is no longer here." with Back.

**The one thing only the game can show** (the scroll position after a rebuild) does not block the build. It sits in one
small place and gets a row in the in-game checks.

## 6. Removed mods and changed content

A removed or switched-off mod's chapters are gone after the restart. Its unlock keys and the player's bookmarks to its
entries stay saved and are not shown; they come back with the mod. The same holds for a single entry a mod no longer
registers. "Continue reading" pointing at something not shown is not drawn. Nothing is deleted on its own; only the
player removes a bookmark and only the owning mod calls `lock`.

A bookmark of an entry that is locked again is drawn as "???". Only an open entry can be bookmarked.

## 7. Saved per player

| What | Limit |
|---|---|
| Unlock keys, **one saved value per mod** | 1,000 per mod |
| Bookmarks | 32 listed ones; those of entries that are gone or switched off do not count and stay saved, 96 in all, oldest hidden first dropped |
| Last read entry | 1 |

One value per mod means a mod that reaches its limit blocks no other mod. A refused unlock returns a failure and is
logged once. HelixCore's bestiary keeps its own storage; ControlCore stores only the keys HelixCore tells it.

`unlock` and `lock` may be called from any thread, by any mod, many times a second, for a player who is online or not
(player data is kept in memory, written in batches and works for offline players). The change counts in memory at once,
no ControlCore lock is held while events are told, an event is told only when something really changed, and many unlocks
become one write. A failed write is shown on Health and tried again.

ControlCore keeps the unlock keys of a player who is online in memory, per mod, and does not read the saved JSON again on
each read. A player who leaves, and a player who is not online, is not kept: the keys are read from the saved value
when needed, and written when they change. `unlocked` also lists the keys of a mod without a chapter, found from the
player's saved keys. `playerData().removeAll(player)` and `removeAll("controlcore", player)` leave the Guide's data alone
(with its copies and damaged values); if the saved value is gone some other way, the player simply has no unlocks until
the mod sends its keys again, with no error and no stale keys left in memory.

## 8. Limits on content

Refused when registering, with a message that names the mod and the limit. The message goes to the mod's code and to
Health, which only admins read; it is never shown to a player.

| What | Limit |
|---|---|
| Chapters per mod | 20 |
| Entries per mod | 500 |
| Parts per entry | 40 |
| Id or unlock key | 64 characters |
| Chapters, all mods together | 100 |
| Entries, all mods together | 2,000 |

The totals bound the prepared search text and the menu, which the per-mod limits alone do not. A mod that registers
after a total is full is refused and named; the order mods load in decides which, so Health says that a total was reached.

Text length is only known after translation: a title is cut at 100 characters and a paragraph at 2,000 when drawn.

## 9. API, commands, rights

`ControlCoreApi.get().guide()`:

- content: `register(modId, chapter)`, `unregister(modId, chapterId)`, `chapters()`, `entry(id)`
- locks: `unlock(player, key)`, `lock(player, key)`, `unlocked(player)`
- reading: `open(player, entryId)`, `search(player, query)`, `bookmarks(player)`, `bookmark`, `unbookmark`,
  `lastRead(player)`
- events: entry unlocked, bookmarks changed

`open(player, entryId)` stores the entry as the player's last read, then opens the Guide tab. `open` and `search` follow
the player's locks. Keys carry the mod's id, and ids are taken on trust, as everywhere else. Admins can switch a mod's
chapters off (a server setting per mod).

**`actingFor`:** `guide().actingFor(player)` limits every call to what that player may do. Reading (`search`,
`unlocked`, `bookmarks`, `lastRead`, `open`) and bookmarks are for oneself; `register`, `unregister`, `unlock` and
`lock` are for admins. A call made for another player never shows that player's locks to a non-admin.

**Commands**, for the parity rule: `/cc-guide [entry]`, `/cc-guide-search <words>`, `/cc-guide-bookmarks`,
`/cc-guide-bookmark <entry>` (again to remove). Every command has a screen and a row in `docs/parity.md`; API methods get
their row there as they are added.

**Mods hidden from players** (`controlcore:mods-hidden`): a hidden mod's chapters still show, because they are the
mod's content, but the mod's name and raw id never reach a player: not in search results, bookmarks, the chapter
list, nor in error texts. Admins have a switch per mod for its chapters. The Guide is added to the mods-hidden line of
`wiki/Mods-Tab.md` when it is visible to players. Health's limit messages (section 8) name the mod and are for admins only.

**The reader is a built-in hub page class with its own state**, like the People and World pages, and its own Back
hook. It does not use cards with `details`, because those are built for every card on every draw, and the Guide must
build a page only when it is opened. It is made of the existing elements and looks: no new look and no new layout
system.

## 10. First version and later

**First:** everything above, in ControlCore. HelixCore's bestiary follows as HelixCore work: it registers one chapter and
sends unlock keys.

**Later:** chapters written by server owners; pictures in entries; a "new" mark; links between entries; entries that are
not listed at all until unlocked; opening an entry from something in the world.

**Order of work:** (a) model, limits, unlocks and saving; (b) search; (c) reader page, commands and API; (d) the
teleport reason, as its own commit. Failing test first, deliberate breaks after a, b and d.

**Tests:** locks and search as pure tests (a locked word never matches, by title, part or hint); removal and return of a
mod keeps bookmarks and unlocks; each limit; one mod at its limit does not block another; language fallback.

## 11. A reason for a refused teleport

Today `TeleportGuard.mayTravel` returns yes or no. When it says no at accept time, only the player who **accepted** is
told ("You can't teleport there"), and the request stays open. That may not be the player who wanted to travel.
`PlayerGuard` already covers ghosts and stranded players, so what is left for a teleport guard is only "no right to this
place".

**Proposal:** one default method on the guard, shaped like `PlayerGuard.reason`.

```java
/**
 * Why this traveller may not leave from here. Asked only after this guard said no; told only to the traveller, so
 * write it in the traveller's language.
 */
default Optional<String> reasonFor(PlayerId traveller, BlockSpot from) {
    return Optional.empty();
}
```

- Old guards, lambdas and already built jars keep working: they give no reason.
- **It is given neither the other player nor the destination.** A reason built from these two values cannot say where
  the other player is. A mod can still look that up itself; the javadoc forbids it, and ControlCore cannot check it.
- Only the traveller is told. The other player keeps the general sentence.
- At accept time: if the traveller is the one accepting, the reason replaces the general sentence; if not, the traveller
  is told the reason once per request, so repeated accepting cannot flood them. At move time it follows "You can't
  teleport there".
- A refusal about the destination ("nobody may teleport into the arena") gives no reason. That is the price of the rule.
- Only the first guard that says no is asked. A throw, or nothing, means the general sentence. At most 200 characters.
- Claims give no reason, as today: a claim is about the destination.

MultiversalTale's refusal fits: a request is always within one world, and the one cause left for a teleport guard, no
right to this place, is about the traveller and where they stand (ghosts and stranded players are `PlayerGuard`'s). Its
lambda then becomes a class with both methods; that is work in MultiversalTale's repository.

**As built (API 2.17.0).** The default method is `Optional<String> reasonFor(PlayerId traveller, BlockSpot from)`. A
guard whose `mayTravel` threw is not asked for a reason (it said nothing on purpose), and the guards after the one that
said no are not asked at all. "Once per request" is one flag shared by every stage of the request, so a second accept,
and the move after an accept that was refused with a reason, do not tell the reason again; the general sentence is still
told each time. The reason is told as plain text through the same messenger as the other teleport texts; no new text key
was needed.

## 12. Choices for the owner

Answered: every recommendation below was approved.

| Choice | Recommendation |
|---|---|
| Server owners' own chapters in the first version? The hub design promises them; the split given here has mods only | Later. It needs a file format or an editor, its own design |
| Guide in the menu with no chapters | Hide it |
| Show locked entries as "???" with a count, or hide them | Show them: it is what makes players look. Hidden entries can come later |
| Search in the first version | Yes |
| A guard reason about the traveller only, so destination rules stay unexplained | Yes. Never telling where someone is matters more |
| A chapter from ControlCore about the hub itself | No, not until someone misses it |
