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
public final class AliasRemoveCommand implements ModCommand {

    private final AliasService aliases;
    private final Texts texts;

    public AliasRemoveCommand(AliasService aliases, Texts texts) {
        this.aliases = aliases;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-alias-remove")
                .description("Remove a command alias")
                .arg("name", ArgType.STRING, "The alias");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        String name = context.string("name");
        return aliases.remove(name, who)
                .map(done -> Reply.of(texts.forSender(context.sender()).t("controlcore.alias.removed", "name", name)));
    }
}
