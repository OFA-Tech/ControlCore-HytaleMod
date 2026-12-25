# World

The **World** tab of the panel (Ctrl+F) is for things Hytale itself keeps about the world. So far it has one part:
**Warps**. ControlCore adds no command and keeps no warps of its own: Hytale holds them, and Hytale's own commands keep
working as they always did.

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

The **World** tab shows when Hytale lets you use at least one of the four. If Hytale's Teleport plugin is off, or
ControlCore cannot tell whether you may, there is no tab and no button, and an API call is refused.

## Setting and replacing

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

**Go** and sending another player (API only) use ControlCore's own Teleport checks: the Teleport permission of the Players
page, and a player may not move an admin. No mod's teleport guard is asked, because a warp is not a teleport request.

## History

When you set, replace or remove a warp on this screen, or a mod does through the API, History records who, which warp,
where it was and where it is now. Warps changed by Hytale's own commands or by other mods are not recorded. There is no
Roll back for a warp: set or remove it again.

## For mod authors

`ControlCoreApi.get().world().warps()`, and `actingFor(player)` for what a player asked for. See `docs/api.md`, "World:
Hytale's warps".
