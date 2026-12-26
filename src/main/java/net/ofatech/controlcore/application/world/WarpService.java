package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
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
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Hytale's warps with Hytale's permissions. Every right is asked of Hytale's registered command each time; one that
 * cannot be found or resolved refuses.
 */
public final class WarpService {

    /** The words of Hytale's own warp command, which it keeps for itself. */
    private static final Set<String> RESERVED = Set.of("go", "list", "remove", "reload", "set");

    public static final int MAX_NAME = 64;

    private final PlayerActRefusals stops;
    private final Warps warps;
    private final CommandRights rights;
    private final PlayerControl control;
    private final PlayerDirectory directory;
    private final ChangeHistory history;
    private final Scheduler scheduler;
    private final Log log;

    public WarpService(
            Warps warps,
            CommandPermissions permissions,
            PlayerControl control,
            PlayerDirectory directory,
            ChangeHistory history,
            Scheduler scheduler,
            PlayerActRefusals stops,
            Log log) {
        this.stops = stops;
        this.warps = warps;
        this.rights = new CommandRights(permissions, log);
        this.control = control;
        this.directory = directory;
        this.history = history;
        this.scheduler = scheduler;
        this.log = log;
    }

    public boolean available() {
        return warps.available();
    }

    /** What Hytale answers for one of its warp commands; empty if it cannot be told. */
    private enum Right {
        LIST("list"),
        GO("go"),
        SET("set"),
        REMOVE("remove");

        private final String word;

        Right(String word) {
            this.word = word;
        }
    }

    private Answer ask(Optional<PlayerId> who, Right right) {
        return rights.ask(who, List.of("warp", right.word));
    }

    private Optional<Error> refusal(Optional<PlayerId> who, Right right) {
        return switch (ask(who, right)) {
            case YES -> Optional.empty();
            case NO ->
                Optional.of(Error.forbidden(
                        "Warps.Forbidden",
                        Text.key("controlcore.errors.warps.forbidden", "Hytale does not let you use warp {command}.")
                                .with("command", right.word)));
            case UNKNOWN ->
                Optional.of(Error.forbidden(
                        "Warps.PermissionUnknown",
                        Text.key(
                                        "controlcore.errors.warps.permission_unknown",
                                        "ControlCore cannot tell whether Hytale lets you use warp {command}, so it says no.")
                                .with("command", right.word)));
        };
    }

    /** Whether the player may see the warp part at all: any of Hytale's four warp commands. */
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

    public boolean mayList(Optional<PlayerId> who) {
        return available() && ask(who, Right.LIST) == Answer.YES;
    }

    public boolean mayGo(Optional<PlayerId> who) {
        return available() && ask(who, Right.GO) == Answer.YES;
    }

    public boolean maySet(Optional<PlayerId> who) {
        return available() && ask(who, Right.SET) == Answer.YES;
    }

    public boolean mayRemove(Optional<PlayerId> who) {
        return available() && ask(who, Right.REMOVE) == Answer.YES;
    }

    /** The warps, by name; empty if Hytale's plugin is off or the player may not list them. */
    public List<Warps.Warp> list(Optional<PlayerId> who) {
        if (!mayList(who)) {
            return List.of();
        }
        return warps.all().stream()
                .sorted((a, b) -> a.id().compareToIgnoreCase(b.id()))
                .toList();
    }

    private Optional<Warps.Warp> find(String name) {
        String id = name.strip().toLowerCase(Locale.ROOT);
        return warps.all().stream()
                .filter(warp -> warp.id().toLowerCase(Locale.ROOT).equals(id))
                .findFirst();
    }

    private static <T> CompletableFuture<Result<T>> failed(Error error) {
        return CompletableFuture.completedFuture(Result.failure(error));
    }

    private static Error unavailable() {
        return Error.unavailable(
                "Warps.Unavailable",
                Text.key("controlcore.errors.warps.unavailable", "Hytale's warps are not available on this server."));
    }

    private static Error unknown(String name) {
        return Error.notFound(
                "Warps.Unknown",
                Text.key("controlcore.errors.warps.unknown", "There is no warp called {warp}.")
                        .with("warp", shown(name)));
    }

    private static Error failedToMove() {
        return Error.failure(
                "Warps.Failed",
                Text.key("controlcore.errors.warps.failed", "That didn't work. The server log has the details."));
    }

    private static Error undoFailed() {
        return Error.failure(
                "Warps.UndoFailed",
                Text.key(
                        "controlcore.errors.warps.undo_failed",
                        "The undo didn't work and nothing was recorded. The server log has the details."));
    }

    private static Error badName() {
        return Error.validation(
                "Warps.BadName",
                Text.key("controlcore.errors.warps.bad_name", "A warp name is 1 to {max} characters without spaces.")
                        .with("max", MAX_NAME));
    }

    private static Error protectedWarp(String warp, Optional<String> reason) {
        return reason.filter(text -> !text.isBlank())
                .map(text -> Error.forbidden(
                        "Warps.Protected",
                        Text.key(
                                        "controlcore.errors.warps.protected_reason",
                                        "Another mod protects the warp {warp}: {reason}")
                                .with("warp", shown(warp))
                                .with("reason", text)))
                .orElseGet(() -> Error.forbidden(
                        "Warps.Protected",
                        Text.key("controlcore.errors.warps.protected", "Another mod protects the warp {warp}.")
                                .with("warp", shown(warp))));
    }

    private static String shown(String text) {
        return net.ofatech.controlcore.application.text.PlainText.oneLine(
                text, net.ofatech.controlcore.application.text.PlainText.MAX_SHOWN_INPUT);
    }

    /**
     * Moves {@code mover} to the warp. A player moving themselves needs Hytale's {@code warp go} only. Moving another
     * also needs the Teleport right and an unprotected player, as Teleport and Bring check. No other mod's teleport
     * guard is asked.
     */
    public CompletableFuture<Result<String>> go(Optional<PlayerId> who, PlayerId mover, String name) {
        Optional<Error> refused = refusal(who, Right.GO);
        if (refused.isEmpty() && who.filter(mover::equals).isPresent()) {
            refused = stops.refusal(mover, PlayerAct.TRAVEL);
        }
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!available()) {
            return failed(unavailable());
        }
        Optional<Warps.Warp> warp = find(name);
        if (warp.isEmpty()) {
            return failed(unknown(name));
        }
        Optional<Error> teleport = control.teleportRefusal(who, mover);
        if (teleport.isPresent()) {
            return failed(teleport.get());
        }
        String id = warp.get().id();
        // Asked again on the world's thread right before the move: a guard may have stopped the player since.
        boolean themselves = who.filter(mover::equals).isPresent();
        AtomicReference<Error> stoppedSince = new AtomicReference<>();
        return control.moved(
                        who,
                        mover,
                        () -> warps.go(
                                mover, id, () -> !themselves || stops.stillMay(mover, PlayerAct.TRAVEL, stoppedSince)))
                .handle((moved, failure) -> {
                    if (failure != null) {
                        log.warn("Could not move " + mover + " to the warp " + id + ": "
                                + Failures.withoutText(failure));
                    }
                    if (failure == null && !Boolean.TRUE.equals(moved) && stoppedSince.get() != null) {
                        return Result.<String>failure(stoppedSince.get());
                    }
                    return failure == null && Boolean.TRUE.equals(moved)
                            ? Result.<String>success(id)
                            : Result.<String>failure(failedToMove());
                });
    }

    /** Sets a warp where {@code at} stands. {@code replace} overwrites one of that name, after the other mods agree. */
    public CompletableFuture<Result<String>> set(Optional<PlayerId> who, PlayerId at, String name, boolean replace) {
        Optional<Error> refused = refusal(who, Right.SET);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!available()) {
            return failed(unavailable());
        }
        String id = name == null ? "" : name.strip();
        if (id.isEmpty() || id.length() > MAX_NAME || id.chars().anyMatch(Character::isWhitespace)) {
            return failed(badName());
        }
        if (RESERVED.contains(id.toLowerCase(Locale.ROOT))) {
            return failed(Error.validation(
                    "Warps.Reserved",
                    Text.key("controlcore.errors.warps.reserved", "{word} is a word Hytale's warp command keeps.")
                            .with("word", id)));
        }
        if (!directory.online(at)) {
            return failed(notOnline(at));
        }
        ChangeContext.Attribution by = ChangeContext.current();
        String creator = directory.nameOf(at);
        return warps.placeAt(at, id, creator).thenCompose(placed -> {
            if (placed.isEmpty()) {
                return failed(notOnline(at));
            }
            CompletableFuture<Result<String>> done = new CompletableFuture<>();
            // Off the world's thread: the other mods' events and History write to disk.
            scheduler.runApart(() -> {
                try {
                    done.complete(ChangeContext.as(by, () -> keep(placed.get(), replace)));
                } catch (RuntimeException e) {
                    Failures.throwIfFatal(e);
                    log.error("Could not set the warp " + id, Failures.withoutText(e));
                    done.complete(Result.failure(failedToMove()));
                }
            });
            return done;
        });
    }

    private Error notOnline(PlayerId player) {
        return Error.validation(
                "Players.NotOnline",
                Text.key("controlcore.errors.players.not_online", "{player} is not online.")
                        .with("player", directory.nameOf(player)));
    }

    private Result<String> keep(Warps.Placed placed, boolean replace) {
        Warps.Warp warp = placed.warp();
        Optional<Warps.Warp> existing = find(warp.id());
        if (existing.isPresent()) {
            if (!replace) {
                return Result.failure(Error.conflict(
                        "Warps.Exists",
                        Text.key(
                                        "controlcore.errors.warps.exists",
                                        "A warp called {warp} already exists. Replace it to overwrite it.")
                                .with("warp", shown(existing.get().id()))));
            }
            Optional<Warps.Veto> veto = warps.veto(existing.get(), false);
            if (veto.isPresent()) {
                return Result.failure(
                        protectedWarp(existing.get().id(), veto.get().reason()));
            }
        }
        Warps.Kept kept = placed.keep(replace);
        if (!kept.done()) {
            return Result.failure(Error.conflict(
                    "Warps.Exists",
                    Text.key(
                                    "controlcore.errors.warps.exists",
                                    "A warp called {warp} already exists. Replace it to overwrite it.")
                            .with("warp", shown(warp.id()))));
        }
        history.record(
                Kind.WARP, warp.id(), kept.replaced().map(Warps.Warp::stored).orElse(""), warp.stored(), false);
        return Result.success(warp.id());
    }

    /** Removes a warp, after the other mods agree. */
    public CompletableFuture<Result<String>> remove(Optional<PlayerId> who, String name) {
        Optional<Error> refused = refusal(who, Right.REMOVE);
        if (refused.isPresent()) {
            return failed(refused.get());
        }
        if (!available()) {
            return failed(unavailable());
        }
        Optional<Warps.Warp> warp = find(name);
        if (warp.isEmpty()) {
            return failed(unknown(name));
        }
        ChangeContext.Attribution by = ChangeContext.current();
        CompletableFuture<Result<String>> done = new CompletableFuture<>();
        scheduler.runApart(() -> {
            try {
                done.complete(ChangeContext.as(by, () -> take(warp.get())));
            } catch (RuntimeException e) {
                Failures.throwIfFatal(e);
                log.error("Could not remove the warp " + warp.get().id(), Failures.withoutText(e));
                done.complete(Result.failure(failedToMove()));
            }
        });
        return done;
    }

    /**
     * Whether a History entry of a warp holds both its old and its new state whole, so that an undo can put the old
     * one back and know the new one is still there. An entry from before History kept the whole warp does not.
     */
    public static boolean holdsEnough(String before, String after) {
        return (before.isEmpty() || Warps.Warp.parse(before).isPresent())
                && (after.isEmpty() || Warps.Warp.parse(after).isPresent())
                && !(before.isEmpty() && after.isEmpty());
    }

    /**
     * Undoes one entry of History: puts the warp back as it was, or takes a new one away. Needs Hytale's {@code warp
     * set} to put one back and {@code warp remove} to take one away, asked now. Refuses if the warp is not what the
     * entry made it (changed since, by anyone), if another mod's event vetoes, or if the old warp's world is gone.
     */
    public Result<String> rollback(String target, String before, String after, Optional<PlayerId> who) {
        if (!holdsEnough(before, after)) {
            return Result.failure(UndoRefusals.notEnough());
        }
        Optional<Warps.Warp> old = Warps.Warp.parse(before);
        Optional<Warps.Warp> now = Warps.Warp.parse(after);
        Optional<Error> refused = refusal(who, old.isPresent() ? Right.SET : Right.REMOVE);
        if (refused.isPresent()) {
            return Result.failure(refused.get());
        }
        if (!available()) {
            return Result.failure(unavailable());
        }
        if (old.isPresent() && !warps.hasWorld(old.get().world())) {
            return Result.failure(Error.conflict(
                    "Warps.WorldGone",
                    Text.key(
                                    "controlcore.errors.warps.world_gone",
                                    "The world {world} is not there, so the warp {warp} cannot be put back.")
                            .with("world", shown(old.get().world()))
                            .with("warp", shown(old.get().id()))));
        }
        Optional<Warps.Warp> current = find(target);
        if (current.isPresent() != now.isPresent()
                || current.isPresent() && !now.get().same(current.get())) {
            return Result.failure(UndoRefusals.changedAgain());
        }
        if (current.isPresent()) {
            Optional<Warps.Veto> veto = warps.veto(current.get(), old.isEmpty());
            if (veto.isPresent()) {
                return Result.failure(
                        protectedWarp(current.get().id(), veto.get().reason()));
            }
        }
        return switch (warps.restore(now, old)) {
            case CHANGED -> Result.failure(UndoRefusals.changedAgain());
            case FAILED -> Result.failure(undoFailed());
            case DONE -> {
                history.record(Kind.WARP, target, after, before, false);
                yield Result.success(target);
            }
        };
    }

    private Result<String> take(Warps.Warp warp) {
        Optional<Warps.Veto> veto = warps.veto(warp, true);
        if (veto.isPresent()) {
            return Result.failure(protectedWarp(warp.id(), veto.get().reason()));
        }
        Optional<Warps.Warp> removed = warps.remove(warp.id());
        if (removed.isEmpty()) {
            return Result.failure(unknown(warp.id()));
        }
        history.record(Kind.WARP, removed.get().id(), removed.get().stored(), "", false);
        return Result.success(removed.get().id());
    }
}
