package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.history.UndoRefusals;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.application.world.CommandRights.Answer;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.WorldWeathers;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Hytale's forced weather with Hytale's permissions. Every right is asked of Hytale's registered {@code weather}
 * command each time; one that cannot be found or resolved refuses. Setting or clearing replaces what the world had
 * saved, as Hytale's own commands do; the screen asks first, the API says so in its documentation.
 */
public final class WeatherService {

    private static final List<String> GET = List.of("weather", "get");
    private static final List<String> SET = List.of("weather", "set");
    private static final List<String> RESET = List.of("weather", "reset");

    private final WorldWeathers weathers;
    private final CommandRights rights;
    private final ChangeHistory history;
    private final Scheduler scheduler;
    private final Log log;

    public WeatherService(
            WorldWeathers weathers,
            CommandPermissions permissions,
            ChangeHistory history,
            Scheduler scheduler,
            Log log) {
        this.weathers = weathers;
        this.rights = new CommandRights(permissions, log);
        this.history = history;
        this.scheduler = scheduler;
        this.log = log;
    }

    public boolean available() {
        return weathers.available();
    }

    /** Whether the player may see the weather part at all: any of Hytale's weather commands, and the plugin on. */
    public boolean mayOpen(Optional<PlayerId> who) {
        return weathers.available() && (maySee(who) || maySet(who) || mayClear(who));
    }

    private boolean maySee(Optional<PlayerId> who) {
        return rights.ask(who, GET) == Answer.YES;
    }

    public boolean maySet(Optional<PlayerId> who) {
        return weathers.available() && rights.ask(who, SET) == Answer.YES;
    }

    public boolean mayClear(Optional<PlayerId> who) {
        return weathers.available() && rights.ask(who, RESET) == Answer.YES;
    }

    /** The weather of each world, by name; empty if the player may use none of Hytale's weather commands. */
    public List<WorldWeathers.Sky> list(Optional<PlayerId> who) {
        if (!mayOpen(who)) {
            return List.of();
        }
        return weathers.worlds().stream()
                .sorted(String::compareToIgnoreCase)
                .flatMap(name -> weathers.read(name).stream())
                .toList();
    }

    /** The weather ids {@code /weather set} takes, sorted; empty if the player may use none of the commands. */
    public List<String> types(Optional<PlayerId> who) {
        if (!mayOpen(who)) {
            return List.of();
        }
        return weathers.types().stream()
                .distinct()
                .sorted(String::compareToIgnoreCase)
                .toList();
    }

    private Optional<Error> refusal(Optional<PlayerId> who, List<String> command) {
        String shown = "/" + String.join(" ", command);
        return switch (rights.ask(who, command)) {
            case YES -> Optional.empty();
            case NO ->
                Optional.of(Error.forbidden(
                        "Weather.Forbidden",
                        Text.key("controlcore.errors.weather.forbidden", "Hytale does not let you use {command}.")
                                .with("command", shown)));
            case UNKNOWN ->
                Optional.of(Error.forbidden(
                        "Weather.PermissionUnknown",
                        Text.key(
                                        "controlcore.errors.weather.permission_unknown",
                                        "ControlCore cannot tell whether Hytale lets you use {command}, so it says no.")
                                .with("command", shown)));
        };
    }

    private static <T> CompletableFuture<Result<T>> failed(Error error) {
        return CompletableFuture.completedFuture(Result.failure(error));
    }

    private static Error unavailable() {
        return Error.conflict(
                "Weather.Unavailable",
                Text.key("controlcore.errors.weather.unavailable", "Hytale's weather is not on this server."));
    }

    private static Error unknownWorld(String name) {
        return Error.notFound(
                "Weather.UnknownWorld",
                Text.key("controlcore.errors.weather.unknown_world", "There is no world called {world}.")
                        .with("world", PlainText.oneLine(name == null ? "" : name, PlainText.MAX_SHOWN_INPUT)));
    }

    private static Error unknownType(String name) {
        return Error.validation(
                "Weather.UnknownType",
                Text.key("controlcore.errors.weather.unknown_type", "The server has no weather called {weather}.")
                        .with("weather", PlainText.oneLine(name == null ? "" : name, PlainText.MAX_SHOWN_INPUT)));
    }

    private static Error failedToChange() {
        return Error.failure(
                "Weather.Failed",
                Text.key("controlcore.errors.weather.failed", "That didn't work. The server log has the details."));
    }

    private Optional<String> exists(String name) {
        return name == null
                ? Optional.empty()
                : weathers.worlds().stream()
                        .filter(world -> world.equalsIgnoreCase(name.strip()))
                        .findFirst();
    }

    private Optional<String> type(String name) {
        return name == null
                ? Optional.empty()
                : weathers.types().stream()
                        .filter(id -> id.equalsIgnoreCase(name.strip()))
                        .findFirst();
    }

    public CompletableFuture<Result<String>> set(Optional<PlayerId> who, String world, String weather) {
        Optional<Error> refused = refusal(who, SET);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!weathers.available()) {
            return failed(unavailable());
        }
        Optional<String> name = exists(world);
        if (name.isEmpty()) {
            return failed(unknownWorld(world));
        }
        Optional<String> id = type(weather);
        if (id.isEmpty()) {
            return failed(unknownType(weather));
        }
        Optional<WorldWeathers.Sky> now = weathers.read(name.get());
        if (now.isPresent()
                && now.get().forced().equals(id.get())
                && now.get().saved().equals(id.get())) {
            return CompletableFuture.completedFuture(Result.success(name.get()));
        }
        return apply(name.get(), weathers.set(name.get(), id.get()));
    }

    public CompletableFuture<Result<String>> clear(Optional<PlayerId> who, String world) {
        Optional<Error> refused = refusal(who, RESET);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!weathers.available()) {
            return failed(unavailable());
        }
        Optional<String> name = exists(world);
        if (name.isEmpty()) {
            return failed(unknownWorld(world));
        }
        Optional<WorldWeathers.Sky> now = weathers.read(name.get());
        if (now.isPresent() && now.get().forced().isEmpty() && now.get().saved().isEmpty()) {
            return CompletableFuture.completedFuture(Result.success(name.get()));
        }
        return apply(name.get(), weathers.clear(name.get()));
    }

    private CompletableFuture<Result<String>> apply(
            String world, CompletableFuture<Optional<WorldWeathers.Changed>> started) {
        ChangeContext.Attribution by = ChangeContext.current();
        return started.<Optional<WorldWeathers.Changed>>handle((changed, failure) -> {
                    if (failure != null) {
                        log.warn("Could not change the weather of " + world + ": " + Failures.withoutText(failure));
                        return Optional.empty();
                    }
                    return changed;
                })
                .thenCompose(changed -> changed.isEmpty()
                        ? WeatherService.<String>failed(failedToChange())
                        : record(by, changed.get()));
    }

    /** A stored weather, {@code forced|saved}; empty if the text is not that, so it cannot be put back. */
    private static Optional<WorldWeathers.Sky> parse(String world, String stored) {
        if (stored == null || stored.indexOf('|') < 0 || stored.indexOf('|') != stored.lastIndexOf('|')) {
            return Optional.empty();
        }
        int bar = stored.indexOf('|');
        return Optional.of(new WorldWeathers.Sky(world, stored.substring(0, bar), stored.substring(bar + 1)));
    }

    /** Whether a History entry of a weather change holds both the old and the new forced and saved weather. */
    public static boolean holdsEnough(String before, String after) {
        return parse("", before).isPresent() && parse("", after).isPresent();
    }

    /**
     * Undoes one entry of History: puts the world's forced weather and its saved weather back, each as it was. Needs
     * Hytale's {@code weather reset} if both were none, otherwise {@code weather set}, asked now. Refuses if either
     * is no longer what the entry made it (changed since, by anyone, including Hytale's own commands), if the world
     * or a weather the old state names is gone, or if Hytale does not answer.
     */
    public CompletableFuture<Result<String>> rollback(
            String world, String before, String after, Optional<PlayerId> who) {
        Optional<WorldWeathers.Sky> old = parse(world, before);
        Optional<WorldWeathers.Sky> now = parse(world, after);
        if (old.isEmpty() || now.isEmpty()) {
            return failed(UndoRefusals.notEnough());
        }
        boolean toNormal = old.get().forced().isEmpty() && old.get().saved().isEmpty();
        Optional<Error> refused = refusal(who, toNormal ? RESET : SET);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!weathers.available()) {
            return failed(unavailable());
        }
        Optional<String> name = exists(world);
        if (name.isEmpty()) {
            return failed(unknownWorld(world));
        }
        for (String id : List.of(old.get().forced(), old.get().saved())) {
            if (!id.isEmpty() && type(id).isEmpty()) {
                return failed(unknownType(id));
            }
        }
        ChangeContext.Attribution by = ChangeContext.current();
        return weathers.restore(name.get(), now.get(), old.get())
                .handle((done, failure) -> failure != null ? WorldWeathers.Restored.FAILED : done)
                .thenCompose(done -> switch (done) {
                    case DONE -> recordUndo(by, name.get(), after, before);
                    case CHANGED -> WeatherService.<String>failed(UndoRefusals.changedAgain());
                    case WORLD_GONE -> WeatherService.<String>failed(unknownWorld(name.get()));
                    case FAILED -> WeatherService.<String>failed(undoFailed());
                });
    }

    private static Error undoFailed() {
        return Error.failure(
                "Weather.UndoFailed",
                Text.key(
                        "controlcore.errors.weather.undo_failed",
                        "The undo didn't work and nothing was recorded. The server log has the details."));
    }

    private CompletableFuture<Result<String>> recordUndo(
            ChangeContext.Attribution by, String world, String before, String after) {
        CompletableFuture<Result<String>> done = new CompletableFuture<>();
        scheduler.runApart(() -> {
            try {
                done.complete(ChangeContext.as(by, () -> {
                    history.record(Kind.WEATHER, world, before, after, false);
                    return Result.success(world);
                }));
            } catch (RuntimeException e) {
                Failures.throwIfFatal(e);
                log.error("Could not record the undo of the weather of " + world, Failures.withoutText(e));
                done.complete(Result.failure(undoFailed()));
            }
        });
        return done;
    }

    /** Off the world's thread: the other mods' events and History write to disk. */
    private CompletableFuture<Result<String>> record(ChangeContext.Attribution by, WorldWeathers.Changed changed) {
        CompletableFuture<Result<String>> done = new CompletableFuture<>();
        String world = changed.before().world();
        scheduler.runApart(() -> {
            try {
                done.complete(ChangeContext.as(by, () -> {
                    history.record(
                            Kind.WEATHER,
                            world,
                            changed.before().stored(),
                            changed.after().stored(),
                            false);
                    return Result.success(world);
                }));
            } catch (RuntimeException e) {
                Failures.throwIfFatal(e);
                log.error("Could not record the change of the weather of " + world, Failures.withoutText(e));
                done.complete(Result.failure(failedToChange()));
            }
        });
        return done;
    }
}
