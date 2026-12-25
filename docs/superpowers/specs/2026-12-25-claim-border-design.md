# Drawing a claim's border: design

Status: waiting for the lead. Nothing is built. Follows section 2 of the [land claims design](2026-12-24-land-claims-design.md).
Marks: **[source]** read in the 0.8.3 server source, **[test]** a guess to check in game, **[call]** my choice.

## Why

A claim is made of chunks, and the game does not show where a chunk ends. The Land page only gives corner numbers.

## What the player sees

A button **Show borders** on the Land page, and `/cc-claim-borders`. For 20 seconds **[call]** a low see-through wall,
3 blocks high around the player's feet, runs along the outside edge of each claim nearby. Their own claims in one colour,
claims they are trusted in in a second, other people's in a third. No names: **Whose land is this?** already answers that.
Chunks of one claim have no wall between them. A chat line says what was drawn, or that no claim is nearby.

It is a picture taken at the press. It does not follow the player up a hill, and a second press before it ends does
nothing.

## What Hytale can show to one player only

| Way | How | Verdict |
|---|---|---|
| **Debug shapes** | `DisplayDebug` packet: a box with a size, colour, opacity and lifetime, written to one player's connection **[source]**. Hytale's own `DebugUtils` only sends it to a whole world, so we build the packet | **Picked** |
| Particles | `ParticleUtil.spawnParticleEffect` takes a list of viewers **[source]**. A line needs a spawn every block or two, and we would depend on a particle from Hytale's assets | Fallback |
| Fake blocks | `ServerSetBlock` to one client. Their screen then differs from the world, and must be put right again after real changes, chunk reloads and disconnects | No |

**[test], decides the design:** an ordinary client, with no debug option on, draws the packet. All uses I found in the
server are debugging tools. Also to see: whether walls show through terrain, and whether the colours are readable.

`ClearDebugShapes` would remove every shape the player has, also other mods', so we never send it. The lifetime ends ours.

## Cost

One packet for each straight stretch of wall, sent once. Nothing runs on a timer and nothing is added to the world.

- Only claims within 2 chunks of the player are drawn **[call]**: at most 25 chunks, so at most 60 stretches, however many
  claims the server has.
- The lookup is by chunk in the claim index, so the number of claims on the server does not matter.
- With particles instead, 60 stretches of 32 blocks would be about 1,000 spawns; the radius would drop to 1 chunk.

## Whose claims a player may see

The API already gives a normal player only their own and trusted claims in lists, and the owner of the one chunk they stand
in. Drawing strangers' outlines within 2 chunks adds only where nearby land is taken. A player could learn the same by
walking there, and it saves them from building against a border they cannot see. No name, owner or size is shown.

## Parts

- Command and page button as above, and `claims().showBorders(player)` for mods. It draws what that player may see.
- One small adapter class for the packet, so a failed guess costs that class.
- The outline is worked out in the application layer from the claim index, and tested without Hytale: one chunk, two joined
  chunks, an L shape, a hole, two claims side by side, the edge of the 2 chunk radius, negative coordinates.
- Three in-game rows: it draws, another player sees nothing, readable by day and at night.

## Open choices

| Choice | Options | Recommendation |
|---|---|---|
| Other people's claims | Draw them without names / only own and trusted | **Draw them**, for the reason above |
| How it starts and ends | A press, 20 seconds / a switch that stays on and redraws | **A press.** No timer, no state to clean up |
| Admins | Same as players / names over foreign claims | **Same.** The admin list and `/cc-claim-here` already name owners |
| If an ordinary client draws no debug shapes | Particles / drop the feature | **Ask then**, after the one in-game test |

I would build the in-game test first: a throwaway command that sends one box.
