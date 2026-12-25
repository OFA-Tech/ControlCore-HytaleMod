# Mods record History: design (approved with changes, no code yet)

`api.history().record(modId, player, target, what, before, after, adminOnly)`. `player` is optional, `what` is a `Text`.

- **Who it shows:** a new kind, `MOD_ACTION`, which only this call writes. Every entry starts with the mod: "Eclipse Mod", or
  "Eclipse Mod, for Bob". The mod cannot give a player's name; ControlCore looks it up. `controlcore` is refused as `modId`.
  **Limit:** `modId` is what the mod says it is, so one mod can still name another. It can never look like ControlCore.
- **Before equals after:** kept for `MOD_ACTION` only, so "started an eclipse" is recorded. Both may be empty.
- **Admin only:** yes, the mod chooses each time (no default), and it holds in the panel, the command and `actingFor`.
  `ChangeRecorded` still carries the entry to other mods, as it does claims.
- **No rollback.**
- **Limits:** `modId` 64 characters, `target` 100, `before`/`after`/fallback text 200, 8 parameters of 100. Control,
  line-break and text-direction characters are refused. Refusals are a failure result, never a cut.
- **Room:** mod entries have their own 1000, at most 200 per mod, beside our 5000, which they cannot push out.
  30 per mod per minute, so the files on disk cannot be flooded either.
- **Mod removed:** the entry stays, with the mod's id as its name and the English fallback as its text.
- **Loops:** while listeners are told about a `MOD_ACTION`, `record` on that thread is refused. A listener that records
  later from another thread is held by the 30 per minute.
- **Older ControlCore** reading these files skips the lines it does not know and says how many.

Stored in the History line: the text's key, fallback and parameters, and `adminOnly`. `ChangeRecord` keeps its current
constructor.

## Approved changes (lead, 2026-12-24)

1. `modId` must be a mod that is installed and running now; anything else is refused. This replaces the "one mod can
   name another" limit only in part, and stops invented ids from getting round the per-mod limits.
2. On `actingFor(player)` the player is always that player, another one is refused, and `adminOnly` works as usual.
3. `ChangeRecorded` says when an entry is admin only, and `docs/api.md` says listeners that show entries to players
   must leave those out.
4. Our 5000 and the mods' 1000 also stay apart on load, trim and clear. Who may clear is unchanged; clearing says how
   many mod entries went.
5. Show by test or code whether an older ControlCore deletes unknown lines when it rewrites a file, and document it.
6. The rate limit has its own error code.

Tests: a refused value leaves nothing behind; the loop case with a listener recording at once and one recording from
another thread; 201 entries of one mod drop only that mod's oldest; the entry reads properly in all three languages and
after its mod is gone.

## Approved by the lead, with these changes

1. `modId` must be the id of a mod that is installed and running now; anything else is refused. This also keeps
   invented ids from getting around the limits per mod.
2. `record` on an `actingFor(player)` handle: the player is always that player, a different one is refused, and
   `adminOnly` works as usual.
3. `ChangeRecorded` for an admin-only entry says it is admin only, so a listener that shows entries to players can
   leave it out. `docs/api.md` says listeners must respect this.
4. ControlCore's 5000 and the mods' 1000 stay apart also when History is loaded, trimmed and cleared. Who may clear
   does not change; clearing says how many mod entries went.
5. An older ControlCore skips lines it does not know. Show by a test or from the code whether it deletes them when it
   next rewrites the file, and write the answer in the docs.
6. The rate limit has its own error code, so a mod can tell it from a wrong value.

Tests also cover: a refused value leaves nothing behind; the loop case with a listener that records at once and one that
records from another thread; 201 entries of one mod drop only that mod's oldest; the entry reads properly in all three
languages and after its mod is gone.

