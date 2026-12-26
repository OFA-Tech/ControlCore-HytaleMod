# Switch off only the part that keeps failing: design (CC-804, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**. Nothing built.

## 1. What exists today (read in code)

| Part | What happens when it keeps throwing | Where |
|---|---|---|
| A mod's link (its listeners, its offered services, its `run()`) | Each part counts its own failures. The fifth failure in a row switches the whole link off: state `FAILED`, reason "failed 5 times in a row: <error>", logged once in full. A good run resets the count. | `RunningLink.Part.failed`, `LinksService.newRun` |
| A scheduled task (own timer) | The failure is caught and logged (first time in full, then one line a minute, `RepeatedFailure`). **The task is not switched off**; it runs again next time. The old plan text "built for timers" is only true for the log throttling. | `HytaleScheduler.safe` |
| An event listener on the shared bus | Caught per listener, logged with its event name. Nothing counts, nothing is switched off. | `DomainEventBus` (catch near line 51) |
| An automation rule | Caught per rule, logged. Never paused. | `AutomationService` (catch near line 477) |
| The land gate (claims) | An exception **refuses** the action and logs it. This is on purpose: switching it off would open every claim. | `HytaleLandGate.ask` |
| A mod's undo handler, a rule on a setting | Caught; the undo says "could not undo", a throwing setting rule lets the change through and logs. | `ChangeHistory.ask`, `SettingsRegistry.requireFromMod` |

ControlCore does not own placed machines or creatures: they live in the game's entity system. A block change asked by a
mod (`BlockActor.Kind.MACHINE`) is refused or allowed by the claim rules, but the machine itself is the other mod's.

## 2. What else can be isolated safely (picks)

Safe means: switching it off cannot open a lock, lose a save or leave half a change.

1. **Automation rules.** A rule that fails 5 runs in a row is paused (its existing `on` flag is not touched; a separate
   "paused because of errors" state, shown beside it). **[call]** Safe: a paused rule only does less.
2. **A mod's bus listener.** Count per subscription; after 5 in a row, close that subscription and say which mod it was.
   Needs the owner mod of a subscription, which the bus does not know today (`subscribe` has no mod id): **not buildable
   without a signature change**, so leave it; the log line already names the event.
3. **Own timers.** Do not switch off. A timer that throws is usually one bad run, and ControlCore's own timers (backups,
   restarts) must not stop quietly. Keep the throttled log; add "N failures since start" to the Health screen. **[call]**
4. **Never isolate:** the land gate, the chat and command gates, the save writers. They fail closed or keep the old file
   (`JsonFile` keeps the old file when a write fails). A switched-off safety part is worse than a noisy one.
5. **Placed machines and creatures.** Out of reach for ControlCore: it can not stop another mod's system in Hytale's
   entity store (no such call found in the 0.8.3 source I read; **unverified** for a mod to disable a registered system).
   What ControlCore can do is refuse the *block changes* that machine asks for (`BlockChangeService`) once the mod says it is
   failing; this needs an API call the other mod makes, so it is a later, separate row.

## 3. What an admin sees and can do

On the Links screen (already there) and a new "Problems" list on Health, one row per switched-off part: what, which
mod, when, how many times, the error text. Buttons: **Show error** (the full text in a window an admin can select;
**unverified** whether Hytale's UI has a copy button, so the text is also written to the log), **Retry** (turns it on
and resets the count; if it fails five times again it is switched off again), and for a rule **Remove**.
"Teleport to it" only exists for things that have a place (a machine, a creature): not for links, rules or timers, so it
is not offered in v1. An admin gets one line in chat when a part is switched off, once per part.
The same list through the API (`links()` already has status; a read-only list for the rest, with `actingFor`).

## 4. Stopping the server on purpose (pick: not in v1)

- Many errors in a minute usually means one broken mod, and a stop loses every player's last minutes and can loop on restart.
- **Pick:** ControlCore never stops the server by itself. It switches off the failing part, tells admins, and writes a
  report line. An admin or a script can stop the server from that.
- Stopping is better only when continuing would destroy data **and** nothing can fail closed. I found no such case
  today (saves keep the old file). If one appears (for example the data folder is full and nothing can be saved), the
  answer is a loud admin message first. **[call]** a setting "stop on repeated failures", default off, later.

## 5. Tests and in-game rows

A rule that throws five times is paused and the sixth event does not run it; one good run in between keeps it on; Retry
turns it on; a paused rule is not run after a restart until retried (saved with the rule); the land gate still refuses
when its question throws; nothing is switched off for a failure of a different part. In-game: a rule with a bad action,
fire it five times, see the row.

## 6. Owner choices

1. Pause rules after 5 in a row (shown separately from the on/off flag). **[call]** yes.
2. Timers stay on; only counted on Health. **[call]**
3. No auto stop of the server in v1. **[call]**
4. Machine/creature isolation waits for an API the other mod calls.
