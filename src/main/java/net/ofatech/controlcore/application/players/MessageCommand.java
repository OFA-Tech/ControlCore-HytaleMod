package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class MessageCommand implements ModCommand {

    private final MessageService messages;
    private final Texts texts;

    public MessageCommand(MessageService messages, Texts texts) {
        this.messages = messages;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-msg")
                .description(
                        "Send a private message. The server's log keeps commands, so whoever runs the server can read it")
                .arg("player", ArgType.STRING, "Player name")
                .arg("text", ArgType.GREEDY_STRING, "The message");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(PlayerErrors.onlyPlayers());
        }
        PlayerId me = who.get();
        Result<Reply> result = messages.online(context.string("player"))
                .map(to -> sent(me, to, context.string("text"), tr))
                .orElseGet(() -> MessageService.failure("NotOnline"));
        if (result.isFailure()) {
            messages.tellAboutTheLog(me);
        }
        return result;
    }

    private Result<Reply> sent(PlayerId from, PlayerId to, String text, Translator tr) {
        return messages.send(from, to, text).map(done -> {
            String echo = tr.t("controlcore.messages.to", "player", messages.name(done), "text", text);
            return Reply.of(messages.firstByCommand(from) ? echo + "\n" + tr.t("controlcore.messages.logged") : echo);
        });
    }
}
