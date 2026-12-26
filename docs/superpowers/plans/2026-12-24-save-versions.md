# Save Versions, Publish and Clash Tables Implementation Plan

> **Status (checked against the code, 2026-12-26): built.** `SaveFormat`, `SavesService`, the `SaveFiles` port,
> `ClashesService` and the `SavesApi` and `ClashesApi` exist, with `SavesRuntimeTest` and `ClashesRuntimeTest`.
> ControlCore's own value and permission files carry a save version too (CC-253). The boxes below were not ticked one
> by one, so an unticked box is not work left to do.

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Give all four mods one safe way to save and upgrade data, a public `publish`, and one rule for addon clashes.

**Architecture:** `SaveFormat` and the wrapper are pure code. `SavesService` decides what may be read and written. A
`SaveFiles` port does the file work, on the same class `JsonFile` uses. Player saves sit on the existing `PlayerData`.

**Tech Stack:** Java 25, Gson 2.14.0 (from Hytale), JUnit 5, AssertJ, Gradle.

**Spec:** `docs/superpowers/specs/2026-12-23-mod-links-design.md`, build order steps 2 to 4.

**Execution:** native, in one session, in the worktree `../ControlCore-HytaleMod-0.23` on `feature/0.23.0-saves-and-links`.

## Global Constraints

- ControlCore 0.23.0, API 2.7.0, additions only. No new components on public records that exist today.
- A protected save is never written over, by any path.
- ControlCore's own files keep their present shape on disk.
- Everything on screen has a command and an API call, listed in `docs/parity.md`.
- Every text exists in en-US, pt-BR (real accents) and es-ES, with no duplicate keys.
- Tests first. `./gradlew clean build -Pstrict` passes before a step is reported. Local commits only.
- Links (build order step 5) wait for test 2b. If it has not run by then, hub Stage A starts on its own branch.

## Review Focus

- The mod writes before it reads: a newer save is still not written over (Task 2, Task 3).
- The copy cannot be made: the original stays as it was and nothing is written (Task 2).
- Two threads read one player's old save while it is upgraded: no write is lost (Task 3).
- An old `groups.json` that is cut off halfway: kept under another name, not taken for plain text (Task 1, Task 2).
- `/cc-save-copy-delete` with a path that is not a listed copy: refused, nothing is deleted (Task 4).

`J` is `src/main/java/net/ofatech/controlcore`, `T` is `src/test/java/net/ofatech/controlcore`.

---

### Task 1: Format and wrapper

**Files:** Create `J/api/SaveFormat.java`, `J/api/Save.java`, the port `J/domain/ports/config/SaveText.java` and
`J/infrastructure/persistence/GsonSaveText.java` (`ArchitectureTest` allows Gson only in infrastructure). Test
`T/api/SaveFormatTest.java`, `T/infrastructure/persistence/GsonSaveTextTest.java`.

**Interfaces:** `SaveFormat.version(int)`, `upgrade(int, UnaryOperator<String>)`, `current()`, `step(int)`, `check()`.
`SaveText.wrap(int version, String json)`, `SaveText.read(String text)` returning `Found(int version, String body, boolean json)`
or empty when damaged, `SaveText.isJson(String)`.

- [ ] Tests: version 0 and lower refused; a step at or above the current version refused; the same step twice refused;
  version 3 without step 1 or 2 refused by `check`, without step 0 accepted; wrap then read gives the same text back,
  with nulls, large numbers and Unicode unchanged; an object with a third field, or with a text as `saveVersion`, is
  version 0; plain text is version 0 and not JSON; cut-off text that contains `"saveVersion"` is damaged.
- [ ] See them fail, implement, see them pass, commit.

### Task 2: Files

**Files:** Create `J/domain/ports/config/SaveFiles.java`, `J/infrastructure/persistence/SafeFile.java`,
`J/infrastructure/persistence/DiskSaveFiles.java`, `J/api/SavesApi.java`, `J/api/ProtectedSave.java`,
`J/api/SaveCopy.java`, `J/application/saves/SavesService.java`, `J/application/saves/StoredSave.java` (the rules, for files
and player values) and `J/application/saves/SaveSlot.java` (where a save is kept). Modify `JsonFile.java`
(uses `SafeFile`), `HytalePlatform.java`, `FakePlatform.java`. Test `T/application/saves/FileSaveTest.java`, on real files
in a temporary folder.

**Interfaces:** `SaveFiles` has `read(Path)`, `write(Path, String)`, `copy(Path, int version)`, `moveAside(Path)`,
`copies(Path)`, `delete(Path)` and `unwritable()`.

- [ ] Tests, one per row of the design's table, for JSON and for plain text; several steps in a row; a step that throws
  `RuntimeException` or `LinkageError`; a step that returns text that is not JSON; writing before reading; a write that is
  not JSON is refused; a failed copy; a locked file; the same path opened twice gives the same save.
- [ ] See them fail, implement, see them pass. The existing `JsonFile` tests pass unchanged. Commit.

### Task 3: Player saves

**Files:** Modify `SavesService.java`, `PlayerDataService.java`
(`removeAll`), `PlayerData.java` (`writable()`), `JsonPlayerDataStore.java`. Test `T/application/saves/PlayerSaveTest.java`,
`T/application/persistence/PlayerDataServiceTest.java`.

- [ ] Tests: the cases of Task 2 for a player value; copies are not in `keys()`; `removeAll` erases copies and damaged
  values; a failed upgrade does not run again on every read, but does when the stored value changed; `players.json`
  cannot be opened gives `UNREADABLE` and refuses writes; two threads reading and writing lose nothing.
- [ ] See them fail, implement, see them pass, commit.

### Task 4: Lists, Health, commands

**Files:** Create `J/application/saves/SavesCommand.java`, `J/application/saves/SaveCopyDeleteCommand.java`,
`J/application/runtime/SavesApiService.java`. Modify `ControlCoreApi.java`, `ControlCoreApiService.java`, `ServerApis.java`,
`DiagnosticsService.java`, `DiagnosticsView.java`, `HealthTab.java`, `HealthRow.ui`, the three language files,
`docs/parity.md`, `docs/api.md`, wiki pages, `CHANGELOG.md`. Test `T/application/runtime/SavesRuntimeTest.java`.

- [ ] Tests: each protected state is listed with mod, save and reason; ControlCore's own unreadable file is listed; 300
  players on one save give one line; deleting a copy removes it for all its players; an unknown id, and a path that is no
  copy, is refused; a player who is not an admin sees empty lists and cannot delete, in the API and the command; the
  command needs `confirm`; deleting is in History; the Health section and the report show both lists.
- [ ] See them fail, implement, see them pass. Strict build. Commit. Report step 2 to the lead.

### Task 5: Publish and LinkageError

**Files:** Modify `ControlCoreEvents.java`, `DomainEventBus.java`. Test `T/application/event/DomainEventBusTest.java`.

- [ ] Tests: a mod's event reaches subscribers through the public API; every event class of ControlCore is refused with
  `IllegalArgumentException`, while ControlCore itself can still send them; a listener that throws `LinkageError` is
  logged and the next one still runs; `OutOfMemoryError` is passed on.
- [ ] See them fail, implement, see them pass. Strict build. Commit. Report step 3.

### Task 6: Clash tables

**Files:** Create `J/api/ClashesApi.java`, `J/api/AddonTable.java`, `J/api/Clash.java`, `J/application/clashes/`. Modify the
API classes, `DiagnosticsService.java`, languages, documents. Test `T/application/clashes/AddonTableTest.java`,
`T/application/runtime/ClashesRuntimeTest.java`.

- [ ] Tests: every registration order gives the same winner; priority beats mod id; mod ids compare without case; the
  winner removed brings the next one back; the same mod twice is no clash, and closing its first registration does not
  remove the second; clashes during start are logged once after start, later ones at once; the Health page and the API
  list both names.
- [ ] See them fail, implement, see them pass. Strict build on Windows and under WSL. Commit. Report step 4.
