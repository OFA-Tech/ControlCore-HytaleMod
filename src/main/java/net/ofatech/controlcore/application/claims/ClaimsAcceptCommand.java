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
public final class ClaimsAcceptCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimsAcceptCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claims-accept")
                .description("After claims.json could not be read: go on with what is left")
                .optionalArg("confirm", ArgType.STRING, "Type confirm");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!desk.claims().mayManage(who)) {
            return Result.failure(ClaimDesk.onlyAdmins());
        }
        if (!context.arg("confirm").map(String.class::cast).orElse("").equalsIgnoreCase("confirm")) {
            return Result.success(
                    Reply.of(tr.t("controlcore.claims.confirm", "command", "/cc-claims-accept --confirm=confirm")));
        }
        return desk.claims().acceptWhatIsLeft(who).map(done -> Reply.of(tr.t("controlcore.claims.accepted")));
    }
}
