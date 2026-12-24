# Slowdown protection, teleport requests, private messages

Status: **waiting for the lead's approval. No code.** `[call]` marks a choice made here. `[source]` means read in the
Hytale 0.8.3 code, not seen in game.

## 1. What exists already

| Need | Hytale 0.8.3 | ControlCore | Gap |
|---|---|---|---|
| Lower view distance | `/maxviewradius`, applied live **[source]** | sets `MaxViewRadius` live from the server config | nothing automatic, nothing restores it |
| Fewer spawns | per world on/off (`IsSpawningNPC`). I found no amount setting **[source]** | - | nothing automatic |
| Notice lag | tick times | TPS per world (Health), automation trigger "TPS below" | no restore |
| Teleport | admin `/tp`, `/back`, warps, `/home`, `/spawn` **[source]** | admin teleport and bring, combat check, claims | **no requests** |
| Private messages | I found none **[source]** | mutes, chat gate | **none, and no ignore** |

Everything below reuses the TPS figure, the server config port, `inCombat`, claims, mutes, player data and History.

## 2. Approaches

- **Slowdown as automation rules.** Rules can already fire on low TPS, but restoring exact values after a crash needs its
  own record, and two rules would fight each other. **Rejected.**
- **Slowdown as one small service.** **Chosen.**
- **Messages by overhearing chat** (`@name text`). Chat also reaches other mods and chat listeners. **Rejected.**
- **Messages by commands and a page.** **Chosen.**

## 3. Slowdown protection

Off by default `[call]`.

**Measure.** The worst TPS of the worlds that are ticking, not paused and have players. Every 10 seconds.

**Lower.** Under the limit for 60 seconds: view distance goes down by 2, never under the minimum. Then another 60 seconds
before the next step. If "also stop creature spawning" is on, spawning stops with the first step.

**Restore.** Above the limit plus 3 TPS `[call]` for 5 minutes: one step back up; spawning comes back with the last step.

| Setting | Default |
|---|---|
| Slowdown protection | off |
| Act below TPS | 20 |
| Lowest view distance | 6 chunks |
| Also stop creature spawning | **off**: Hytale's switch also stops spawn markers, so camps and bosses would not appear **[source]** |

**Exact old values, also after a crash.** Before the first change, `slowdown.json` gets the old value and the value about
to be set, for the view distance and for each world's spawning. The file is deleted after the last value is back. At
start and at a normal stop, what is recorded is restored. If the file cannot be written, nothing is changed. If it cannot
be read, nothing is changed and admins see it on Health.

The lowered value is set **live only**, not saved to `config.json`. Another save of the server config can still write it
there; the record puts it right at the next start.

**An admin changes the same value meanwhile.** The admin wins:

- A change through ControlCore (panel, command, API) drops that value from the record at once.
- Before each step and restore, the current value is compared with what we set. Different means somebody else set it:
  drop it and leave it alone.
- Hytale's own command setting exactly our lowered value cannot be told apart. We then restore the old one `[call]`.
- After an admin change, protection leaves that value alone until the server has been healthy again.

**Screen.** A part of Health: state, TPS, what is lowered and from what, "Restore now" (second press), "Pause for an hour".
The server config row for view distance says "lowered by slowdown protection, normally 12".
**Commands.** `/cc-slowdown`, `/cc-slowdown-restore`, `/cc-slowdown-pause <minutes>`. Admins only; settings as usual.
**API.** `slowdown()`: `status()`, `restoreNow()`, `pause(duration)`, `actingFor(player)`. Event `SlowdownChanged`.
Each step is in History and tells the admins. No rollback for these entries `[call]`: "Restore now" does that job.

## 4. Teleport requests

"May I come to you" and "will you come to me". Online players only.

- One open request per sender `[call]`; it expires after 60 seconds. 30 seconds between requests to the same player.
- Accepting starts a **3 second wait** `[call]`. Then the traveller goes to where the other player is **then**.
- **The request or the wait is cancelled** when either player leaves, changes world or enters combat, or when the traveller
  moves more than one block during the wait `[call]`. Both are told why, in one line.
- Making or accepting one is refused while either is in combat or the traveller is frozen.
- **Other worlds:** off by default. When on, never into or out of temporary worlds (dungeon copies) `[call]`.

**At the target**, checked when accepting and again when moving:

- In somebody's claim, the traveller may arrive only if the claim is **the other player's own**, or the traveller may use or
  build there, or it is open to use `[call]`. So a friend's friend cannot be brought into a claim the friend only visits.
- A guard for other mods (no-travel areas): `teleportRequests().guard(...)`, asked outside our locks. An error is a refusal.
- We check the place only for rights, not whether it is safe: the other player is standing there.

| Setting | Default |
|---|---|
| Teleport requests | on |
| Between worlds | off |
| Worlds without teleport requests | none |
| Wait before teleporting (0 to 30 seconds) | 3 |

**Screen.** A new hub page **People** `[call]`: online players, each with "Go to", "Bring here", "Message", "Ignore";
open requests with "Accept" and "Deny".
**Commands.** `/cc-tpa <player>`, `/cc-tpahere <player>`, `/cc-tpaccept`, `/cc-tpdeny`, `/cc-tpcancel`.
**API.** `teleportRequests()`: `ask`, `accept`, `deny`, `cancel`, `open(player)`, `guard`, `actingFor(player)`. With
`actingFor` a player acts only as themselves. Nothing is saved; a restart drops open requests.

## 5. Private messages

- `/cc-msg <player> <text>`, `/cc-reply <text>`, and the People page. Online players only, no mail for later `[call]`.
- Up to 256 letters, no line breaks or hidden characters (the claim name rule). At most 5 in 10 seconds `[call]`.
- **A muted player cannot send.** Mutes must not be got around.
- Reply goes to the last player who wrote to you, kept in memory until you leave.

**Ignore.** `/cc-ignore <player>`, `/cc-unignore <player>`, `/cc-ignored`, and the page. Up to 100.

- An ignored player's messages and teleport requests never arrive. **They are not told**: it looks sent, and a request
  simply expires `[call]`.
- Their public chat is hidden from you too (Hytale lets us take a player out of a message's targets **[source]**) `[call]`.
- You cannot ignore an admin `[call]`. Ignoring someone also stops you writing to them until you take them off.

**What admins see: nothing of the content.** No panel, no command, no History, no recent chat, and no event carries the
text to mods. The API can send and manage an ignore list, but there is nothing to read back.

**What is stored:** the ignore list in the player's data. Message text is not stored by ControlCore.

**But Hytale itself writes every command a player types to the server log** (`X executed command: cc-msg Bob ...`)
**[source]**. So whoever can read the server's files can read messages sent by command. Messages written on the People page
do not pass there. See decision 1.

| Setting | Default |
|---|---|
| Private messages | on |
| Ignore hides public chat | on |

**API.** `messages()`: `send(from, to, text)`, `ignore`, `unignore`, `ignored(player)`, `actingFor(player)`. With
`actingFor`, only as that player. Without it a mod can send in a player's name and read ignore lists; the docs say never to
show those to others.

## 6. For all three

Rights are checked on every click. Texts in English, Portuguese and Spanish. Guessed Hytale behaviour (spawning switch,
live view distance, teleport, chat targets) stays behind one adapter each and gets a line in `docs/in-game-checks.md`.
Version **0.27.0 with API 2.11.0** on its own branch above 0.26.0 `[call]`.

**Build order:** slowdown, then ignore and messages, then teleport requests (it needs ignore). Tests first, against fakes.

**Tests must cover:** restore after a crash; an admin change meanwhile; an unwritable record; expiry, leaving, world
change and combat; claim rules at the target; ignore blocking messages, requests and chat; muted senders; a normal player
acting only for themselves.

## 7. Decisions needed

1. **Messages in the server log.** My advice: keep the command, and say it plainly in the docs and the wiki ("the server
   owner can read commands in the log"). The other choices are page only, or filtering Hytale's logger, which I advise against.
2. Spawning off by default, because the switch also stops camps and bosses. Agree?
3. Ignore silent to the ignored player, and admins cannot be ignored. Agree?
4. Page name "People", version 0.27.0.
