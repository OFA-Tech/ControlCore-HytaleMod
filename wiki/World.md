# World

The **World** tab of the panel (Ctrl+F) is for things Hytale itself keeps about the world. So far it has two parts:
**Warps** and **Spawn**. ControlCore adds no command and keeps nothing of its own: Hytale holds the warps and each world's
spawn, and Hytale's own commands keep working as they always did.

## Who sees it

Nobody until Hytale lets them. Each button is the screen version of one of Hytale's commands and asks Hytale for that
command's permission every time you open the tab and every time you press a button. Grant it the way you grant any
Hytale command permission (the permission of the command is shown by Hytale; ControlCore never copies the names).

| Button | Hytale's own command | What it does |
|---|---|---|
| The warps list and **Search by name** | `/warp list` | Shows the warps with where they are and who set them |
| **Go** | `/warp go <name>` | Takes you to the warp. `/back` returns you |
| **Set here** | `/warp set <name>` | Makes a warp where you stand, facing as you face |
| **Replace the warp <name> with here** | `/warp set <name>` | The same, when the name is already a warp |
| **Remove** | `/warp remove <name>` | Deletes the warp |
| **Go to spawn** | `/spawn` | Takes you to the spawn of the world picked under **World**. `/back` returns you |
| **Send to spawn** | `/spawn <player>` | Takes the player picked under **Player to send** to the spawn of the picked world |
| **Set spawn here** | `/spawn set` | Makes where you stand the spawn of the world you are in |
| **Back to default** | `/spawn set default` | Clears the spawn of the picked world so its default is used |

The **World** tab shows when Hytale lets you use at least one of the eight. If Hytale's Teleport plugin is off, or
ControlCore cannot tell whether you may, there is no tab and no button, and an API call is refused.

## Setting and replacing a warp

Type the name under **Name of the new warp**. A name is 1 to 64 characters without spaces, and `go`, `list`, `remove`,
`reload` and `set` are not allowed because Hytale's command keeps them.

If the name is already a warp, the button changes to **Replace the warp <name> with here** and you must press it twice:
the first press says "Press Replace the warp <name> with here again to confirm." Hytale's own call overwrites without
asking, so the screen asks. **Remove** asks the same way.

## Warps other mods protect

A mod can protect a warp (an arena, a jail) so that it cannot be replaced or removed. Hytale's plain calls skip that
protection, so ControlCore asks the protecting mod itself, as `/warp set` and `/warp remove` do. A protected warp stays,
and you see "Another mod protects the warp <name>" with the mod's reason if it gave one. If the other mod's code fails
while it is asked, Hytale logs the error and the change goes ahead, as with Hytale's own command.

## Going to a warp

**Go** takes you to the warp with Hytale's permission for `/warp go` and nothing else: ControlCore's Teleport right is
not asked. Sending another player (API only) also needs the Teleport permission of the Players page, and a player may
not move an admin. No mod's teleport guard is asked, because a warp is not a teleport request.

## Spawn

Under **Spawn**, pick a world in **World**; it starts as the world you are in. **Spawn now** shows where that world's
spawn is. Hytale's `/spawn` has no world to pick: going to another world's spawn is something this screen adds, and it
needs the same permission as `/spawn`.

- **Go to spawn** needs Hytale's permission for `/spawn` and nothing else: ControlCore's Teleport right is not asked.
  **Send to spawn** needs Hytale's permission for `/spawn <player>` as well as `/spawn`, the Teleport permission of the
  Players page, and a player may not move an admin. The button and **Player to send** show only if you may send
  somebody; the list holds only players you may send. No mod's teleport guard is asked.
- **Set spawn here** always sets the spawn of the world you are in, whatever **World** shows. It replaces whatever spawn
  the world had, including one with several points, as `/spawn set` does. Press it twice: the first press says "Set the
  spawn of <world> here? Press the button again to confirm."
- **Back to default** clears the spawn of the world shown under **World**. Hytale's own `/spawn set default` forgets to
  tell the server that the world changed, so the change may not be saved; the screen does tell it. Press it twice: the
  first press says "Press Back to default again to confirm."
- Hytale's `/spawn` can take a spawn number, for a world with several points. The screen does not: it goes to the spawn
  Hytale picks for you, and a world with several points shows its first one and how many there are.

## History

When you set, replace or remove a warp on this screen, or a mod does through the API, History records who, which warp,
where it was and where it is now. Setting or clearing a spawn is recorded the same way, as "Spawn of <world>", with the
spawn before and after ("(default)" when cleared). Warps and spawns changed by Hytale's own commands or by other mods are
not recorded. There is no Roll back for either: set or clear it again.

## For mod authors

`ControlCoreApi.get().world().warps()` and `.spawn()`, and `actingFor(player)` for what a player asked for. See
`docs/api.md`, "World: Hytale's warps" and "World: Hytale's spawn".
