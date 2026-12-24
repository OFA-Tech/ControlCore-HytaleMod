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
public final class ClaimGiveCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimGiveCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claim-give")
                .description("Move a claim to another owner; admins only")
                .arg("claim", ArgType.STRING, "Claim name, or the id that /cc-claims shows")
                .arg("player", ArgType.STRING, "Player name or UUID")
                .optionalArg("confirm", ArgType.STRING, "Type confirm");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(ClaimDesk.onlyPlayers());
        }
        if (!desk.claims().mayManage(who)) {
            return Result.failure(ClaimDesk.onlyAdmins());
        }
        boolean sure = context.arg("confirm").map(String.class::cast).orElse("").equalsIgnoreCase("confirm");
        return desk.named(who.get(), context.string("claim"), tr)
                .fold(
                        claim -> sure
                                ? desk.reply(
                                        desk.give(who.get(), claim.id(), context.string("player"), tr), context, tr)
                                : Result.success(Reply.of(tr.t(
                                        "controlcore.claims.confirm",
                                        "command",
                                        "/cc-claim-give " + ClaimDesk.shortId(claim) + " " + context.string("player")
                                                + " --confirm=confirm"))),
                        Result::failure);
    }
}
