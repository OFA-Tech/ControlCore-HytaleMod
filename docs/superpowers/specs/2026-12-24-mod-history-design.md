# Mods record History: design (waiting for approval, no code yet)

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
