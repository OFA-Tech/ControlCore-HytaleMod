package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class IgnoredCommand implements ModCommand {

    private final MessageService messages;
    private final Texts texts;

    public IgnoredCommand(MessageService messages, Texts texts) {
        this.messages = messages;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-ignored").description("List the players you ignore");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(PlayerErrors.onlyPlayers());
        }
        PlayerId me = who.get();
        List<String> names = messages.ignored(me).stream().map(messages::name).toList();
        return Result.success(Reply.of(
                names.isEmpty()
                        ? tr.t("controlcore.messages.ignoring_nobody")
                        : tr.t("controlcore.messages.ignored_list", "players", String.join(", ", names))));
    }
}
