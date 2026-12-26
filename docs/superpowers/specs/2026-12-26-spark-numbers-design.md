# Reading Spark's numbers: design (CC-123, no code)

Status: design only, 2026-12-26. Owner's answers needed on the picks marked **[call]**. Nothing built; no Spark jar was
opened and nothing was run.

## 1. What Spark offers on Hytale (web research, 2026-12-26)

- Spark exists for Hytale: a CurseForge project by its author "Iucko", a jar in the mods folder, no dependencies. Its page
  shows 22.8K downloads, last update 10 Dec 2026. Earlier files were tagged for Hytale Update 6 and Update 7, so it follows
  Hytale updates, and a build for an older update may not load on a newer one. **Unverified:** which build fits the Hytale
  0.8.3 this repo builds against.
- Its features: sampling CPU profiler, heap summary and dump, GC monitor, server health (TPS, tick duration, CPU, memory,
  disk), a tick monitor that reports a tick over a set length. Commands `/spark profiler start|stop|open`, `/spark tps`,
  `/spark health`, each with permission `spark.<subcommand>`.
- **The Developer API** (spark's own documentation, written for the common code, not for Hytale): package
  `me.lucko.spark.api`, main type `Spark`, got through `SparkProvider.get()` (throws `IllegalStateException` if Spark is not
  loaded yet). The two sections I read offer `tps()` (average TPS over 5 s, 10 s, 1 m, 5 m, 15 m; **null** on a platform
  with no tick loop) and an MSPT statistic (tick duration with mean and percentiles). Spark also measures CPU, GC and
  ping inside; whether the public API gives them was **not checked**.
- **Unverified for Hytale:** that the Hytale build ships this API package, that `SparkProvider` is filled on Hytale, and
  that `tps()` is not null there. The Hytale file's page and the guides I found only talk about the commands. It needs one
  look inside the jar (a `javap` of the API classes) and one game run before anything is built.
- Spark is GPLv3. ControlCore must **not link its classes at build time** into its own jar; use reflection or a
  separate optional class that only loads when Spark is there (ControlCore's `ModPlatform` and `Link` pattern for other
  mods already isolates this). **[call]** my pick: reflection-free `Link`, in its own class, no Spark jar in `build.gradle`.
  A licence question for the owner, not decided here.

## 2. What ControlCore does today

It reads Hytale's own numbers: `World.getTps()` (the tick rate the world is set to), `getBufferedTickLengthMetricSet()`
for the measured tick length (`HytaleServerHealth.tickMillis`, nearest to 10 seconds), shown on the Health screen, read by
slowdown protection and by the automation TPS rule. These work without Spark and are the source of truth.

## 3. What reading Spark would add (pick)

Only what Hytale's own numbers do not give: tick length **percentiles** (the slowest ticks) and CPU/memory of the process
over 1 and 5 minutes. TPS itself is not needed from Spark: ControlCore already has it, and a second TPS that differs
would confuse admins.

**Pick:** a `Link` named `spark-numbers` (the existing links switch, on by default, shown in Links and `/cc-links`),
needing mod `Spark` (the id as in its manifest, **not checked**). When present and the API answers:

- Health screen: one extra line per world "Slowest ticks (Spark): 95th 41 ms" and the process CPU/memory line, labelled
  with the source ("from Spark"). Admin only, like Health.
- Slowdown protection and the TPS rule **keep using Hytale's numbers**. Spark is shown, never acted on. **[call]**
  (a second source would make the lowering flap if the two disagree).
- Read at most once per 10 seconds, with the call wrapped: any exception or null means "no Spark numbers", logged once.
  Called off the server thread? Spark's statistics are cheap reads, but **not checked**; call from the scheduler's
  background turn, never inside a tick.

## 4. Behaviour without Spark

Nothing changes. The link shows "off: Spark not installed" in `/cc-links` (as every link does), the Health screen has no
Spark lines, no error, no log line beyond the one the links already print. A Spark that is installed but too old for
this server (fails to load, or `SparkProvider.get()` throws) is the same: link off, reason shown, once logged.

## 5. Surface

No new command and no new setting beyond the link's automatic switch. API: none in v1 (Health already has a read API;
add optional fields to it only with the next minor, `HealthApi`, with `actingFor`). Three languages for the two labels.

## 6. Tests and in-game rows

A fake Spark behind the link's own interface: present, absent, throws, returns null, slow (never blocks the Health read);
no Spark line for a non-admin. Break check: reading from the tick thread. In-game: install Spark, open Health; remove it,
reopen; install an older Spark build and confirm the reason text.

## 7. Owner choices

1. Show Spark's extra numbers only; keep Hytale's numbers for all decisions. **[call]**
2. A `Link`, no compile-time dependency on Spark (GPLv3). **[call]**
3. First check (jar look and one run) that Hytale's Spark actually fills `SparkProvider` and `tps()`; if not, drop this item.
