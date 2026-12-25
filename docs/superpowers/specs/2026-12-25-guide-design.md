# Guide in the hub, and a reason for a refused teleport

Status: design only. The choices in section 12 are with the owner; nothing is built until his answer. Not part of 0.28.0; it targets the next minor version
(ControlCore 0.29.0, API 2.13.0, additions only).

## 1. What exists today

- **No guide reader.** The brief expected one. The shared hub design only lists it under "Later release": "Guide reader
  with chapters from mods and server owners". No code on the 0.24.0 or 0.28.0 branches mentions a guide, codex or
  bestiary, and HelixCore has no codex either.
- **The hub already draws what a reader needs.** A page is data made of elements (`HubElement`): headings, paragraphs,
  card grids that open into details and can say "x / y found", a text field, buttons, an empty state. The looks, Back
  through opened cards, and error isolation for mod code (`ModCode`) exist.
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

- The Guide's first page: "Continue reading", bookmarks, the search field, the chapters with "x / y" where a chapter has
  locked entries.
- A locked entry shows "???" and its hint. It opens to the hint only.
- A locked part is left out, with one line "More to find." at the end of the entry.
- An entry page has Previous and Next (within the chapter), Back, and Bookmark.
- A chapter page shows at most 40 entries, then pages.
- Every page opens at the top. **To check in game:** whether Hytale keeps the scroll position when a page is rebuilt,
  and whether the text field can submit on Enter.
- **No chapters:** the Guide is not in the side menu; `/cc-guide` answers "No mod has added a guide yet."

**Search:** on submit, 2 or more characters, in the player's language, ignoring case and accents, at most 30 results.
It looks only at what this player can read now: titles and parts of unlocked entries. Never at a locked title, a locked
part or a hint.

**Search cost:** a search runs on a click, so it must not translate the content there (500 entries of 40 parts per mod,
over several mods). ControlCore keeps a prepared, lower-case, accent-free text per language, built away from the world
threads and dropped when any chapter changes. The player's locks are applied to it at search time, part by part. A search
that arrives while the text is being built is answered when it is ready. It may be left out only if a measurement at the
total limit shows it is not needed.

**A page that changes while open:** the page keeps ids, not content. If the entry or chapter was registered again, the
next redraw shows the new content; if it was removed or locked, the page says "This page is no longer here." with Back.

**The two things only the game can show** (top of page, Enter in the search field) do not block the build. Each sits in
one small place, the search field also has a button, and each gets a row in the in-game checks.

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
| Bookmarks | 32 |
| Last read entry | 1 |

One value per mod means a mod that reaches its limit blocks no other mod. A refused unlock returns a failure and is
logged once. HelixCore's bestiary keeps its own storage; ControlCore stores only the keys HelixCore tells it.

`unlock` and `lock` may be called from any thread, by any mod, many times a second. The change counts in memory at once,
no ControlCore lock is held while events are told, an event is told only when something really changed, and many unlocks
become one write (the existing latest-write saver). A failed write is shown on Health and tried again.

The builder checks whether an offline player's data can be written. If not, `unlock` fails for an offline player and the
mod sends it again at the next join.

## 8. Limits on content

Refused when registering, with a message that names the mod and the limit.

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

`open` and `search` follow the player's locks. Keys carry the mod's id, and ids are taken on trust, as everywhere else.
Admins can switch a mod's chapters off (a server setting per mod). Commands, for the parity rule: `/cc-guide [entry]`,
`/cc-guide-search <words>`, `/cc-guide-bookmarks`, `/cc-guide-bookmark <entry>` (again to remove).

The reader is a built-in hub page made of the existing elements. No new layout files are expected.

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

**Proposal:** one default method on the guard.

```java
/** Why this traveller may not leave from here. Asked only after this guard said no; told only to the traveller. */
default Optional<Text> reasonFor(PlayerId traveller, BlockSpot from) {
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

MultiversalTale's refusals fit: a request is always within one world, and its causes (no right to this place, a trip
under way, a player stranded) are about the traveller and where they stand. MultiversalTale then turns its lambda into a
class with both methods; that is work in its repository.

## 12. Choices for the owner

| Choice | Recommendation |
|---|---|
| Server owners' own chapters in the first version? The hub design promises them; the split given here has mods only | Later. It needs a file format or an editor, its own design |
| Guide in the menu with no chapters | Hide it |
| Show locked entries as "???" with a count, or hide them | Show them: it is what makes players look. Hidden entries can come later |
| Search in the first version | Yes |
| A guard reason about the traveller only, so destination rules stay unexplained | Yes. Never telling where someone is matters more |
| A chapter from ControlCore about the hub itself | No, not until someone misses it |
