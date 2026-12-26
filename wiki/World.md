# World

The **World** tab of the panel (Ctrl+F) is for things Hytale itself keeps about the world. It has four parts:
**Warps**, **Spawn**, **Time** and **Weather**. ControlCore adds no command and keeps nothing of its own: Hytale holds the
warps, each world's spawn, its time and its weather, and Hytale's own commands keep working as they always did.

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
| **Set time** (with **Hour (0 to 24)**) | `/time <hour>` | Sets the time of day of the picked world |
| **Dawn**, **Midday**, **Dusk**, **Midnight** | `/time Dawn`, `/time Midday`, `/time Dusk`, `/time Midnight` | Sets the time of day of the picked world to that time |
| **Pause** and **Resume** | `/time pause` | Stops or restarts the time of the picked world |
| The weather shown under **Weather** | `/weather get` | Shows the weather forced on the picked world and the one it has saved |
| **Set weather** (with **Weather to set**) | `/weather set <weather>` | Forces the weather picked in the list on the picked world |
| **Let it change again** | `/weather reset` | Lets the weather of the picked world change by itself again |

The **World** tab shows when Hytale lets you use at least one of the fifteen. If Hytale's Teleport plugin is off (or its
Weather plugin, for the Weather part), or ControlCore cannot tell whether you may, there is no tab (or no part) and no
button, and an API call is refused.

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

## Time

Under **Time**, pick a world in **World**; it starts as the world you are in. **Time now** shows its hour, the day of the
year that `/time` shows, and "paused" if the time is stopped. Each button needs the permission of its own Hytale command
(the table above), so one player may have **Pause** and nothing else. Hytale's time commands change the time for
everybody in that world, so grant them as you would `/time`.

- **Set time** takes an hour from 0 to 24 with a point or a comma for minutes: 18.5 is 18:30. **Time only moves forward in
  Hytale**: an hour earlier in the day means that hour tomorrow, and the day number goes up, exactly as `/time 6` does.
  Anything else than a number from 0 to 24 is refused.
- **Dawn**, **Midday**, **Dusk** and **Midnight** use Hytale's own times of day (dawn is 04:48 and dusk 19:12 in a day
  that is 60 percent daylight).
- Hytale's `/time pause` only flips between paused and running. **Pause** and **Resume** set the state you see, so pressing
  one for a state the world is already in changes and records nothing.
- Hytale writes the time of a world to its config only when the world stops. A time set here is therefore kept over a clean
  restart, and **a crash loses it**. A pause is written with the next periodic save and at a stop.
- Time dilation (`/time dilation`) is not on the screen.

### A world a mod keeps the time of

A mod that sets the time or the pause of a world itself (so that anything you set would be undone) can say so with one
call, giving its own mod id. While that mod runs, **Time** names it ("<mod> (<mod id>) keeps the time of <world>."), the
buttons for that world are grey, and a press or an API call is refused with the same sentence, whoever asks. Other worlds
are not affected. Hytale's own `/time` still works: ControlCore cannot stop it. When the mod stops, or tells ControlCore it
is done, the buttons come back. Without such a mod nothing changes, and ControlCore does not know any mod by name.

## Weather

Under **Weather**, pick a world in **World**; it starts as the world you are in. **Weather now** shows the weather forced
on it, or "Changes by itself". **Saved in this world** appears when the world's config holds a weather. **Weather to set**
lists the weather types the server knows (Hytale's placeholder "Unknown" is not one of them). Each button needs the
permission of its own Hytale command (the table above): **Weather now** and **Saved in this world** need `/weather get`,
`/weather set` or `/weather reset`, and nobody has any until it is granted. Hytale's weather commands change the weather
for everybody in that world, so grant them as you would `/weather`.

- **Set weather** is what `/weather set <weather>` does, and **Let it change again** is what `/weather reset` does. Hytale
  writes the forced weather into the world's config, so it stays over a restart.
- **A world that has a weather of its own saved is asked about first.** When **Saved in this world** is shown, the first
  press of **Set weather** says "<world> has its own saved weather: <saved>. Setting <weather> replaces it. Press Set
  weather again to do it." and the first press of **Let it change again** says "<world> has its own saved weather:
  <saved>. Letting it change again clears it. Press Let it change again once more to do it." Changing the world, the
  weather or pressing the other button starts the question over. Hytale's own commands replace that weather without asking.
  A world whose weather is forced only for now (nothing saved) has nothing to lose, so it is not asked.
- Setting the weather that is already forced and saved, or letting a world change again when nothing is forced or saved,
  changes and records nothing.

## History

When you set, replace or remove a warp on this screen, or a mod does through the API, History records who, which warp,
where it was and where it is now. Setting or clearing a spawn is recorded the same way, as "Spawn of <world>", with the
spawn before and after ("(default)" when cleared). A change of time or pause is recorded as "Time of <world>" with the
time, day and pause before and after. A change of weather is recorded as "Weather of <world>" with the forced weather and
the saved weather before and after ("normal weather" when none is forced; ", not saved" when forced but not saved).
**Only changes made through ControlCore reach History**: Hytale sends no event when a warp, spawn, time or weather is
changed by its own commands, by a trigger volume or by another mod, so those are not recorded.

### Undoing a warp, spawn or weather change

An admin can press **Roll back** on the History row (or use `/cc-rollback <number>`):

- **Warp:** a changed or moved warp comes back whole (world, position, rotation, creator, time), a new warp is taken
  away, a removed warp is put back.
- **Spawn:** the world's own spawn comes back exactly as it was, even with several points, or goes back to "default"
  if it had none.
- **Weather:** the forced weather and the saved weather each come back as they were, also when they differed.

**Who may:** someone who may roll back in History **and** has Hytale's own permission for the matching command
(`/warp set` or `/warp remove`, `/spawn set` or `/spawn set default`, `/weather set` or `/weather reset`). Both are
asked again when you press. If ControlCore cannot tell whether Hytale allows it, it says no.

**When it says no:**

- The thing was changed again since, by anyone (Hytale's own `/warp`, `/spawn` and `/weather` included): "This was
  changed again since. Roll the newer change back first." Nothing is overwritten.
- The world, or a weather type, is no longer there.
- Another mod protects the warp.
- The row is from before ControlCore kept the whole old state: it has no Roll back and says "No undo: recorded before
  the whole old state was kept".
- The world is slow to answer: look in History before trying again. Only one undo of a row runs at a time.

The undo is in History as its own row, with who did it. **A change of the time cannot be undone**, set it again.

## For mod authors

`ControlCoreApi.get().world().warps()`, `.spawn()`, `.time()` and `.weather()`, and `actingFor(player)` for what a player
asked for; `world().keepsTime(modId, world)` to say that your mod keeps a world's time. `weather().set` and `clear`
replace a weather the world has saved without asking: read `list()` and ask your own user first. See `docs/api.md`,
"World: Hytale's warps", "World: Hytale's spawn", "World: Hytale's time" and "World: Hytale's weather".
