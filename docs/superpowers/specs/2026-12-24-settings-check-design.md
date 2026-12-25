# Settings check: design

Status: approved with changes by the lead on 2026-12-24; the changes are in. Source: FRAMEWORK-PLAN.md section 2.

## What exists today

- A file that cannot be read is moved aside and ControlCore starts empty. `damagedSaves()`, Health and `/cc-saves` report it.
- A value of the wrong type is replaced by the default, with one log line, when something first reads it.
- Nobody reports an unknown key. Settings registered by mods live in `SettingValues.json` as `modid:key`.
- **Keys are lost today.** Hytale's config codec writes only the keys it knows, and ControlCore saves `Settings.json` at
  every start, so `ControlPanelEnabeld` is erased before anyone sees it (confirmed with a throwaway test).
- `SettingValues.json` is rewritten from memory, so a key that is not a valid id is dropped at the next change.
- The existing wrong-value warning prints the value.

## Approaches

1. **One checker that reads the files on disk (recommended).** It asks the running code what is known and writes
   nothing into the checked files. One place to test.
2. Each store reports while it loads. Sees what was loaded, but touches every store, cannot run on request and misses
   mods that register later.
3. JSON schema files. A second list to keep by hand, which the request rules out.

## Decisions (each is my recommendation)

1. **Files.** `Settings.json`, `SettingValues.json`, `SettingPermissions.json`. These are the ones an admin edits by
   hand. Records ControlCore keeps for itself (players, claims, history, frequencies and the rest) are not checked.
   "Settings of mods" means settings registered with ControlCore. A mod's own config files are not visible to us.
2. **Known keys.** `Settings.json`: the codec's own entry list. `SettingValues.json`: the settings registry.
   `SettingPermissions.json`: registered ids and categories. No list by hand. `WorldSettings.json` comes later,
   because its keys are built from world names.
3. **Never changes anything.** The checker only reads. An unknown key is a warning. The losses above are fixed for
   every save: `Settings.json` is written only when it does not exist (nothing else ever writes it), so a file that
   could not be read is never rewritten and new settings are listed in the docs, not added to an old file.
   `SettingValues.json` and `SettingPermissions.json` carry unrecognised entries, and unrecognised fields inside a
   permission rule, through every rewrite with their values unchanged.
4. **Removed or switched-off mods.** Keys of a mod id that has registered nothing are not reported. One exception: the
   id is not an installed mod and is very close to a registered one (`contrlcore:`), which gets a hint.
5. **Newer versions.** A key alone cannot show which version wrote it. So the wording never says "misspelled":
   "not known to this version of <mod>", and a hint stays a question ("did you mean ...?"). No list of past keys is
   kept. An unknown key in `SettingPermissions.json` also warns that the setting may be less protected than the admin
   believes.
6. **Hint.** Only when exactly one known key of the same mod is closest, at most 2 letter changes (a swap counts as
   one) and at most a quarter of the key's length. Otherwise just "unknown key". No hint toward a key that is already
   in the file.
7. **Wrong values.** Reported with the file, line, key and the expected type or range, using the same parse and rules
   that loading uses. The value is never printed, including in the existing load warning, which changes.
8. **When.** Once after the server has started, so mods have registered, and on request. Both run off the world
   threads. No file watching. A mod that registers later is picked up at the next request.
9. **Where.** A Health section with the last result and a "Check again" button; `/cc-settings-check`; one log line at
   start with the count only. API: `settingsCheck()` returns, asynchronously, file, line, key, kind and suggestion, and
   never a value. Through `actingFor`, admins only. A key that does not look like a setting id is shown only by line.
10. **Line numbers.** Taken from Gson's reader while it walks the file. Its position is only readable from its text
    form, so a test pins it.

## To tell admins

ControlCore keeps these files in memory. Edit them with the server stopped, or the next change overwrites the edit.
The hint, the docs and the Health section say so.

## Steps

1. Stop losing keys (decision 3), test first. In 0.27.0.
2. Checker for `Settings.json` and `SettingValues.json`, with `/cc-settings-check`. Own branch, 0.28.0, API 2.12.0.
3. Permissions file, Health section, API, docs in three languages. Same branch.
4. Later, if wanted: `WorldSettings.json`.

## Tests

Files are byte-for-byte unchanged after a check and after a start; a removed mod's keys stay silent; no value appears
in the result, the log, the command or the page; the hint rule at its limits; a broken file is left to the damaged-save
report, except `SettingPermissions.json`, which the check names too (lead, 2026-12-25).

## Decided by the lead

Mods' own config files are left out.
