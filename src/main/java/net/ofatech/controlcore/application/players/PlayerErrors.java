package net.ofatech.controlcore.application.players;

import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.text.CommonErrors;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;

public final class PlayerErrors {

    private PlayerErrors() {}

    public static Error forbidden() {
        return Error.forbidden(
                "Players.Forbidden",
                Text.key("controlcore.errors.players.forbidden", "You are not allowed to do that."));
    }

    static Error adminsOnly() {
        return Error.forbidden(
                "Players.AdminsOnly",
                Text.key(
                        "controlcore.errors.players.admins_only",
                        "Only admins (operators) can change operators, groups and death rules."));
    }

    public static Error protectedAdmin(String player) {
        return BansService.protectedAdmin(shown(player));
    }

    static Error onlyPlayers() {
        return Error.validation(
                "Players.OnlyPlayers",
                Text.key("controlcore.errors.players.only_players", "Only a player can use this command."));
    }

    static Error self() {
        return Error.validation(
                "Players.Self", Text.key("controlcore.errors.players.self", "You can't do that to yourself."));
    }

    static Error failed() {
        return Error.failure(
                "Players.Failed",
                Text.key("controlcore.errors.players.failed", "That didn't work. The server log has the details."));
    }

    static Error noPlayer() {
        return Error.validation(
                "Players.NoPlayer", Text.key("controlcore.errors.players.no_player", "Type a player name first."));
    }

    static Error notOnline(String player) {
        return Error.validation(
                "Players.NotOnline",
                Text.key("controlcore.errors.players.not_online", "{player} is not online.")
                        .with("player", shown(player)));
    }

    static Error otherWorld(String player) {
        return Error.validation(
                "Players.OtherWorld",
                Text.key(
                                "controlcore.errors.players.other_world",
                                "{player} is in another world. Go there to open their inventory.")
                        .with("player", shown(player)));
    }

    static Error unknown(String player) {
        return Error.notFound(
                "Players.Unknown",
                Text.key("controlcore.errors.players.unknown", "No Hytale player is called {player}.")
                        .with("player", shown(player)));
    }

    static Error unknownGroup(String group) {
        return Error.validation(
                "Players.UnknownGroup",
                Text.key("controlcore.errors.players.unknown_group", "There is no group {group}.")
                        .with("group", shown(group)));
    }

    static Error noGroup() {
        return Error.validation(
                "Players.NoGroup", Text.key("controlcore.errors.players.no_group", "Pick a group first."));
    }

    static Error badNode(String node) {
        return Error.validation(
                "Players.BadNode",
                Text.key(
                                "controlcore.errors.players.bad_node",
                                "'{node}' is not a permission node. Use letters, digits and . _ : - *.")
                        .with("node", shown(node)));
    }

    static Error nothingToDo(String key, String fallback, Object... arguments) {
        return Error.validation("Players.NothingToDo", Text.key(key, fallback).with(arguments));
    }

    static Error muteRanOut() {
        return Error.validation(
                "Players.MuteRanOut",
                Text.key(
                        "controlcore.errors.players.mute_ran_out",
                        "That mute has already run out, so there is nothing to put back."));
    }

    static Error kickUndo() {
        return Error.validation(
                "Players.KickUndo", Text.key("controlcore.errors.players.kick_undo", "A kick can't be undone."));
    }

    static Error inventoryUndo() {
        return Error.validation(
                "Players.InventoryUndo",
                Text.key("controlcore.errors.players.inventory_undo", "Looking into an inventory can't be undone."));
    }

    static Error noteUndo() {
        return Error.validation(
                "Players.NoteUndo",
                Text.key(
                        "controlcore.errors.players.note_undo",
                        "A note or an erasing can't be undone: what was deleted is gone."));
    }

    static Error playersOnly() {
        return Error.validation(
                "Players.PlayersOnly",
                Text.key("controlcore.errors.players.players_only", "Only players in the game can do that."));
    }

    static Error badPercent() {
        return Error.validation(
                "Players.BadPercent",
                Text.key("controlcore.errors.players.bad_percent", "Items and wear are whole numbers from 0 to 100."));
    }

    static Error percentNeedsCustom() {
        return Error.validation(
                "Players.PercentNeedsCustom",
                Text.key(
                        "controlcore.errors.players.percent_needs_custom",
                        "Items and wear only work with the custom rule."));
    }

    static Error badChoice(String choices) {
        return CommonErrors.badChoice("Players.BadChoice", choices);
    }

    private static String shown(String input) {
        return PlainText.oneLine(input, PlainText.MAX_SHOWN_INPUT);
    }
}
