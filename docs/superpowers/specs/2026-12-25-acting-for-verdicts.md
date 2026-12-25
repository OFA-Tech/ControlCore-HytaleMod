# CC-015: which API sections need `actingFor`

The rule of every existing handle: without `actingFor` a mod has full rights; with it, the call has that player's
rights, as the same act by command or screen would. "Own" means the acting player themself.

| Section | Verdict | With `actingFor(player)`, or why there is nothing to refuse |
|---|---|---|
| `controlPanel` | needs | `open`, `openForMod`: own screen; another player's: admins |
| `huds` | needs | `setHidden`: own (`/cc-hud`); another player's: admins. `register`: mod's own act, admins |
| `notifications` | needs | every method: admins, as `/cc-toast` and `/cc-warn` |
| `scheduler` | nothing | runs the mod's own code later; no command or screen lets a player do it, so no right to check |
| `sessions` | needs | own session, world and combat; another's: the rights that show the Players list |
| `actions` | nothing | registering and firing are the mod's own acts; rules that react to a trigger are written by admins |
| `playerData` | nothing | the mod's own storage under its mod id; no command or screen shows or changes it |
| `themes` | needs | `choose`: own; `setServerDefault`, `register`, `unregister`: admins |
| `blockChanges` | nothing | the `BlockActor` already names who acts, and claims and limits are judged for that actor |
| `hub` | needs | `open`, `refresh`, `close`, `openPage`: own; another's: admins |
| `hub().pages()` | needs | `setEnabled`, `setPinned`, `setOrder`, `register`, `unregister`: admins; `visibleTo`, `content`: own, or admins |
| `hub().extensions()` | needs | `setEnabled`, `register`, `unregister`: admins |
| `hub().home()` | needs | `visibleTo`: own, or admins; `register`, `unregister`: admins |
| `hub().profile()` | needs | `content`: the viewer must be the acting player; `register`, `unregister`: admins |
| `hub().favourites()` | needs | own only |
| `hub().waiting()` | needs | `of`, `answer`: own; `post`, `update`, `withdraw`: admins |
| `hub().tracking()` | needs | `of`, `end`: own (`/cc-untrack`); `track`, `update`: admins |

`hub().shortcuts()` already has it.

## Choices [call]

- A refused method that returns nothing (`void`) does nothing; one that returns `Result` fails with a forbidden error;
  a refused read answers empty (`Optional.empty()`, an empty list, or `false`).
- `actingFor` is added to the interfaces as a new method. Nothing outside ControlCore implements them (checked in the
  folders next to it), so no other mod's code stops compiling.

## Seen while listing, not changed

`playerData().removeAll(player)` removes every mod's data for that player, so any mod can wipe another's.
