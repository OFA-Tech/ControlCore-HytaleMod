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
public final class ClaimDeleteCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimDeleteCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claim-delete")
                .description("Delete a claim and all its chunks")
                .arg("claim", ArgType.STRING, "Claim name, or the id that /cc-claims shows")
                .optionalArg("confirm", ArgType.STRING, "Type confirm");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(ClaimDesk.onlyPlayers());
        }
        boolean sure = context.arg("confirm").map(String.class::cast).orElse("").equalsIgnoreCase("confirm");
        return desk.named(who.get(), context.string("claim"), tr).flatMap(claim -> {
            if (!sure) {
                return Result.success(Reply.of(tr.t(
                        "controlcore.claims.confirm",
                        "command",
                        "/cc-claim-delete " + ClaimDesk.shortId(claim) + " --confirm=confirm")));
            }
            return desk.claims()
                    .delete(claim.id(), who)
                    .map(done -> Reply.of(tr.t("controlcore.claims.deleted", "name", claim.name())));
        });
    }
}
