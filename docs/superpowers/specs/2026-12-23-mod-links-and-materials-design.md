# Mod links and save versions (materials later)

Date: 2026-12-23, rewritten 2026-12-24 against ControlCore 0.22.2 (API 2.6.0). Status: **approved on 2026-12-24** by the
lead session, for the owner, with the Health addition below. Save versions, events, clashes and links are
built, but not seen in game: see `docs/in-game-checks.md`. This is step 3 of
`FRAMEWORK-PLAN.md`. Target: ControlCore 0.23.0, API 2.7.0, additions only.

Marks: **[owner]** is decided by the owner. **[call]** was a proposal and is now approved. **[test]** must be proven in game first.
Hytale facts come from reading the 0.8.3 server source. None of them has been run.

## Goal

Give the four mods, and other people's addons, one way to work together and one way to save safely.

- ControlCore is required by HelixCore, TechnicalCore and MultiversalTale. Those three are optional to each other
  **[owner, 15]**.
- Mods connect through ControlCore and directly to each other. A missing mod never breaks another **[owner, 18]**.
- The mods are engines first, so addons get the same tools we use **[owner, 20]**.

It fails if removing a mod stops the server or loses data, if an update can destroy a save, or if an admin cannot see
why something is off or which addon won.

## First version and later

| First version | Later, each with its own design |
|---|---|
| Announcing events | Elements and materials (last section) |
| Links, with the services they offer | Shared interfaces for radiation, build rights and similar |
| The addon clash rule and list | Admins picking the winner of a clash |
| Save versions | A Links page in the shared hub |

## What the code does today

- `ControlCoreEvents` only has `subscribe`. `DomainEventBus` can already deliver any `DomainEvent`, but `publish` is
  internal.
- `DomainEventBus` catches `RuntimeException` from a listener, but not `LinkageError`. That is the error a mod throws
  when it was built against another version of a class, so today such a listener would also break the publisher.
- No mod can offer a service to another. `ModPlatform` and `ModLookup` are internal.
- `ModCatalog` already knows every mod's version, state and whether a version range fits.
- Clashes: `SettingsRegistry` refuses the same id with another type. Actions, key actions and HUDs replace the old entry
  silently. HelixCore's `register` calls take no mod id, so they cannot tell who registered what.
- Saves: no file has a version number. `JsonFile` writes safely (temporary file, then swap), moves a damaged file aside
  and refuses to write over a file it could not open. It is internal, so HelixCore has its own `SafeFile` and
  `.broken` copies.
- HelixCore saves in two places: files (`groups.json`, `homes.json`, `bonds.json`, `flags.txt`, `uniques.tsv`,
  `constructs.tsv`) and text values in ControlCore's player data.
- Hytale refuses to start when two mods list each other, even as optional (`Mod.calculateLoadOrder`).
- A mod can find another's classes without listing it (`PluginBridgeClassLoader.loadClass0`). `BootEvent` is sent after
  every mod has started.

## Which way to connect [call]

If more than two mods could care, or a stranger's addon might, go through ControlCore. If the feature needs one
specific mod's own API, link directly.

| Example | Way |
|---|---|
| "An eclipse started" | ControlCore event |
| "How much radiation is this player getting?" | ControlCore service |
| A TechnicalCore suit that raises a HelixCore trait | Direct link |

## Events

```java
public interface ControlCoreEvents {
    <E extends DomainEvent> Subscription subscribe(Class<E> type, Consumer<? super E> listener); // exists
    <E extends DomainEvent> E publish(E event);                                                  // new
}
```

- An event several mods share lives in ControlCore, in the new package `net.ofatech.controlcore.api.event`, so
  listening never needs an optional mod's class. An event only one mod cares about stays in that mod. The first version
  adds no shared event types: each arrives with the feature that sends it.
- `publish` refuses ControlCore's own events, such as `SettingChanged`, with `IllegalArgumentException`. Otherwise a mod
  could fake a change that never happened.
- Listeners still run on the publisher's thread and must be quick. The bus now also catches `LinkageError`.

## Links

A link is one optional extra: "suits raise HelixCore traits". Everything that can fail between mods belongs to a link,
so there is one list, one switch and one failure rule.

```java
public interface LinksApi {                                    // api.links()
    Subscription register(Link link);                          // closing it stops and removes the link
    List<LinkStatus> list();
    <S, R> Optional<R> askFirst(Class<S> service, Function<? super S, ? extends R> question);
    <S, R> Answers<R> askAll(Class<S> service, Function<? super S, ? extends R> question);
}

public record Link(String id, Text name, Text description, List<Needs> needs, Consumer<LinkContext> start) {
    public record Needs(String modId, String versions) {}      // "OFATech:HelixCore", ">=0.2.0"
}

public interface LinkContext {                                 // everything here is undone when the link stops
    <E extends DomainEvent> void subscribe(Class<E> type, Consumer<? super E> listener);
    <S> void offer(Class<S> service, int priority, S provider);
    void run(Runnable work);                                   // runs it now, counting a failure against the link
    void onStop(Runnable cleanup);
}

public record LinkStatus(Link link, State state, Text reason) {
    public enum State { WAITING, ON, OFF_BY_ADMIN, MISSING_MOD, WRONG_VERSION, FAILED }
}

public record Answers<R>(List<R> values, List<String> failedLinks) {}
```

Example, inside TechnicalCore:

```java
api.links().register(new Link(
        "technicalcore:suit-traits",
        Text.key("technicalcore.links.suit_traits.name", "Suits raise traits"),
        Text.key("technicalcore.links.suit_traits.description", "Suits strengthen HelixCore traits."),
        List.of(new Link.Needs("OFATech:HelixCore", ">=0.2.0")),
        context -> new HelixSuitLink().start(context)));
```

### Starting and stopping

- The mod that gains the feature owns the link, in its own `platforms` package.
- HelixCore, TechnicalCore and MultiversalTale list only ControlCore in their manifests, never each other.
- Links wait for Hytale's `BootEvent`, then start in id order. One registered later starts at once.
- ControlCore checks the needed mods and versions first, from their manifests. The code that touches the other mod's
  classes sits behind `start`, so those classes load only after the check.
- Stopping closes the link's listeners and services, then runs its `onStop` work, last added first.
- Turning a mod off or on still needs a restart, as it does today. Replacing a mod's jar while the server runs is not
  supported.
- **[test]** Built this way before the test, by the owner's new order (all code first, then one big test). Test 2b of the plan: two mods that do not list each other start in either order and can call each other. If
  that fails, the order becomes HelixCore, TechnicalCore, MultiversalTale. The later mod lists the earlier one, and what
  the earlier one needs goes through services.

### Services

- A service is any Java interface, and its class is the key. Shared ones live in ControlCore. An addon can also use one
  from a mod it requires.
- `askFirst` uses the clash rule below. If the winner fails, the next one is asked. Empty means nobody answered, and the
  caller uses its own default.
- `askAll` returns every answer, and the caller combines them: radiation adds them up, build rights need every answer to
  be yes. `failedLinks` names links that failed or were switched off after failing. A safety question must treat those
  as a no.
- Providers run on the caller's thread, which can be any world's thread, so they must be quick and safe to call from
  several threads.

### Failures

- If `start` fails, what it had set up is undone and the link is off.
- Later, five failures in a row switch a link off **[call]**. Counted for each listener, each service and
  `run` on its own; one success sets that count back to zero.
- A needed mod that is unloaded stops the link, and it starts again when the mod is back. Hytale 0.8.3 has no event for it, so
  a task looks every 5 seconds.
- The first failure and the switch-off are logged with the cause. The ones between are not, so the log is not flooded.
- A link that failed tries again at the next restart, or when an admin turns its switch off and on.
- `RuntimeException` and `LinkageError` count as failures. Errors such as running out of memory are passed on.

### What admins see

- Every link is on by default **[call]**. Its switch is a normal ControlCore setting, `technicalcore:link-suit-traits`,
  edited by admins only. That gives it the Mod Settings row, `/cc-set`, History and the settings API without new code,
  and it works at once.
- The Health page gets a "Links between mods" section with each link's state and reason, and the clashes. The
  diagnostics report includes it. `/cc-links` prints the same list, for admins and the console.
- One log line per link at startup:

```
Link technicalcore:suit-traits (Suits raise traits): on
Link multiversaltale:rivals (Rivals on planets): off, OFATech:HelixCore is not installed
Link technicalcore:suit-traits (Suits raise traits): off, needs OFATech:HelixCore >=0.2.0, found 0.1.0
```

## Addon clashes

The rule, for all four mods:

1. An entry has an id, `modId:key`, and is taken as a whole. Two versions of it are never mixed.
2. The same mod registering an id again replaces its own entry. That is not a clash.
3. When two mods register the same id (upper and lower case are the same), the higher priority wins. The default is 0.
4. With equal priority, the mod whose id comes first in the alphabet wins.
5. Loading order never matters. The loser stays on the list and takes over if the winner is removed.
6. Admins see the entry, the winner, every loser and why.

```java
public interface ClashesApi {                                  // api.clashes()
    <T> AddonTable<T> table(String id, Text name);             // "helixcore:races", "Races"
    List<Clash> list();
    ClashesApi actingFor(PlayerId player);                     // the list: admins only
}

public interface AddonTable<T> {
    Subscription put(String modId, String entryId, int priority, T entry); // closing it takes the entry out
    Optional<T> find(String entryId);                          // the winner
    Map<String, T> all();                                      // the winners, by id
}

public record Clash(String tableId, Text tableName, String entryId, Contender winner, List<Contender> losers) {
    public record Contender(String modId, int priority) {}     // so every loser has its own reason
}
```

Clashes found while the server starts are logged once after `BootEvent`, later ones when they happen:

```
Clash in Races, entry vampires:lord: "Blood Addon" wins over "Night Addon" (same priority, first by mod id)
```

- A mod keeps its registry in an `AddonTable` and gets the rule, the log line and the admin list with it.
- The rule needs to know who registers. HelixCore's `register` calls need a version that also takes the mod id and a
  priority. The old ones can keep working and use the part before `:` as the owner.
- ControlCore's own registries keep their behaviour in this version. Their ids start with the owner's mod id.

## Save versions

One number per saved thing, not one per mod: groups can change without touching homes.

```java
public interface SavesApi {                                    // api.saves()
    Save file(String modId, Path file, SaveFormat format);
    Save player(PlayerId player, String modId, String key, SaveFormat format);
    List<ProtectedSave> protectedSaves();                      // not being written, and why
    List<SaveCopy> copies();                                   // made before upgrades
    Result<Void> deleteCopy(String copyId);
    SavesApi actingFor(PlayerId player);                       // the last three calls: admins only
}

public record ProtectedSave(String modId, String save, Set<PlayerId> players, Save.State state, Text reason) {}
public record SaveCopy(String id, String modId, String save, int version, Set<PlayerId> players) {}

public final class SaveFormat {
    public static SaveFormat version(int current);             // 1 or higher
    public SaveFormat upgrade(int from, UnaryOperator<String> step); // turns version "from" into "from + 1"
}

public interface Save {
    Optional<String> read();                                   // JSON in the current version; empty if none or unusable
    Result<Void> write(String json);
    State state();                                             // reads first if nothing was read yet

    enum State { EMPTY, CURRENT, UPGRADED, NEWER, DAMAGED, UPGRADE_FAILED, UNREADABLE }
}
```

Example, HelixCore's groups:

```java
SaveFormat format = SaveFormat.version(2)
        .upgrade(0, old -> old)                                // today's file, unchanged
        .upgrade(1, GroupUpgrades::addJoinTimes);
Save groups = api.saves().file("helixcore", getDataDirectory().resolve("groups.json"), format);
```

- **On disk:** `{"saveVersion": 2, "data": ...}`. Anything without those two fields is version 0, so every save that
  exists today can be read. Step 0 receives the old text as it was, so `flags.txt` and the `.tsv` files can move to
  JSON through it.
- **Text, not objects:** each mod keeps its own classes and its own Gson. ControlCore handles only the wrapper.
- `SaveFormat` refuses a missing step from version 1 up when it is first used, so a gap shows up in a unit test. Step 0 is
  only for saves that existed before this system. Without it, a file with no version is protected, not guessed at.

| What is found | What happens |
|---|---|
| Older version | All steps run in memory. Then the original is copied (`groups.json.v1` next to the file, or a separate player value), and only then is the result written, in one go. If the copy fails, nothing is upgraded |
| A step fails | The original is not touched. Nothing is saved over it. The log names the mod, the save and the step |
| Newer version (the mod was downgraded) | Not read and never written over. The log says which version is needed |
| Damaged | Kept under another name, then the feature starts empty, as `JsonFile` does today |
| Cannot be opened | Not touched, not written until a restart, as today |

- `write` returns an error, `Saves.Protected`, when the save is newer, could not be upgraded or could not be opened. The
  feature can still run, but the player should be told that nothing is being kept.
- One copy is kept per old version. They are never deleted automatically **[call]**.
- A player's value is upgraded when it is first read, so a big server does not upgrade everyone at once.
- `removeAll` for a player also erases the copies. They are kept apart from the mod's own values, so
  `playerData().keys()` does not list them.
- If `players.json` itself cannot be opened, every player save counts as unreadable. Today those writes are lost silently.
- **ControlCore's own files** use the same code, but stay as they are until one of them first changes shape. Wrapping
  them now would make them unreadable to 0.22.2 for no gain. The protection against downgrades works from 0.23.0 on;
  0.22.2 and older cannot know about it.
- **A mod that is removed:** its data is never deleted. An unknown id inside a save is kept as it was and reported once.
  That part is each mod's job, because only it can read its data.

### What admins see

The Health page gets a "Saves" section, for admins like the rest of the page:

- **Not being saved:** one line per protected save, with the mod, the save and the reason (newer, upgrade failed,
  unreadable). ControlCore's own files are listed too when they cannot be opened.
- **Copies made before upgrades:** one line per copy with a Delete button that must be pressed twice.
- Player saves with the same mod, name and version share one line with the number of players, and one delete. A big server
  would otherwise get thousands of lines. The API lists the players.
- Only saves a mod has opened since the server started are known. A player's save appears once it has been read. Player
  copies are always listed, because they are in ControlCore's own data.
- `/cc-saves` prints the same list, and `/cc-save-copy-delete <copy> confirm` deletes a copy. The diagnostics report
  includes the section.

## What the other mods must do

For the leader to pass on. Nothing here is edited from ControlCore.

| Mod | Change |
|---|---|
| HelixCore | Require ControlCore 0.23.0 and API 2.7.0. Move its six files and its player values to `saves()` (step 4). Add a mod id and priority to its `register` calls and keep them in `AddonTable` |
| TechnicalCore, MultiversalTale | List only ControlCore. Use links, `saves()` and `AddonTable` from the first line of code |

## Rights

- The API acts with full rights, like the rest of ControlCore. A link's switch goes through the settings API, which
  already has `actingFor(player)`.
- The link and clash lists are for admins, like the Health page. `HealthApi.actingFor(player)` already checks that.
- Mod ids are trusted: any mod can pass another's, as with player data today.

## Build order

1. Test 2b, with two throwaway mods. Now part of the big test at the end.
2. Save versions, with `JsonFile` moved onto the shared code.
3. `publish`, and the bus catching `LinkageError`.
4. Clash tables.
5. Links and services, the settings, the Health section, `/cc-links`, all three languages, `docs/parity.md`.

HelixCore can start its save fixes after step 2, against a local build.

## Tests

- **Saves:** version 0 in JSON and plain text; several steps in a row; a step that throws; a missing step; a newer
  version is never written over; a copy that cannot be made; a damaged file; the same cases for player values.
- **Links:** missing mod; wrong version; a start that throws an exception or a `LinkageError`, with everything undone;
  four failures then a success; five in a row; off and on again; one link failing while the others run.
- **Services:** none; one; several; the winner fails and the next answers; `failedLinks` filled in.
- **Clashes:** every registration order gives the same winner; the winner removed; the same mod twice.
- **Events:** ControlCore's own events are refused; a listener with a `LinkageError` does not stop the rest.
- **On a server, after the owner allows it:** ControlCore alone, with each mod, with all of them; a mod removed and put
  back with its data still there.

## Owner decisions

All seven were approved as recommended on 2026-12-24.

1. **Release order.** The hub design also claims 0.23.0 and API 2.7.0. Recommendation: links and save versions take them,
   as in the plan's build order, and the hub becomes 0.24.0 and API 2.8.0.
2. **Materials.** Recommendation: a later stage. None of the first TechnicalCore blocks needs them, and the source for the
   element values is not cleared for shipping yet.
3. **Clash rule.** Recommendation: priority, then mod id in alphabetical order, with both names shown. Admins picking a
   winner by hand comes later, once real addons clash.
4. **Links on or off at first.** Recommendation: on, each with its own admin switch.
5. **When a failing link switches off.** Recommendation: after five failures in a row, until a restart or until an admin
   turns it off and on.
6. **A save that is newer than the mod, or that cannot be upgraded.** Recommendation: never write over it. The feature
   starts empty and keeps nothing until the right version is installed.
7. **Copies made before an upgrade.** Recommendation: keep them until an admin deletes them.

## Later stage: elements and materials

Replaced by `2026-12-24-materials-design.md`.

Kept from the first draft so nothing is lost. It gets its own design. It should come before TechnicalCore's item and
liquid lines and before any recipe that two mods share.

- **Three layers.** Elements: all 118, as data only **[owner, 17]**. Materials: made from elements, such as water, steel
  and fuels. Forms: the real items, ores and liquids, which exist only when a mod provides them.
- **Values** come from real scientific sources. One we cannot source is marked unknown, never zero and never invented
  **[owner, 21]**. Admins can change them in config, and addons can add to them.
- **Source problem.** The draft used PubChem's table. `research/science/SOURCE-TERMS.md` now says it is not cleared for
  shipping, because part of it may be under a licence that forbids changes and commercial use. Each value must be
  sourced again from a cleared source.
- **Hytale's own** metals and liquids are used as they are. The fantasy metals go in a separate group with no atomic
  number **[call]**.
- **Who defines what [call]:** ControlCore, the basics more than one mod needs. TechnicalCore, alloys, refined fuels and
  waste. MultiversalTale, moon dust and meteorite metal. HelixCore, power crystals and blood.
- **Same material, different mods.** Machines ask for a material and form, not an item, so any tagged titanium bar works.
  Hytale's recipes accept an item tag (`MaterialQuantity`, `ItemTag`) **[test]**. The iron bar is not tagged as iron, so
  our list adds that link and leaves Hytale's files alone. Items players already hold are never converted.
- **Output [call]:** when several mods provide the same thing, the admin's choice is used, else Hytale's, then ours, then
  the others by mod id.
- **Two mods defining one material** follow the clash rule above. This replaces the draft's "the first one stays", which
  depended on loading order.
- **Radiation** is the worked example that the links are enough: MultiversalTale and TechnicalCore offer a radiation
  service, ControlCore's `askAll` collects the answers, and HelixCore applies the total by race. Who applies it when
  HelixCore is missing is decided in the radiation design.
