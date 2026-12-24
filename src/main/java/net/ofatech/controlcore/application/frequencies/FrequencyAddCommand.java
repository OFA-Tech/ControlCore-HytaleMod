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
public final class FrequencyAddCommand implements ModCommand {

    private final FrequencyService frequencies;
    private final Texts texts;

    public FrequencyAddCommand(FrequencyService frequencies, Texts texts) {
        this.frequencies = frequencies;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-frequency-add")
                .description("Make a private frequency")
                .arg("name", ArgType.GREEDY_STRING, "Its name");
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
        return frequencies
                .create(who.get(), context.string("name"), false, who)
                .map(one -> Reply.of(tr.t(
                        "controlcore.frequencies.added", "name", one.name(), "id", FrequencyService.shortId(one))));
    }
}
