# Death rules, player details and inventory view

Status: waiting for the owner's approval. Target: ControlCore 0.22.0, API 2.6.0 (unreleased, additions only).

## Why

Admins need to decide what dying costs, for everyone, for one world, or for one player. The player details page is a
plain list of text; it should show who the player is and what they carry at a glance.

## Goals

- A death rule at three levels: server, world, player.
- A details page with the full character, badges, facts, actions and real item icons.
- A button that opens an online player's inventory in the game's own window, look only.
- Panel, command and API for each, with the same permission checks.

## Not included

- Taking, moving or editing another player's items.
- Seeing the inventory of an offline player.
- Changing where or how players respawn.
- Worn armour on the character picture.

## Approaches

| Part | Considered | Picked |
|---|---|---|
| Death rule | Write Hytale's per-world death override; or set the result as each player dies | Set it as the player dies. The override has no per-player form and also replaces the world's respawn rule |
| Inventory window | Hytale's container window; CustomInventory's screen; panel only | Container window plus icons in the panel. CustomInventory's screen is built around the person opening it |
| Character | Picture from hyvatar.io; the game's live preview | Picture. The preview shows the viewer, not a chosen player, and offline players have no model |

## Death rule

Choices, the same at every level:

| Choice | Items lost | Gear wear |
|---|---|---|
| Default | next level's rule | next level's rule |
| Keep items | 0% | 0% |
| Drop everything | all | the game's own value for that place |
| Custom | 0 to 100% slider | 0 to 100% slider |

- Order: player, then world, then server, then the game's own rule.
- The sliders show only for Custom and start at 50% and 10%, Hytale's defaults.
- The item percentage applies to each stack that can drop on death. Above 0%, at least 1 is lost from each.
- Creative players lose nothing, as in the game.
- **Builder's call:** the server rule does not touch places where the game itself keeps items, such as the Forgotten
  Temple. A world or player rule does. Otherwise a server-wide penalty would make those places harsher by surprise.
- An unreadable saved rule counts as Default and is logged. A failure in our code leaves the game's own rule in place.
- CustomInventory's extra gear slots read the same values, so our rule must run before its death handling. Its Custom
  behaviour differs: above 0%, a droppable extra gear item is lost whole.

Where it is set:

- Server: an "On death" row in Server Configs, config.json view. World: the same row in the Worlds view. Both follow the
  existing Server Configs permissions, History, rollback and snapshots.
- Player: on the details page, admins only, online or offline. The check is in the application layer, so commands, API
  and rollback get it too. Saved per player, recorded in History, not part of snapshots (like mute and freeze).
- Commands: `/cc-death-rule <player> <default|keep|drop|custom> [--items=] [--wear=]`. Server and world rules use the
  existing settings commands.

## Details page

```
< BACK
+-----------+  ORTIZOU   OFFLINE  WHITELIST  MUTED
|           |  17242e08-c7bf-...
| full body |  World | Mode | Ping | Played | First joined | Groups
|  picture  |  ON DEATH  [ Default v ]   (sliders when Custom)
|           |  Now: keeps items (from world "default")
+-----------+  [Game mode] [Teleport] [Bring] [Kick] [Ban]
INVENTORY                                   [Open inventory]
 Armour  [ ][ ][ ][ ]
 Hotbar  [ ][ ][ ][ ][ ][ ][ ][ ][ ]
 Storage, Backpack: the same, one block each
RECENT MESSAGES
```

- The picture uses the existing player heads setting, download checks and cache. If it is off or fails, the coloured
  initial is shown. The setting's description will say it covers full pictures too.
- Buttons follow the same rights as the list rows. Ban and Kick keep their current confirmation behaviour.
- Someone who is not an admin sees the "Now" line but no dropdown.
- Ban and mute details stay on the page.

## Open inventory

- Needs the existing `players.inventory` permission; a non-admin still cannot open an admin's.
- The window shows the player's live slots with every move refused.
- **Builder's call:** if the two players are in different worlds the button says so, because a live window across worlds
  is not safe. The icons on the page still work.
- It closes if the watched player leaves or changes world.
- Command: `/cc-inventory-open <player>`.

## Checks

- Tests: rule order, every choice, slider limits, unreadable data, admin-only on every path, rollback, item slots.
- In game: die with each choice; Keep items with and without CustomInventory; a world rule over a server rule; the
  Forgotten Temple with a server rule; picture on and off; try to take an item from the opened window.
- Needs a second player: opening someone else's inventory, and that player leaving while it is open.
- Strict build on Windows and Linux, then the code review team.
