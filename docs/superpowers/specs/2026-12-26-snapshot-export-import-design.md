# Export and import of snapshots and profiles (CC-250, design only, no code)

Today a snapshot is one JSON file in the plugin's `snapshots` folder (`JsonSnapshotStore`), a profile is a snapshot
with a flag, and the only way to move one to another server is to copy the file by hand. This design adds a checked,
previewed way. My pick is marked **[call]**; the choices are the owner's. Written 2026-12-26 against
`feature/0.29.0-guide`. Nothing here is built or tried in the game.

## 1. What a snapshot file holds today (read from `Snapshot`, `JsonSnapshotStore.FileForm`, `SnapshotService`)

`format` (a number, 1), `createdAt`, `createdBy` (the **name of the admin who saved it**), `parts`, `mods` (limit to
some mods), `config` (Hytale `config.json` keys), `settings` (server settings that differ from their default),
`serverKeys`, `customBinds`, `gameActions`, `permissions` (rules by target), `modsEnabled`, `players` (per-player
values whose key starts with the settings or keymap prefix), `announcements` (texts and settings), `profile`,
`partial`.

What is **never** in a file today: the server password and the config `Version` (both read-only in
`HytaleConfigAccess.NEVER`, and `SnapshotService` only takes keys that are not read-only, line 643).

Not checked, and it decides some picks below: (a) what the keys in `permissions` look like (group names, player ids or
both); (b) whether any `config` key holds a local folder path (the `Backup.*` keys are in the restart-only list; I did
not read their values); (c) was the `PLAYERS` part: **settled 2026-12-26.** The Javadoc of `SnapshotsApi.Part.PLAYERS` said "whitelist,
groups, mutes and freezes", but `SnapshotService` (`playerKey`) only takes `playerData` keys with the setting or key-bind
prefix, and a test (`thePlayersPartHoldsPreferencesAndOwnKeysAndNeverTheWhitelistMutesOrFreezes`) shows it. The Javadoc was
wrong and is corrected; the part holds each player's own preferences and own keys, and never the whitelist, groups,
mutes or freezes.

## 2. Two faults found while reading (both fixed on 2026-12-26)

Fixed in the commit "a snapshot file from a newer format or with an unknown part is named, refused everywhere and left untouched": a file with a higher `format`, or with a part this version does not know, is now not loaded, named in the list and in the log, refused by every path and never changed (`RefusedSnapshot`, `SnapshotStore.refused`). The text below is what was found.

1. `JsonSnapshotStore` never reads the `format` field (the field is declared and written, never compared). A file
   written by a newer ControlCore with `format: 2` loads as if it were format 1, and Gson drops every field it does not
   know without a word. Today only format 1 exists, so nobody sees it. It must be fixed **before** the first format
   change, and the import below depends on it.
2. `Part.of(text)` skips an unknown part name silently (`ifPresent`), so a newer file with a part this version does not
   know loses that part without a message.

## 3. What must never be exported

| Item | Why | Pick **[call]** |
|---|---|---|
| `createdBy` | a player's name, personal data, and the other server does not need it | written empty in an export |
| `players` (the `PLAYERS` part) | per-player values keyed by player id (UUID) | **never exported**; the export refuses the part, whatever the admin picked |
| Rules in `permissions` that name a player | a player id leaves the server | dropped from the export; group rules stay (needs check (a) above) |
| `PERMISSIONS` and `MODS` parts on **import** | a stranger's file could give rights to everyone, or turn mods on or off | exportable (an admin may copy their own setup), **dropped on import** with a line in the preview ("2 parts left out: permissions, mods"). An admin who wants them imports by hand, as today |
| Passwords and tokens | | already never captured (section 1). Add a test that proves it for an export, and that `Password` stays out whatever its access is |
| A mod's secret setting (an API key a mod registered as a text setting) | ControlCore cannot tell it from any other text | **[call]** two steps: (1) the export of the `SETTINGS` part is always limited to mods the admin ticks, never "all", with a warning "settings of a mod may hold keys; read the file before you share it"; (2) a later API addition, `SettingDefinition.secret()`, which makes a setting never exported, never shown in Preview and never recorded with its value in History. I found no such flag today (grep of `domain/model/settings`) |
| Config keys that hold a local path | useless on another machine and shows where the server lives | dropped from the export if check (b) finds any |
| Dates with a time, ControlCore's own installed version list | | the file holds the date only, and the versions it was written with (section 4) |

Export is for **admins only**, not for holders of `ofatech.controlcore.snapshots`: the file leaves the server and the
person who holds it can read every value in it. **[call]**

## 4. The file

- Name: `<name>.cc-template.json`, written to a folder `exports` in the plugin's data folder. The admin copies it out
  by hand (a download link is out of scope: it needs a web server on the game host).
- Envelope: `kind` ("controlcore-template"), `format` (a **new** number for the export, starting at 1 and kept apart
  from the stored snapshot's number), `controlcore` and `api` versions that wrote it, the Hytale version range it was
  tested on, `exported` (date), `name`, `profile`, `partial`, `parts`, `mods`, and the content as in section 1 minus
  section 3. No checksum for security. **[call]** one `sha256` of the content as a plain corruption check, so a file
  cut off by a bad copy is refused with "the file is damaged" instead of loading half.
- Size: refuse files over 1 MiB or with more than 5,000 values (reading is done from a tree, not into the class, so
  the size is checked before any value is used).
- Names inside it (snapshot name, mod ids, setting ids, key names) are validated as today (`Snapshot.validName`,
  setting id rules); a bad one is skipped and counted, never trusted.

## 5. Import: always preview first, and import never changes a setting

1. The admin copies the file into a folder `imports` in the plugin's data folder. **Import reads only from that
   folder, by file name.** It never takes a path or a URL typed by the admin (no path walk, no network). **[call]**
2. **Read and check** (nothing is written):
   - not JSON, wrong `kind`, over the size, damaged checksum: refused with one clear sentence.
   - **`format` newer than this ControlCore knows: refused**, naming both: "This file is format 3; this ControlCore
     reads up to 2. Update ControlCore on this server or export again from an older one." Never a partial load.
   - `format` the same or older but with **unknown keys or parts** (a file from a newer minor of the same format):
     allowed only after the preview says "4 entries this version does not know were left out", and the admin
     confirms. **[call]** (This is why section 2, fault 1 must be fixed first: the reader must see the unknown keys,
     which means parsing into a tree.)
   - written by a **newer ControlCore** than this one but a known format: allowed, with a line saying so.
3. **Preview** (the existing `Preview` record plus new lines): per part how many values would be new, changed or
   equal; the admin-only parts left out; and, new, **"N settings belong to mods that are not installed here"** (they
   are kept in the file, listed by mod id, not applied), "M values were refused" (wrong type or out of range, using the
   same checks a restore uses), and the names of the mods that **are** installed but at another version than the file
   says.
4. **Confirm**: the admin chooses a **new name** (the default is the file name; an existing name is refused, never
   replaced). The result is a normal stored snapshot, `profile` as in the file only if the admin ticks it.
5. **Nothing is applied.** The imported snapshot is restored later with the existing, already previewed, safe
   restore (`restoreSafe`), which takes its own safety snapshot first. So there are two previews, the second being the
   one every restore already has.

Settings of a mod that is missing stay in the stored snapshot untouched, so installing the mod later and restoring
applies them. Values for a setting that exists but is out of range or of another type are refused one by one, never
the whole file.

## 6. Where it appears (every feature has a full surface)

- Panel, Snapshots tab: **Export** on a row (asks for the parts and the mods to include, shows the section 3 warning);
  **Import** lists the files found in `imports` with **Preview**, then **Import as...**. English, Portuguese, Spanish.
- Commands: `/cc-snapshot-export <name>` and `/cc-snapshot-import <file> [new-name]` (the second always shows the
  preview and needs `/cc-snapshot-import <file> <new-name> confirm`). Both admin only. Parity table row and a
  button for each, as for the other snapshot commands.
- API, additions only (API 2.19.0 if built after 2.18.0): `SnapshotsApi.export(name, parts, mods)` returning the file
  name, and `previewImport(fileName)`, `importFile(fileName, newName)` returning the existing `Preview` and a message.
  **No call hands file content to a mod**, so no secret passes through a mod. All three are admin only; with
  `actingFor` a non-admin gets `Snapshots.Forbidden`. A mod that wants a secret setting kept out waits for
  `SettingDefinition.secret()` (section 3).
- History: one entry per export ("Snapshot x exported", no content) and per import.

## 7. Tests the build must have (each broken once)

- The export holds no `Password`, no `createdBy`, no `players`, no player rule; a test with a snapshot full of them.
- A file with `format` above the supported one is refused and nothing is stored.
- A file with an unknown key is previewed with the count and is stored only after confirm.
- A file with a missing mod's settings keeps them and applies none; installing the mod and restoring applies them.
- A file over the size, a damaged checksum, a name with `..` or a path separator, an existing name: all refused.
- `PERMISSIONS` and `MODS` in an import are dropped and said so.
- Import never calls a setting write: a test with a registry that fails the test on any `write`.
- The three languages exist for every new line (the existing language test).

## 8. Choices for the owner (with my pick)

1. Export for admins only: **yes**.
2. `PLAYERS` never exported, `createdBy` empty, player rules dropped: **yes**.
3. `PERMISSIONS` and `MODS` dropped on import: **yes** (they can be imported by hand).
4. Settings export always per ticked mod, with a warning, and add `SettingDefinition.secret()` later: **yes**.
5. Newer `format` refused; unknown keys of the same format allowed only after confirm: **yes**.
6. Import only from the `imports` folder, never from a path or a URL: **yes**.
7. Import only creates a snapshot; restoring is the existing safe restore: **yes**.
8. A checksum for corruption (not security): **yes**.
9. An existing name is refused, never replaced: **yes**.
10. Build order: fix section 2 (reader checks `format`, unknown parts counted), then export, then import and preview,
    then panel and commands, then `secret()`.

## 9. Not checked

- The three open checks in section 1 (permission keys, folder paths in config keys, what `PLAYERS` holds).
- Whether the Snapshots tab has room for two new buttons per row on the smallest panel size.
- Whether a profile that holds `partial` content behaves the same after an import on a server with other mods
  (the code that sets `partial` was not read).
