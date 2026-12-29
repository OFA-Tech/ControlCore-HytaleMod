package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.history.UndoRefusals;
import net.ofatech.controlcore.application.players.PlayerActRefusals;
import net.ofatech.controlcore.application.players.PlayerControl;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.world.CommandRights.Answer;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Hytale's spawns with Hytale's permissions. Every right is asked of Hytale's registered command each time; one that
 * cannot be found or resolved refuses.
 */
public final class SpawnService {

    private final Spawns spawns;
    private final CommandRights rights;
    private final PlayerActRefusals stops;
    private final PlayerControl control;
    private final PlayerDirectory directory;
    private final PlayerTuning tuning;
    private final Players players;
    private final ChangeHistory history;
    private final Scheduler scheduler;
    private final Log log;

    public SpawnService(
            Spawns spawns,
            CommandPermissions permissions,
            PlayerControl control,
            PlayerDirectory directory,
            PlayerTuning tuning,
            Players players,
            ChangeHistory history,
            Scheduler scheduler,
            PlayerActRefusals stops,
            Log log) {
        this.stops = stops;
        this.spawns = spawns;
        this.rights = new CommandRights(permissions, log);
        this.control = control;
        this.directory = directory;
        this.tuning = tuning;
        this.players = players;
        this.history = history;
        this.scheduler = scheduler;
        this.log = log;
    }

    public boolean available() {
        return spawns.available();
    }

    /** What Hytale answers for one of its spawn commands, as the words a player would type. */
    private enum Right {
        GO("/spawn"),
        SEND("/spawn <player>"),
        SET("/spawn set"),
        RESET("/spawn default");

        private final String shown;

        Right(String shown) {
            this.shown = shown;
        }
    }

    private Answer ask(Optional<PlayerId> who, Right right) {
        return switch (right) {
            case GO -> rights.ask(who, List.of("spawn"));
            case SEND -> rights.askVariant(who, List.of("spawn"), 1);
            case SET -> rights.ask(who, List.of("spawn", "set"));
            case RESET -> rights.ask(who, List.of("spawn", "default"));
        };
    }

    private Optional<Error> refusal(Optional<PlayerId> who, Right right) {
        return switch (ask(who, right)) {
            case YES -> Optional.empty();
            case NO ->
                Optional.of(Error.forbidden(
                        "Spawn.Forbidden",
                        Text.key("controlcore.errors.spawn.forbidden", "Hytale does not let you use {command}.")
                                .with("command", right.shown)));
            case UNKNOWN ->
                Optional.of(Error.forbidden(
                        "Spawn.PermissionUnknown",
                        Text.key(
                                        "controlcore.errors.spawn.permission_unknown",
                                        "ControlCore cannot tell whether Hytale lets you use {command}, so it says no.")
                                .with("command", right.shown)));
        };
    }

    /** Whether the player may see the spawn part at all: any of Hytale's spawn commands. */
    public boolean mayOpen(Optional<PlayerId> who) {
        if (!available()) {
            return false;
        }
        for (Right right : Right.values()) {
            if (ask(who, right) == Answer.YES) {
                return true;
            }
        }
        return false;
    }

    public boolean mayGo(Optional<PlayerId> who) {
        return available() && ask(who, Right.GO) == Answer.YES;
    }

    public boolean maySend(Optional<PlayerId> who) {
        return mayGo(who) && ask(who, Right.SEND) == Answer.YES && control.mayMoveOthers(who);
    }

    public boolean maySet(Optional<PlayerId> who) {
        return available() && ask(who, Right.SET) == Answer.YES;
    }

    public boolean mayReset(Optional<PlayerId> who) {
        return available() && ask(who, Right.RESET) == Answer.YES;
    }

    /** The spawn of each world, by name; empty if Hytale's plugin is off or the player may use none of its commands. */
    public List<Spawns.Spawn> list(Optional<PlayerId> who) {
        if (!mayOpen(who)) {
            return List.of();
        }
        return spawns.worlds().stream()
                .sorted(String::compareToIgnoreCase)
                .flatMap(name -> spawns.read(name).stream())
                .toList();
    }

    /** The world the player is in, as Hytale names it. */
    public Optional<String> worldOf(PlayerId player) {
        return tuning.worldOf(player);
    }

    /** The players this one may send: those a press would not be refused for by Teleport's checks. */
    public List<PlayerInfo> sendable(PlayerId sender) {
        return players.online().stream()
                .filter(player -> !player.id().equals(sender) && !players.hidden(sender, player.id()))
                .filter(player -> control.teleportRefusal(Optional.of(sender), player.id())
                        .isEmpty())
                .sorted((a, b) -> a.name().compareToIgnoreCase(b.name()))
                .toList();
    }

    private static <T> CompletableFuture<Result<T>> failed(Error error) {
        return CompletableFuture.completedFuture(Result.failure(error));
    }

    private static Error unavailable() {
        return Error.unavailable(
                "Spawn.Unavailable",
                Text.key("controlcore.errors.spawn.unavailable", "Hytale's spawn is not available on this server."));
    }

    private static Error unknownWorld(String name) {
        return Error.notFound(
                "Spawn.UnknownWorld",
                Text.key("controlcore.errors.spawn.unknown_world", "There is no world called {world}.")
                        .with("world", shown(name)));
    }

    private static Error failedToMove() {
        return Error.failure(
                "Spawn.Failed",
                Text.key("controlcore.errors.spawn.failed", "That didn't work. The server log has the details."));
    }

    private static String shown(String text) {
        return net.ofatech.controlcore.application.text.PlainText.oneLine(
                text == null ? "" : text, net.ofatech.controlcore.application.text.PlainText.MAX_SHOWN_INPUT);
    }

    private Error notOnline(PlayerId player) {
        return Error.validation(
                "Players.NotOnline",
                Text.key("controlcore.errors.players.not_online", "{player} is not online.")
                        .with("player", directory.nameOf(player)));
    }

    /** A world by name, or the world the player is in when none is given. */
    private Optional<String> resolve(String world, PlayerId inWorld) {
        if (world == null || world.isBlank()) {
            return tuning.worldOf(inWorld)
                    .filter(name -> exists(name).isPresent())
                    .flatMap(this::exists);
        }
        return exists(world.strip());
    }

    private Optional<String> exists(String name) {
        return spawns.worlds().stream()
                .filter(world -> world.equalsIgnoreCase(name))
                .findFirst();
    }

    /**
     * Moves {@code mover} to the spawn of {@code world}, or of the world the mover is in when none is given. Going
     * yourself needs Hytale's {@code spawn} only; sending somebody else needs {@code spawn <player>} as well, the
     * Teleport right and an unprotected player. No other mod's teleport guard is asked.
     */
    public CompletableFuture<Result<String>> go(Optional<PlayerId> who, PlayerId mover, String world) {
        Optional<Error> refused = refusal(who, Right.GO);
        if (refused.isEmpty() && who.isPresent() && !who.get().equals(mover)) {
            refused = refusal(who, Right.SEND);
        }
        if (refused.isEmpty() && who.filter(mover::equals).isPresent()) {
            refused = stops.refusal(mover, PlayerAct.TRAVEL);
        }
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!available()) {
            return failed(unavailable());
        }
        // Someone who may not be seen is in no world, as when offline.
        boolean unseen = (world == null || world.isBlank()) && !directory.online(who, mover);
        Optional<String> name = unseen ? Optional.empty() : resolve(world, mover);
        if (name.isEmpty()) {
            return failed(unknownWorld(world == null || world.isBlank() ? "" : world));
        }
        Optional<Error> teleport = control.teleportRefusal(who, mover);
        if (teleport.isPresent()) {
            return failed(teleport.get());
        }
        // Asked again on the world's thread right before the move: a guard may have stopped the player since.
        boolean themselves = who.filter(mover::equals).isPresent();
        AtomicReference<Error> stoppedSince = new AtomicReference<>();
        return control.moved(
                        who,
                        mover,
                        () -> spawns.go(
                                mover,
                                name.get(),
                                () -> !themselves || stops.stillMay(mover, PlayerAct.TRAVEL, stoppedSince)))
                .handle((moved, failure) -> {
                    if (failure != null) {
                        log.warn("Could not move " + mover + " to the spawn of " + name.get() + ": "
                                + Failures.withoutText(failure));
                    }
                    if (failure == null && !Boolean.TRUE.equals(moved) && stoppedSince.get() != null) {
                        return Result.<String>failure(stoppedSince.get());
                    }
                    return failure == null && Boolean.TRUE.equals(moved)
                            ? Result.<String>success(name.get())
                            : Result.<String>failure(failedToMove());
                });
    }

    /** Makes where {@code at} stands the spawn of the world {@code at} is in, replacing whatever it had. */
    public CompletableFuture<Result<String>> set(Optional<PlayerId> who, PlayerId at) {
        Optional<Error> refused = refusal(who, Right.SET);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!available()) {
            return failed(unavailable());
        }
        if (!directory.online(at)) {
            return failed(notOnline(at));
        }
        ChangeContext.Attribution by = ChangeContext.current();
        return spawns.setAt(at).thenCompose(changed -> {
            if (changed.isEmpty()) {
                return failed(notOnline(at));
            }
            return record(by, changed.get());
        });
    }

    /** Clears the spawn of a world so its default is used. */
    public CompletableFuture<Result<String>> reset(Optional<PlayerId> who, String world) {
        Optional<Error> refused = refusal(who, Right.RESET);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!available()) {
            return failed(unavailable());
        }
        Optional<String> name = world == null ? Optional.empty() : exists(world.strip());
        if (name.isEmpty()) {
            return failed(unknownWorld(world));
        }
        ChangeContext.Attribution by = ChangeContext.current();
        return spawns.reset(name.get()).thenCompose(changed -> {
            if (changed.isEmpty()) {
                return failed(unknownWorld(name.get()));
            }
            return record(by, changed.get());
        });
    }

    /** Whether a History entry of a spawn holds the whole old and new state an undo needs; false for an older one. */
    public static boolean holdsEnough(String before, String after) {
        return Spawns.Whole.parse(before).isPresent()
                && Spawns.Whole.parse(after).isPresent();
    }

    /**
     * Undoes one entry of History: puts the world's own spawn provider back as it was, or clears it so the default is
     * used again. Needs Hytale's {@code spawn set} to put a provider back and {@code spawn default} to clear it,
     * asked now. Refuses if the world's own provider is no longer what the entry made it (changed since, by anyone,
     * including Hytale's own commands), if the world is gone, or if the old provider cannot be read back.
     */
    public CompletableFuture<Result<String>> rollback(
            String world, String before, String after, Optional<PlayerId> who) {
        Optional<Spawns.Whole> old = Spawns.Whole.parse(before);
        Optional<Spawns.Whole> now = Spawns.Whole.parse(after);
        if (old.isEmpty() || now.isEmpty()) {
            return failed(UndoRefusals.notEnough());
        }
        Optional<Error> refused = refusal(who, old.get().provider().isEmpty() ? Right.RESET : Right.SET);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!available()) {
            return failed(unavailable());
        }
        Optional<String> name = exists(world);
        if (name.isEmpty()) {
            return failed(unknownWorld(world));
        }
        ChangeContext.Attribution by = ChangeContext.current();
        return spawns.restore(name.get(), now.get().provider(), old.get().provider())
                .handle((done, failure) -> failure != null ? Spawns.Restored.FAILED : done)
                .thenCompose(done -> switch (done) {
                    case DONE -> recordUndo(by, name.get(), after, before);
                    case CHANGED -> failed(UndoRefusals.changedAgain());
                    case WORLD_GONE -> failed(unknownWorld(name.get()));
                    case FAILED -> failed(undoFailed());
                });
    }

    private static Error undoFailed() {
        return Error.failure(
                "Spawn.UndoFailed",
                Text.key(
                        "controlcore.errors.spawn.undo_failed",
                        "The undo didn't work and nothing was recorded. The server log has the details."));
    }

    private CompletableFuture<Result<String>> recordUndo(
            ChangeContext.Attribution by, String world, String before, String after) {
        CompletableFuture<Result<String>> done = new CompletableFuture<>();
        scheduler.runApart(() -> {
            try {
                done.complete(ChangeContext.as(by, () -> {
                    history.record(Kind.SPAWN, world, before, after, false);
                    return Result.success(world);
                }));
            } catch (RuntimeException e) {
                Failures.throwIfFatal(e);
                log.error("Could not record the undo of the spawn of " + world, Failures.withoutText(e));
                done.complete(Result.failure(undoFailed()));
            }
        });
        return done;
    }

    /** Off the world's thread: the other mods' events and History write to disk. */
    private CompletableFuture<Result<String>> record(ChangeContext.Attribution by, Spawns.Changed changed) {
        CompletableFuture<Result<String>> done = new CompletableFuture<>();
        String world = changed.before().world();
        scheduler.runApart(() -> {
            try {
                done.complete(ChangeContext.as(by, () -> {
                    history.record(Kind.SPAWN, world, changed.storedBefore(), changed.storedAfter(), false);
                    return Result.success(world);
                }));
            } catch (RuntimeException e) {
                Failures.throwIfFatal(e);
                log.error("Could not record the change of the spawn of " + world, Failures.withoutText(e));
                done.complete(Result.failure(failedToMove()));
            }
        });
        return done;
    }
}
