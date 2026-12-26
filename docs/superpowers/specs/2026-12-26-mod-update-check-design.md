# Mod update checking: design (CC-127, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**. Nothing built, nothing sent.

## 1. What exists

- Hytale checks its **own server** for updates (`UpdateModule`, periodic check, console and player notice, can be turned
  off with the `HYTALE_DISABLE_UPDATES` environment variable). It does not look at mods. ControlCore does not repeat that.
- ControlCore's Mods screen already lists each mod with id and version (`ModsApi`, read from Hytale's plugin manager).
- Other tools on CurseForge already check and even install mod updates. This design is only about whether ControlCore
  should tell an admin "a newer version exists", not about replacing those tools.
- Hytale's manifest reader has `Group`, `Name`, `Version` and `Website` among its keys (`PluginManifest` codec, 0.8.3
  source; I did not list every key). I found no field that says where a mod's updates are published.
  **Unverified:** that none exists. Some third-party update-checker mods read their own extra manifest key with a
  CurseForge project number; that is their convention, not Hytale's, and ControlCore does not rely on it.

## 2. What is sent, and to whom (pick)

**Off by default.** A server setting `mod-update-check` (admin only, default off). When an admin turns it on:

- One HTTPS request per check to **CurseForge's public API** (the place Hytale mods are published), asking for the newest
  file of each mod the admin has linked to a CurseForge project.
- Sent: the CurseForge project number of each linked mod, and the admin's API key. **Not sent:** server name, address
  (the receiver still sees the server's IP, as with any web request), player names, ids or counts, the mod list as a
  whole, settings, anything from `PlayerData`.
- Answered: the newest file's version, release date and page link. Only a version string and a link are kept (in memory,
  not saved); ControlCore never downloads a file.
- **[call]** CurseForge only in v1. A second source (a mod's own `Website`) would send a request to any address a mod
  author wrote, so it is not offered.
- **The key is a secret.** It is read from an environment variable (`CONTROLCORE_CURSEFORGE_KEY`) or a file next to the
  server's config that ControlCore never writes; it is **not** a ControlCore setting, so it can't end up in History, a
  snapshot, the settings check output or a log. If missing, the check says "no key" and sends nothing.
- **How a mod is linked to a project.** A guess by name gives wrong matches and would send the wrong mod's data around, so
  v1 does **not** guess. The admin pastes the CurseForge page address of a mod on the Mods screen (stored as
  `modId -> project number`, in a ControlCore file, admin-only, with History). **[call]**

## 3. When it runs, who sees it

- Only when an admin presses "Check now", plus once every 24 hours while the setting is on. Never at server start (a start
  must not wait for the network). Off the server thread, 10 seconds timeout, answer size capped, one request.
- A failure is logged once per kind and shown as "could not check" to admins. It never throws into a tick.
- Shown to admins only: a mark on the Mods screen ("1.2.0 available, you have 1.1.0") and one line on join, once per new
  version. Players see nothing. The API (`mods().updates()`, with `actingFor`; empty for a non-admin) and a command
  (`/cc-mod-updates`) give the same, and the three languages. Per the owner's rule a command needs the screen (the button).

## 4. Why auto-install is **not** safe (pick: never)

1. **Running code.** A new jar is code that runs with the server's rights. A mod author's account taken over, or a bad
   release, would reach every server that installs on its own, with no admin looking. A notice costs one click; an
   unattended install can cost a server.
2. **The file is in use.** On Windows a loaded jar can't be replaced; on Linux the old classes stay until restart. Either
   way the swap only takes effect at a restart, so "automatic" would be a staged file waiting for a restart nobody chose.
3. **Data.** A new version may change its save format. ControlCore's own files are checked and backed up before a change
   (snapshots, History); a mod swapped behind our back is not.
4. **Compatibility.** A new version may need a newer ControlCore API (`Links` check mod versions); the admin must see the
   "needs" before it goes in.
5. ControlCore never updates itself either.

**Pick:** show the notice and the link; the admin installs by hand during a maintenance window, after a backup (the
Backups screen is one click away).

## 5. Risks and unverified points

- CurseForge's rules for third-party tools using a personal API key and its request limits: **not checked** (needs the
  provider's current terms). Until checked, the feature stays off by default and no key is shipped with ControlCore.
- Version comparison across `1.2.0-beta` forms: the Links code already compares versions (`VersionRanges`); reuse it.
- Law: a request carries the server's IP to a third party. Off by default and a plain sentence in the wiki and on the
  setting ("Sends the CurseForge project numbers of linked mods to CurseForge") keep it a conscious admin choice.

## 6. Tests and in-game rows

A fake source: nothing is sent while off; one request with only the project numbers when on; key never in any file or log;
a failing or slow answer never blocks; non-admin sees nothing; no file is ever written to the mods folder (a test on the
file system). In-game: turn it on with a real key, link one mod, press Check now; turn it off, confirm no request (server
log or a proxy).

## 7. Owner choices

1. Default off, opt-in. **[call]** my pick: off.
2. CurseForge only, admin links each mod; no guessing by name. **[call]**
3. Key from the environment or a file, never a setting. **[call]**
4. Notice only, never download or install. **[call]** my pick: never.
5. Build later, after the API baseline (CC-258) so `mods().updates()` is added in the same minor.
