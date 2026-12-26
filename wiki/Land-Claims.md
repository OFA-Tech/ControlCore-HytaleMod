# Land claims

Since ControlCore 0.26.0. A claim keeps other players from building, breaking and using blocks on your land.

## For players

Open the **Land** page in `/cc-hub`, or use the [commands](Commands).

- Land is claimed in **chunks**: squares of 32 x 32 blocks, from the bottom of the world to the top.
- "Claim this chunk" claims where you stand. A chunk next to your claim is added to it.
- Write a name in the field above the buttons to add the chunk to your claim of that name, or to start a new claim with
  that name. If two of your claims touch the chunk, you need to write which one.
- The search field narrows your claims by name.
- You can have 16 chunks in up to 8 claims, unless your server says otherwise.
- Trust a player to **use** your blocks (chests, doors and the like), or to **use and build**. Remove them at any time.
  While another mod has stopped a player (a ghost, for example), their trust does not count: they are treated as a
  stranger on your land until the stop ends. Your own claim and claims open to use work as before.
- "Everybody may use blocks here" is for shops. It lets nobody build.
- The page gives the corners of each chunk as numbers. Nothing is drawn in the world.

## What a claim does not cover

A claim does **not** protect against fighting, creatures, items on the ground, fire, flowing liquids or falling blocks.

## Frequencies

Teleporters, signals and storage of other mods can share a **frequency**. Make one under "My frequencies" on the Land
page. It starts private: only you and the server's admins see and use it. Make it public to let everybody use it. You can
have up to 32. A deleted one is gone for good, so blocks that used it need a new one. Under "Public frequencies" you see
the public ones of other players, to read only.

## For server owners

| Setting | Default | What it does |
|---|---|---|
| Player claims | on | Turn it off if you use another claims mod. Existing player claims stay saved but protect nothing |
| Land per player | 16 | Chunks a player may claim. `/cc-claim-limit` changes it for one player, and so does the Land page for admins: write the player's name, then the number, also for a player with no claim |
| Claims per player | 8 | Separate claims a player may have |
| Trusted players per claim | 50 | |
| Worlds without player claims | none | World names |
| Machines may change blocks | on | Machines of mods that ask ControlCore |
| Machines of players who are away may change blocks | in their own claims | Or everywhere, or nowhere. Away means offline or in another world |
| Weather may change blocks | on | Storms, meteors and the like |
| Weather may change blocks in claims | off | |
| Block changes per tick and world / per player | 64 / 16 | Machines wait when it is reached |

- To build in somebody's claim as an admin, switch on "Work in others' claims". It is off again after you join.
- **Server claims** (spawn, roads) have no limit. Only admins make them.
- With "everywhere" for away players, another protection mod may not be able to stop their machines. A mod that asks
  nobody, and places or breaks blocks by itself, is not stopped by claims either.
- Claims are kept in `claims.json`, with the last readable copy beside it. If the file cannot be read, that copy goes on
  protecting the land and nobody can change claims until an admin accepts it (`/cc-claims-accept`) or repairs the file.
  If the copy cannot be read either, no land is protected from players and machines stop.
- Before an admin takes something from another player's claim or limit, `claims.json` is copied to
  `claims.json.before-admin-<time>` (the newest 10 are kept; a larger number is newer). To put one back, stop the server,
  keep the current `claims.json` under another name, copy the one you want to `claims.json` and start the server. Every
  claim returns to how it was then, so later changes by anyone are lost.
- Frequencies are kept in `frequencies.json`. If another program has it locked, it is tried again after 10 seconds. If it cannot be understood, frequencies cannot be changed until it is
  repaired and the server restarted.
