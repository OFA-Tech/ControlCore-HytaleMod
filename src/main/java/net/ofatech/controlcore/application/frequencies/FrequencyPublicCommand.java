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
public final class FrequencyPublicCommand implements ModCommand {

    private final FrequencyService frequencies;
    private final Texts texts;

    public FrequencyPublicCommand(FrequencyService frequencies, Texts texts) {
        this.frequencies = frequencies;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-frequency-public")
                .description("Let everybody use a frequency, or only you")
                .arg("frequency", ArgType.STRING, "Frequency name, or the id that /cc-frequencies shows")
                .arg("on", ArgType.BOOLEAN, "true: everybody may use it");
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
        boolean open = context.arg("on").map(Boolean.class::cast).orElse(false);
        return frequencies
                .named(who.get(), context.string("frequency"), tr)
                .flatMap(found -> frequencies
                        .setPublic(found.id(), open, who)
                        .map(one -> Reply.of(tr.t(
                                open ? "controlcore.frequencies.now_public" : "controlcore.frequencies.now_private",
                                "name",
                                one.name()))));
    }
}
