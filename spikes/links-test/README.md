# Links test (test 2b)

Two throwaway mods for the [mod links design](../../docs/superpowers/specs/2026-12-23-mod-links-and-materials-design.md).
**Status: compiled, never run. It waits for the one big test after all four mods are built** (`docs/in-game-checks.md`). They are not part of the ControlCore build or jar. Delete this folder when the results
are in the design.

The question: can two mods that list only ControlCore, never each other, call each other's classes in either loading
order? The same start checks three things 0.23.0 still needs from a real server.

## Who is needed

Nobody has to join and nobody has to type. The commands run by Hytale's `--boot-command`, and the server stops itself
20 seconds after startup. No login is needed either: a server without tokens still starts.

## Steps

1. Ask the lead. Only one Hytale server can run on this PC. `run.ps1` refuses to start while UDP 5520 is in use.
2. `.\gradlew.bat clean build -Pstrict`
3. `pwsh spikes/links-test/build.ps1`
4. `pwsh spikes/links-test/run.ps1`

The three starts use `spikes/links-test/run/<name>`, which the script empties first. No other world is touched. The
script kills only the server it started, and only if that one has not stopped after 3 minutes.

## Expected

This is what the 0.8.3 source suggests, not a result.

| Start | Lines that must appear |
|---|---|
| 1-a-first | `LINKTEST A setup: B ready=false, ...`, then `LINKTEST B setup: A ready=true, ...` |
| 2-b-first | `LINKTEST B setup: A ready=false, ...`, then `LINKTEST A setup: B ready=true, ...` |
| 1 and 2 | `LINKTEST A started: B ready=true, answer=A got 'hello from B'`, and the same from B about A |
| 3-only-a | `LINKTEST A setup: no link, java.lang.NoClassDefFoundError: dev/linktest/b/BApi`, the same at `started`, and the server still starts |

`ready=false` in setup is right: the other mod's classes can be found, but its setup has not run. It is why links wait
until the server has started. `ready=true` after that proves both mods share one copy of the class.

| Also checked | Lines that must appear |
|---|---|
| ServerStarted arrives once | `LINKTEST A ServerStarted number 1` and, 20 seconds later, `LINKTEST A ServerStarted count=1` |
| Clash in the log | In 1 and 2, one `Clash in ...` line naming `linktest:same` and both mods, LinkTestA winning. In 3, none |
| `/cc-clashes` | In 1 and 2 the same clash, although B writes the id as `LinkTest:Same`. In 3, "No two mods add the same thing." |
| Damaged save | `LINKTEST A damaged save state=DAMAGED`, and `/cc-saves` lists `damaged.json` and where the damaged one was kept |

## If it fails

- No call works in either order: links between mods that do not list each other are not possible. The design's fallback
  applies: the order HelixCore, TechnicalCore, MultiversalTale, where the later mod lists the earlier one.
- It works in one order only: the same fallback.

## Not covered

Player saves, the Health tab on screen, and combat. Those need a player.
