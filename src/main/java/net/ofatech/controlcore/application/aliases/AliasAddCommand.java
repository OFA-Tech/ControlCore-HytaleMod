package net.ofatech.controlcore.application.aliases;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class AliasAddCommand implements ModCommand {

    private final AliasService aliases;
    private final Texts texts;

    public AliasAddCommand(AliasService aliases, Texts texts) {
        this.aliases = aliases;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-alias-add")
                .description("Make a short name for a command, for everyone")
                .arg("name", ArgType.STRING, "The new short name")
                .arg("command", ArgType.GREEDY_STRING, "The command it runs, with its arguments");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        String name = context.string("name");
        return aliases.add(name, context.string("command"), who)
                .map(done -> Reply.of(texts.forSender(context.sender()).t("controlcore.alias.added", "name", name)));
    }
}
