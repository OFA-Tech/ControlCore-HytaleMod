# Slowdown protection, teleport requests, private messages

Status: **approved by the lead on 2026-12-24, with changes A to I, which are in the text below.** `[call]` marks a choice made here. `[source]` means read in the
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

**Lower.** Each world is compared with its own target (`World.getTps()`, 30 unless somebody changed it **[source]**).

Under 65 percent of the target for 60 seconds: view distance goes down by 2, never under the minimum. Then another 60 seconds
before the next step. If "also stop creature spawning" is on, spawning stops with the first step.

**Restore.** Above 75 percent for 5 minutes: one step back up; spawning comes back with the last step. If lag comes back
within 5 minutes after a step up, the next step up waits 30 minutes.

| Setting | Default |
|---|---|
| Slowdown protection | off |
| Act below, percent of the world's target TPS | 65 |
| Restore above, percent | 75 |
| Lowest view distance | 6 chunks |
| Also stop creature spawning | **off**. Its text says that camps and bosses stop too (Hytale's switch also stops spawn markers **[source]**) |

**Exact old values, also after a crash.** Before the first change, `slowdown.json` gets the old value and the value about
to be set, for the view distance and for each world's spawning. The record is emptied after the last value is back. At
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

- Refused if the chunk is not loaded or the check cannot tell. The client's own flags are only used to refuse, never to
  allow.
- Refused, in one line, if the other player is dead or not standing on solid ground: not `onGround`, or flying, falling,
  gliding, swimming, climbing, riding or in a fluid. Death is the server's own knowledge; the movement states are **what
  the player's own client reports** **[source]**. So the server also checks that the block under their feet is solid and
  that they are not in a fluid `[call]`.
- A server claim (spawn, market) never blocks arriving.
- A refusal says only "You can't teleport there", never whose land it is.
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

Teleports by request are **not** put into History: that would show where players live. `docs/api.md` says that a mod with
its own travel rules must register a guard.

**Screen.** A new hub page **People** `[call]`: online players, each with "Go to", "Bring here", "Message", "Ignore";
open requests with "Accept" and "Deny".
**Commands.** `/cc-tpa <player>`, `/cc-tpahere <player>`, `/cc-tpaccept`, `/cc-tpdeny`, `/cc-tpcancel`. With several open
requests, accept and deny work without a name only if there is exactly one; otherwise they list the names, to be given as
`--player=<name>` (Hytale's optional arguments work only that way).
**API.** `teleportRequests()`: `ask`, `accept`, `deny`, `cancel`, `open(player)`, `guard`, `actingFor(player)`, and an event for a request made, accepted and ended, with ids only. With
`actingFor` a player acts only as themselves. Nothing is saved; a restart drops open requests.

## 5. Private messages

- `/cc-msg <player> <text>`, `/cc-reply <text>`, and the People page. Online players only, no mail for later `[call]`.
- Up to 256 letters, no line breaks or hidden characters (the claim name rule). At most 5 in 10 seconds `[call]`.
- **A muted player cannot send.** Mutes must not be got around.
- The descriptions of `/cc-msg` and `/cc-reply`, and one line after the first message sent by command in a session, say:
  "The server's log keeps commands, so whoever runs the server can read this. Messages from the People page are not
  logged." Our own code logs nothing of a message either; a test says so.
- Text with spaces works from the command. Hytale reads the whole line before it hands over the text **[source]**, so it
  refuses an unmatched quote or bracket, a stray backslash and a word starting with `--`. The page takes any of these.
  A `'` counts as a quote only at the start of a word, so "don't" and "I'm" pass and "'tis" does not; test this
  against the real tokenizer class. Hytale refuses before our code runs, so our own line cannot replace its error: say
  it in the docs and in-game checks.
- Reply goes to the last player who wrote to you, kept in memory until you leave.

**Ignore.** `/cc-ignore <player>`, `/cc-unignore <player>`, `/cc-ignored`, and the page. Up to 100.

- An ignored player's messages and teleport requests never arrive. **They are not told**: it looks sent, and they get the
  same answers, at the same times, as with a player who does not react. On the ignoring player's side the request is
  nowhere: not on the page, not in `open(player)`, not in an event.
- Their public chat is hidden from you too (Hytale lets us take a player out of a message's targets **[source]**) `[call]`.
- Anybody can be ignored. The page says for everyone: "Messages and chat from admins always arrive." An admin's teleport
  requests can be ignored. Ignoring someone also stops you writing to them until you take them off.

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

**API.** `messages()`, with no events at all. `send(from, to, text)` obeys mute, ignore, length and rate with or without
`actingFor`. It has `send(from, to, text)`, `ignore`, `unignore`, `ignored(player)`, `actingFor(player)`. With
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

## 7. Decisions

1. Messages in the server log: keep the command, do not filter Hytale's logger, say it where players write.
2. Spawning stays off by default.
3. Ignore is silent; anybody can be ignored, but admins' messages and chat always arrive.
4. Page "People"; 0.27.0 with API 2.11.0 on its own branch.
