package net.ofatech.controlcore.application.players;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

/** What the five teleport request commands share. */
final class TeleportCommands {

    private TeleportCommands() {}

    static Result<Reply> ask(TeleportRequestService requests, Texts texts, CommandContext context, boolean here) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(PlayerErrors.onlyPlayers());
        }
        return requests.online(context.string("player"))
                .map(to -> requests.ask(who.get(), to, here)
                        .map(done -> Reply.of(tr.t("controlcore.teleport.asked", "player", requests.name(done)))))
                .orElseGet(() -> TeleportRequestService.failure("NotOnline"));
    }

    static Result<Reply> answer(TeleportRequestService requests, Texts texts, CommandContext context, boolean accept) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(PlayerErrors.onlyPlayers());
        }
        PlayerId me = who.get();
        List<PlayerId> waiting = requests.incoming(me);
        Optional<String> named = context.arg("player").map(String.class::cast);
        if (named.isEmpty() && waiting.size() > 1) {
            return Result.success(Reply.of(tr.t(
                    "controlcore.teleport.several",
                    "players",
                    waiting.stream().map(requests::name).sorted().collect(Collectors.joining(", ")))));
        }
        Optional<PlayerId> from = named.isPresent()
                ? waiting.stream()
                        .filter(other -> requests.name(other).equalsIgnoreCase(named.get()))
                        .findFirst()
                : waiting.stream().findFirst();
        if (from.isEmpty()) {
            return TeleportRequestService.failure("NoRequest");
        }
        Result<PlayerId> done = accept ? requests.accept(me, from.get()) : requests.deny(me, from.get());
        return done.map(other -> Reply.of(tr.t(
                accept ? "controlcore.teleport.accepting" : "controlcore.teleport.denied",
                "player",
                requests.name(other))));
    }

    static Result<Reply> cancel(TeleportRequestService requests, Texts texts, CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(PlayerErrors.onlyPlayers());
        }
        return requests.cancel(who.get()).map(done -> Reply.of(tr.t("controlcore.teleport.cancelled")));
    }
}
