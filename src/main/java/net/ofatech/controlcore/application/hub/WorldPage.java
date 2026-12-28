package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.ofatech.controlcore.application.world.SpawnService;
import net.ofatech.controlcore.application.world.TimeService;
import net.ofatech.controlcore.application.world.WarpService;
import net.ofatech.controlcore.application.world.WeatherService;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.ports.game.WorldTimes;
import net.ofatech.controlcore.domain.ports.game.WorldWeathers;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Hytale's own warps, spawn, time and weather for one open panel. Nothing is kept here: Hytale holds the data and
 * decides, through its commands' permissions, who may. Only the warps and the spawn are on it so far.
 */
final class WorldPage {

    private static final int NAME_LENGTH = WarpService.MAX_NAME;
    private static final int SEARCH_LENGTH = 40;
    private static final int MOST = 30;
    private static final int HOUR_LENGTH = 12;

    private final PlayerId player;
    private final WarpService warps;
    private final SpawnService spawn;
    private final TimeService time;
    private final WeatherService weather;
    private final Messenger messenger;
    private final Log log;
    private final Translator tr;
    private String search = "";
    private String warpName = "";
    private String spawnWorld = "";
    private String spawnPlayer = "";
    private String timeWorld = "";
    private String timeHour = "";
    private String weatherWorld = "";
    private String weatherType = "";
    /** What the last press of Set weather or Let it change again asked about; the same press again does it. */
    private String weatherAsked = "";
    /** What the last press of Set spawn here asked about; the same press again does it. */
    private String asked = "";

    WorldPage(
            PlayerId player,
            WarpService warps,
            SpawnService spawn,
            TimeService time,
            WeatherService weather,
            Messenger messenger,
            Log log,
            Translator tr) {
        this.weather = weather;
        this.player = player;
        this.warps = warps;
        this.spawn = spawn;
        this.time = time;
        this.messenger = messenger;
        this.log = log;
        this.tr = tr;
    }

    /** Whether Hytale lets this player use at least one of its warp, spawn or time commands. Asked every time. */
    boolean mayOpen() {
        Optional<PlayerId> who = Optional.of(player);
        return warps.mayOpen(who) || spawn.mayOpen(who) || time.mayOpen(who) || weather.mayOpen(who);
    }

    HomePage.Shown read() {
        Map<String, Function<HubClick, HubReply>> actions = new HashMap<>();
        List<HubElement> elements = new ArrayList<>();
        Optional<PlayerId> who = Optional.of(player);
        if (warps.mayOpen(who)) {
            warps(elements, actions, who);
        }
        if (spawn.mayOpen(who)) {
            spawn(elements, actions, who);
        }
        if (time.mayOpen(who)) {
            time(elements, actions, who);
        }
        if (weather.mayOpen(who)) {
            weather(elements, actions, who);
        }
        return new HomePage.Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(actions.get(click.elementId()))
                        .map(action -> action.apply(click))
                        .orElseGet(HubReply::none));
    }

    private void warps(
            List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions, Optional<PlayerId> who) {
        elements.add(HubElement.Heading.of("warps", Text.key("controlcore.world.warps", "Warps")));
        boolean list = warps.mayList(who);
        boolean go = warps.mayGo(who);
        boolean remove = warps.mayRemove(who);
        List<Warps.Warp> all = warps.list(who);
        if (list) {
            elements.add(new HubElement.Field(
                    "warp-search",
                    Text.key("controlcore.world.search", "Search by name"),
                    search,
                    SEARCH_LENGTH,
                    Optional.of(Text.key("controlcore.hub.search_button", "Search"))));
            actions.put("warp-search", click -> {
                search = click.value().orElse("").strip();
                return HubReply.none();
            });
            String wanted = search.toLowerCase(Locale.ROOT);
            List<Warps.Warp> shown = all.stream()
                    .filter(warp -> warp.id().toLowerCase(Locale.ROOT).contains(wanted))
                    .toList();
            if (shown.isEmpty()) {
                elements.add(HubElement.Empty.of("warps-none", Text.key("controlcore.world.none", "No warps.")));
            } else {
                if (shown.size() > MOST) {
                    elements.add(HubElement.Paragraph.of(
                            "warps-more",
                            Text.key("controlcore.world.more", "Showing {shown} of {all}. Search to find the others.")
                                    .with("shown", MOST)
                                    .with("all", shown.size())));
                }
                elements.add(grid(shown.subList(0, Math.min(MOST, shown.size())), go, remove, actions));
            }
        }
        if (warps.maySet(who)) {
            setHere(elements, actions, all);
        }
    }

    private void spawn(
            List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions, Optional<PlayerId> who) {
        elements.add(HubElement.Heading.of("spawn", Text.key("controlcore.world.spawn", "Spawn")));
        List<Spawns.Spawn> worlds = spawn.list(who);
        Optional<String> own = spawn.worldOf(player);
        Map<String, Text> options = new LinkedHashMap<>();
        own.flatMap(name -> worlds.stream().filter(w -> w.world().equals(name)).findFirst())
                .ifPresent(w -> options.put(w.world(), Text.of(w.world())));
        worlds.forEach(w -> options.putIfAbsent(w.world(), Text.of(w.world())));
        String chosen = options.containsKey(spawnWorld)
                ? spawnWorld
                : options.keySet().stream().findFirst().orElse("");
        if (!options.isEmpty()) {
            elements.add(HubElement.Dropdown.of(
                    "spawn-world", Text.key("controlcore.world.spawn_world", "World"), chosen, options));
            actions.put("spawn-world", click -> {
                spawnWorld = click.value().orElse("");
                asked = "";
                return HubReply.none();
            });
            worlds.stream()
                    .filter(w -> w.world().equals(chosen))
                    .findFirst()
                    .ifPresent(w -> elements.add(HubElement.Fact.of(
                            "spawn-where",
                            Text.key("controlcore.world.spawn_where", "Spawn now"),
                            Text.of(w.where()))));
        }
        boolean send = spawn.maySend(who);
        Map<String, Text> people = new LinkedHashMap<>();
        if (send) {
            spawn.sendable(player).forEach(info -> people.put(info.id().value().toString(), Text.of(info.name())));
            String picked = people.containsKey(spawnPlayer)
                    ? spawnPlayer
                    : people.keySet().stream().findFirst().orElse("");
            elements.add(HubElement.Dropdown.of(
                    "spawn-player", Text.key("controlcore.world.spawn_player", "Player to send"), picked, people));
            actions.put("spawn-player", click -> {
                spawnPlayer = click.value().orElse("");
                return HubReply.none();
            });
        }
        List<HubButton> buttons = new ArrayList<>();
        if (spawn.mayGo(who)) {
            buttons.add(HubButton.of("spawn-go", Text.key("controlcore.world.spawn_go", "Go to spawn")));
            actions.put("spawn-go", click -> {
                asked = "";
                return laterSpawn(
                        spawn.go(who, player, chosen), world -> tr.t("controlcore.world.spawn_went", "world", world));
            });
        }
        if (send) {
            buttons.add(HubButton.of("spawn-send", Text.key("controlcore.world.spawn_send", "Send to spawn")));
            actions.put("spawn-send", click -> {
                asked = "";
                String target = people.keySet().stream()
                        .filter(id -> id.equals(spawnPlayer))
                        .findFirst()
                        .orElse(people.keySet().stream().findFirst().orElse(""));
                if (target.isEmpty()) {
                    return HubReply.refused(Text.of(tr.t("controlcore.world.spawn_pick")));
                }
                PlayerId who2 = PlayerId.of(UUID.fromString(target));
                String name = people.get(target).fallback();
                return laterSpawn(
                        spawn.go(who, who2, chosen),
                        world -> tr.t("controlcore.world.spawn_sent", "player", name, "world", world));
            });
        }
        if (spawn.maySet(who)) {
            // Not marked dangerous: the hub's own second press does not say that this sets the world the player is in.
            buttons.add(HubButton.of("spawn-set", Text.key("controlcore.world.spawn_set", "Set spawn here")));
            actions.put("spawn-set", click -> {
                String here = spawn.worldOf(player).orElse(chosen);
                if (!asked.equals("set:" + here)) {
                    asked = "set:" + here;
                    return HubReply.refused(Text.of(tr.t("controlcore.world.spawn_ask_set", "world", here)));
                }
                asked = "";
                return laterSpawn(
                        spawn.set(who, player), world -> tr.t("controlcore.world.spawn_was_set", "world", world));
            });
        }
        if (spawn.mayReset(who)) {
            buttons.add(HubButton.of("spawn-reset", Text.key("controlcore.world.spawn_reset", "Back to default"))
                    .dangerous());
            // The hub asks for a second press of a dangerous button itself.
            actions.put("spawn-reset", click -> {
                asked = "";
                return laterSpawn(
                        spawn.reset(who, chosen), world -> tr.t("controlcore.world.spawn_was_reset", "world", world));
            });
        }
        if (!buttons.isEmpty()) {
            elements.add(HubElement.Buttons.of("spawn-buttons", buttons.toArray(HubButton[]::new)));
        }
    }

    private void time(
            List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions, Optional<PlayerId> who) {
        elements.add(HubElement.Heading.of("time", Text.key("controlcore.world.time", "Time")));
        List<WorldTimes.Clock> worlds = time.list(who);
        Optional<String> own = spawn.worldOf(player);
        Map<String, Text> options = new LinkedHashMap<>();
        own.flatMap(name -> worlds.stream().filter(w -> w.world().equals(name)).findFirst())
                .ifPresent(w -> options.put(w.world(), Text.of(w.world())));
        worlds.forEach(w -> options.putIfAbsent(w.world(), Text.of(w.world())));
        String chosen = options.containsKey(timeWorld)
                ? timeWorld
                : options.keySet().stream().findFirst().orElse("");
        if (!options.isEmpty()) {
            elements.add(HubElement.Dropdown.of(
                    "time-world", Text.key("controlcore.world.time_world", "World"), chosen, options));
            actions.put("time-world", click -> {
                timeWorld = click.value().orElse("");
                return HubReply.none();
            });
        }
        Optional<WorldTimes.Clock> clock =
                worlds.stream().filter(w -> w.world().equals(chosen)).findFirst();
        clock.ifPresent(w -> elements.add(HubElement.Fact.of(
                "time-now",
                Text.key("controlcore.world.time_now", "Time now"),
                Text.of(tr.t(
                        w.paused() ? "controlcore.history.value.time_paused" : "controlcore.history.value.time",
                        "time",
                        w.at(),
                        "day",
                        String.valueOf(w.day()))))));
        List<String> keepers = time.keepers(chosen);
        Optional<Text> kept = keepers.isEmpty()
                ? Optional.empty()
                : Optional.of(Text.of(
                        tr.t("controlcore.world.time_kept", "mod", String.join(", ", keepers), "world", chosen)));
        kept.ifPresent(text -> elements.add(HubElement.Paragraph.of("time-kept", text)));
        List<HubButton> buttons = new ArrayList<>();
        if (time.mayHour(who)) {
            elements.add(HubElement.Field.of(
                    "time-hour", Text.key("controlcore.world.time_hour", "Hour (0 to 24)"), timeHour, HOUR_LENGTH));
            actions.put("time-hour", click -> {
                timeHour = click.value().orElse("").strip();
                return HubReply.none();
            });
            buttons.add(grey(HubButton.of("time-set", Text.key("controlcore.world.time_set", "Set time")), kept));
            actions.put(
                    "time-set",
                    click -> laterTime(time.setHour(who, chosen, hour(timeHour)), "controlcore.world.time_was_set"));
        }
        for (WorldTimes.Period period : WorldTimes.Period.values()) {
            if (time.mayPeriod(who, period)) {
                String id = "time-" + period.name().toLowerCase(Locale.ROOT);
                Text label = switch (period) {
                    case DAWN -> Text.key("controlcore.world.time_dawn", "Dawn");
                    case MIDDAY -> Text.key("controlcore.world.time_midday", "Midday");
                    case DUSK -> Text.key("controlcore.world.time_dusk", "Dusk");
                    case MIDNIGHT -> Text.key("controlcore.world.time_midnight", "Midnight");
                };
                buttons.add(grey(HubButton.of(id, label), kept));
                actions.put(
                        id, click -> laterTime(time.setPeriod(who, chosen, period), "controlcore.world.time_was_set"));
            }
        }
        if (time.mayPause(who)) {
            boolean paused = clock.map(WorldTimes.Clock::paused).orElse(false);
            buttons.add(grey(
                    HubButton.of(
                            "time-pause",
                            paused
                                    ? Text.key("controlcore.world.time_resume", "Resume")
                                    : Text.key("controlcore.world.time_pause", "Pause")),
                    kept));
            actions.put(
                    "time-pause",
                    click -> laterTime(
                            time.setPaused(who, chosen, !paused),
                            paused ? "controlcore.world.time_was_resumed" : "controlcore.world.time_was_paused"));
        }
        if (!buttons.isEmpty()) {
            elements.add(HubElement.Buttons.of("time-buttons", buttons.toArray(HubButton[]::new)));
        }
    }

    private void weather(
            List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions, Optional<PlayerId> who) {
        elements.add(HubElement.Heading.of("weather", Text.key("controlcore.world.weather", "Weather")));
        List<WorldWeathers.Sky> worlds = weather.list(who);
        Optional<String> own = spawn.worldOf(player);
        Map<String, Text> options = new LinkedHashMap<>();
        own.flatMap(name -> worlds.stream().filter(w -> w.world().equals(name)).findFirst())
                .ifPresent(w -> options.put(w.world(), Text.of(w.world())));
        worlds.forEach(w -> options.putIfAbsent(w.world(), Text.of(w.world())));
        String chosen = options.containsKey(weatherWorld)
                ? weatherWorld
                : options.keySet().stream().findFirst().orElse("");
        if (!options.isEmpty()) {
            elements.add(HubElement.Dropdown.of(
                    "weather-world", Text.key("controlcore.world.weather_world", "World"), chosen, options));
            actions.put("weather-world", click -> {
                weatherWorld = click.value().orElse("");
                weatherAsked = "";
                return HubReply.none();
            });
        }
        worlds.stream().filter(w -> w.world().equals(chosen)).findFirst().ifPresent(sky -> {
            elements.add(HubElement.Fact.of(
                    "weather-now",
                    Text.key("controlcore.world.weather_now", "Weather now"),
                    sky.forced().isEmpty()
                            ? Text.key("controlcore.world.weather_normal", "Changes by itself")
                            : Text.of(sky.forced())));
            if (!sky.saved().isEmpty()) {
                elements.add(HubElement.Fact.of(
                        "weather-saved",
                        Text.key("controlcore.world.weather_saved", "Saved in this world"),
                        Text.of(sky.saved())));
            }
        });
        List<String> types = weather.types(who);
        boolean set = weather.maySet(who) && !types.isEmpty();
        Map<String, Text> kinds = new LinkedHashMap<>();
        types.forEach(id -> kinds.put(id, Text.of(id)));
        String type = kinds.containsKey(weatherType)
                ? weatherType
                : kinds.keySet().stream().findFirst().orElse("");
        List<HubButton> buttons = new ArrayList<>();
        if (set) {
            elements.add(HubElement.Dropdown.of(
                    "weather-type", Text.key("controlcore.world.weather_type", "Weather to set"), type, kinds));
            actions.put("weather-type", click -> {
                weatherType = click.value().orElse("");
                return HubReply.none();
            });
            buttons.add(HubButton.of("weather-set", Text.key("controlcore.world.weather_set", "Set weather")));
            actions.put("weather-set", click -> {
                String key = "set:" + chosen + ":" + type;
                Optional<HubReply> ask = askBeforeReplacing(
                        who,
                        chosen,
                        key,
                        sky -> {
                            boolean same =
                                    sky.forced().equals(type) && sky.saved().equals(type);
                            return same ? Optional.<String>empty() : Optional.of(sky.saved());
                        },
                        saved -> tr.t(
                                "controlcore.world.weather_ask_set", "world", chosen, "saved", saved, "weather", type));
                return ask.orElseGet(
                        () -> laterWeather(weather.set(who, chosen, type), "controlcore.world.weather_was_set"));
            });
        }
        if (weather.mayClear(who)) {
            buttons.add(
                    HubButton.of("weather-clear", Text.key("controlcore.world.weather_clear", "Let it change again")));
            actions.put("weather-clear", click -> {
                String key = "clear:" + chosen;
                Optional<HubReply> ask = askBeforeReplacing(
                        who,
                        chosen,
                        key,
                        sky -> Optional.of(sky.saved()),
                        saved -> tr.t("controlcore.world.weather_ask_clear", "world", chosen, "saved", saved));
                return ask.orElseGet(
                        () -> laterWeather(weather.clear(who, chosen), "controlcore.world.weather_was_cleared"));
            });
        }
        if (!buttons.isEmpty()) {
            elements.add(HubElement.Buttons.of("weather-buttons", buttons.toArray(HubButton[]::new)));
        }
    }

    /**
     * A world's own saved weather is replaced by a set and cleared by a clear, which Hytale's call does without asking.
     * The first press names the saved weather; the same press again does it. Nothing is asked when the press is refused
     * (the call says why), when nothing is saved, or when the press would change nothing.
     */
    private Optional<HubReply> askBeforeReplacing(
            Optional<PlayerId> who,
            String world,
            String key,
            Function<WorldWeathers.Sky, Optional<String>> losing,
            Function<String, String> question) {
        Optional<String> saved = weather.list(who).stream()
                .filter(sky -> sky.world().equals(world))
                .findFirst()
                .flatMap(losing)
                .filter(text -> !text.isEmpty());
        if (saved.isEmpty()) {
            weatherAsked = "";
            return Optional.empty();
        }
        String asked = key + ":" + saved.get();
        if (weatherAsked.equals(asked)) {
            weatherAsked = "";
            return Optional.empty();
        }
        weatherAsked = asked;
        return Optional.of(HubReply.refused(Text.of(question.apply(saved.get()))));
    }

    private HubReply laterWeather(CompletableFuture<Result<String>> started, String done) {
        CompletableFuture<Result<String>> work = started.exceptionally(failure -> {
            log.error("A weather action failed", Failures.withoutText(failure));
            return Result.failure(net.ofatech.controlcore.domain.result.Error.failure(
                    "Weather.Failed",
                    Text.key(
                            "controlcore.errors.weather.failed", "That didn't work. The server log has the details.")));
        });
        if (work.isDone()) {
            return work.join()
                    .fold(
                            world -> HubReply.of(Text.of(tr.t(done, "world", world))),
                            error -> HubReply.refused(Text.of(tr.error(error))));
        }
        work.thenAccept(result -> messenger.send(player, result.fold(world -> tr.t(done, "world", world), tr::error)));
        return HubReply.none();
    }

    private static HubButton grey(HubButton button, Optional<Text> kept) {
        return kept.map(button::unavailable).orElse(button);
    }

    /** A number with a point or a comma; anything else is not one, and the service refuses it as a bad hour. */
    private static double hour(String text) {
        return text.matches("\\d{1,3}([.,]\\d{0,6})?") ? Double.parseDouble(text.replace(',', '.')) : Double.NaN;
    }

    private HubReply laterTime(CompletableFuture<Result<String>> started, String done) {
        CompletableFuture<Result<String>> work = started.exceptionally(failure -> {
            log.error("A time action failed", Failures.withoutText(failure));
            return Result.failure(net.ofatech.controlcore.domain.result.Error.failure(
                    "Time.Failed",
                    Text.key("controlcore.errors.time.failed", "That didn't work. The server log has the details.")));
        });
        if (work.isDone()) {
            return work.join()
                    .fold(
                            world -> HubReply.of(Text.of(tr.t(done, "world", world))),
                            error -> HubReply.refused(Text.of(tr.error(error))));
        }
        work.thenAccept(result -> messenger.send(player, result.fold(world -> tr.t(done, "world", world), tr::error)));
        return HubReply.none();
    }

    /** As {@link #later}, for the spawn texts, which name a world rather than a warp. */
    private HubReply laterSpawn(CompletableFuture<Result<String>> started, Function<String, String> done) {
        CompletableFuture<Result<String>> work = started.exceptionally(failure -> {
            log.error("A spawn action failed", Failures.withoutText(failure));
            return Result.failure(net.ofatech.controlcore.domain.result.Error.failure(
                    "Spawn.Failed",
                    Text.key("controlcore.errors.spawn.failed", "That didn't work. The server log has the details.")));
        });
        if (work.isDone()) {
            return work.join()
                    .fold(
                            world -> HubReply.of(Text.of(done.apply(world))),
                            error -> HubReply.refused(Text.of(tr.error(error))));
        }
        work.thenAccept(result -> messenger.send(player, result.fold(done, tr::error)));
        return HubReply.none();
    }

    private CardGrid grid(
            List<Warps.Warp> shown, boolean go, boolean remove, Map<String, Function<HubClick, HubReply>> actions) {
        List<Card> cards = new ArrayList<>();
        Map<String, List<HubElement>> details = new LinkedHashMap<>();
        for (Warps.Warp warp : shown) {
            String id = "warp:" + warp.id();
            cards.add(Card.of(id, Text.of(warp.id()), Text.of(warp.where())));
            List<HubElement> about = new ArrayList<>();
            about.add(HubElement.Heading.of("name:" + id, Text.of(warp.id())));
            about.add(HubElement.Fact.of(
                    "where:" + id, Text.key("controlcore.world.where", "Where"), Text.of(warp.where())));
            about.add(HubElement.Fact.of(
                    "creator:" + id, Text.key("controlcore.world.creator", "Set by"), Text.of(warp.creator())));
            List<HubButton> buttons = new ArrayList<>();
            if (go) {
                buttons.add(HubButton.of("go:" + warp.id(), Text.key("controlcore.world.go", "Go")));
                actions.put(
                        "go:" + warp.id(),
                        click -> later(warps.go(Optional.of(player), player, warp.id()), "controlcore.world.went"));
            }
            if (remove) {
                buttons.add(HubButton.of("remove:" + warp.id(), Text.key("controlcore.world.remove", "Remove"))
                        .dangerous());
                actions.put(
                        "remove:" + warp.id(),
                        click -> later(warps.remove(Optional.of(player), warp.id()), "controlcore.world.removed"));
            }
            if (!buttons.isEmpty()) {
                about.add(HubElement.Buttons.of("buttons:" + id, buttons.toArray(HubButton[]::new)));
            }
            details.put(id, about);
        }
        return CardGrid.of("warp-list", cards).withDetails(details);
    }

    private void setHere(
            List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions, List<Warps.Warp> all) {
        elements.add(HubElement.Field.of(
                "warp-name", Text.key("controlcore.world.name", "Name of the new warp"), warpName, NAME_LENGTH));
        actions.put("warp-name", click -> {
            warpName = click.value().orElse("").strip();
            return HubReply.none();
        });
        // Setting a name that is taken overwrites without asking in Hytale's call, so the button asks first.
        Optional<Warps.Warp> taken = all.stream()
                .filter(warp -> warp.id().equalsIgnoreCase(warpName))
                .findFirst();
        // A separate id, so a press on Set here can never count as the second press of a replace.
        String button = taken.isPresent() ? "warp-replace" : "warp-set";
        HubButton set = taken.isPresent()
                ? HubButton.of(
                                button,
                                Text.key("controlcore.world.replace", "Replace the warp {warp} with here")
                                        .with("warp", taken.get().id()))
                        .dangerous()
                : HubButton.of(button, Text.key("controlcore.world.set", "Set here"));
        elements.add(HubElement.Buttons.of("warp-set-row", set));
        boolean replace = taken.isPresent();
        actions.put(button, click -> {
            if (warpName.isBlank()) {
                return HubReply.refused(Text.of(tr.t("controlcore.world.name_first")));
            }
            return later(warps.set(Optional.of(player), player, warpName, replace), "controlcore.world.was_set");
        });
    }

    /** Waits for no one: what the server did not answer at once goes to the player's chat. */
    private HubReply later(CompletableFuture<Result<String>> started, String done) {
        CompletableFuture<Result<String>> work = started.exceptionally(failure -> {
            log.error("A warp action failed", Failures.withoutText(failure));
            return Result.failure(net.ofatech.controlcore.domain.result.Error.failure(
                    "Warps.Failed",
                    Text.key("controlcore.errors.warps.failed", "That didn't work. The server log has the details.")));
        });
        if (work.isDone()) {
            Text line = Text.of(said(work.join(), done));
            return work.join().isSuccess() ? HubReply.of(line) : HubReply.refused(line);
        }
        work.thenAccept(result -> messenger.send(player, said(result, done)));
        return HubReply.none();
    }

    private String said(Result<String> result, String key) {
        return result.fold(warp -> tr.t(key, "warp", warp), tr::error);
    }
}
