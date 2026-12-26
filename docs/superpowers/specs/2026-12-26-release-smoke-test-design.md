# Pre-release smoke test with a real Hytale server (CC-200, design only, no code)

CC-200: an automated in-game smoke test runs before every release. Today CI (`.github/workflows/build.yml`,
`release.yml`) and `linux-check.sh` only run `./gradlew build -Pstrict`; nothing starts a server. A spike exists,
`spikes/links-test/run.ps1`, which starts a server three times but was never run and is not in the build, the jar or
the release steps. This design says what a smoke test can and cannot prove, and how it starts a server without
touching a running one. **No server is started and none is built for this design.** My pick is marked **[call]**;
choices are the owner's. Written 2026-12-26 against `feature/0.29.0-guide`.

## 1. What I read in the Hytale 0.8.3 source (facts the design stands on)

| Fact | Where |
|---|---|
| `--boot-command a,b` runs the listed commands as the **console** after the server has booted, in order, and waits for them (`handleCommands(...).join()`); then the "Hytale Server Booted!" banner is logged. | `server/core/Options.java:226`, `HytaleServer.java:599-618` |
| `stop` (alias `shutdown`) is a command: `/stop` ends the server with exit code 0. `stop --crash` ends with 1. So `--boot-command "cc-diagnostics,stop"` boots, checks and quits **without a timer**. | `command/commands/server/StopCommand.java:29-40`, `ShutdownReason.java:23-28` |
| Exit codes: 0 normal, 1 crash, 2 auth failed, 3 world generation, 5 missing required plugin, 6 validation error, 7 missing assets, 9 **mod error** (a plugin failed to load or set up), 10 verify error, 11 invalid install dir. A mod that fails to load shuts the server down with code 9 **unless** `--ignore-broken-mods` is given (and a core plugin always does). The smoke test must **not** pass `--ignore-broken-mods`, so a broken ControlCore is a failed start, not a start that hides it. | `ShutdownReason.java:18-74`, `plugin/PluginManager.java:299-312` |
| `--bind <port>` (`-b`) changes the port; `--assets <dir or zip>`; `--mods <dir>` adds a mods folder; `--universe <dir>` loads a universe from a path; `--disable-sentry`; `--auth-mode offline` accepts development connections only, with no authentication; `--singleplayer`; `--validate-assets`, `--shutdown-after-validate`. The server works in the **current directory** (config.json, mods, logs, universe). | `Options.java:69, 93-103, 141, 152, 189, 210, 244` |
| Without server tokens the server still boots and only logs "No server tokens configured. Use /auth login to authenticate." | `HytaleServer.java:626-629` |
| Hytale's own banner line, "Hytale Server Booted! [Multiplayer] took ...", is logged after `BootEvent` and the boot commands. | `HytaleServer.java:603-618` |

Not read: how a ControlCore failure that does **not** throw (a setting that fails to load, a damaged file) is logged,
and which log lines count as "clean". See section 5.

## 2. What it can prove, and what it cannot

**Can prove (a start without a player):**
1. The jar is valid, the manifest and plugin id are right, the server accepts the mod (no exit 9, no exit 5).
2. `setup()` and `start()` of every ControlCore module run without an exception on the real Hytale classes. This is
   the single biggest thing the unit tests cannot show: they use fakes of Hytale, so a renamed Hytale class, a changed
   method or a missing asset type only fails here.
3. The commands exist and run as the console: `cc-diagnostics`, `cc-clashes`, `cc-saves`, `cc-snapshots`,
   `cc-settings-check` (all five exist as commands), so registration, permission nodes and the translation files load.
4. No `SEVERE` line from ControlCore during boot and during those commands; no stack trace.
5. A second start over the **same** folder (not emptied) comes up clean: the files written by the first start load
   again. This is a cheap test of save/load round trips on the real disk.
6. A start with a **file from the previous release** copied in (`spikes` style: a stored `0.22.2` data folder kept
   as a fixture) loads and upgrades. (This uses a fixture folder, which has to be kept up to date by hand.)
7. The mod's own assets (language files, UI files) are found: a missing `.ui` file or a bad selector usually shows only
   when a page opens (see "cannot prove").

**Cannot prove (needs a player or a human):**
- Anything a player sees or presses: the panel, its layout, the "?" box, the toasts, the HUD, key detection,
  Ctrl+F, the inventory window. Hytale loads a `.ui` file only when a page is opened for a player, and a bad selector
  there fails on the client.
- Anything that needs a player entity: land claims, teleports, death rules, chat, private messages, combat, the
  inventory window, the player's settings. A script cannot join: with `--auth-mode offline` a client could connect,
  but that needs a game client; there is no headless player in the server. **[call]** Not part of this design; the
  rows in `docs/in-game-checks.md` stay the proof for those.
- Timing, performance, and a run longer than the start (leaks, the scheduler over hours).
- Another mod's interplay (it can run with two mods, but only the two it is given).
- That the Hytale version of the owner's players is the one tested: it tests the one server jar it is given.

So the smoke test stands for **"the release is not obviously broken on a real server"**, and it replaces nothing in
the in-game rows. It is also the only automatic guard for a Hytale update that breaks the plugin.

## 3. How it starts without clashing with a running server

Only one Hytale server can use a port at a time, and a developer's running server must never be touched.

1. **A port of its own.** The test picks a free UDP port (ask the OS for one and release it) and starts with
   `--bind 127.0.0.1:<port>`: never 5520 by default, never a wildcard address. If it cannot find a free port in five
   tries, it **skips with a clear message** (not fail, not kill anything). The spike's check, "refuse if UDP 5520 is in
   use", is replaced by this.
2. **A folder of its own.** Under `build/smoke/<run-id>/`: the working directory, with its own `mods/` (the jar just
   built, and nothing else), its own `config.json`, `universe/`, `logs/`. Deleted at the start of the next run, kept
   after a failure for reading. It never uses the default Hytale user folder, so it cannot touch a real world or a
   real config. **[call]** Check that `--universe` and the working directory really isolate the saves before the first
   run (not read: where Hytale writes a user-level config, and whether any file goes outside the working
   directory). The first run must be watched with a file-system diff of the user folder.
3. **Its own process only.** It starts the server as a child process and keeps the process handle. It stops it by the
   boot command `stop`, waits up to 3 minutes, and only if that expires it kills **that handle**, never by name and
   never by port. (The spike already does this.)
4. **No login.** It uses no account and no token: a server without tokens boots (section 1) and the test needs no
   player. It must **never** read or write the owner's saved login or tokens, and nothing in the test or the logs
   contains one. `--auth-mode offline` is not needed and not used: nobody connects.
5. **No game assets in the repository.** The server jar and the assets zip are not stored in the repo (the licence of
   Hytale files, and size). The test finds them where the build already finds them (the Gradle cache, as
   `run.ps1` does: `com.hypixel.hytale/Server/0.8.3`, `hytale-assets/release-0.8.3-Assets.zip`). On a machine
   without them it **skips with a message**, so `./gradlew build` on CI (which has no game) stays green.
6. A lock: a file `build/smoke/.lock` created with "create new"; if it exists and its process is alive, the second
   run waits or skips. This stops two runs of the test (an IDE and the release script) from using the same port.

## 4. How it is run and where it lives **[call]**

- **A separate Gradle task `smokeTest`, not part of `build` or `check`.** A start takes tens of seconds to minutes and
  needs files that CI does not have, so putting it in `build` would make every build slower and make CI skip it
  anyway. It is run by hand on the owner's machine, and by the release checklist (the `controlcore-release` skill,
  a line "run `./gradlew smokeTest` and read its report"), before the tag. It is **not** run by the agent without the
  owner's say-so, because it starts a real server.
- Implementation: a small JUnit test class in a separate source set, `src/smokeTest/java`, using only the JDK
  (`ProcessBuilder`). Not PowerShell: the repo already builds on Linux (`linux-check.sh`), and a Java test runs on both.
  The result is a JUnit report like any test, in `build/reports/smokeTest`.
- Flow: build the jar, start the server with `--assets <zip> --bind 127.0.0.1:<port> --disable-sentry
  --boot-command "cc-diagnostics,cc-clashes,cc-saves,cc-snapshots,cc-settings-check,stop"`, and wait for exit. **No `--ignore-broken-mods`.**
  Then read the server's standard output and `logs/*.log` and assert.
- Runs: (1) fresh folder; (2) the same folder again (section 2, item 5); (3) a folder from the last release as a
  fixture (item 6); (4) **ControlCore alone**, then **ControlCore plus the other mods of the family built from their
  own temp clones** (never in their folders; the rule already used for compat checks), if the owner wants it.

## 5. What "starts clean" means (the assertions)

1. Exit code **0**. Anything else fails with the code and its name from section 1.
2. The line "Hytale Server Booted!" is in the output.
3. The line `[ControlCore] Control panel is available (built-in Hytale UI): /open-admin-config` is in the output (it is
   already in `wiki/Installing.md` as the line an admin should see). **[call]** A fixed marker line of our own,
   "ControlCore started: setup ok", would be more stable than a text that is for people; the build adds it only if
   the owner agrees, since it is a visible log line.
4. **No `SEVERE` and no `Exception` or `at net.ofatech.controlcore` stack line from ControlCore** in the output or the
   logs. A list of **allowed** lines (for example the Hytale "No server tokens configured" warning) is kept in the
   test with a reason for each, and anything not on it fails. Warnings from ControlCore itself are listed in the
   report but do not fail the run, unless the owner prefers that (then the list of allowed ones is longer).
5. Each boot command printed an answer (no "unknown command" or "no permission" for the console).
6. In run 2 and run 3: no "damaged", "could not read" or "locked" line from the saves, and no file renamed to a
   `.damaged` or `.bak` copy.
7. The test prints one summary: ControlCore version, API version, Hytale version (from the server banner),
   duration, the commands run, and the allowed lines it saw.

Not decided here: the exact wording of ControlCore's own warnings that must count as failures.

## 6. Risks and what I did not check

- **Startup time and memory:** the spike's README does not record a time. The Hytale server needs the assets zip
  loaded and builds compact prefab buffers on the first start (`--disable-cpb-build` exists); the first run may take
  minutes. Use `--disable-cpb-build` if it works with the minimal assets; not tried.
- **Whether a server boots to the end with no world:** the spike assumed it does (it expected the lines in its
  README); this was never run. If the server needs a world to be generated, the first run is slower and a failed
  `world_gen` would exit with 3. This is the first thing to find out in the first run.
- **`--boot-command` and permissions:** the console has every permission, so the test cannot show a permission error.
- **Files outside the working folder:** not checked (section 3, item 2).
- **The licence of the server jar and assets on a CI machine:** the test never ships or downloads them; if the owner
  wants it on CI, that is a separate decision about how the files get there (a private runner).
- **Two ControlCore folders on the machine:** the test must use the jar of the branch it is run from, built by the same
  command (`./gradlew jar`); the checkout under `ControlCore-HytaleMod-0.23` holds the jar the owner tests in game
  and must not be overwritten by the test. The test only writes under `build/smoke/` of its own checkout.

## 7. Choices for the owner (with my pick)

1. A separate task `smokeTest`, run by hand and by the release checklist, not in `build`: **yes**.
2. Written in Java in `src/smokeTest`, not PowerShell: **yes**.
3. Free UDP port on `127.0.0.1`, own folder `build/smoke/<id>`, own process handle only, skip (not fail) when the
   server jar or assets are missing or no port is free: **yes**.
4. Never `--ignore-broken-mods`, never a login, never a token: **yes**.
5. `--boot-command ...,stop` to end the run, no timer, with a 3-minute kill of its own handle as the only fallback:
   **yes**.
6. Fail on `SEVERE` or a ControlCore stack line, not on a ControlCore warning: **yes** (the owner may tighten it).
7. Add a fixed log marker line of ControlCore's own, "ControlCore started: setup ok": **yes**, as part of the build.
8. Keep a fixture folder from the previous release for the upgrade run: **yes**, once the first run works.
9. A first, watched run on the owner's machine with a file-system diff, before the task is trusted: **yes**.
10. It never replaces the rows in `docs/in-game-checks.md`: stated in the release checklist.
