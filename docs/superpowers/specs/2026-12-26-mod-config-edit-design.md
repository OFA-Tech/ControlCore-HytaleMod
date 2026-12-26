# Admin edits another mod's JSON settings file: design (CC-130, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**. Nothing built.

## 1. What exists

`ModsApi.configFiles(modId)` (`HytaleModCatalog.configFiles`) already **reads**: the `*.json` files directly inside the
mod's own data directory (`plugin.getDataDirectory()`), regular files only, at most `MAX_FILES` files, each up to
`MAX_FILE_BYTES`, shown as flattened `path = value` lines, at most `MAX_LINES` lines. Reading a file that is too large or
broken shows a placeholder, never throws. Nothing writes. ControlCore's own writes use `SafeFile` (temp file, then atomic
move).

## 2. Which files (pick)

- Only `*.json` **directly in the mod's own data directory**, as read today. No sub-folders, no other extensions, no
  files outside it, no ControlCore's own files (`SettingPermissions.json`, saves). **[call]**
- Only mods that are loaded now, so the data directory comes from Hytale's plugin manager and not from text the admin
  typed. The admin picks a file from the listed names; a file name typed by hand is never used.
- Only values the screen can show as a plain value: text, number, true/false. An object or list is shown but not edited
  in v1; editing is one value at a time, addressed by its path as `configFiles` flattens it.

## 3. Path safety

1. The directory is `plugin.getDataDirectory()` of a loaded plugin; the file name must equal one of the names listed in
   step 2 (compare as a whole string, no separators, no `..`, no drive letter, no `:` stream names on Windows).
2. Resolve the real path (`toRealPath`) and check it still starts with the real data directory: this refuses a symbolic
   link or junction that points outside. A link as the file itself is refused, not followed.
3. Regular file only, size under the limit, never a directory or device.
4. Admin only, with its own permission node (not the settings edit right), `actingFor` on the API, and a History entry
   per write.

## 4. Secrets (pick: hide by name, refuse to write)

Mods keep tokens, passwords and webhook addresses in these files. Today `configFiles` shows every value it reads, cut at
120 characters, with no hiding by name (`HytaleModCatalog.flatten`). **Checked in code, 2026-12-26:** the read is
admin-only: `ModsEditor` returns an empty list unless the caller is still an admin (`stillAdmin`) and can see the mod, and
`ModsApiService` goes through that view. So the risk today is limited to admins, who can read the files on disk anyway;
the panel and `/cc-mod-configs` do not widen it. Not checked in game. **Pick:** a value whose last path
segment contains `password`, `secret`, `token`, `key`, `webhook`, `credential` or `auth` (case-insensitive) is shown as
`******` and cannot be edited from the panel, and **never goes into History, the log or a snapshot**; the edit row says "hidden
because it looks like a secret". A name list misses some secrets and hides some harmless values; the admin edits the file by
hand for those. **[call]** Not checked: how many real mod files this would hide.

## 5. Copy before every write, and the file changing meanwhile

Order for one edit, **prepare everything that can fail first, change last**:

1. Read the file as bytes and remember its size and last-modified time and a hash.
2. Parse; set the one value; check the result still parses and the type is the same as before (a number stays a number).
3. Write the new text to `<name>.json.controlcore-new` beside it.
4. Copy the **original** to `ControlCore/mod-config-backups/<modId>/<name>.json.<time>` (keep the last 10 per file).
5. Read the file again; if size, time or hash differ from step 1, **stop and say so**: the mod or another admin changed it
   meanwhile. Delete the temp file. Nothing is changed. The admin presses the edit again on the fresh content.
6. Atomic move of the new file over the old one (`SafeFile`'s way).

Steps 1 to 5 fail without touching the mod's file. A mod that writes the file at its own time can still win a race after
step 5; the window is only the move. **Not solvable from outside**, and said on the screen.

- **Undo** (History): puts the saved copy back, with the same re-read check (the file must still be the one we wrote).
- **Takes effect when?** Most mods read their file at start. The screen says "restart or the mod's own reload needed";
  ControlCore does not reload another mod (it can't know how). A mod that watches its file picks it up by itself.
- **Mod unloaded or removed** between listing and writing: refused ("not loaded").

## 6. Surface

Screen: on the Mods page, per mod, the file list with Edit on a value; admin only. Command `/cc-mod-config <mod> <file>
<path> <value>` (needs the screen row, per the owner's order). API (next minor): `mods().configFiles(modId)` (exists),
`mods().editConfig(modId, file, path, value)` returning `Result` with codes `Forbidden`, `NotLoaded`, `Secret`,
`Changed`, `NotAValue`, `WrongType`; admin only, `actingFor`. Setting `mod-config-edit` default **off**: reading stays as
today, writing needs an admin to turn this on. Three languages.

## 7. Tests and in-game rows

Path tests: `..`, absolute, a name with a separator, a symbolic link out, a file not listed, an unloaded mod, a secret
value. Order tests: temp file and backup exist before the move; a change between step 1 and step 5 leaves the original
untouched; type change refused; backup count capped; undo restores. A break check for each. In-game: edit one number in a
test mod's file and restart.

## 8. Owner choices

1. Only `*.json` in the mod's own data directory, one plain value at a time. **[call]**
2. Secrets by name hidden and not editable; hide them in the reading too (the reading is admin-only already). **[call]**
3. Copy before each write, stop if the file changed, undo from the copy. **[call]**
4. Off by default (`mod-config-edit`). **[call]**
5. ControlCore never reloads the other mod. **[call]**
