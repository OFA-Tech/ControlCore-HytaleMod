# A small data store for worlds, chunks and creatures: design (CC-866, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**. Nothing built.

## 1. What exists

`PlayerDataApi` keeps a text value per player, mod and key (`get`, `put`, `remove`, `removeAll(modId, player)`), under
the mod id, with the id `controlcore` refused for mods. There is nothing like it for a world, a chunk or a creature.
Mods that need it today keep their own files (and have to clean up themselves).

## 2. The shape (pick: the same shape as players)

A new `DataStoreApi` (name open), text values like `PlayerDataApi`, with the owner of the value as the first argument:

```
Optional<String> get(DataOwner owner, String modId, String key)
void put(DataOwner owner, String modId, String key, String value)
void remove(DataOwner owner, String modId, String key)
void removeAll(String modId, DataOwner owner)
DataStoreApi actingFor(PlayerId player)      // same rule as every API section
```

`DataOwner.world(String worldId)`, `DataOwner.chunk(String worldId, int chunkX, int chunkZ)`,
`DataOwner.creature(UUID id)`. A new interface, so no existing signature changes. Text, not objects: a mod that wants
structure writes JSON, as with players. **[call]** one API with three owners, not three APIs.

## 3. Where it is saved (pick, with what I could and could not verify)

| Owner | Pick | Why |
|---|---|---|
| World | A ControlCore file per world id (`WorldData/<worldId>.json`), written by the same safe writer as the other files (old copy kept when a write fails). It is never deleted by ControlCore on its own (section 4). | Small, easy to back up and to read. |
| Chunk, creature | **Engine components** (Hytale's own save): a component on the chunk or on the creature entity, holding the mod's keys. | It is saved and unloaded **with** the chunk or creature, so there is no cleanup to write, and no file that grows when worlds are reset. |

Verified in the 0.8.3 source: `Holder` keeps component data it does not know as `UnknownComponents` and revives it later
(comments around lines 411 to 568), so a removed mod's data stays in the save and comes back with the mod. **Not
verified:** that this holds for chunk saves too, and the exact registration call for a mod's own component and its
codec (I did not read that class). Both need a spike before building. **[call]** if the spike fails, creature and
chunk data also go to files, keyed by id, with the cleanup in section 4.

## 4. Cleanup

- **A world that is not there:** **nothing is removed by itself.** A world can be missing because it was deleted, because
  the mod that owns it was removed, or because it is not loaded yet; the data must stay and work again when it returns
  (as claims do). Admins see "data of worlds that are not there: N files, size" on the Saves screen, and can remove one
  by hand; the removal keeps a copy in the backup folder first and goes through History, so it can be undone.
  A world that is only unloaded is never listed as missing.
- **Creature gone:** with engine components nothing is needed. With files (the fallback): the same rule as worlds,
  nothing is removed by itself; entries whose creature the game no longer knows are listed for admins to remove with a
  copy. **[call]** the only automatic removal I would allow is a creature the game itself reports as dead, because it can
  never return; the owner decides whether even that waits for an admin.
- **Chunk reset:** the component goes with the chunk.
- **A removed mod's data:** stays (nobody asked to delete it). Admins see "data of mods that are not installed: N keys,
  size" on the Saves screen and can remove it with History, as ControlCore already does for player saves of missing mods.
  `removeAll(modId, owner)` is for the mod itself; ControlCore's own id stays refused.

## 5. Size limits (picks)

Key up to 64 characters, value up to 16 KB, 100 keys per mod per owner, 2 MB per mod across all owners. Over a limit the
`put` returns a failure and says which (never cuts a value). The world file is rewritten whole, so the 2 MB cap also
bounds the write. **[call]** the numbers; the existing per-mod save limits in `SavesService` are the model.

## 6. Who may call it

Mods through the API (any mod, its own id only: the same `refuseOwnId` rule). With `actingFor(player)` only an admin
may write another mod's data; a player may read nothing here (there is no player view). A player's presence near a
creature does not give a right to its data.

## 7. Tests and in-game rows

Round trip for each owner; a refused value over a limit; world file survives a failed write; a missing world's file is
still there and read again when the world returns, and is removed only by an admin, after a copy, through History; a
mod's data stays after the mod is gone; `controlcore` refused; `actingFor` of a non-admin refused.
In-game: write to a creature, move away so its chunk unloads, come back, read it; kill it, confirm it is gone.

## Proposed, not approved (2026-12-28)

Neither point is covered by the owner's yes. Nothing is to be built from them until they are settled.

1. `put` answers `Result<Void>`: section 5 already says a too-large `put` fails, but section 2 writes it as `void`.
2. Answers come later (`CompletionStage`), a creature is `creature(worldId, uuid)`, and a chunk or creature that is not
   loaded answers `DataStore.NotLoaded`. Components are only reachable while it is loaded, on its world's thread.

The spike in section 3, by reading the 0.8.3 source only (nothing run): a mod can register a component on both stores,
and chunk and entity saves both go through the registry that keeps unknown components and revives them.

## 8. Owner choices

1. One API, three owners, text values. **[call]**
2. World in a file, chunk and creature as engine components after a spike. **[call]**
3. The size numbers in section 5. **[call]**
4. Build after CC-258 (API baseline) so it ships as one minor.
