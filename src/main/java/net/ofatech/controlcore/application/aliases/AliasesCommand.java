package net.ofatech.controlcore.application.aliases;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.aliases.Alias;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class AliasesCommand implements ModCommand {

    private final AliasService aliases;
    private final Texts texts;

    public AliasesCommand(AliasService aliases, Texts texts) {
        this.aliases = aliases;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-aliases").description("List the command aliases");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!aliases.mayManage(who)) {
            return Result.failure(AliasService.forbidden());
        }
        Translator tr = texts.forSender(context.sender());
        List<Alias> all = aliases.list(who);
        return Result.success(Reply.of(
                all.isEmpty()
                        ? tr.t("controlcore.alias.none")
                        : all.stream()
                                .map(alias -> "- /" + alias.name() + " = /" + alias.command()
                                        + (aliases.working(alias.name())
                                                ? ""
                                                : " " + tr.t("controlcore.alias.not_working")))
                                .collect(Collectors.joining("\n"))));
    }
}
