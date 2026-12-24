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
public final class ClaimNameCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimNameCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claim-name")
                .description("Rename a claim")
                .arg("claim", ArgType.STRING, "Claim name, or the id that /cc-claims shows")
                .arg("name", ArgType.GREEDY_STRING, "The new name");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(ClaimDesk.onlyPlayers());
        }
        return desk.named(who.get(), context.string("claim"), tr)
                .flatMap(claim ->
                        desk.claims().rename(claim.id(), context.string("name").strip(), who))
                .map(claim -> Reply.of(tr.t("controlcore.claims.renamed", "name", claim.name())));
    }
}
