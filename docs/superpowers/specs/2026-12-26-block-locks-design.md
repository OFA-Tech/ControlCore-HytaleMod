# Locks on blocks and chests: design (CC-413, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**. Nothing built, nothing run in game.

## 1. What Hytale 0.8.3 lets us refuse (read in the source)

| What | Class and method | Can it be refused? |
|---|---|---|
| Use a block (door, bench, most interactive blocks) | `UseBlockInteraction` makes `UseBlockEvent.Pre` (a `ICancellableEcsEvent`); cancelled means the interaction fails | **Yes.** ControlCore already does it: `HytaleLandGate.UseSystem` / `mayUse`. |
| **Open a chest** | `OpenContainerInteraction.interactWithBlock` (registered as `"OpenContainer"` in `InteractionModule`) opens a `ContainerBlockWindow` on the block's `ItemContainerBlock`. **It makes no `UseBlockEvent.Pre` itself**; it only has a `TODO: Add check if they are allowed to view the content`. The chest's asset chain reaches it only after `UseBlockInteraction`. | **Yes, by the use event, which runs before the chest's own action (see below).** A second layer, only if needed: cancel `InteractionChainStartEvent` (cancellable, fires before the first tick, has the root interaction and the context) when the chain leads to `OpenContainerInteraction`; or refuse in `ContainerBlockWindow.onOpen0`, which is a game class we cannot override. |
| Break a block | `BreakBlockEvent` (cancellable), also made for blocks broken by physics with no player (`BlockHarvestUtils` near line 902, instigator `null`) | Yes, already used by `BreakSystem`. |
| Explosion damage to blocks | `BlockHarvestUtils` has an `isExplosion` flag and makes the same `BreakBlockEvent` | Yes by `BreakBlockEvent`, but the event has no "who": a lock check must treat "no player" as the explosion case. **Unverified** which explosion paths go through it. |
| Another mod moving a block | `BreakBlockEvent.setTargetBlock` lets a listener redirect the break | A lock keyed by position can be sidestepped by that; check the final target after other listeners (the land gate already runs `LAST`). |

**The chest, from the lead's reading of the 0.8.3 source and `Assets.zip` (not run).** A chest's Use is
`Open_Container`. Bare-hand Use (`Server/Item/Unarmed/Interactions/Empty.json`) runs `UseBlock`. `UseBlockInteraction`
fires `UseBlockEvent.Pre` and stops if it is cancelled, **before** the chest's own action; `HytaleLandGate.UseSystem`
cancels it, so claims should keep chests closed, and so can a lock, by the same event. `OpenContainerInteraction` itself
makes no event (I read it), which is why the first version of this doc doubted it. Row 47 stays as the game check.
**A way round the use event, but not the chain start:** `BlockInteractionUtils.runRootInteractionOnBlock` (called only from
`ConfirmationPage` and `OpenChapterRewardsInteraction.ChapterRewardsPrompt.answer` in 0.8.3) makes no `UseBlockEvent.Pre`.
It does `initChain`, `applyRules` and `queueExecuteChain`, and `InteractionManager` line 411 to 414 runs the queue through
`executeChain0`, which fires `InteractionChainStartEvent` (line 1834). So `HytaleLandGate.StartSystem` does see it. For a
lock the chain start is then the only check on that path, so a lock must also look at the chain when its root can reach
`OpenContainerInteraction`. Locks use `UseBlockEvent.Pre` first, with `InteractionChainStartEvent` as the second layer.

## 2. How a lock works (picks)

- A lock is a record: world, block position (the base block of a multi-block piece, as the land gate resolves it),
  owner, list of allowed players, the time it was made. Kept in a ControlCore file; removed when the block is broken.
- **Who opens:** the owner; players the owner added to the lock; **trusted players of the claim the block stands in**
  when the owner chose "claim friends may open" (default on in a claim); nobody else. A key item is a later extra, not v1.
  **[call]** no key items in v1.
- **Fit with claims:** a claim says who may *use* land; a lock narrows one block inside it. A lock never opens something a
  claim closes (both must say yes). On unclaimed land a lock is the only protection. Claim `BUILD` trust does not
  imply the lock's list; `USE` trust opens a locked chest only if "claim friends" is on.
- **Making a lock:** a command and a button on the block's screen (owner only), limit per player (setting, default 20).
  Needs a way to point at a block: the same one `/cc-claim` style commands use, if any; otherwise the block in front.
  **Unverified** that a player can target a block by command; the screen path needs the interaction event.
- **Breaking a locked block:** only the owner (the lock goes with it), or an admin. Others are refused with the owner's name.
  Explosions and a no-player break: refused (the block stays), so a lock beats a creeper. **[call]** yes.
- **Hoppers, pipes, other mods moving items** in or out of a locked chest: not stopped in v1 (item moves are not events I
  found); documented as a limit.

## 3. Admin powers

An admin with admin mode on (as `ClaimService.lets`) opens and breaks any lock. Admins list, remove and transfer locks
by screen and command, all through History (who, what, when, undo). Locks of a banned or long-gone player: listed
by owner, removable in a batch. Admin mode is **not** assumed for admin machines (the owner's open question stays).

## 4. Other mods

An API section `locks()` with `actingFor`: read "who may open this block", add a mod's own rule (a mod that wants a quest
chest locked). Mods asked through the existing block-change question for machines (`BlockChangeService`): a machine
may not take from or put into a locked container unless the machine's owner may open it. Refused with the same reason
text as the claim refusals.

## 5. Risks

- Ways round `UseBlockEvent.Pre` (section 1): settled by the claims check of this round, not assumed here.
- `InteractionChainStartEvent` runs on every swing: the check must be cheap first (the land gate already asks the claims
  first and walks the chain only when needed: reuse that).
- A locked block that is moved by a mod's `setTargetBlock` or by a world edit leaves a lock with no block: a sweep on
  chunk load removes locks whose block is gone, and an admin screen lists them.
- Player data: a lock stores the owner and allowed players' ids: a privacy note on the wiki, and removal when the
  player is erased.

## 6. Tests and in-game rows

Owner opens, stranger refused, listed friend opens, claim friend opens only when the option is on, a lock never opens
a closed claim, explosion and no-player break refused, admin with mode on opens, a locked chest is protected from a machine,
the lock is removed with the block, locks survive a restart. In-game: **first** open a chest in someone else's claim
(row 47); then every row above.

## 7. Owner choices

1. Row 47 (a stranger cannot open a chest in a claim) is checked in game before anything is built. **[call]**
2. Owner, listed players, claim friends (default on); no key items in v1. **[call]**
3. Explosions and no-player breaks refused for a locked block. **[call]**
4. Item moves by hoppers and other mods are a documented limit in v1.
5. Build after claims' chest gap is settled and after CC-258.
