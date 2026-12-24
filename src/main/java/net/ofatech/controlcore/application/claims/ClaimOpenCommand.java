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
public final class ClaimOpenCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimOpenCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claim-open")
                .description("Let everybody use the blocks of a claim, or nobody")
                .arg("claim", ArgType.STRING, "Claim name, or the id that /cc-claims shows")
                .arg("open", ArgType.BOOLEAN, "true or false");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(ClaimDesk.onlyPlayers());
        }
        return desk.named(who.get(), context.string("claim"), tr)
                .flatMap(claim -> desk.claims().setOpenToUse(claim.id(), context.bool("open"), who))
                .map(claim -> Reply.of(tr.t(
                        claim.openToUse() ? "controlcore.claims.opened" : "controlcore.claims.closed",
                        "name",
                        claim.name())));
    }
}
