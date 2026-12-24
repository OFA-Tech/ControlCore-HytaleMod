# Land claims, block changes and frequencies: design

Status: approved by the lead on 2026-12-24, with six changes that are worked in below.

Marks: **[source]** read in the 0.8.3 server source, **[test]** a guess to check in game, **[call]** my choice, easy to change.

## 1. What it does

Three things the other mods share:

1. **Land claims.** A player claims land. Strangers cannot build there or use its blocks.
2. **One question, "may this block be changed here?"** Machines, powers and weather ask it before they change a block. A
   protection mod answers one mod instead of four.
3. **A small list of frequencies** that teleporters, signals and storage can share.

Not in the first version: parties that own land, a rule for every kind of block, keeping chunks loaded, a map, renting or
selling land, claims on ships, and claims that run out by themselves.

Ideas come from Open Parties and Claims (`research/coverage/creatures.md` section 8). It is LGPL: ideas only, no code or texts.

## 2. A claim

A claim is one or more **chunks** in one world, from the bottom to the top. A chunk is 32 x 32 blocks **[source]**. A chunk
belongs to one claim at most.

| Part | Meaning |
|---|---|
| `id` | Random, never changes |
| `name` | Chosen by the owner |
| `owner` | A player, or the server (spawn, roads) |
| `world`, `chunks` | Where it is |
| `trusted` | Players who may **use** blocks, or **use and build** |
| `openToUse` | Everybody may use blocks here, for a shop. Off by default |

### Who may do what

| | Build and break | Use chests, doors and other blocks |
|---|---|---|
| Owner | yes | yes |
| Trusted to build | yes | yes |
| Trusted to use | no | yes |
| Stranger | no | only if `openToUse` |
| Admin | only after switching on "Work in others' claims" | same |
| Creature, or an explosion nobody caused | no | - |

- The admin switch is off after every join, so an admin does not break something by accident **[call]**.
- An admin's own claims work like everyone's. Server claims are changed by admins with the switch on, and by trusted players.
- Land nobody claimed stays as it is today.
- **Groups:** ControlCore has none. A mod that has them, such as HelixCore, can offer a service through `links()`:
  `ClaimFriends.trust(owner, player)` answers none, use or build. It can only add trust in player claims. An error adds none.

### Limits

- **Chunks per player:** 16 by default **[call]**. An admin can give one player another number.
- **Claims per player:** 8 by default **[call]**.
- **Trusted players per claim:** 50 by default.
- **Worlds:** a setting lists the worlds where players may not claim.
- Lowering a limit takes nothing away. The player can only remove land until they are below it.
- Server claims have no limit.

### Turning player claims off

The setting **"Player claims"** is on by default. It is for servers that use another claims mod.

- Off: players cannot claim, and existing player claims protect nothing. They stay in the file and are back when it is on
  again. Server claims go on working **[call]**.
- The text of the setting says: "While this is off, nobody has a claim of their own. Machines of players who are away then
  change no blocks, unless you set 'Machines of players who are away may change blocks' to everywhere. With everywhere, your
  other claims mod may not be able to stop them."

### Pages and commands

A new page **Land** in the hub, for everyone. Rights are checked again on every click.

| Page | Command | API |
|---|---|---|
| Claim the chunk I stand in, as a new claim or added to one | `/cc-claim [--name=<claim>]` | `create`, `addChunk` |
| Give up a chunk or a whole claim (second press) | `/cc-unclaim`, `/cc-claim-delete <claim>` | `removeChunk`, `delete` |
| My claims, with corners and the number of chunks left | `/cc-claims` | `of(owner)`, `limit(player)` |
| Whose land is this? | `/cc-claim-here` | `at(world, x, z)` |
| Name, trusted players, open to use | `/cc-claim-name`, `/cc-claim-trust`, `/cc-claim-untrust`, `/cc-claim-open` | `rename`, `trust`, `untrust`, `setOpenToUse` |
| Admin: all claims, search, server claims | `/cc-claims --all` | `all()`, `createServer` |
| Admin: move to another owner, set a player's limit | `/cc-claim-give`, `/cc-claim-limit` | `transfer`, `setLimit` |
| Admin: work in others' claims | `/cc-claim-admin` | `setAdminMode` |

- A refused player gets one short line with the owner's name, at most once every 2 seconds.
- The page writes the corners of a chunk as numbers, because Hytale does not show chunk borders. Drawing the border comes later.
- Every change is in History with the acting player.

### Admin view and repair

The admin list shows owner, size, world and when the owner was last here. It marks:

- the world is gone
- the owner has not been here for 60 days **[call]**
- the owner is over the limit
- two claims in the file have the same chunk, which only editing by hand can cause. The older claim keeps it

Nothing is removed by itself. An admin deletes or transfers by hand, after a second press, and a copy of the file is kept.

### Saving

`claims.json`, with a save version, written on every change.

The last version that could be read is kept beside it as a copy.

**If the file cannot be read,** the usual rule would start with an empty list, and all land would be open. So claims are
different:

1. **The copy can be read:** it goes on protecting the land. Nobody can change claims until an admin accepts the copy or
   repairs the file.
2. **The copy cannot be read either:** nobody can claim, and machines, powers and weather change nothing, until an admin
   accepts the empty list or puts a file back. Players can still build by hand.

In both cases the damaged file is kept, and admins see it on the Health page and when they join.

## 3. What Hytale lets us stop

| What happens | How we hear of it **[source]** | Stopped? |
|---|---|---|
| Break, damage, harvest by hand | `BreakBlockEvent`, `DamageBlockEvent` | Yes |
| Place a block | `PlaceBlockEvent` | Yes |
| Open a chest, a door, a bench | `UseBlockEvent.Pre` | Yes |
| Explosion | `DamageBlockEvent`, with or without somebody who caused it | Yes |
| **Bucket: pour or take a liquid** | No block event. `InteractionChainStartEvent` comes first and can be cancelled | **[test]** |
| **Hoe and other tools that change a block into another** | Same | **[test]** |
| Fire burning a block | `EnvironmentBreakBlockEvent`, after the block is gone | **No** |
| Liquid flowing in from next door | Nothing | **No** |
| A block that falls because its support is gone | Nothing we can cancel | **No** |

**Buckets and hoes:** when such an interaction starts, the server does not know the exact block yet. So we refuse it when the
player stands in, or within reach of, a claim where they may not build **[test]**. A bucket is then also refused just outside
a claim. That is the safe side, because the liquid would flow in. We need the list of interactions that pour, take or change;
a mod can add its own. **If it does not work:** buckets are a known gap, and the wiki and the Land page say so.

The wiki and the Land page say plainly what a claim does **not** cover: fighting, creatures, items on the ground, fire,
flowing liquids and falling blocks.

## 4. May this block be changed here?

```java
BlockActor drill = BlockActor.machine("mymod", owner, machinePosition);

Result<BlockBreak> asked = api.blockChanges().prepareBreak(drill, at);
if (asked.isSuccess() && fits(asked.value().preview())) {
    Result<List<BlockDrop>> drops = asked.value().finish();
    if (drops.isSuccess()) {
        store(drops.value());
    }
}
Result<Void> placed = api.blockChanges().place(drill, at, "Rock_Stone", rotation);

Subscription guard = api.blockChanges().guard("myclaims", change -> mayChange(change));
```

### Who acts

| Actor | For | Without an owner |
|---|---|---|
| `player(modId, player)` | A power or tool the player uses now | - |
| `machine(modId, owner, block)` | A machine working by itself | Refused: `Blocks.NoOwner` |
| `nature(modId)` | Weather, meteors | Never has one |

### Order of the checks

1. **The call:** on the world's own thread, the chunk loaded, in the world itself and not on something that moves.
2. **Admin switches:** machines and nature each have one. Each mod's own switch is the mod's work.
3. **Limit per tick.**
4. **Claims.** Every cell of a large block is checked, so nothing sticks out into a neighbour's land.
5. **Owner offline** (below).
6. **Guards** of other mods.
7. **Hytale's own event,** for protection mods that do not know us (section 5).
8. **The block again.** If it changed while others were asked, the answer is `Blocks.Changed`.

One refusal is enough. The answer has a code and the name of the mod that refused, so a machine can say why it stands still.

### Owner offline

- The setting **"Machines of players who are away may change blocks"** has three values: in the owner's own claims (default),
  everywhere, nowhere.
- "Own claim" means the owner of the machine is the **owner** of the claim. Being trusted there is not enough.
- With "everywhere", claims and guards are still asked.
- A server claim counts as nobody's, so no player's machine works there while they are away.

**Nature** never changes blocks in a claim, unless an admin allows it. Outside claims it may, after the other checks.

### Limit per tick

- 64 changes per world and 16 per owner in one tick **[call]**, both settings. The second keeps one player from using it all.
- The nature of each mod counts like one owner, so a storm cannot use up what the machines need.
- Questions count, not only changes, because asking is the expensive part.
- Over the limit the answer is `Blocks.Busy`: try again next tick. It is not a refusal, and the machine does not stop.
- After a real refusal a machine waits at least a second before it asks again. That is a rule in the docs, not in our code.

### Guards

- Called **outside our locks**, on the world's thread. Claims are read from a copy that never changes, so no lock is needed.
- **An error in a guard, or `null`, is a refusal.** It is logged once with the mod's name and shown on the Health page.
- A guard can only refuse. It cannot allow what a claim forbids.
- A guard that asks us about a change gets `Blocks.Nested`, so two mods cannot ask each other for ever.
- Several worlds may ask at once. We cannot stop a guard that never returns; the docs say "answer fast and never wait".

### The change itself

- **Breaking:** `prepareBreak` rolls the drops once. `preview()` only shows them, so a machine can see whether they fit.
  `finish()` removes the block and hands the same drops over. Nothing falls on the ground.
- **A refused `finish()` gives nothing.** It is refused when the block changed, the tick is over or it was already called. A
  machine keeps only what `finish()` returned, or items would be copied.
- **Blocks with something inside,** such as chests, are refused for machines and nature in the first version
  (`Blocks.HasContent`). Hytale throws the content out by itself when the block goes **[source]**, so it could be lost or doubled. A growing crop is the one exception (lead, after step 3): its state holds only growth.
- `ask(actor, at, kind)` only asks. It is for a mod that makes the change itself, and it counts for the limit.
- After a change, `BlockChanged` is sent with the actor.
- A power that already breaks blocks through Hytale as the player, as HelixCore's flight does, is stopped by claims without
  calling us. It needs the function only for the limit.

## 5. Protection mods that do not know us

| Case | What we send first | Can such a mod refuse? |
|---|---|---|
| Owner online, break | `BreakBlockEvent` as that player | Yes |
| Owner online, place | `PlaceBlockEvent` as that player | Yes |
| Owner offline or nature, **break** | `DamageBlockEvent` without a player, as Hytale does for an explosion nobody caused | Only if it listens for that **[test]** |
| Owner offline or nature, **place** | Nothing fits: `PlaceBlockEvent` needs somebody | **No** |

- The third row is new compared with TechnicalCore's design, which says such a break cannot be refused. That is true of
  `EnvironmentBreakBlockEvent`, but `DamageBlockEvent` comes before the break and can be cancelled **[source]**.
- This is why "in the owner's own claims" is the default for offline owners.
- If a listener moves or turns the block in the event, we refuse. We do not follow the change.
- Hytale's own areas (trigger volumes) with "no build" and "no destroy" rules listen to the first two rows, so they work with
  machines of online owners. "No destroy" does not listen to the third.
- **The other way round:** a protection mod's land is not a claim to us. If a server uses such a mod instead of ours, its
  author adds a guard, or the admin chooses "nowhere". The admin can also turn our player claims off (section 2).

## 6. A machine is not the player's own work

Because we send Hytale's event **as the player**, listeners take it for the player's own hand.

| Who listens | What happens | What we do |
|---|---|---|
| HelixCore quests and experience | Nothing today: no signal comes from breaking or placing | A later signal must ask first (below) |
| HelixCore homes | A machine that places a bed would give the player a home | HelixCore skips machine changes |
| TechnicalCore ownership | A machine placed by a machine belongs to the same owner | Correct as it is |
| Hytale's gathering tasks | They count what enters the player's inventory **[source]** | Drops go to the machine, so nothing counts |
| Hytale's area triggers ("block broken") | They run later and name the player **[source]** | Cannot be told apart. Goes in the wiki |
| Hytale's creatures that react to breaking | They may blame the player **[source]** | Same |
| Newly placed blocks | The spot is marked fragile for a moment, even if a later listener refuses **[source]** | Harmless, row in the in-game checks |

**How a mod asks:** `api.blockChanges().current()` returns the change being asked about, and is empty for the player's own
work. It is valid inside the listener, on the same thread, and is cleared even after an error.

```java
if (api.blockChanges().current().isPresent()) {
    return; // a machine did it: no quest, no experience
}
```

## 7. Frequencies

| Part | Meaning |
|---|---|
| `id` | Random. Blocks save this, so renaming breaks nothing |
| `owner` | The player who made it |
| `name` | Unique for that owner, without regard to capitals |
| `isPublic` | Public: everyone sees and uses it. Private: only the owner and admins |

- API: `all()`, `visibleTo(player)`, `find(id)`, `mayUse(player, id)`, `create`, `rename`, `setPublic`, `delete`,
  `actingFor(player)`. Event: `FrequencyChanged`.
- Only the owner or an admin changes one. Limit: 32 per player **[call]**.
- A deleted id is never used for another frequency; an admin can bring the deleted one back from History. A block that
  has it shows "no frequency" meanwhile.
- A file that is only locked is tried again after 10 seconds. An empty answer can be temporary, so blocks keep the id.
- Made private: others lose it at once, because `mayUse` is asked on use.
- It says nothing about what is sent. Range, cost and content belong to the mod that uses it.
- Page: a second part of **Land**, "My frequencies" **[call]**. Commands: `/cc-frequencies`, `/cc-frequency-add`,
  `-rename`, `-public`, `-delete`. File: `frequencies.json`.

## 8. API sketch

```java
public interface ClaimsApi {
    ClaimsApi actingFor(PlayerId player);

    List<Claim> all();
    List<Claim> of(PlayerId owner);
    Optional<Claim> find(String claimId);
    Optional<ClaimInfo> at(String world, int blockX, int blockZ);
    boolean mayBuild(PlayerId player, String world, int blockX, int blockZ);
    boolean mayUse(PlayerId player, String world, int blockX, int blockZ);

    Result<Claim> create(PlayerId owner, String name, ChunkSpot first);
    Result<Claim> createServer(String name, ChunkSpot first);
    Result<Claim> addChunk(String claimId, ChunkSpot chunk);
    Result<Claim> removeChunk(String claimId, ChunkSpot chunk);
    Result<Claim> rename(String claimId, String name);
    Result<Claim> trust(String claimId, PlayerId player, Trust trust);
    Result<Claim> untrust(String claimId, PlayerId player);
    Result<Claim> setOpenToUse(String claimId, boolean open);
    Result<Claim> transfer(String claimId, PlayerId newOwner);
    Result<Void> delete(String claimId);

    int limit(PlayerId player);
    Result<Void> setLimit(PlayerId player, int chunks);
    Result<Void> resetLimit(PlayerId player);
    Result<Void> setAdminMode(PlayerId admin, boolean on);
}
```

- `actingFor(player)` has that player's rights, as in the other APIs. Without it a mod has full rights, and History says so.
- **Privacy:** acting for a normal player, `all()`, `of()` and `find()` give only claims where they are owner or trusted, so
  nobody can list where everybody lives. `mayBuild`, `mayUse` and `limit` answer only about that player.
- `ClaimInfo` has the claim's name, its owner and whether it is open to use. Its `full()` has the whole claim, and is empty
  for a stranger.
- `ClaimChanged` is sent after a change, outside our locks.
- Records have factory methods, so later fields break nobody. No Hytale class is in the API.

## 9. Guesses to check in game

| # | Guess | If it is wrong |
|---|---|---|
| 1 | Our code sees that a listener cancelled the event it sent (TechnicalCore has the same row) | Machines change blocks only in the owner's own claims |
| 2 | Cancelling `InteractionChainStartEvent` stops a bucket and a hoe, and the player's screen agrees | Known gap, written on the page |
| 3 | `DamageBlockEvent` without a player can be sent as a question and does no damage | Not sent. Row 3 of section 5 becomes "No" |
| 4 | Removing and placing without a player leaves large blocks and their neighbours correct | Only blocks of one cell |
| 5 | Refusing `UseBlockEvent.Pre` keeps chests and doors closed | Use the interaction event of row 2 |
| 6 | Placing a large block by hand at the edge of a claim: the event names only one spot, so we work out the others | Refuse large blocks at the edge |

All of it sits in one adapter, with one probe for each row.

## 10. Build order

1. Claims, limits, file, API. No Hytale code.
2. The listeners of section 3.
3. The block question with guards, offline rule, limits and `current()`. **TechnicalCore can start here.**
4. Land page, admin view, commands, three languages.
5. Frequencies. They need nothing from the steps before.
6. `docs/api.md`, wiki, parity rows, in-game checks.

Version **0.26.0 with API 2.10.0**, on its own branch on top of 0.25.0 **[call]**.

Afterwards, in the other mods: pipes ask the same question and `guardPipes` goes, and HelixCore's homes skip machine changes.

## 11. Tests

- Every cell of the table "Who may do what", by hand, page, command and API.
- A chunk edge at 31/32 and at -1/0. A large block across two claims.
- Limits: at the limit, over it after lowering, an own limit, a server claim.
- Player claims off: nothing is protected or lost, server claims still work, and machines of players who are away stand still.
- Privacy: a stranger, a trusted player, the owner and an admin, through every reading method of the API.
- Offline rule: three values, with own claim, trusted claim, server claim, stranger's claim and free land.
- Guards: refuses, throws, returns null, fails to link, asks us again, claims land while it is asked. No lock is held.
- Limit per tick: neither one owner nor one mod's nature can use up the world's share, and `Busy` is not a refusal.
- The block changes between question and answer. `finish` twice, and a tick later. A refused `finish` gives no drops.
- `current()` is empty for a player's hand, set for a machine, and empty again after a listener failed.
- Damaged, newer and hand-edited `claims.json`: the copy goes on protecting and claims cannot be changed. Without a readable
  copy, machines stand still until an admin decides.
- Frequencies: private and public, rename keeps the id, delete, same name with other capitals.

## 12. Decisions

The lead approved all eleven as recommended. Number 6 counts only when no copy can be read either.

| # | Question | Decision |
|---|---|---|
| 1 | Whole chunks of 32 x 32, bottom to top? | Yes. Simple to check and to understand |
| 2 | 16 chunks and 8 claims per player? | Yes, both settings |
| 3 | May strangers open chests and doors? | No, with "open to use" for each claim |
| 4 | Must admins switch on their right to build in others' claims? | Yes |
| 5 | Groups through an optional service instead of claims owned by groups? | Yes. Claims owned by a group can come later |
| 6 | Unreadable `claims.json`: machines, powers and weather stop, building by hand goes on? | Yes |
| 7 | Do machines leave blocks with content alone at first? | Yes |
| 8 | Weather never in claims unless an admin allows it? | Yes |
| 9 | Claims of players who stay away: only marked, never removed by themselves? | Yes |
| 10 | Refuse buckets near a foreign claim, also just outside it? | Yes, if the test shows that it works |
| 11 | 0.26.0 with API 2.10.0? | Yes |
