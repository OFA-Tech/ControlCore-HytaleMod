# Command aliases for admins and players: design (CC-156, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**.

## 1. What the game allows (Hytale 0.8.3 source)

- `AbstractCommand.addAliases` works only **before** the command is registered (it throws `IllegalStateException` after,
  line 641). `CommandSpec.aliases()` and `SpecCommand` already pass aliases through, but no ControlCore command uses them.
- `CommandManager` keeps one plain map `aliases` (alias to command name), filled with `aliases.put(alias, name)` at
  registration. Two commands that claim the same alias: **the last registered silently wins**, no error.
  `resolveCommand` looks at command names first, so a real command name always beats an alias.
- The registration returned by `registerCommand` has an unregister that removes the command and its aliases. ControlCore's
  `HytaleCommandRegistrar` throws that handle away today (line 23), so it cannot remove a command at runtime yet.
- One command registry is shared by all players. A command or alias is **the same for everybody**; the game has no
  per-player command names.

## 2. What I propose

**Server-wide aliases, made by admins.** An alias is a name a for one existing command, with the same arguments after it.

- Made at runtime as a **small forwarding command** of its own (a new `SpecCommand` with the alias name), registered
  and unregistered through the handle that `HytaleCommandRegistrar` must keep. Not through `addAliases`, which cannot
  be used after start.
- It runs the target command **as the same player, with the player's own permissions**. The alias never gives a right.
  If the player may not run the target, the answer is the target's own refusal (Hytale checks again, see section 4).
- Rules at creation, each with one clear reason: the name is letters, digits and dashes; it is not a name or alias that
  already resolves (ours, the game's, another mod's) or the game would pick by registration order, which is exactly the
  load-order problem CC-801 removes; the target is a **real command**, never another alias (so no loops, depth 1); the
  target exists now.
- An alias whose target goes away (a mod removed) is kept in the list, marked "target not found", and not registered. It
  comes back with the mod.
- Stored in one ControlCore file (`aliases.json`): alias, target text, who made it, when. Not player data. Deleting an alias
  deletes its row; nothing about players is kept. Written the same safe way as the other files (temp file, then move).

**Players' own aliases: not in v1. [call]** The game has one command table for everyone, so a personal alias would show for
all. What a player can do today for the same need are key binds and shortcuts (they already exist). My pick: say so in
the screen and in the wiki, and build personal aliases only if the owner still wants them after seeing admin aliases;
the way would be to catch the player's own chat line before the game does (`HytaleCommandGate` already sees command
packets), which I have **not** checked can rewrite one.

## 3. Surface (every feature, per the owner's rule)

- **Screen:** a table in the Server area ("Command aliases": alias, target, made by, state), Add and Remove for
  admins; read-only list for others who have the view right.
- **Commands:** `/cc-alias add <name> <command...>`, `/cc-alias remove <name>`, `/cc-alias list`. These are new, so they
  need the screen above (the parity table and test).
- **API (next minor after 2.18.0):** `aliases().list()`, `add(name, target)`, `remove(name)`, each with `actingFor`;
  a mod showing aliases to a player must use `actingFor`. Add and remove need the admin right; list shows the same as the
  screen. Mods cannot make an alias for another mod's command without the admin's right.
- **Settings:** `aliases-max` (how many, default 50), admin-only. Texts in three languages.
- **History:** each add and remove is recorded and can be undone (the undo of an add is a remove and the reverse), with
  "prepare before change": name checks pass before anything is registered.

## 4. Cost and risks

- Each alias is one registered command: small. A limit of 50 stops a mistake from flooding the table.
- Clients get the command list when they connect and when permissions change (`buildCommandTree`); whether a **new alias
  shows in a player's autocomplete without reconnecting** was not checked. Only a game run can show it. Until then the
  alias works when typed in full.
- **Free text: yes (read from the 0.8.3 source, not run).** A command can take the rest of the line two ways:
  1. a required `ArgTypes.GREEDY_STRING` argument: `AbstractCommand.processRequiredArguments` gives it the raw tail
     (`extractGreedyRawTail` cuts the command name and earlier arguments off `ParserContext.getRawInput()`, so quotes and
     spaces stay as typed); `registerRequiredArg` also sets `allowsExtraArguments`. It needs at least one word, so an
     alias typed with nothing after it is refused with "wrong number of parameters". `SpecCommand` already maps
     `ArgType.GREEDY_STRING` to it (line 139), and ControlCore uses it in about a dozen commands.
  2. `AbstractCommand.setAllowsExtraArguments(true)` with no required argument (the way `EventTitleCommand` does it, then
     `CommandContext.getInputString()`, which the source calls the "cleaned input"; whether it keeps quotes as typed was
     not checked). This takes zero or more words but needs a command class of its own, not `SpecCommand`.
  An optional `GREEDY_STRING` does **not** give the raw tail: `processOptionalArguments` reads `--name=value` pairs.
  **Pick:** the alias is its own small class on `AbstractCommand` with way 2 (zero words must work: `/home`), and the
  tail is passed on unchanged. Way 1 is the fallback if `getInputString` turns out to alter quotes.
- **The target's permission is checked again: yes (source, not run).** `CommandManager.handleCommand(CommandSender,
  String)` resolves the command and calls `AbstractCommand.acceptCall`, which in `acceptCall0` runs
  `hasPermission(sender)` on the chosen command or subcommand and fails with "no permission for command" when it is
  false; `hasPermission` asks the sender (`PlayerRef.hasPermission` -> `PermissionsModule.hasPermission(uuid, ...)`) and
  walks to the parent command. `SudoCommand.executeSync` does exactly this with `handleCommand(playerRef, line)`, and
  ControlCore's `HytaleCommandRunner.runAs` already does it for key binds. A command with no permission set is open to
  everybody, as when typed. So the alias must hand the **player's own `PlayerRef`** to `handleCommand`, never the console
  or the alias's sender wrapper; with the console sender it would run with the console's rights.
- **What the alias does not get for free.** `handleCommand` is not the chat path: the packet filter `HytaleCommandGate`
  (the player-acts "stop commands" check, `PlayerActChecks`) sees only the alias name the player typed. A mod that has
  stopped a player's commands and left an alias open would let the target through. **Pick:** the alias asks
  `PlayerActChecks.mayRun(player, target)` itself before it forwards, and refuses with the same notice. A test needs it.
- `handleCommand` returns a future that runs on the common pool; the alias returns it so Hytale reports a failure once,
  and does not `join()` on the command thread (`runAs` joins on its own virtual thread, which an alias need not).
- Still only a game run can show: that `getInputString` keeps the text as typed, that the new command appears in the
  player's autocomplete without reconnecting, and the refusal message a player sees. Rows to add to the in-game checks.

## 5. Owner choices

1. Admins only, server-wide, in v1. **[call]** my pick: yes.
2. Players' own aliases: not now; use key binds and shortcuts. **[call]**
3. No alias may reuse any name or alias that already resolves. **[call]** my pick: refuse (no "override").
4. Target must be a real command, not an alias (depth 1). **[call]** my pick: yes.
5. Limit 50, as a setting. **[call]**
6. Build after CC-801 (which removes the load-order case for ControlCore's own tables). The registrar change (keep the
   handle) is the first small step.
