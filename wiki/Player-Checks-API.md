# Player checks: "may this player act?" (API 2.14.0)

A mod can say that a player is stopped, such as a ghost or a stranded player. ControlCore then takes away what it
controls: access to land through trust, typed commands, and its own travel and private messages. Get the section with
`ControlCoreApi.get().playerActs()`.

## Say who is stopped

```java
var acts = ControlCoreApi.get().playerActs();
Subscription handle = acts.guard("acme:moons", new PlayerGuard() {
    @Override
    public Boolean mayAct(PlayerId player, PlayerAct act) {
        return !ghosts.contains(player);          // answer from memory, never wait
    }

    @Override
    public Optional<String> reason(PlayerId player, PlayerAct act) {
        return Optional.of("You are a ghost.");   // one short line, only asked after a no
    }
}, Set.of("ghost return"));                       // commands a stopped player may still run

handle.close();                                   // removes the guard
```

- `PlayerAct` is `CLAIM_TRUST`, `COMMAND`, `TRAVEL` or `MESSAGE`. Each act is answered on its own, so a mod can stop
  only `CLAIM_TRUST` (a stranded player) and leave the rest open.
- Any one guard that says `false` stops the player. The way out of every stopping guard stays open, so one mod never
  closes another mod's exit.
- The guard runs on any thread, with no lock held. A slow guard stalls that thread.
- If your guard throws or answers `null`: for `CLAIM_TRUST` the player counts as stopped (land stays protected), for the
  other acts as not stopped (a broken mod must not lock everybody out). It is logged once for each failing method until it works again, never with a typed command,
  and Health names your mod.

## Commands

A stopped player runs only commands that are listed: the `wayOut` of the guards that stop them, plus the admin setting
`controlcore:stopped-player-commands` (default `help`). An entry allows the command and everything under it, so `ghost`
allows `ghost return`, while `ghost return` does not allow a bare `/ghost`. Aliases and capitals mean the same command.
A screen button is not a command, so an empty `wayOut` is fine when your own page has the button.

## Land

Ask `claims().mayUseWithoutTrust(player, world, x, z)` before you start something trust would allow: it answers what
`mayUse` would say if the player were already stopped. No ghost should start inside a friend's base.

## What it does not cover

| Act | Covered | Not covered |
|---|---|---|
| `CLAIM_TRUST` | Trust list, `ClaimFriends`, in-hand edits, block changes by a player, and `claims().mayBuild` / `mayUse` | The player's own claim, open-to-use, unclaimed land, machines (`mayBuildWithoutAdminMode` and machine block changes), frequencies |
| `COMMAND` | Commands the player types, their key binds and shortcuts | Commands started by another mod, its pages, `/sudo`, automation and the console. A key action set to run as the server is not stopped |
| `TRAVEL` | ControlCore warp go, spawn go, and teleport requests (the stopped player cannot start or accept one, and is not moved if stopped during the wait, as it is asked again at the move) | Admin Teleport/Bring/send by somebody else; Hytale's own teleports except when typed |
| `MESSAGE` | ControlCore private messages sent by the player, from a command or a screen | Public chat (the mod filters it itself), other mods' message screens |

The reason is for the stopped player only. If somebody else answers a teleport request that would move a stopped
player, the answerer is told only "You can't teleport there", in their own language, and the stopped player gets the
reason.

A mod that replaces the chat packet handler after ControlCore gets around the command check. Admins are never stopped
from commands, travel and messages, and an admin with admin mode on keeps access to land. The console is never stopped.

## For server owners

On the Settings page, under **Player checks**: **Commands a stopped player may run**, and **Mods whose player checks are
off** (a mod listed there is not asked and not named in Health). See [Files and settings](Files-And-Settings).

The full reference is the [API guide](https://github.com/OFA-Tech/ControlCore-HytaleMod/blob/main/docs/api.md).
