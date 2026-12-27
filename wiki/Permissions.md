# Permissions

## ControlCore's own nodes

All nodes start with **`ofatech.controlcore`**. Operators have every node.

| Node | Gives |
|---|---|
| `ofatech.controlcore.settings` | ControlCore admin: sees and changes every setting, the server's keys and admins' key binds |
| `ofatech.controlcore.admin` | the same as `.settings`, and nothing else is needed to be a ControlCore admin: it runs every ControlCore command in [Commands](Commands), also those that name a node of their own below (for example `.players.teleport` or `.backups`), except the two debug commands, which need `.debug`. It does not give `.keys.server` |
| `ofatech.controlcore.keys.server` | may use key binds that run as the server (when the bind sets no permission of its own) |
| `ofatech.controlcore.debug` | the debug commands `/cc-input-probe` and `/cc-key-probe` |
| `ofatech.controlcore.history` | see the change history (History tab, `/cc-history`) |
| `ofatech.controlcore.history.rollback` | roll changes back; for settings it still needs the right to change that setting, and server config, key binds, permission rules, bans and game actions only admins can roll back |
| `ofatech.controlcore.snapshots` | save, restore and delete snapshots |
| `ofatech.controlcore.players` | see the Players page |
| `ofatech.controlcore.bans` | see and manage bans (Server Configs -> Bans, `/cc-bans`, `/cc-ban`, `/cc-unban`) |
| `ofatech.controlcore.players.gamemode` | switch a player between Adventure and Creative |
| `ofatech.controlcore.players.teleport` | teleport to a player or bring them to you |
| `ofatech.controlcore.players.kick` | kick a player |
| `ofatech.controlcore.players.whitelist` | add players to or remove them from the whitelist, and turn requiring it on or off |
| `ofatech.controlcore.players.mute` | mute and unmute players |
| `ofatech.controlcore.players.freeze` | freeze and unfreeze players |
| `ofatech.controlcore.players.notes` | write and read staff notes about players (`/cc-note`, `/cc-notes`, the Staff notes lines of the Details page); needs `.players` too. Erasing a player (`/cc-forget`) needs an admin, not this right |
| `ofatech.controlcore.players.warn` | **Warn**: give, read and delete moderation warnings about other players (Warn button on the Players page and `/cc-strike`). Admins always have it. A player can see their own warnings in People without this right |
| `ofatech.controlcore.players.reports` | **Reports**: see the staff inbox (Reports page and `/cc-reports`) and close reports on the page. Admins always have it. Reports about you are omitted. Filing from People or `/cc-report` needs no right |
| `ofatech.controlcore.players.chat.exempt` | **Chat filter exempt**: the player's chat and private messages are never filtered or rate-checked; neither the filter nor anti-spam applies to them |
| `ofatech.controlcore.players.inventory` | see a player's inventory (**Open inventory** on their Details page, `/cc-inventory`, `/cc-inventory-open`); needs `.players` too |
| `ofatech.controlcore.maintenance` | turn maintenance mode on and off (`/cc-maintenance`, the maintenance bar in Players); may also join during maintenance. Only admins and the console may set the maintenance MOTD; for others it is ignored and the reply says so |
| `ofatech.controlcore.maintenance.join` | join, and stay online, while maintenance mode is on |
| `ofatech.controlcore.backups` | make, list, delete and restore backups (Server Configs -> Backups, `/cc-backup*`). Changing the backup directory needs an admin or the console |
| `ofatech.controlcore.restart` | restart the server and cancel a restart (Restart buttons, `/cc-restart`) |
| `ofatech.controlcore.announcements` | manage rotating announcements (Automation -> Announcements, `/cc-announce-*`) |

Players without any node can still use `/prefs`, their own preferences and keys, `/cc-keys`, and the Mods tab. `/cc-settings` is for admins and for those who may see at
least one server setting.

## Who may see and change each setting

Every setting, including every `config.json` key in Server Configs, has two sides, checked separately:

- **See:** the setting appears in the panel (read-only if you can't change it) and in `/cc-get` / `/cc-settings`.
  Without it, the setting is hidden and reported as unknown.
- **Change:** you may save it. Changing includes seeing.

**Defaults:** server settings are for ControlCore admins; player preferences are each player's own. The console and
ControlCore admins can always see and change everything.

Mods can set their own rules in code. Admins override them in the panel's **Permissions** tab or with `/cc-perm`.

### In the panel

`/open-admin-config` → **Permissions** (admins only) lists every mod, category, setting and `config.json` key:

- Each setting's line says who may see and change it **now**, and which rule decides it: the same answer as
  `/cc-perm-check`, and it updates as soon as you save a rule.
- **See** and **Change** hold your rule for that line. Leave a field empty to inherit, or write a full node or
  `everyone`. **Save** stores both; **Default** removes your rule.
- **Whole mod** and **Whole category** lines set a rule for everything below them.
- The search line works like everywhere else; **Changed only** lists the rules you set (like `/cc-perms`).

### `/cc-perm <target> <view|edit|both> <node|everyone|default>`

`<target>` is one of:

| Target | Example |
|---|---|
| one setting | `homes:max-homes`, `server:motd` |
| a category | `category:Homes` |
| a whole mod | `mod:homes`, `mod:server` (all of `config.json`) |

`<node>` is a full permission node, `everyone`, or `default` to remove your rule.

### Examples

```
# Let everyone see the server's config read-only
/cc-perm mod:server view everyone

# Let moderators change the message of the day, and nothing else
/cc-perm server:motd edit staff.motd

# A whole category for a staff group
/cc-perm category:Homes both homes.staff

# Undo
/cc-perm server:motd edit default
```

A moderator with `staff.motd` can now run `/open-admin-config`: the panel opens with only the settings they may see,
and only the MOTD can be saved. Server default keys and admins' key binds stay admin-only.

### Which rule wins

For each side, the first rule that exists wins:

1. an admin's rule for the setting
2. an admin's rule for its category
3. an admin's rule for its mod
4. the mod's own rule on the setting
5. the mod's rule for the category
6. the default

`/cc-perm-check <id>` shows who may see and change a setting and which of these decides it. `/cc-perms` lists every
admin rule. Rules are saved in `SettingPermissions.json`.
