# Moderation: reports, staff inbox, warnings, staff notes, chat filter, anti-spam (design only, no code)

Rows CC-150 and CC-151 (reports and inbox), CC-152 (warnings with steps), CC-153 (staff notes), CC-154 (chat filter),
CC-155 (anti-spam). All approved in the plan; the choices below are the owner's. My pick is marked **[call]**.
Written 2026-12-26 against `feature/0.29.0-guide`. Nothing here is built or tried in the game.

## 1. What exists today (read from the code)

- Mute, kick, ban, whitelist and freeze exist as `PlayersApi`/`BansService` calls with History entries. `/cc-warn` is
  only the on-screen warning bar, not a warning on a player.
- `HytaleChatGate` listens to Hytale's `PlayerChatEvent` twice: `listen` (priority EARLY, may cancel a line) and
  `observe` (LAST, sees what went to everyone). `MessagesApi.send` already refuses muted senders, ignored senders,
  texts over 256 characters and more than 5 messages in 10 seconds. That limit is the only anti-spam today.
- `RecentChat` keeps the last 20 public lines per player and 50 overall **in memory only** (gone at restart). The
  Players tab shows them to staff.
- `playerData().removeAll("controlcore", player)` does nothing by design, so ControlCore has no "forget this player"
  path for its own stores. I found none in the wiki or the API doc (grep only; I did not read every service).

## 2. What is stored about a player, who sees it, for how long

One new save file of ControlCore, `moderation.json` (own version number, loaded like `Claims`), held in memory and
written on change. Nothing about chat text is written to the server log (the existing `Failures.withoutText` rule).

| Item | Holds | Who sees it | Kept |
|---|---|---|---|
| Report (CC-150) | id, time, reporter, reported, a reason from a fixed list (spam, abuse, cheating, griefing, other), optional free text up to 200 characters, status, closed by, closed time, up to 5 public chat lines of the reported player copied at report time | staff with the **Reports** right and admins. The reporter sees only their own reports and whether each is open or closed. The reported player is never told that a report exists or who made it | open until closed; closed ones deleted after 90 days |
| Warning (CC-152) | id, time, player, staff, reason up to 200 characters, the step that ran | staff. The player sees their own warnings (reason, date, step) with "a moderator" instead of the staff name | kept 180 days, counts toward steps for 30 days |
| Staff note (CC-153) | id, time, player, staff, text up to 500 characters | staff with the **Notes** right and admins only, never the player | until deleted, or 365 days after the player's last join, whichever comes first |
| Filter list and spam settings (CC-154, 155) | server settings, no player data | admins | settings |
| Spam memory (CC-155) | last few line times per online player, in memory | nobody (internal) | cleared when the player leaves |

**Private messages are never copied** into a report, a warning or a note, and never appear in the chat lines of a
report. A report that needs them is a case for the owner outside the mod.

**Erasing (my pick [call]: one admin action "Forget player" on the player's page and `/cc-forget <player>`):** it
deletes every report that names the player as reporter or reported, their warnings and notes, and writes one History
line "Moderation data of <name> erased" with no content. An automatic part: a player who has not joined for 365 days
loses notes, warnings and closed reports the next time the file is saved. Reasons: a report names two people and holds
free text, so it is personal data, and a delete path must exist before anything is stored.

## 3. The six features

### CC-150 / CC-151 Reports and the staff inbox

- Players: a **Report** button on a player's row in the People tab (shared hub page) and `/cc-report <player>
  [reason...]`. A player cannot report themselves, an admin, or the same player twice while the first report is open.
- Limits (anti-abuse): 3 new reports per reporter per hour, 200 open reports in all (a new one is refused with a clear
  sentence; staff are told the inbox is full).
- Inbox: a new hub page **Reports** for staff, with the open ones first, the reason, the reported player's name, the
  copied chat lines, and the buttons **Open the player** (Players tab), **Warn**, **Close** and **Close as not
  needed**. `/cc-reports` shows the same as chat lines for staff.
- Staff are told when a new report comes in: the existing admin toast and the "Waiting for you" card on Home, not
  the chat. Staff who are offline see the card when they join.
- **[call]** Copy up to 5 public lines of the reported player into the report, because `RecentChat` is lost at a
  restart and a report without evidence cannot be judged. The other option (copy nothing) avoids storing chat text
  but leaves staff with a name and a reason only.

### CC-152 Warnings with steps

- A staff member warns from the player's page, from a report, or `/cc-strike <player> <reason...>`.
  **[call]** The command is not `/cc-warn`, which already exists as the warning bar.
- Steps are an admin setting, a list of "at N warnings in the last 30 days, do X": default `3 → mute 10 minutes`,
  `5 → kick`, `7 → ban 1 day`. X is only an action ControlCore already has (mute with a length, kick, ban with a
  length), so every step lands in History and can be undone from there.
- **[call]** The step runs by itself when the count is reached, and the answer to the staff member says what ran
  ("Warning 3 of this player: muted for 10 minutes"). The alternative is a confirm button; I would not add it, because
  a rule staff must remember to apply is not applied.
- A warning is not removed when the step is undone. Staff can delete one warning (History line, no content).

### CC-153 Staff notes

- A note box on the player's page; `/cc-note <player> <text...>` and `/cc-notes <player>`. Staff only, with a right of
  its own so that a moderator who may warn need not see old notes. The warning screen shows the count of notes only
  for those who have the right (CC-152 needs notes only for display, as the plan says).

### CC-154 Chat filter

- An admin setting: a list of blocked words and phrases, a switch per list entry type (whole word or any part), and
  a short message the sender sees.
- Matching: lower case, accents removed, repeated letters collapsed, common character swaps (0/o, 1/i, 3/e, @/a, $/s)
  turned back. **[call]** Whole words by default, because "any part" blocks innocent words (the Scunthorpe problem).
- It runs in `HytaleChatGate.listen` (EARLY, async thread) and in `MessagesApi.send`, so `/cc-msg` is also filtered.
  A blocked line is cancelled, the sender is told "Message not sent: it holds a blocked word" without naming the word,
  and the staff are told nothing. **[call]** No automatic warning in the first version; admins can turn on "a blocked
  line counts as a warning" later, as a setting, once the owner has seen false positives.
- Staff with the **Chat filter exempt** right and the server console are not filtered. The text of a blocked line is
  never logged. Only a count ("12 lines blocked today") is kept, in memory, for Health.

### CC-155 Anti-spam

- Per online player, a ring of the last line times and the last text. Defaults, all settings: more than 5 lines in 10
  seconds, or the same text 3 times in 30 seconds. A line over the limit is cancelled and the sender sees "Slow down:
  wait 4 seconds" (a sentence like the one `/cc-msg` already gives when its rate is passed; I did not check whether it can be reused as it is).
- **[call]** Three refusals within one minute mute the player for 1 minute through the normal mute (History entry,
  undone by `/cc-unmute`). A longer mute is a warning step, not spam.
- Same exemption as the filter. It shares the chat gate with CC-154: one pass per line, spam first (cheap), filter
  second.

## 4. Cost per chat line

- Spam check: a lookup and a comparison, constant time, a few microseconds.
- Filter: one pass over the line to normalise it, then a lookup of each word in a hash set, or a precompiled
  automaton for phrases; linear in line length (the limit is 256 characters). 200 blocked entries cost about the
  same as 20. No file or network access on a chat line; the list is read when the setting changes.
- Both run on Hytale's async chat thread, so they cannot stall the world ticks. A failing check says nothing (the
  existing `allowed` rule: a check that throws lets the line through and logs without text).
- Memory: a ring of 8 times per online player, removed on leave; the list in memory; the moderation file holds text,
  so a server with a 200-report cap and 180 days of warnings stays under one megabyte.

## 5. Who may do what

New rights next to the existing ones (admins always have all): **Reports** (see inbox, close), **Warn**, **Notes**
(see and write), **Chat filter exempt**. A player with none of them has only the Report button and their own
warnings. Each right is shown in the Permissions tab and checked again at the press, as for every staff action.
Hidden mods and privacy rules follow the existing `actingFor` rules.

## 6. API (additions only, the next minor after 2.18.0: 2.19.0 if built)

- `moderation()` with `report(reporter, reported, reason, text)`, `reports(...)` (staff), `warn`, `warnings(player)`,
  `note`, `notes(player)`, `forget(player)`. Every call that reads other players' data needs `actingFor(player)` and the
  right; without it, only the calling mod's own context is refused with `Moderation.Forbidden`.
- Events: `ReportFiled(id, reported)`, `PlayerWarned(player, count, step)`. They carry ids, never reasons, notes or
  chat text.
- A mod can add **a blocked-word list of its own** only through the admin setting, not through the API (a mod must not
  silence a server's chat on its own).
- Parity: every command above gets a screen button (`docs/parity.md`) and an in-game row.

## 7. Choices for the owner (with my pick)

1. Copy 5 chat lines into a report: **yes**.
2. Warning steps run by themselves: **yes**, with defaults 3 → mute 10 min, 5 → kick, 7 → ban 1 day.
3. Warnings count for 30 days, are kept 180: **yes**.
4. Notes kept until 365 days after the last join: **yes**.
5. Erase action "Forget player": **yes, built first** (before anything is stored).
6. The player sees their own warnings, without the staff name: **yes**.
7. Reported player never told: **yes**.
8. `/cc-strike` as the warning command: **yes**.
9. Filter whole words by default, no automatic warning in v1: **yes**.
10. Three spam refusals in a minute mute for 1 minute: **yes**.
11. Private messages filtered (`/cc-msg`) but never stored in any report: **yes**.
12. Build order: erase + file + notes (CC-153), then warnings (CC-152), then reports and inbox (CC-150, CC-151), then
    spam (CC-155) and filter (CC-154) together.

## 8. Not checked

- Settled in `docs/hytale-facts.md` section 6 (read in the 0.8.3 source): `PlayerChatEvent` is never fired for a `/` line, and
  I found no private-message command of Hytale's own, so only `/cc-msg` needs the filter. Hytale has no text mute, keeps
  one ban record with a reason and an optional end date and no count, and `/kick` has no reason: warning steps keep their
  own count.
- The legal side (a report names two people and holds free text). I only set the delete path and the retention;
  whether a notice to players is needed is the owner's decision.
