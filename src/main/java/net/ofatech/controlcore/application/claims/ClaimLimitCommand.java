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
public final class ClaimLimitCommand implements ModCommand {

    private final ClaimDesk desk;
    private final Texts texts;

    public ClaimLimitCommand(ClaimDesk desk, Texts texts) {
        this.desk = desk;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-claim-limit")
                .description("Set how many chunks a player may claim; admins only")
                .arg("player", ArgType.STRING, "Player name or UUID")
                .optionalArg("chunks", ArgType.INTEGER, "Leave out for the server's normal number");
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
        return desk.reply(
                desk.limit(
                        who.get(),
                        context.string("player"),
                        context.arg("chunks").map(Integer.class::cast),
                        tr),
                context,
                tr);
    }
}
