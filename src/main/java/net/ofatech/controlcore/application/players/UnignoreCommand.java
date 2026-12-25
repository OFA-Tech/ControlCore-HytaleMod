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
public final class UnignoreCommand implements ModCommand {

    private final MessageService messages;
    private final Texts texts;

    public UnignoreCommand(MessageService messages, Texts texts) {
        this.messages = messages;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-unignore")
                .description("Get messages from a player again")
                .arg("player", ArgType.STRING, "Player name");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(PlayerErrors.onlyPlayers());
        }
        PlayerId me = who.get();
        return messages.known(context.string("player"))
                .map(other -> messages.unignore(me, other)
                        .map(done -> Reply.of(tr.t("controlcore.messages.heard_again", "player", messages.name(done)))))
                .orElseGet(() -> MessageService.failure("Unknown"));
    }
}
