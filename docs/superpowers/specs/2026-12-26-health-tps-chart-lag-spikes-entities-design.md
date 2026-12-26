# Health tab: TPS chart, lag-spike history, entity counts per world (design)

Status: design only, no code. CC-124 (TPS chart), CC-125 (lag-spike history), CC-126 (entity counts per world). Each
choice the owner must confirm is marked **[call]** with my pick. Written 2026-12-26 on `feature/0.29.0-guide`, checked
against the decompiled Hytale 0.8.3 server source.

## 1. What exists today

- `ServerHealth.worlds()` (port) returns one `WorldHealth` per world: name, players, loaded chunks, target TPS, tick
  milliseconds, ticking, paused. `HytaleServerHealth` reads them from `World` when asked.
- Tick milliseconds come from the game's own `World.getBufferedTickLengthMetricSet()` (a `HistoricMetric`, built in
  `TickingThread`), averaged over the period closest to 10 seconds. The TPS shown is `min(target, 1000 / tickMillis)`
  (`AutomationService.effectiveTps`).
- The Health tab (`HealthTab`) and `/cc-diagnostics` read this once, when opened or when **Refresh** is pressed. The tab
  does not update by itself. `HealthApi` gives the same numbers as `Section` and `Line` text (API 2.4.0).
- Nothing is recorded. When the server lagged an hour ago, nobody can tell.

## 2. What Hytale 0.8.3 gives us

| Fact (source) | Meaning for the design |
|---|---|
| `TickingThread` keeps a `HistoricMetric` of every tick's length with three periods: 10 s, 1 min, 5 min (`addPeriod`). The comment says "TODO: customize how long back we store metrics". | The game already holds the last 5 minutes, one value per tick, but only 5 minutes and we cannot change it. For anything older we must keep our own samples. |
| `HistoricMetric.getAverage(period)`, `calculateMin(period)`, `getAllValues()` and the timestamps exist; the codec is read-only. | We can read an average **and a minimum per period** cheaply. Reading `getAllValues()` copies thousands of longs, so I do not use it on a timer. |
| `Store.getEntityCount()` returns the field `entitiesSize` with no thread assert. `getEntityCountFor(query)` asserts the world thread and walks archetypes. `EntityStore.getStore()` is public. | The total entity count of a world is one cheap field read. A count by kind (mobs, items, players) needs `getEntityCountFor` on the world's thread and is more expensive. |
| `getEntityCount()` counts every entity in the store: players, mobs, dropped items, projectiles, markers, not only monsters. | The label must say "entities", not "mobs". |
| There is no "lag spike" event, no tick-overrun event and no watchdog hook we can subscribe to. | A spike is something we detect ourselves from the numbers. |

Not checked: whether `entitiesSize` is safe to read from a non-world thread under load (the field is not volatile,
so a stale value is possible, not a crash). Not run in game.

## 3. The sample: one small record per world per tick of our own timer

One new port method, no new Hytale class beyond `HytaleServerHealth`:

```
record Sample(Instant at, String world, double tps, double worstTickMillis, int entities, int players)
```

- `tps` is the same `effectiveTps` as today. `worstTickMillis` is the slowest tick of the last interval: the **maximum**
  of the `HistoricMetric` over the period closest to our sampling interval (the metric has `calculateMin` and
  `getAverage`; I would have to check in the source whether a max call exists, else read the values of the last
  interval once per sample, 600 longs at a 30 TPS and 20 s interval: small). **[call] Pick:** sample every **20 s**,
  one per world.
- Why 20 s: the game's shortest period is 10 s, so 20 s needs no new measuring, 180 samples are one hour, and 20 s is
  short enough that a spike of a few seconds still shows as a low `tps` or a high `worstTickMillis`.
- Run it as a `ModTask` on our scheduler (not on the world thread). `getEntityCount` is a plain field read, so no world
  hand-off is needed. A world that is gone is dropped from the buffer the next sample (the CC-858 rule: nothing kept
  per world for a world that is gone).

## 4. CC-124: the TPS chart

- **What:** a line chart in the Health tab, one line per world, time on the bottom, TPS on the side (0 to the world's
  target), the target drawn as a thin line. **[call] Pick:** last **60 minutes**, one point per 20 s (180 points a
  world), with a switch for **10 minutes / 1 hour / 24 hours** (the longer ones shown as the average of each minute or
  each 8 minutes).
- **How it is drawn:** the game's UI has no chart element. The two ways are (a) a row of narrow bars in a `.ui` file,
  one bar per point, its height set per point, or (b) a text sparkline (block characters) on one label per world.
  **[call] Pick (b) text sparkline first**, a line of eight block characters scaled to the target (`▁▂▃▄▅▆▇█`), 60
  characters wide (one per minute), with the lowest and the average TPS written beside it. Reason: no new asset file,
  works in the three languages, and it fits the existing `Line` of `HealthApi`, so the API and the screen are one
  thing. If the owner wants real bars later, (a) is a second step on the same data. Not checked: whether the game's font
  draws those block characters; that is an in-game row to add when built.
- **Acting:** no buttons change anything. Admins only (as the Health tab is today).
- **Settings:** none for the chart.

## 5. CC-125: the lag-spike history

- **What counts as a spike (a rule the owner should confirm).** A world is in a spike while `tps` is below
  `lag-spike-tps` (default **15**, on a 30 TPS world) or `worstTickMillis` is above `lag-spike-tick-millis` (default
  **250**). A spike has a start, an end and the worst values inside it. Two spikes less than 60 s apart are one.
  **[call] Pick** these defaults: the settings check and slowdown already work in TPS, and a quarter second tick is
  clearly felt in the game.
- **What is saved for each spike:** world, start, length in seconds, lowest TPS, worst tick milliseconds, players online
  and entities at the worst moment, and **what else was going on**: whether a backup, a restart countdown, a slowdown
  restore or an automation rule was running (ControlCore knows these; it never guesses another mod). That last part is
  what makes the history useful: "lag at 03:00 is the backup".
- **Where it is shown:** a list in the Health tab under the chart, newest first, ten rows, "More" for 50. Each row is
  one line such as `03:02 dungeon, 41 s, lowest 6.1 TPS, 190 entities, 8 players, during: backup`.
- **How long it is kept: [call] Pick:** the last **200 spikes or 30 days, whichever is fewer**. A spike is a few
  hundred bytes, so 200 is about 60 KB.
- **Where it is saved:** one file `LagSpikes.json` through the existing JSON store pattern (`JsonFile`), written when a
  spike ends (not at every sample), with the same save version marker the other files carry (CC-253). It is not part of
  History (History is for changes someone made) and it is not sent anywhere.
- **Notice to admins:** none in this design. A chat or HUD warning on every spike would be a new feature players or
  admins notice. I would offer it as an automation trigger `LAG_SPIKE` (it fits the trigger list and the cooldown and
  loop rules of the trigger design), **not built here**; the owner decides.
- **API:** `HealthApi.lagSpikes()` returning `List<LagSpike>`, new in the next API version (the latest today is
  2.17.0, so 2.18.0 unless the trigger design is built first). It follows `actingFor`: admins only, empty for anyone
  else. A mod that shows spikes to a player must use `actingFor(player)`.
- **Command:** `/cc-diagnostics` already writes the report; the report gets a section with the same ten rows (secrets
  removed as today). No new command is needed: the tab and the report carry it. **[call] Pick:** no new command,
  because every command needs a screen and the screen exists.

## 6. CC-126: entity counts per world

- **What:** one more number per world on the Health tab, "Entities: 1,240", and a column in the report. It is the
  total from `getEntityCount()`.
- **By kind (players, mobs, items): [call] Pick: not now.** The by-kind count needs `getEntityCountFor(query)` on the
  world thread, walks every archetype, and needs a decision about which archetype is a "mob". The total already
  answers the question "which world is heavy". I list it as a second step if the owner wants it.
- **Warning:** a line gets the warning mark above `entity-warning` (default **5,000** in one world). **[call]** the
  figure is a guess: I have no measurement of where Hytale 0.8.3 begins to lag with how many entities, so the
  default is a placeholder the owner should replace after a look in game.
- **In the chart and the spike rows:** the entity count is one of the saved samples (section 3), so a spike row shows
  how many entities the world had.

## 7. Cost on the server

All figures are estimates until measured; I have not run any of it.

- **CPU:** one timer every 20 s, per world a handful of field reads and one `HistoricMetric` read. Microseconds.
  Nothing runs on the world thread.
- **Memory:** 180 samples per world for the hour, about 60 bytes each, about 11 KB per world. The 24-hour view needs
  either 4,320 samples (260 KB per world) or a second buffer of per-minute averages (1,440 points, about 60 KB).
  **[call] Pick:** keep the hour at full resolution and the day as per-minute averages. Ten worlds: well under 1 MB.
- **Disk:** only `LagSpikes.json`, about 60 KB at most, written at the end of a spike. The samples are **not** written
  to disk (see 8).
- **Network:** nothing, and nothing leaves the server.
- **When nobody has the Health tab open:** the sampler still runs, because the history must exist when an admin looks.
  **[call] Pick:** it runs always, but a setting `health-history` (default on) turns the sampler off entirely for a
  server that wants nothing recorded; when off the tab says so.

## 8. What is saved and for how long

| Thing | Kept in | How long | Written to disk |
|---|---|---|---|
| Samples for the chart | memory | 1 hour at 20 s, 24 hours as per-minute averages | no: gone at restart **[call]** |
| Lag spikes | `LagSpikes.json` | 200 spikes or 30 days | yes, when a spike ends |
| Entity count | inside the samples and spike rows | as above | only inside a spike row |

**[call] Pick: the chart is not saved across a restart.** Reason: it keeps the disk free of a file written every 20 s,
and a restart already shows as a gap; the spikes, which are the thing worth reading later, are saved. If the owner
wants the chart after a restart, the cheapest way is to write the hour once at shutdown, one file of about 11 KB per
world, and read it back at start.

Privacy: the data holds world names, counts and times. No player names or ids. A spike row shows "8 players", not who.

## 9. Words and languages

New text keys in the three languages (en-US, pt-BR, es-ES): chart title, the spike list title and row, "Entities", the
warning text, the "recording is off" line, and the two settings' names and descriptions. Number format as the tab uses
today.

## 10. Settings (admin, on the Settings page)

| Setting | Default | Notes |
|---|---|---|
| `health-history` | on | the whole sampler; off keeps nothing |
| `lag-spike-tps` | 15 | below this a world is in a spike |
| `lag-spike-tick-millis` | 250 | a tick longer than this is a spike |
| `entity-warning` | 5000 | warning mark on the entity line |

The setting names above follow the existing `controlcore:` ids. Each setting appears in the settings check and is read
by the code (the settings-read test would catch an unread one).

## 11. Tests I would write (and break)

- A fake `ServerHealth` that returns scripted worlds: the sampler records one sample per world each 20 s of the fake
  clock, never more; a world that disappears is dropped at the next sample.
- A spike opens below the TPS limit and closes when the world is back; two spikes within 60 s are one; a spike during a
  fake backup says "backup".
- The 200 / 30-day limit: the 201st spike removes the oldest; a spike older than 30 days is removed.
- `LagSpikes.json` is written when a spike ends, not at every sample, and survives a restart; a damaged file is moved
  aside, never read as empty and then overwritten (the rule of the other files).
- `HealthApi.actingFor` for an ordinary player: no spikes, no chart.
- The sparkline: scaled to the target, a world with no samples shows "no data yet", never a division by zero.
- The settings: each one changes behaviour (break: ignore the setting, the test fails).

## 12. In-game rows that would be needed

- The chart characters draw in the game's font, in the three languages.
- A real spike (a world made heavy with spawned entities by a test mod) appears in the list with a sensible world,
  length and entity count, and does not appear for a busy but fast world.
- The entity count on the tab is the number the game itself reports for that world.
- With `health-history` off nothing is recorded and the tab says so.
- A server restart keeps the spike list and loses the chart, as written.

## 13. What I recommend, and what I would not build

Build order: **CC-126 first** (one number, the total, almost free and it makes CC-125 useful), then **CC-125**
(the spike list and its file), then **CC-124** (the sparkline). Do not build: by-kind entity counts, a chart saved
across restarts, a live-updating tab, a warning in chat or on the HUD, and the Spark link (CC-123), which is a separate
row. These are choices the owner may want, so they are listed, not built.

## 14. Open questions for the owner

1. Sampling every 20 s, an hour of chart in memory, a day as minute averages: acceptable? (pick: yes)
2. The spike rule: below 15 TPS or a tick over 250 ms. Right numbers for your servers? (pick: yes, change after a look
   in game)
3. Entity warning at 5,000: a guess, to be replaced by a measurement. (pick: ship it as a placeholder, say so in the
   settings text)
4. Chart not saved across restarts, spikes saved 200 / 30 days. (pick: yes)
5. Text sparkline first, real bars later if wanted. (pick: yes)
6. A `LAG_SPIKE` automation trigger and an admin warning: wanted now or later? (pick: later, after the death, chat and
   command triggers)
