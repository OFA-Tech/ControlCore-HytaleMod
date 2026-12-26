# Automation triggers for a death, a chat line and a command: design

Status: design only, written 2026-12-26 for CC-112, CC-113 and CC-114. No code. Waiting for the owner. Marks: **[call]** my
choice, **[test]** to check in game. Hytale facts are from the decompiled 0.8.3 server source, and the ControlCore facts are from
`feature/0.29.0-guide`.

## Why

Automation can answer joins, leaves, world changes, combat, timers and settings. It cannot answer the three things admins ask
for most: "when someone dies, tell the others / run this", "when someone says the word X, answer", "when someone runs
`/home`, count it". The three belong in one design because they share one hard part: they are set off by what a player does,
the player controls the text, and the answers (a command, a message) can set the same trigger off again.

## What exists

- `Trigger` has 16 entries. Each has a value mode (none, optional, required), a default cooldown and a "needs a player" flag.
  `AutomationService.fire(trigger, player, world, variables, subject)` runs the enabled rules of a trigger. `matches` decides
  by the rule's trigger value.
- Loop guard today: a thread-local `RUNNING` flag. While a rule runs on a thread, `fire` on that thread returns at once. It
  stops a rule that sets off another through the same thread (the test `settingActionsAreRecordedAndDoNotLoop`). It does **not**
  see an event that comes back on another thread, such as a death that the game announces later on the world thread.
- Placeholders: `{player}`, `{world}`, `{rule}`, `{tps}`, the server values and the trigger's own variables. `fill` replaces
  them one after another, so a value that holds the text `{world}` is replaced again.
- Limits: 100 rules, one cooldown for each rule and player, rules and the log never quote an action's text (`Failures.withoutText`).
- Who may manage rules: admins (`mayManage`), and for announcements the announcement managers (`mayOpen`).
- Mods reach automation through `api.actions()` (an action a rule can call) and the `MOD_TRIGGER` entry (a rule that waits for
  a mod's own id). There is no API to read or write rules from a mod.

## The Hytale hooks, as they are in 0.8.3

| Need | Hook | Facts | Already used by ControlCore |
|---|---|---|---|
| A player dies | `DeathSystems.OnDeathSystem` (a `RefChangeSystem` on `DeathComponent`), `onComponentAdded` | World thread. `DeathComponent` has `getDeathCause()`, `getDeathMessage()`, `getDeathInfo()` (the `Damage`, not saved). The killer is in `Damage.getSource()`. | `HytaleDeathGate.DeathRuleSystem` (death rules, CC-034) |
| A player writes in chat | `PlayerChatEvent` (async, cancellable). `GamePacketHandler` sends a line that starts with `/` to the command manager and a line with `.` is refused. Any other line becomes the event. | The event holds the sender, the target list, the text. Another mod may shorten the targets or cancel it. A line starting with `/` is never a chat event. | `HytaleChatGate`: `listen` (EARLY, may cancel) and `observe` (LAST, after other mods) |
| A command is run | **None.** `CommandManager.handleCommand` dispatches no event. | Called by the chat packet, the console, `/sudo`, plugin pages and other mods. Only the chat packet carries a player's typing. | `HytaleCommandGate`, a `PlayerPacketFilter` on `ChatMessage` that can stop a command. `HytaleCommandPaths` turns the typed text into the real command path (aliases and subcommands resolved) |

Two things follow:

1. **A command trigger can only see commands the player typed in the chat box**, plus the key binds and shortcuts that go through
   ControlCore's own `mayRun` check (`KeyDispatcher`, `ShortcutService`). Commands another mod, the console, `/sudo` or an
   automation action starts are invisible. This is the same edge the `COMMAND` row of the player-action guard documents, and the
   same text can be reused. **[test]** that a command typed with a leading `/` and one run by a key bind both arrive.
2. **An action can never make a chat line or a typed command**, because those two only come from a client packet. Chat and
   command rules cannot loop through their own actions. Only the death trigger can: an action may kill someone.

## The three triggers

| | Trigger id | Needs a player | Trigger value | Variables | Default cooldown (each rule and player) |
|---|---|---|---|---|---|
| CC-112 | `player-dies` | yes, the one who died | none (a condition `in-world` already exists) | `{player}`, `{world}`, `{cause}` (the cause id), `{killer}` (the name, when a **player** did it, else empty) | 30 s |
| CC-113 | `player-chats` | yes, the sender | optional: up to 10 words, separated by a space or a comma. The rule runs when the line holds one of them as a whole word, ignoring case. Empty means every line | `{player}`, `{world}`, `{message}`, `{word}` (the word that matched) | 5 s |
| CC-114 | `command-run` | yes, the runner | required: one command path as `HytaleCommandPaths` gives it, for example `home` or `home set`. It matches that path and the paths under it | `{player}`, `{world}`, `{command}` (the path, **never the arguments**) | 5 s |

All three are `playerBased`, so `message-player`, `title-player`, `toast-player` and `command-player` work. The existing
conditions (`has-permission`, `lacks-permission`, `in-world`, `online-between`, `time-between`) work unchanged.

**[call] Death needs a killer name only for players.** An animal or a mob has no stable name in the game's data; `{cause}` covers it
("fall", "drowning", a damage cause id). Showing the mob's type is a later step if the owner wants it.

**[call] Chat matches whole words, never a pattern.** No regular expressions: they cost more and a bad one can hang the chat.
"Contains" without word edges matches inside other words ("ass" in "class"), so words only.

**[call] Command rules take one command path, not a list.** Two rules cover two commands; the screen stays one text field.

## Loops: an action setting off its own trigger

The danger is real for **death** only (see "Two things follow" above). Picks:

1. **A cooldown that cannot be turned to zero.** `player-dies`, `player-chats` and `command-run` refuse a cooldown under 1 second when
   a rule is saved (`Automation.CooldownTooLow`). The defaults are in the table. A rule that kills its own player is stopped
   after the first run for that player, and two rules that kill each other's players ping-pong at most once each per cooldown,
   because each rule has its own memory for each player. **[call]**
2. **A breaker for the whole rule.** If one rule runs more than 60 times in 60 seconds, ControlCore turns it off, writes a
   History entry ("turned off by the loop breaker"), and tells the online admins once. It protects against a mod action that
   makes many players die and against a chat rule on a busy server. It is the one new moving part here. **[call]**
   Pick: build it, because the cooldown alone does not help when each run is for another player.
3. **Keep the `RUNNING` flag as it is.** It still handles the same-thread cases cheaply.
4. **Not chosen: marking the death as caused by automation.** `asAutomation` works on one thread; the death arrives on the world
   thread later, and the link would need an id carried through the game's own `Damage`. It is fragile and the cooldown plus the breaker
   reach the same safety with no link. If the owner still wants it, it needs a spike on the `Damage` meta store first.

## Private messages and command arguments that hold secrets

- **Chat: only a line that went to everyone.** The chat observer already knows: `HytaleChatGate.toEveryone` compares the target
  list with the online players after other mods ran at LAST priority. A line that another mod narrowed to a team or a private
  channel, a line that was cancelled (muted, filtered), and a line sent by a hidden player do **not** fire `player-chats`. **[call]**
  This is the same rule `RecentChat` uses for the admin chat view.
- **Commands: the arguments never leave the gate.** `{command}` is the path only. There is no `{args}` and none is planned: private
  messages (`/cc-msg`, `/cc-reply`), log-in commands of other mods and any command with a password carry their secret in the
  arguments. A rule cannot leak what it never receives. **[call]**
- **Commands that are private by nature cannot be a trigger value.** ControlCore's own message commands are refused when a
  rule is saved (`Automation.PrivateCommand`), because "Ana used `/cc-msg`" already tells an admin who talks to whom. A mod that
  has such a command can declare it: `api.actions().keepPrivate("mymod", "whisper")` (see the API). **[call]** Pick: yes,
  with ControlCore's own list built in.
- **Logs and History never quote the text.** A failed rule logs its name and the kind of action, as today. The chat text and the
  typed command are not written to the log, the History or an error, the same rule the player-action guard states in `docs/api.md`.
- **`{message}` and `{word}` may only go into messages, titles and toasts.** A rule that puts them into `command-server`,
  `command-player`, `set-setting` or `mod-action` is refused when saved (`Automation.UnsafePlaceholder`). A player who types
  `x\n` plus a command into a rule that runs `say {message}` would otherwise write commands. **[call]** Pick: refuse; there is no
  safe way to quote free text in a command line.
- **One-pass fill.** `fill` replaces one placeholder after another. A chat line that holds `{player}` would be replaced on a later
  pass. The build changes it to one pass over the text (a fault in the existing code, small). The message is cut to 200 characters
  first, which is the longest text a toast or warning accepts today.

## Cost for each chat line

`PlayerChatEvent` runs for every line on every player. The design keeps the cost of a line with no rule at one boolean read, and
keeps the chat itself from waiting:

- The rules of the three triggers are kept as one immutable list, rebuilt when a rule is saved, removed or turned on or off. No
  read of the store for each line. With no enabled `player-chats` rule the observer returns first.
- A line is cut to 256 characters, lower-cased once and split once into a set of words. Each rule then does set lookups,
  at most 10. No pattern, no disk, no call into another mod.
- The cooldown is read **before** the rule is queued. A player who spams does not fill the queue.
- The actions do not run on the chat thread. The line goes onto a bounded queue (100) that the automation worker empties, the way
  timed rules already run on their own thread. When it is full the oldest entry is dropped and one warning a minute says so,
  without any text.
- Limit: 20 rules for each of `player-chats` and `command-run` (of the 100). Save refuses more (`Automation.TooManyForTrigger`).
  **[call]**
- No new Hytale listener: `observe` is already registered for the recent-chat view. Death and command each add one, a new
  `DeathGate.observe` and one more `PlayerPacketFilter` registered **after** the gate so a stopped command never fires a rule.
  The command filter runs on the network thread and only copies the player and the path to the queue.
  **[test]** the time of a chat line with 20 rules and a full queue.

## Who may create them

- **Admins only**, like every rule. `mayManage` already says that and `mayOpen` lets announcement managers see the tab, not
  edit rules (`save` and `remove` check `mayManage`). The three new triggers add no wider right. **[call]**
- Why not wider: a chat rule that runs `command-server` is a way to run server commands from a chat line, and a command rule can
  watch what a player does. Those are admin powers.
- **Actions run as the server** (`Actor.console`, source `AUTOMATION`), not as the player, as for every rule. `command-player`
  runs the command as the player that fired it, which is the same player the rule watches; the existing rule about the player's
  own permissions applies.
- The save checks above (`PrivateCommand`, `UnsafePlaceholder`, `CooldownTooLow`, `TooManyForTrigger`) hold for the panel, the
  commands and the API alike.

## The API

Everything the panel does, a mod may do, with `actingFor`:

- **No change to `Trigger` ids a mod sees:** a mod's rule file already stores the trigger by id; `player-dies`, `player-chats` and
  `command-run` are added to the wiki list and to `api.md`.
- **`api.actions().keepPrivate(modId, command)`** marks a command path as one that never fires `command-run`. Removed when the mod
  stops. Returns void; a bad id throws as the other `actions()` calls do. It would be API 2.18.0 (the latest now is 2.17.0). **[call]**
- **No rule editing API now.** `docs/api.md` has no rules section for automation, and adding one is a feature of its own (CC-111
  is built for the panel only). The mod-facing way to react to the same events is unchanged: `api.sessions()` and the existing
  events. A mod that needs to watch death gets it from its own system, not from ControlCore. **[call]** Pick: leave it out and
  say so in the wiki. If the owner wants it: `api.automation().rules()` with `actingFor`, as its own design.
- The new triggers do not publish new API events: a rule is a reaction for admins, not a feed for mods.

## Screen, commands and languages

- **Screen:** the Automation tab already lists triggers in a drop-down and shows the value field by mode. Each new trigger adds
  its entry, a one-line help text under the value field (what the value means, "words, whole words only", "the command, without
  its arguments") and the new variables in the placeholder list.
- **Commands:** the rule commands already take any trigger id. Nothing new, but `cc-rule-test` must accept a fake death, a
  fake chat line and a fake command so an admin can try a rule without dying. **[call]**
- **Languages:** every new text (trigger names, helps, the four refusals, the loop-breaker warning and its History line) in English,
  Portuguese and Spanish, as the other automation texts are.
- **Parity table:** nothing new to add; the three triggers live on the existing screen.

## Tests to write with the build

For each trigger: fires once for the right player; not for another; value matching (words, path with subcommands); cooldown;
conditions; `message-player` reaches only that player. Then: death inside a rule's own action does not loop (cooldown); breaker
turns a rule off at 61 runs and writes History; chat narrowed by another mod, cancelled and hidden-sender lines do not fire; a
private command is refused at save and a mod's `keepPrivate` command never fires; the unsafe placeholders are refused; no log or
History line holds the text (a test that greps the captured log for the typed text); the queue drops the oldest when full;
`fill` in one pass. Every test is broken once on purpose, as the other automation tests are.

## Order

1. One-pass `fill` and the placeholder refusal (they exist today as small faults).
2. `command-run` (smallest: one filter, no loop) with `keepPrivate`.
3. `player-chats` with the queue.
4. `player-dies` with the breaker.

## For the owner

1. **Death loops:** cooldown at least 1 s plus a breaker that turns a rule off at 60 runs in 60 s. Pick: both.
2. **Chat fires only for lines that went to everyone.** Pick: yes.
3. **Command arguments never reach a rule.** Pick: yes, no `{args}` ever.
4. **ControlCore's message commands cannot be watched, and a mod may protect its own.** Pick: yes.
5. **Chat text may not go into commands or settings.** Pick: refuse at save.
6. **Who may create them:** admins only. Pick: yes.
7. **Limits:** 20 rules for chat and 20 for command, queue of 100. Pick: yes.
8. **A rule API for mods:** not now. Pick: leave it out.
9. **The mob's name as `{killer}`:** not now. Pick: players only.
