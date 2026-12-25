package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.world.CommandRights.Answer;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.WorldTimes;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Hytale's world time and pause with Hytale's permissions. Every right is asked of Hytale's registered {@code time}
 * command each time; one that cannot be found or resolved refuses. A world whose time a mod says it keeps refuses
 * every change, whoever asks.
 */
public final class TimeService {

    private final WorldTimes times;
    private final CommandRights rights;
    private final TimeKeepers keepers;
    private final ChangeHistory history;
    private final Scheduler scheduler;
    private final Log log;

    public TimeService(
            WorldTimes times,
            CommandPermissions permissions,
            TimeKeepers keepers,
            ChangeHistory history,
            Scheduler scheduler,
            Log log) {
        this.times = times;
        this.rights = new CommandRights(permissions, log);
        this.keepers = keepers;
        this.history = history;
        this.scheduler = scheduler;
        this.log = log;
    }

    private static final String HOUR = "/time <hour>";
    private static final String PAUSE = "/time pause";

    private static String shownCommand(WorldTimes.Period period) {
        String name = period.name();
        return "/time " + name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    private Answer ask(Optional<PlayerId> who, String right, WorldTimes.Period period) {
        if (right.equals(HOUR)) {
            return rights.askVariant(who, List.of("time"), 1);
        }
        if (right.equals(PAUSE)) {
            return rights.ask(who, List.of("time", "pause"));
        }
        return rights.ask(who, List.of("time", period.name().toLowerCase(Locale.ROOT)));
    }

    private Optional<Error> refusal(Optional<PlayerId> who, String right, WorldTimes.Period period) {
        String shown = period == null ? right : shownCommand(period);
        return switch (ask(who, right, period)) {
            case YES -> Optional.empty();
            case NO ->
                Optional.of(Error.forbidden(
                        "Time.Forbidden",
                        Text.key("controlcore.errors.time.forbidden", "Hytale does not let you use {command}.")
                                .with("command", shown)));
            case UNKNOWN ->
                Optional.of(Error.forbidden(
                        "Time.PermissionUnknown",
                        Text.key(
                                        "controlcore.errors.time.permission_unknown",
                                        "ControlCore cannot tell whether Hytale lets you use {command}, so it says no.")
                                .with("command", shown)));
        };
    }

    /** Whether the player may see the time part at all: any of Hytale's time commands. */
    public boolean mayOpen(Optional<PlayerId> who) {
        return mayHour(who)
                || mayPause(who)
                || java.util.Arrays.stream(WorldTimes.Period.values()).anyMatch(period -> mayPeriod(who, period))
                || rights.ask(who, List.of("time")) == Answer.YES;
    }

    public boolean mayHour(Optional<PlayerId> who) {
        return ask(who, HOUR, null) == Answer.YES;
    }

    public boolean mayPeriod(Optional<PlayerId> who, WorldTimes.Period period) {
        return ask(who, "", period) == Answer.YES;
    }

    public boolean mayPause(Optional<PlayerId> who) {
        return ask(who, PAUSE, null) == Answer.YES;
    }

    /** The time of each world, by name; empty if the player may use none of Hytale's time commands. */
    public List<WorldTimes.Clock> list(Optional<PlayerId> who) {
        if (!mayOpen(who)) {
            return List.of();
        }
        return times.worlds().stream()
                .sorted(String::compareToIgnoreCase)
                .flatMap(name -> times.read(name).stream())
                .toList();
    }

    /** The running mods that keep this world's time, each as {@code name (id)}. */
    public List<String> keepers(String world) {
        return keepers.of(world);
    }

    private static <T> CompletableFuture<Result<T>> failed(Error error) {
        return CompletableFuture.completedFuture(Result.failure(error));
    }

    private static Error badHour() {
        return Error.validation(
                "Time.BadHour",
                Text.key("controlcore.errors.time.bad_hour", "The hour is a number from 0 to 24, such as 6.5."));
    }

    private static Error unknownWorld(String name) {
        return Error.notFound(
                "Time.UnknownWorld",
                Text.key("controlcore.errors.time.unknown_world", "There is no world called {world}.")
                        .with(
                                "world",
                                net.ofatech.controlcore.application.text.PlainText.oneLine(
                                        name == null ? "" : name,
                                        net.ofatech.controlcore.application.text.PlainText.MAX_SHOWN_INPUT)));
    }

    private static Error failedToChange() {
        return Error.failure(
                "Time.Failed",
                Text.key("controlcore.errors.time.failed", "That didn't work. The server log has the details."));
    }

    private Optional<String> exists(String name) {
        return name == null
                ? Optional.empty()
                : times.worlds().stream()
                        .filter(world -> world.equalsIgnoreCase(name.strip()))
                        .findFirst();
    }

    /** What stops the change in this world: the mods that keep its time. */
    private Optional<Error> kept(String world) {
        List<String> mods = keepers.of(world);
        if (mods.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Error.conflict(
                "Time.Kept",
                Text.key("controlcore.errors.time.kept", "{mod} keeps the time of {world}, so it is not changed here.")
                        .with("mod", String.join(", ", mods), "world", world)));
    }

    public CompletableFuture<Result<String>> setHour(Optional<PlayerId> who, String world, double hour) {
        Optional<Error> refused = refusal(who, HOUR, null);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!(hour >= 0 && hour <= 24)) {
            return failed(badHour());
        }
        return change(world, name -> times.setHour(name, hour));
    }

    public CompletableFuture<Result<String>> setPeriod(Optional<PlayerId> who, String world, WorldTimes.Period period) {
        Optional<Error> refused = refusal(who, "", period);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        return change(world, name -> times.setPeriod(name, period));
    }

    public CompletableFuture<Result<String>> setPaused(Optional<PlayerId> who, String world, boolean paused) {
        Optional<Error> refused = refusal(who, PAUSE, null);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        Optional<String> name = exists(world);
        if (name.isEmpty()) {
            return failed(unknownWorld(world));
        }
        Optional<Error> keptBy = kept(name.get());
        if (keptBy.isPresent()) {
            return failed(keptBy.get());
        }
        Optional<WorldTimes.Clock> now = times.read(name.get());
        if (now.isPresent() && now.get().paused() == paused) {
            return CompletableFuture.completedFuture(Result.success(name.get()));
        }
        return apply(name.get(), times.setPaused(name.get(), paused));
    }

    private CompletableFuture<Result<String>> change(
            String world, java.util.function.Function<String, CompletableFuture<Optional<WorldTimes.Changed>>> action) {
        Optional<String> name = exists(world);
        if (name.isEmpty()) {
            return failed(unknownWorld(world));
        }
        Optional<Error> keptBy = kept(name.get());
        if (keptBy.isPresent()) {
            return failed(keptBy.get());
        }
        return apply(name.get(), action.apply(name.get()));
    }

    private CompletableFuture<Result<String>> apply(
            String world, CompletableFuture<Optional<WorldTimes.Changed>> started) {
        ChangeContext.Attribution by = ChangeContext.current();
        return started.<Optional<WorldTimes.Changed>>handle((changed, failure) -> {
                    if (failure != null) {
                        log.warn("Could not change the time of " + world + ": " + Failures.withoutText(failure));
                        return Optional.empty();
                    }
                    return changed;
                })
                .thenCompose(changed ->
                        changed.isEmpty() ? TimeService.<String>failed(failedToChange()) : record(by, changed.get()));
    }

    /** Off the world's thread: the other mods' events and History write to disk. */
    private CompletableFuture<Result<String>> record(ChangeContext.Attribution by, WorldTimes.Changed changed) {
        CompletableFuture<Result<String>> done = new CompletableFuture<>();
        String world = changed.before().world();
        scheduler.runApart(() -> {
            try {
                done.complete(ChangeContext.as(by, () -> {
                    history.record(
                            Kind.TIME,
                            world,
                            changed.before().stored(),
                            changed.after().stored(),
                            false);
                    return Result.success(world);
                }));
            } catch (RuntimeException e) {
                Failures.throwIfFatal(e);
                log.error("Could not record the change of the time of " + world, Failures.withoutText(e));
                done.complete(Result.failure(failedToChange()));
            }
        });
        return done;
    }
}
