package net.ofatech.controlcore.application.players;

import java.util.Optional;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class PlayerHistory {

    private final PlayerModeration moderation;
    private final PlayerAccess access;
    private final PlayerControl control;
    private final PlayerDeathRules deathRules;
    private final Texts texts;

    public PlayerHistory(
            PlayerModeration moderation,
            PlayerAccess access,
            PlayerControl control,
            PlayerDeathRules deathRules,
            Texts texts) {
        this.moderation = moderation;
        this.access = access;
        this.control = control;
        this.deathRules = deathRules;
        this.texts = texts;
    }

    public Result<?> restore(String target, String old, String current, Optional<PlayerId> who) {
        Optional<PlayerChange> change = PlayerChange.of(target);
        if (change.isEmpty()) {
            return Result.failure(PlayerErrors.failed());
        }
        PlayerChange.Parts parts = change.get().parts(target);
        boolean wanted = Boolean.parseBoolean(old);
        Translator tr = texts.forPlayer(who);
        Optional<Error> cannotUndo = undoRefusal(target);
        if (cannotUndo.isPresent()) {
            return Result.failure(cannotUndo.get());
        }
        if (change.get() == PlayerChange.INVENTORY) {
            return Result.failure(PlayerErrors.inventoryUndo());
        }
        if (change.get() == PlayerChange.NOTE || change.get() == PlayerChange.FORGET) {
            return Result.failure(PlayerErrors.noteUndo());
        }
        if (change.get() == PlayerChange.GROUP_NODE) {
            return access.setGroupPermission(who, parts.extra(), parts.node(), wanted, tr);
        }
        if (parts.player().isEmpty()) {
            return Result.failure(PlayerErrors.failed());
        }
        PlayerId id = parts.player().get();
        return switch (change.get()) {
            case MUTE -> moderation.restoreMute(who, id, old);
            case FREEZE -> moderation.freeze(who, id, wanted, tr);
            case WHITELIST -> access.whitelist(who, id, wanted, tr);
            case GROUP -> access.group(who, id, parts.extra(), wanted, tr);
            case GAME_MODE -> control.restoreGameMode(who, id, old, current);
            case DEATH_RULE -> deathRules.restore(who, id, old, tr);
            case KICK, INVENTORY, GROUP_NODE, NOTE, FORGET, WARNING, WARNING_DELETED ->
                Result.failure(PlayerErrors.failed());
        };
    }

    public Optional<Error> undoRefusal(String target) {
        return PlayerChange.of(target).flatMap(change -> switch (change) {
            case KICK -> Optional.of(PlayerErrors.kickUndo());
            case WARNING, WARNING_DELETED ->
                Optional.of(
                        Error.validation(
                                "Moderation.WarningUndo",
                                net.ofatech.controlcore.domain.model.text.Text.key(
                                        "controlcore.errors.moderation.warning_undo",
                                        "A warning or its deletion cannot be undone. Any mute or ban has its own History entry.")));
            default -> Optional.empty();
        });
    }

    public String what(String target, Translator tr) {
        Optional<PlayerChange> change = PlayerChange.of(target);
        if (change.isEmpty()) {
            return target;
        }
        PlayerChange.Parts parts = change.get().parts(target);
        if (change.get() == PlayerChange.GROUP_NODE) {
            return tr.t(change.get().whatKey(), "group", access.label(parts.extra()), "node", parts.node());
        }
        return tr.t(change.get().whatKey(), "player", parts.name(), "group", access.label(parts.extra()));
    }

    public String shown(String target, String value, Translator tr) {
        Optional<PlayerChange> change = PlayerChange.of(target);
        if (change.isEmpty() || value == null) {
            return value == null ? "" : value;
        }
        return switch (change.get()) {
            case GAME_MODE ->
                value.isEmpty() ? tr.t("controlcore.history.value.empty") : PlayerControl.modeName(value, tr);
            case MUTE -> moderation.shownMute(value, tr);
            case DEATH_RULE -> PlayerDeathRules.shown(value, tr);
            case INVENTORY ->
                tr.t(
                        value.isEmpty()
                                ? "controlcore.history.value.empty"
                                : "controlcore.history.value.inventory_opened");
            case KICK -> value.isEmpty() ? tr.t("controlcore.history.value.empty") : value;
            case NOTE, FORGET, WARNING, WARNING_DELETED ->
                value.isEmpty()
                        ? tr.t("controlcore.history.value.empty")
                        : value.equals(ModerationService.ERASED)
                                ? tr.t("controlcore.history.value.moderation_erased")
                                : tr.t("controlcore.history.value.moderation_added");
            case WHITELIST, GROUP, GROUP_NODE, FREEZE ->
                tr.t(Boolean.parseBoolean(value) ? "controlcore.players.value.yes" : "controlcore.players.value.no");
        };
    }
}
