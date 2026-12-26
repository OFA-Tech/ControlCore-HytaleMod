package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

/** /cc-reports: show the staff reports inbox, open ones first (Reports right). */
@AutoService(ModCommand.class)
public final class ReportsCommand implements ModCommand {

    private final PlayerCommands commands;

    public ReportsCommand(PlayerCommands commands) {
        this.commands = commands;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-reports").description("Show the staff reports inbox, open ones first");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (who.isEmpty()) {
            return Result.failure(PlayerErrors.playersOnly());
        }
        return commands.reply(context, commands.view(context).reports());
    }
}
