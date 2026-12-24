package net.ofatech.controlcore.application.frequencies;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class FrequencyDeleteCommand implements ModCommand {

    private final FrequencyService frequencies;
    private final Texts texts;

    public FrequencyDeleteCommand(FrequencyService frequencies, Texts texts) {
        this.frequencies = frequencies;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-frequency-delete")
                .description("Delete a frequency")
                .arg("frequency", ArgType.STRING, "Frequency name, or the id that /cc-frequencies shows")
                .optionalArg("confirm", ArgType.STRING, "Type confirm");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(Error.validation(
                    "Frequencies.OnlyPlayers",
                    Text.key("controlcore.errors.claims.only_players", "Only a player can do this.")));
        }
        boolean sure = context.arg("confirm").map(String.class::cast).orElse("").equalsIgnoreCase("confirm");
        return frequencies.named(who.get(), context.string("frequency"), tr).flatMap(one -> {
            if (!sure) {
                return Result.success(Reply.of(tr.t(
                        "controlcore.claims.confirm",
                        "command",
                        "/cc-frequency-delete " + FrequencyService.shortId(one) + " --confirm=confirm")));
            }
            return frequencies
                    .delete(one.id(), who)
                    .map(done -> Reply.of(tr.t("controlcore.frequencies.deleted", "name", one.name())));
        });
    }
}
