package net.ofatech.controlcore.application.players;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class PlayerControl {

    private static final Duration LOOK_CHECK = Duration.ofSeconds(1);

    private final PlayerDirectory directory;
    private final PlayerRights guard;
    private final PlayerNotices notices;
    private final PlayerAdmin admin;
    private final PlayerModeration moderation;
    private final ChangeHistory history;
    private final PlayersChanges changes;
    private final Scheduler scheduler;
    private final Log log;
    private Scheduler.ScheduledTask watching;

    public PlayerControl(
            PlayerDirectory directory,
            PlayerRights guard,
            PlayerNotices notices,
            PlayerAdmin admin,
            PlayerModeration moderation,
            ChangeHistory history,
            PlayersChanges changes,
            Scheduler scheduler,
            Log log) {
        this.directory = directory;
        this.guard = guard;
        this.notices = notices;
        this.admin = admin;
        this.moderation = moderation;
        this.history = history;
        this.changes = changes;
        this.scheduler = scheduler;
        this.log = log;
    }

    public CompletableFuture<Result<String>> toggleGameMode(Optional<PlayerId> who, PlayerId target, Translator tr) {
        Optional<Error> refused = gameModeRefusal(who, target);
        if (refused.isPresent()) {
            return PlayerDirectory.completed(Result.failure(refused.get()));
        }
        String name = directory.nameOf(target);
        ChangeContext.Attribution attribution = ChangeContext.current();
        return admin.gameMode(target).thenCompose(current -> {
            String from = current.orElse(PlayerAdmin.ADVENTURE);
            String to = PlayerAdmin.CREATIVE.equals(from) ? PlayerAdmin.ADVENTURE : PlayerAdmin.CREATIVE;
            return admin.setGameMode(target, to)
                    .thenApply(ok -> ChangeContext.as(attribution, () -> {
                        if (!ok) {
                            return Result.<String>failure(PlayerErrors.failed());
                        }
                        recordGameMode(who, target, from, to);
                        return Result.success(
                                tr.t("controlcore.players.gamemode_set", "player", name, "mode", modeName(to, tr)));
                    }));
        });
    }

    Result<?> restoreGameMode(Optional<PlayerId> who, PlayerId target, String old, String current) {
        if (!(PlayerAdmin.ADVENTURE.equals(old) || PlayerAdmin.CREATIVE.equals(old))) {
            return Result.failure(PlayerErrors.failed());
        }
        Optional<Error> refused = gameModeRefusal(who, target);
        if (refused.isPresent()) {
            return Result.failure(refused.get());
        }
        String name = directory.nameOf(target);
        ChangeContext.Attribution attribution = ChangeContext.current();
        admin.setGameMode(target, old).whenComplete((ok, failure) -> {
            if (Boolean.TRUE.equals(ok)) {
                ChangeContext.as(attribution, () -> {
                    recordGameMode(who, target, current, old);
                    return null;
                });
                return;
            }
            log.warn("Rolling back the game mode of " + name + " did not work"
                    + (failure == null ? "" : ": " + failure));
            who.ifPresent(actor -> notices.message(
                    actor, notices.of(who).t("controlcore.players.gamemode_rollback_failed", "player", name)));
        });
        return Result.success(true);
    }

    private Optional<Error> gameModeRefusal(Optional<PlayerId> who, PlayerId target) {
        if (!guard.may(who, PlayerRights.GAME_MODE)) {
            return Optional.of(PlayerErrors.forbidden());
        }
        String name = directory.nameOf(target);
        if (!directory.online(who, target)) {
            return Optional.of(PlayerErrors.notOnline(name));
        }
        return who.filter(target::equals).isPresent() ? Optional.empty() : guard.protects(who, target, name);
    }

    private void recordGameMode(Optional<PlayerId> who, PlayerId target, String from, String to) {
        history.record(Kind.PLAYER, PlayerChange.GAME_MODE.target(target, directory.nameOf(target)), from, to, false);
        Translator theirs = notices.of(target);
        notices.toast(
                target,
                theirs.t(
                        "controlcore.players.toast.gamemode",
                        "actor",
                        notices.actor(who, theirs),
                        "mode",
                        modeName(to, theirs)));
        changes.fire();
    }

    public CompletableFuture<Result<String>> teleport(
            Optional<PlayerId> who, PlayerId mover, PlayerId to, boolean bring, Translator tr) {
        if (!guard.may(who, PlayerRights.TELEPORT)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.forbidden()));
        }
        if (who.isEmpty()) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.playersOnly()));
        }
        if (mover.equals(to)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.self()));
        }
        for (PlayerId needed : List.of(mover, to)) {
            if (!directory.online(who, needed)) {
                return PlayerDirectory.completed(Result.failure(PlayerErrors.notOnline(directory.nameOf(needed))));
            }
        }
        if (bring) {
            Optional<Error> refused = guard.protects(who, mover, directory.nameOf(mover));
            if (refused.isPresent()) {
                return PlayerDirectory.completed(Result.failure(refused.get()));
            }
        }
        PlayerId other = bring ? mover : to;
        return moved(who, mover, () -> admin.teleport(mover, to)).thenApply(ok -> {
            if (!ok) {
                return Result.<String>failure(PlayerErrors.failed());
            }
            if (bring) {
                Translator theirs = notices.of(mover);
                notices.toast(
                        mover, theirs.t("controlcore.players.toast.brought", "actor", notices.actor(who, theirs)));
            }
            return Result.success(tr.t(
                    bring ? "controlcore.players.brought" : "controlcore.players.teleported",
                    "player",
                    directory.nameOf(other)));
        });
    }

    /**
     * What is asked before somebody is moved by Hytale's own warp or spawn, for moves that do not end at a player.
     * Moving yourself asks nothing here: Hytale's permission for the command is the only right. Moving another player
     * needs the Teleport right as well, and a player may not move an admin. No mod's teleport guard is asked, as for
     * Teleport and Bring.
     *
     * @return why not; empty if the move is allowed
     */
    public Optional<Error> teleportRefusal(Optional<PlayerId> who, PlayerId mover) {
        boolean self = who.filter(mover::equals).isPresent();
        if (!self && !mayMoveOthers(who)) {
            return Optional.of(PlayerErrors.forbidden());
        }
        String name = directory.nameOf(mover);
        if (!directory.online(who, mover)) {
            return Optional.of(PlayerErrors.notOnline(name));
        }
        return self ? Optional.empty() : guard.protects(who, mover, name);
    }

    /**
     * Runs a move of {@code mover}. When somebody else moves a frozen player, they stay frozen at the new place and are
     * not pulled back to the old one; a frozen player who moves themselves is still held where they were.
     *
     * @param move starts the move and answers whether the game took it
     * @return the answer of {@code move}
     */
    public CompletableFuture<Boolean> moved(
            Optional<PlayerId> who, PlayerId mover, Supplier<CompletableFuture<Boolean>> move) {
        if (who.filter(mover::equals).isPresent()) {
            return move.get();
        }
        return moderation.adminMove(mover, move);
    }

    /** Whether the player holds the Teleport right that moving somebody else needs. */
    public boolean mayMoveOthers(Optional<PlayerId> who) {
        return guard.may(who, PlayerRights.TELEPORT);
    }

    CompletableFuture<Result<String>> openInventory(PlayerId viewer, PlayerId owner, Translator tr) {
        String name = directory.nameOf(owner);
        if (!directory.online(Optional.of(viewer), owner)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.notOnline(name)));
        }
        ChangeContext.Attribution attribution = ChangeContext.current();
        return admin.openInventory(viewer, owner).thenApply(look -> switch (look) {
            case OPENED -> {
                watchInventories();
                recordLook(Optional.of(viewer), owner, attribution);
                yield Result.success(tr.t("controlcore.players.inventory_opened", "player", name));
            }
            case OTHER_WORLD -> Result.failure(PlayerErrors.otherWorld(name));
            case FAILED -> Result.failure(PlayerErrors.failed());
        });
    }

    void recordLook(Optional<PlayerId> viewer, PlayerId owner, ChangeContext.Attribution attribution) {
        if (viewer.filter(owner::equals).isPresent()) {
            return;
        }
        String target = PlayerChange.INVENTORY.target(owner, directory.nameOf(owner));
        ChangeContext.as(attribution, () -> {
            history.record(Kind.PLAYER, target, "", "opened", false);
            return null;
        });
    }

    private synchronized void watchInventories() {
        if (watching == null) {
            watching = scheduler.schedule(LOOK_CHECK, LOOK_CHECK, this::checkInventories);
        }
    }

    private synchronized void checkInventories() {
        Map<PlayerId, PlayerId> looks = admin.openInventories();
        looks.forEach((viewer, owner) -> {
            if (!guard.mayLookInto(Optional.of(viewer), owner)) {
                admin.stopLooking(viewer);
            }
        });
        if (looks.isEmpty() && watching != null) {
            watching.cancel();
            watching = null;
        }
    }

    void closeInventories(PlayerId player) {
        admin.closeInventories(player);
    }

    static String modeName(String mode, Translator tr) {
        return tr.t("controlcore.players.mode." + mode);
    }
}
