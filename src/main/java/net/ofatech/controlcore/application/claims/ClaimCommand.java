package net.ofatech.controlcore.application.claims;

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
public final class ClaimCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claim")
                .description("Claim the chunk you stand in")
                .optionalArg("name", ArgType.STRING, "The claim to add it to, or a new claim's name")
                .optionalArg("server", ArgType.BOOLEAN, "true makes a claim of the server; admins only");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(ClaimDesk.onlyPlayers());
        }
        return desk.reply(
                desk.claimHere(
                        who.get(),
                        context.arg("name").map(String.class::cast),
                        context.arg("server").map(Boolean.class::cast).orElse(false),
                        tr),
                context,
                tr);
    }
}
